package dev.example.dots.mcp

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.example.dots.settings.SecretCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class McpRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val servers: Flow<List<McpServer>> = dataStore.data.map { preferences ->
        preferences[SERVERS_JSON]
            ?.takeIf(String::isNotBlank)
            ?.let { json.decodeFromString<List<StoredServer>>(it) }
            .orEmpty()
            .map { server ->
                McpServer(
                    id = server.id,
                    name = server.name,
                    endpoint = server.endpoint,
                    accessToken = cipher.decrypt(server.encryptedAccessToken),
                )
            }
    }

    suspend fun save(server: McpServer) {
        val stored = StoredServer(
            id = server.id,
            name = server.name.trim(),
            endpoint = server.endpoint.trim().trimEnd('/'),
            encryptedAccessToken = cipher.encrypt(server.accessToken.trim()),
        )
        dataStore.edit { preferences ->
            val current = preferences[SERVERS_JSON]
                ?.takeIf(String::isNotBlank)
                ?.let { json.decodeFromString<List<StoredServer>>(it) }
                .orEmpty()
                .toMutableList()
            val index = current.indexOfFirst { it.id == stored.id }
            if (index >= 0) current[index] = stored else current.add(stored)
            preferences[SERVERS_JSON] = json.encodeToString(current)
        }
    }

    suspend fun delete(serverId: String) {
        dataStore.edit { preferences ->
            val current = preferences[SERVERS_JSON]
                ?.takeIf(String::isNotBlank)
                ?.let { json.decodeFromString<List<StoredServer>>(it) }
                .orEmpty()
            preferences[SERVERS_JSON] = json.encodeToString(current.filterNot { it.id == serverId })
        }
    }

    @Serializable
    private data class StoredServer(
        val id: String,
        val name: String,
        val endpoint: String,
        val encryptedAccessToken: String,
    )

    companion object {
        private val SERVERS_JSON = stringPreferencesKey("mcp_servers_json")
    }
}
