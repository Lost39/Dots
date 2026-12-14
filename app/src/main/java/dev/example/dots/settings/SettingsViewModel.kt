package dev.example.dots.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.example.dots.provider.ChatEvent
import dev.example.dots.provider.ChatMessage
import dev.example.dots.provider.ChatRequest
import dev.example.dots.provider.LLMProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data class Testing(val profileId: String) : ConnectionTestState
    data class Success(val profileId: String, val message: String) : ConnectionTestState
    data class Error(val profileId: String, val message: String) : ConnectionTestState
}

data class SettingsUiState(
    val profiles: List<ProviderProfile> = emptyList(),
    val activeProfileId: String? = null,
    val testState: ConnectionTestState = ConnectionTestState.Idle,
)

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val provider: LLMProvider,
) : ViewModel() {

    private val testState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    private var testJob: Job? = null

    val uiState: StateFlow<SettingsUiState> = combine(
        repository.state,
        testState,
    ) { settings, test ->
        SettingsUiState(
            profiles = settings.profiles,
            activeProfileId = settings.activeProfileId,
            testState = test,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun saveProfile(profile: ProviderProfile) {
        viewModelScope.launch {
            repository.saveProfile(profile)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            repository.deleteProfile(profileId)
            if (testStateProfileId(testState.value) == profileId) {
                testState.value = ConnectionTestState.Idle
            }
        }
    }

    fun selectActiveProfile(profileId: String) {
        viewModelScope.launch {
            repository.selectActiveProfile(profileId)
        }
    }

    fun testConnection(profile: ProviderProfile) {
        testJob?.cancel()
        testState.value = ConnectionTestState.Testing(profile.id)
        testJob = viewModelScope.launch {
            val request = ChatRequest(
                baseUrl = profile.baseUrl,
                apiKey = profile.apiKey,
                model = profile.modelName,
                messages = listOf(ChatMessage(role = "user", content = "Reply with OK.")),
                maxTokens = 8,
            )
            var gotResponse = false
            provider.streamChat(request).collect { event ->
                when (event) {
                    is ChatEvent.TextDelta -> {
                        gotResponse = true
                        testState.value = ConnectionTestState.Success(
                            profile.id,
                            "OK (${profile.modelName})",
                        )
                        testJob?.cancel()
                    }
                    ChatEvent.Done -> {
                        if (!gotResponse) {
                            testState.value = ConnectionTestState.Success(
                                profile.id,
                                "OK (${profile.modelName})",
                            )
                        }
                    }
                    is ChatEvent.Error -> {
                        testState.value = ConnectionTestState.Error(profile.id, event.message)
                        testJob?.cancel()
                    }
                }
            }
        }
    }

    fun clearTestState() {
        testJob?.cancel()
        testState.value = ConnectionTestState.Idle
    }

    private fun testStateProfileId(state: ConnectionTestState): String? = when (state) {
        ConnectionTestState.Idle -> null
        is ConnectionTestState.Testing -> state.profileId
        is ConnectionTestState.Success -> state.profileId
        is ConnectionTestState.Error -> state.profileId
    }

    class Factory(
        private val repository: SettingsRepository,
        private val provider: LLMProvider,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(repository, provider) as T
        }
    }
}
