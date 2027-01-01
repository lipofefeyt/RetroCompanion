package com.example.retrocompanion.data.polling

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PollingStateStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sample =
        PollingState(
            username = "sample_user",
            lastRunMillis = 1_700_000_000_000L,
            highWaterDate = "2026-01-02 03:04:05",
            seen =
                listOf(
                    SeenUnlock(achievementId = 11, date = "2026-01-02 03:04:05"),
                    SeenUnlock(achievementId = 12, date = "2026-01-01 00:00:00"),
                ),
        )

    private val dataStore =
        PreferenceDataStoreFactory.create(produceFile = { File(tempFolder.root, "polling.preferences_pb") })

    @Test
    fun `encoding then decoding returns the same state`() {
        assertEquals(sample, decodePollingState(encodePollingState(sample)))
    }

    @Test
    fun `missing blank or corrupt stored state decodes to a fresh baseline state`() {
        val fresh = PollingState()
        assertEquals(fresh, decodePollingState(null))
        assertEquals(fresh, decodePollingState(""))
        assertEquals(fresh, decodePollingState("   "))
        assertEquals(fresh, decodePollingState("{not valid json"))
        assertEquals(fresh, decodePollingState("null"))
    }

    @Test
    fun `a store with nothing saved loads the fresh state`() =
        runTest {
            assertEquals(PollingState(), DataStorePollingStateStore(dataStore).load())
        }

    @Test
    fun `saved state loads back`() =
        runTest {
            val store = DataStorePollingStateStore(dataStore)
            store.save(sample)

            assertEquals(sample, store.load())
        }

    @Test
    fun `saving again replaces the previous state`() =
        runTest {
            val store = DataStorePollingStateStore(dataStore)
            store.save(sample)
            val newer = sample.copy(lastRunMillis = 1_700_000_900_000L, seen = emptyList())
            store.save(newer)

            assertEquals(newer, store.load())
        }

    @Test
    fun `state persists across store instances over the same file`() =
        runTest {
            DataStorePollingStateStore(dataStore).save(sample)

            assertEquals(sample, DataStorePollingStateStore(dataStore).load())
        }

    @Test
    fun `corrupt stored json loads as the fresh state instead of throwing`() =
        runTest {
            dataStore.edit { it[stringPreferencesKey("polling_state_json")] = "{broken" }

            assertEquals(PollingState(), DataStorePollingStateStore(dataStore).load())
            // And the raw value is still readable, i.e. loading did not crash the store.
            assertEquals("{broken", dataStore.data.first()[stringPreferencesKey("polling_state_json")])
        }
}
