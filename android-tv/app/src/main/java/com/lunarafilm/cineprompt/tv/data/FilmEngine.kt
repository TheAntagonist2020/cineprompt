package com.lunarafilm.cineprompt.tv.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

data class TonightSelection(
    val tonight: QueueFilm?,
    val tonightSource: String, // "shortlist" | "slate" | "queue"
    val nextUp: QueueFilm?,
    val focus: List<QueueFilm>,
    val background: List<QueueFilm>,
    val wildcard: QueueFilm?,
    val slateLabel: String,
    val shortlist: List<QueueFilm>,
)

data class InterestHit(
    val film: QueueFilm,
    val line: String,
)

enum class NocturneEnergy(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
}

enum class NocturneWindow(val label: String) {
    DAY("Before Sundown"),
    NIGHT("Dead of Night"),
}

/**
 * Pure Kotlin film recommendation, accountability, interest-prompt, and Nocturne engine.
 * Mirrors `datagen/nudge.py`, `client/src/pages/today.tsx`, `client/src/lib/interest.ts`,
 * and `client/src/lib/nocturne.ts` so phone, web, and NVIDIA Shield TV always agree.
 */
object FilmEngine {

    private val ISO_FMT = DateTimeFormatter.ISO_LOCAL_DATE
    private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("MMM d")

    fun todayIso(today: LocalDate = LocalDate.now()): String = today.format(ISO_FMT)
    fun tomorrowIso(today: LocalDate = LocalDate.now()): String = today.plusDays(1).format(ISO_FMT)

    fun isHidden(entry: FilmStateEntry?, today: LocalDate = LocalDate.now()): Boolean {
        if (entry == null) return false
        if (entry.status == "dismissed" || entry.status == "watched") return true
        val snooze = entry.snoozeUntil
        if (!snooze.isNullOrBlank() && snooze > todayIso(today)) return true
        return false
    }

    /**
     * Exact accountability & escalation ladder matching `datagen/nudge.py`:
     * counts consecutive diary days & quiet days since last logged Letterboxd film.
     */
    fun computeAccountability(
        core: CorePayload,
        stateMap: Map<Int, FilmStateEntry> = emptyMap(),
        today: LocalDate = LocalDate.now(),
    ): AccountabilityStatus {
        val rawDates = buildSet {
            core.diaryDates.forEach { parseDate(it)?.let(::add) }
            if (isEmpty()) {
                core.recentWatches.forEach { parseDate(it.lastWatched)?.let(::add) }
            }
            // If user just tapped "Watched" in-app today, honor it immediately!
            val todayMillisStart = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (stateMap.values.any { it.status == "watched" && it.updatedAt >= todayMillisStart }) {
                add(today)
            }
        }.filter { !it.isAfter(today) }.toSet()

        if (rawDates.isEmpty()) {
            return AccountabilityStatus(
                quietDays = null,
                lastLoggedDate = null,
                loggedToday = false,
                streakDays = 0,
                headline = "Start the reel tonight",
                subline = "No recent diary entries loaded yet — press play on tonight's pick.",
                urgency = UrgencyLevel.GENTLE,
            )
        }

        val latest = rawDates.max()
        val quiet = ChronoUnit.DAYS.between(latest, today).toInt()
        val loggedToday = quiet == 0
        var streak = 0
        var cursor = if (loggedToday) today else today.minusDays(1)
        while (cursor in rawDates) {
            streak += 1
            cursor = cursor.minusDays(1)
        }
        val latestStr = latest.format(SHORT_DATE_FMT)

        val (headline, subline, urgency) = when {
            quiet == 0 -> Triple(
                if (streak >= 2) "Logged today · $streak-day streak" else "Film logged today",
                "Keep the momentum going if you're up for a double feature.",
                UrgencyLevel.LOGGED_TODAY,
            )
            quiet <= 2 -> Triple(
                if (streak >= 2) "$streak-day streak · keep it alive tonight" else "Tonight's screening",
                "Last logged $latestStr. One decision, zero scrolling.",
                UrgencyLevel.FRESH,
            )
            quiet <= 6 -> Triple(
                "$quiet days since your last film",
                "Last logged $latestStr. Put one of these on the OLED tonight.",
                UrgencyLevel.GENTLE,
            )
            quiet <= 13 -> Triple(
                "A week without a film ($quiet days)",
                "Last logged $latestStr. Pick one, press Play in Stremio or Plex.",
                UrgencyLevel.ELEVATED,
            )
            else -> Triple(
                "$quiet days quiet. Put a movie on.",
                "Nothing logged since $latestStr. Tonight is the night to break the spell.",
                UrgencyLevel.URGENT,
            )
        }

        return AccountabilityStatus(
            quietDays = quiet,
            lastLoggedDate = latestStr,
            loggedToday = loggedToday,
            streakDays = streak,
            headline = headline,
            subline = subline,
            urgency = urgency,
        )
    }

