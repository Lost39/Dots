package dev.example.dots.provider

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenAiCompatibleProviderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun testRequest() = ChatRequest(
        baseUrl = server.url("/v1").toString(),
        apiKey = "sk-test-1234",
        model = "gpt-4o-mini",
        messages = listOf(ChatMessage(role = "user", content = "Hi")),
    )

    @Test
    fun normalStream_emitsTextDeltasAndDone() = runTest {
        val sseBody = buildString {
            append("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n")
            append(": keep-alive\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\", world!\"}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(sseBody),
        )

        val provider = OpenAiCompatibleProvider()
        val events = provider.streamChat(testRequest()).toList()

        assertEquals(
            listOf(
                ChatEvent.TextDelta("Hello"),
                ChatEvent.TextDelta(", world!"),
                ChatEvent.Done,
            ),
            events,
        )

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/chat/completions", recorded.path)
        assertEquals("Bearer sk-test-1234", recorded.getHeader("Authorization"))
        val requestJson = recorded.body.readUtf8()
        assertTrue(requestJson.contains("\"stream\":true"))
        assertTrue(requestJson.contains("\"model\":\"gpt-4o-mini\""))
    }

    @Test
    fun http401_emitsUnauthorizedError() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("{\"error\":{\"message\":\"Incorrect API key provided\"}}"),
        )

        val provider = OpenAiCompatibleProvider()
        val events = provider.streamChat(testRequest()).toList()

        assertEquals(1, events.size)
        val error = events.single() as ChatEvent.Error
        assertTrue(error.message.contains("401"))
        assertTrue(error.message.contains("Incorrect API key provided"))
    }

    @Test
    fun http429_emitsRateLimitError() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("{\"error\":{\"message\":\"Too many requests\"}}"),
        )

        val provider = OpenAiCompatibleProvider()
        val events = provider.streamChat(testRequest()).toList()

        assertEquals(1, events.size)
        val error = events.single() as ChatEvent.Error
        assertTrue(error.message.contains("429"))
        assertTrue(error.message.contains("Too many requests"))
    }

    @Test
    fun malformedSseLine_emitsErrorWithoutCrashing() = runTest {
        val sseBody = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":\"Partial\"}}]}\n\n")
            append("data: {not-valid-json\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(sseBody),
        )

        val provider = OpenAiCompatibleProvider()
        val events = provider.streamChat(testRequest()).toList()

        assertEquals(2, events.size)
        assertEquals(ChatEvent.TextDelta("Partial"), events[0])
        assertTrue(events[1] is ChatEvent.Error)
    }

    @Test
    fun collectorCancelled_cancelsHttpCall() = runTest {
        val firstChunk = Buffer().writeUtf8(
            "data: {\"choices\":[{\"delta\":{\"content\":\"First\"}}]}\n\n",
        )
        // Throttled response stays open long enough for take(1) to cancel the collector.
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(firstChunk.writeUtf8("data: {\"choices\":[{\"delta\":{\"content\":\"Second\"}}]}\n\n"))
                .throttleBody(60, 500, TimeUnit.MILLISECONDS),
        )

        val baseClient = OpenAiCompatibleProvider.defaultClient()
        var capturedCall: Call? = null
        val trackingFactory = Call.Factory { req ->
            baseClient.newCall(req).also { capturedCall = it }
        }

        val provider = OpenAiCompatibleProvider(callFactory = trackingFactory)
        val events = provider.streamChat(testRequest()).take(1).toList()

        assertEquals(listOf(ChatEvent.TextDelta("First")), events)
        assertTrue(capturedCall?.isCanceled() == true)
    }
}
