package com.lunarafilm.cineprompt.tv.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lunarafilm.cineprompt.tv.CinepromptApp
import com.lunarafilm.cineprompt.tv.data.AccountabilityStatus
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.PrimaryPlayer
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.launch.MediaLauncher
import com.lunarafilm.cineprompt.tv.tv.PromptScheduler
import com.lunarafilm.cineprompt.tv.ui.components.AccountabilityBadge
import com.lunarafilm.cineprompt.tv.ui.components.FilmDetailOverlay
import com.lunarafilm.cineprompt.tv.ui.screens.NocturneScreen
import com.lunarafilm.cineprompt.tv.ui.screens.QueueScreen
import com.lunarafilm.cineprompt.tv.ui.screens.SetupScreen
import com.lunarafilm.cineprompt.tv.ui.screens.TonightScreen
import com.lunarafilm.cineprompt.tv.ui.screens.VibeScreen
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class TvTab(val label: String) {
    TONIGHT("Tonight"),
    VIBE("Pick a Vibe"),
    QUEUE("Queue & Lists"),
    NOCTURNE("Nocturne"),
    SETUP("Setup & Shield"),
}

@Composable
fun CinepromptTvRoot(
    app: CinepromptApp,
    deepLinkTmdbId: Int?,
    deepLinkDirectPlay: Boolean,
    onConsumeDeepLink: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = app.repository

    val core by repo.core.collectAsState()
    val stateMap by repo.stateMap.collectAsState()
    val syncState by repo.syncState.collectAsState()
    val syncMessage by repo.syncMessage.collectAsState()
    val plexMatches by repo.plexMatches.collectAsState()

    var activeTab by remember { mutableStateOf(TvTab.TONIGHT) }
    var shuffleSeed by remember { mutableIntStateOf(0) }
    var detailFilm by remember { mutableStateOf<QueueFilm?>(null) }
    var screensaverPreview by remember { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }

    fun showToast(message: String) {
        toastText = message
    }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(3600L)
            toastText = null
        }
    }

    LaunchedEffect(Unit) {
        repo.ensureLoaded()
        repo.refreshAsync(forceCore = false)
    }

    val selection = remember(core, stateMap, shuffleSeed) {
        FilmEngine.selectTonight(core, stateMap, shuffleSeed = shuffleSeed)
    }
    val accountability = remember(core, stateMap) {
        FilmEngine.computeAccountability(core, stateMap)
    }

    fun playStremio(film: QueueFilm) {
        val out = MediaLauncher.launchInStremio(context, film)
        showToast(out.message)
    }

    fun playPlex(film: QueueFilm) {
        scope.launch {
            val cached = plexMatches[film.tmdbId]
            val match = cached ?: if (repo.plex.isConnected) repo.plex.lookupMovie(film) else null
            val out = MediaLauncher.launchInPlex(context, film, match, repo.secrets.plexLinkStyle)
            showToast(out.message)
        }
    }

    fun playDefault(film: QueueFilm) {
        when (repo.secrets.primaryPlayer) {
            PrimaryPlayer.STREMIO -> playStremio(film)
            PrimaryPlayer.PLEX -> playPlex(film)
            PrimaryPlayer.SMART_AUTO -> {
                if (plexMatches[film.tmdbId]?.matched == true) playPlex(film) else playStremio(film)
            }
        }
    }

    // Handle deep links from Shield Home Screen channel, Watch Next, Screensaver, or Notification
    LaunchedEffect(deepLinkTmdbId, core.generatedAt) {
        val id = deepLinkTmdbId ?: return@LaunchedEffect
        if (core.queue.isEmpty() && core.slates.isEmpty()) return@LaunchedEffect
        val found = FilmEngine.buildFilmIndex(core)[id]
        if (found != null) {
            if (deepLinkDirectPlay) {
                playDefault(found)
            } else {
                detailFilm = found
                repo.checkPlexAvailability(listOf(found))
            }
        }
        onConsumeDeepLink()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CineColors.OledBlack),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top OLED-overscan-safe cinema navigation bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 48.dp, top = 26.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    Column {
                        Text(
                            text = "Cineprompt",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CineColors.Ivory,
                        )
                        Text(
                            text = "SHIELD TV · OLED",
                            style = MaterialTheme.typography.labelSmall,
                            color = CineColors.Amber,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                onClick = { activeTab = tab },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (selected) Color(0xFF281F12) else Color.Transparent,
                                    contentColor = if (selected) CineColors.AmberBright else CineColors.Muted,
                                    focusedContainerColor = CineColors.Amber,
                                    focusedContentColor = Color(0xFF08080A),
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) CineColors.AmberDim else Color.Transparent,
                                        ),
                                        shape = RoundedCornerShape(6.dp),
                                    ),
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, CineColors.Ivory),
                                        shape = RoundedCornerShape(6.dp),
                                    ),
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                            ) {
                                Text(
                                    text = tab.label.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                }

                AccountabilityBadge(
                    status = accountability,
                    thisWeekCount = core.stats.thisWeek,
                    syncState = syncState,
                )
            }

            // Active TV Tab
            Box(modifier = Modifier.weight(1f)) {
                when (activeTab) {
                    TvTab.TONIGHT -> TonightScreen(
                        selection = selection,
                        accountability = accountability,
                        stateMap = stateMap,
                        plexMatches = plexMatches,
                        unlogged = core.unlogged,
                        primaryPlayer = repo.secrets.primaryPlayer,
                        onPlayStremio = ::playStremio,
                        onPlayPlex = ::playPlex,
                        onSnooze = { f ->
                            repo.snoozeNotTonight(f)
                            showToast("Snoozed “${f.title}” until tomorrow · synced to D1.")
                        },
                        onToggleShortlist = { f ->
                            val was = stateMap[f.tmdbId]?.status == "shortlist"
                            repo.toggleShortlist(f)
                            showToast(if (was) "Removed “${f.title}” from Shortlist." else "Shortlisted “${f.title}” · synced to D1.")
                        },
                        onMarkWatched = { f ->
                            repo.markWatched(f)
                            showToast("Marked “${f.title}” watched! Log your notes on Letterboxd.")
                        },
                        onReroll = {
                            shuffleSeed += 1
                            showToast("Re-rolled tonight's slate (#$shuffleSeed).")
                        },
                        onOpenDetails = { f ->
                            detailFilm = f
                            repo.checkPlexAvailability(listOf(f))
                        },
                        onProbePlex = { f -> repo.checkPlexAvailability(listOf(f)) },
                    )

                    TvTab.VIBE -> VibeScreen(
                        core = core,
                        stateMap = stateMap,
                        plexMatches = plexMatches,
                        onPlayStremio = ::playStremio,
                        onPlayPlex = ::playPlex,
                        onOpenDetails = { f ->
                            detailFilm = f
                            repo.checkPlexAvailability(listOf(f))
                        },
                        onProbePlex = { f -> repo.checkPlexAvailability(listOf(f)) },
                    )

                    TvTab.QUEUE -> QueueScreen(
                        core = core,
                        selection = selection,
                        stateMap = stateMap,
                        plexMatches = plexMatches,
                        onOpenDetails = { f ->
                            detailFilm = f
                            repo.checkPlexAvailability(listOf(f))
                        },
                        onProbePlex = { f -> repo.checkPlexAvailability(listOf(f)) },
                    )

                    TvTab.NOCTURNE -> NocturneScreen(
                        core = core,
                        stateMap = stateMap,
                        plexMatches = plexMatches,
                        initialSubtitlesOff = repo.secrets.subtitlesOffImmersion,
                        onToggleSubtitlesOff = { repo.secrets.subtitlesOffImmersion = it },
                        onPlayStremio = ::playStremio,
                        onPlayPlex = ::playPlex,
                        onProbePlex = { f -> repo.checkPlexAvailability(listOf(f)) },
                    )

                    TvTab.SETUP -> SetupScreen(
                        repo = repo,
                        syncState = syncState,
                        syncMessage = syncMessage,
                        onRefreshChannel = {
                            scope.launch {
                                app.channelPublisher.publish(repo.core.value, repo.stateMap.value)
                            }
                        },
                        onRescheduleReminder = {
                            PromptScheduler.scheduleNextEveningPrompt(context)
                        },
                        onSendTestPrompt = {
                            scope.launch {
                                val ok = PromptScheduler.postEveningNotification(context, force = true)
                                showToast(if (ok) "Sent evening film prompt notification!" else "Could not post notification — check Shield notification permissions.")
                            }
                        },
                        onPreviewScreensaver = { screensaverPreview = true },
                        onToast = ::showToast,
                    )
                }
            }
        }

        // Film Detail Overlay
        detailFilm?.let { film ->
            FilmDetailOverlay(
                film = film,
                plexMatch = plexMatches[film.tmdbId],
                isShortlisted = stateMap[film.tmdbId]?.status == "shortlist",
                primaryPlayer = repo.secrets.primaryPlayer,
                onPlayStremio = { playStremio(film) },
                onPlayPlex = { playPlex(film) },
                onSnooze = {
                    repo.snoozeNotTonight(film)
                    showToast("Snoozed “${film.title}” until tomorrow.")
                },
                onToggleShortlist = {
                    val was = stateMap[film.tmdbId]?.status == "shortlist"
                    repo.toggleShortlist(film)
                    showToast(if (was) "Removed from Shortlist." else "Added to Shortlist.")
                },
                onMarkWatched = {
                    repo.markWatched(film)
                    showToast("Marked “${film.title}” watched!")
                },
                onClose = { detailFilm = null },
            )
        }

        // In-app OLED Screensaver Preview
        if (screensaverPreview) {
            val previewList = remember(selection) {
                buildList {
                    selection.tonight?.let(::add)
                    addAll(selection.shortlist)
                    addAll(selection.focus)
                    selection.wildcard?.let(::add)
                }.distinctBy { it.tmdbId }
            }
            OledScreensaverPreview(
                films = previewList,
                accountability = accountability,
                onSelectFilm = { film ->
                    screensaverPreview = false
                    detailFilm = film
                },
                onDismiss = { screensaverPreview = false },
            )
        }

        // Bottom cinema toast
        AnimatedVisibility(
            visible = toastText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A1610))
                    .border(1.dp, CineColors.Amber, RoundedCornerShape(8.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text(
                    text = toastText.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    color = CineColors.Ivory,
                )
            }
        }
    }
}

