package com.lumio.tv.m3u

import com.lumio.tv.account.M3uAccount

/**
 * Les URL des flux d'un M3U de type Xtream contiennent l'identifiant et le mot de passe
 * (`http://serveur/live/IDENTIFIANT/MOTDEPASSE/123.ts`), les mêmes que ceux du lien M3U.
 * Avant d'enregistrer une URL dans la base, on les remplace par des marqueurs ;
 * ils sont remis au moment de la lecture, depuis le compte chiffré.
 */
class M3uCredentials private constructor(private val username: String, private val password: String) {

    /** URL sans identifiants, à enregistrer. */
    fun strip(url: String): String =
        if (username.isEmpty() || password.isEmpty()) url
        else url.replace("/$username/$password/", "/$USER_MARK/$PASS_MARK/")

    /** URL jouable. Elle contient les identifiants : jamais journalisée ni affichée. */
    fun resolve(stored: String): String =
        stored.replace(USER_MARK, username).replace(PASS_MARK, password)

    override fun toString(): String = "M3uCredentials(***)"

    companion object {
        // Les accolades ne sont pas permises telles quelles dans une URL : pas de confusion possible.
        private const val USER_MARK = "{lumio-user}"
        private const val PASS_MARK = "{lumio-pass}"

        /** `…/get.php?username=…&password=…` → identifiants tels qu'écrits dans le lien. */
        fun of(account: M3uAccount): M3uCredentials {
            val query = account.url.substringAfter('?', "").substringBefore('#')
            val params = query.split('&').mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null else part.substring(0, eq).lowercase() to part.substring(eq + 1)
            }.toMap()
            return M3uCredentials(params["username"].orEmpty(), params["password"].orEmpty())
        }
    }
}
