package com.lunarafilm.cineprompt.tv.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lunarafilm.cineprompt.tv.data.CorePayload
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.NocturneEnergy
import com.lunarafilm.cineprompt.tv.data.NocturneWindow
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.ui.components.CineActionButton
import com.lunarafilm.cineprompt.tv.ui.components.CineChip
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NocturneScreen(
    core: CorePayload,
    stateMap: Map<Int, FilmStateEntry>,
    plexMatches: Map<Int, PlexMatch?>,
    initialSubtitlesOff: Boolean,
    onToggleSubtitlesOff: (Boolean) -> Unit,
    onPlayStremio: (QueueFilm) -> Unit,
    onPlayPlex: (QueueFilm) -> Unit,
    onProbePlex: (QueueFilm) -> Unit,
) {
    var subtitlesOff by remember { mutableStateOf(initialSubtitlesOff) }
    var window by remember { mutableStateOf(NocturneWindow.NIGHT) }
    var dread by remember { mutableIntStateOf(7) }
    var energy by remember { mutableStateOf(NocturneEnergy.MEDIUM) }
    var salt by remember { mutableIntStateOf(0) }

    val (film, lens) = remember(core, stateMap, dread, energy, window, subtitlesOff, salt) {
        FilmEngine.lockNocturneFilm(
            core = core,
            dread = dread,
            energy = energy,
            window = window,
            subtitlesOff = subtitlesOff,
            salt = salt,
            isHidden = { id -> FilmEngine.isHidden(stateMap[id]) },
        )
    }

    LaunchedEffect(film.tmdbId) {
        onProbePlex(film)
    }

    val plexMatch = plexMatches[film.tmdbId]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Zero-scroll controls strip
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CineChip(
                label = if (subtitlesOff) "Subtitles Off (OLED)" else "Subtitles On",
                selected = subtitlesOff,
                onClick = {
                    subtitlesOff = !subtitlesOff
                    onToggleSubtitlesOff(subtitlesOff)
                    salt = 0
                },
            )
            CineChip(
                label = NocturneWindow.DAY.label,
                selected = window == NocturneWindow.DAY,
                onClick = { window = NocturneWindow.DAY; salt = 0 },
            )
            CineChip(
                label = NocturneWindow.NIGHT.label,
                selected = window == NocturneWindow.NIGHT,
                onClick = { window = NocturneWindow.NIGHT; salt = 0 },
            )
            CineChip(
                label = "Dread: $dread/10 (−)",
                selected = false,
                onClick = { dread = (dread - 1).coerceAtLeast(1) },
            )
            CineChip(
                label = "Dread: $dread/10 (+)",
                selected = dread >= 7,
                onClick = { dread = (dread + 1).coerceAtMost(10) },
            )
            NocturneEnergy.entries.forEach { e ->
                CineChip(
                    label = "Pace: ${e.label}",
                    selected = energy == e,
                    onClick = { energy = e; salt = 0 },
                )
            }
        }

        // Single locked film — zero scroll, OLED hypnosis
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(CineColors.SurfaceDark)
                .border(
                    width = 1.dp,
                    color = if (window == NocturneWindow.NIGHT) CineColors.AmberDim else CineColors.BorderSubtle,
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(28.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(210.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CineColors.SurfaceElevated)
                    .border(1.dp, CineColors.AmberDim, RoundedCornerShape(8.dp)),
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

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (window == NocturneWindow.NIGHT) {
                        "NOCTURNE · DEAD OF NIGHT · OLED HYPNOSIS"
                    } else {
                        "NOCTURNE · BEFORE SUNDOWN · DAYLIGHT DEPRAVITY"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = CineColors.Amber,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = film.title,
                    style = MaterialTheme.typography.displayLarge,
                    color = CineColors.Ivory,
                )
                Spacer(Modifier.height(6.dp))
                val facts = listOfNotNull(
                    film.year.takeIf { it.isNotBlank() },
                    film.directors.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                    film.formattedRuntime(),
                    film.imdbId?.takeIf { it.isNotBlank() },
                    if (plexMatch?.matched == true) "✓ ON YOUR PLEX SERVER" else null,
                ).joinToString("  ·  ")
                Text(
                    text = facts,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (plexMatch?.matched == true) CineColors.PlexGold else CineColors.Muted,
                )

                Spacer(Modifier.height(16.dp))
                Text(
                    text = lens,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CineColors.Ivory.copy(alpha = 0.92f),
                )

                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CineActionButton(
                        label = "Play in Stremio",
                        icon = Icons.Default.PlayArrow,
                        primary = true,
                        onClick = { onPlayStremio(film) },
                    )
                    CineActionButton(
                        label = if (plexMatch?.matched == true) "Play on Plex · In Library" else "Open in Plex",
                        icon = Icons.Default.PlayArrow,
                        accent = plexMatch?.matched == true,
                        onClick = { onPlayPlex(film) },
                    )
                    CineActionButton(
                        label = "Lock Another",
                        icon = Icons.Default.Refresh,
                        onClick = { salt += 1 },
                    )
                }
            }
        }
    }
}
