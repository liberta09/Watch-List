package com.kaan.watchlist.util

import com.kaan.watchlist.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayLinkTest {

    @Test
    fun testBuildMovie() {
        val link = PlayLink.build(MediaType.MOVIE, 550)
        assertEquals("play://open?type=movie&tmdb=550", link)

        val linkString = PlayLink.build("movie", 550)
        assertEquals("play://open?type=movie&tmdb=550", linkString)
    }

    @Test
    fun testBuildTvShow() {
        val link = PlayLink.build(MediaType.TV, 1399)
        assertEquals("play://open?type=tv&tmdb=1399", link)

        val linkString = PlayLink.build("tv", 1399)
        assertEquals("play://open?type=tv&tmdb=1399", linkString)
    }

    @Test
    fun testBuildTvShowWithSeasonAndEpisode() {
        val link = PlayLink.build(MediaType.TV, 1399, season = 2, episode = 5)
        assertEquals("play://open?type=tv&tmdb=1399&s=2&e=5", link)

        val linkString = PlayLink.build("tv", 1399, season = 2, episode = 5)
        assertEquals("play://open?type=tv&tmdb=1399&s=2&e=5", linkString)
    }

    @Test
    fun testBuildTvShowWithSeasonOnly() {
        // Sezon var bölüm yok (s/e eklenmez)
        val linkNullEp = PlayLink.build(MediaType.TV, 1399, season = 2, episode = null)
        assertEquals("play://open?type=tv&tmdb=1399", linkNullEp)

        val linkZeroEp = PlayLink.build(MediaType.TV, 1399, season = 2, episode = 0)
        assertEquals("play://open?type=tv&tmdb=1399", linkZeroEp)
    }

    @Test
    fun testBuildTvShowWithEpisodeOnly() {
        // Bölüm var sezon yok (s/e eklenmez)
        val linkNullSeason = PlayLink.build(MediaType.TV, 1399, season = null, episode = 5)
        assertEquals("play://open?type=tv&tmdb=1399", linkNullSeason)

        val linkZeroSeason = PlayLink.build(MediaType.TV, 1399, season = 0, episode = 5)
        assertEquals("play://open?type=tv&tmdb=1399", linkZeroSeason)
    }

    @Test
    fun testBuildInvalidId() {
        assertNull(PlayLink.build(MediaType.MOVIE, 0))
        assertNull(PlayLink.build(MediaType.MOVIE, -1))
        assertNull(PlayLink.build(MediaType.TV, 0))
        assertNull(PlayLink.build(MediaType.TV, -100))
        assertNull(PlayLink.build("movie", 0))
        assertNull(PlayLink.build("tv", -1))
    }

    @Test
    fun testBuildInvalidType() {
        assertNull(PlayLink.build(null as MediaType?, 550))
        assertNull(PlayLink.build(null as String?, 550))
        assertNull(PlayLink.build("invalid_type", 550))
    }
}
