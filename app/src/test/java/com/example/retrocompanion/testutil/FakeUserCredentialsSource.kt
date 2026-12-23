package com.example.retrocompanion.testutil

import com.example.retrocompanion.data.local.UserCredentialsSource
import com.example.retrocompanion.data.model.ThemeMode
import com.example.retrocompanion.data.model.UserCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeUserCredentialsSource(
    initial: UserCredentials = UserCredentials(),
    initialFavorites: Set<Int> = emptySet(),
    initialThemeMode: ThemeMode = ThemeMode.SYSTEM,
    initialUnlockNotifications: Boolean = false,
) : UserCredentialsSource {
    private val state = MutableStateFlow(initial)
    override val userCredentialsFlow: Flow<UserCredentials> = state

    private val favoritesState = MutableStateFlow(initialFavorites)
    override val favoriteGameIdsFlow: Flow<Set<Int>> = favoritesState

    private val themeModeState = MutableStateFlow(initialThemeMode)
    override val themeModeFlow: Flow<ThemeMode> = themeModeState

    private val unlockNotificationsState = MutableStateFlow(initialUnlockNotifications)
    override val unlockNotificationsEnabledFlow: Flow<Boolean> = unlockNotificationsState

    private val unplayedSystemsState = MutableStateFlow(setOf(4, 5, 6))
    override val unplayedSystemIdsFlow: Flow<Set<Int>> = unplayedSystemsState

    private val unplayedSeriesState = MutableStateFlow<String?>(null)
    override val unplayedSeriesIdFlow: Flow<String?> = unplayedSeriesState

    var lastSavedUsername: String? = null
        private set
    var lastSavedApiKey: String? = null
        private set
    var clearCount: Int = 0
        private set

    override suspend fun saveUserCredentials(
        username: String,
        apiKey: String,
    ) {
        lastSavedUsername = username
        lastSavedApiKey = apiKey
        state.value = UserCredentials(username = username, apiKey = apiKey)
    }

    override suspend fun clearCredentials() {
        clearCount++
        state.value = UserCredentials()
        favoritesState.value = emptySet()
        unlockNotificationsState.value = false
    }

    override suspend fun toggleFavoriteGame(gameId: Int) {
        val current = favoritesState.value.toMutableSet()
        if (current.contains(gameId)) {
            current.remove(gameId)
        } else {
            current.add(gameId)
        }
        favoritesState.value = current
    }

    override suspend fun setUnlockNotificationsEnabled(enabled: Boolean) {
        unlockNotificationsState.value = enabled
    }

    override suspend fun setUnplayedSystemIds(ids: Set<Int>) {
        unplayedSystemsState.value = ids
    }

    override suspend fun setUnplayedSeriesId(id: String?) {
        unplayedSeriesState.value = id
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        themeModeState.value = mode
    }
}
