package dev.example.dots.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "dots_settings")

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val state: Flow<SettingsState> = dataStore.data.map { prefs ->
        val raw = prefs[PROFILES_JSON]
        val stored = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<StoredProfile>>(raw) }.getOrDefault(emptyList())
        }
        val profiles = stored.map { item ->
            val decryptedKey = runCatching { cipher.decrypt(item.encryptedApiKey) }.getOrDefault("")
            ProviderProfile(
                id = item.id,
                name = item.name,
                baseUrl = item.baseUrl,
                apiKey = decryptedKey,
                modelName = item.modelName,
                systemPrompt = item.systemPrompt,
            )
        }
        val activeId = prefs[ACTIVE_PROFILE_ID]?.takeIf { id -> profiles.any { it.id == id } }
            ?: profiles.firstOrNull()?.id
        SettingsState(profiles = profiles, activeProfileId = activeId)
    }

    suspend fun saveProfile(profile: ProviderProfile) {
        val cleaned = profile.copy(
            name = profile.name.trim(),
            baseUrl = profile.baseUrl.trim(),
            apiKey = profile.apiKey.trim(),
            modelName = profile.modelName.trim(),
            systemPrompt = profile.systemPrompt.trim(),
        )
        val encrypted = StoredProfile(
            id = cleaned.id,
            name = cleaned.name,
            baseUrl = cleaned.baseUrl,
            encryptedApiKey = cipher.encrypt(cleaned.apiKey),
            modelName = cleaned.modelName,
            systemPrompt = cleaned.systemPrompt,
        )
        dataStore.edit { prefs ->
            val current = decodeStored(prefs[PROFILES_JSON]).toMutableList()
            val index = current.indexOfFirst { it.id == encrypted.id }
            if (index >= 0) {
                current[index] = encrypted
            } else {
                current.add(encrypted)
            }
            prefs[PROFILES_JSON] = json.encodeToString(current)
            if (prefs[ACTIVE_PROFILE_ID].isNullOrBlank()) {
                prefs[ACTIVE_PROFILE_ID] = encrypted.id
            }
        }
    }

    suspend fun deleteProfile(profileId: String) {
        dataStore.edit { prefs ->
            val remaining = decodeStored(prefs[PROFILES_JSON]).filterNot { it.id == profileId }
            prefs[PROFILES_JSON] = json.encodeToString(remaining)
            if (prefs[ACTIVE_PROFILE_ID] == profileId) {
                val nextId = remaining.firstOrNull()?.id
                if (nextId != null) {
                    prefs[ACTIVE_PROFILE_ID] = nextId
                } else {
                    prefs.remove(ACTIVE_PROFILE_ID)
                }
            }
        }
    }

    suspend fun selectActiveProfile(profileId: String) {
        dataStore.edit { prefs ->
            prefs[ACTIVE_PROFILE_ID] = profileId
        }
    }

    private fun decodeStored(raw: String?): List<StoredProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<StoredProfile>>(raw) }.getOrDefault(emptyList())
    }

    @Serializable
    private data class StoredProfile(
        val id: String,
        val name: String,
        val baseUrl: String,
        val encryptedApiKey: String,
        val modelName: String,
        val systemPrompt: String = "",
    )

    companion object {
        internal val PROFILES_JSON = stringPreferencesKey("profiles_json")
        internal val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    }
}
