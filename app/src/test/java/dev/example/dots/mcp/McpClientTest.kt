package dev.example.dots.mcp

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpClientTest {

    @Test
    fun listTools_initializesSessionAndReturnsDiscoveredTools() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse()
                    .setHeader("MCP-Session-Id", "session-42")
                    .setBody(
                        """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","capabilities":{},"serverInfo":{"name":"demo","version":"1"}}}""",
                    ),
            )
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(
                MockResponse().setBody(
                    """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"search","description":"Search the workspace"}]}}""",
                ),
            )

            val tools = McpClient(OkHttpClient()).listTools(
                McpServer(
                    name = "Workspace",
                    endpoint = server.url("/mcp").toString(),
                    accessToken = "secret-token",
                ),
            )

            assertEquals(listOf(McpTool("search", "Search the workspace")), tools)
            val initializeRequest = server.takeRequest()
            assertNull(initializeRequest.getHeader("MCP-Session-Id"))
            assertEquals("Bearer secret-token", initializeRequest.getHeader("Authorization"))
            val initializedNotification = server.takeRequest()
            assertEquals("session-42", initializedNotification.getHeader("MCP-Session-Id"))
            assertTrue(initializedNotification.body.readUtf8().contains("notifications/initialized"))
            val toolsRequest = server.takeRequest()
            assertEquals("2025-03-26", toolsRequest.getHeader("MCP-Protocol-Version"))
            assertEquals("tools/list", toolsRequest.body.readUtf8().let { body ->
                Regex(""""method"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
            })
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun listTools_rejectsNonHttpEndpoints() {
        McpClient(OkHttpClient()).listTools(
            McpServer(name = "Local", endpoint = "stdio://my-server"),
        )
    }
}
