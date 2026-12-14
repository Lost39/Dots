package dev.example.dots.settings

import java.util.UUID

data class ProviderProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val modelName: String,
    val systemPrompt: String = "",
)

data class SettingsState(
    val profiles: List<ProviderProfile> = emptyList(),
    val activeProfileId: String? = null,
) {
    val activeProfile: ProviderProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
}

fun maskApiKey(apiKey: String): String {
    val trimmed = apiKey.trim()
    if (trimmed.isEmpty()) return "Not set"
    if (trimmed.length <= 8) return "••••••••"
    return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
}
