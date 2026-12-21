package com.techenglish.app.core.ai

import com.techenglish.app.core.network.QuickPracticePrepareResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference

class ConceptAiClientTest {

    @Test
    fun callsConfiguredCompatibleHostWithJsonModeAndBearerKey() = runBlocking {
        val path = AtomicReference<String>()
        val authorization = AtomicReference<String>()
        val requestBody = AtomicReference<String>()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val worker = Thread {
            runCatching {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    val headerBytes = readUntil(input, "\r\n\r\n".toByteArray())
                    val headersText = headerBytes.toString(Charsets.ISO_8859_1)
                    val lines = headersText.split("\r\n")
                    path.set(lines.firstOrNull()?.split(" ")?.getOrNull(1).orEmpty())
                    authorization.set(
                        lines.firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }
                            ?.substringAfter(":")?.trim().orEmpty(),
                    )
                    val length = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                    requestBody.set(readExactly(input, length).toString(Charsets.UTF_8))
                    val response = """
                        {"id":"cmpl-1","object":"chat.completion","created":1,"model":"test-model",
                         "choices":[{"index":0,"message":{"role":"assistant","content":"{\"items\":[]}"},
                         "finish_reason":"stop"}]}
                    """.trimIndent().toByteArray()
                    val head = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${response.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    socket.getOutputStream().apply {
                        write(head.toByteArray())
                        write(response)
                        flush()
                    }
                }
            }
        }.apply { start() }
        try {
            val port = server.localPort
            val prepared = QuickPracticePrepareResponse(
                nodeId = 1,
                conceptName = "虚拟语气",
                questionCount = 10,
                difficulty = "BEGINNER",
                difficultyLabel = "初级",
                promptVersion = "concept-quick-practice-gen-v1",
                maxOutputTokens = 3000,
                timeoutSeconds = 30,
                mcqCount = 6,
                trueFalseCount = 4,
                systemPrompt = "system",
                userPrompt = "user",
            )
            val embedded = AppAiConfig(
                baseUrl = "http://127.0.0.1:$port",
                model = "test-model",
                apiKey = "test-key",
            )

            val content = ConceptAiClient(embedded).complete(prepared)

            assertEquals("""{"items":[]}""", content)
            assertEquals("/v1/chat/completions", path.get())
            assertEquals("Bearer test-key", authorization.get())
            assertTrue(requestBody.get().contains("\"model\":\"test-model\""))
            assertTrue(requestBody.get().contains("\"response_format\":{\"type\":\"json_object\"}"))
        } finally {
            server.close()
            worker.join(2000)
        }
    }

    @Test
    fun failsReadablyWhenEmbeddedConfigIsMissing() = runBlocking {
        val client = ConceptAiClient(
            AppAiConfig(
                baseUrl = "https://api.deepseek.com/v1",
                model = "deepseek-chat",
                apiKey = "",
            ),
        )
        val error = runCatching {
            client.complete(
                QuickPracticePrepareResponse(
                    nodeId = 1,
                    questionCount = 5,
                    promptVersion = "concept-quick-practice-gen-v1",
                    systemPrompt = "system",
                    userPrompt = "user",
                ),
            )
        }.exceptionOrNull()

        assertTrue(error is QuickPracticeException)
        assertTrue(error?.message.orEmpty().contains("未内置 AI 配置"))
    }

    private fun readUntil(input: InputStream, delimiter: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var matched = 0
        while (matched < delimiter.size) {
            val next = input.read()
            if (next < 0) break
            out.write(next)
            if (next.toByte() == delimiter[matched]) {
                matched++
            } else {
                matched = if (next.toByte() == delimiter[0]) 1 else 0
            }
        }
        return out.toByteArray()
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return out.copyOf(offset)
    }
}
