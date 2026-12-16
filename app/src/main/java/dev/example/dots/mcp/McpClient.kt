package dev.example.dots.mcp

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class McpClient(private val callFactory: Call.Factory) {
    private val json = Json { ignoreUnknownKeys = true }

    fun listTools(server: McpServer): List<McpTool> {
        val endpoint = server.endpoint.trim()
        require(endpoint.startsWith("https://") || endpoint.startsWith("http://")) {
            "Enter a valid HTTP or HTTPS MCP endpoint."
        }

        val initialize = request(
            endpoint = endpoint,
            accessToken = server.accessToken,
            sessionId = null,
            body = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "initialize")
                put(
                    "params",
                    buildJsonObject {
                        put("protocolVersion", "2025-03-26")
                        put("capabilities", buildJsonObject {})
                        put(
                            "clientInfo",
                            buildJsonObject {
                                put("name", "Dots")
                                put("version", "0.1.0")
                            },
                        )
                    },
                )
            },
        )
        val sessionId = initialize.sessionId
        val protocolVersion = parseResponse("initialize") {
            initialize.payload
                .getValue("result")
                .jsonObject
                .getValue("protocolVersion")
                .jsonPrimitive
                .content
        }

        request(
            endpoint = endpoint,
            accessToken = server.accessToken,
            sessionId = sessionId,
            protocolVersion = protocolVersion,
            body = buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", "notifications/initialized")
            },
            allowEmpty = true,
        )

        val toolsResponse = request(
            endpoint = endpoint,
            accessToken = server.accessToken,
            sessionId = sessionId,
            protocolVersion = protocolVersion,
            body = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 2)
                put("method", "tools/list")
            },
        )
        return parseResponse("tools/list") {
            toolsResponse.payload
                .getValue("result")
                .jsonObject
                .getValue("tools")
                .jsonArray
                .map { item ->
                    val tool = item.jsonObject
                    McpTool(
                        name = tool.getValue("name").jsonPrimitive.content,
                        description = tool["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    )
                }
        }
    }

    private inline fun <T> parseResponse(method: String, parse: () -> T): T {
        try {
            return parse()
        } catch (error: SerializationException) {
            throw McpConnectionException("MCP server returned an invalid $method response.", error)
        } catch (error: IllegalArgumentException) {
            throw McpConnectionException("MCP server returned an invalid $method response.", error)
        } catch (error: NoSuchElementException) {
            throw McpConnectionException("MCP server returned an incomplete $method response.", error)
        }
    }

    private fun errorMessage(payload: JsonObject): String? {
        val error = payload["error"] as? JsonObject ?: return null
        return (error["message"] as? kotlinx.serialization.json.JsonPrimitive)
            ?.contentOrNull
    }

    private fun responseError(payload: JsonObject) {
        errorMessage(payload)?.let { message ->
            throw McpConnectionException(message)
        }
    }

    private fun request(
        endpoint: String,
        accessToken: String,
        sessionId: String?,
        protocolVersion: String? = null,
        body: JsonObject,
        allowEmpty: Boolean = false,
    ): McpResponse {
        val httpRequest = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", JSON_MEDIA_TYPE.toString())
            .apply {
                if (accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
                if (sessionId != null) header("MCP-Session-Id", sessionId)
                if (protocolVersion != null) header("MCP-Protocol-Version", protocolVersion)
            }
            .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            callFactory.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    throw McpConnectionException("MCP server returned HTTP ${response.code}.")
                }
                val rawBody = response.body.string()
                if (rawBody.isBlank() && allowEmpty) {
                    return McpResponse(response.header("MCP-Session-Id"), JsonObject(emptyMap()))
                }
                val payloadText = if (rawBody.trimStart().startsWith("data:")) {
                    rawBody.lineSequence()
                        .firstOrNull { it.startsWith("data:") }
                        ?.removePrefix("data:")
                        ?.trim()
                        .orEmpty()
                } else {
                    rawBody
                }
                if (payloadText.isBlank()) {
                    throw McpConnectionException("MCP server returned an empty response.")
                }
                val payload = try {
                    json.parseToJsonElement(payloadText).jsonObject
                } catch (error: SerializationException) {
                    throw McpConnectionException("MCP server returned an invalid JSON-RPC response.", error)
                }
                responseError(payload)
                return McpResponse(response.header("MCP-Session-Id") ?: sessionId, payload)
            }
        } catch (error: IOException) {
            throw McpConnectionException(error.message ?: "Unable to reach the MCP server.", error)
        }
    }

    private data class McpResponse(val sessionId: String?, val payload: JsonObject)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}

class McpConnectionException(message: String, cause: Throwable? = null) : Exception(message, cause)
