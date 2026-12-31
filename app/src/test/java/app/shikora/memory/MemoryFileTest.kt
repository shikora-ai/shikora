package app.shikora.memory

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MemoryFileTest {
    private val path = MemoryPath.parse("people/neighbor.md")

    @Test
    fun `reads the documented format`() {
        val text = """
            ---
            name: neighbor
            description: جاري نور — الجردة: المواعيد
            aliases: [نور, جاري]
            updated: 2026-12-21T10:00:00Z
            ---
            - جاري سميتو نور، بستاني
            - كيسقي الجردة
        """.trimIndent()
        val file = MemoryFile.parse(text)
        assertEquals("جاري نور — الجردة: المواعيد", file.description)
        assertEquals(listOf("نور", "جاري"), file.aliases)
        assertEquals(Instant.parse("2026-12-21T10:00:00Z"), file.updated)
        assertEquals("- جاري سميتو نور، بستاني\n- كيسقي الجردة", file.body)
        assertEquals(text + "\n", file.toMarkdown(path))
    }

    @Test
    fun `reads back difficult text`() {
        val file = MemoryFile(
            description = " \"Nour\" and\n\"Omar\": friends ",
            aliases = listOf("a, b", "[x]", " ", "a b", "O'Neil"),
            body = "\n---\ntitle: not a header\n---\r\n- end\n\n",
        ).cleaned()
        assertEquals("\"Nour\" and \"Omar\": friends", file.description)
        assertEquals(listOf("a b", "x", "O'Neil"), file.aliases)
        assertEquals(file, MemoryFile.parse(file.toMarkdown(path)))
    }

    @Test
    fun `forgives small mistakes in the header`() {
        val file = MemoryFile.parse("---\r\nDescription: \"Car\"\r\nupdated: today\r\n---\r\n- Red")
        assertEquals(MemoryFile("Car", emptyList(), Instant.EPOCH, "- Red"), file)
    }

    @Test
    fun `refuses text without a header`() {
        listOf("", "- Red", "---\ndescription: Car\n- Red", "text\n---\n---").forEach { text ->
            assertThrows(text, MemoryException::class.java) { MemoryFile.parse(text) }
        }
    }
}
