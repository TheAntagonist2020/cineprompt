package com.lunarafilm.cineprompt.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.PrimaryPlayer
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilmDetailOverlay(
    film: QueueFilm,
    plexMatch: PlexMatch?,
    isShortlisted: Boolean,
    primaryPlayer: PrimaryPlayer,
    onPlayStremio: () -> Unit,
    onPlayPlex: () -> Unit,
    onSnooze: () -> Unit,
    onToggleShortlist: () -> Unit,
    onMarkWatched: () -> Unit,
    onClose: () -> Unit,
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(film.tmdbId) {
        runCatching { primaryFocus.requestFocus() }
    }

    val plexPrimary = primaryPlayer == PrimaryPlayer.PLEX ||
        (primaryPlayer == PrimaryPlayer.SMART_AUTO && plexMatch?.matched == true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Back) {
                    onClose()
                    true
                } else {
                    false
                }
            }
            .padding(horizontal = 52.dp, vertical = 34.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(CineColors.SurfaceDark)
                .border(1.dp, CineColors.AmberDim, RoundedCornerShape(12.dp)),
        ) {
            film.backdropUrl("w1280")?.let { bg ->
                AsyncImage(
                    model = bg,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.25f,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    CineColors.OledBlack.copy(alpha = 0.96f),
                                    CineColors.OledBlack.copy(alpha = 0.85f),
                                    CineColors.OledBlack.copy(alpha = 0.55f),
                                ),
                            )
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(210.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(CineColors.SurfaceElevated)
                        .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(8.dp)),
                ) {
                    film.posterUrl("w500")?.let { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = film.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = buildString {
                                append(film.genres.take(3).joinToString(" · ").ifBlank { "FEATURE FILM" })
                                if (plexMatch?.matched == true) append("  ·  ✓ ON YOUR PLEX SERVER")
                            }.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (plexMatch?.matched == true) CineColors.PlexGold else CineColors.Amber,
                        )
                        CineActionButton(
                            label = "Close",
                            icon = Icons.Default.Close,
                            onClick = onClose,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = film.title,
                        style = MaterialTheme.typography.displayLarge,
                        color = CineColors.Ivory,
                    )

                    val meta = listOfNotNull(
                        film.year.takeIf { it.isNotBlank() },
                        film.directors.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                        film.formattedRuntime(),
                        film.originalLanguage.takeIf { it.isNotBlank() }?.uppercase(),
                        film.voteAverage.takeIf { it > 0.0 }?.let { "TMDB %.1f".format(it) },
                        film.imdbId?.takeIf { it.isNotBlank() },
                    ).joinToString("  ·  ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelLarge,
                            color = CineColors.Muted,
                        )
                    }

                    if (film.reasons.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        film.reasons.take(4).forEach { reason ->
                            Text(
                                text = "→  $reason",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CineColors.AmberBright,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }

                    if (film.overview.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = film.overview,
                            style = MaterialTheme.typography.bodyLarge,
                            color = CineColors.Ivory.copy(alpha = 0.88f),
                            maxLines = 4,
                        )
                    }

                    if (film.cast.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "CAST · ${film.cast.take(5).joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CineColors.Muted,
                        )
                    }

                    film.pairWith?.let { pair ->
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(CineColors.SurfaceElevated.copy(alpha = 0.8f))
                                .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(6.dp))
                                .padding(12.dp),
                        ) {
                            Column {
                                Text(
                                    text = "DOUBLE FEATURE · PAIR WITH ${pair.title.uppercase()} (${pair.year})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CineColors.Amber,
                                )
                                if (pair.reason.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = pair.reason,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CineColors.Ivory.copy(alpha = 0.85f),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!plexPrimary) {
                            CineActionButton(
                                label = "Play in Stremio",
                                icon = Icons.Default.PlayArrow,
                                primary = true,
                                modifier = Modifier.focusRequester(primaryFocus),
                                onClick = onPlayStremio,
                            )
                            CineActionButton(
                                label = if (plexMatch?.matched == true) "Play on Plex (In Library)" else "Open in Plex",
                                icon = Icons.Default.PlayArrow,
                                accent = plexMatch?.matched == true,
                                onClick = onPlayPlex,
                            )
                        } else {
                            CineActionButton(
                                label = if (plexMatch?.matched == true) "Play on Plex (In Library)" else "Open in Plex",
                                icon = Icons.Default.PlayArrow,
                                primary = true,
                                modifier = Modifier.focusRequester(primaryFocus),
                                onClick = onPlayPlex,
                            )
                            CineActionButton(
                                label = "Play in Stremio",
                                icon = Icons.Default.PlayArrow,
                                onClick = onPlayStremio,
                            )
                        }
                        CineActionButton(
                            label = if (isShortlisted) "Shortlisted" else "Shortlist",
                            icon = if (isShortlisted) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            accent = isShortlisted,
                            onClick = onToggleShortlist,
                        )
                        CineActionButton(
                            label = "Not Tonight",
                            icon = Icons.Default.Schedule,
                            onClick = {
                                onSnooze()
                                onClose()
                            },
                        )
                        CineActionButton(
                            label = "Mark Watched",
                            icon = Icons.Default.Check,
                            onClick = {
                                onMarkWatched()
                                onClose()
                            },
                        )
                    }
                }
            }
        }
    }
}
