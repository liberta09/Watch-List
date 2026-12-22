package com.kaan.watchlist.util

import com.kaan.watchlist.data.repository.SyncActionType
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InMemoryPlaySyncStorage : PlaySyncStorage {
    private val map = mutableMapOf<String, Long>()

    override fun getLong(key: String, defaultValue: Long): Long {
        return map[key] ?: defaultValue
    }

    override fun putLong(key: String, value: Long) {
        val existing = map[key] ?: 0L
        map[key] = maxOf(existing, value)
    }
}

class PlaySyncManagerTest {

    private lateinit var storage: InMemoryPlaySyncStorage

    @Before
    fun setUp() {
        storage = InMemoryPlaySyncStorage()
    }

    private fun createMovie(id: Int, isWatched: Boolean = false, watchedAt: Long? = null): MediaItem {
        return MediaItem(
            id = id,
            title = "Movie $id",
            posterPath = null,
            backdropPath = null,
            year = "2024",
            overview = "Overview",
            type = MediaType.MOVIE,
            isInList = true,
            isWatched = isWatched,
            watchedAt = watchedAt
        )
    }

    private fun createTvShow(
        id: Int,
        watchedEpisodes: Map<String, Long> = emptyMap(),
        lastSeason: Int? = null,
        lastEpisode: Int? = null
    ): MediaItem {
        return MediaItem(
            id = id,
            title = "TV Show $id",
            posterPath = null,
            backdropPath = null,
            year = "2024",
            overview = "Overview",
            type = MediaType.TV,
            isInList = true,
            watchedEpisodes = watchedEpisodes,
            lastWatchedSeason = lastSeason,
            lastWatchedEpisode = lastEpisode
        )
    }

    @Test
    fun testRule1_NeverUnmarkExistingWatchedItem() = runBlocking {
        val existingMovie = createMovie(id = 100, isWatched = true, watchedAt = 1000L)
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 2000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = listOf(existingMovie),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        assertTrue(result.updatedList.first().isWatched)
        assertEquals(1000L, result.updatedList.first().watchedAt)
    }

    @Test
    fun testRule2_FetchFromTmdbIfNotInList_Movie() = runBlocking {
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 200, watchedAt = 5000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { id, type -> createMovie(id = id, isWatched = false) }
        )

