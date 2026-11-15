package com.lumio.tv.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stockage chiffré du compte : AES-GCM avec une clé du Keystore Android,
 * qui ne quitte jamais la box. Seul le texte chiffré est écrit sur le disque.
 */
class AccountStore(context: Context) {

    private val prefs = context.getSharedPreferences("lumio_secure", Context.MODE_PRIVATE)

    fun hasAccount(): Boolean = prefs.contains(KEY_ACCOUNT)

    fun load(): XtreamAccount? {
        val blob = prefs.getString(KEY_ACCOUNT, null) ?: return null
        return try {
            val json = JSONObject(decrypt(blob))
            XtreamAccount(
                server = json.getString("server"),
                username = json.getString("username"),
                password = json.getString("password"),
                expiresAt = if (json.isNull("expiresAt")) null else json.getLong("expiresAt"),
            )
        } catch (e: Exception) {
            // Clé perdue ou données corrompues : on repart sans compte.
            prefs.edit().remove(KEY_ACCOUNT).commit()
            null
        }
    }

    fun save(account: XtreamAccount) {
        val json = JSONObject()
            .put("server", account.server)
            .put("username", account.username)
            .put("password", account.password)
            .put("expiresAt", account.expiresAt ?: JSONObject.NULL)
        prefs.edit().putString(KEY_ACCOUNT, encrypt(json.toString())).commit()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(blob: String): String {
        val bytes = Base64.decode(blob, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, bytes, 0, GCM_IV_BYTES),
        )
        val plain = cipher.doFinal(bytes, GCM_IV_BYTES, bytes.size - GCM_IV_BYTES)
        return String(plain, Charsets.UTF_8)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "lumio_account_key"
        const val KEY_ACCOUNT = "account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
