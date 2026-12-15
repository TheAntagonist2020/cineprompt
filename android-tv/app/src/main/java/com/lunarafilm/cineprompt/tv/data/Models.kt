package com.lunarafilm.cineprompt.tv.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Decodes either a JSON string ("1974"), JSON number (1974), or null into a String.
 * Needed because `data.json` emits `year` as string in queue films and int in recent watches.
 */
object FlexibleStringSerializer : KSerializer<String> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleString", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: String) {
        encoder.encodeString(value)
    }

    override fun deserialize(decoder: Decoder): String {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        val element = jsonDecoder.decodeJsonElement()
        return when (element) {
            is JsonNull -> ""
            is JsonPrimitive -> element.content
            else -> element.toString()
        }
    }
}

@Serializable
data class CorePayload(
    val user: UserInfo? = null,
    @SerialName("generated_at") val generatedAt: String = "",
    val stats: StatsInfo = StatsInfo(),
    val queue: List<QueueFilm> = emptyList(),
    @SerialName("recent_watches") val recentWatches: List<RecentWatch> = emptyList(),
    @SerialName("by_month") val byMonth: Map<String, Int> = emptyMap(),
    @SerialName("todays_pick") val todaysPick: QueueFilm? = null,
    val slates: List<Slate> = emptyList(),
    @SerialName("background_pool") val backgroundPool: List<QueueFilm> = emptyList(),
    @SerialName("focus_pool_extra") val focusPoolExtra: List<QueueFilm> = emptyList(),
    @SerialName("moods_meta") val moodsMeta: List<MoodMeta> = emptyList(),
    @SerialName("mood_picks") val moodPicks: Map<String, List<QueueFilm>> = emptyMap(),
    @SerialName("deep_cuts") val deepCuts: List<QueueFilm> = emptyList(),
    val wildcard: QueueFilm? = null,
    val shortlist: List<QueueFilm> = emptyList(),
    val unlogged: List<UnloggedWatch> = emptyList(),
    val taste: TasteInfo? = null,
    @SerialName("diary_dates") val diaryDates: List<String> = emptyList(),
    @SerialName("poster_index") val posterIndex: Map<String, String> = emptyMap(),
    @SerialName("director_targets") val directorTargets: Map<String, DirectorTarget> = emptyMap(),
)

@Serializable
data class UserInfo(
    val name: String = "",
    val letterboxd: String = "",
    val trakt: String = "",
    val site: String = "",
)

@Serializable
data class StatsInfo(
    @SerialName("total_watched") val totalWatched: Int = 0,
    @SerialName("total_minutes") val totalMinutes: Int = 0,
    @SerialName("total_rated") val totalRated: Int = 0,
    @SerialName("this_week") val thisWeek: Int = 0,
)

