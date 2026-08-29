package dev.uncanny.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The SQLCipher passphrase for the epoch database.
 *
 * The passphrase itself is random and never leaves the device: it is sealed
 * with an AES key held in the Android Keystore (non-exportable, hardware-backed
 * where available) and only the ciphertext is stored in preferences. Losing the
 * Keystore entry --- app uninstall, backup restore onto another device --- makes
 * the database permanently unreadable, which is the intended trade-off for
 * sleep audio features.
 */
object DatabaseKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "uncanny.db"
    private const val PREFS = "uncanny.db.key"
    private const val PREF_SEALED = "sealed"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val PASSPHRASE_BYTES = 32

    fun passphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(PREF_SEALED, null)
        if (stored != null) {
            return unseal(Base64.decode(stored, Base64.NO_WRAP))
        }
        val fresh = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        prefs
            .edit()
            .putString(PREF_SEALED, Base64.encodeToString(seal(fresh), Base64.NO_WRAP))
            .commit()
        return fresh
    }

    private fun seal(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        return cipher.iv + cipher.doFinal(plaintext)
    }

    private fun unseal(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, sealed, 0, IV_BYTES)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), spec)
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private fun keystoreKey(): SecretKey {
        val keystore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keystore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec
                .Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
