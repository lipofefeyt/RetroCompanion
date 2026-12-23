package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.GameProgressSummary
import com.example.retrocompanion.data.model.WishlistEntry
import com.example.retrocompanion.ui.common.titleMatches

/** The systems the Unplayed view offers, with their RetroAchievements IDs. */
enum class GameSystem(
    val id: Int,
    val label: String,
) {
    GAME_BOY(4, "Game Boy"),
    GAME_BOY_COLOR(6, "Game Boy Color"),
    GAME_BOY_ADVANCE(5, "Game Boy Advance"),
}

/** A game the user hasn't started, ready to show. */
data class UnplayedGame(
    val entry: GameListEntry,
    /** The title without its `~Hack~`-style prefixes. */
    val name: String,
    /** The text of those prefixes, e.g. "Hack". */
    val labels: List<String>,
) {
    /** Keeps the site's full title, as the other ways of adding to the wishlist do. */
    fun toWishlistEntry() =
        WishlistEntry(
            gameId = entry.gameId,
            title = entry.title,
            consoleName = entry.consoleName,
            imageIcon = entry.imageIcon,
        )
}

private val titlePrefix = Regex("^\\s*~([^~]+)~\\s*")
private const val SUBSET_MARKER = "[Subset - "

private fun GameListEntry.toUnplayedGame(): UnplayedGame {
    var name = title
    val labels = mutableListOf<String>()
    while (true) {
        val prefix = titlePrefix.find(name) ?: break
        labels += prefix.groupValues[1]
        name = name.substring(prefix.range.last + 1)
    }
    return UnplayedGame(this, name, labels)
}

/**
 * [games] minus those the user has started (in [progress] with at least one achievement earned),
 * sorted by name. [progress] must be the user's whole library.
 */
fun unplayedGames(
    games: List<GameListEntry>,
    progress: List<GameProgressSummary>,
    showSubsets: Boolean = false,
    query: String = "",
): List<UnplayedGame> {
    val started = progress.filter { it.numAwarded > 0 }.mapTo(HashSet()) { it.gameId }
    return games
        .asSequence()
        .filter { it.gameId !in started }
        .filter { showSubsets || !it.title.contains(SUBSET_MARKER, ignoreCase = true) }
        .filter { titleMatches(it.title, query) }
        .distinctBy { it.gameId }
        .map { it.toUnplayedGame() }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        .toList()
}
