package com.example.retrocompanion.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.retrocompanion.data.model.ThemeMode
import com.example.retrocompanion.data.model.UserCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "retro_user_prefs")

/**
 * Decodes stored, encrypted credential fields back into [UserCredentials].
 * Pure function (no Android/Context dependency) so it can be unit tested directly:
 * if either field is missing or fails to decrypt, returns an empty/invalid
 * [UserCredentials] instead of throwing.
 */
fun decodeCredentials(
    encryptedUsername: String?,
    encryptedApiKey: String?,
    cipher: CredentialsCipher,
): UserCredentials {
    if (encryptedUsername.isNullOrEmpty() || encryptedApiKey.isNullOrEmpty()) {
        return UserCredentials()
    }
    val username = cipher.decrypt(encryptedUsername) ?: return UserCredentials()
    val apiKey = cipher.decrypt(encryptedApiKey) ?: return UserCredentials()
    return UserCredentials(username = username, apiKey = apiKey)
}

/** Game Boy, Game Boy Advance and Game Boy Color. */
val DEFAULT_UNPLAYED_SYSTEM_IDS = setOf(4, 5, 6)

class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: CredentialsCipher,
) : UserCredentialsSource {
    constructor(
        context: Context,
        cipher: CredentialsCipher = AndroidKeystoreCredentialsCipherFactory.create(context),
    ) : this(context.dataStore, cipher)

    private object PreferencesKeys {
        val USERNAME = stringPreferencesKey("ra_username_enc")
        val API_KEY = stringPreferencesKey("ra_api_key_enc")
        val PINNED_GAME_IDS = stringSetPreferencesKey("pinned_game_ids")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val UNLOCK_NOTIFICATIONS = booleanPreferencesKey("unlock_notifications_enabled")
        val UNPLAYED_SYSTEM_IDS = stringSetPreferencesKey("unplayed_system_ids")
        val UNPLAYED_SERIES_ID = stringPreferencesKey("unplayed_series_id")
    }

    override val userCredentialsFlow: Flow<UserCredentials> =
        dataStore.data
            .map { preferences ->
                decodeCredentials(
                    encryptedUsername = preferences[PreferencesKeys.USERNAME],
                    encryptedApiKey = preferences[PreferencesKeys.API_KEY],
                    cipher = cipher,
                )
            }

    override val favoriteGameIdsFlow: Flow<Set<Int>> =
        dataStore.data
            .map { preferences ->
                preferences[PreferencesKeys.PINNED_GAME_IDS]
                    ?.mapNotNull { it.toIntOrNull() }
                    ?.toSet()
                    .orEmpty()
            }

    override suspend fun saveUserCredentials(
        username: String,
        apiKey: String,
    ) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.USERNAME] = cipher.encrypt(username.trim())
            preferences[PreferencesKeys.API_KEY] = cipher.encrypt(apiKey.trim())
        }
    }

    override suspend fun clearCredentials() {
        dataStore.edit { preferences ->
            preferences.remove(PreferencesKeys.USERNAME)
            preferences.remove(PreferencesKeys.API_KEY)
            preferences.remove(PreferencesKeys.PINNED_GAME_IDS)
            preferences.remove(PreferencesKeys.UNLOCK_NOTIFICATIONS)
        }
    }

    override val themeModeFlow: Flow<ThemeMode> =
        dataStore.data
            .map { preferences ->
                preferences[PreferencesKeys.THEME_MODE]?.let { stored ->
                    runCatching { ThemeMode.valueOf(stored) }.getOrNull()
                } ?: ThemeMode.SYSTEM
            }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.THEME_MODE] = mode.name
        }
    }

    override val unlockNotificationsEnabledFlow: Flow<Boolean> =
        dataStore.data
            .map { preferences -> preferences[PreferencesKeys.UNLOCK_NOTIFICATIONS] ?: false }

    override suspend fun setUnlockNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.UNLOCK_NOTIFICATIONS] = enabled
        }
    }

    // Not removed by clearCredentials: it is a display choice, like the theme.
    override val unplayedSystemIdsFlow: Flow<Set<Int>> =
        dataStore.data
            .map { preferences ->
                preferences[PreferencesKeys.UNPLAYED_SYSTEM_IDS]
                    ?.mapNotNull { it.toIntOrNull() }
                    ?.toSet()
                    ?: DEFAULT_UNPLAYED_SYSTEM_IDS
            }

    override suspend fun setUnplayedSystemIds(ids: Set<Int>) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.UNPLAYED_SYSTEM_IDS] = ids.mapTo(HashSet()) { it.toString() }
        }
    }

    override val unplayedSeriesIdFlow: Flow<String?> =
        dataStore.data
            .map { preferences -> preferences[PreferencesKeys.UNPLAYED_SERIES_ID] }

    override suspend fun setUnplayedSeriesId(id: String?) {
        dataStore.edit { preferences ->
            if (id == null) {
                preferences.remove(PreferencesKeys.UNPLAYED_SERIES_ID)
            } else {
                preferences[PreferencesKeys.UNPLAYED_SERIES_ID] = id
            }
        }
    }

    override suspend fun toggleFavoriteGame(gameId: Int) {
        dataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.PINNED_GAME_IDS].orEmpty().toMutableSet()
            val idString = gameId.toString()
            if (current.contains(idString)) {
                current.remove(idString)
            } else {
                current.add(idString)
            }
            preferences[PreferencesKeys.PINNED_GAME_IDS] = current
        }
    }
}