        assertEquals(1, result.updatedList.size)
        val item = result.updatedList.first()
        assertEquals(200, item.id)
        assertTrue(item.isInList)
        assertTrue(item.isWatched)
        assertEquals(5000L, item.watchedAt)
        assertEquals(1, result.newlyMarkedCount)
        assertEquals(1, result.queuedTraktItems.size)
        assertEquals(SyncActionType.WATCHED_MOVIE, result.queuedTraktItems.first().actionType)
    }

    @Test
    fun testRule2_FetchFromTmdbIfNotInList_TvShow() = runBlocking {
        val playItem = PlayWatchedItem(type = "tv", tmdbId = 300, season = 1, episode = 2, watchedAt = 6000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { id, type -> createTvShow(id = id) }
        )

        assertEquals(1, result.updatedList.size)
        val item = result.updatedList.first()
        assertEquals(300, item.id)
        assertTrue(item.isInList)
        assertTrue(item.watchedEpisodes.containsKey("S1_E2"))
        assertEquals(6000L, item.watchedEpisodes["S1_E2"])
        assertEquals(1, item.lastWatchedSeason)
        assertEquals(2, item.lastWatchedEpisode)
        assertEquals(1, result.newlyMarkedCount)
    }

    @Test
    fun testRule2_LastWatchedSeasonEpisodeDoesNotRegress() = runBlocking {
        // Current show state: last watched is Season 2, Episode 5
        val existingTv = createTvShow(
            id = 300,
            watchedEpisodes = mapOf("S2_E5" to 4000L),
            lastSeason = 2,
            lastEpisode = 5
        )

        // Incoming Play item: Season 1, Episode 3 (older episode watched later)
        val playItem = PlayWatchedItem(type = "tv", tmdbId = 300, season = 1, episode = 3, watchedAt = 7000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = listOf(existingTv),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val updated = result.updatedList.first()
        assertTrue(updated.watchedEpisodes.containsKey("S1_E3"))
        assertTrue(updated.watchedEpisodes.containsKey("S2_E5"))
        // lastWatchedSeason and lastWatchedEpisode MUST NOT regress to (1, 3)!
        assertEquals(2, updated.lastWatchedSeason)
        assertEquals(5, updated.lastWatchedEpisode)
    }

    @Test
    fun testRule3_UsesPlayWatchedAtTimestamp() = runBlocking {
        val playMovie = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 123456789L)
        val playTv = PlayWatchedItem(type = "tv", tmdbId = 200, season = 3, episode = 4, watchedAt = 987654321L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playMovie, playTv),
            currentList = listOf(createMovie(100), createTvShow(200)),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val movie = result.updatedList.find { it.id == 100 }!!
        val tv = result.updatedList.find { it.id == 200 }!!

        assertEquals(123456789L, movie.watchedAt)
        assertEquals(987654321L, tv.watchedEpisodes["S3_E4"])
        assertEquals(123456789L, result.queuedTraktItems.find { it.tmdbId == 100 }?.watchedAt)
        assertEquals(987654321L, result.queuedTraktItems.find { it.tmdbId == 200 }?.watchedAt)
    }

    @Test
    fun testRule4_AlreadyWatchedItemNotSentToTraktAgain() = runBlocking {
        val movie = createMovie(id = 100, isWatched = true, watchedAt = 1000L)
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 2000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = listOf(movie),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        assertEquals(0, result.newlyMarkedCount)
        assertEquals(0, result.queuedTraktItems.size)
    }

    @Test
    fun testRule5_ManuallyUnmarkedItemNotRemarkedUnlessNewer() = runBlocking {
        val movie = createMovie(id = 100, isWatched = false)
        val key = PlaySyncStore.buildKey(MediaType.MOVIE, 100)

        // User manually unmarks movie at timestamp 5000L
        storage.putLong(key, 5000L)

        // Play item with older timestamp 4000L <= 5000L
        val olderPlayItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 4000L)

        val result1 = PlaySyncManager.processSync(
            playItems = listOf(olderPlayItem),
            currentList = listOf(movie),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        assertFalse(result1.updatedList.first().isWatched)
        assertEquals(0, result1.newlyMarkedCount)

        // Play item with newer timestamp 6000L > 5000L
        val newerPlayItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 6000L)

        val result2 = PlaySyncManager.processSync(
            playItems = listOf(newerPlayItem),
            currentList = listOf(movie),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        assertTrue(result2.updatedList.first().isWatched)
        assertEquals(6000L, result2.updatedList.first().watchedAt)
        assertEquals(1, result2.newlyMarkedCount)
    }

    @Test
    fun testRule6_TmdbFailureDoesNotMarkAsProcessed() = runBlocking {
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 999, watchedAt = 8000L)
        val key = PlaySyncStore.buildKey(MediaType.MOVIE, 999)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem),
            currentList = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> throw RuntimeException("Network error") }
        )

        assertEquals(0, result.updatedList.size)
        assertEquals(0, result.newlyMarkedCount)
        // Storage should still be 0L so it can be retried next time
        assertEquals(0L, storage.getLong(key, 0L))
    }

    @Test
    fun testRule7_NewlyMarkedCountCalculation() = runBlocking {
        val playItem1 = PlayWatchedItem(type = "movie", tmdbId = 101, watchedAt = 1000L)
        val playItem2 = PlayWatchedItem(type = "tv", tmdbId = 102, season = 1, episode = 1, watchedAt = 1000L)
        val playItem3 = PlayWatchedItem(type = "tv", tmdbId = 102, season = 1, episode = 2, watchedAt = 1000L)

        val result = PlaySyncManager.processSync(
            playItems = listOf(playItem1, playItem2, playItem3),
            currentList = listOf(createMovie(101), createTvShow(102)),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        assertEquals(3, result.newlyMarkedCount)
        assertEquals(3, result.queuedTraktItems.size)
    }
}
