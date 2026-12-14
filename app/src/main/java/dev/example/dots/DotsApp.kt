package dev.example.dots

import android.app.Application
import dev.example.dots.data.ChatRepository
import dev.example.dots.data.DotsDatabase
import dev.example.dots.provider.LLMProvider
import dev.example.dots.provider.OpenAiCompatibleProvider
import dev.example.dots.settings.AndroidKeystoreCipher
import dev.example.dots.settings.SettingsRepository
import dev.example.dots.settings.settingsDataStore

/**
 * Application entry point holding app-scoped dependencies.
 */
class DotsApp : Application() {
    val llmProvider: LLMProvider by lazy {
        OpenAiCompatibleProvider()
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
}
