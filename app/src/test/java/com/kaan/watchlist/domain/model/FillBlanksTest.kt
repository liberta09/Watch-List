package com.kaan.watchlist.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FillBlanksTest {
    private val blank = MediaItem(
        id = 1, title = "Dizi", posterPath = null, backdropPath = null, year = "", overview = "", type = MediaType.TV, isInList = true, isFavorite = true, isWatched = true,
        addedAt = 5, watchedAt = 6, userRating = 9, isTracked = true, watchedEpisodes = mapOf("S1_E1" to 7L), lastWatchedSeason = 1, lastWatchedEpisode = 1
    )

    @Test fun `bos alanlar dolar, kullanicinin kaydi ayni kalir`() {
        assertEquals(blank.copy(overview = "Özet", backdropPath = "/b.jpg", posterPath = "/p.jpg", year = "2024"), blank.fillBlanks("Özet", "/b.jpg", "/p.jpg", "2024"))
    }

    @Test fun `dolu alanin ustune yazilmaz`() {
        val full = blank.copy(overview = "Eski", backdropPath = "/eski.jpg", posterPath = "/eskip.jpg", year = "1999")
        assertEquals(full, full.fillBlanks("Özet", "/b.jpg", "/p.jpg", "2024"))
    }

    @Test fun `tmdb de bossa bos kalir`() {
        assertEquals(blank, blank.fillBlanks(null, null, null, null))
        assertEquals(blank, blank.fillBlanks("", null, null, ""))
    }

    @Test fun `yalniz bos olan alan degisir`() {
        val item = blank.copy(posterPath = "/eskip.jpg", year = "1999")
        assertEquals(item.copy(overview = "Özet", backdropPath = "/b.jpg"), item.fillBlanks("Özet", "/b.jpg", "/p.jpg", "2024"))
    }
}
