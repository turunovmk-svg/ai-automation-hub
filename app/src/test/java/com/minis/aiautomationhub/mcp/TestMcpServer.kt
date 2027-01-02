package com.minis.aiautomationhub.mcp

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.EOFException
import java.nio.charset.StandardCharsets
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

/**
 * Встроенный тестовый MCP-сервер для интеграционных тестов.
 *
 * Реализует минимальный набор MCP методов:
 * - initialize → возвращает InitializeResult
 * - notifications/initialized → подтверждение
 * - tools/list → возвращает список инструментов
 * - tools/call → возвращает результат вызова
 *
 * Сервер проверяет Bearer токен в заголовке Authorization, если задан expectedBearerToken.
 * Не используется в продакшене — только для тестов.
 */
class TestMcpServer private constructor(
    private val port: Int,
    private val expectedBearerToken: String?,
    private val tools: List<InternalTestMcpTool>
) {

    private val serverSocket: ServerSocket = ServerSocket(port)
    private val running = AtomicBoolean(true)
    private val toolCallCount = java.util.concurrent.atomic.AtomicInteger(0)

    internal fun toolCallCountForTest(): Int = toolCallCount.get()
    // The accept loop blocks on ServerSocket.accept(); request handlers must run on other threads.
    private val executor = Executors.newCachedThreadPool()

    private data class InternalTestMcpTool(
        val name: String,
        val description: String?,
        val inputSchema: Map<String, Any>,
        val resultIsError: Boolean,
        val resultText: String?
    )

    init {
        executor.execute { acceptLoop() }
    }

    private fun acceptLoop() {
        while (running.get()) {
            try {
                val client = serverSocket.accept()
                executor.execute {
                    try {
                        handleClient(client)
                    } catch (error: Exception) {
                        // Keep fixture failures visible in the JUnit/Gradle logs instead
                        // of silently closing the socket and surfacing only "unexpected end of stream".
                        System.err.println(
                            "TestMcpServer handler failure: ${error.javaClass.simpleName}: ${error.message}"
                        )
                        runCatching { client.close() }
                    }
                }
            } catch (e: Exception) {
                if (running.get()) throw e
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.use {
            val input = BufferedInputStream(client.getInputStream())
            val requestLine = readHttpLine(input) ?: return
            if (!requestLine.startsWith("POST")) {
                sendError(client, 405, "Method Not Allowed")
                return
            }

            // Read headers
            var contentLength = 0
            var authHeader: String? = null
            var line: String?
            while (true) {
                line = readHttpLine(input)
                if (line.isNullOrBlank()) break
                // HTTP header names are case-insensitive; do not make the test
                // server depend on the exact casing chosen by OkHttp.
                val headerName = line.substringBefore(':').trim()
                val headerValue = line.substringAfter(':', "").trim()
                when {
                    headerName.equals("Content-Length", ignoreCase = true) -> {
                        contentLength = headerValue.toIntOrNull() ?: 0
                    }
                    headerName.equals("Authorization", ignoreCase = true) -> {
                        authHeader = headerValue
                    }
                }
            }

            System.err.println(
                "TestMcpServer request: line=${requestLine}, contentLength=${contentLength}, authPresent=${authHeader != null}"
            )

            // Check bearer token
            if (expectedBearerToken != null) {
                val expected = "Bearer $expectedBearerToken"
                if (authHeader != expected) {
                    sendError(client, 401, "Unauthorized")
                    return
                }
            }

            // Read body
            val body = if (contentLength > 0) {
                val bytes = ByteArray(contentLength)
                var offset = 0
                while (offset < bytes.size) {
                    val count = input.read(bytes, offset, bytes.size - offset)
                    if (count < 0) {
                        throw EOFException(
                            "Unexpected end of MCP request body: expected ${bytes.size} bytes, received ${offset}"
                        )
                    }
                    offset += count
                }
                String(bytes, StandardCharsets.UTF_8)
            } else ""

            // Parse JSON-RPC
            val response = try {
                val obj = org.json.JSONObject(body)
                val method = obj.optString("method", null)
                val id = obj.opt("id")
                val params = obj.optJSONObject("params")

                when (method) {
                    "initialize" -> {
                        JSONObject().apply {
                            put("jsonrpc", "2.0")
                            put("id", id)
                            put("result", JSONObject().apply {
                                put("protocolVersion", "2024-11-05")
                                put("serverInfo", JSONObject().apply {
                                    put("name", "Test MCP Server")
                                    put("version", "1.0.0")
                                })
                                put("capabilities", JSONObject().apply {
                                    put("tools", JSONObject())
                                })
                            })
                        }
                    }
                    "notifications/initialized" -> null // no response for notification
                    "tools/list" -> {
                        JSONObject().apply {
                            put("jsonrpc", "2.0")
                            put("id", id)
                            put("result", JSONObject().apply {
                                put("tools", JSONArray().apply {
                                    tools.forEach { tool ->
                                        put(JSONObject().apply {
                                            put("name", tool.name)
                                            tool.description?.let { put("description", it) }
                                            put("inputSchema", org.json.JSONObject(tool.inputSchema))
                                        })
                                    }
                                })
                            })
                        }
                    }
                    "tools/call" -> {
                        toolCallCount.incrementAndGet()
                        val toolName = params?.optString("name", null)
                        val args = params?.optJSONObject("arguments")?.toMap() ?: emptyMap()
                        val tool = tools.find { it.name == toolName }
                        if (tool == null) {
                            JSONObject().apply {
                                put("jsonrpc", "2.0")
                                put("id", id)
                                put("error", JSONObject().apply {
                                    put("code", -32602)
                                    put("message", "Unknown tool: $toolName")
                                })
                            }
                        } else {
                            JSONObject().apply {
                                put("jsonrpc", "2.0")
                                put("id", id)
                                put("result", JSONObject().apply {
                                    put("content", JSONArray().apply {
                                        put(JSONObject().apply {
                                            put("type", "text")
                                            put("text", tool.resultText ?: "Result from ${tool.name} with args: $args")
                                        })
                                    })
                                    put("isError", tool.resultIsError)
                                })
                            }
                        }
                    }
                    else -> {
                        JSONObject().apply {
                            put("jsonrpc", "2.0")
                            put("id", id)
                            put("error", JSONObject().apply {
                                put("code", -32601)
                                put("message", "Method not found: $method")
                            })
                        }
                    }
                }
            } catch (e: Exception) {
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", org.json.JSONObject.NULL)
                    put("error", JSONObject().apply {
                        put("code", -32700)
                        put("message", "Parse error: ${e.message}")
                    })
                }
            }

            if (response != null) {
                val responseBody = response.toString()
                val responseBytes = responseBody.toByteArray(StandardCharsets.UTF_8)
                // Never print response bodies: fixtures may contain secret-bearing test values.
                System.err.println("TestMcpServer response: status=200, bytes=${responseBytes.size}")
                val responseHeaders =
                    "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${responseBytes.size}\r\nConnection: close\r\n\r\n"
                        .toByteArray(StandardCharsets.US_ASCII)
                val completeResponse = responseHeaders + responseBytes
                // Send the complete framed response in one write before half-closing
                // the socket. This avoids the fixture closing the stream between
                // the HTTP headers and body, which can surface as OkHttp EOF failures.
                client.getOutputStream().write(completeResponse)
                client.getOutputStream().flush()
                client.shutdownOutput()
            } else {
                // Notification - just acknowledge
                client.getOutputStream().use { output: OutputStream ->
                    // The fixture closes this socket after responding. Advertise that
                    // explicitly so OkHttp never reuses the closed notification socket
                    // for the next tools/list or tools/call request.
                    output.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                    output.flush()
                }
            }
        }
    }

    private fun readHttpLine(input: InputStream): String? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value < 0) return if (bytes.size() == 0) null else String(bytes.toByteArray(), StandardCharsets.UTF_8)
            if (value == '\n'.code) break
            if (value != '\r'.code) bytes.write(value)
        }
        return String(bytes.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun sendError(client: Socket, statusCode: Int, message: String) {
        val body = "{\"error\":\"$message\"}"
        client.getOutputStream().use { output: OutputStream ->
            output.write(
                "HTTP/1.1 $statusCode $message\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray(StandardCharsets.UTF_8).size}\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
            )
            output.write(body.toByteArray(StandardCharsets.UTF_8))
            output.flush()
        }
    }

    fun stop() {
        running.set(false)
        try { serverSocket.close() } catch (e: Exception) {}
        executor.shutdownNow()
    }

    companion object {
        @Volatile private var instance: TestMcpServer? = null

        fun start(
            port: Int = 9876,
            bearerToken: String? = null,
            tools: List<TestMcpToolDef> = emptyList()
        ): TestMcpServer {
            val internalTools = tools.map {
                InternalTestMcpTool(it.name, it.description, it.inputSchema, it.resultIsError, it.resultText)
            }
            instance?.stop()
            return TestMcpServer(port, bearerToken, internalTools).also { instance = it }
        }

        fun stopInstance() {
            instance?.stop()
            instance = null
        }
    }
}

/**
 * Описание инструмента для тестового сервера.
 */
data class TestMcpToolDef(
    val name: String,
    val description: String?,
    val inputSchema: Map<String, Any>,
    val resultIsError: Boolean = false,
    val resultText: String? = null
)
