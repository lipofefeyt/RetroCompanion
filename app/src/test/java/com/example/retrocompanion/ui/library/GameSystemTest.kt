package com.example.retrocompanion.ui.library

import com.example.retrocompanion.data.local.DEFAULT_UNPLAYED_SYSTEM_IDS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSystemTest {
    @Test
    fun `no two systems share an ID or a label`() {
        val systems = GameSystem.entries

        assertEquals(systems.size, systems.distinctBy { it.id }.size)
        assertEquals(systems.size, systems.distinctBy { it.label }.size)
    }

    @Test
    fun `the default systems are all offered`() {
        assertTrue(GameSystem.entries.map { it.id }.containsAll(DEFAULT_UNPLAYED_SYSTEM_IDS))
    }

    @Test
    fun `up to three systems are named and more are counted`() {
        val three = listOf(GameSystem.NES, GameSystem.SNES, GameSystem.SATURN)

        assertEquals("NES, SNES, Saturn", three.summary())
        assertEquals("4 systems", (three + GameSystem.ARCADE).summary())
    }
}
