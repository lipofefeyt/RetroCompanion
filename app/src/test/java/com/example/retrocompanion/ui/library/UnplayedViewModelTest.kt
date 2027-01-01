package com.example.retrocompanion.ui.library

import android.app.Application
import com.example.retrocompanion.data.local.GameListCache
import com.example.retrocompanion.data.local.ResponseCache
import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.GameProgressSummary
import com.example.retrocompanion.data.model.UserCompletionProgressPage
import com.example.retrocompanion.data.model.UserCredentials
import com.example.retrocompanion.data.repository.GameListStore
import com.example.retrocompanion.data.repository.RetroAchievementsRepository
import com.example.retrocompanion.testutil.FakeCacheDao
import com.example.retrocompanion.testutil.FakeRetroAchievementsApi
import com.example.retrocompanion.testutil.FakeUserCredentialsSource
import com.example.retrocompanion.testutil.FakeWishlistSource
import com.example.retrocompanion.testutil.MainDispatcherRule
import com.example.retrocompanion.ui.common.SectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class UnplayedViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val requested = mutableListOf<Int>()
    private val failing = mutableSetOf<Int>()
    private val api =
        FakeRetroAchievementsApi().apply {
            gameListResult = { id ->
                requested += id
                if (id in failing) throw IOException()
                listOf(GameListEntry(gameId = id, title = "Sample $id", consoleId = id))
            }
            completionProgressResult = { _, _ ->
                UserCompletionProgressPage(1, 1, listOf(GameProgressSummary(gameId = 4, numAwarded = 2)))
            }
        }

    private fun viewModel(): GameLibraryViewModel {
        val repository = RetroAchievementsRepository(api)
        val cache = GameListCache({ temporaryFolder.root }, mainDispatcherRule.dispatcher)
        return GameLibraryViewModel(
            Application(),
            FakeUserCredentialsSource(UserCredentials(username = "sample_user", apiKey = "sample-fake-key")),
            repository,
            ResponseCache(FakeCacheDao()),
            FakeWishlistSource(),
            GameListStore(repository, cache),
            mainDispatcherRule.dispatcher,
        )
    }

    private val GameLibraryViewModel.unplayedIds
        get() = uiState.value.unplayed?.map { it.entry.gameId }

    @Test
    fun `lists are requested only once the filter is on, and started games are removed`() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            assertTrue(requested.isEmpty())

            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertEquals(setOf(4, 5, 6), requested.toSet())
            assertEquals(listOf(5, 6), viewModel.unplayedIds)
        }

    @Test
    fun `without the user's progress nothing is listed as unplayed`() =
        runTest(mainDispatcherRule.dispatcher) {
            api.completionProgressResult = { _, _ -> throw IOException() }
            val viewModel = viewModel()

            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.games is SectionState.Error)
            assertNull(viewModel.unplayedIds)
        }

    @Test
    fun `truncated progress counts as no progress`() =
        runTest(mainDispatcherRule.dispatcher) {
            api.completionProgressResult = { _, offset ->
                val page = if (offset == 0) listOf(GameProgressSummary(gameId = 4, numAwarded = 2)) else emptyList()
                UserCompletionProgressPage(page.size, total = 2, results = page)
            }
            val viewModel = viewModel()

            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.games is SectionState.Error)
            assertNull(viewModel.unplayedIds)
        }

    @Test
    fun `with no system selected nothing is requested`() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.onSystemsSelected(emptySet())

            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertTrue(requested.isEmpty())
        }

    @Test
    fun `a system outside the default ones can be chosen`() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = viewModel()
            viewModel.onSystemsSelected(setOf(GameSystem.NES.id, GameSystem.GAME_BOY_COLOR.id))

            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertEquals(listOf(7, 6).toSet(), requested.toSet())
            assertEquals(listOf(6, 7), viewModel.unplayedIds)
        }

    @Test
    fun `one failed system is named, the others are shown, and retry loads it`() =
        runTest(mainDispatcherRule.dispatcher) {
            failing += 5
            val viewModel = viewModel()
            viewModel.onUnplayedFilterChanged(true)
            advanceUntilIdle()

            assertEquals(
                listOf(GameSystem.GAME_BOY_ADVANCE),
                viewModel.uiState.value.failedSystems.keys
                    .toList(),
            )
            assertEquals(listOf(6), viewModel.unplayedIds)

            failing.clear()
            viewModel.retryGameLists()
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.failedSystems
                    .isEmpty(),
            )
            assertEquals(listOf(5, 6), viewModel.unplayedIds)
        }

    @Test
    fun `the series filter narrows the list and tells started apart from absent`() =
        runTest(mainDispatcherRule.dispatcher) {
            api.gameListResult = { id ->
                val title = if (id == 4) "Pokémon Sample" else "Sample $id"
                listOf(GameListEntry(gameId = id, title = title, consoleId = id))
            }
            val viewModel = viewModel()
            viewModel.onUnplayedFilterChanged(true)
            viewModel.onSeriesSelected("pokemon")
            advanceUntilIdle()

            // The only Pokémon game (ID 4) has been started.
            assertEquals(emptyList<Int>(), viewModel.unplayedIds)
            assertTrue(viewModel.uiState.value.seriesHasGames)

            viewModel.onSystemsSelected(setOf(5, 6))
            advanceUntilIdle()
            assertEquals(false, viewModel.uiState.value.seriesHasGames)

            viewModel.onSeriesSelected(null)
            advanceUntilIdle()
            assertEquals(listOf(5, 6), viewModel.unplayedIds)
        }

    @Test
    fun `only one of Wishlist and Unplayed can be on`() =
        runTest(mainDispatcherRule.dispatcher) {
            val viewModel = viewModel()
            viewModel.onUnplayedFilterChanged(true)
            viewModel.onWishlistFilterChanged(true)
            assertEquals(false, viewModel.uiState.value.showUnplayedOnly)

            viewModel.onUnplayedFilterChanged(true)

            assertEquals(false, viewModel.uiState.value.showWishlistOnly)
        }
}
