package dev.example.dots.provider

import kotlinx.coroutines.flow.Flow

data class ChatMessage(
    val role: String,
    val content: String,
)

data class ChatRequest(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val messages: List<ChatMessage>,
    val maxTokens: Int? = null,
)

sealed interface ChatEvent {
    data class TextDelta(val text: String) : ChatEvent
    data object Done : ChatEvent
    data class Error(val message: String) : ChatEvent
}

interface LLMProvider {
    fun streamChat(request: ChatRequest): Flow<ChatEvent>
}
