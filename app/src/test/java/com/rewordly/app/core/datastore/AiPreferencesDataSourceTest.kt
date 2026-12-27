package com.rewordly.app.core.datastore

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.rewordly.app.domain.model.AiProvider
import com.rewordly.app.domain.model.AiSettings
import com.rewordly.app.testing.FakeSecretCipher
import com.rewordly.app.testing.InMemoryPreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPreferencesDataSourceTest {
    private val store = InMemoryPreferencesDataStore()
    private val cipher = FakeSecretCipher()
    private val device = InMemoryPreferencesDataStore()
    private val source = AiPreferencesDataSource(store, device, cipher)

    /** Everything actually written to preferences, whatever it is keyed under. */
    private suspend fun storedValues(): List<String> = device.data.first().asMap().values.filterIsInstance<String>()

    @Test
    fun migration_keepsTheExistingKeyLocalAndPreservesOtherSettings() = runTest {
        val provider = stringPreferencesKey("ai_provider")
        device.edit {
            it[provider] = AiProvider.OPENAI.name
            it[stringPreferencesKey("ai_api_key_encrypted")] = cipher.encrypt(API_KEY)
        }
        val migration = SettingsMigration(device)
        assertTrue(migration.shouldMigrate(emptyPreferences()))
        store.updateData { migration.migrate(it) }
        assertEquals(setOf(provider), store.data.first().asMap().keys)
        migration.cleanUp()
        assertFalse(migration.shouldMigrate(store.data.first()))
        assertEquals("", source.settings.first().apiKey)
        val restored = AiPreferencesDataSource(store, InMemoryPreferencesDataStore(), cipher).settings.first()
        assertEquals(AiProvider.OPENAI, restored.provider)
        assertEquals("", restored.apiKey)
    }

    @Test
    fun anEmptyStore_readsAsUnconfigured() = runTest {
        assertEquals(AiSettings(), source.settings.first())
    }

    @Test
    fun theKeyIsNeverWrittenInTheClear() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey(API_KEY)
        assertFalse(store.data.first().asMap().values.contains(API_KEY))
        assertFalse("the raw key reached preferences", storedValues().contains(API_KEY))
        assertTrue("nothing was encrypted", storedValues().any { it.startsWith("enc:") })
    }

    @Test
    fun theKeyRoundTripsThroughTheCipher() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey(API_KEY)
        assertEquals(API_KEY, source.settings.first().apiKey)
    }

    @Test
    fun aPastedKeyLosesItsSurroundingWhitespace() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey("  $API_KEY\n")
        assertEquals(API_KEY, source.settings.first().apiKey)
    }

    @Test
    fun clearingTheKey_removesEveryTraceOfIt() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey(API_KEY)
        source.setApiKey(null)
        assertEquals("", source.settings.first().apiKey)
        assertTrue(storedValues().isEmpty())
    }

    @Test
    fun aBlankKey_isTreatedAsNoKeyAtAll() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey(API_KEY)
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey("   ")
        assertEquals("", source.settings.first().apiKey)
    }

    @Test
    fun switchingProvider_clearsTheModelThatBelongedToTheOldOne() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setModel("gpt-6-luna")
        source.setProvider(AiProvider.ANTHROPIC)
        val settings = source.settings.first()
        assertEquals(AiProvider.ANTHROPIC, settings.provider)
        assertEquals("", settings.model)
        assertEquals(AiProvider.ANTHROPIC.defaultModel, settings.effectiveModel)
    }

    @Test
    fun reselectingTheSameProvider_keepsTheModel() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setModel("gpt-6-luna")
        source.setProvider(AiProvider.OPENAI)
        assertEquals("gpt-6-luna", source.settings.first().model)
    }

    @Test
    fun differentProviderCannotUseThePreviousKey() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setApiKey(API_KEY)
        source.setProvider(AiProvider.GOOGLE)
        assertFalse(source.settings.first().isReady)
        source.setProvider(AiProvider.OPENAI)
        assertEquals(API_KEY, source.settings.first().apiKey)
    }

    @Test
    fun clearingTheProvider_keepsTheKeyForLater() = runTest {
        source.setProvider(AiProvider.GOOGLE)
        source.setApiKey(API_KEY)
        source.setProvider(null)
        val settings = source.settings.first()
        assertEquals(null, settings.provider)
        assertEquals("", settings.apiKey)
        assertFalse(settings.isReady)
    }

    @Test
    fun aBlankModel_restoresTheProviderDefault() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setModel("gpt-6-luna")
        source.setModel("   ")
        assertEquals("", source.settings.first().model)
    }

    @Test
    fun aStoredModelIsTrimmed() = runTest {
        source.setProvider(AiProvider.OPENAI)
        source.setModel("  gpt-6-luna  ")
        assertEquals("gpt-6-luna", source.settings.first().model)
    }

    private companion object {
        const val API_KEY = "sk-proj-abcdefghijklmnop"
    }
}
