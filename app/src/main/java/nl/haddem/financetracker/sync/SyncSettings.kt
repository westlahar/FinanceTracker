package nl.haddem.financetracker.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

const val DEFAULT_SYNC_URL = "http://100.123.150.99:8787"

/**
 * Sync-instellingen. Het token wordt versleuteld met een sleutel uit de Android Keystore
 * (verlaat het toestel niet) en alleen de versleutelde waarde staat in de prefs.
 * Het bestand "sync_prefs" is uitgesloten van back-ups.
 */
class SyncSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString(KEY_URL, DEFAULT_SYNC_URL) ?: DEFAULT_SYNC_URL
        set(value) {
            val clean = value.trim().trimEnd('/')
            if (clean != baseUrl) {
                // Andere server: opnieuw vanaf het begin ophalen.
                prefs.edit().putString(KEY_URL, clean).putLong(KEY_SEQ, 0).apply()
            }
        }

    var syncOnStart: Boolean
        get() = prefs.getBoolean(KEY_ON_START, false)
        set(value) = prefs.edit().putBoolean(KEY_ON_START, value).apply()

    var lastSeq: Long
        get() = prefs.getLong(KEY_SEQ, 0)
        set(value) = prefs.edit().putLong(KEY_SEQ, value).apply()

    var lastSyncAt: Long
        get() = prefs.getLong(KEY_LAST_AT, 0)
        set(value) = prefs.edit().putLong(KEY_LAST_AT, value).apply()

    var lastStatus: String
        get() = prefs.getString(KEY_LAST_STATUS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_STATUS, value).apply()

    val hasToken: Boolean get() = prefs.contains(KEY_TOKEN)

    fun setToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(KEY_TOKEN).remove(KEY_TOKEN_IV).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_TOKEN_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    /** Ontsleuteld token, of null als er geen (bruikbaar) token is. */
    fun token(): String? {
        val data = prefs.getString(KEY_TOKEN, null) ?: return null
        val iv = prefs.getString(KEY_TOKEN_IV, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_ALIAS = "financetracker_sync_token"
        const val KEY_URL = "base_url"
        const val KEY_ON_START = "sync_on_start"
        const val KEY_SEQ = "last_seq"
        const val KEY_LAST_AT = "last_sync_at"
        const val KEY_LAST_STATUS = "last_status"
        const val KEY_TOKEN = "token_enc"
        const val KEY_TOKEN_IV = "token_iv"
    }
}
