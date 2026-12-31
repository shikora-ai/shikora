package app.shikora.memory

import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * One memory file: a few facts about one subject, as Markdown with a small header.
 * [description] and [aliases] are what the voice model sees in the index.
 */
data class MemoryFile(
    val description: String,
    val aliases: List<String> = emptyList(),
    val updated: Instant = Instant.EPOCH,
    val body: String,
) {
    /** Puts the text in the shape the header allows, so that it reads back the same. */
    fun cleaned() = copy(
        description = description.oneLine(),
        aliases = aliases.map { alias -> alias.filterNot { it in "[],\"" }.oneLine() }
            .filter { it.isNotEmpty() }
            .distinct(),
        body = body.replace("\r\n", "\n").trim(),
    )

    fun toMarkdown(path: MemoryPath): String = buildString {
        appendLine(FENCE)
        appendLine("name: ${path.slug}")
        appendLine("description: $description")
        appendLine("aliases: [${aliases.joinToString(", ")}]")
        appendLine("updated: $updated")
        appendLine(FENCE)
        appendLine(body)
    }

    companion object {
        private const val FENCE = "---"
        private val SPACES = Regex("\\s+")

        private fun String.oneLine() = replace(SPACES, " ").trim()

        /** Forgiving about details, because voice models also write these files. */
        fun parse(markdown: String): MemoryFile {
            val lines = markdown.replace("\r\n", "\n").trim().lines()
            val end = lines.drop(1).indexOfFirst { it.trim() == FENCE } + 1
            if (lines.first().trim() != FENCE || end == 0) {
                throw MemoryException(
                    "The file must start with a header between two --- lines, " +
                        "with description: and aliases:.",
                )
            }
            val header = lines.subList(1, end).associate { line ->
                line.substringBefore(':').trim().lowercase() to line.substringAfter(':', "").trim()
            }
            return MemoryFile(
                description = header["description"].orEmpty().unquoted(),
                aliases = header["aliases"].orEmpty().removeSurrounding("[", "]").split(','),
                updated = header["updated"].toInstant(),
                body = lines.drop(end + 1).joinToString("\n"),
            ).cleaned()
        }

        private fun String.unquoted(): String {
            val inner = removeSurrounding("\"")
            return if ('"' in inner) this else inner
        }

        private fun String?.toInstant(): Instant = try {
            Instant.parse(this.orEmpty())
        } catch (_: DateTimeParseException) {
            Instant.EPOCH
        }
    }
}
