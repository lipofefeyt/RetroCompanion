package com.example.retrocompanion.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.retrocompanion.data.remote.RetroApiException
import com.example.retrocompanion.ui.common.SectionState
import com.example.retrocompanion.ui.components.EmptySectionCard
import com.example.retrocompanion.ui.components.LoadingScreen
import com.example.retrocompanion.ui.components.NetworkImage
import com.example.retrocompanion.ui.components.SectionErrorCard
import com.example.retrocompanion.ui.components.SectionLoadingRow
import com.example.retrocompanion.ui.components.StaleDataBanner
import com.example.retrocompanion.ui.components.WishlistIcons
import com.example.retrocompanion.ui.components.formatRelativeTime

/** The system, subset and series choices shown while the Unplayed filter is on. */
@Composable
fun UnplayedOptions(
    uiState: GameLibraryUiState,
    onSystemsSelected: (Set<Int>) -> Unit,
    onShowSubsetsChanged: (Boolean) -> Unit,
    onSeriesSelected: (String?) -> Unit,
) {
    var showSystemPicker by rememberSaveable { mutableStateOf(false) }
    val selectedIds = uiState.selectedSystemIds
    if (showSystemPicker && selectedIds != null) {
        SystemPicker(
            selectedIds = selectedIds,
            onDone = {
                showSystemPicker = false
                onSystemsSelected(it)
            },
        )
    }
    Row(
        modifier =
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val systems = uiState.selectedSystems
        FilterChip(
            selected = systems.isNotEmpty(),
            onClick = { showSystemPicker = true },
            label = {
                val text =
                    when (systems.size) {
                        0 -> "Choose systems"
                        1 -> systems.single().label
                        else -> "${systems.size} systems"
                    }
                Text("$text ▾")
            },
        )
        FilterChip(
            selected = uiState.showSubsets,
            onClick = { onShowSubsetsChanged(!uiState.showSubsets) },
            label = { Text("Show subsets") },
        )
    }
    Row(
        modifier =
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = uiState.selectedSeries == null,
            onClick = { onSeriesSelected(null) },
            label = { Text("All series") },
        )
        SERIES_PRESETS.forEach { series ->
            FilterChip(
                selected = uiState.selectedSeries == series,
                onClick = { onSeriesSelected(series.id) },
                label = { Text(series.label) },
            )
        }
    }
}

@Composable
fun UnplayedList(
    uiState: GameLibraryUiState,
    onGameClick: (Int) -> Unit,
    onToggleWishlist: (UnplayedGame) -> Unit,
    onRetryLibrary: () -> Unit,
    onRetryLists: () -> Unit,
    onGoToSettings: () -> Unit,
) {
    val progress = uiState.games
    when {
        uiState.selectedSystemIds == null -> LoadingScreen(message = "Loading…")

        uiState.selectedSystemIds.isEmpty() ->
            Column(modifier = Modifier.padding(16.dp)) {
                EmptySectionCard(
                    title = "No System Selected",
                    subtitle = "Pick at least one system to see games you haven't played.",
                    icon = "🎮",
                )
            }

        progress is SectionState.Loading -> LoadingScreen(message = "Loading your game library…")

        progress is SectionState.Error ->
            Column(modifier = Modifier.padding(16.dp)) {
                SectionErrorCard(
                    message = progress.message,
                    showGoToSettings = progress.isInvalidApiKey,
                    onRetry = onRetryLibrary,
                    onGoToSettings = onGoToSettings,
                )
            }

        else -> {
            val results = uiState.unplayed
            val failed = uiState.failedSystems
            val pending = uiState.pendingSystems
            // A new list for each choice, so changing a filter starts again from the top.
            val listState =
                key(uiState.searchQuery, uiState.selectedSystemIds, uiState.selectedSeriesId, uiState.showSubsets) {
                    rememberLazyListState()
                }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                uiState.unplayedStaleSinceMillis?.let { since ->
                    item { StaleDataBanner(relativeTime = formatRelativeTime(since)) }
                }
                if (failed.isNotEmpty()) {
                    item {
                        SectionErrorCard(
                            message = failureMessage(failed),
                            showGoToSettings = failed.values.any { it is RetroApiException.InvalidApiKey },
                            onRetry = onRetryLists,
                            onGoToSettings = onGoToSettings,
                        )
                    }
                }
                if (pending.isNotEmpty()) {
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            SectionLoadingRow()
                            Text(
                                text = "Loading ${pending.summary()}…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                if (results != null && uiState.hasAnyList) {
                    item {
                        Text(
                            text = if (results.size == 1) "1 game" else "${results.size} games",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (results.isEmpty() && pending.isEmpty()) {
                        item { NoUnplayedGames(uiState) }
                    }
                    items(items = results, key = { it.entry.gameId }) { game ->
                        UnplayedRow(
                            game = game,
                            isWishlisted = uiState.wishlistGameIds.contains(game.entry.gameId),
                            onClick = { onGameClick(game.entry.gameId) },
                            onToggleWishlist = { onToggleWishlist(game) },
                        )
                    }
                }
            }
        }
    }
}

private fun failureMessage(failed: Map<GameSystem, Throwable>): String {
    val reason =
        if (failed.values.any { it is RetroApiException.RateLimited }) {
            " RetroAchievements is limiting requests, so wait a moment before retrying."
        } else {
            ""
        }
    return "Couldn't load ${failed.keys.summary()}.$reason"
}

@Composable
private fun NoUnplayedGames(uiState: GameLibraryUiState) {
    val series = uiState.selectedSeries
    when {
        uiState.searchQuery.isNotBlank() ->
            EmptySectionCard(
                title = "No Matches",
                subtitle = "No unplayed games match \"${uiState.searchQuery}\".",
                icon = "🔍",
            )

        series == null ->
            EmptySectionCard(
                title = "Nothing Unplayed",
                subtitle = "You've started every game listed for these systems.",
                icon = "🏆",
            )

        // With a list missing, the error card above says why there may be nothing here.
        !uiState.allListsLoaded -> Unit

        uiState.seriesHasGames ->
            EmptySectionCard(
                title = "Series Started",
                subtitle = "You've started every ${series.label} game on these systems.",
                icon = "🏆",
            )

        else ->
            EmptySectionCard(
                title = "No Games",
                subtitle = "These systems have no ${series.label} games.",
                icon = "🎮",
            )
    }
}

@Composable
private fun UnplayedRow(
    game: UnplayedGame,
    isWishlisted: Boolean,
    onClick: () -> Unit,
    onToggleWishlist: () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .clickable(onClick = onClick),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NetworkImage(
                url = game.entry.iconUrl,
                contentDescription = game.name,
                placeholderGlyph = "🎮",
                modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = game.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (game.labels.isNotEmpty()) {
                    Text(
                        text = game.labels.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text =
                        listOfNotNull(game.entry.consoleName, "${game.entry.numAchievements} achievements")
                            .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onToggleWishlist) {
                Icon(
                    imageVector = if (isWishlisted) WishlistIcons.Bookmark else WishlistIcons.BookmarkBorder,
                    contentDescription = if (isWishlisted) "Remove from wishlist" else "Add to wishlist",
                    tint =
                        if (isWishlisted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
    }
}
