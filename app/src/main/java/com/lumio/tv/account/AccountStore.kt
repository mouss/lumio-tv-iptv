package com.lumio.tv.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stockage chiffré des comptes (étape 16 : plusieurs comptes, un actif) : AES-GCM avec une clé du Keystore Android,
 * qui ne quitte jamais la box. Seul le texte chiffré est écrit sur le disque.
 */
class AccountStore(context: Context) {

    private val prefs = context.getSharedPreferences("lumio_secure", Context.MODE_PRIVATE)

    /** Compte actif présent. */
    fun hasAccount(): Boolean = activeId() != null

    /** Compte Xtream actif ; null s'il n'y en a pas ou si le compte actif est un lien M3U. */
    fun load(): XtreamAccount? = loadAccount() as? XtreamAccount

    /** Compte actif, Xtream ou M3U. */
    fun loadAccount(): Account? {
        val id = activeId() ?: return null
        return accounts().firstOrNull { it.id == id }?.account
    }

    /** Identifiant du compte actif (« 1 », « 2 »…), jamais secret : il nomme les fichiers du compte. */
    @Synchronized
    fun activeId(): String? = read()?.optString("active")?.takeIf { it.isNotEmpty() }

    /** Tous les comptes enregistrés, dans l'ordre d'ajout. */
    @Synchronized
    fun accounts(): List<StoredAccount> {
        val list = read()?.optJSONArray("accounts") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val json = list.getJSONObject(i)
            runCatching { StoredAccount(json.getString("id"), fromJson(json)) }.getOrNull()
        }
    }

    /** Ajoute un compte (sans le rendre actif, sauf si c'est le premier) et rend son identifiant. */
    @Synchronized
    fun add(account: Account): String {
        val root = read() ?: JSONObject().put("nextId", 1).put("accounts", JSONArray())
        val id = root.optInt("nextId", 1).toString()
        root.put("nextId", id.toInt() + 1)
        root.getJSONArray("accounts").put(toJson(account).put("id", id))
        if (root.optString("active").isEmpty()) root.put("active", id)
        write(root)
        return id
    }

    @Synchronized
    fun setActive(id: String) {
        val root = read() ?: return
        if (accounts().none { it.id == id }) return
        write(root.put("active", id))
    }

    /** Retire un compte. S'il était actif, aucun compte ne l'est plus : à l'appelant d'en choisir un. */
    @Synchronized
    fun remove(id: String) {
        val root = read() ?: return
        val list = root.getJSONArray("accounts")
        val kept = JSONArray()
        for (i in 0 until list.length()) list.getJSONObject(i).let { if (it.getString("id") != id) kept.put(it) }
        root.put("accounts", kept)
        if (root.optString("active") == id) root.put("active", "")
        write(root)
    }

    /**
     * Version d'avant l'étape 16 : un seul compte sous une autre clé.
     * Il devient le compte « 1 » ; rend son identifiant pour que ses fichiers soient renommés.
     */
    @Synchronized
    fun migrateSingleAccount(): String? {
        val blob = prefs.getString(KEY_LEGACY_ACCOUNT, null) ?: return null
        if (prefs.contains(KEY_ACCOUNTS)) {
            prefs.edit().remove(KEY_LEGACY_ACCOUNT).commit()
            return null
        }
        val legacy = runCatching { JSONObject(decrypt(blob)) }.getOrNull()
        prefs.edit().remove(KEY_LEGACY_ACCOUNT).commit()
        legacy ?: return null
        val root = JSONObject().put("nextId", 2).put("active", "1")
            .put("accounts", JSONArray().put(legacy.put("id", "1")))
        write(root)
        return "1"
    }

    private fun read(): JSONObject? {
        val blob = prefs.getString(KEY_ACCOUNTS, null) ?: return null
        return try {
            JSONObject(decrypt(blob))
        } catch (e: Exception) {
            // Clé perdue ou données corrompues : on repart sans compte.
            prefs.edit().remove(KEY_ACCOUNTS).commit()
            null
        }
    }

    private fun write(root: JSONObject) {
        prefs.edit().putString(KEY_ACCOUNTS, encrypt(root.toString())).commit()
    }

    private fun fromJson(json: JSONObject): Account =
        if (json.optString("type") == TYPE_M3U) {
            M3uAccount(json.getString("url"))
        } else {
            XtreamAccount(
                server = json.getString("server"),
                username = json.getString("username"),
                password = json.getString("password"),
                expiresAt = if (json.isNull("expiresAt")) null else json.getLong("expiresAt"),
            )
        }

    private fun toJson(account: Account): JSONObject = when (account) {
        is XtreamAccount -> JSONObject()
            .put("type", TYPE_XTREAM)
            .put("server", account.server)
            .put("username", account.username)
            .put("password", account.password)
            .put("expiresAt", account.expiresAt ?: JSONObject.NULL)
        is M3uAccount -> JSONObject()
            .put("type", TYPE_M3U)
            .put("url", account.url)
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
        const val KEY_LEGACY_ACCOUNT = "account"
        const val KEY_ACCOUNTS = "accounts"
        const val TYPE_XTREAM = "xtream"
        const val TYPE_M3U = "m3u"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
    }
}
