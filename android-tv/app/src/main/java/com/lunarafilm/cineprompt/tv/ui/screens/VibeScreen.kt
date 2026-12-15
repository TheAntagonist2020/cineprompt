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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.lunarafilm.cineprompt.tv.data.CorePayload
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.ui.components.CineActionButton
import com.lunarafilm.cineprompt.tv.ui.components.CineChip
import com.lunarafilm.cineprompt.tv.ui.components.FilmPosterCard
import com.lunarafilm.cineprompt.tv.ui.components.SectionHeader
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors

private val QUICK_PROMPTS = listOf(
    "Short" to "short",
    "70s Horror" to "70s horror",
    "Japanese Crime" to "japanese crime",
    "80s Thriller" to "80s thriller",
    "French Cinema" to "french",
    "Slow Cinema" to "slow cinema",
    "Heist or Western" to "heist or western",
    "Sci-Fi" to "sci-fi",
    "Weekend Epic" to "long",
    "90s Indie" to "90s",
    "Italian" to "italian",
    "Documentary" to "documentary",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VibeScreen(
    core: CorePayload,
    stateMap: Map<Int, FilmStateEntry>,
    plexMatches: Map<Int, PlexMatch?>,
    onPlayStremio: (QueueFilm) -> Unit,
    onPlayPlex: (QueueFilm) -> Unit,
    onOpenDetails: (QueueFilm) -> Unit,
    onProbePlex: (QueueFilm) -> Unit,
) {
    var draft by remember { mutableStateOf("short") }
    var activeQuery by remember { mutableStateOf("short") }
    var focusedFilm by remember { mutableStateOf<QueueFilm?>(null) }

    val hits = remember(core, stateMap, activeQuery) {
        FilmEngine.matchInterest(
            core = core,
            rawQuery = activeQuery,
            isHidden = { id -> FilmEngine.isHidden(stateMap[id]) },
            limit = 20,
        )
    }

    val preview = focusedFilm?.takeIf { f -> hits.any { it.film.tmdbId == f.tmdbId } }
        ?: hits.firstOrNull()?.film

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(key = "vibe-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "ASK FOR A KIND OF MOVIE (WORKS WITH SHIELD VOICE DICTATION OR D-PAD CHIPS)",
                    style = MaterialTheme.typography.labelMedium,
                    color = CineColors.Amber,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(CineColors.SurfaceDark)
                            .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(6.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = CineColors.Ivory,
                                fontFamily = FontFamily.Serif,
                                fontSize = 18.sp,
                            ),
                            cursorBrush = SolidColor(CineColors.Amber),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { activeQuery = draft.trim() }),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "e.g. 70s horror, or Japanese crime, or short",
                                        color = CineColors.SubtleText,
                                        fontFamily = FontFamily.Serif,
                                        fontSize = 18.sp,
                                    )
                                }
                                inner()
                            },
                        )
                    }

                    CineActionButton(
                        label = "Show Titles",
                        icon = Icons.Default.Search,
                        primary = true,
                        onClick = { activeQuery = draft.trim() },
                    )
                }

                // Quick D-pad chips (Zero keyboard needed!)
                val moodChips = remember(core.moodsMeta) {
                    val dynamic = core.moodsMeta.take(10).map { it.label to it.label }
                    (QUICK_PROMPTS + dynamic).distinctBy { it.second.lowercase() }.take(14)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    moodChips.forEach { (label, query) ->
                        CineChip(
                            label = label,
                            selected = activeQuery.equals(query, ignoreCase = true),
                            onClick = {
                                draft = query
                                activeQuery = query
                            },
                        )
                    }
                }
            }
        }

        // Focused preview strip
        if (preview != null) {
            item(key = "vibe-preview") {
                val plexMatch = plexMatches[preview.tmdbId]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CineColors.SurfaceDark)
                        .border(1.dp, CineColors.AmberDim.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 20.dp)) {
                        Text(
                            text = "${preview.title} (${preview.year})",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CineColors.Ivory,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            preview.directors.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                            preview.formattedRuntime(),
                            preview.genres.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                            if (plexMatch?.matched == true) "✓ ON PLEX" else null,
                        ).joinToString("  ·  ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (plexMatch?.matched == true) CineColors.PlexGold else CineColors.Muted,
                        )
                        val line = hits.firstOrNull { it.film.tmdbId == preview.tmdbId }?.line
                        if (!line.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "→  $line",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CineColors.AmberBright,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CineActionButton(
                            label = "Stremio",
                            icon = Icons.Default.PlayArrow,
                            primary = true,
                            onClick = { onPlayStremio(preview) },
                        )
                        CineActionButton(
                            label = if (plexMatch?.matched == true) "Plex · Library" else "Plex",
                            icon = Icons.Default.PlayArrow,
                            accent = plexMatch?.matched == true,
                            onClick = { onPlayPlex(preview) },
                        )
                    }
                }
            }
        }

        // Results row
        item(key = "vibe-results") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SectionHeader(
                    kicker = "${hits.size} MATCHES",
                    title = "For “$activeQuery”",
                )
                if (hits.isEmpty()) {
                    Text(
                        text = "Nothing in your current unseen picks matches “$activeQuery”. Try a decade (70s, 80s), country (Japanese, French), runtime (short, long), or director.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CineColors.Muted,
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(hits, key = { it.film.tmdbId }) { hit ->
                            FilmPosterCard(
                                film = hit.film,
                                plexMatch = plexMatches[hit.film.tmdbId],
                                isShortlisted = stateMap[hit.film.tmdbId]?.status == "shortlist",
                                onClick = { onOpenDetails(hit.film) },
                                onFocused = {
                                    focusedFilm = hit.film
                                    onProbePlex(hit.film)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