    fun buildFilmIndex(core: CorePayload): Map<Int, QueueFilm> {
        val map = LinkedHashMap<Int, QueueFilm>()
        fun add(f: QueueFilm?) {
            if (f != null && f.tmdbId > 0 && f.title.isNotBlank() && !map.containsKey(f.tmdbId)) {
                map[f.tmdbId] = f
            }
        }
        core.shortlist.forEach(::add)
        add(core.todaysPick)
        core.slates.forEach { s ->
            s.focus.forEach(::add)
            s.background.forEach(::add)
        }
        core.queue.forEach(::add)
        core.focusPoolExtra.forEach(::add)
        core.deepCuts.forEach(::add)
        add(core.wildcard)
        core.backgroundPool.forEach(::add)
        core.moodPicks.values.flatten().forEach(::add)
        return map
    }

    fun filmFromSnapshot(tmdbId: Int, snap: FilmSnapshot): QueueFilm = QueueFilm(
        tmdbId = tmdbId,
        title = snap.title,
        year = snap.year.orEmpty(),
        poster = snap.poster,
        imdbId = snap.imdbId,
        directors = snap.directors.orEmpty(),
        runtime = snap.runtime ?: 0,
        reasons = snap.reasons.orEmpty(),
    )

    fun selectTonight(
        core: CorePayload,
        stateMap: Map<Int, FilmStateEntry>,
        today: LocalDate = LocalDate.now(),
        shuffleSeed: Int = 0,
    ): TonightSelection {
        val iso = todayIso(today)
        val slate = core.slates.firstOrNull { it.date == iso } ?: core.slates.firstOrNull()
        val index = buildFilmIndex(core)
        val hiddenFn: (Int) -> Boolean = { id -> isHidden(stateMap[id], today) }

        // Local + server shortlist (newest first)
        val shortlistedIds = LinkedHashSet<Int>()
        val shortlistFilms = mutableListOf<QueueFilm>()
        stateMap.entries
            .filter { it.value.status == "shortlist" }
            .sortedByDescending { it.value.updatedAt }
            .forEach { (id, st) ->
                if (!hiddenFn(id) && shortlistedIds.add(id)) {
                    val f = index[id] ?: st.film?.let { filmFromSnapshot(id, it) }
                    if (f != null) shortlistFilms.add(f)
                }
            }
        core.shortlist.forEach { f ->
            if (!hiddenFn(f.tmdbId) && shortlistedIds.add(f.tmdbId)) {
                shortlistFilms.add(f)
            }
        }

        // Base focus & background from today's slate (or seeded re-roll)
        val baseFocus = slate?.focus?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(core.todaysPick)
        val baseBg = slate?.background.orEmpty()

        val rawFocus = if (shuffleSeed > 0) {
            seededPick(baseFocus + core.focusPoolExtra + core.queue, shuffleSeed, 6)
        } else {
            baseFocus
        }
        val rawBg = if (shuffleSeed > 0) {
            seededPick(baseBg + core.backgroundPool, shuffleSeed * 7 + 3, 6)
        } else {
            baseBg + core.backgroundPool
        }

        val used = HashSet<Int>()
        val focus = mutableListOf<QueueFilm>()
        for (f in rawFocus) {
            if (!hiddenFn(f.tmdbId) && used.add(f.tmdbId)) focus.add(f)
        }
        // Backfill focus up to 6 items from queue (respecting weeknight short option like nudge.py)
        val isWeekend = today.dayOfWeek == DayOfWeek.FRIDAY || today.dayOfWeek == DayOfWeek.SATURDAY
        val queueCandidates = (core.queue + core.focusPoolExtra).filter { !hiddenFn(it.tmdbId) }
        if (!isWeekend && focus.none { it.runtime in 1..100 }) {
            queueCandidates.firstOrNull { it.runtime in 1..100 && used.add(it.tmdbId) }?.let {
                focus.add(it)
            }
        }
        for (f in queueCandidates) {
            if (focus.size >= 6) break
            if (used.add(f.tmdbId)) focus.add(f)
        }

        val tonight: QueueFilm?
        val source: String
        if (shortlistFilms.isNotEmpty() && shuffleSeed == 0) {
            tonight = shortlistFilms.first()
            source = "shortlist"
        } else if (focus.isNotEmpty()) {
            tonight = focus.first()
            source = if (shuffleSeed > 0) "reroll" else "slate"
        } else {
            tonight = queueCandidates.firstOrNull()
            source = "queue"
        }

        val remainingFocus = focus.filter { it.tmdbId != tonight?.tmdbId }.take(5)
        val background = rawBg
            .distinctBy { it.tmdbId }
            .filter { !hiddenFn(it.tmdbId) && it.tmdbId != tonight?.tmdbId }
            .take(6)

        val wildcard = core.wildcard?.takeIf { !hiddenFn(it.tmdbId) && it.tmdbId != tonight?.tmdbId }
            ?: core.deepCuts.firstOrNull { !hiddenFn(it.tmdbId) && it.tmdbId != tonight?.tmdbId }

        val nextUp = when {
            source == "shortlist" && shortlistFilms.size > 1 -> shortlistFilms[1]
            remainingFocus.isNotEmpty() -> remainingFocus.first()
            else -> null
        }

        val slateLabel = buildString {
            append(today.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() })
            append(", ")
            append(today.format(SHORT_DATE_FMT))
        }

