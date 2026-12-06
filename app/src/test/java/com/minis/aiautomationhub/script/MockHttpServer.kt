package com.minis.aiautomationhub.script

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Минимальный HTTP/1.1 mock-сервер на raw-сокетах для JVM-тестов
 * (внешние сервисы не требуются). Маршруты: path -> (status, headers, body).
 */
class MockHttpServer {
    private val server = ServerSocket()
    @Volatile var running = true
    val routes = mutableMapOf<String, Triple<Int, Map<String, String>, String>>()
    val requests = mutableListOf<MockRequest>()

    data class MockRequest(val method: String, val path: String, val headers: Map<String, String>, val body: String)

    val port: Int get() = server.localPort

    fun start() {
        server.bind(InetSocketAddress("127.0.0.1", 0))
        val thread = Thread {
            while (running) {
                val client = try {
                    server.accept()
                } catch (e: Exception) {
                    break
                }
                handle(client)
            }
        }
        thread.isDaemon = true
        thread.start()
    }

    private fun handle(client: Socket) {
        try {
            // Читаем сырые байты: Content-Length задан в байтах, а тело может
            // содержать многобайтовый UTF-8 (кириллица) — чтение char'ами ломает синхронизацию.
            val input = client.getInputStream()
            val headerBuf = ByteArray(64 * 1024)
            var headerEnd = -1
            var total = 0
            while (headerEnd < 0 && total < headerBuf.size) {
                val r = input.read(headerBuf, total, headerBuf.size - total)
                if (r == -1) break
                total += r
                val s = String(headerBuf, 0, total, StandardCharsets.UTF_8)
                headerEnd = s.indexOf("\r\n\r\n")
            }
            if (headerEnd < 0) return
            val headerBytes = String(headerBuf, 0, headerEnd, StandardCharsets.UTF_8)
            val lines = headerBytes.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val path = parts.getOrNull(1) ?: "/"
            val headers = mutableMapOf<String, String>()
            var contentLength = 0
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val name = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    headers[name.lowercase()] = value
                    if (name.equals("Content-Length", ignoreCase = true)) {
                        contentLength = value.toIntOrNull() ?: 0
                    }
                }
            }
            // Тело: дочитываем оставшиеся байты после заголовков
            val alreadyRead = total - (headerEnd + 4)
            val bodyBytes = ByteArray(contentLength)
            var bodyRead = 0
            if (alreadyRead > 0) {
                val n = minOf(alreadyRead, contentLength)
                System.arraycopy(headerBuf, headerEnd + 4, bodyBytes, 0, n)
                bodyRead = n
            }
            while (bodyRead < contentLength) {
                val r = input.read(bodyBytes, bodyRead, contentLength - bodyRead)
                if (r == -1) break
                bodyRead += r
            }
            val body = String(bodyBytes, 0, bodyRead, StandardCharsets.UTF_8)
            requests.add(MockRequest(method, path, headers, body))

            val route = routes[path] ?: Triple(404, emptyMap(), "not found")
            val status = route.first
            val respHeaders = route.second
            val respBody = route.third.toByteArray(StandardCharsets.UTF_8)
            val out = client.getOutputStream()
            val sb = StringBuilder("HTTP/1.1 $status ${reason(status)}\r\n")
            sb.append("Content-Length: ${respBody.size}\r\n")
            sb.append("Connection: close\r\n")
            respHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
            sb.append("\r\n")
            out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
            out.write(respBody)
            out.flush()
        } catch (e: Exception) {
            // ignore
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        302 -> "Found"
        404 -> "Not Found"
        500 -> "Server Error"
        else -> "Status"
    }

    fun stop() {
        running = false
        try { server.close() } catch (_: Exception) {}
    }
}