@Composable
private fun OledScreensaverPreview(
    films: List<QueueFilm>,
    accountability: AccountabilityStatus,
    onSelectFilm: (QueueFilm) -> Unit,
    onDismiss: () -> Unit,
) {
    var index by remember { mutableIntStateOf(0) }
    var quad by remember { mutableIntStateOf(0) }
    val alignments = listOf(
        Alignment.TopStart,
        Alignment.BottomEnd,
        Alignment.TopEnd,
        Alignment.BottomStart,
        Alignment.Center,
    )

    LaunchedEffect(films) {
        if (films.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(8_000L) // Faster drift in preview mode so user sees OLED orbiting
            index = (index + 1) % films.size
            quad = (quad + 1) % alignments.size
        }
    }

    val film = films.getOrNull(index)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CineColors.OledBlack)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.Back, Key.Escape -> {
                            onDismiss(); true
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            if (film != null) onSelectFilm(film) else onDismiss(); true
                        }
                        Key.DirectionRight -> {
                            if (films.isNotEmpty()) {
                                index = (index + 1) % films.size
                                quad = (quad + 1) % alignments.size
                            }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .clickable { if (film != null) onSelectFilm(film) else onDismiss() }
            .focusable()
            .padding(horizontal = 64.dp, vertical = 52.dp),
    ) {
        if (film != null) {
            Row(
                modifier = Modifier.align(alignments[quad]),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(CineColors.SurfaceDark),
                ) {
                    film.posterUrl("w342")?.let { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = film.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(modifier = Modifier.width(460.dp)) {
                    Text(
                        text = "OLED AMBIENT PREVIEW · ${accountability.headline.uppercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CineColors.Amber,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = film.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = CineColors.Ivory.copy(alpha = 0.9f),
                    )
                    Text(
                        text = listOfNotNull(
                            film.year.takeIf { it.isNotBlank() },
                            film.directors.firstOrNull(),
                            film.formattedRuntime(),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                        color = CineColors.Muted,
                    )
                    film.reasons.firstOrNull()?.let { r ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "→  $r",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CineColors.Ivory.copy(alpha = 0.78f),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "PRESS OK TO OPEN FILM  ·  ▶ NEXT  ·  BACK TO EXIT PREVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = CineColors.SubtleText,
                    )
                }
            }
        }
    }
}
