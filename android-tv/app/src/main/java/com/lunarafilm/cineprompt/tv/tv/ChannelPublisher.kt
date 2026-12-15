package com.lunarafilm.cineprompt.tv.tv

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.tvprovider.media.tv.Channel
import androidx.tvprovider.media.tv.ChannelLogoUtils
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.lunarafilm.cineprompt.tv.R
import com.lunarafilm.cineprompt.tv.data.CorePayload
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.data.SecretStore

/**
 * Publishes Cineprompt's persistent rows directly onto the NVIDIA Shield Pro Home Screen:
 *  1. Dedicated preview channel **"Cineprompt — Tonight"** (Shortlist + Tonight's Pick + Focus + Wildcard + Queue).
 *  2. Android TV's top **"Play Next" (`WatchNextProgram`)** row holding Tonight's single decisive pick + quiet-day note.
 *
 * Clicking any card on the Shield Home Screen opens `cineprompt://film/{tmdbId}` (which either
 * opens the film ready to play, or fires Stremio/Plex immediately if Direct Launch is enabled).
 */
@SuppressLint("RestrictedApi")
class ChannelPublisher(
    private val context: Context,
    private val secrets: SecretStore,
) {
    fun publish(core: CorePayload, stateMap: Map<Int, FilmStateEntry>) {
        val selection = FilmEngine.selectTonight(core, stateMap)
        val accountability = FilmEngine.computeAccountability(core, stateMap)
        val direct = secrets.homeChannelDirectLaunch

        val films = buildList {
            selection.tonight?.let(::add)
            addAll(selection.shortlist)
            addAll(selection.focus)
            selection.wildcard?.let(::add)
            addAll(core.queue.filter { !FilmEngine.isHidden(stateMap[it.tmdbId]) })
        }.distinctBy { it.tmdbId }.take(14)

        if (films.isEmpty()) return

        runCatching {
            val channelId = ensureChannel()
            if (channelId > 0L) {
                replaceChannelPrograms(channelId, films, accountability.headline, direct)
            }
        }

        selection.tonight?.let { tonight ->
            runCatching {
                replaceWatchNext(tonight, accountability.headline, direct)
            }
        }
    }

    private fun ensureChannel(): Long {
        val resolver = context.contentResolver
        val existingId = secrets.tvChannelId
        if (existingId > 0L) {
            val uri = TvContractCompat.buildChannelUri(existingId)
            val exists = runCatching {
                resolver.query(uri, arrayOf(TvContractCompat.Channels._ID), null, null, null)?.use { it.moveToFirst() } == true
            }.getOrDefault(false)
            if (exists) return existingId
        }

        val channel = Channel.Builder()
            .setType(TvContractCompat.Channels.TYPE_PREVIEW)
            .setDisplayName(context.getString(R.string.channel_name))
            .setDescription(context.getString(R.string.channel_description))
            .setAppLinkIntentUri(Uri.parse("cineprompt://tonight"))
            .setInternalProviderId(CHANNEL_INTERNAL_ID)
            .build()

        val uri = resolver.insert(TvContractCompat.Channels.CONTENT_URI, channel.toContentValues())
            ?: return -1L
        val id = ContentUris.parseId(uri)
        secrets.tvChannelId = id

        runCatching {
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.ic_channel_logo)
            if (logo != null) {
                ChannelLogoUtils.storeChannelLogo(context, id, logo)
            }
        }
        runCatching {
            TvContractCompat.requestChannelBrowsable(context, id)
        }
        return id
    }

    private fun replaceChannelPrograms(
        channelId: Long,
        films: List<QueueFilm>,
        accountabilityHeadline: String,
        directLaunch: Boolean,
    ) {
        val resolver = context.contentResolver
        resolver.delete(
            TvContractCompat.PreviewPrograms.CONTENT_URI,
            "${TvContractCompat.PreviewPrograms.COLUMN_CHANNEL_ID}=?",
            arrayOf(channelId.toString()),
        )

        films.forEachIndexed { idx, film ->
            val posterUri = film.posterUrl("w500")?.let(Uri::parse)
            val intentUri = Uri.parse(
                "cineprompt://film/${film.tmdbId}" + if (directLaunch) "?direct=1" else ""
            )
            val reason = film.reasons.firstOrNull().orEmpty()
            val desc = buildString {
                if (idx == 0) {
                    append(accountabilityHeadline)
                    if (reason.isNotBlank()) append(" · ").append(reason)
                } else {
                    append(reason.ifBlank { film.overview.take(140) })
                }
            }
            val meta = listOfNotNull(
                film.year.takeIf { it.isNotBlank() },
                film.directors.firstOrNull(),
                film.formattedRuntime(),
            ).joinToString(" · ")

            val builder = PreviewProgram.Builder()
                .setChannelId(channelId)
                .setType(TvContractCompat.PreviewPrograms.TYPE_MOVIE)
                .setTitle(if (idx == 0) "Tonight: ${film.title}" else film.title)
                .setDescription(desc.ifBlank { meta })
                .setIntentUri(intentUri)
                .setInternalProviderId("tmdb:${film.tmdbId}")
                .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3)
                .setWeight(films.size - idx)

            if (posterUri != null) builder.setPosterArtUri(posterUri)
            if (film.year.isNotBlank()) builder.setReleaseDate(film.year)
            if (film.runtime > 0) builder.setDurationMillis(film.runtime * 60_000)
            if (film.genres.isNotEmpty()) builder.setGenre(film.genres.first())
            if (film.voteAverage > 0.0) {
                builder.setReviewRatingStyle(TvContractCompat.PreviewPrograms.REVIEW_RATING_STYLE_STARS)
                builder.setReviewRating("%.1f".format(film.voteAverage / 2.0))
            }

            resolver.insert(TvContractCompat.PreviewPrograms.CONTENT_URI, builder.build().toContentValues())
        }
    }

    private fun replaceWatchNext(
        tonight: QueueFilm,
        accountabilityHeadline: String,
        directLaunch: Boolean,
    ) {
        val resolver = context.contentResolver
        // Remove previous Cineprompt Watch Next entries so only tonight's active pick leads
        resolver.delete(
            TvContractCompat.WatchNextPrograms.CONTENT_URI,
            "${TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID} LIKE ?",
            arrayOf("cineprompt:%"),
        )

        val backdropOrPoster = (tonight.backdropUrl("w780") ?: tonight.posterUrl("w500"))?.let(Uri::parse)
        val intentUri = Uri.parse(
            "cineprompt://film/${tonight.tmdbId}" + if (directLaunch) "?direct=1" else ""
        )
        val desc = listOfNotNull(
            accountabilityHeadline,
            tonight.directors.firstOrNull(),
            tonight.formattedRuntime(),
            tonight.reasons.firstOrNull(),
        ).joinToString(" · ")

        val builder = WatchNextProgram.Builder()
            .setType(TvContractCompat.WatchNextPrograms.TYPE_MOVIE)
            .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT)
            .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
            .setTitle("Tonight: ${tonight.title}")
            .setDescription(desc)
            .setIntentUri(intentUri)
            .setInternalProviderId("cineprompt:${tonight.tmdbId}")
            .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_16_9)

        if (backdropOrPoster != null) builder.setPosterArtUri(backdropOrPoster)
        if (tonight.runtime > 0) builder.setDurationMillis(tonight.runtime * 60_000)
        if (tonight.year.isNotBlank()) builder.setReleaseDate(tonight.year)

        resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, builder.build().toContentValues())
    }

    companion object {
        private const val CHANNEL_INTERNAL_ID = "cineprompt_tonight_channel_v1"
    }
}
