package com.lumio.tv.m3u

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL

sealed interface M3uOutcome<out T> {
    data class Ok<T>(val value: T) : M3uOutcome<T>
    data class Failed(val message: String) : M3uOutcome<Nothing>
}

/**
 * Téléchargement d'un fichier M3U lu en flux : le fichier n'est jamais gardé entier, ni en mémoire ni sur le disque.
 * Aucun journal ici : le lien contient les identifiants.
 */
object M3uHttp {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 30_000

    /** Octets reçus jusqu'ici (avant décompression éventuelle par le système). */
    fun interface ByteCounter {
        fun bytes(): Long
    }

    /** Ouvre le lien et passe le flux de caractères à [block], qui le lit au fil de l'eau. */
    suspend fun <T> read(url: String, block: (Reader, ByteCounter) -> T): M3uOutcome<T> = withContext(Dispatchers.IO) {
        val parsed = try {
            URL(url.trim())
        } catch (e: MalformedURLException) {
            return@withContext M3uOutcome.Failed("Lien invalide")
        }
        if (parsed.host.isNullOrBlank() || parsed.protocol !in setOf("http", "https")) {
            return@withContext M3uOutcome.Failed("Lien invalide")
        }
        val connection = try {
            parsed.openConnection() as HttpURLConnection
        } catch (e: IOException) {
            return@withContext M3uOutcome.Failed("Lien injoignable")
        }
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "LumioTV/0.5 (Android TV)")
            val code = connection.responseCode
            if (code !in 200..299) return@withContext M3uOutcome.Failed(httpMessage(code))
            val counting = CountingInputStream(connection.inputStream)
            InputStreamReader(counting, Charsets.UTF_8).use { reader ->
                M3uOutcome.Ok(block(reader) { counting.count })
            }
        } catch (e: IOException) {
            M3uOutcome.Failed("Lien injoignable ou coupé pendant le téléchargement")
        } catch (e: IllegalArgumentException) {
            M3uOutcome.Failed("Lien invalide")
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Vérifie qu'un lien renvoie bien une liste M3U, en ne lisant que son début.
     * Renvoie null si c'est le cas, sinon le message à afficher.
     */
    suspend fun check(url: String): String? {
        val outcome = read(url) { reader, _ ->
            val lines = BoundedLineReader(reader, 4 * 1024)
            var first: String? = null
            repeat(20) {
                if (first != null) return@repeat
                val line = lines.readLine() ?: return@repeat
                line.trim().removePrefix("\uFEFF").takeIf { it.isNotEmpty() }?.let { first = it }
            }
            first
        }
        return when (outcome) {
            is M3uOutcome.Failed -> outcome.message
            is M3uOutcome.Ok -> {
                val first = outcome.value
                when {
                    first == null -> "Le lien renvoie une liste vide (identifiants refusés ?)"
                    first.startsWith("#EXTM3U", ignoreCase = true) || first.startsWith("#EXTINF", ignoreCase = true) -> null
                    else -> "Ce lien ne renvoie pas une liste M3U"
                }
            }
        }
    }

    private fun httpMessage(code: Int): String = when (code) {
        401, 403 -> "Accès refusé (HTTP $code)"
        404 -> "Liste introuvable (HTTP 404)"
        // Les panneaux de type XUI refusent les identifiants avec un code non standard.
        in 512..599 -> if (code > 511) "Identifiants refusés (HTTP $code)" else "Erreur du serveur (HTTP $code)"
        in 500..511 -> "Erreur du serveur (HTTP $code)"
        else -> "Réponse inattendue (HTTP $code)"
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        @Volatile var count = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) count++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) count += it }
    }
}
