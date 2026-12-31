package app.shikora.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageCodeTest {
    @Test
    fun `understands English and native language names`() {
        assertEquals("ar", languageCodeOf("Arabic"))
        assertEquals("ar", languageCodeOf("العربية"))
        assertEquals("fr", languageCodeOf(" french "))
        assertEquals("es", languageCodeOf("español"))
        assertEquals("he", languageCodeOf("Hebrew"))
    }

    @Test
    fun `leaves unknown names without a code`() {
        assertNull(languageCodeOf("Darija"))
        assertNull(languageCodeOf(""))
    }
}
