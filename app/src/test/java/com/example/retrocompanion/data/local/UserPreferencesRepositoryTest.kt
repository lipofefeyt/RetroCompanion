package com.example.retrocompanion.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.retrocompanion.data.model.ThemeMode
import com.example.retrocompanion.data.model.UserCredentials
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Reversible stand-in cipher: the stored form is visibly different from the plaintext. */
private class ReversibleCipher : CredentialsCipher {
    override fun encrypt(plaintext: String): String = "enc(" + plaintext.reversed() + ")"

    override fun decrypt(ciphertext: String): String? =
        if (ciphertext.startsWith("enc(") && ciphertext.endsWith(")")) {
            ciphertext.removePrefix("enc(").removeSuffix(")").reversed()
        } else {
            null
        }
}

class UserPreferencesRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dataStore(file: File = File(tempFolder.root, "prefs.preferences_pb")): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { file })

    private fun repo(
        store: DataStore<Preferences> = dataStore(),
        cipher: CredentialsCipher = ReversibleCipher(),
    ) = UserPreferencesRepository(store, cipher)

    @Test
    fun `a fresh store has no credentials, no favorites, system theme and notifications off`() =
        runTest {
            val repository = repo()
            assertEquals(UserCredentials(), repository.userCredentialsFlow.first())
            assertTrue(repository.favoriteGameIdsFlow.first().isEmpty())
            assertEquals(ThemeMode.SYSTEM, repository.themeModeFlow.first())
            assertFalse(repository.unlockNotificationsEnabledFlow.first())
        }

    @Test
    fun `saved credentials round trip and are trimmed`() =
        runTest {
            val repository = repo()
            repository.saveUserCredentials("  sample_user ", " sample-api-key  ")

            val credentials = repository.userCredentialsFlow.first()
            assertEquals(UserCredentials(username = "sample_user", apiKey = "sample-api-key"), credentials)
            assertTrue(credentials.isValid)
        }

    @Test
    fun `credentials are stored encrypted, never as plaintext`() =
        runTest {
            val store = dataStore()
            repo(store).saveUserCredentials("sample_user", "sample-api-key")

            val stored =
                store.data
                    .first()
                    .asMap()
                    .values
                    .map { it.toString() }
            assertTrue(stored.isNotEmpty())
            assertTrue(stored.none { "sample_user" in it || "sample-api-key" in it })
        }

    @Test
    fun `credentials that fail to decrypt read back as empty instead of throwing`() =
        runTest {
            val store = dataStore()
            repo(store).saveUserCredentials("sample_user", "sample-api-key")

            val unreadable =
                object : CredentialsCipher {
                    override fun encrypt(plaintext: String) = plaintext

                    override fun decrypt(ciphertext: String): String? = null
                }

            assertEquals(UserCredentials(), repo(store, unreadable).userCredentialsFlow.first())
        }

    @Test
    fun `credentials persist across repository instances over the same file`() =
        runTest {
            val file = File(tempFolder.root, "shared.preferences_pb")
            val store = dataStore(file)
            repo(store).saveUserCredentials("sample_user", "sample-api-key")

            assertEquals(
                UserCredentials(username = "sample_user", apiKey = "sample-api-key"),
                repo(store).userCredentialsFlow.first(),
            )
        }

    @Test
    fun `toggling a favorite adds it and toggling again removes it`() =
        runTest {
            val repository = repo()
            repository.toggleFavoriteGame(7)
            repository.toggleFavoriteGame(9)
            assertEquals(setOf(7, 9), repository.favoriteGameIdsFlow.first())

            repository.toggleFavoriteGame(7)
            assertEquals(setOf(9), repository.favoriteGameIdsFlow.first())
        }

    @Test
    fun `non numeric stored favorite ids are ignored`() =
        runTest {
            val store = dataStore()
            store.edit { it[stringSetPreferencesKey("pinned_game_ids")] = setOf("1", "not-a-number", "3") }

            assertEquals(setOf(1, 3), repo(store).favoriteGameIdsFlow.first())
        }

    @Test
    fun `theme mode persists`() =
        runTest {
            val repository = repo()
            repository.setThemeMode(ThemeMode.DARK)
            assertEquals(ThemeMode.DARK, repository.themeModeFlow.first())

            repository.setThemeMode(ThemeMode.LIGHT)
            assertEquals(ThemeMode.LIGHT, repository.themeModeFlow.first())
        }

    @Test
    fun `an unknown stored theme falls back to system`() =
        runTest {
            val store = dataStore()
            store.edit { it[stringPreferencesKey("theme_mode")] = "SEPIA" }

            assertEquals(ThemeMode.SYSTEM, repo(store).themeModeFlow.first())
        }

    @Test
    fun `unlock notification opt-in persists`() =
        runTest {
            val repository = repo()
            repository.setUnlockNotificationsEnabled(true)
            assertTrue(repository.unlockNotificationsEnabledFlow.first())

            repository.setUnlockNotificationsEnabled(false)
            assertFalse(repository.unlockNotificationsEnabledFlow.first())
        }

    @Test
    fun `unplayed systems default to all three, persist, can be empty and survive clearing`() =
        runTest {
            val repository = repo()
            assertEquals(setOf(4, 5, 6), repository.unplayedSystemIdsFlow.first())

            repository.setUnplayedSystemIds(setOf(5))
            repository.clearCredentials()
            assertEquals(setOf(5), repository.unplayedSystemIdsFlow.first())

            repository.setUnplayedSystemIds(emptySet())
            assertTrue(repository.unplayedSystemIdsFlow.first().isEmpty())
        }

    @Test
    fun `unplayed series defaults to all, persists, survives clearing and can be unset`() =
        runTest {
            val repository = repo()
            assertEquals(null, repository.unplayedSeriesIdFlow.first())

            repository.setUnplayedSeriesId("pokemon")
            repository.clearCredentials()
            assertEquals("pokemon", repository.unplayedSeriesIdFlow.first())

            repository.setUnplayedSeriesId(null)
            assertEquals(null, repository.unplayedSeriesIdFlow.first())
        }

    @Test
    fun `clearing credentials also clears favorites and the notification opt-in but keeps the theme`() =
        runTest {
            val repository = repo()
            repository.saveUserCredentials("sample_user", "sample-api-key")
            repository.toggleFavoriteGame(7)
            repository.setUnlockNotificationsEnabled(true)
            repository.setThemeMode(ThemeMode.DARK)

            repository.clearCredentials()

            assertEquals(UserCredentials(), repository.userCredentialsFlow.first())
            assertTrue(repository.favoriteGameIdsFlow.first().isEmpty())
            assertFalse(repository.unlockNotificationsEnabledFlow.first())
            assertEquals(ThemeMode.DARK, repository.themeModeFlow.first())
        }
}
