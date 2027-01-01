package com.example.retrocompanion.data.repository

import com.example.retrocompanion.data.local.GameListCache
import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.UserCredentials
import com.example.retrocompanion.data.remote.RetroApiException
import com.example.retrocompanion.testutil.FakeRetroAchievementsApi
import com.example.retrocompanion.testutil.httpException
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GameListStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val credentials = UserCredentials(username = "sample_user", apiKey = "sample-fake-key")
    private val old = GameListEntry(gameId = 1, title = "Old Sample", consoleId = 5)
    private val new = GameListEntry(gameId = 2, title = "New Sample", consoleId = 5)
    private var time = 1_000_000L
    private val api = FakeRetroAchievementsApi()
    private var requests = 0

    private fun TestScope.cache() = GameListCache({ temporaryFolder.root }, StandardTestDispatcher(testScheduler))

    private fun store(cache: GameListCache) = GameListStore(RetroAchievementsRepository(api), cache) { time }

    private fun respondWith(vararg games: GameListEntry?) {
        api.gameListResult = {
            requests++
            games.toList()
        }
    }

    private suspend fun GameListCache.save(vararg games: GameListEntry) = write(5, games.toList(), time, generation)

    @Test
    fun `keeps the needed fields and drops unusable entries`() =
        runTest {
            val json =
                """[
                  {"Title":"Sample Quest","ID":3684,"ConsoleID":5,"ConsoleName":"Game Boy Advance",
                   "ImageIcon":"/Images/000001.png","NumAchievements":12,"NumLeaderboards":1,"Points":100},
                  {"Title":null,"ID":2},
                  {"Title":"No ID"},
                  null
                ]"""
            val parsed: List<GameListEntry?> =
                Gson().fromJson(json, object : TypeToken<List<GameListEntry?>>() {}.type)
            api.gameListResult = { parsed }

            val games = RetroAchievementsRepository(api).getGameList(credentials, 5).getOrThrow()

            assertEquals(
                listOf(GameListEntry(3684, "Sample Quest", 5, "Game Boy Advance", "/Images/000001.png", 12)),
                games,
            )
        }

    @Test
    fun `a fetched list is saved and reused without a request while fresh`() =
        runTest {
            respondWith(new)
            val store = store(cache())
            store.gameLists(credentials, listOf(5)).toList()
            time += GameListStore.MAX_AGE_MILLIS - 1

            val lists = store.gameLists(credentials, listOf(5)).toList()

            assertEquals(1, requests)
            assertEquals(listOf(new), lists.single().games)
            assertEquals(false, lists.single().isStale)
        }

    @Test
    fun `an expired list is returned as stale and then refreshed`() =
        runTest {
            val cache = cache()
            cache.save(old)
            respondWith(new)
            time += GameListStore.MAX_AGE_MILLIS

            val lists = store(cache).gameLists(credentials, listOf(5)).toList()

            assertEquals(listOf(listOf(old), listOf(new)), lists.map { it.games })
            assertEquals(listOf(true, false), lists.map { it.isStale })
        }

    @Test
    fun `a failed refresh keeps the old list`() =
        runTest {
            val cache = cache()
            cache.save(old)
            api.gameListResult = { throw IOException() }
            time += GameListStore.MAX_AGE_MILLIS

            val last = store(cache).gameLists(credentials, listOf(5)).toList().last()

            assertEquals(listOf(old), last.games)
            assertTrue(last.isStale)
            assertTrue(last.error is RetroApiException.NoNetwork)
            assertEquals(listOf(old), cache.read(5)?.data)
        }

    @Test
    fun `a failure with nothing saved reports the error and no list`() =
        runTest {
            api.gameListResult = { throw IOException() }

            val only = store(cache()).gameLists(credentials, listOf(5)).toList().single()

            assertNull(only.games)
            assertTrue(only.error is RetroApiException.NoNetwork)
        }

    @Test
    fun `a brief rate limit is waited out`() =
        runTest {
            val requested = mutableListOf<Int>()
            api.gameListResult = { consoleId ->
                requested += consoleId
                if (requested.size == 2) throw httpException(429)
                listOf(new.copy(consoleId = consoleId))
            }

            val lists = store(cache()).gameLists(credentials, listOf(4, 5, 6)).toList()

            assertEquals(listOf(4, 5, 5, 6), requested)
            assertEquals(listOf(4, 5, 6), lists.map { it.consoleId })
            assertTrue(lists.all { it.error == null })
        }

    @Test
    fun `a lasting rate limit stops the remaining requests but keeps saved lists`() =
        runTest {
            val cache = cache()
            cache.save(old)
            time += GameListStore.MAX_AGE_MILLIS
            val requested = mutableListOf<Int>()
            api.gameListResult = { consoleId ->
                requested += consoleId
                throw httpException(429)
            }

            val lists = store(cache).gameLists(credentials, listOf(4, 5, 6)).toList()

            assertEquals(setOf(4), requested.toSet())
            val latest = lists.associateBy { it.consoleId }
            assertEquals(setOf(4, 5, 6), latest.keys)
            assertTrue(latest.values.all { it.error is RetroApiException.RateLimited })
            assertEquals(listOf(old), latest.getValue(5).games)
            assertNull(latest.getValue(6).games)
        }

    @Test
    fun `an empty response does not replace a saved list`() =
        runTest {
            val cache = cache()
            cache.save(old)
            respondWith()
            time += GameListStore.MAX_AGE_MILLIS

            val last = store(cache).gameLists(credentials, listOf(5)).toList().last()

            assertTrue(last.error is RetroApiException.UnexpectedError)
            assertEquals(listOf(old), cache.read(5)?.data)
        }

    @Test
    fun `a corrupt or unusable file counts as no cache`() =
        runTest {
            respondWith(new)
            val file = File(temporaryFolder.root, "console_5.json")
            for (content in listOf("{not json", "", "null", """{"games":[null,{}]}""")) {
                file.writeText(content)

                val lists = store(cache()).gameLists(credentials, listOf(5)).toList()

                assertEquals(content, listOf(listOf(new)), lists.map { it.games })
            }
        }

    @Test
    fun `systems are requested one at a time, even by two callers`() =
        runTest {
            // Requests are released by hand: the repository's shared scope ignores virtual time.
            val pending = mutableListOf<CompletableDeferred<Unit>>()
            api.gameListResult = { consoleId ->
                val gate = CompletableDeferred<Unit>()
                pending += gate
                gate.await()
                listOf(new.copy(consoleId = consoleId))
            }
            val store = store(cache())

            val first = launch { store.gameLists(credentials, listOf(4, 5, 6)).toList() }
            val second = launch { store.gameLists(credentials, listOf(6, 5)).toList() }

            for (started in 1..3) {
                runCurrent()
                assertEquals(started, pending.size)
                pending.last().complete(Unit)
            }
            runCurrent()

            assertEquals(3, pending.size)
            assertTrue(first.isCompleted && second.isCompleted)
        }

    @Test
    fun `a request finishing after a clear is not saved`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            api.gameListResult = {
                gate.await()
                listOf(new)
            }
            val cache = cache()
            val lists = async { store(cache).gameLists(credentials, listOf(5)).toList() }
            runCurrent()

            cache.clear()
            gate.complete(Unit)

            assertEquals(listOf(new), lists.await().single().games)
            assertNull(cache.read(5))
        }
}
