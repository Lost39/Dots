package dev.example.dots.mcp

import java.util.UUID

data class McpServer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val endpoint: String,
    val accessToken: String = "",
)

data class McpTool(val name: String, val description: String)

sealed interface McpServerStatus {
    data object Idle : McpServerStatus
    data object Connecting : McpServerStatus
    data class Connected(val tools: List<McpTool>) : McpServerStatus
    data class Failed(val message: String) : McpServerStatus
}
