package com.lumio.tv.vod

import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Relais HTTP local pour MX Player : MX reçoit `http://127.0.0.1:port/v/<jeton>.mkv`,
 * sans identifiants, et le relais va chercher le vrai flux. Ainsi ni Android ni MX Player
 * n'écrivent les identifiants dans logcat.
 *
 * - Écoute uniquement sur 127.0.0.1 (inaccessible depuis le réseau).
 * - Jeton aléatoire de 128 bits par film, valable 12 h.
 * - Les requêtes « Range » sont transmises : l'avance rapide fonctionne dans MX Player.
 * - Aucun journal.
 */
object LocalRelay {

    private class Target(val url: String, val expiresAt: Long)

    private const val TOKEN_TTL_MS = 12 * 60 * 60 * 1000L
    private const val BUFFER_BYTES = 64 * 1024

    private val targets = ConcurrentHashMap<String, Target>()
    private val executor = Executors.newCachedThreadPool()
    private val random = SecureRandom()
    @Volatile private var server: ServerSocket? = null

    /** Connexions en cours de relais (utilisé par [RelayService] pour savoir quand s'arrêter). */
    val activeConnections = AtomicInteger(0)
    @Volatile var lastActivityAt: Long = 0L
        private set

    /** Publie [realUrl] et renvoie l'adresse locale à donner à MX Player. */
    @Synchronized
    fun publish(realUrl: String, extension: String): String {
        val socket = server?.takeUnless { it.isClosed } ?: ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also {
            server = it
            executor.execute { acceptLoop(it) }
        }
        val now = System.currentTimeMillis()
        targets.values.removeIf { it.expiresAt < now }
        val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        targets[token] = Target(realUrl, now + TOKEN_TTL_MS)
        lastActivityAt = now
        return "http://127.0.0.1:${socket.localPort}/v/$token.$extension"
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: IOException) {
                return
            }
            executor.execute { handle(client) }
        }
    }

    private fun handle(client: Socket) {
        activeConnections.incrementAndGet()
        lastActivityAt = System.currentTimeMillis()
        var upstream: HttpURLConnection? = null
        try {
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()
            val requestLine = readLine(input) ?: return
            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }

            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0).orEmpty()
            val token = parts.getOrNull(1).orEmpty().removePrefix("/v/").substringBefore('.')
            val target = targets[token]?.takeIf { it.expiresAt > System.currentTimeMillis() }
            if (target == null || (method != "GET" && method != "HEAD")) {
                writeHead(output, 404, "Not Found", mapOf("Content-Length" to "0"))
                return
            }

            upstream = (URL(target.url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                headers["range"]?.let { setRequestProperty("Range", it) }
            }
            val code = upstream.responseCode
            val responseHeaders = linkedMapOf(
                "Content-Type" to (upstream.contentType ?: "video/*"),
                "Accept-Ranges" to "bytes",
            )
            upstream.contentLengthLong.takeIf { it >= 0 }?.let { responseHeaders["Content-Length"] = it.toString() }
            upstream.getHeaderField("Content-Range")?.let { responseHeaders["Content-Range"] = it }
            writeHead(output, code, upstream.responseMessage ?: "OK", responseHeaders)

            if (method == "GET" && code in 200..299) {
                copy(upstream.inputStream, output)
            }
            output.flush()
        } catch (e: IOException) {
            // Fréquent et normal : MX Player ferme la connexion quand on avance ou recule.
        } finally {
            upstream?.disconnect()
            runCatching { client.close() }
            lastActivityAt = System.currentTimeMillis()
            activeConnections.decrementAndGet()
        }
    }

    private fun writeHead(output: OutputStream, code: Int, message: String, headers: Map<String, String>) {
        val head = StringBuilder("HTTP/1.1 $code $message\r\n")
        headers.forEach { (name, value) -> head.append(name).append(": ").append(value).append("\r\n") }
        head.append("Connection: close\r\n\r\n")
        output.write(head.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(BUFFER_BYTES)
        input.use {
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                output.write(buffer, 0, n)
                lastActivityAt = System.currentTimeMillis()
            }
        }
    }

    /** Lit une ligne terminée par CRLF (en-têtes HTTP en ASCII). */
    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.isEmpty()) null else line.toString()
            if (b == '\n'.code) return line.toString().trimEnd('\r')
            if (line.length > 8192) return null
            line.append(b.toChar())
        }
    }
}
