package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.model.GameListEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesTest {
    private val pokemon = SERIES_PRESETS.single { it.id == "pokemon" }

    private fun game(
        id: Int,
        title: String,
        consoleId: Int = 5,
    ) = GameListEntry(gameId = id, title = title, consoleId = consoleId)

    private fun ids(
        series: SeriesPreset,
        vararg games: GameListEntry,
    ) = games.toList().inSeries(series).map { it.gameId }

    @Test
    fun `keywords ignore accents and case, and include Pocket Monsters`() {
        val result =
            ids(
                pokemon,
                game(1, "Pokémon Sample"),
                game(2, "~Hack~ POKEMON Other"),
                game(3, "Pocket Monsters Sample"),
                game(4, "Sample Quest"),
            )

        assertEquals(listOf(1, 2, 3), result)
    }

    @Test
    fun `extra ids are included, and a game matching both ways appears once`() {
        assertEquals(listOf(13389, 9977), ids(pokemon, game(13389, "Crystal Clear"), game(9977, "Pokémon Both")))
    }

    @Test
    fun `a subset follows its base game on the same system only`() {
        val result =
            ids(
                pokemon,
                game(13389, "~Hack~ Crystal Clear", consoleId = 6),
                game(50, "~Hack~ Crystal Clear [Subset - Bonus]", consoleId = 6),
                game(51, "~Hack~ Crystal Clear [Subset - Bonus]", consoleId = 4),
                game(52, "Sample Quest [Subset - Bonus]", consoleId = 6),
            )

        assertEquals(listOf(13389, 50), result)
    }

    @Test
    fun `another series is only data`() {
        val series = SeriesPreset("sample", "Sample", titleKeywords = listOf("quest"), extraGameIds = setOf(7))

        assertEquals(listOf(4, 7), ids(series, game(4, "Sample Quest"), game(7, "Unrelated"), game(8, "Pokémon")))
    }

    @Test
    fun `each title belongs to the expected series only`() {
        val expected =
            mapOf(
                "Castlevania: Sample" to "castlevania",
                "Akumajou Sample" to "castlevania",
                "~Hack~ Final Fantasy Sample" to "final_fantasy",
                "Super Mario Sample" to "mario",
                "Luigi's Sample" to "mario",
                "Mega Man Sample" to "mega_man",
                "Megaman Sample" to "mega_man",
                "Rockman Sample" to "mega_man",
                "Pokémon Sample" to "pokemon",
                "SegaSonic Sample" to "sonic",
                "Dr. Robotnik's Sample" to "sonic",
                "The Legend of Zelda: Sample" to "zelda",
                "MegaMania" to null,
                "Aerobiz Supersonic" to null,
                "Dracula: Undead Awakening" to null,
            )

        expected.forEach { (title, seriesId) ->
            val found = SERIES_PRESETS.filter { ids(it, game(1, title)).isNotEmpty() }.map { it.id }
            assertEquals(title, listOfNotNull(seriesId), found)
        }
    }

    @Test
    fun `an extra id is kept even when its title is excluded`() {
        val series = SeriesPreset("sample", "Sample", listOf("quest"), setOf(7), excludedKeywords = listOf("request"))

        assertEquals(listOf(4, 7), ids(series, game(4, "Sample Quest"), game(5, "Request"), game(7, "Request 2")))
    }

    @Test
    fun `series have unique ids and are in alphabetical order`() {
        assertEquals(SERIES_PRESETS.size, SERIES_PRESETS.distinctBy { it.id }.size)
        assertEquals(SERIES_PRESETS.map { it.label }.sorted(), SERIES_PRESETS.map { it.label })
    }

    @Test
    fun `the Pokemon preset has the thirteen extra ids`() {
        assertEquals(13, pokemon.extraGameIds.size)
    }
}
