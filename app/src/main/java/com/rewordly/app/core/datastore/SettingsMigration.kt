package com.rewordly.app.core.datastore

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

internal val encryptedApiKey = stringPreferencesKey("ai_api_key_encrypted")

internal val keyOwner = stringPreferencesKey("ai_key_owner")

/** Copy ordinary preferences once. DataStore runs cleanUp only after the new file is durable. */
internal class SettingsMigration(private val device: DataStore<Preferences>) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        device.data.first().asMap().keys.any { it != encryptedApiKey && it != keyOwner }

    override suspend fun migrate(currentData: Preferences): Preferences {
        // Existing settings win on retry or restore. The device key never enters the backed-up file.
        if (currentData.asMap().isNotEmpty()) return currentData
        return device.data.first().toMutablePreferences().apply {
            remove(encryptedApiKey)
            remove(keyOwner)
        }
    }

    override suspend fun cleanUp() {
        device.edit { prefs ->
            val key = prefs[encryptedApiKey]
            val owner = prefs[keyOwner]
            prefs.clear()
            if (owner != null) prefs[keyOwner] = owner
            if (key != null) prefs[encryptedApiKey] = key
        }
    }
}
