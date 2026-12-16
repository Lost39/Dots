package dev.example.dots.mcp

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.example.dots.settings.SecretCipher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class McpRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class TestCipher : SecretCipher {
        override fun encrypt(plaintext: String): String = "ENC(${plaintext.reversed()})"
        override fun decrypt(ciphertext: String): String =
            ciphertext.removePrefix("ENC(").removeSuffix(")").reversed()
    }

    @Test
    fun savesEncryptedTokensAndPersistsServerChanges() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("mcp.preferences_pb") },
        )
        val repository = McpRepository(dataStore, TestCipher())
        val secret = "private-access-token"
        repository.save(
            McpServer(
                id = "server-1",
                name = "Docs",
                endpoint = "https://example.com/mcp/",
                accessToken = secret,
            ),
        )

        val rawPreferences = dataStore.data.first().toString()
        assertFalse(rawPreferences.contains(secret))
        assertEquals(
            listOf(McpServer("server-1", "Docs", "https://example.com/mcp", secret)),
            repository.servers.first(),
        )

        repository.delete("server-1")
        assertEquals(emptyList<McpServer>(), repository.servers.first())
    }
}
