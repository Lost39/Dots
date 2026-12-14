package dev.example.dots.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.example.dots.provider.ChatEvent
import dev.example.dots.provider.ChatMessage
import dev.example.dots.provider.ChatRequest
import dev.example.dots.provider.LLMProvider
import dev.example.dots.settings.ProviderProfile
import dev.example.dots.settings.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class MessageRole {
    USER,
    ASSISTANT,
}

data class ChatUiMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val content: String,
    val isStreaming: Boolean = false,
)

data class ChatUiState(
    val messages: List<ChatUiMessage> = emptyList(),
    val activeProfile: ProviderProfile? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
)

class ChatViewModel(
    private val settingsRepository: SettingsRepository,
    private val provider: LLMProvider,
) : ViewModel() {

    private val messages = MutableStateFlow<List<ChatUiMessage>>(emptyList())
    private val isStreaming = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private var streamJob: Job? = null

    val uiState: StateFlow<ChatUiState> = combine(
        messages,
        settingsRepository.state,
        isStreaming,
        errorMessage,
    ) { msgs, settings, streaming, error ->
        ChatUiState(
            messages = msgs,
            activeProfile = settings.activeProfile,
            isStreaming = streaming,
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(),
    )

    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || isStreaming.value) return

        streamJob = viewModelScope.launch {
            val profile = settingsRepository.state.first().activeProfile
            if (profile == null) {
                errorMessage.value = "No active provider configured. Add one in Settings."
                return@launch
            }

            errorMessage.value = null
            val userMsg = ChatUiMessage(role = MessageRole.USER, content = text)
            val assistantId = UUID.randomUUID().toString()
            val assistantMsg = ChatUiMessage(
                id = assistantId,
                role = MessageRole.ASSISTANT,
                content = "",
                isStreaming = true,
            )

            val history = messages.value + userMsg
            messages.value = history + assistantMsg
            isStreaming.value = true

            val requestMessages = buildList {
                if (profile.systemPrompt.isNotBlank()) {
                    add(ChatMessage(role = "system", content = profile.systemPrompt.trim()))
                }
                history.forEach { msg ->
                    add(
                        ChatMessage(
                            role = if (msg.role == MessageRole.USER) "user" else "assistant",
                            content = msg.content,
                        ),
                    )
                }
            }

            val request = ChatRequest(
                baseUrl = profile.baseUrl,
                apiKey = profile.apiKey,
                model = profile.modelName,
                messages = requestMessages,
            )

            try {
                provider.streamChat(request).collect { event ->
                    when (event) {
                        is ChatEvent.TextDelta -> {
                            messages.update { list ->
                                list.map { msg ->
                                    if (msg.id == assistantId) {
                                        msg.copy(content = msg.content + event.text)
                                    } else {
                                        msg
                                    }
                                }
                            }
                        }
                        ChatEvent.Done -> {
                            finishAssistantMessage(assistantId, removeIfEmpty = false)
                        }
                        is ChatEvent.Error -> {
                            finishAssistantMessage(assistantId, removeIfEmpty = true)
                            errorMessage.value = event.message
                        }
                    }
                }
            } finally {
                finishAssistantMessage(assistantId, removeIfEmpty = true)
                isStreaming.value = false
            }
        }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        streamJob = null
    }

    fun dismissError() {
        errorMessage.value = null
    }

    fun clearChat() {
        stopStreaming()
        messages.value = emptyList()
        errorMessage.value = null
    }

    private fun finishAssistantMessage(assistantId: String, removeIfEmpty: Boolean) {
        messages.update { list ->
            list.mapNotNull { msg ->
                if (msg.id != assistantId) {
                    msg
                } else if (removeIfEmpty && msg.content.isEmpty()) {
                    null
                } else {
                    msg.copy(isStreaming = false)
                }
            }
        }
        isStreaming.value = false
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val provider: LLMProvider,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(settingsRepository, provider) as T
        }
    }
}
