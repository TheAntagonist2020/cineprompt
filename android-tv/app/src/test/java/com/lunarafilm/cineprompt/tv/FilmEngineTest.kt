package com.lunarafilm.cineprompt.tv

import com.lunarafilm.cineprompt.tv.data.CorePayload
import com.lunarafilm.cineprompt.tv.data.FilmEngine
import com.lunarafilm.cineprompt.tv.data.FilmStateEntry
import com.lunarafilm.cineprompt.tv.data.NocturneEnergy
import com.lunarafilm.cineprompt.tv.data.NocturneWindow
import com.lunarafilm.cineprompt.tv.data.QueueFilm
import com.lunarafilm.cineprompt.tv.data.Slate
import com.lunarafilm.cineprompt.tv.data.UrgencyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FilmEngineTest {

    private val cure = QueueFilm(
        tmdbId = 36095,
        title = "Cure",
        year = "1997",
        runtime = 111,
        genres = listOf("Horror", "Crime", "Mystery"),
        directors = listOf("Kiyoshi Kurosawa"),
        imdbId = "tt0123948",
        originalLanguage = "ja",
        score = 94.0,
        reasons = listOf("Japanese slow-burn masterpiece"),
    )

    private val texas = QueueFilm(
        tmdbId = 30497,
        title = "The Texas Chain Saw Massacre",
        year = "1974",
        runtime = 83,
        genres = listOf("Horror"),
        directors = listOf("Tobe Hooper"),
        imdbId = "tt0072271",
        originalLanguage = "en",
        score = 92.0,
        reasons = listOf("Essential 70s horror"),
    )

    private val thief = QueueFilm(
        tmdbId = 11524,
        title = "Thief",
        year = "1981",
        runtime = 123,
        genres = listOf("Crime", "Thriller"),
        directors = listOf("Michael Mann"),
        imdbId = "tt0083190",
        originalLanguage = "en",
        score = 90.0,
        reasons = listOf("Neon heist perfection"),
    )

    private val sampleCore = CorePayload(
        todaysPick = cure,
        slates = listOf(
            Slate(date = "2026-12-15", weekday = "Tuesday", focus = listOf(cure, texas, thief)),
        ),
        queue = listOf(cure, texas, thief),
        diaryDates = listOf("2026-12-10", "2026-12-09", "2026-12-08"),
    )

    @Test
    fun accountabilityEscalatesByQuietDays() {
        val today = LocalDate.of(2026, 12, 15)

        val quiet5 = FilmEngine.computeAccountability(sampleCore, emptyMap(), today)
        assertEquals(5, quiet5.quietDays)
        assertEquals(UrgencyLevel.GENTLE, quiet5.urgency)
        assertTrue(quiet5.headline.contains("5 days"))

        val urgent = FilmEngine.computeAccountability(
            sampleCore.copy(diaryDates = listOf("2026-11-25")),
            emptyMap(),
            today,
        )
        assertEquals(20, urgent.quietDays)
        assertEquals(UrgencyLevel.URGENT, urgent.urgency)

        val streak = FilmEngine.computeAccountability(
            sampleCore.copy(diaryDates = listOf("2026-12-15", "2026-12-14", "2026-12-13")),
            emptyMap(),
            today,
        )
        assertTrue(streak.loggedToday)
        assertEquals(3, streak.streakDays)
        assertEquals(UrgencyLevel.LOGGED_TODAY, streak.urgency)
    }

    @Test
    fun shortlistLeadsTonightAndSnoozeAdvancesImmediately() {
        val today = LocalDate.of(2026, 12, 15)
        val shortlistedState = mapOf(
            thief.tmdbId to FilmStateEntry(status = "shortlist", updatedAt = 1_700_000_000_000L),
        )
        val first = FilmEngine.selectTonight(sampleCore, shortlistedState, today)
        assertEquals("shortlist", first.tonightSource)
        assertEquals(thief.tmdbId, first.tonight?.tmdbId)

        val snoozedState = mapOf(
            cure.tmdbId to FilmStateEntry(snoozeUntil = "2026-12-16", updatedAt = 1_700_000_000_000L),
        )
        val afterSnooze = FilmEngine.selectTonight(sampleCore, snoozedState, today)
        assertEquals(texas.tmdbId, afterSnooze.tonight?.tmdbId)
        assertFalse(afterSnooze.focus.any { it.tmdbId == cure.tmdbId })
    }

    @Test
    fun interestMatcherHandlesDecadesLanguagesAndOrClauses() {
        val hits = FilmEngine.matchInterest(sampleCore, "70s horror or japanese crime")
        val ids = hits.map { it.film.tmdbId }.toSet()
        assertTrue(cure.tmdbId in ids)
        assertTrue(texas.tmdbId in ids)

        val shortHits = FilmEngine.matchInterest(sampleCore, "short")
        assertEquals(listOf(texas.tmdbId), shortHits.map { it.film.tmdbId })
    }

    @Test
    fun nocturneRespectsSubtitlesOffImmersion() {
        val (locked, lens) = FilmEngine.lockNocturneFilm(
            core = sampleCore,
            dread = 8,
            energy = NocturneEnergy.HIGH,
            window = NocturneWindow.NIGHT,
            subtitlesOff = true,
            salt = 0,
        )
        assertNotNull(locked)
        assertTrue(locked.originalLanguage == "en" || locked.imdbId in setOf("tt0076786", "tt6998518"))
        assertTrue(lens.isNotBlank())
    }
}
