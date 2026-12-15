package io.github.tbo47.stillthere.data.ai

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClaudeClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: ClaudeClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = ClaudeClient(
            http = OkHttpClient(),
            baseUrl = server.url("").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun sendsExpectedHeadersModelAndParsesResponse() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "id": "msg_123",
                      "type": "message",
                      "content": [
                        {
                          "type": "text",
                          "text": "{\"name\":\"Le Petit Café\",\"website\":\"lepetitcafe.fr\",\"phone\":\"+33 1 22 33 44 55\",\"opening_hours\":\"Mo-Fr 08:00-18:00\"}"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val body = client.buildRequestBody("AAAA")
        val result = client.executeRequest("sk-ant-test-key", body)

        val recorded = server.takeRequest()
        assertEquals("/v1/messages", recorded.path)
        assertEquals("sk-ant-test-key", recorded.getHeader("x-api-key"))
        assertEquals(ClaudeClient.ANTHROPIC_VERSION, recorded.getHeader("anthropic-version"))
        val sentBody = recorded.body.readUtf8()
        assertTrue(sentBody.contains("\"model\":\"${ClaudeClient.MODEL}\""))
        assertTrue(sentBody.contains("\"media_type\":\"image/jpeg\""))

        assertEquals("Le Petit Café", result.name)
        assertEquals("https://lepetitcafe.fr", result.website)
        assertEquals("+33 1 22 33 44 55", result.phone)
        assertEquals("Mo-Fr 08:00-18:00", result.openingHours)
    }

    @Test
    fun surfacesApiErrorMessageOnUnauthorized() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"type":"authentication_error","message":"invalid x-api-key"}}"""),
        )

        val error = runCatching {
            client.executeRequest("bad-key", client.buildRequestBody("AAAA"))
        }.exceptionOrNull()

        assertTrue(error is ClaudeApiException)
        assertEquals(401, (error as ClaudeApiException).code)
        assertEquals("invalid x-api-key", error.message)
    }
}
