package com.lunarafilm.cineprompt.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lunarafilm.cineprompt.tv.data.AccountabilityStatus
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.PrimaryPlayer
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.data.TonightSelection
import com.lunarafilm.cineprompt.tv.data.UnloggedWatch
import com.lunarafilm.cineprompt.tv.ui.components.CineActionButton
import com.lunarafilm.cineprompt.tv.ui.components.FilmPosterCard
import com.lunarafilm.cineprompt.tv.ui.components.SectionHeader
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TonightScreen(
    selection: TonightSelection,
    accountability: AccountabilityStatus,
    stateMap: Map<Int, FilmStateEntry>,
    plexMatches: Map<Int, PlexMatch?>,
    unlogged: List<UnloggedWatch>,
    primaryPlayer: PrimaryPlayer,
    onPlayStremio: (QueueFilm) -> Unit,
    onPlayPlex: (QueueFilm) -> Unit,
    onSnooze: (QueueFilm) -> Unit,
    onToggleShortlist: (QueueFilm) -> Unit,
    onMarkWatched: (QueueFilm) -> Unit,
    onReroll: () -> Unit,
    onOpenDetails: (QueueFilm) -> Unit,
    onProbePlex: (QueueFilm) -> Unit,
) {
    val playFocus = remember { FocusRequester() }
    val tonight = selection.tonight

    LaunchedEffect(tonight?.tmdbId) {
        if (tonight != null) {
            onProbePlex(tonight)
            runCatching { playFocus.requestFocus() }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        // 1. ZERO-SCROLL TONIGHT HERO
        item(key = "tonight-hero") {
            if (tonight != null) {
                val plexMatch = plexMatches[tonight.tmdbId]
                val isShortlisted = stateMap[tonight.tmdbId]?.status == "shortlist"
                val plexPrimary = primaryPlayer == PrimaryPlayer.PLEX ||
                    (primaryPlayer == PrimaryPlayer.SMART_AUTO && plexMatch?.matched == true)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(410.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CineColors.SurfaceDark)
                        .border(1.dp, CineColors.AmberDim.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                ) {
                    tonight.backdropUrl("w1280")?.let { bg ->
                        AsyncImage(
                            model = bg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = 0.34f,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            CineColors.OledBlack.copy(alpha = 0.96f),
                                            CineColors.OledBlack.copy(alpha = 0.84f),
                                            CineColors.OledBlack.copy(alpha = 0.42f),
                                        ),
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, CineColors.OledBlack.copy(alpha = 0.88f)),
                                    )
                                )
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Poster
                        Box(
                            modifier = Modifier
                                .width(220.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(CineColors.SurfaceElevated)
                                .border(1.dp, CineColors.AmberDim, RoundedCornerShape(8.dp)),
                        ) {
                            tonight.posterUrl("w500")?.let { url ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = tonight.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        // Details + One-click Shield Remote Actions
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            val kicker = when (selection.tonightSource) {
                                "shortlist" -> "TONIGHT · FROM YOUR SHORTLIST · ${selection.slateLabel.uppercase()}"
                                "reroll" -> "TONIGHT · RE-ROLLED PICK · ${selection.slateLabel.uppercase()}"
                                else -> "TONIGHT'S PICK · ${selection.slateLabel.uppercase()}"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = kicker,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CineColors.Amber,
                                )
                                if (plexMatch?.matched == true) {
                                    Text(
                                        text = "✓ ON YOUR PLEX SERVER",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CineColors.PlexGold,
                                    )
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = tonight.title,
                                style = MaterialTheme.typography.displayLarge,
                                color = CineColors.Ivory,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val meta = listOfNotNull(
                                tonight.year.takeIf { it.isNotBlank() },
                                tonight.directors.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                                tonight.formattedRuntime(),
                                tonight.originalLanguage.takeIf { it.isNotBlank() }?.uppercase(),
                                tonight.voteAverage.takeIf { it > 0.0 }?.let { "★ %.1f".format(it) },
                            ).joinToString("  ·  ")
                            if (meta.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CineColors.Muted,
                                )
                            }

                            Spacer(Modifier.height(12.dp))
                            if (tonight.reasons.isNotEmpty()) {
                                tonight.reasons.take(3).forEach { r ->
                                    Text(
                                        text = "→  $r",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CineColors.Ivory.copy(alpha = 0.9f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(vertical = 2.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = accountability.subline,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CineColors.Muted,
                                )
                            }

                            Spacer(Modifier.height(20.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (!plexPrimary) {
                                    CineActionButton(
                                        label = "Play in Stremio",
                                        icon = Icons.Default.PlayArrow,
                                        primary = true,
                                        modifier = Modifier.focusRequester(playFocus),
                                        onClick = { onPlayStremio(tonight) },
                                    )
                                    CineActionButton(
                                        label = if (plexMatch?.matched == true) "Play on Plex · In Library" else "Open in Plex",
                                        icon = Icons.Default.PlayArrow,
                                        accent = plexMatch?.matched == true,
                                        onClick = { onPlayPlex(tonight) },
                                    )
                                } else {
                                    CineActionButton(
                                        label = if (plexMatch?.matched == true) "Play on Plex · In Library" else "Open in Plex",
                                        icon = Icons.Default.PlayArrow,
                                        primary = true,
                                        modifier = Modifier.focusRequester(playFocus),
                                        onClick = { onPlayPlex(tonight) },
                                    )
                                    CineActionButton(
                                        label = "Play in Stremio",
                                        icon = Icons.Default.PlayArrow,
                                        onClick = { onPlayStremio(tonight) },
                                    )
                                }
                                CineActionButton(
                                    label = "Not Tonight",
                                    icon = Icons.Default.Schedule,
                                    onClick = { onSnooze(tonight) },
                                )
                                CineActionButton(
                                    label = if (isShortlisted) "Shortlisted" else "Shortlist",
                                    icon = if (isShortlisted) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    accent = isShortlisted,
                                    onClick = { onToggleShortlist(tonight) },
                                )
                                CineActionButton(
                                    label = "Watched",
                                    icon = Icons.Default.Check,
                                    onClick = { onMarkWatched(tonight) },
                                )
                                CineActionButton(
                                    label = "Re-roll",
                                    icon = Icons.Default.Refresh,
                                    onClick = onReroll,
                                )
                                CineActionButton(
                                    label = "Details",
                                    icon = Icons.Default.Info,
                                    onClick = { onOpenDetails(tonight) },
                                )
                            }

                            selection.nextUp?.let { next ->
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "IF NOT TONIGHT → ${next.title.uppercase()} (${next.year})  ·  PRESS DOWN FOR MORE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CineColors.SubtleText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CineColors.SurfaceDark)
                        .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Loading tonight's screening…",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CineColors.Muted,
                    )
                }
            }
        }

        // 2. FOCUS BACKUPS ("If not that, one of these")
        if (selection.focus.isNotEmpty()) {
            item(key = "focus-row") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionHeader(kicker = "OR", title = "If not that, one of these")
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(selection.focus, key = { it.tmdbId }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                isShortlisted = stateMap[film.tmdbId]?.status == "shortlist",
                                onClick = { onOpenDetails(film) },
                                onFocused = { onProbePlex(film) },
                            )
                        }
                    }
                }
            }
        }

        // 3. WILDCARD DEEP CUT
        selection.wildcard?.let { wild ->
            item(key = "wildcard") {
                val plexMatch = plexMatches[wild.tmdbId]
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionHeader(kicker = "WILDCARD", title = "Off the main rail")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF14110C))
                            .border(1.dp, CineColors.AmberDim.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilmPosterCard(
                            film = wild,
                            plexMatch = plexMatch,
                            badge = "DEEP CUT",
                            width = 132.dp,
                            onClick = { onOpenDetails(wild) },
                            onFocused = { onProbePlex(wild) },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = wild.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = CineColors.Ivory,
                            )
                            Text(
                                text = listOfNotNull(
                                    wild.year.takeIf { it.isNotBlank() },
                                    wild.directors.joinToString(", ").takeIf { it.isNotBlank() },
                                    wild.formattedRuntime(),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = CineColors.Muted,
                            )
                            Spacer(Modifier.height(8.dp))
                            wild.reasons.take(2).forEach { r ->
                                Text(
                                    text = "→  $r",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CineColors.AmberBright,
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CineActionButton(
                                    label = "Play in Stremio",
                                    icon = Icons.Default.PlayArrow,
                                    primary = true,
                                    onClick = { onPlayStremio(wild) },
                                )
                                CineActionButton(
                                    label = if (plexMatch?.matched == true) "Play on Plex · In Library" else "Open in Plex",
                                    icon = Icons.Default.PlayArrow,
                                    onClick = { onPlayPlex(wild) },
                                )
                                CineActionButton(
                                    label = "Details",
                                    icon = Icons.Default.Info,
                                    onClick = { onOpenDetails(wild) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. COMFORT BACKGROUND REWATCHES
        if (selection.background.isNotEmpty()) {
            item(key = "background-row") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SectionHeader(kicker = "BACKGROUND", title = "Keep on in the background")
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(selection.background, key = { it.tmdbId }) { film ->
                            FilmPosterCard(
                                film = film,
                                plexMatch = plexMatches[film.tmdbId],
                                badge = "REWATCH",
                                onClick = { onOpenDetails(film) },
                                onFocused = { onProbePlex(film) },
                            )
                        }
                    }
                }
            }
        }

        // 5. UNLOGGED STREMIO / TRAKT CHECK-IN
        if (unlogged.isNotEmpty()) {
            item(key = "unlogged") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CineColors.SurfaceDark)
                        .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(10.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "DID YOU WATCH THESE? (OPENED IN STREMIO, NOT IN LETTERBOXD DIARY)",
                        style = MaterialTheme.typography.labelMedium,
                        color = CineColors.Amber,
                    )
                    Text(
                        text = unlogged.take(4).joinToString("  ·  ") { "${it.title} (${it.watchedAt})" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = CineColors.Ivory,
                    )
                    Text(
                        text = "Log them on Letterboxd (or cineprompt.pages.dev/log/) so your quiet-day streak stays accurate.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CineColors.Muted,
                    )
                }
            }
        }
    }
}
