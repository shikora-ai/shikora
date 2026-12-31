package app.shikora.memory

import app.shikora.core.DebugLog
import app.shikora.core.FileCipher
import app.shikora.core.writeAtomically
import java.io.File
import java.security.GeneralSecurityException
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.crypto.SecretKey

/**
 * The user's memory, encrypted on this phone. Reads and writes files: do not call it from the
 * main thread. [loadKey] is told whether it may create a key, which is only safe without memory.
 * Everything here throws [GeneralSecurityException] when the key is lost.
 */
class MemoryStore(
    private val folder: File,
    private val loadKey: (mayCreate: Boolean) -> SecretKey,
    private val now: () -> Instant = Instant::now,
) {
    private val cipher by lazy { FileCipher(loadKey(storedPaths().isEmpty())) }

    /** Everything is small enough to keep open, which makes the index instant and never stale. */
    private val files: MutableMap<MemoryPath, MemoryFile> by lazy { loadAll() }

    /** The profile and preferences first, then each folder in alphabetical order. */
    @Synchronized
    fun all(): Map<MemoryPath, MemoryFile> = files.toSortedMap(ORDER)

    @Synchronized
    fun read(path: MemoryPath): MemoryFile? = files[path]

    /** Creates or replaces a file and returns it as saved. */
    @Synchronized
    fun write(path: MemoryPath, file: MemoryFile): MemoryFile {
        val saved = file.cleaned().copy(updated = now().truncatedTo(ChronoUnit.SECONDS))
        if (saved.description.isEmpty()) {
            throw MemoryException("The description is missing. Say in one line what the file holds.")
        }
        if (saved.description.length > MAX_DESCRIPTION) {
            throw MemoryException("The description is over $MAX_DESCRIPTION characters. Shorten it.")
        }
        val markdown = saved.toMarkdown(path)
        if (markdown.length > MAX_FILE) {
            throw MemoryException("The file is over $MAX_FILE characters. Split it by subject.")
        }
        // Loads first: a new file must never be saved with a new key next to unreadable ones.
        val files = files
        diskFile(path).writeAtomically(cipher.encrypt(markdown.toByteArray(), path.value))
        files[path] = saved
        return saved
    }

    @Synchronized
    fun append(path: MemoryPath, line: String): MemoryFile {
        val file = files[path] ?: throw MemoryException("There is no $path. Create it first.")
        return write(path, file.copy(body = "${file.body}\n${line.trim()}"))
    }

    /** Returns false when there was nothing to delete. */
    @Synchronized
    fun delete(path: MemoryPath): Boolean {
        if (path !in files) return false
        if (!diskFile(path).delete()) throw MemoryException("$path could not be deleted.")
        files.remove(path)
        return true
    }

    /** One line per file. This is all the voice model sees until it asks for a file. */
    fun index(): String = all().entries.joinToString("\n") { (path, file) ->
        val aliases = if (file.aliases.isEmpty()) "" else file.aliases.joinToString(", ", " [", "]")
        "/$path$aliases — ${file.description}"
    }

    private fun loadAll(): MutableMap<MemoryPath, MemoryFile> {
        // Outside the loop: a lost key must be reported, not look like an empty memory.
        val cipher = cipher
        val loaded = mutableMapOf<MemoryPath, MemoryFile>()
        var damaged = 0
        for (path in storedPaths()) {
            try {
                val content = cipher.decrypt(diskFile(path).readBytes(), path.value)
                loaded[path] = MemoryFile.parse(content.decodeToString())
            } catch (_: GeneralSecurityException) {
                damaged++ // Left on disk: a backup may still replace it.
            } catch (_: MemoryException) {
                damaged++
            }
        }
        DebugLog.log("Memory loaded: ${loaded.size} files, $damaged damaged")
        return loaded
    }

    private fun storedPaths(): List<MemoryPath> =
        (listOf(folder) + MemoryPath.FOLDERS.map { File(folder, it) })
            .flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.isFile && it.name.endsWith(EXTENSION) }
            .mapNotNull { file ->
                try {
                    val name = file.relativeTo(folder).invariantSeparatorsPath
                    MemoryPath.parse(name.removeSuffix(EXTENSION))
                } catch (_: MemoryException) {
                    null
                }
            }

    private fun diskFile(path: MemoryPath) = File(folder, path.value + EXTENSION)

    companion object {
        const val MAX_DESCRIPTION = 150
        const val MAX_FILE = 4_000
        private const val EXTENSION = ".enc"

        private val ORDER = compareBy<MemoryPath>(
            { path ->
                when (path) {
                    MemoryPath.PROFILE -> 0
                    MemoryPath.PREFERENCES -> 1
                    else -> 2 + MemoryPath.FOLDERS.indexOf(path.value.substringBefore('/'))
                }
            },
            { it.value },
        )
    }
}
