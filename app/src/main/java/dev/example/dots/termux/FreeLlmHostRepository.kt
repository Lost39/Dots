package dev.example.dots.termux

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FreeLlmHostRepository(private val dataStore: DataStore<Preferences>) {
    val alwaysAllowManagedActions: Flow<Boolean> = dataStore.data.map { preferences ->
        preferences[ALWAYS_ALLOW_MANAGED_ACTIONS] ?: false
    }

    suspend fun setAlwaysAllowManagedActions(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[ALWAYS_ALLOW_MANAGED_ACTIONS] = enabled
        }
    }

    private companion object {
        val ALWAYS_ALLOW_MANAGED_ACTIONS = booleanPreferencesKey("freellmapi_always_allow_managed_actions")
    }
}
