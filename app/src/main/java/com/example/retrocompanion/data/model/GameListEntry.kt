package com.example.retrocompanion.data.model

import com.google.gson.annotations.SerializedName

/**
 * The fields the app keeps from one entry of API_GetGameList.php. Also the shape saved in
 * [com.example.retrocompanion.data.local.GameListCache]; every field has a [SerializedName], so
 * the saved names don't depend on the Kotlin ones.
 */
data class GameListEntry(
    @SerializedName(value = "ID", alternate = ["id"])
    val gameId: Int = 0,
    @SerializedName(value = "Title", alternate = ["title"])
    val title: String = "",
    @SerializedName(value = "ConsoleID", alternate = ["consoleId"])
    val consoleId: Int = 0,
    @SerializedName(value = "ConsoleName", alternate = ["consoleName"])
    val consoleName: String? = null,
    @SerializedName(value = "ImageIcon", alternate = ["imageIcon"])
    val imageIcon: String? = null,
    @SerializedName(value = "NumAchievements", alternate = ["numAchievements"])
    val numAchievements: Int = 0,
) {
    val iconUrl: String
        get() = resolveMediaUrl(imageIcon)
}

/**
 * Drops entries with no ID or title. Gson can put nulls in the list and in non-null fields, so
 * anything read from the network or disk goes through this.
 */
fun List<GameListEntry?>.usableEntries(): List<GameListEntry> =
    filterNotNull().filter { it.gameId > 0 && !it.title.isNullOrBlank() }
