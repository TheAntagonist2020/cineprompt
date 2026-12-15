package com.lunarafilm.cineprompt.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.lunarafilm.cineprompt.tv.data.CorePayload
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.data.TonightSelection
import com.lunarafilm.cineprompt.tv.ui.components.FilmPosterCard
import com.lunarafilm.cineprompt.tv.ui.components.SectionHeader
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

@Composable
fun QueueScreen(
    core: CorePayload,
    selection: TonightSelection,
    stateMap: Map<Int, FilmStateEntry>,
    plexMatches: Map<Int, PlexMatch?>,
    onOpenDetails: (QueueFilm) -> Unit,
    onProbePlex: (QueueFilm) -> Unit,
) {
    val queue = remember(core, stateMap) {
        core.queue.filter { !FilmEngine.isHidden(stateMap[it.tmdbId]) }.take(35)
    }
    val deepCuts = remember(core, stateMap) {
        core.deepCuts.filter { !FilmEngine.isHidden(stateMap[it.tmdbId]) }.take(20)
    }
    val background = remember(core, stateMap) {
        core.backgroundPool.filter { !FilmEngine.isHidden(stateMap[it.tmdbId]) }.take(20)
    }
    val recentAsFilms = remember(core) {
        core.recentWatches.take(15).map { w ->
            val poster = w.poster ?: core.posterIndex[w.tmdb.toString()]
            QueueFilm(
                tmdbId = w.tmdb,
                title = w.title,
                year = w.year,
                poster = poster,
                reasons = listOfNotNull(
                    "Watched ${w.lastWatched}",
                    w.rating?.let { "Your rating: ★ $it" },
                ),
            )
        }
    }

    var focused by remember { mutableStateOf<QueueFilm?>(selection.shortlist.firstOrNull() ?: queue.firstOrNull()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Live focused preview banner
        focused?.let { film ->
            item(key = "queue-preview") {
                val plexMatch = plexMatches[film.tmdbId]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CineColors.SurfaceDark)
                        .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${film.title}${if (film.year.isNotBlank()) " (${film.year})" else ""}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CineColors.Ivory,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            film.directors.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                            film.formattedRuntime(),
                            film.genres.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                            if (plexMatch?.matched == true) "✓ ON YOUR PLEX SERVER" else null,
                        ).joinToString("  ·  ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (plexMatch?.matched == true) CineColors.PlexGold else CineColors.Muted,
                            )
                        }
                        film.reasons.firstOrNull()?.let { r ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "→  $r",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CineColors.AmberBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = "PRESS OK FOR PLAY / ACTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = CineColors.SubtleText,
                    )
                }
            }
        }

        // 1. Shortlist
        if (selection.shortlist.isNotEmpty()) {
            item(key = "row-shortlist") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(kicker = "SHORTLIST · ${selection.shortlist.size}", title = "Your chosen next")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(selection.shortlist, key = { "sl-${it.tmdbId}" }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                isShortlisted = true,
                                onClick = { onOpenDetails(film) },
                                onFocused = {
                                    focused = film
                                    onProbePlex(film)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 2. Scored Unseen Queue
        if (queue.isNotEmpty()) {
            item(key = "row-queue") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(kicker = "QUEUE · ${queue.size}", title = "Scored unseen recommendations")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(queue, key = { "q-${it.tmdbId}" }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                isShortlisted = stateMap[film.tmdbId]?.status == "shortlist",
                                onClick = { onOpenDetails(film) },
                                onFocused = {
                                    focused = film
                                    onProbePlex(film)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 3. Deep Cuts
        if (deepCuts.isNotEmpty()) {
            item(key = "row-deepcuts") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(kicker = "DEEP CUTS · ${deepCuts.size}", title = "Obscurities & wildcards")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(deepCuts, key = { "dc-${it.tmdbId}" }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                badge = "DEEP CUT",
                                onClick = { onOpenDetails(film) },
                                onFocused = {
                                    focused = film
                                    onProbePlex(film)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 4. Comfort Rewatches
        if (background.isNotEmpty()) {
            item(key = "row-background") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(kicker = "BACKGROUND · ${background.size}", title = "Highest-rated comfort rewatches")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(background, key = { "bg-${it.tmdbId}" }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                badge = "REWATCH",
                                onClick = { onOpenDetails(film) },
                                onFocused = {
                                    focused = film
                                    onProbePlex(film)
                                },
                            )
                        }
                    }
                }
            }
        }

        // 5. Recent Diary Watches
        if (recentAsFilms.isNotEmpty()) {
            item(key = "row-recent") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(kicker = "RECENT DIARY", title = "Latest logged films")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(recentAsFilms, key = { "rw-${it.tmdbId}-${it.title}" }) { film ->
                            FilmPosterCard(
                                film = film,
                                badge = "SEEN",
                                onClick = { onOpenDetails(film) },
                                onFocused = { focused = film },
                            )
                        }
                    }
                }
            }
        }
    }
}
