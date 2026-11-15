package com.lumio.tv.xtream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.net.URLEncoder

/**
 * GET HTTP vers un serveur Xtream.
 * Aucun journal ici : les URL contiennent l'identifiant et le mot de passe.
 */
internal object XtreamHttp {

    sealed interface Response {
        data class Ok(val body: String) : Response
        data class HttpError(val code: Int, val body: String) : Response
        data object Unreachable : Response
        data object InvalidUrl : Response
    }

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    /** Construit `{server}/player_api.php?username=…&password=…[&params]`. */
    fun playerApiUrl(server: String, username: String, password: String, params: String = ""): String =
        "$server/player_api.php?username=${enc(username)}&password=${enc(password)}" +
            if (params.isEmpty()) "" else "&$params"

    suspend fun get(urlString: String, maxChars: Int): Response = withContext(Dispatchers.IO) {
        val url = try {
            URL(urlString)
        } catch (e: MalformedURLException) {
            return@withContext Response.InvalidUrl
        }
        if (url.host.isNullOrBlank()) return@withContext Response.InvalidUrl

        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (e: IOException) {
            return@withContext Response.Unreachable
        }
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "LumioTV/0.4 (Android TV)")
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code in 200..299) {
                Response.Ok(readLimited(connection.inputStream, maxChars))
            } else {
                Response.HttpError(code, connection.errorStream?.let { readLimited(it, maxChars) }.orEmpty())
            }
        } catch (e: IOException) {
            Response.Unreachable
        } catch (e: IllegalArgumentException) {
            Response.InvalidUrl
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(stream: InputStream, maxChars: Int): String =
        stream.bufferedReader().use { reader ->
            val buffer = CharArray(maxChars)
            var total = 0
            while (total < buffer.size) {
                val n = reader.read(buffer, total, buffer.size - total)
                if (n < 0) break
                total += n
            }
            String(buffer, 0, total)
        }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
