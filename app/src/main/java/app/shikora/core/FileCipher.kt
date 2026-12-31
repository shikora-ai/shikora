package app.shikora.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM: hides the content and detects any change to it. */
class FileCipher(private val key: SecretKey) {
    /** [name] is not hidden, but decryption fails under another name, so files cannot be swapped. */
    fun encrypt(content: ByteArray, name: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The cipher picks a new random IV each time; reusing one would break GCM.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        cipher.updateAAD(name.toByteArray())
        return byteArrayOf(FORMAT) + cipher.iv + cipher.doFinal(content)
    }

    /** Throws [GeneralSecurityException] when the key or name is wrong or the data is damaged. */
    fun decrypt(encrypted: ByteArray, name: String): ByteArray {
        if (encrypted.size <= 1 + IV_BYTES || encrypted[0] != FORMAT) {
            throw GeneralSecurityException("Not an encrypted file")
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, encrypted, 1, IV_BYTES))
        cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(encrypted, 1 + IV_BYTES, encrypted.size - 1 - IV_BYTES)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FORMAT: Byte = 1
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** Replaces the file in one step, so a crash leaves either the old content or the new one. */
fun File.writeAtomically(content: ByteArray) {
    val folder = requireNotNull(parentFile)
    folder.mkdirs()
    val temporary = File(folder, "$name.tmp")
    FileOutputStream(temporary).use {
        it.write(content)
        it.fd.sync()
    }
    Files.move(
        temporary.toPath(),
        toPath(),
        StandardCopyOption.ATOMIC_MOVE,
        StandardCopyOption.REPLACE_EXISTING,
    )
}
