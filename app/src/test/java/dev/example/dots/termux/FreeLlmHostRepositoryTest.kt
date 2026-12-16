package dev.example.dots.termux

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FreeLlmHostRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun managedActionPermission_isOffByDefaultAndPersistsOptIn() = runTest {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("host.preferences_pb") },
        )
        val repository = FreeLlmHostRepository(dataStore)

        assertFalse(repository.alwaysAllowManagedActions.first())
        repository.setAlwaysAllowManagedActions(true)
        assertTrue(repository.alwaysAllowManagedActions.first())
        repository.setAlwaysAllowManagedActions(false)
        assertFalse(repository.alwaysAllowManagedActions.first())
    }
}
