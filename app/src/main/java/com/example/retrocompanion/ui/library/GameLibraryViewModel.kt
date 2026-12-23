package com.example.retrocompanion.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.retrocompanion.data.local.CacheKeys
import com.example.retrocompanion.data.local.DataStoreCacheDao
import com.example.retrocompanion.data.local.DataStoreWishlistRepository
import com.example.retrocompanion.data.local.GameListCache
import com.example.retrocompanion.data.local.ResponseCache
import com.example.retrocompanion.data.local.UserCredentialsSource
import com.example.retrocompanion.data.local.UserPreferencesRepository
import com.example.retrocompanion.data.local.WishlistSource
import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.GameProgressSummary
import com.example.retrocompanion.data.model.UserCredentials
import com.example.retrocompanion.data.model.WishlistEntry
import com.example.retrocompanion.data.remote.RetroApiException
import com.example.retrocompanion.data.repository.GameListStore
import com.example.retrocompanion.data.repository.RetroAchievementsRepository
import com.example.retrocompanion.ui.common.CredentialsStatus
import com.example.retrocompanion.ui.common.SectionState
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.reflect.Type

class GameLibraryViewModel
    @JvmOverloads
    constructor(
        application: Application,
        private val userPreferencesRepository: UserCredentialsSource = UserPreferencesRepository(application),
        private val repository: RetroAchievementsRepository = RetroAchievementsRepository(),
        private val responseCache: ResponseCache = ResponseCache(DataStoreCacheDao(application)),
        private val wishlistSource: WishlistSource = DataStoreWishlistRepository(application),
        private val gameListStore: GameListStore = GameListStore(repository, GameListCache(application)),
        private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    ) : AndroidViewModel(application) {
        private val _uiState = MutableStateFlow(GameLibraryUiState())
        val uiState: StateFlow<GameLibraryUiState> = _uiState.asStateFlow()

        private var currentCredentials: UserCredentials = UserCredentials()
        private var gameListJob: Job? = null

        init {
            viewModelScope.launch {
                userPreferencesRepository.userCredentialsFlow.collectLatest { credentials ->
                    currentCredentials = credentials
                    if (!credentials.isValid) {
                        gameListJob?.cancel()
                        _uiState.update {
                            GameLibraryUiState(
                                credentialsStatus = CredentialsStatus.Missing,
                                selectedSystemIds = it.selectedSystemIds,
                                selectedSeriesId = it.selectedSeriesId,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(credentialsStatus = CredentialsStatus.Present) }
                        loadLibrary(credentials)
                    }
                }
            }
            viewModelScope.launch {
                userPreferencesRepository.favoriteGameIdsFlow.collectLatest { ids ->
                    _uiState.update { it.copy(favoriteGameIds = ids) }
                }
            }
            viewModelScope.launch {
                wishlistSource.wishlistFlow.collectLatest { entries ->
                    _uiState.update { it.copy(wishlistEntries = entries) }
                }
            }
            viewModelScope.launch {
                userPreferencesRepository.unplayedSystemIdsFlow.collectLatest { ids ->
                    _uiState.update { it.copy(selectedSystemIds = ids) }
                }
            }
            viewModelScope.launch {
                userPreferencesRepository.unplayedSeriesIdFlow.collectLatest { id ->
                    _uiState.update { it.copy(selectedSeriesId = id) }
                }
            }
            viewModelScope.launch {
                _uiState
                    .map { Triple(it.showUnplayedOnly, it.selectedSystemIds, it.credentialsStatus) }
                    .distinctUntilChanged()
                    .collect { loadGameLists() }
            }
            viewModelScope.launch {
                _uiState
                    .map { it.unplayedInput() }
                    .distinctUntilChanged()
                    .collectLatest { input ->
                        val result = input?.let { withContext(computeDispatcher) { compute(it) } }
                        _uiState.update {
                            it.copy(unplayed = result?.games, seriesHasGames = result?.seriesHasGames == true)
                        }
                    }
            }
        }

        /** What the Unplayed list is computed from. */
        private data class UnplayedInput(
            val progress: List<GameProgressSummary>,
            val lists: List<List<GameListEntry>>,
            val showSubsets: Boolean,
            val query: String,
            val series: SeriesPreset?,
        )

        private data class UnplayedResult(
            val games: List<UnplayedGame>,
            val seriesHasGames: Boolean,
        )

        private fun compute(input: UnplayedInput): UnplayedResult {
            val all = input.lists.flatten()
            // Before removing started games: a started base game still puts its subsets in the series.
            val inScope = input.series?.let { all.inSeries(it) } ?: all
            return UnplayedResult(
                games = unplayedGames(inScope, input.progress, input.showSubsets, input.query),
                seriesHasGames = input.series != null && inScope.any { input.showSubsets || !it.isSubset },
            )
        }

        /** Null unless the filter is on and the user's progress is there to compare against. */
        private fun GameLibraryUiState.unplayedInput(): UnplayedInput? {
            val progress = (games as? SectionState.Success)?.data
            if (!showUnplayedOnly || progress == null) return null
            val lists = selectedSystemIds.orEmpty().mapNotNull { systemLists[it]?.games }
            return UnplayedInput(progress, lists, showSubsets, searchQuery, selectedSeries)
        }

        /**
         * Loads the selected systems' lists, only while the Unplayed filter is on. The previous
         * load is cancelled without waiting for it, so saved lists show straight away.
         */
        private fun loadGameLists() {
            gameListJob?.cancel()
            val state = _uiState.value
            val systemIds = state.selectedSystemIds.orEmpty()
            val credentials = currentCredentials
            if (!state.showUnplayedOnly || systemIds.isEmpty() || !credentials.isValid) return
            gameListJob =
                viewModelScope.launch {
                    gameListStore.gameLists(credentials, systemIds).collect { list ->
                        _uiState.update { it.copy(systemLists = it.systemLists + (list.consoleId to list)) }
                    }
                }
        }

        fun retryGameLists() {
            // Forget the failures, so those systems show as loading again.
            _uiState.update { state ->
                state.copy(
                    systemLists =
                        state.systemLists
                            .filterValues { it.games != null }
                            .mapValues { it.value.copy(error = null) },
                )
            }
            loadGameLists()
        }

        fun onUnplayedFilterChanged(showUnplayedOnly: Boolean) {
            _uiState.update {
                it.copy(
                    showUnplayedOnly = showUnplayedOnly,
                    showWishlistOnly = it.showWishlistOnly && !showUnplayedOnly,
                )
            }
        }

        fun toggleSystem(systemId: Int) {
            val current = _uiState.value.selectedSystemIds ?: return
            val next = if (systemId in current) current - systemId else current + systemId
            viewModelScope.launch { userPreferencesRepository.setUnplayedSystemIds(next) }
        }

        /** @param seriesId null for all series. */
        fun onSeriesSelected(seriesId: String?) {
            viewModelScope.launch { userPreferencesRepository.setUnplayedSeriesId(seriesId) }
        }

        fun onShowSubsetsChanged(showSubsets: Boolean) {
            _uiState.update { it.copy(showSubsets = showSubsets) }
        }

        fun toggleWishlist(game: GameProgressSummary) {
            viewModelScope.launch {
                wishlistSource.toggle(
                    WishlistEntry(
                        gameId = game.gameId,
                        title = game.title,
                        consoleName = game.consoleName,
                        imageIcon = game.imageIcon,
                    ),
                )
            }
        }

        /**
         * One-way import of the site's Want to Play list: adds games to the local wishlist and never
         * removes anything. (The Web API can't write to the site list, so nothing goes back.)
         */
        fun importWantToPlay() {
            if (_uiState.value.wishlistImport == WishlistImportState.Running) return
            val credentials = currentCredentials
            if (!credentials.isValid) {
                _uiState.update {
                    it.copy(
                        wishlistImport =
                            WishlistImportState.Failed(
                                "Save your username and API key in Settings first.",
                            ),
                    )
                }
                return
            }
            viewModelScope.launch {
                _uiState.update { it.copy(wishlistImport = WishlistImportState.Running) }
                val result = repository.getWantToPlayList(credentials)
                val newState =
                    if (result.isSuccess) {
                        val games = result.getOrThrow()
                        val added = wishlistSource.addAll(games.map { it.toWishlistEntry() })
                        WishlistImportState.Done(added = added, alreadyPresent = games.size - added)
                    } else {
                        WishlistImportState.Failed(importErrorMessage(result.exceptionOrNull()))
                    }
                _uiState.update { it.copy(wishlistImport = newState) }
            }
        }

        fun dismissWishlistImport() {
            _uiState.update { it.copy(wishlistImport = WishlistImportState.Idle) }
        }

        private fun importErrorMessage(error: Throwable?): String =
            when (error) {
                is RetroApiException.InvalidApiKey -> "RetroAchievements rejected your API key. Check it in Settings."
                is RetroApiException.RateLimited ->
                    "RetroAchievements is limiting requests right now. Try again shortly."
                is RetroApiException.NoNetwork -> "No network connection. Try again when you're online."
                else -> "Couldn't import your Want to Play list."
            }

        fun toggleWishlistEntry(entry: WishlistEntry) {
            viewModelScope.launch { wishlistSource.toggle(entry) }
        }

        fun onWishlistFilterChanged(showWishlistOnly: Boolean) {
            _uiState.update {
                it.copy(
                    showWishlistOnly = showWishlistOnly,
                    showUnplayedOnly = it.showUnplayedOnly && !showWishlistOnly,
                )
            }
        }

        fun onSearchQueryChanged(query: String) {
            _uiState.update { it.copy(searchQuery = query) }
        }

        fun toggleFavorite(gameId: Int) {
            viewModelScope.launch { userPreferencesRepository.toggleFavoriteGame(gameId) }
        }

        fun refresh() {
            if (!currentCredentials.isValid) {
                _uiState.update { it.copy(credentialsStatus = CredentialsStatus.Missing) }
                return
            }
            viewModelScope.launch {
                _uiState.update { it.copy(isRefreshing = true) }
                loadLibrary(currentCredentials)
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }

        fun retry() {
            val credentials = currentCredentials
            if (!credentials.isValid) return
            viewModelScope.launch { loadLibrary(credentials) }
        }

        private suspend fun loadLibrary(credentials: UserCredentials) {
            val cacheKey = CacheKeys.gameLibrary(credentials.username)
            val cached = responseCache.read<List<GameProgressSummary>>(cacheKey, libraryListType)
            _uiState.update {
                it.copy(
                    games =
                        if (cached != null) {
                            SectionState.Success(cached.data, isStale = true, cachedAtMillis = cached.timestampMillis)
                        } else {
                            SectionState.Loading
                        },
                )
            }

            val result = repository.getAllGamesProgress(credentials)
            val newState =
                if (result.isSuccess) {
                    val data = result.getOrThrow()
                    responseCache.write(cacheKey, data)
                    SectionState.Success(data, isStale = false)
                } else {
                    val error = result.exceptionOrNull()!!
                    if (cached != null) {
                        SectionState.Success(cached.data, isStale = true, cachedAtMillis = cached.timestampMillis)
                    } else {
                        SectionState.Error(
                            message = error.localizedMessage ?: "Failed to load your game library.",
                            isInvalidApiKey = error is RetroApiException.InvalidApiKey,
                        )
                    }
                }
            _uiState.update { it.copy(games = newState) }
        }

        private companion object {
            val libraryListType: Type = object : TypeToken<List<GameProgressSummary>>() {}.type
        }
    }
