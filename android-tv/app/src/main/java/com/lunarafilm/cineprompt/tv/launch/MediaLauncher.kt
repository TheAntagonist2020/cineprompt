package com.lunarafilm.cineprompt.tv.launch

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.lunarafilm.cineprompt.tv.data.PlexLinkStyle
import com.lunarafilm.cineprompt.tv.data.PlexMatch
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import java.net.URLEncoder

data class LaunchOutcome(
    val launched: Boolean,
    val message: String,
)

/**
 * Native Android TV Intent launcher for Stremio (`com.stremio.one`) and Plex (`com.plexapp.android`)
 * on NVIDIA Shield Pro.
 */
object MediaLauncher {

    const val STREMIO_PACKAGE = "com.stremio.one"
    const val PLEX_PACKAGE = "com.plexapp.android"
    private val IMDB_REGEX = Regex("^tt\\d{5,}$")

    fun isValidImdbId(imdbId: String?): Boolean = !imdbId.isNullOrBlank() && IMDB_REGEX.matches(imdbId.trim())

    fun stremioMovieUri(imdbId: String): String = "stremio:///detail/movie/${imdbId.trim()}"

    fun stremioAltUri(imdbId: String): String = "stremio://detail/movie/${imdbId.trim()}/${imdbId.trim()}"

    fun stremioSearchUri(title: String): String =
        "stremio:///search?search=${URLEncoder.encode(title.trim(), "UTF-8")}"

    fun stremioWebUri(imdbId: String): String =
        "https://web.stremio.com/#/detail/movie/${imdbId.trim()}/${imdbId.trim()}"

    /**
     * Verified 2026 Plex Android / Android TV deep link format into personal library item details:
     * `plex://libraries/<SERVER_ID>/unmatched/%2Flibrary%2Fmetadata%2F<RATING_KEY>`
     */
    fun plexDirectLibraryUri(machineId: String, ratingKey: String): String {
        val encodedKey = URLEncoder.encode("/library/metadata/$ratingKey", "UTF-8")
        return "plex://libraries/$machineId/unmatched/$encodedKey"
    }

    /** Older Plex Android TV deep-link format fallback for legacy Shield Plex builds. */
    fun plexLegacyPreplayUri(machineId: String, ratingKey: String): String {
        val encodedKey = URLEncoder.encode("/library/metadata/$ratingKey", "UTF-8")
        return "plex://preplay/?metadataKey=$encodedKey&server=$machineId"
    }

    fun plexWebItemUri(machineId: String, ratingKey: String): String {
        val encodedKey = URLEncoder.encode("/library/metadata/$ratingKey", "UTF-8")
        return "https://app.plex.tv/desktop/#!/server/$machineId/details?key=$encodedKey"
    }

    fun plexWebSearchUri(title: String): String =
        "https://app.plex.tv/desktop/#!/search?query=${URLEncoder.encode(title.trim(), "UTF-8")}"

