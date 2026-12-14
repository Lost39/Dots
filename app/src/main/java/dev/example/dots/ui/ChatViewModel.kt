package dev.example.dots.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.example.dots.data.ChatRepository
import dev.example.dots.data.ConversationEntity
import dev.example.dots.provider.ChatEvent
import dev.example.dots.provider.ChatMessage
import dev.example.dots.provider.ChatRequest
import dev.example.dots.provider.LLMProvider
import dev.example.dots.settings.ProviderProfile
import dev.example.dots.settings.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

private data class StreamingDraft(
    val conversationId: String,
    val messageId: String,
    val content: String = "",
)

data class ChatUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val currentConversation: ConversationEntity? = null,
    val messages: List<ChatUiMessage> = emptyList(),
    val activeProfile: ProviderProfile? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val settingsRepository: SettingsRepository,
    private val chatRepository: ChatRepository,
    private val provider: LLMProvider,
) : ViewModel() {

    private val selectedConversationId = MutableStateFlow<String?>(null)
    private val explicitNewChat = MutableStateFlow(false)
    private val streamingDraft = MutableStateFlow<StreamingDraft?>(null)
    private val isStreaming = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private var streamJob: Job? = null

    private val conversationsFlow = chatRepository.observeConversations()

    private val activeConversationFlow = combine(
        selectedConversationId,
        explicitNewChat,
        conversationsFlow,
    ) { selectedId, isNew, conversations ->
        when {
            isNew -> null
            selectedId != null -> conversations.firstOrNull { it.id == selectedId }
                ?: conversations.firstOrNull()
            else -> conversations.firstOrNull()
        }
    }

    private val persistedMessagesFlow = activeConversationFlow.flatMapLatest { conv ->
        if (conv == null) flowOf(emptyList()) else chatRepository.observeMessages(conv.id)
    }

    private val displayedMessagesFlow = combine(
        activeConversationFlow,
        persistedMessagesFlow,
        streamingDraft,
    ) { conv, persisted, draft ->
        val uiPersisted = persisted.map { entity ->
            ChatUiMessage(
                id = entity.id,
                role = if (entity.role == "user") MessageRole.USER else MessageRole.ASSISTANT,
                content = entity.content,
                isStreaming = false,
            )
        }
        if (draft != null && conv?.id == draft.conversationId && uiPersisted.none { it.id == draft.messageId }) {
            uiPersisted + ChatUiMessage(
                id = draft.messageId,
                role = MessageRole.ASSISTANT,
                content = draft.content,
                isStreaming = true,
            )
        } else {
            uiPersisted
        }
    }

    val uiState: StateFlow<ChatUiState> = combine(
        conversationsFlow,
        activeConversationFlow,
        displayedMessagesFlow,
        settingsRepository.state,
        isStreaming,
        errorMessage,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val conversations = values[0] as List<ConversationEntity>
        val currentConv = values[1] as ConversationEntity?
        @Suppress("UNCHECKED_CAST")
        val messages = values[2] as List<ChatUiMessage>
        val settings = values[3] as dev.example.dots.settings.SettingsState
        val streaming = values[4] as Boolean
        val error = values[5] as String?

        ChatUiState(
            conversations = conversations,
            currentConversation = currentConv,
            messages = messages,
            activeProfile = settings.activeProfile,
            isStreaming = streaming,
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(),
    )

    fun startNewChat() {
        stopStreaming()
        explicitNewChat.value = true
        selectedConversationId.value = null
        errorMessage.value = null
    }

    fun selectConversation(conversationId: String) {
        stopStreaming()
        explicitNewChat.value = false
        selectedConversationId.value = conversationId
        errorMessage.value = null
    }

    fun deleteConversation(conversationId: String) {
        if (streamingDraft.value?.conversationId == conversationId) {
            stopStreaming()
        }
        viewModelScope.launch {
            chatRepository.deleteConversation(conversationId)
            if (selectedConversationId.value == conversationId) {
                selectedConversationId.value = null
            }
        }
    }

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
            isStreaming.value = true

            val currentConv = activeConversationFlow.first()
            val convId = if (currentConv == null) {
                val created = chatRepository.createConversation(firstUserMessage = text)
                explicitNewChat.value = false
                selectedConversationId.value = created.id
                created.id
            } else {
                currentConv.id
            }

            val userNow = System.currentTimeMillis()
            chatRepository.appendMessage(
                conversationId = convId,
                role = "user",
                content = text,
                now = userNow,
            )

            val history = chatRepository.getMessages(convId)
            val requestMessages = buildList {
                if (profile.systemPrompt.isNotBlank()) {
                    add(ChatMessage(role = "system", content = profile.systemPrompt.trim()))
                }
                history.forEach { msg ->
                    add(ChatMessage(role = msg.role, content = msg.content))
                }
            }

            val assistantId = UUID.randomUUID().toString()
            streamingDraft.value = StreamingDraft(
                conversationId = convId,
                messageId = assistantId,
                content = "",
            )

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
                            streamingDraft.update { current ->
                                current?.copy(content = current.content + event.text)
                            }
                        }
                        ChatEvent.Done -> Unit
                        is ChatEvent.Error -> {
                            errorMessage.value = event.message
                        }
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    val finalContent = streamingDraft.value?.content.orEmpty()
                    if (finalContent.isNotEmpty()) {
                        chatRepository.appendMessage(
                            id = assistantId,
                            conversationId = convId,
                            role = "assistant",
                            content = finalContent,
                        )
                    }
                    streamingDraft.value = null
                    isStreaming.value = false
                }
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

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val chatRepository: ChatRepository,
        private val provider: LLMProvider,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(settingsRepository, chatRepository, provider) as T
        }
    }
}