        return TonightSelection(
            tonight = tonight,
            tonightSource = source,
            nextUp = nextUp,
            focus = remainingFocus,
            background = background,
            wildcard = wildcard,
            slateLabel = slateLabel,
            shortlist = shortlistFilms,
        )
    }

    /**
     * Port of `client/src/lib/interest.ts` — handles queries like
     * "70s horror", "Japanese crime or slow cinema", "short thriller", "Kurosawa".
     */
    fun matchInterest(
        core: CorePayload,
        rawQuery: String,
        isHidden: (Int) -> Boolean = { false },
        limit: Int = 18,
    ): List<InterestHit> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return emptyList()
        val clauses = query.split(Regex("\\s+or\\s+", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val pool = buildFilmIndex(core).values.filter { !isHidden(it.tmdbId) }
        val best = LinkedHashMap<Int, Triple<QueueFilm, Double, String>>()

        for (clause in clauses) {
            val moodIds = moodsIn(core, clause).filter { !core.moodPicks[it].isNullOrEmpty() }
            val tokens = tokensOf(clause)
            val residual = consumeMoodTokens(tokens, core, moodIds)

            var films: List<QueueFilm> = emptyList()
            if (moodIds.isNotEmpty()) {
                val seeded = moodIds.flatMap { core.moodPicks[it].orEmpty() }
                    .distinctBy { it.tmdbId }
                    .filter { !isHidden(it.tmdbId) }
                films = if (residual.isNotEmpty()) {
                    seeded.filter { film -> residual.all { tokenHits(film, it) } }
                } else {
                    seeded
                }
            }
            if (films.isEmpty() && tokens.isNotEmpty()) {
                films = pool.filter { film -> tokens.all { tokenHits(film, it) } }
            }
            val base = if (moodIds.isNotEmpty() && residual.isEmpty()) 120.0 else 80.0
            for (film in films) {
                val score = base + (film.score / 100.0)
                val line = film.reasons.firstOrNull { it.isNotBlank() } ?: "Fits “$clause”."
                val prev = best[film.tmdbId]
                if (prev == null || score > prev.second) {
                    best[film.tmdbId] = Triple(film, score, line)
                }
            }
        }

        return best.values
            .sortedWith(compareByDescending<Triple<QueueFilm, Double, String>> { it.second }
                .thenByDescending { it.first.score })
            .take(limit)
            .map { InterestHit(it.first, it.third) }
    }

    // ---- Nocturne Engine (port of client/src/lib/nocturne.ts) ----

    val nocturneEssentials: List<QueueFilm> = listOf(
        QueueFilm(30497, "The Texas Chain Saw Massacre", year = "1974", runtime = 83, directors = listOf("Tobe Hooper"), imdbId = "tt0072271", originalLanguage = "en", genres = listOf("Horror"), reasons = listOf("October essential · raw daylight terror")),
        QueueFilm(11906, "Suspiria", year = "1977", runtime = 99, directors = listOf("Dario Argento"), imdbId = "tt0076786", originalLanguage = "it", genres = listOf("Horror"), reasons = listOf("October essential · pure primary-color OLED hypnosis")),
        QueueFilm(16307, "The Wicker Man", year = "1973", runtime = 88, directors = listOf("Robin Hardy"), imdbId = "tt0070917", originalLanguage = "en", genres = listOf("Horror", "Mystery"), reasons = listOf("October essential · folk horror in broad daylight")),
        QueueFilm(460885, "Mandy", year = "2018", runtime = 121, directors = listOf("Panos Cosmatos"), imdbId = "tt6998518", originalLanguage = "en", genres = listOf("Horror", "Thriller"), reasons = listOf("October essential · crimson synth nightmare on OLED")),
        QueueFilm(837, "Videodrome", year = "1983", runtime = 89, directors = listOf("David Cronenberg"), imdbId = "tt0086541", originalLanguage = "en", genres = listOf("Horror", "Science Fiction"), reasons = listOf("October essential · analog media dread")),
        QueueFilm(36095, "Cure", year = "1997", runtime = 111, directors = listOf("Kiyoshi Kurosawa"), imdbId = "tt0123948", originalLanguage = "ja", genres = listOf("Horror", "Mystery", "Thriller"), reasons = listOf("October essential · hypnotic slow-burn dread")),
    )

    private val atmosphericImdb = setOf("tt0076786", "tt6998518")

    fun lockNocturneFilm(
        core: CorePayload,
        dread: Int,
        energy: NocturneEnergy,
        window: NocturneWindow,
        subtitlesOff: Boolean,
        salt: Int,
        isHidden: (Int) -> Boolean = { false },
    ): Pair<QueueFilm, String> {
        val merged = LinkedHashMap<String, QueueFilm>()
        fun add(f: QueueFilm) {
            val k = f.imdbId?.takeIf { it.isNotBlank() } ?: "${f.title.lowercase()}|${f.year}"
            val prev = merged[k]
            if (prev == null) {
                merged[k] = f
            } else {
                merged[k] = prev.copy(
                    poster = f.poster ?: prev.poster,
                    backdrop = f.backdrop ?: prev.backdrop,
                    overview = f.overview.ifBlank { prev.overview },
                    runtime = if (f.runtime > 0) f.runtime else prev.runtime,
                    directors = f.directors.ifEmpty { prev.directors },
                    genres = f.genres.ifEmpty { prev.genres },
                    originalLanguage = f.originalLanguage.ifBlank { prev.originalLanguage },
                )
            }
        }
        nocturneEssentials.forEach(::add)
        buildFilmIndex(core).values.filter { !isHidden(it.tmdbId) }.forEach(::add)

        val all = merged.values.toList()
        val immersion = all.filter { !subtitlesOff || it.originalLanguage.equals("en", true) || it.imdbId in atmosphericImdb }
        val october = immersion.filter { f ->
            f.imdbId in nocturneEssentials.map { it.imdbId } ||
                f.genres.any { g -> g.lowercase() in setOf("horror", "thriller", "mystery") }
        }
        val pool = october.ifEmpty { immersion }.ifEmpty { nocturneEssentials }
        val ranked = pool.sortedByDescending { scoreNocturne(it, dread, energy, window) }
        val chosen = ranked[abs(salt) % ranked.size]
        return chosen to formalistLens(chosen, window, dread)
    }

    private fun scoreNocturne(f: QueueFilm, dread: Int, energy: NocturneEnergy, window: NocturneWindow): Double {
        val genres = f.genres.map { it.lowercase() }.toSet()
        val horror = if ("horror" in genres) 1.0 else 0.0
        val thriller = if ("thriller" in genres) 1.0 else 0.0
        val mystery = if ("mystery" in genres) 1.0 else 0.0
        val atmospheric = f.imdbId in atmosphericImdb
        var score = horror * 4.0 + thriller * 2.0 + mystery * 2.0
        score += (dread / 10.0) * (horror * 6.0 + thriller * 2.0)
        score += ((10 - dread) / 10.0) * (mystery * 4.0 + if ("drama" in genres) 1.0 else 0.0)
        val pace = when {
            f.runtime <= 0 || f.runtime <= 95 -> NocturneEnergy.HIGH
            f.runtime <= 120 -> NocturneEnergy.MEDIUM
            else -> NocturneEnergy.LOW
        }
        if (pace == energy) score += 4.0
        if (window == NocturneWindow.DAY) {
            score += if ((f.runtime.takeIf { it > 0 } ?: 100) <= 100) 3.0 else -1.0
            score += horror
        } else {
            score += if (f.runtime >= 100) 3.0 else 0.0
            if (atmospheric) score += 3.0
            score += mystery * 2.0
        }
        score += (fnvHash(f.imdbId ?: f.title) % 100) / 100.0
        return score
    }

    fun formalistLens(film: QueueFilm, window: NocturneWindow, dread: Int): String {
        val decade = if (film.year.length >= 3) "${film.year.take(3)}0s" else "this stretch of years"
        val director = film.directors.firstOrNull() ?: "The camera"
        val light = if (window == NocturneWindow.DAY) {
            "Daylight depravity: let the sun do the violence. Watch for rooms that are too bright to be safe."
        } else {
            "Dead of night: the frame should fall into OLED black. One practical, one face, and the rest is pure dark."
        }
        val dreadLine = when {
            dread >= 7 -> "Dread is high, so the cut should arrive late. Hold the shot until the body in it becomes the threat."
            dread <= 3 -> "Keep the dread low and formal. Composition first, shock never."
            else -> "Mid dread: the threat is in the blocking, not the sting."
        }
        val sound = when {
            film.imdbId in atmosphericImdb -> "Subtitles can stay off. The score and the room are the sentence."
            film.originalLanguage.equals("en", true) -> "English carries the plot, but find the sound in the mix that is not dialogue."
            else -> "Dialogue does story work here — listen for what the score refuses to underline."
        }
        return "$director, $decade. $light $dreadLine $sound"
    }

    // ---- Internal helpers ----

    private fun parseDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank() || raw.length < 10) return null
        return runCatching { LocalDate.parse(raw.take(10), ISO_FMT) }.getOrNull()
    }

    private fun <T> seededPick(list: List<T>, seed: Int, n: Int): List<T> {
        val copy = list.toMutableList()
        for (i in copy.size - 1 downTo 1) {
            val h = abs(floor(sin(seed * 9301.0 + i * 49297.0) * 233280.0).toLong())
            val j = (h % (i + 1)).toInt()
            val tmp = copy[i]
            copy[i] = copy[j]
            copy[j] = tmp
        }
        return copy.take(n)
    }

    private fun fnvHash(value: String): Long {
        var h = 2166136261L
        for (ch in value) {
            h = h xor ch.code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return h
    }

    private val STOP_WORDS = setOf(
        "a", "an", "the", "of", "and", "or", "movie", "movies", "film", "films",
        "kind", "kinds", "something", "like", "watch", "me", "some", "with", "for",
        "to", "in", "on", "about", "please", "want", "looking", "show", "shows",
        "series", "tv", "that", "this", "just", "any", "cinema",
    )

    private val LANG_MAP = mapOf(
        "japanese" to "ja", "japan" to "ja",
        "french" to "fr", "france" to "fr",
        "korean" to "ko", "korea" to "ko",
        "italian" to "it", "italy" to "it",
        "german" to "de", "germany" to "de",
        "spanish" to "es", "spain" to "es",
        "swedish" to "sv", "sweden" to "sv",
        "chinese" to "zh", "china" to "zh",
        "russian" to "ru", "danish" to "da",
        "english" to "en", "polish" to "pl",
        "portuguese" to "pt", "hindi" to "hi",
        "finnish" to "fi", "norwegian" to "no",
        "turkish" to "tr", "dutch" to "nl",
    )

    private val GENRE_MAP = mapOf(
        "horror" to listOf("horror"),
        "scary" to listOf("horror"),
        "comedy" to listOf("comedy"),
        "funny" to listOf("comedy"),
        "scifi" to listOf("science fiction"),
        "sci-fi" to listOf("science fiction"),
        "thriller" to listOf("thriller"),
        "crime" to listOf("crime"),
        "western" to listOf("western"),
        "westerns" to listOf("western"),
        "war" to listOf("war"),
        "romance" to listOf("romance"),
        "romantic" to listOf("romance"),
        "documentary" to listOf("documentary"),
        "doc" to listOf("documentary"),
        "animation" to listOf("animation"),
        "animated" to listOf("animation"),
        "anime" to listOf("animation"),
        "action" to listOf("action"),
        "drama" to listOf("drama"),
        "noir" to listOf("crime", "thriller", "mystery"),
    )

    private fun normalize(v: String): String =
        v.lowercase().replace(Regex("[^a-z0-9+\\s-]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun stem(t: String): String =
        if (t.length > 4 && t.endsWith("s") && !Regex("^\\d+s$").matches(t)) t.dropLast(1) else t

    private fun tokensOf(clause: String): List<String> {
        val seen = LinkedHashSet<String>()
        for (raw in normalize(clause).split(" ")) {
            val tok = stem(raw)
            if (tok.isNotEmpty() && tok !in STOP_WORDS && raw !in STOP_WORDS) seen.add(tok)
        }
        return seen.toList()
    }

    private fun decadeRange(token: String): IntRange? {
        Regex("^(\\d{2})s$").matchEntire(token)?.let { m ->
            val n = m.groupValues[1].toInt()
            val start = if (n >= 20) 1900 + n else 2000 + n
            return start..(start + 9)
        }
        Regex("^(1[89]\\d{2}|20\\d{2})s?$").matchEntire(token)?.let { m ->
            val y = m.groupValues[1].toInt()
            val start = (y / 10) * 10
            return start..(start + 9)
        }
        return null
    }

    private fun hasWord(text: String, token: String): Boolean {
        val escaped = Regex.escape(token)
        return Regex("(?:^|[^a-z0-9])$escaped(?:[^a-z0-9]|$)").containsMatchIn(text)
    }

    private fun tokenHits(film: QueueFilm, token: String): Boolean {
        val year = film.year.toIntOrNull()
        val decade = decadeRange(token)
        if (decade != null && year != null && year in decade) return true
        val lang = LANG_MAP[token]
        if (lang != null && film.originalLanguage.equals(lang, ignoreCase = true)) return true
        if (token == "short" && film.runtime in 1..100) return true
        if (token == "long" && film.runtime >= 150) return true
        val genreWords = GENRE_MAP[token]
        if (genreWords != null && genreWords.any { gw -> film.genres.any { it.lowercase().contains(gw) } }) return true
        if (film.directors.any { hasWord(it.lowercase(), token) }) return true
        val blob = normalize(
            (listOf(film.title, film.originalTitle, film.tagline, film.overview, film.year) +
                film.genres + film.directors + film.reasons + film.moods).joinToString(" ")
        )
        return hasWord(blob, token)
    }

    private fun moodsIn(core: CorePayload, clause: String): List<String> {
        val text = normalize(clause)
        return core.moodsMeta.mapNotNull { mood ->
            val label = normalize(mood.label)
            val id = normalize(mood.id)
            if ((label.isNotEmpty() && text.contains(label)) || (id.isNotEmpty() && text.contains(id))) {
                mood.id
            } else {
                null
            }
        }
    }

    private fun consumeMoodTokens(tokens: List<String>, core: CorePayload, moodIds: List<String>): List<String> {
        val covered = HashSet<String>()
        for (id in moodIds) {
            val mood = core.moodsMeta.firstOrNull { it.id == id }
            "${mood?.label.orEmpty()} $id".lowercase().split(Regex("[^a-z0-9]+")).forEach { part ->
                if (part.isNotEmpty()) covered.add(stem(part))
            }
        }
        return tokens.filter { it !in covered }
    }
}
