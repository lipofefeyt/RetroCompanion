package com.example.retrocompanion.data.repository

import com.example.retrocompanion.data.local.Cached
import com.example.retrocompanion.data.local.GameListCache
import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.UserCredentials
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** What is currently known about one system's game list. */
data class SystemGameList(
    val consoleId: Int,
    /** Null only when the request failed and nothing was saved. */
    val games: List<GameListEntry>?,
    val fetchedAtMillis: Long?,
    /** Older than [GameListStore.MAX_AGE_MILLIS]. */
    val isStale: Boolean = false,
    /** Why the last request failed, if it did. */
    val error: Throwable? = null,
)

/** Game lists per system, from [GameListCache] while they are fresh enough. */
class GameListStore(
    private val repository: RetroAchievementsRepository,
    private val cache: GameListCache,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * Emits every saved list straight away, then requests the missing and stale ones one at a
     * time, emitting each result. A system can therefore be emitted twice (stale, then updated);
     * one with nothing saved is emitted only once its request finishes.
     */
    fun gameLists(
        credentials: UserCredentials,
        consoleIds: Collection<Int>,
    ): Flow<SystemGameList> =
        flow {
            val toFetch = mutableListOf<Int>()
            for (consoleId in consoleIds.distinct()) {
                val saved = cache.read(consoleId)
                if (saved != null) emit(saved.toSystemGameList(consoleId))
                if (saved == null || isStale(saved)) toFetch += consoleId
            }
            for (consoleId in toFetch) {
                emit(fetchLock.withLock { fetch(credentials, consoleId) })
            }
        }

    private suspend fun fetch(
        credentials: UserCredentials,
        consoleId: Int,
    ): SystemGameList {
        // Another caller may have refreshed it while this one waited for the lock.
        val saved = cache.read(consoleId)
        if (saved != null && !isStale(saved)) return saved.toSystemGameList(consoleId)

        val generation = cache.generation
        // The shared request carries on if this caller is cancelled, so keep holding the lock
        // until it ends (no parallel requests) and save what it returns.
        return withContext(NonCancellable) {
            repository.getGameList(credentials, consoleId).fold(
                onSuccess = { games ->
                    val fetchedAt = now()
                    cache.write(consoleId, games, fetchedAt, generation)
                    SystemGameList(consoleId, games, fetchedAt)
                },
                onFailure = { error ->
                    saved?.toSystemGameList(consoleId)?.copy(error = error)
                        ?: SystemGameList(consoleId, games = null, fetchedAtMillis = null, error = error)
                },
            )
        }
    }

    /** A timestamp in the future (the clock was changed) counts as stale too. */
    private fun isStale(saved: Cached<*>) = now() - saved.timestampMillis !in 0 until MAX_AGE_MILLIS

    private fun Cached<List<GameListEntry>>.toSystemGameList(consoleId: Int) =
        SystemGameList(consoleId, data, timestampMillis, isStale = isStale(this))

    companion object {
        val MAX_AGE_MILLIS = TimeUnit.DAYS.toMillis(7)

        /** One game list request at a time, across all instances. */
        private val fetchLock = Mutex()
    }
}