@Serializable
data class QueueFilm(
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    val title: String = "",
    @SerialName("original_title") val originalTitle: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String = "",
    val overview: String = "",
    val tagline: String = "",
    val runtime: Int = 0,
    val genres: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val poster: String? = null,
    val backdrop: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("original_language") val originalLanguage: String = "",
    val score: Double = 0.0,
    val reasons: List<String> = emptyList(),
    val moods: List<String> = emptyList(),
    val kind: String? = null,
    @SerialName("letterboxd_rating") val letterboxdRating: Double? = null,
    @SerialName("diary_rating") val diaryRating: Double? = null,
    @SerialName("last_watched") val lastWatched: String? = null,
    @SerialName("user_review") val userReview: UserReview? = null,
    @SerialName("pair_with") val pairWith: PairWith? = null,
) {
    fun posterUrl(size: String = "w500"): String? {
        val p = poster ?: return null
        if (p.startsWith("http://") || p.startsWith("https://")) return p
        if (p.startsWith("/")) return "https://image.tmdb.org/t/p/$size$p"
        return null
    }

    fun backdropUrl(size: String = "w1280"): String? {
        val b = backdrop ?: poster ?: return null
        if (b.startsWith("http://") || b.startsWith("https://")) return b
        if (b.startsWith("/")) return "https://image.tmdb.org/t/p/$size$b"
        return null
    }

    fun formattedRuntime(): String? {
        if (runtime <= 0) return null
        val h = runtime / 60
        val m = runtime % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun toSnapshot(): FilmSnapshot = FilmSnapshot(
        title = title,
        year = year.ifBlank { null },
        poster = poster,
        imdbId = imdbId,
        directors = directors.takeIf { it.isNotEmpty() },
        runtime = runtime.takeIf { it > 0 },
        reasons = reasons.take(4).takeIf { it.isNotEmpty() },
    )
}

@Serializable
data class UserReview(
    val snippet: String = "",
    val rating: Double = 0.0,
    val uri: String = "",
)

@Serializable
data class PairWith(
    @SerialName("with_tmdb_id") val withTmdbId: Int = 0,
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String = "",
    val poster: String? = null,
    val directors: List<String> = emptyList(),
    val reason: String = "",
    val source: String = "",
)

@Serializable
data class Slate(
    val date: String = "",
    val weekday: String = "",
    val focus: List<QueueFilm> = emptyList(),
    val background: List<QueueFilm> = emptyList(),
)

@Serializable
data class MoodMeta(
    val id: String = "",
    val label: String = "",
    val group: String = "",
    val blurb: String = "",
)

@Serializable
data class RecentWatch(
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String = "",
    val tmdb: Int = 0,
    @SerialName("last_watched") val lastWatched: String = "",
    val plays: Int = 1,
    val uri: String? = null,
    val poster: String? = null,
    val rating: Double? = null,
)

@Serializable
data class UnloggedWatch(
    val tmdb: Int = 0,
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String = "",
    @SerialName("watched_at") val watchedAt: String = "",
    val poster: String? = null,
    @SerialName("letterboxd_url") val letterboxdUrl: String = "",
    val source: String = "trakt",
)

@Serializable
data class TasteInfo(
    @SerialName("window_days") val windowDays: Int = 540,
    val watches: Int = 0,
    val decades: Map<String, Double> = emptyMap(),
    val genres: Map<String, Double> = emptyMap(),
    val sources: List<String> = emptyList(),
)

@Serializable
data class DirectorTarget(
    val id: Int = 0,
    @SerialName("seen_count") val seenCount: Int = 0,
    @SerialName("unseen_quality_count") val unseenQualityCount: Int = 0,
    @SerialName("next_up") val nextUp: List<DirectorTargetFilm> = emptyList(),
)

@Serializable
data class DirectorTargetFilm(
    @SerialName("tmdb_id") val tmdbId: Int = 0,
    val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String = "",
    val poster: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val overview: String = "",
    val runtime: Int = 0,
)

// -------- D1 /api/state models --------

@Serializable
data class FilmSnapshot(
    val title: String,
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String? = null,
    val poster: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val directors: List<String>? = null,
    val runtime: Int? = null,
    val reasons: List<String>? = null,
)

@Serializable
data class FilmStateEntry(
    val status: String? = null, // "shortlist" | "watched" | "dismissed" | null
    @SerialName("snooze_until") val snoozeUntil: String? = null, // YYYY-MM-DD
    val notes: String? = null,
    val rating: Int? = null,
    @SerialName("updated_at") val updatedAt: Long = 0L,
    val film: FilmSnapshot? = null,
) {
    fun isEmpty(): Boolean = status == null && snoozeUntil == null && notes == null && rating == null
}

@Serializable
data class RemoteStateRow(
    @SerialName("tmdb_id") val tmdbId: Int,
    val status: String? = null,
    @SerialName("snooze_until") val snoozeUntil: String? = null,
    val notes: String? = null,
    val rating: Int? = null,
    @SerialName("updated_at") val updatedAt: Long = 0L,
    val title: String? = null,
    @Serializable(with = FlexibleStringSerializer::class)
    val year: String? = null,
    val poster: String? = null,
    @SerialName("imdb_id") val imdbId: String? = null,
    val directors: List<String>? = null,
    val runtime: Int? = null,
    val reasons: List<String>? = null,
) {
    fun toEntry(): FilmStateEntry = FilmStateEntry(
        status = status,
        snoozeUntil = snoozeUntil,
        notes = notes,
        rating = rating,
        updatedAt = if (updatedAt in 1..99_999_999_999L) updatedAt * 1000L else updatedAt,
        film = title?.takeIf { it.isNotBlank() }?.let {
            FilmSnapshot(
                title = it,
                year = year,
                poster = poster,
                imdbId = imdbId,
                directors = directors,
                runtime = runtime,
                reasons = reasons,
            )
        },
    )
}

@Serializable
data class RemoteStateResponse(
    val films: List<RemoteStateRow> = emptyList(),
)

@Serializable
data class StateWriteBody(
    @SerialName("tmdb_id") val tmdbId: Int,
    val status: String? = null,
    @SerialName("snooze_until") val snoozeUntil: String? = null,
    val notes: String? = null,
    val rating: Int? = null,
    @SerialName("updated_at") val updatedAt: Long,
    val film: FilmSnapshot? = null,
)

@Serializable
data class StaleStateResponse(
    val stale: Boolean = false,
    val film: RemoteStateRow? = null,
)

@Serializable
data class HealthResponse(
    val ok: Boolean = false,
    val email: String? = null,
    val authMode: String? = null,
    val serviceTokenPinned: Boolean = false,
    val db: String = "unknown",
    val rows: Int = 0,
    val sync: String = "missing",
    val talk: String = "missing",
    val error: String? = null,
)

// -------- Plex & App Settings models --------

@Serializable
data class PlexMatch(
    val machineId: String,
    val ratingKey: String,
    val serverName: String = "",
    val matched: Boolean = true,
)

data class PlexServerInfo(
    val name: String,
    val machineId: String,
    val accessToken: String,
    val connections: List<PlexConnectionInfo>,
)

data class PlexConnectionInfo(
    val uri: String,
    val local: Boolean,
    val relay: Boolean,
)

data class PlexPinState(
    val id: Long,
    val code: String,
    val linkUrl: String = "https://plex.tv/link",
)

enum class PrimaryPlayer(val label: String) {
    STREMIO("Stremio Primary"),
    SMART_AUTO("Smart (Plex if in library, else Stremio)"),
    PLEX("Plex Primary"),
}

enum class PlexLinkStyle(val label: String) {
    PLEX_2026("Plex Android TV 2026+ (Direct Library)"),
    LEGACY_PREPLAY("Legacy Plex Preplay"),
    PLEX_WEB("Plex Web Fallback"),
}

enum class UrgencyLevel {
    LOGGED_TODAY,
    FRESH,
    GENTLE,
    ELEVATED,
    URGENT,
}

data class AccountabilityStatus(
    val quietDays: Int?,
    val lastLoggedDate: String?,
    val loggedToday: Boolean,
    val streakDays: Int,
    val headline: String,
    val subline: String,
    val urgency: UrgencyLevel,
)

enum class SyncState {
    CHECKING,
    SYNCED,
    AUTH_NEEDED,
    OFFLINE,
}
