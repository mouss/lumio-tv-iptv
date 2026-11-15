package com.lumio.tv.vod

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Secours MX Player : quand le lecteur intégré lit l'image sans le son (format audio non pris en charge). */
object ExternalPlayer {

    /** Version Pro d'abord, sinon la version gratuite. */
    private val MX_PACKAGES = listOf("com.mxtech.videoplayer.pro", "com.mxtech.videoplayer.ad")

    /** Paquet MX Player installé, ou null : le bouton est alors masqué. */
    fun mxPlayerPackage(context: Context): String? = MX_PACKAGES.firstOrNull { pkg ->
        try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** Ouvre [url] dans MX Player. Toujours une adresse du [LocalRelay], jamais l'URL avec identifiants. */
    fun openInMxPlayer(context: Context, pkg: String, url: String, title: String): Boolean = try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(url), "video/*")
                .setPackage(pkg)
                .putExtra("title", title),
        )
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
