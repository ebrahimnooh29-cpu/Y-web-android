package com.yweb.ide

import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LocalProjectServer(
    private val preferredPort: Int = 18080,
    private val onError: ((String) -> Unit)? = null
) {
    private var serverSocket: ServerSocket? = null
    private var rootDir: File? = null
    private val running = AtomicBoolean(false)
    private var acceptThread: Thread? = null
    private var pool: ExecutorService? = null

    val isRunning: Boolean
        get() = running.get() && serverSocket?.isClosed == false

    var port: Int = preferredPort
        private set

    val baseUrl: String
        get() = "http://127.0.0.1:$port"

    fun setRoot(dir: File) {
        rootDir = dir
    }

    @Synchronized
    fun start(dir: File): Boolean {
        rootDir = dir
        if (isRunning) return true
        stop()

        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), preferredPort))
            }
        } catch (_: Exception) {
            try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
                }
            } catch (e: Exception) {
                onError?.invoke("تعذّر تشغيل الخادم المحلي المدمج: ${e.message}")
                return false
            }
        }

        serverSocket = socket
        port = socket.localPort
        running.set(true)
        pool = Executors.newCachedThreadPool()

        acceptThread = Thread {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    pool?.execute { handleClient(client) }
                } catch (e: Exception) {
                    if (running.get()) {
                        onError?.invoke("خطأ في قبول اتصال الخادم: ${e.message}")
                    }
                    break
                }
            }
        }.apply {
            isDaemon = true
            name = "YwebLocalServer"
            start()
        }
        return true
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        pool?.shutdownNow()
        pool = null
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return

                val rawTarget = parts[1].substringBefore("?")
                val decoded = try {
                    URLDecoder.decode(rawTarget, "UTF-8")
                } catch (_: Exception) {
                    rawTarget
                }

                while (true) {
                    val line = reader.readLine()
                    if (line.isNullOrEmpty()) break
                }

                val root = rootDir
                val out = sock.getOutputStream()
                if (root == null || !root.exists()) {
                    writeTextResponse(out, 500, "Internal Server Error", "Project root missing")
                    return
                }

                val cleanRel = decoded.trimStart('/').replace("\\", "/")
                var target = if (cleanRel.isEmpty()) File(root, "index.html") else File(root, cleanRel)
                if (target.isDirectory) {
                    val idx = File(target, "index.html")
                    if (idx.exists()) target = idx
                }

                val canonicalRoot = root.canonicalPath
                val canonicalTarget = target.canonicalPath
                if (!canonicalTarget.startsWith(canonicalRoot)) {
                    writeTextResponse(out, 403, "Forbidden", "Access denied")
                    return
                }

                if (!target.exists() || !target.isFile) {
                    writeTextResponse(out, 404, "Not Found", "404 Not Found: /$cleanRel")
                    return
                }

                val mime = mimeFor(target.extension.lowercase())
                val bytes = BufferedInputStream(target.inputStream()).use { it.readBytes() }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mime\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Access-Control-Allow-Origin: *\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.UTF_8))
                out.write(bytes)
                out.flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeTextResponse(out: OutputStream, code: Int, reason: String, body: String) {
        val data = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${data.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(data)
        out.flush()
    }

    private fun mimeFor(ext: String): String = when (ext) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "xml" -> "application/xml; charset=utf-8"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        else -> "text/plain; charset=utf-8"
    }

    companion object {
        fun isTcpPortReachable(host: String, port: Int, timeoutMs: Int = 700): Boolean {
            return try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
