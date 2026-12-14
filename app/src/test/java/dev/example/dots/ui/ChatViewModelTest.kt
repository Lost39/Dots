package dev.example.dots.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.example.dots.data.ChatDao
import dev.example.dots.data.ChatRepository
import dev.example.dots.data.ConversationEntity
import dev.example.dots.data.MessageEntity
import dev.example.dots.provider.ChatEvent
import dev.example.dots.provider.ChatRequest
import dev.example.dots.provider.LLMProvider
import dev.example.dots.settings.ProviderProfile
import dev.example.dots.settings.SecretCipher
import dev.example.dots.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    private val passThroughCipher = object : SecretCipher {
        override fun encrypt(plaintext: String): String = plaintext
        override fun decrypt(ciphertext: String): String = ciphertext
    }

    private class FakeChatDao : ChatDao {
        private val conversations = MutableStateFlow<List<ConversationEntity>>(emptyList())
        private val messages = MutableStateFlow<List<MessageEntity>>(emptyList())

        override fun observeConversations(): Flow<List<ConversationEntity>> =
            conversations.map { list -> list.sortedByDescending { it.updatedAt } }

        override fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
            messages.map { list ->
                list.filter { it.conversationId == conversationId }.sortedBy { it.createdAt }
            }

        override suspend fun getMessages(conversationId: String): List<MessageEntity> =
            messages.value.filter { it.conversationId == conversationId }.sortedBy { it.createdAt }

        override suspend fun insertConversation(conversation: ConversationEntity) {
            conversations.value = conversations.value.filterNot { it.id == conversation.id } + conversation
        }

        override suspend fun updateConversationTimestamp(id: String, updatedAt: Long) {
            conversations.value = conversations.value.map {
                if (it.id == id) it.copy(updatedAt = updatedAt) else it
            }
        }

        override suspend fun deleteConversation(id: String) {
            conversations.value = conversations.value.filterNot { it.id == id }
            messages.value = messages.value.filterNot { it.conversationId == id }
        }

        override suspend fun insertMessage(message: MessageEntity) {
            messages.value = messages.value.filterNot { it.id == message.id } + message
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun createSettingsRepo(name: String): SettingsRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile(name) },
        )
        return SettingsRepository(dataStore, passThroughCipher).apply {
            saveProfile(
                ProviderProfile(
                    id = "p1",
                    name = "Test",
                    baseUrl = "https://api.example.com/v1",
                    apiKey = "sk-test",
                    modelName = "gpt-4o-mini",
                    systemPrompt = "You are helpful.",
                ),
            )
        }
    }

    @Test
    fun sendMessage_createsAutoTitledConversationAndSurvivesRestart() = runTest(testDispatcher) {
        val settingsRepo = createSettingsRepo("chat1.preferences_pb")
        val chatRepo = ChatRepository(FakeChatDao())
        var capturedSystemPrompt: String? = null
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                capturedSystemPrompt = request.messages.firstOrNull()?.content
                emit(ChatEvent.TextDelta("Hello"))
                emit(ChatEvent.TextDelta(" world"))
                emit(ChatEvent.Done)
            }
        }

        val vm1 = ChatViewModel(settingsRepo, chatRepo, provider)
        val job1 = launch { vm1.uiState.collect {} }

        vm1.sendMessage("Explain Kotlin coroutines in simple terms please")
        advanceUntilIdle()

        val state1 = vm1.uiState.value
        assertEquals("You are helpful.", capturedSystemPrompt)
        assertEquals(1, state1.conversations.size)
        assertEquals("Explain Kotlin coroutines in simple t...", state1.currentConversation?.title)
        assertEquals(2, state1.messages.size)
        assertEquals("Hello world", state1.messages[1].content)
        assertFalse(state1.isStreaming)
        job1.cancel()

        // Simulate app restart with a fresh ViewModel reading the same repository.
        val vm2 = ChatViewModel(settingsRepo, chatRepo, provider)
        val job2 = launch { vm2.uiState.collect {} }
        advanceUntilIdle()

        val state2 = vm2.uiState.value
        assertEquals(1, state2.conversations.size)
        assertEquals(2, state2.messages.size)
        assertEquals("Hello world", state2.messages[1].content)
        job2.cancel()
    }

    @Test
    fun sendMessage_errorRemovesEmptyPlaceholderAndShowsError() = runTest(testDispatcher) {
        val settingsRepo = createSettingsRepo("chat2.preferences_pb")
        val chatRepo = ChatRepository(FakeChatDao())
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.Error("Unauthorized (401): Invalid API key"))
            }
        }

        val vm = ChatViewModel(settingsRepo, chatRepo, provider)
        val collectJob = launch { vm.uiState.collect {} }

        vm.sendMessage("Hi")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.messages.size)
        assertEquals(MessageRole.USER, state.messages[0].role)
        assertFalse(state.isStreaming)
        assertTrue(state.errorMessage?.contains("401") == true)
        collectJob.cancel()
    }

    @Test
    fun stopStreaming_cancelsInFlightStreamAndPersistsPartialText() = runTest(testDispatcher) {
        val settingsRepo = createSettingsRepo("chat3.preferences_pb")
        val chatRepo = ChatRepository(FakeChatDao())
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.TextDelta("Partial"))
                delay(10_000)
                emit(ChatEvent.TextDelta(" ignored"))
                emit(ChatEvent.Done)
            }
        }

        val vm = ChatViewModel(settingsRepo, chatRepo, provider)
        val collectJob = launch { vm.uiState.collect {} }

        vm.sendMessage("Tell me a story")
        vm.uiState.first { it.messages.getOrNull(1)?.content == "Partial" }
        vm.stopStreaming()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isStreaming)
        assertEquals("Partial", state.messages[1].content)
        assertFalse(state.messages[1].isStreaming)
        collectJob.cancel()
    }

    @Test
    fun newChatAndDeleteConversation_manageConversationList() = runTest(testDispatcher) {
        val settingsRepo = createSettingsRepo("chat4.preferences_pb")
        val chatRepo = ChatRepository(FakeChatDao())
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.TextDelta("Reply"))
                emit(ChatEvent.Done)
            }
        }

        val vm = ChatViewModel(settingsRepo, chatRepo, provider)
        val collectJob = launch { vm.uiState.collect {} }

        vm.sendMessage("First topic")
        advanceUntilIdle()
        val firstConvId = vm.uiState.value.currentConversation!!.id

        vm.startNewChat()
        advanceUntilIdle()
        assertNull(vm.uiState.value.currentConversation)
        assertTrue(vm.uiState.value.messages.isEmpty())

        vm.sendMessage("Second topic")
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.conversations.size)

        vm.deleteConversation(vm.uiState.value.currentConversation!!.id)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.conversations.size)
        assertEquals(firstConvId, vm.uiState.value.currentConversation?.id)
        collectJob.cancel()
    }
}
