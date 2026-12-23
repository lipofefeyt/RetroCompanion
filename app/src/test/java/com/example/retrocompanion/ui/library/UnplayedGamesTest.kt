package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.GameProgressSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class UnplayedGamesTest {
    private fun game(
        id: Int,
        title: String,
    ) = GameListEntry(gameId = id, title = title)

    private fun names(games: List<UnplayedGame>) = games.map { it.name }

    @Test
    fun `started games are left out, games with nothing earned or not in the library stay`() {
        val games = listOf(game(1, "Started"), game(2, "Nothing Earned"), game(3, "Never Seen"))
        val progress =
            listOf(
                GameProgressSummary(gameId = 1, numAwarded = 1),
                GameProgressSummary(gameId = 2, numAwarded = 0),
            )

        assertEquals(listOf("Never Seen", "Nothing Earned"), names(unplayedGames(games, progress)))
    }

    @Test
    fun `subsets are hidden unless asked for`() {
        val games = listOf(game(1, "Sample Quest"), game(2, "Sample Quest [Subset - Bonus]"))

        assertEquals(listOf("Sample Quest"), names(unplayedGames(games, emptyList())))
        assertEquals(2, unplayedGames(games, emptyList(), showSubsets = true).size)
    }

    @Test
    fun `prefixes become labels and do not affect the order`() {
        val games = listOf(game(1, "~Hack~ ~Demo~ Beta Quest"), game(2, "Zeta"), game(3, "~Test Kit~ alpha"))

        val result = unplayedGames(games, emptyList())

        assertEquals(listOf("alpha", "Beta Quest", "Zeta"), names(result))
        assertEquals(listOf(listOf("Test Kit"), listOf("Hack", "Demo"), emptyList()), result.map { it.labels })
        assertEquals("~Hack~ ~Demo~ Beta Quest", result[1].toWishlistEntry().title)
    }

    @Test
    fun `search ignores case and accents, both ways`() {
        val games = listOf(game(1, "Pokémon Sample"), game(2, "Other"))

        assertEquals(listOf("Pokémon Sample"), names(unplayedGames(games, emptyList(), query = "POKEMON")))
        assertEquals(listOf("Pokémon Sample"), names(unplayedGames(games, emptyList(), query = "pokém")))
    }

    @Test
    fun `empty inputs and repeated entries`() {
        assertEquals(emptyList<UnplayedGame>(), unplayedGames(emptyList(), emptyList()))
        assertEquals(1, unplayedGames(listOf(game(1, "A"), game(1, "A")), emptyList()).size)
    }
}
