package dev.example.dots.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun createRepo(name: String): SettingsRepository {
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
    fun sendMessage_streamsTokensAndCompletes() = runTest(testDispatcher) {
        val repo = createRepo("chat1.preferences_pb")
        var capturedSystemPrompt: String? = null
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                capturedSystemPrompt = request.messages.firstOrNull()?.content
                emit(ChatEvent.TextDelta("Hello"))
                emit(ChatEvent.TextDelta(" world"))
                emit(ChatEvent.Done)
            }
        }

        val vm = ChatViewModel(repo, provider)
        val collectJob = launch { vm.uiState.collect {} }

        vm.sendMessage("Hi there")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals("You are helpful.", capturedSystemPrompt)
        assertEquals(2, state.messages.size)
        assertEquals("Hi there", state.messages[0].content)
        assertEquals("Hello world", state.messages[1].content)
        assertFalse(state.isStreaming)
        assertNull(state.errorMessage)
        collectJob.cancel()
    }

    @Test
    fun sendMessage_errorRemovesEmptyPlaceholderAndShowsError() = runTest(testDispatcher) {
        val repo = createRepo("chat2.preferences_pb")
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.Error("Unauthorized (401): Invalid API key"))
            }
        }

        val vm = ChatViewModel(repo, provider)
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
    fun stopStreaming_cancelsInFlightStreamAndKeepsPartialText() = runTest(testDispatcher) {
        val repo = createRepo("chat3.preferences_pb")
        val provider = object : LLMProvider {
            override fun streamChat(request: ChatRequest): Flow<ChatEvent> = flow {
                emit(ChatEvent.TextDelta("Partial"))
                delay(10_000)
                emit(ChatEvent.TextDelta(" ignored"))
                emit(ChatEvent.Done)
            }
        }

        val vm = ChatViewModel(repo, provider)
        val collectJob = launch { vm.uiState.collect {} }

        vm.sendMessage("Tell me a story")
        vm.uiState.first { it.messages.getOrNull(1)?.content == "Partial" }
        vm.stopStreaming()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isStreaming)
        assertEquals("Partial", state.messages[1].content)
        collectJob.cancel()
    }
}
