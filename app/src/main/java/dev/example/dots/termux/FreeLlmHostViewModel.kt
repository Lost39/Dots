package dev.example.dots.termux

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import java.io.IOException

sealed interface LocalHostStatus {
    data object Checking : LocalHostStatus
    data object Running : LocalHostStatus
    data class Offline(val detail: String) : LocalHostStatus
}

data class FreeLlmHostUiState(
    val alwaysAllowManagedActions: Boolean = false,
    val status: LocalHostStatus = LocalHostStatus.Checking,
)

class FreeLlmHostViewModel(
    private val repository: FreeLlmHostRepository,
    private val callFactory: Call.Factory,
) : ViewModel() {
    private val status = MutableStateFlow<LocalHostStatus>(LocalHostStatus.Checking)
    private var statusJob: Job? = null

    val uiState: StateFlow<FreeLlmHostUiState> = combine(
        repository.alwaysAllowManagedActions,
        status,
    ) { alwaysAllow, currentStatus ->
        FreeLlmHostUiState(alwaysAllowManagedActions = alwaysAllow, status = currentStatus)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FreeLlmHostUiState())

    init {
        refreshStatus()
    }

    fun setAlwaysAllowManagedActions(enabled: Boolean) {
        viewModelScope.launch { repository.setAlwaysAllowManagedActions(enabled) }
    }

    fun refreshStatus() {
        statusJob?.cancel()
        status.value = LocalHostStatus.Checking
        statusJob = viewModelScope.launch {
            status.value = withContext(Dispatchers.IO) {
                val request = Request.Builder().url(API_PING_URL).get().build()
                try {
                    callFactory.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            LocalHostStatus.Running
                        } else {
                            LocalHostStatus.Offline("Local API returned HTTP ${response.code}.")
                        }
                    }
                } catch (error: IOException) {
                    LocalHostStatus.Offline(error.message ?: "Local API is not reachable.")
                }
            }
        }
    }

    class Factory(
        private val repository: FreeLlmHostRepository,
        private val callFactory: Call.Factory,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            FreeLlmHostViewModel(repository, callFactory) as T
    }

    private companion object {
        const val API_PING_URL = "http://127.0.0.1:3001/api/ping"
    }
}
