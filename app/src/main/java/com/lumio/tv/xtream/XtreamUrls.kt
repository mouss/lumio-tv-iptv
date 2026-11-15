package com.lumio.tv.xtream

import com.lumio.tv.account.XtreamAccount
import java.net.URLEncoder

object XtreamUrls {

    /** Format des flux du Direct : « ts » ou « m3u8 » (choix noté dans le Log de PLAN.md). */
    const val LIVE_EXTENSION = "ts"

    /** URL d'une chaîne. Elle contient les identifiants : ne jamais la journaliser ni l'afficher. */
    fun live(account: XtreamAccount, streamId: Long, extension: String = LIVE_EXTENSION): String =
        "${account.server}/live/${seg(account.username)}/${seg(account.password)}/$streamId.$extension"

    /** URL d'un film. Elle contient les identifiants : ne jamais la journaliser ni l'afficher. */
    fun movie(account: XtreamAccount, streamId: Long, extension: String): String =
        "${account.server}/movie/${seg(account.username)}/${seg(account.password)}/$streamId.$extension"

    /** URL d'un épisode. Elle contient les identifiants : ne jamais la journaliser ni l'afficher. */
    fun episode(account: XtreamAccount, episodeId: Long, extension: String): String =
        "${account.server}/series/${seg(account.username)}/${seg(account.password)}/$episodeId.$extension"

    private fun seg(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
