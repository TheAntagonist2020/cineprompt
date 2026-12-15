package com.lunarafilm.cineprompt.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.lunarafilm.cineprompt.tv.data.CinepromptRepository
import com.lunarafilm.cineprompt.tv.data.PlexLinkStyle
import com.lunarafilm.cineprompt.tv.data.PlexPinState
import com.lunarafilm.cineprompt.tv.data.PrimaryPlayer
import com.lunarafilm.cineprompt.tv.data.SyncState
import com.lunarafilm.cineprompt.tv.launch.MediaLauncher
import com.lunarafilm.cineprompt.tv.tv.LanPairingServer
import com.lunarafilm.cineprompt.tv.ui.components.CineActionButton
import com.lunarafilm.cineprompt.tv.ui.components.QrCodeImage
import com.lunarafilm.cineprompt.tv.ui.components.SectionHeader
import com.lunarafilm.cineprompt.tv.ui.theme.CineColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SetupScreen(
    repo: CinepromptRepository,
    syncState: SyncState,
    syncMessage: String?,
    onRefreshChannel: () -> Unit,
    onRescheduleReminder: () -> Unit,
    onSendTestPrompt: () -> Unit,
    onPreviewScreensaver: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secrets = repo.secrets

    var cfConfigured by remember { mutableStateOf(secrets.hasCloudflareCredentials) }
    var siteUrl by remember { mutableStateOf(secrets.siteUrl) }
    var healthStatus by remember { mutableStateOf<String?>(null) }

    // Phone QR pairing state for Cloudflare Access Service Token
    var pairingServer by remember { mutableStateOf<LanPairingServer?>(null) }
    var pairingUrl by remember { mutableStateOf<String?>(null) }
    var pairingPin by remember { mutableStateOf<String?>(null) }

    // Plex 4-character TV PIN state
    var plexConnected by remember { mutableStateOf(repo.plex.isConnected) }
    var plexServerName by remember { mutableStateOf(secrets.plexServerName) }
    var plexPin by remember { mutableStateOf<PlexPinState?>(null) }
    var plexPollJob by remember { mutableStateOf<Job?>(null) }

    // Preferences state
    var primaryPlayer by remember { mutableStateOf(secrets.primaryPlayer) }
    var plexStyle by remember { mutableStateOf(secrets.plexLinkStyle) }
    var reminderEnabled by remember { mutableStateOf(secrets.eveningReminderEnabled) }
    var reminderHour by remember { mutableIntStateOf(secrets.eveningReminderHour) }
    var reminderMinute by remember { mutableIntStateOf(secrets.eveningReminderMinute) }
    var directLaunchChannel by remember { mutableStateOf(secrets.homeChannelDirectLaunch) }

    val stremioInstalled = remember { MediaLauncher.isAppInstalled(context, MediaLauncher.STREMIO_PACKAGE) }
    val plexInstalled = remember { MediaLauncher.isAppInstalled(context, MediaLauncher.PLEX_PACKAGE) }

    DisposableEffect(Unit) {
        onDispose {
            pairingServer?.stop()
            plexPollJob?.cancel()
        }
    }

    fun startPhonePairing() {
        pairingServer?.stop()
        val server = LanPairingServer(context, secrets.siteUrl) { cfg ->
            secrets.saveCloudflareConfig(cfg.siteUrl, cfg.clientId, cfg.clientSecret)
            scope.launch {
                siteUrl = secrets.siteUrl
                cfConfigured = secrets.hasCloudflareCredentials
                pairingServer?.stop()
                pairingServer = null
                pairingUrl = null
                onToast("Received Cloudflare Access token from phone! Syncing D1…")
                val state = repo.syncAll(forceCore = true)
                onRefreshChannel()
                healthStatus = when (state) {
                    SyncState.SYNCED -> "✓ Connected & D1 synced!"
                    SyncState.AUTH_NEEDED -> "Token saved, but Cloudflare Access still returned 403 — check Service Auth policy."
                    else -> "Token saved; waiting for network."
                }
            }
        }
        val url = server.start()
        if (url != null) {
            pairingServer = server
            pairingUrl = url
            pairingPin = server.pin
        } else {
            onToast("Could not detect Shield LAN IP. Check Wi-Fi or Ethernet.")
        }
    }

    fun startPlexLink() {
        plexPollJob?.cancel()
        scope.launch {
            val res = repo.plex.createTvPin()
            res.onFailure { err ->
                onToast(err.message ?: "Could not start Plex link")
            }.onSuccess { pin ->
                plexPin = pin
                plexPollJob = scope.launch {
                    repeat(90) {
                        delay(2500L)
                        val token = repo.plex.pollPin(pin.id).getOrNull()
                        if (!token.isNullOrBlank()) {
                            plexPin = null
                            plexConnected = true
                            val servers = repo.plex.discoverServers(forceRefresh = true)
                            plexServerName = secrets.plexServerName.ifBlank {
                                servers.joinToString(", ") { it.name }.ifBlank { "Plex Account Linked" }
                            }
                            repo.clearPlexCache()
                            repo.probeVisiblePlex()
                            onToast("Plex linked! Found ${servers.size} server(s).")
                            return@launch
                        }
                    }
                    plexPin = null
                    onToast("Plex PIN timed out — try again.")
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 8.dp, bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // 1. CLOUDFLARE ACCESS SERVICE TOKEN + PHONE QR PAIRING
        item(key = "setup-cloudflare") {
            SetupCard {
                SectionHeader(kicker = "1 · PRIVATE SYNC", title = "Cloudflare Access & D1 Sync")
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Site: $siteUrl  ·  Token: ${if (cfConfigured) "Configured (Encrypted in Keystore)" else "Not configured yet"}  ·  Status: ${syncState.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (syncState == SyncState.SYNCED) CineColors.SuccessGreen else CineColors.AmberBright,
                )
                if (!healthStatus.isNullOrBlank() || !syncMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = healthStatus ?: syncMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = CineColors.Muted,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CineActionButton(
                        label = if (pairingUrl != null) "Stop QR Pairing" else "Pair from Phone (QR Code)",
                        icon = Icons.Default.QrCode2,
                        primary = !cfConfigured,
                        accent = cfConfigured,
                        onClick = {
                            if (pairingUrl != null) {
                                pairingServer?.stop()
                                pairingServer = null
                                pairingUrl = null
                            } else {
                                startPhonePairing()
                            }
                        },
                    )
                    CineActionButton(
                        label = "Test & Sync Now",
                        icon = Icons.Default.CloudDone,
                        onClick = {
                            scope.launch {
                                val health = repo.api.checkHealth()
                                health.onSuccess { h ->
                                    healthStatus = "✓ /api/health OK · auth=${h.authMode} · DB=${h.db} (${h.rows} choices)"
                                    repo.syncAll(forceCore = true)
                                    onRefreshChannel()
                                    onToast("Synced with Cloudflare D1!")
                                }.onFailure { err ->
                                    healthStatus = "✗ ${err.message}"
                                    onToast(err.message ?: "Health check failed")
                                }
                            }
                        },
                    )
                    CineActionButton(
                        label = "Trigger CI Rebuild",
                        icon = Icons.Default.Refresh,
                        onClick = {
                            scope.launch {
                                repo.api.triggerRebuildSync()
                                    .onSuccess { onToast(it) }
                                    .onFailure { onToast(it.message ?: "Rebuild trigger failed") }
                            }
                        },
                    )
                }

                if (pairingUrl != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CineColors.OledBlack)
                            .border(1.dp, CineColors.Amber, RoundedCornerShape(8.dp))
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QrCodeImage(content = pairingUrl!!, sizeDp = 156.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "SCAN WITH YOUR PHONE (SAME WI-FI / LAN)",
                                style = MaterialTheme.typography.labelMedium,
                                color = CineColors.Amber,
                            )
                            Text(
                                text = pairingUrl!!,
                                style = MaterialTheme.typography.titleMedium,
                                color = CineColors.Ivory,
                            )
                            Text(
                                text = "TV PIN: ${pairingPin.orEmpty()}  ·  Paste your Cloudflare Access Service Token Client ID & Secret from your phone.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = CineColors.Muted,
                            )
                        }
                    }
                }
            }
        }

        // 2. PLEX MEDIA SERVER 4-CHAR LINK + INSTALLED APPS
        item(key = "setup-plex") {
            SetupCard {
                SectionHeader(kicker = "2 · DIRECT PLAYBACK", title = "Stremio & Plex Media Server")
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Stremio App: ${if (stremioInstalled) "Installed ✓" else "Not found"}   ·   " +
                        "Plex App: ${if (plexInstalled) "Installed ✓" else "Not found"}   ·   " +
                        "Plex Server: ${if (plexConnected) plexServerName.ifBlank { "Linked ✓" } else "Not linked"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = CineColors.Ivory,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CineActionButton(
                        label = if (plexConnected) "Re-link Plex Server" else "Link Plex Server (4-Char Code)",
                        icon = Icons.Default.Link,
                        primary = !plexConnected,
                        onClick = { startPlexLink() },
                    )
                    if (plexConnected) {
                        CineActionButton(
                            label = "Disconnect Plex",
                            onClick = {
                                repo.plex.disconnect()
                                repo.clearPlexCache()
                                plexConnected = false
                                plexServerName = ""
                                onToast("Plex disconnected.")
                            },
                        )
                    }
                    CineActionButton(
                        label = "Primary: ${primaryPlayer.label}",
                        onClick = {
                            val vals = PrimaryPlayer.entries
                            primaryPlayer = vals[(vals.indexOf(primaryPlayer) + 1) % vals.size]
                            secrets.primaryPlayer = primaryPlayer
                            onToast("Default launcher: ${primaryPlayer.label}")
                        },
                    )
                    CineActionButton(
                        label = "Plex Link: ${plexStyle.label}",
                        onClick = {
                            val vals = PlexLinkStyle.entries
                            plexStyle = vals[(vals.indexOf(plexStyle) + 1) % vals.size]
                            secrets.plexLinkStyle = plexStyle
                            onToast("Plex deep-link mode: ${plexStyle.label}")
                        },
                    )
                }

                plexPin?.let { pin ->
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CineColors.OledBlack)
                            .border(1.dp, CineColors.PlexGold, RoundedCornerShape(8.dp))
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QrCodeImage(content = pin.linkUrl, sizeDp = 140.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "GO TO PLEX.TV/LINK ON YOUR PHONE AND ENTER:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CineColors.PlexGold,
                            )
                            Text(
                                text = pin.code.toCharArray().joinToString("  "),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 44.sp,
                                letterSpacing = 4.sp,
                                color = CineColors.Ivory,
                            )
                            Text(
                                text = "Waiting for Plex authorization… Shield will auto-discover your local LAN server.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = CineColors.Muted,
                            )
                        }
                    }
                }
            }
        }

        // 3. PERSISTENT SHIELD PROMPTING (HOME CHANNEL, OLED SCREENSAVER, EVENING REMINDER)
        item(key = "setup-prompting") {
            SetupCard {
                SectionHeader(kicker = "3 · PERSISTENT PROMPTS", title = "Shield Home Screen, OLED Screensaver & Daily Check-In")
                Spacer(Modifier.height(10.dp))
                val timeLabel = "%02d:%02d".format(reminderHour, reminderMinute)
                Text(
                    text = "Evening Check-In: ${if (reminderEnabled) "Daily at $timeLabel (silent if already logged today)" else "Off"}   ·   " +
                        "Home Card Click: ${if (directLaunchChannel) "Jump straight to Stremio/Plex" else "Open film in Cineprompt"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = CineColors.Ivory,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CineActionButton(
                        label = "Publish Shield Home Channel",
                        icon = Icons.Default.Tv,
                        accent = true,
                        onClick = {
                            onRefreshChannel()
                            onToast("Updated Shield Home Screen channel & Watch Next row!")
                        },
                    )
                    CineActionButton(
                        label = "Home Tap: ${if (directLaunchChannel) "Direct Play" else "Open App"}",
                        onClick = {
                            directLaunchChannel = !directLaunchChannel
                            secrets.homeChannelDirectLaunch = directLaunchChannel
                            onRefreshChannel()
                            onToast("Home Screen cards now ${if (directLaunchChannel) "launch Stremio/Plex directly" else "open Cineprompt"}.")
                        },
                    )
                    CineActionButton(
                        label = "Preview OLED Screensaver",
                        icon = Icons.Default.Wallpaper,
                        onClick = onPreviewScreensaver,
                    )
                    CineActionButton(
                        label = "Shield Screensaver Settings",
                        onClick = {
                            if (!MediaLauncher.openAndroidTvScreensaverSettings(context)) {
                                onToast("Open Shield Settings → Device Preferences → Screen saver → Cineprompt Ambient")
                            }
                        },
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CineActionButton(
                        label = if (reminderEnabled) "Evening Prompt: ON ($timeLabel)" else "Evening Prompt: OFF",
                        icon = Icons.Default.NotificationsActive,
                        onClick = {
                            reminderEnabled = !reminderEnabled
                            secrets.eveningReminderEnabled = reminderEnabled
                            onRescheduleReminder()
                            onToast(if (reminderEnabled) "Evening TV prompt enabled for $timeLabel" else "Evening TV prompt paused")
                        },
                    )
                    CineActionButton(
                        label = "Change Time ($timeLabel)",
                        onClick = {
                            val slots = listOf(18 to 30, 19 to 0, 19 to 30, 20 to 0, 20 to 30, 21 to 0, 21 to 30)
                            val idx = slots.indexOfFirst { it.first == reminderHour && it.second == reminderMinute }
                            val next = slots[(idx + 1) % slots.size]
                            reminderHour = next.first
                            reminderMinute = next.second
                            secrets.eveningReminderHour = next.first
                            secrets.eveningReminderMinute = next.second
                            onRescheduleReminder()
                            onToast("Evening TV prompt set to %02d:%02d".format(next.first, next.second))
                        },
                    )
                    CineActionButton(
                        label = "Test Evening Prompt Now",
                        onClick = onSendTestPrompt,
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CineColors.SurfaceDark)
            .border(1.dp, CineColors.BorderSubtle, RoundedCornerShape(12.dp))
            .padding(24.dp),
    ) {
        content()
    }
}
