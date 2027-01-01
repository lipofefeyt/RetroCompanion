package com.example.retrocompanion.data.local

import android.content.Context
import com.example.retrocompanion.data.model.GameListEntry
import com.example.retrocompanion.data.model.usableEntries
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Each system's game list in its own file. Not part of [ResponseCache]: the lists are large (and
 * [DataStoreCacheDao] rewrites everything on every write) and the same for every user.
 */
class GameListCache(
    private val directory: () -> File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val gson: Gson = Gson(),
) {
    /** `noBackupFilesDir` keeps the files out of backups and device transfers. */
    constructor(context: Context) : this({ File(context.applicationContext.noBackupFilesDir, DIRECTORY_NAME) })

    private class StoredList(
        @SerializedName("fetchedAtMillis")
        val fetchedAtMillis: Long = 0,
        @SerializedName("games")
        val games: List<GameListEntry?>? = null,
    )

    /** Changes on every [clear]. Take it before a request and pass it to [write]. */
    val generation: Int
        get() = synchronized(lock) { clearCount }

    /** The saved list, or null if there is none or the file can't be read or parsed. */
    suspend fun read(consoleId: Int): Cached<List<GameListEntry>>? =
        withContext(ioDispatcher) {
            synchronized(lock) {
                try {
                    val stored = gson.fromJson(fileFor(consoleId).readText(), StoredList::class.java)
                    val games = stored?.games?.usableEntries().orEmpty()
                    if (games.isEmpty()) null else Cached(games, stored.fetchedAtMillis)
                } catch (_: Exception) {
                    null
                }
            }
        }

    /**
     * Saves a list, replacing the old file only once the new one is complete. Does nothing if the
     * cache was cleared since [generation] was taken. A failed write keeps the old file.
     */
    suspend fun write(
        consoleId: Int,
        games: List<GameListEntry>,
        fetchedAtMillis: Long,
        generation: Int,
    ) {
        withContext(ioDispatcher) {
            synchronized(lock) {
                if (generation != clearCount) return@synchronized
                try {
                    val file = fileFor(consoleId)
                    file.parentFile?.mkdirs()
                    val temp = File(file.path + ".tmp")
                    temp.writeText(gson.toJson(StoredList(fetchedAtMillis, games)))
                    if (!temp.renameTo(file)) {
                        // Some file systems won't rename onto an existing file.
                        file.delete()
                        temp.renameTo(file)
                    }
                } catch (_: IOException) {
                    // Only a cache: the caller still has the fetched list.
                }
            }
        }
    }

    suspend fun clear() {
        withContext(ioDispatcher) {
            synchronized(lock) {
                clearCount++
                directory().deleteRecursively()
            }
        }
    }

    private fun fileFor(consoleId: Int) = File(directory(), "console_$consoleId.json")

    private companion object {
        const val DIRECTORY_NAME = "game_lists"

        // Shared by all instances: screens build their own, over the same files.
        val lock = Any()
        var clearCount = 0
    }
}
