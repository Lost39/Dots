package dev.example.dots

import android.app.Application
import dev.example.dots.data.ChatRepository
import dev.example.dots.data.DotsDatabase
import dev.example.dots.mcp.McpClient
import dev.example.dots.mcp.McpRepository
import dev.example.dots.provider.LLMProvider
import dev.example.dots.provider.OpenAiCompatibleProvider
import dev.example.dots.settings.AndroidKeystoreCipher
import dev.example.dots.settings.SettingsRepository
import dev.example.dots.settings.settingsDataStore
import dev.example.dots.termux.FreeLlmHostRepository

/**
 * Application entry point holding app-scoped dependencies.
 */
class DotsApp : Application() {
    val apiHttpClient by lazy {
        OpenAiCompatibleProvider.defaultClient()
    }

    val llmProvider: LLMProvider by lazy {
        OpenAiCompatibleProvider(apiHttpClient)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(
            dataStore = applicationContext.settingsDataStore,
            cipher = AndroidKeystoreCipher(),
        )
    }

    val database: DotsDatabase by lazy {
        DotsDatabase.create(applicationContext)
    }

    val chatRepository: ChatRepository by lazy {
        ChatRepository(database.chatDao())
    }

    val mcpRepository: McpRepository by lazy {
        McpRepository(
            applicationContext.settingsDataStore,
            AndroidKeystoreCipher("dots_mcp_access_token_aes_gcm"),
        )
    }

    val mcpClient: McpClient by lazy {
        McpClient(apiHttpClient)
    }

    val freeLlmHostRepository: FreeLlmHostRepository by lazy {
        FreeLlmHostRepository(applicationContext.settingsDataStore)
    }
}
