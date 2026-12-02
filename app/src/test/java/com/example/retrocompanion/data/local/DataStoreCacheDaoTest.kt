package com.example.retrocompanion.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreCacheDaoTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dataStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { File(tempFolder.root, "cache.preferences_pb") })

    private fun entry(
        key: String,
        json: String = "{}",
        timestamp: Long = 1_000L,
    ) = CacheEntryEntity(cacheKey = key, json = json, timestampMillis = timestamp)

    @Test
    fun `a missing key reads as null`() =
        runTest {
            assertNull(DataStoreCacheDao(dataStore()).get("sample_user:home"))
        }

    @Test
    fun `an upserted entry round trips`() =
        runTest {
            val dao = DataStoreCacheDao(dataStore())
            val stored = entry("sample_user:home", json = """{"a":1}""", timestamp = 42L)

            dao.upsert(stored)

            assertEquals(stored, dao.get("sample_user:home"))
        }

    @Test
    fun `upserting the same key replaces the previous entry`() =
        runTest {
            val dao = DataStoreCacheDao(dataStore())
            dao.upsert(entry("sample_user:home", json = "old", timestamp = 1L))
            dao.upsert(entry("sample_user:home", json = "new", timestamp = 2L))

            assertEquals(entry("sample_user:home", json = "new", timestamp = 2L), dao.get("sample_user:home"))
        }

    @Test
    fun `a corrupt stored value reads as null instead of throwing`() =
        runTest {
            val store = dataStore()
            store.edit { it[stringPreferencesKey("sample_user:home")] = "{not valid json" }

            assertNull(DataStoreCacheDao(store).get("sample_user:home"))
        }

    @Test
    fun `clearing one user removes only that user's entries`() =
        runTest {
            val dao = DataStoreCacheDao(dataStore())
            dao.upsert(entry("sample_user:home"))
            dao.upsert(entry("sample_user:game_info:7"))
            dao.upsert(entry("other_user:home"))

            dao.clearForUser("sample_user:")

            assertNull(dao.get("sample_user:home"))
            assertNull(dao.get("sample_user:game_info:7"))
            assertNotNull(dao.get("other_user:home"))
        }

    @Test
    fun `clearing all removes every entry`() =
        runTest {
            val dao = DataStoreCacheDao(dataStore())
            dao.upsert(entry("sample_user:home"))
            dao.upsert(entry("other_user:home"))

            dao.clearAll()

            assertNull(dao.get("sample_user:home"))
            assertNull(dao.get("other_user:home"))
        }
}
