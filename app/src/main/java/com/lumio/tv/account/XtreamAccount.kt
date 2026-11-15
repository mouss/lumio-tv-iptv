package com.lumio.tv.account

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compte Xtream enregistré sur la box.
 * Ne jamais passer cet objet à un journal : il contient les identifiants.
 */
data class XtreamAccount(
    val server: String,
    val username: String,
    val password: String,
    /** Date d'expiration en secondes Unix, null si le serveur n'en donne pas. */
    val expiresAt: Long?,
) {
    override fun toString(): String = "XtreamAccount(***)"
}

/** « expire le JJ/MM/AAAA » ou « sans date d'expiration ». */
fun XtreamAccount.expiryLabel(): String =
    expiresAt?.let { "expire le " + SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(it * 1000)) }
        ?: "sans date d'expiration"
