package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.ui.common.titleMatches

/** A series the Unplayed view can be narrowed to. The API has no endpoint for the site's hubs. */
data class SeriesPreset(
    /** Saved as the user's choice, so don't change it. */
    val id: String,
    val label: String,
    /** A game whose title contains one of these (ignoring case and accents) is in the series. */
    val titleKeywords: List<String>,
    /** Games in the series that no keyword finds. */
    val extraGameIds: Set<Int> = emptySet(),
)

/** Every series offered. Adding one here is all it takes. */
val SERIES_PRESETS =
    listOf(
        SeriesPreset(
            id = "pokemon",
            label = "Pokémon",
            titleKeywords = listOf("pokemon", "pocket monsters"),
            // ROM hacks from https://retroachievements.org/hub/7594 (Series Hacks - Pokémon):
            // the GB, GBC and GBA games with achievements, as of 2026-12-23. Refresh from there.
            extraGameIds =
                setOf(
                    28237, // Kanto Expansion Pak (GB)
                    13389, // Crystal Clear (GBC)
                    32384, // Digimon Adventure TCG Remastered (GBC)
                    8685, // Joel's Bizarre Pokeventure (GBC)
                    16595, // Touhoumon Ordinary Version (GBC)
                    33618, // Acko's Mach-Bike Race (GBA)
                    7825, // Dragon Ball Z Team Training (GBA)
                    33583, // Freezai's Mountain (GBA)
                    14655, // A Grand Day Out (GBA)
                    16160, // Hypno's Lullaby (GBA)
                    33582, // PokeEscape (GBA)
                    33398, // Super Mariomon (GBA)
                    9977, // Zelda: Sacred Paradox (GBA)
                ),
        ),
    )

private const val SUBSET_MARKER = " [Subset - "

val GameListEntry.isSubset: Boolean
    get() = title.contains(SUBSET_MARKER, ignoreCase = true)

/**
 * The games belonging to [series]. A subset has its own ID and may match no keyword, so it also
 * belongs when its base game (same system, the title before the subset marker) does.
 */
fun List<GameListEntry>.inSeries(series: SeriesPreset): List<GameListEntry> {
    fun matches(game: GameListEntry) =
        game.gameId in series.extraGameIds || series.titleKeywords.any { titleMatches(game.title, it) }

    val members = filter(::matches)
    val memberTitles = members.mapTo(HashSet()) { it.consoleId to it.title }
    return filter { game ->
        matches(game) ||
            (game.isSubset && (game.consoleId to game.title.substringBefore(SUBSET_MARKER)) in memberTitles)
    }
}
