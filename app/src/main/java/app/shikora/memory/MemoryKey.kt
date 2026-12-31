package app.shikora.memory

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.shikora.core.FileCipher
import app.shikora.core.writeAtomically
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * The key that encrypts the memory. It is stored in [file], itself encrypted by a key that never
 * leaves the phone's secure hardware. That hardware is slow, so it is used once, not per file.
 */
class MemoryKey(private val file: File) {
    /** With [mayCreate] false a missing key is an error, because old memory would be lost. */
    fun load(mayCreate: Boolean): SecretKey {
        if (file.exists()) {
            val hardwareKey = findHardwareKey()
                ?: throw GeneralSecurityException("The phone no longer has the memory key")
            return SecretKeySpec(FileCipher(hardwareKey).decrypt(file.readBytes(), NAME), "AES")
        }
        if (!mayCreate) throw GeneralSecurityException("The memory key file is missing")
        val bytes = ByteArray(KEY_BITS / 8).also(SecureRandom()::nextBytes)
        val hardwareKey = findHardwareKey() ?: createHardwareKey()
        file.writeAtomically(FileCipher(hardwareKey).encrypt(bytes, NAME))
        return SecretKeySpec(bytes, "AES")
    }

    private fun findHardwareKey(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(ALIAS, null) as SecretKey?

    private fun createHardwareKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_BITS)
                    .build(),
            )
            generateKey()
        }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "memory"
        const val NAME = "memory key"
        const val KEY_BITS = 256
    }
}
