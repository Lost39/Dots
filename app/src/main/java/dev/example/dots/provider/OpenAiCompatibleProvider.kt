package dev.example.dots.provider

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

class OpenAiCompatibleProvider(
    private val callFactory: Call.Factory = defaultClient(),
) : LLMProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override fun streamChat(request: ChatRequest): Flow<ChatEvent> = callbackFlow {
        val baseUrl = request.baseUrl.trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            trySend(ChatEvent.Error("Base URL is required."))
            close()
            awaitClose {}
            return@callbackFlow
        }
        if (request.model.isBlank()) {
            trySend(ChatEvent.Error("Model name is required."))
            close()
            awaitClose {}
            return@callbackFlow
        }

        val payload = OpenAiChatRequest(
            model = request.model.trim(),
            messages = request.messages.map { OpenAiMessage(it.role, it.content) },
            stream = true,
            maxTokens = request.maxTokens,
        )
        val body = json.encodeToString(payload).toRequestBody(JSON_MEDIA_TYPE)
        val httpRequest = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Accept", "text/event-stream")
            .apply {
                val key = request.apiKey.trim()
                if (key.isNotEmpty()) {
                    header("Authorization", "Bearer $key")
                }
            }
            .post(body)
            .build()

        val closed = AtomicBoolean(false)
        val call = callFactory.newCall(httpRequest)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled() && !closed.get()) {
                    trySend(ChatEvent.Error(formatNetworkError(e)))
                }
                close()
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { res ->
                        if (!res.isSuccessful) {
                            val errorBody = runCatching { res.body.string() }.getOrNull()
                            trySend(ChatEvent.Error(formatHttpError(res.code, errorBody)))
                            return
                        }

                        val source = res.body.source()
                        while (!call.isCanceled() && !closed.get()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue

                            val data = line.removePrefix("data:").trim()
                            if (data.isEmpty()) continue
                            if (data == "[DONE]") {
                                trySend(ChatEvent.Done)
                                return
                            }

                            val chunk = runCatching {
                                json.decodeFromString<OpenAiStreamChunk>(data)
                            }.getOrElse {
                                trySend(ChatEvent.Error("Malformed response chunk from provider."))
                                return
                            }

                            val chunkError = chunk.error?.message
                            if (!chunkError.isNullOrBlank()) {
                                trySend(ChatEvent.Error(chunkError))
                                return
                            }

                            val deltaText = chunk.choices.firstOrNull()?.delta?.content
                            if (!deltaText.isNullOrEmpty()) {
                                trySend(ChatEvent.TextDelta(deltaText))
                            }
                        }

                        if (!call.isCanceled() && !closed.get()) {
                            trySend(ChatEvent.Done)
                        }
                    }
                } catch (e: IOException) {
                    if (!call.isCanceled() && !closed.get()) {
                        trySend(ChatEvent.Error(formatNetworkError(e)))
                    }
                } finally {
                    close()
                }
            }
        })

        awaitClose {
            closed.set(true)
            call.cancel()
        }
    }.buffer(Channel.UNLIMITED)

    private fun formatHttpError(code: Int, rawBody: String?): String {
        val detail = rawBody
            ?.takeIf { it.isNotBlank() }
            ?.let { body ->
                runCatching {
                    val parsed = json.decodeFromString<OpenAiErrorEnvelope>(body)
                    parsed.error?.message ?: parsed.message
                }.getOrNull()
            }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val prefix = when (code) {
            401 -> "Unauthorized (401): Invalid API key"
            403 -> "Forbidden (403): Access denied"
            404 -> "Not found (404): Check base URL or model"
            429 -> "Rate limit exceeded (429)"
            in 500..599 -> "Server error ($code)"
            else -> "HTTP error ($code)"
        }
        return if (detail != null) "$prefix: $detail" else prefix
    }

    private fun formatNetworkError(e: IOException): String = when (e) {
        is UnknownHostException -> "Network error: Host not found (${e.message ?: "check base URL"})."
        is SocketTimeoutException -> "Network error: Connection timed out."
        is SSLException -> "TLS/SSL error: ${e.message ?: "HTTPS is required for remote hosts."}"
        else -> "Network error: ${e.message ?: "Unable to reach provider."}"
    }

    @Serializable
    private data class OpenAiChatRequest(
        val model: String,
        val messages: List<OpenAiMessage>,
        val stream: Boolean,
        @SerialName("max_tokens")
        val maxTokens: Int? = null,
    )

    @Serializable
    private data class OpenAiMessage(
        val role: String,
        val content: String,
    )

    @Serializable
    private data class OpenAiStreamChunk(
        val choices: List<Choice> = emptyList(),
        val error: ErrorPayload? = null,
    )

    @Serializable
    private data class Choice(
        val delta: Delta? = null,
    )

    @Serializable
    private data class Delta(
        val content: String? = null,
    )

    @Serializable
    private data class OpenAiErrorEnvelope(
        val error: ErrorPayload? = null,
        val message: String? = null,
    )

    @Serializable
    private data class ErrorPayload(
        val message: String? = null,
    )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
