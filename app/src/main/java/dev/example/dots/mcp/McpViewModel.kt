package dev.example.dots.mcp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class McpUiState(
    val servers: List<McpServer> = emptyList(),
    val statuses: Map<String, McpServerStatus> = emptyMap(),
)

class McpViewModel(
    private val repository: McpRepository,
    private val client: McpClient,
) : ViewModel() {
    private val statuses = MutableStateFlow<Map<String, McpServerStatus>>(emptyMap())

    val uiState: StateFlow<McpUiState> = combine(repository.servers, statuses) { servers, currentStatuses ->
        McpUiState(servers, currentStatuses)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), McpUiState())

    fun saveServer(server: McpServer) {
        viewModelScope.launch { repository.save(server) }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            repository.delete(serverId)
            statuses.value -= serverId
        }
    }

    fun connect(server: McpServer) {
        statuses.value += server.id to McpServerStatus.Connecting
        viewModelScope.launch {
            val status = try {
                McpServerStatus.Connected(withContext(Dispatchers.IO) { client.listTools(server) })
            } catch (error: McpConnectionException) {
                McpServerStatus.Failed(error.message ?: "MCP connection failed.")
            } catch (error: IllegalArgumentException) {
                McpServerStatus.Failed(error.message ?: "Check the MCP endpoint.")
            }
            statuses.value += server.id to status
        }
    }

    class Factory(
        private val repository: McpRepository,
        private val client: McpClient,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            McpViewModel(repository, client) as T
    }
}
