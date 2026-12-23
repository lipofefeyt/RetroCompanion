package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.model.GameProgressSummary
import com.example.retrocompanion.data.model.WishlistEntry
import com.example.retrocompanion.data.repository.SystemGameList
import com.example.retrocompanion.ui.common.CredentialsStatus
import com.example.retrocompanion.ui.common.SectionState
import com.example.retrocompanion.ui.common.titleMatches

/** Progress of importing the site's Want to Play list into the local wishlist. */
sealed interface WishlistImportState {
    data object Idle : WishlistImportState

    data object Running : WishlistImportState

    /** [added] games were new; [alreadyPresent] were already on the wishlist. */
    data class Done(
        val added: Int,
        val alreadyPresent: Int,
    ) : WishlistImportState

    data class Failed(
        val message: String,
    ) : WishlistImportState
}

data class GameLibraryUiState(
    val credentialsStatus: CredentialsStatus = CredentialsStatus.Resolving,
    val isRefreshing: Boolean = false,
    val searchQuery: String = "",
    val favoriteGameIds: Set<Int> = emptySet(),
    val wishlistEntries: List<WishlistEntry> = emptyList(),
    val showWishlistOnly: Boolean = false,
    val wishlistImport: WishlistImportState = WishlistImportState.Idle,
    val games: SectionState<List<GameProgressSummary>> = SectionState.Loading,
    val showUnplayedOnly: Boolean = false,
    /** Null until the saved choice has been read. */
    val selectedSystemIds: Set<Int>? = null,
    val showSubsets: Boolean = false,
    /** Null for all series. */
    val selectedSeriesId: String? = null,
    /** Whether the loaded lists hold any game of the chosen series, started or not. */
    val seriesHasGames: Boolean = false,
    val systemLists: Map<Int, SystemGameList> = emptyMap(),
    /** Computed by the ViewModel; null until there is something to compute it from. */
    val unplayed: List<UnplayedGame>? = null,
) {
    private val selectedSystems: List<GameSystem>
        get() = GameSystem.entries.filter { selectedSystemIds?.contains(it.id) == true }

    /** Null for all series, including when the saved one no longer exists. */
    val selectedSeries: SeriesPreset?
        get() = SERIES_PRESETS.firstOrNull { it.id == selectedSeriesId }

    /** Whether every selected system's list is here. */
    val allListsLoaded: Boolean
        get() = selectedSystems.all { systemLists[it.id]?.games != null }

    /** Selected systems that have neither a list nor a failure yet. */
    val pendingSystems: List<GameSystem>
        get() = selectedSystems.filter { it.id !in systemLists }

    /** Selected systems whose last request failed, with the reason. */
    val failedSystems: Map<GameSystem, Throwable>
        get() =
            selectedSystems
                .mapNotNull { system -> systemLists[system.id]?.error?.let { system to it } }
                .toMap()

    val hasAnyList: Boolean
        get() = selectedSystems.any { systemLists[it.id]?.games != null }

    /** The age to show in the Unplayed view's banner: the oldest of the stale data it uses. */
    val unplayedStaleSinceMillis: Long?
        get() {
            val lists = selectedSystems.mapNotNull { systemLists[it.id] }.filter { it.isStale }
            val library = (games as? SectionState.Success)?.takeIf { it.isStale }
            return (lists.mapNotNull { it.fetchedAtMillis } + listOfNotNull(library?.cachedAtMillis)).minOrNull()
        }

    val wishlistGameIds: Set<Int>
        get() = wishlistEntries.mapTo(HashSet()) { it.gameId }

    /**
     * Wishlisted games filtered by [searchQuery], each joined with the user's progress when the
     * game is in the loaded library. Built from the locally stored entries, so it also includes
     * games the user has never played and works before (or without) the library loading.
     */
    val wishlistItems: List<WishlistItem>
        get() {
            val progressById = (games as? SectionState.Success)?.data?.associateBy { it.gameId }.orEmpty()
            return wishlistEntries
                .filter { titleMatches(it.title, searchQuery) }
                .map { WishlistItem(it, progressById[it.gameId]) }
        }

    /** Pinned favorite games loaded in the user's library. */
    val favoriteGames: List<GameProgressSummary>
        get() {
            val success = games as? SectionState.Success ?: return emptyList()
            if (favoriteGameIds.isEmpty()) return emptyList()
            return success.data.filter { favoriteGameIds.contains(it.gameId) }
        }

    /** The loaded library (if any), filtered by [searchQuery] client-side — no server-side search exists. */
    val filteredGames: List<GameProgressSummary>
        get() {
            val success = games as? SectionState.Success ?: return emptyList()
            if (searchQuery.isBlank()) return success.data
            return success.data.filter { titleMatches(it.title, searchQuery) }
        }
}

/** A wishlist entry plus the user's progress in it, if the game is in their library. */
data class WishlistItem(
    val entry: WishlistEntry,
    val progress: GameProgressSummary?,
)
