package com.todoforce.app.net

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** 极简 HTTP 响应。 */
data class HttpResponse(
    val status: Int = 200,
    val contentType: String = "application/json; charset=utf-8",
    val body: String = "",
) {
    val statusText: String
        get() = when (status) {
            200 -> "OK"
            201 -> "Created"
            202 -> "Accepted"
            204 -> "No Content"
            400 -> "Bad Request"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            500 -> "Internal Server Error"
            else -> "OK"
        }
}

/**
 * N2/N5：局域网极简 HTTP 服务（ServerSocket，无第三方依赖）。
 * 只处理短请求：读请求行 + 头 + Content-Length 正文，处理完即关闭连接。
 */
class LocalHttpServer(
    private val port: Int,
    private val handler: (method: String, path: String, body: String) -> HttpResponse,
) {

    private var serverSocket: ServerSocket? = null
    private var worker: Thread? = null

    val isRunning: Boolean get() = serverSocket?.isClosed == false

    fun start(): Boolean {
        if (isRunning) return true
        return try {
            val socket = ServerSocket(port)
            socket.reuseAddress = true
            serverSocket = socket
            worker = thread(isDaemon = true, name = "todoforce-http") {
                while (!socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (e: Exception) {
                        break
                    }
                    runCatching { handleClient(client) }
                        .onFailure { Log.w(TAG, "handle client failed", it) }
                    runCatching { client.close() }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "start failed on port $port", e)
            serverSocket = null
            false
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        worker = null
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = 8000
        val input = BufferedInputStream(client.getInputStream())

        // V2.2：按字节读取请求头，正文按 Content-Length 精确读字节（修复中文 UTF-8 按字符读导致阻塞/截断）
        val headerBytes = ByteArrayOutputStream()
        var match = 0
        while (match < 4) {
            val b = input.read()
            if (b == -1) break
            headerBytes.write(b)
            match = when {
                b == '\r'.code && (match == 0 || match == 2) -> match + 1
                b == '\n'.code && (match == 1 || match == 3) -> match + 1
                else -> 0
            }
        }
        val headerText = headerBytes.toString(Charsets.UTF_8.name())
        val headerLines = headerText.split("\r\n")
        val requestLine = headerLines.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1]

        var contentLength = 0
        headerLines.drop(1).forEach { header ->
            val idx = header.indexOf(':')
            if (idx > 0 && header.substring(0, idx).trim().equals("Content-Length", true)) {
                contentLength = header.substring(idx + 1).trim().toIntOrNull() ?: 0
            }
        }
        val body = if (contentLength > 0) {
            val bytes = ByteArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val count = input.read(bytes, read, contentLength - read)
                if (count <= 0) break
                read += count
            }
            String(bytes, 0, read, Charsets.UTF_8)
        } else {
            ""
        }

        val response = runCatching { handler(method, path, body) }
            .getOrElse {
                Log.e(TAG, "handler failed", it)
                HttpResponse(500, body = """{"error":"internal error"}""")
            }
        writeResponse(client, response)
    }

    private fun writeResponse(client: Socket, response: HttpResponse) {
        val payload = response.body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ${response.status} ${response.statusText}\r\n")
            append("Content-Type: ${response.contentType}\r\n")
            append("Content-Length: ${payload.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        client.getOutputStream().apply {
            write(header.toByteArray(Charsets.UTF_8))
            write(payload)
            flush()
        }
    }

    private companion object {
        const val TAG = "LocalHttpServer"
    }
}
