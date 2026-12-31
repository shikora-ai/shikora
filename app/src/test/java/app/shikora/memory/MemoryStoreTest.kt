package app.shikora.memory

import java.io.File
import java.security.GeneralSecurityException
import java.time.Instant
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var folder: File
    private var now = Instant.parse("2026-12-31T10:00:00.123Z")
    private val neighbor = MemoryPath.parse("people/neighbor.md")
    private val car = MemoryPath.parse("areas/car.md")

    @Before
    fun setUp() {
        folder = File(temporary.root, "memory")
    }

    private fun key(fill: Byte): SecretKey = SecretKeySpec(ByteArray(32) { fill }, "AES")

    /** A new store on the same folder is what a restart of the app looks like. */
    private fun open(key: SecretKey = key(1)) = MemoryStore(folder, { key }, { now })

    private fun assertRefused(action: () -> Unit) {
        assertThrows(MemoryException::class.java) { action() }
    }

    @Test
    fun `keeps files after a restart`() {
        val saved = open().write(neighbor, MemoryFile("My neighbor", listOf("Nour"), body = "- Gardener"))
        assertEquals(Instant.parse("2026-12-31T10:00:00Z"), saved.updated)
        assertEquals(saved, open().read(neighbor))
        assertNull(open().read(car))
    }

    @Test
    fun `stores nothing readable`() {
        open().write(neighbor, MemoryFile("My neighbor", listOf("Nour"), body = "- Gardener"))
        val stored = folder.walk().filter { it.isFile }.toList()
        assertEquals(listOf("neighbor.md.enc"), stored.map { it.name })
        val text = stored.single().readText(Charsets.ISO_8859_1)
        listOf("Nour", "Gardener", "description").forEach { assertFalse(it, text.contains(it)) }
    }

    @Test
    fun `index follows every change`() {
        val store = open()
        assertEquals("", store.index())
        store.write(MemoryPath.parse("topics/coffee.md"), MemoryFile("Coffee", body = "- Black"))
        store.write(car, MemoryFile("The car", body = "- Red"))
        store.write(neighbor, MemoryFile("جاري", listOf("نور", "Nour"), body = "- Gardener"))
        store.write(MemoryPath.PREFERENCES, MemoryFile("How to talk", body = "- Short"))
        store.write(MemoryPath.PROFILE, MemoryFile("Who I am", body = "- Me"))
        val expected = """
            /profile.md — Who I am
            /preferences.md — How to talk
            /people/neighbor.md [نور, Nour] — جاري
            /areas/car.md — The car
            /topics/coffee.md — Coffee
        """.trimIndent()
        assertEquals(expected, store.index())
        assertEquals(expected, open().index())

        store.write(car, MemoryFile("The new car", body = "- Blue"))
        assertTrue(store.delete(neighbor))
        assertFalse(store.delete(neighbor))
        assertFalse(store.index().contains("neighbor"))
        assertTrue(store.index().contains("The new car"))
        assertEquals(store.index(), open().index())
    }

    @Test
    fun `adds a line and updates the time`() {
        val store = open()
        assertRefused { store.append(neighbor, "- Gardener") }
        store.write(neighbor, MemoryFile("My neighbor", body = "- Gardener"))
        now = now.plusSeconds(60)
        val file = store.append(neighbor, "- Lives in Paris\n")
        assertEquals("- Gardener\n- Lives in Paris", file.body)
        assertEquals(Instant.parse("2026-12-31T10:01:00Z"), file.updated)
    }

    @Test
    fun `refuses files the index or the model cannot use`() {
        val store = open()
        store.write(car, MemoryFile("The car", body = "- Red"))
        assertRefused { store.write(car, MemoryFile(" ", body = "- Blue")) }
        assertRefused { store.write(car, MemoryFile("x".repeat(151), body = "- Blue")) }
        assertRefused { store.append(car, "x".repeat(MemoryStore.MAX_FILE)) }
        assertEquals("- Red", store.read(car)?.body)
        assertEquals("- Red", open().read(car)?.body)
    }

    @Test
    fun `one damaged file does not hide the others`() {
        val store = open()
        store.write(car, MemoryFile("The car", body = "- Red"))
        store.write(neighbor, MemoryFile("My neighbor", body = "- Gardener"))
        val damaged = File(folder, "people/neighbor.md.enc")
        damaged.writeBytes(damaged.readBytes().also { it[20] = (it[20] + 1).toByte() })
        File(folder, "people/neighbor.md.enc.tmp").writeText("half written")
        assertEquals(setOf(car), open().all().keys)
        assertTrue(damaged.exists())
    }

    @Test
    fun `asks for a new key only when there is no memory`() {
        val asked = mutableListOf<Boolean>()
        fun open() = MemoryStore(folder, { mayCreate -> key(1).also { asked += mayCreate } })
        open().write(car, MemoryFile("The car", body = "- Red"))
        open().all()
        assertEquals(listOf(true, false), asked)
    }

    @Test
    fun `reports a lost key instead of an empty memory`() {
        open().write(car, MemoryFile("The car", body = "- Red"))
        val store = MemoryStore(folder, { throw GeneralSecurityException("lost") })
        assertThrows(GeneralSecurityException::class.java) { store.all() }
        assertThrows(GeneralSecurityException::class.java) {
            store.write(neighbor, MemoryFile("My neighbor", body = "- Gardener"))
        }
        assertEquals(setOf(car), open().all().keys)
    }
}
