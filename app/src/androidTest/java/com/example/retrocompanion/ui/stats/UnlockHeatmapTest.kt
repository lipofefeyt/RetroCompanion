package com.example.retrocompanion.ui.stats

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Needs real layout and pixel rounding, so it runs on a device or emulator, not the JVM. */
@RunWith(AndroidJUnit4::class)
class UnlockHeatmapTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val weeks =
        List(WEEK_COUNT) { week ->
            val monday = week * 7L
            HeatmapWeek(monday, List(7) { day -> HeatmapDay(monday + day, count = 0, level = 0) })
        }

    @Test
    fun everyWeekColumnHasTheSameSizeAtAWidthThatDoesNotDivideEvenly() {
        composeRule.setContent {
            // Chosen in pixels so there are spare ones left over at any screen density.
            val width =
                with(LocalDensity.current) {
                    (WEEK_COUNT * CELL_PX + (WEEK_COUNT - 1) * 2.dp.roundToPx() + SPARE_PX).toDp()
                }
            UnlockHeatmap(weeks = weeks, modifier = Modifier.width(width))
        }

        val columns =
            composeRule
                .onAllNodes(hasContentDescription("Week of", substring = true))
                .fetchSemanticsNodes()

        assertEquals(WEEK_COUNT, columns.size)
        assertEquals("column widths", 1, columns.map { it.size.width }.distinct().size)
        assertEquals("column heights", 1, columns.map { it.size.height }.distinct().size)
    }

    private companion object {
        const val WEEK_COUNT = 27
        const val CELL_PX = 20
        const val SPARE_PX = 13
    }
}
