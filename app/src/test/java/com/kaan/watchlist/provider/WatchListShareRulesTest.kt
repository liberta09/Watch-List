package com.kaan.watchlist.provider

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchListShareRulesTest {

    private fun media(
        id: Int, type: MediaType, watched: Boolean = false, addedAt: Long? = 1,
        total: Int? = null, episodes: Int = 0, title: String = "T$id", poster: String? = "/p.jpg"
    ) = MediaItem(
        id = id, title = title, posterPath = poster, backdropPath = null, year = "", overview = "", type = type,
        isInList = true, isWatched = watched, addedAt = addedAt, totalEpisodes = total,
        watchedEpisodes = (1..episodes).associate { "S1_E$it" to 1L }
    )

    @Test fun unwatchedMoviesAndUnfinishedSeriesAreShared() {
        val items = WatchListShareRules.items(
            listOf(
                media(1, MediaType.MOVIE, addedAt = 10),
                media(2, MediaType.MOVIE, watched = true),
                media(3, MediaType.TV, total = 10, episodes = 4, addedAt = 30),
                media(4, MediaType.TV, total = 10, episodes = 10),
                media(5, MediaType.TV, watched = true),
                media(6, MediaType.TV, total = null, episodes = 50, addedAt = 20)
            )
        )
        assertEquals(listOf(3, 6, 1), items.map { it.tmdbId })
        assertEquals(listOf("tv", "tv", "movie"), items.map { it.type })
    }

    @Test fun invalidRowsAreDroppedAndPosterSanitized() {
        val items = WatchListShareRules.items(
            listOf(
                null,
                media(0, MediaType.MOVIE),
                media(7, MediaType.MOVIE, title = " "),
                media(8, MediaType.MOVIE, poster = "https://x/y.jpg", addedAt = null)
            )
        )
        assertEquals(listOf(8), items.map { it.tmdbId })
        assertNull(items[0].posterPath)
        assertEquals(0L, items[0].addedAt)
    }

    @Test fun duplicatesCollapse() {
        val items = WatchListShareRules.items(listOf(media(1, MediaType.MOVIE, addedAt = 1), media(1, MediaType.MOVIE, addedAt = 5)))
        assertEquals(1, items.size)
        assertEquals(5L, items[0].addedAt)
    }

    @Test fun columnsMatchContract() {
        assertEquals(listOf("type", "tmdb_id", "title", "poster_path", "added_at"), WatchListShareRules.COLUMNS)
        assertEquals("com.kaan.watchlist.list", WatchListShareRules.AUTHORITY)
    }
}
