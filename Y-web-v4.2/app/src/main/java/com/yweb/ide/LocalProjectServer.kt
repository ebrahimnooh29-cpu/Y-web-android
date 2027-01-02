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
    @Volatile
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

    private fun escapeHtml(raw: String): String {
        return raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 5000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return

                val method = parts[0].uppercase()
                val rawTarget = parts[1].substringBefore("?")
                val decoded = try {
                    URLDecoder.decode(rawTarget, "UTF-8")
                } catch (_: Exception) {
                    rawTarget
                }

                var acceptHeader = ""
                while (true) {
                    val line = reader.readLine()
                    if (line.isNullOrEmpty()) break
                    if (line.startsWith("Accept:", ignoreCase = true)) {
                        acceptHeader = line.substringAfter(":", "").trim()
                    }
                }

                val out = sock.getOutputStream()
                if (method == "OPTIONS") {
                    val headers = "HTTP/1.1 204 No Content\r\n" +
                        "Access-Control-Allow-Origin: *\r\n" +
                        "Access-Control-Allow-Methods: GET, POST, PUT, PATCH, DELETE, OPTIONS\r\n" +
                        "Access-Control-Allow-Headers: Content-Type\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(headers.toByteArray(Charsets.UTF_8))
                    out.flush()
                    return
                }

                val root = rootDir
                if (root == null || !root.exists()) {
                    writeResponse(out, 500, "Internal Server Error", "text/plain; charset=utf-8", "Project root missing")
                    return
                }

                val cleanRel = decoded.trimStart('/').replace("\\", "/")
                var target = if (cleanRel.isEmpty()) {
                    val htmlIdx = File(root, "index.html")
                    val phpIdx = File(root, "index.php")
                    if (htmlIdx.exists()) htmlIdx else if (phpIdx.exists()) phpIdx else htmlIdx
                } else {
                    File(root, cleanRel)
                }
                if (target.isDirectory) {
                    val idxHtml = File(target, "index.html")
                    val idxPhp = File(target, "index.php")
                    if (idxHtml.exists()) target = idxHtml
                    else if (idxPhp.exists()) target = idxPhp
                }

                val canonicalRoot = root.canonicalPath
                val canonicalTarget = target.canonicalPath
                if (canonicalTarget != canonicalRoot && !canonicalTarget.startsWith(canonicalRoot + File.separator)) {
                    writeResponse(out, 403, "Forbidden", "text/plain; charset=utf-8", "Access denied")
                    return
                }

                if (!target.exists() || !target.isFile) {
                    if (acceptHeader.contains("application/json", ignoreCase = true) || cleanRel.endsWith(".php", ignoreCase = true)) {
                        val safeRel = cleanRel.replace("\\", "\\\\").replace("\"", "\\\"")
                        writeResponse(out, 404, "Not Found", "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"404 Not Found: /$safeRel\"}")
                    } else {
                        writeResponse(out, 404, "Not Found", "text/plain; charset=utf-8", "404 Not Found: /$cleanRel")
                    }
                    return
                }

                val ext = target.extension.lowercase()
                if (ext == "php") {
                    val wantsJson = acceptHeader.contains("application/json", ignoreCase = true) ||
                        target.name.contains("api", ignoreCase = true)
                    if (wantsJson) {
                        val json = "{\"ok\":false,\"error\":\"الخادم المحلي المدمج لا ينفّذ PHP. فعّل وضع Termux PHP من زر ⚙ خادم أو زر Termux.\"}"
                        writeResponse(out, 501, "Not Implemented", "application/json; charset=utf-8", json)
                    } else {
                        val safeName = escapeHtml(target.name)
                        val html = "<!doctype html><html lang='ar' dir='rtl'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>" +
                            "<title>ملف PHP يحتاج خادم Termux</title>" +
                            "<style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#e2e8f0;padding:24px;text-align:center}" +
                            ".box{max-width:460px;margin:40px auto;background:#1e293b;padding:22px;border-radius:12px;border:1px solid #334155}" +
                            "code{background:#0b1120;padding:2px 6px;border-radius:5px;color:#38bdf8}</style></head>" +
                            "<body><div class='box'><h2>هذا ملف PHP (<code>$safeName</code>)</h2>" +
                            "<p>الخادم المدمج يعرض ملفات HTML/CSS/JS فقط ولا ينفّذ أكواد PHP.</p>" +
                            "<p>اضغط زر <strong>Termux</strong> في الأعلى أو <strong>⚙ خادم ← Termux PHP</strong> لتشغيل المشروع الحالي.</p>" +
                            "</div></body></html>"
                        writeResponse(out, 501, "Not Implemented", "text/html; charset=utf-8", html)
                    }
                    return
                }

                val mime = mimeFor(ext)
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

    private fun writeResponse(out: OutputStream, code: Int, reason: String, contentType: String, body: String) {
        val data = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${data.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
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
        "md" -> "text/markdown; charset=utf-8"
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
