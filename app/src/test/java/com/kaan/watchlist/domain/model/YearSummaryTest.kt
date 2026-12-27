package com.kaan.watchlist.domain.model

import com.kaan.watchlist.domain.model.YearSummary.Companion.isWorthCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class YearSummaryTest {
    private val istanbul = TimeZone.getTimeZone("Europe/Istanbul")

    private fun at(year: Int, month: Int, day: Int = 10, hour: Int = 12, minute: Int = 0, zone: TimeZone = istanbul): Calendar =
        Calendar.getInstance(zone).apply { clear(); set(year, month, day, hour, minute) }

    private val now = at(2026, Calendar.DECEMBER, 27)

    private fun movie(id: Int, watchedAt: Calendar?, rating: Int? = null, runtime: Int? = 100) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = null, year = "", overview = "", type = MediaType.MOVIE,
        isInList = true, isWatched = watchedAt != null, watchedAt = watchedAt?.timeInMillis, userRating = rating, runtime = runtime
    )

    private fun show(id: Int, vararg times: Calendar, rating: Int? = null, minutes: Int? = 30) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = "/b$id", year = "", overview = "", type = MediaType.TV, isInList = true,
        watchedEpisodes = times.mapIndexed { i, t -> "S1_E${i + 1}" to t.timeInMillis }.toMap(), userRating = rating, episodeRuntime = minutes
    )

    @Test
    fun `yalnizca o yilin kayitlari sayilir`() {
        val list = listOf(
            movie(1, at(2026, Calendar.JULY)),
            movie(2, at(2025, Calendar.JULY)),
            movie(3, at(2026, Calendar.MAY), runtime = null),
            movie(4, null),
            movie(5, at(2026, Calendar.MAY)).copy(isWatched = false),
            show(6, at(2025, Calendar.DECEMBER), at(2026, Calendar.JULY), at(2026, Calendar.JULY, 11), minutes = null),
            show(7, at(2026, Calendar.MARCH)),
            // Dizi tamamlandı ama bölümleri geçen yıl izlenmiş.
            show(8, at(2025, Calendar.MARCH)).copy(isWatched = true, watchedAt = at(2026, Calendar.MARCH).timeInMillis)
        )
        val summary = YearSummary.of(list, 2026, now)
        assertEquals(listOf(2, 2, 3), listOf(summary.movies, summary.shows, summary.episodes))
        assertEquals(100 + 2 * 45 + 30, summary.totalMinutes)
        assertEquals(Calendar.JULY to 3, summary.busiestMonth to summary.busiestMonthCount)
        assertEquals(listOf(2026, 2025), YearSummary.years(list, now))
    }

    @Test
    fun `yil siniri cihazin saat dilimine gore`() {
        // İstanbul'da 1 Ocak 00:30, UTC'de hala 31 Aralık 21:30.
        val list = listOf(movie(1, at(2026, Calendar.JANUARY, 1, 0, 30)), movie(2, at(2025, Calendar.DECEMBER, 31, 23, 59)))
        assertEquals(1, YearSummary.of(list, 2026, now).movies)
        assertEquals(1, YearSummary.of(list, 2025, now).movies)
        val utc = at(2026, Calendar.DECEMBER, 27, zone = TimeZone.getTimeZone("UTC"))
        assertEquals(0, YearSummary.of(list, 2026, utc).movies)
        assertEquals(2, YearSummary.of(list, 2025, utc).movies)
        assertEquals(Calendar.DECEMBER, YearSummary.of(list, 2025, utc).busiestMonth)
    }

    @Test
    fun `en iyiler - once puan, puan yoksa en cok bolum`() {
        val july = at(2026, Calendar.JULY)
        val rated = listOf(movie(1, july, 7), movie(2, july, 9), movie(3, july, 8), show(4, july, rating = 10), movie(5, at(2025, Calendar.JULY), 10))
        val summary = YearSummary.of(rated, 2026, now)
        assertTrue(summary.bestIsRated)
        assertEquals(listOf(4, 2, 3), summary.best.map { it.id })
        assertEquals(4, summary.cover?.id)

        val unrated = YearSummary.of(listOf(movie(1, july), show(2, july), show(3, july, july)), 2026, now)
        assertFalse(unrated.bestIsRated)
        assertEquals(listOf(3, 2), unrated.best.map { it.id })
        assertTrue(YearSummary.of(listOf(movie(1, july)), 2026, now).best.isEmpty())
    }

    @Test
    fun `tur ve oyuncu`() {
        val july = at(2026, Calendar.JULY)
        val list = listOf(
            movie(1, july).copy(genres = listOf("Dram", "Suç"), cast = listOf("A", "B")),
            movie(2, july).copy(genres = listOf("Suç"), cast = listOf("B", "C"))
        )
        val summary = YearSummary.of(list, 2026, now)
        assertEquals("Suç" to "B", summary.topGenre to summary.topActor)
        assertNull(YearSummary.of(list.take(1), 2026, now).topActor)
        assertNull(YearSummary.of(listOf(movie(1, july)), 2026, now).topGenre)
    }

    @Test
    fun `bos yil ve bozuk zamanlar`() {
        val summary = YearSummary.of(emptyList(), 2026, now)
        assertTrue(summary.isEmpty)
        assertNull(summary.busiestMonth)
        val broken = listOf(movie(1, at(1970, Calendar.JANUARY)), movie(2, at(2031, Calendar.MAY)))
        assertEquals(listOf(2026), YearSummary.years(broken, now))
    }

    @Test
    fun `varsayilan yil ve kesfet karti gunleri`() {
        assertEquals(2026, YearSummary.defaultYear(at(2027, Calendar.JANUARY, 31, 23, 59)))
        assertEquals(2027, YearSummary.defaultYear(at(2027, Calendar.FEBRUARY, 1, 0, 0)))
        assertNull(YearSummary.cardYear(at(2026, Calendar.DECEMBER, 14, 23, 59)))
        assertEquals(2026, YearSummary.cardYear(at(2026, Calendar.DECEMBER, 15, 0, 0)))
        assertEquals(2026, YearSummary.cardYear(at(2027, Calendar.JANUARY, 15, 23, 59)))
        assertNull(YearSummary.cardYear(at(2027, Calendar.JANUARY, 16, 0, 0)))
        val july = at(2026, Calendar.JULY)
        assertFalse(YearSummary.of(List(4) { movie(it + 1, july) }, 2026, now).isWorthCard())
        assertTrue(YearSummary.of(List(5) { movie(it + 1, july) }, 2026, now).isWorthCard())
        assertFalse(YearSummary.of(listOf(show(1, *Array(19) { july })), 2026, now).isWorthCard())
        assertTrue(YearSummary.of(listOf(show(1, *Array(20) { july })), 2026, now).isWorthCard())
    }
}
