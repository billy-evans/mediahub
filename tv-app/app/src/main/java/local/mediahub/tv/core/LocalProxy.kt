package local.mediahub.tv.core

import android.util.Log
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.Request

/**
 * A tiny loopback HTTP proxy that lends the session cookie to libVLC.
 *
 * ExoPlayer uses the app's OkHttp client and therefore presents `mh_session`
 * on every stream request. libVLC has no such client and cannot be given one,
 * so on the compatibility path the server answers 401 and the film never
 * starts. VLC is pointed at 127.0.0.1 instead; this proxy forwards each request
 * through the cookie-aware OkHttp client and streams the response straight
 * back, ranges and all, so seeking keeps working.
 *
 * It binds to localhost only and only ever forwards to the configured server.
 */
class LocalProxy(private val api: ApiClient) {

    private val client = api.http.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var port: Int = 0

    /** Starts the proxy on first use and returns its port. */
    @Synchronized
    fun start(): Int {
        if (port != 0) return port
        val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        serverSocket = socket
        port = socket.localPort
        thread(isDaemon = true, name = "mh-stream-proxy") {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: Exception) {
                    break
                }
                runCatching { serve(client) }
                    .onFailure { Log.d("MediaHub", "proxy connection ended: ${it.message}") }
                runCatching { client.close() }
            }
        }
        return port
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = 0
    }

    /** Rewrites a server URL onto the loopback port, preserving path and query. */
    fun localUrl(absoluteUrl: String): String {
        val schemeEnd = absoluteUrl.indexOf("://")
        val pathStart = if (schemeEnd >= 0) absoluteUrl.indexOf('/', schemeEnd + 3) else -1
        val path = if (pathStart >= 0) absoluteUrl.substring(pathStart) else "/"
        return "http://${InetAddress.getLoopbackAddress().hostAddress}:${start()}$path"
    }

    private fun serve(socket: Socket) {
        socket.soTimeout = 20_000
        val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1]

        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }

        val builder = Request.Builder()
            .url(api.absolute(path))
            // Range is what makes seeking work; identity encoding keeps the
            // byte offsets honest so Content-Range stays meaningful.
            .header("Accept-Encoding", "identity")
        headers["range"]?.let { builder.header("Range", it) }
        headers["user-agent"]?.let { builder.header("User-Agent", it) }
        headers["if-range"]?.let { builder.header("If-Range", it) }
        if (method == "HEAD") builder.head() else builder.get()

        client.newCall(builder.build()).execute().use { response ->
            val out = socket.getOutputStream()
            val head = StringBuilder()
            head.append("HTTP/1.1 ").append(response.code).append(' ')
                .append(response.message.ifBlank { "OK" }).append("\r\n")
            listOf("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges").forEach { name ->
                response.header(name)?.let { head.append(name).append(": ").append(it).append("\r\n") }
            }
            if (response.header("Content-Length") == null) {
                // No length to declare: closing the socket ends the body, which
                // every HTTP client understands.
                head.append("Connection: close\r\n")
            }
            head.append("\r\n")
            out.write(head.toString().toByteArray())
            out.flush()

            if (method != "HEAD") {
                val body = response.body?.byteStream()
                body?.use { copy(it, out) }
            }
            out.flush()
        }
    }

    private fun copy(input: InputStream, out: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, read)
            out.flush()
        }
    }

    private fun readLine(input: InputStream): String? {
        val builder = StringBuilder()
        val one = ByteArray(1)
        while (true) {
            val read = input.read(one)
            if (read <= 0) return if (builder.isEmpty()) null else builder.toString()
            val ch = one[0].toInt()
            if (ch == '\n'.code) return builder.toString().trimEnd('\r')
            builder.append(ch.toChar())
        }
    }
}
