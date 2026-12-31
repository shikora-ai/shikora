package app.shikora.core

import java.security.GeneralSecurityException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class FileCipherTest {
    private val cipher = FileCipher(key(1))
    private val content = "عقل على جاري — my neighbor".toByteArray()

    private fun key(fill: Byte): SecretKey = SecretKeySpec(ByteArray(32) { fill }, "AES")

    private fun assertRefused(action: () -> Unit) {
        assertThrows(GeneralSecurityException::class.java) { action() }
    }

    @Test
    fun `reads back what it encrypted`() {
        assertArrayEquals(content, cipher.decrypt(cipher.encrypt(content, "a"), "a"))
        assertEquals(0, cipher.decrypt(cipher.encrypt(ByteArray(0), "a"), "a").size)
    }

    @Test
    fun `never encrypts the same way twice and hides the content`() {
        val first = cipher.encrypt(content, "a")
        assertFalse(first.contentEquals(cipher.encrypt(content, "a")))
        assertFalse(String(first, Charsets.ISO_8859_1).contains("neighbor"))
    }

    @Test
    fun `refuses another key, another name and damaged data`() {
        val encrypted = cipher.encrypt(content, "a")
        assertRefused { FileCipher(key(2)).decrypt(encrypted, "a") }
        assertRefused { cipher.decrypt(encrypted, "b") }
        assertRefused { cipher.decrypt(encrypted.copyOf(5), "a") }
        assertRefused { cipher.decrypt(encrypted.copyOf(encrypted.size - 1), "a") }
        encrypted.indices.forEach { i ->
            val damaged = encrypted.clone().also { it[i] = (it[i] + 1).toByte() }
            assertRefused { cipher.decrypt(damaged, "a") }
        }
    }
}
