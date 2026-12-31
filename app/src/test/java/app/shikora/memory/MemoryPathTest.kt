package app.shikora.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MemoryPathTest {
    @Test
    fun `accepts the known places`() {
        assertEquals(MemoryPath.PROFILE, MemoryPath.parse("profile.md"))
        assertEquals(MemoryPath.PREFERENCES, MemoryPath.parse("/preferences.md"))
        assertEquals("people/older-neighbor2.md", MemoryPath.parse(" /people/older-neighbor2.md").value)
        assertEquals("garden", MemoryPath.parse("areas/garden.md").slug)
    }

    @Test
    fun `refuses everything else`() {
        listOf(
            "", "/", "index.md", "notes.md", "people", "people/", "people/.md", "people/a",
            "people/a.txt", "../profile.md", "people/../profile.md", "people/../../key.md",
            "people\\a.md", "people/a/b.md", "//profile.md", "people//a.md", "PEOPLE/a.md",
            "people/A.md", "people/a b.md", "people/a..md", "people/a.md.md", "people/-a.md",
            "people/a--b.md", "people/جاري.md", "people/a\u0000.md",
            "secrets/a.md", "C:/people/a.md", "people/${"a".repeat(61)}.md",
        ).forEach { text ->
            assertThrows(text, MemoryException::class.java) { MemoryPath.parse(text) }
        }
    }
}
