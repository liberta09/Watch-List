package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class WatchStatsTest {
    private fun at(year: Int, month: Int, day: Int = 10): Calendar =
        Calendar.getInstance().apply { clear(); set(year, month, day, 12, 0) }

    private fun media(id: Int, type: MediaType, watchedAt: Calendar? = null, rating: Int? = null) = MediaItem(
        id = id, title = "$id", posterPath = null, backdropPath = "/b$id", year = "", overview = "", type = type,
        isInList = true, isWatched = watchedAt != null, watchedAt = watchedAt?.timeInMillis, userRating = rating, addedAt = id.toLong()
    )

    @Test
    fun `sure, bolum ve ay sayilari`() {
        val now = at(2026, Calendar.DECEMBER, 27)
        val list = listOf(
            media(1, MediaType.MOVIE, at(2026, Calendar.DECEMBER)).copy(runtime = 100),
            media(2, MediaType.MOVIE, at(2025, Calendar.DECEMBER)),
            media(3, MediaType.TV).copy(watchedEpisodes = mapOf("S1_E1" to 1L, "S1_E2" to 2L), episodeRuntime = 30),
            media(4, MediaType.TV, at(2026, Calendar.JANUARY)).copy(watchedEpisodes = mapOf("S1_E1" to 1L))
        )
        val stats = WatchStats.of(list, now)
        assertEquals(2 to 1, stats.watchedMovies to stats.watchedShows)
        assertEquals(3, stats.episodes)
        assertEquals(100 + 60 + 45, stats.totalMinutes)
        assertEquals(1, stats.moviesWithoutRuntime)
        assertEquals(2, stats.watchedThisYear)
        assertEquals(1 to 1, stats.monthly[0] to stats.monthly[11])
        assertEquals(1, stats.toWatch)
    }

    @Test
    fun `puan yoksa ortalama yok, kapak en son eklenen`() {
        val list = listOf(media(1, MediaType.TV), media(2, MediaType.TV))
        assertNull(WatchStats.of(list).averageRating)
        assertEquals(2, WatchStats.coverItem(list)?.id)
        assertNull(WatchStats.coverItem(emptyList()))
    }

    @Test
    fun `kapak en yuksek puanli, gorselsizse siradaki`() {
        val list = listOf(media(1, MediaType.TV, rating = 7), media(2, MediaType.TV, rating = 9).copy(backdropPath = null), media(3, MediaType.TV))
        assertEquals(1, WatchStats.coverItem(list)?.id)
        assertEquals(8.0, WatchStats.of(list).averageRating!!, 0.001)
    }
}
