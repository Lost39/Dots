package dev.example.dots.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeCipher : SecretCipher {
        override fun encrypt(plaintext: String): String =
            if (plaintext.isEmpty()) "" else "ENC(${plaintext.reversed()})"

        override fun decrypt(ciphertext: String): String =
            if (ciphertext.isEmpty()) "" else ciphertext.removePrefix("ENC(").removeSuffix(")").reversed()
    }

    @Test
    fun saveProfile_encryptsApiKeyInStoreAndDecryptsOnRead() = runTest {
        val prefsFile = tempFolder.newFile("test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { prefsFile },
        )
        val repo = SettingsRepository(dataStore, FakeCipher())

        val secretKey = "sk-super-secret-value-9999"
        val profile = ProviderProfile(
            id = "p1",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            apiKey = secretKey,
            modelName = "gpt-4o-mini",
            systemPrompt = "Be concise.",
        )
        repo.saveProfile(profile)

        val rawJson = dataStore.data.first()[SettingsRepository.PROFILES_JSON].orEmpty()
        assertFalse(rawJson.contains(secretKey))
        assertTrue(rawJson.contains("ENC("))

        val loaded = repo.state.first()
        assertEquals(1, loaded.profiles.size)
        assertEquals(secretKey, loaded.profiles.first().apiKey)
        assertEquals("p1", loaded.activeProfileId)
    }

    @Test
    fun editDeleteAndSelectActiveProfile_updatesStateCorrectly() = runTest {
        val prefsFile = tempFolder.newFile("test2.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { prefsFile },
        )
        val repo = SettingsRepository(dataStore, FakeCipher())

        val p1 = ProviderProfile(
            id = "p1",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            apiKey = "sk-111111111111",
            modelName = "gpt-4o-mini",
        )
        val p2 = ProviderProfile(
            id = "p2",
            name = "Ollama",
            baseUrl = "http://10.0.2.2:11434/v1",
            apiKey = "",
            modelName = "llama3.2",
        )
        repo.saveProfile(p1)
        repo.saveProfile(p2)
        repo.selectActiveProfile("p2")

        assertEquals("p2", repo.state.first().activeProfileId)

        repo.saveProfile(p2.copy(modelName = "qwen2.5"))
        assertEquals("qwen2.5", repo.state.first().activeProfile?.modelName)

        repo.deleteProfile("p2")
        val afterDelete = repo.state.first()
        assertEquals(listOf("p1"), afterDelete.profiles.map { it.id })
        assertEquals("p1", afterDelete.activeProfileId)

        repo.deleteProfile("p1")
        assertNull(repo.state.first().activeProfileId)
    }

    @Test
    fun maskApiKey_hidesMiddleCharacters() {
        assertEquals("Not set", maskApiKey(""))
        assertEquals("••••••••", maskApiKey("short"))
        assertEquals("sk-a••••wxyz", maskApiKey("sk-abcdefwxyz"))
    }
}