    fun isAppInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }

    fun launchInStremio(context: Context, film: QueueFilm): LaunchOutcome {
        val imdb = film.imdbId?.trim()?.takeIf { isValidImdbId(it) }
        val candidates = buildList {
            if (imdb != null) {
                add(Intent(Intent.ACTION_VIEW, Uri.parse(stremioMovieUri(imdb))).setPackage(STREMIO_PACKAGE))
                add(Intent(Intent.ACTION_VIEW, Uri.parse(stremioAltUri(imdb))).setPackage(STREMIO_PACKAGE))
                add(Intent(Intent.ACTION_VIEW, Uri.parse(stremioMovieUri(imdb))))
            } else {
                add(Intent(Intent.ACTION_VIEW, Uri.parse(stremioSearchUri(film.title))).setPackage(STREMIO_PACKAGE))
            }
            context.packageManager.getLeanbackLaunchIntentForPackage(STREMIO_PACKAGE)?.let(::add)
            context.packageManager.getLaunchIntentForPackage(STREMIO_PACKAGE)?.let(::add)
            if (imdb != null) {
                add(Intent(Intent.ACTION_VIEW, Uri.parse(stremioWebUri(imdb))))
            }
        }

        for ((idx, intent) in candidates.withIndex()) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved != null) {
                val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
                if (ok) {
                    val msg = when {
                        imdb != null && idx <= 2 -> "Opening ${film.title} in Stremio…"
                        idx == candidates.lastIndex && imdb != null -> "Stremio app not found — opened Stremio Web."
                        else -> "Opened Stremio — search for ${film.title}."
                    }
                    return LaunchOutcome(true, msg)
                }
            }
        }

        return LaunchOutcome(
            launched = false,
            message = "Stremio isn't installed on this Shield yet. Install Stremio from Google Play.",
        )
    }

    fun launchInPlex(
        context: Context,
        film: QueueFilm,
        match: PlexMatch?,
        style: PlexLinkStyle = PlexLinkStyle.PLEX_2026,
    ): LaunchOutcome {
        val candidates = buildList {
            if (match != null && match.matched) {
                val primaryUri = when (style) {
                    PlexLinkStyle.PLEX_2026 -> plexDirectLibraryUri(match.machineId, match.ratingKey)
                    PlexLinkStyle.LEGACY_PREPLAY -> plexLegacyPreplayUri(match.machineId, match.ratingKey)
                    PlexLinkStyle.PLEX_WEB -> plexWebItemUri(match.machineId, match.ratingKey)
                }
                if (style != PlexLinkStyle.PLEX_WEB) {
                    add(Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri)).setPackage(PLEX_PACKAGE))
                    // Cross-fallback between 2026+ and legacy preplay
                    val altUri = if (style == PlexLinkStyle.PLEX_2026) {
                        plexLegacyPreplayUri(match.machineId, match.ratingKey)
                    } else {
                        plexDirectLibraryUri(match.machineId, match.ratingKey)
                    }
                    add(Intent(Intent.ACTION_VIEW, Uri.parse(altUri)).setPackage(PLEX_PACKAGE))
                } else {
                    add(Intent(Intent.ACTION_VIEW, Uri.parse(primaryUri)))
                }
            }

            // If not matched on server (or Plex app didn't resolve the deep link), try Plex TV search / launch
            add(
                Intent(Intent.ACTION_SEARCH).apply {
                    setPackage(PLEX_PACKAGE)
                    putExtra("query", film.title)
                }
            )
            context.packageManager.getLeanbackLaunchIntentForPackage(PLEX_PACKAGE)?.let(::add)
            context.packageManager.getLaunchIntentForPackage(PLEX_PACKAGE)?.let(::add)
            val webFallback = if (match != null && match.matched) {
                plexWebItemUri(match.machineId, match.ratingKey)
            } else {
                plexWebSearchUri(film.title)
            }
            add(Intent(Intent.ACTION_VIEW, Uri.parse(webFallback)))
        }

        for ((idx, intent) in candidates.withIndex()) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val canHandle = intent.resolveActivity(context.packageManager) != null ||
                (intent.component != null)
            if (canHandle) {
                val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
                if (ok) {
                    val msg = when {
                        match?.matched == true && idx == 0 ->
                            "Opening ${film.title} on Plex (${match.serverName.ifBlank { "Your Server" }})…"
                        match?.matched == true ->
                            "Launched Plex for ${film.title}."
                        else ->
                            "Opened Plex — search for “${film.title}” (link Plex in Setup for direct library links)."
                    }
                    return LaunchOutcome(true, msg)
                }
            }
        }

        return LaunchOutcome(
            launched = false,
            message = "Plex isn't installed on this Shield yet. Install Plex from Google Play.",
        )
    }

    fun openAndroidTvScreensaverSettings(context: Context): Boolean {
        val intents = listOf(
            Intent("android.settings.DREAM_SETTINGS"),
            Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS),
            Intent(android.provider.Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                return runCatching { context.startActivity(intent); true }.getOrDefault(false)
            }
        }
        return false
    }
}
