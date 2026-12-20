package com.lumio.tv.account

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compte enregistré sur la box : Xtream ou lien M3U.
 * Ne jamais passer un compte à un journal : il contient les identifiants.
 */
sealed interface Account

/** Compte Xtream (serveur, identifiant, mot de passe). */
data class XtreamAccount(
    val server: String,
    val username: String,
    val password: String,
    /** Date d'expiration en secondes Unix, null si le serveur n'en donne pas. */
    val expiresAt: Long?,
) : Account {
    override fun toString(): String = "XtreamAccount(***)"
}

/** Compte défini par un lien M3U. Le lien contient souvent les identifiants. */
data class M3uAccount(val url: String) : Account {
    override fun toString(): String = "M3uAccount(***)"
}

/** « expire le JJ/MM/AAAA » ou « sans date d'expiration ». */
fun XtreamAccount.expiryLabel(): String =
    expiresAt?.let { "expire le " + SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(it * 1000)) }
        ?: "sans date d'expiration"

/** Compte enregistré avec son identifiant (qui nomme ses fichiers : cache, favoris, reprises, langues). */
data class StoredAccount(val id: String, val account: Account)

/**
 * Nom affiché d'un compte : son rang dans la liste (1, 2…), type et adresse du serveur,
 * jamais l'identifiant, le mot de passe ni le reste du lien M3U.
 */
fun StoredAccount.label(number: Int): String {
    val host = when (val a = account) {
        is XtreamAccount -> hostOf(a.server)
        is M3uAccount -> hostOf(a.url)
    }
    val type = if (account is XtreamAccount) "Xtream" else "M3U"
    return "Compte $number · $type" + (host?.let { " · $it" } ?: "")
}

private fun hostOf(address: String): String? {
    val withScheme = if ("://" in address) address else "http://$address"
    return runCatching { java.net.URI(withScheme.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }
}
