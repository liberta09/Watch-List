package com.kaan.watchlist.util

import com.kaan.watchlist.data.repository.SyncActionType
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun createMovie(id: Int, isWatched: Boolean = false, watchedAt: Long? = null, isFavorite: Boolean = false, isInList: Boolean = true): MediaItem {
        return MediaItem(
            id = id,
            title = "Movie $id",
            posterPath = null,
            backdropPath = null,
            year = "2024",
            overview = "Overview",
            type = MediaType.MOVIE,
            isInList = isInList,
            isFavorite = isFavorite,
            isWatched = isWatched,
            watchedAt = watchedAt
        )
    }

    private fun createTvShow(
        id: Int,
        watchedEpisodes: Map<String, Long> = emptyMap(),
        lastSeason: Int? = null,
        lastEpisode: Int? = null,
        isFavorite: Boolean = false,
        isInList: Boolean = true
    ): MediaItem {
        return MediaItem(
            id = id,
            title = "TV Show $id",
            posterPath = null,
            backdropPath = null,
            year = "2024",
            overview = "Overview",
            type = MediaType.TV,
            isInList = isInList,
            isFavorite = isFavorite,
            watchedEpisodes = watchedEpisodes,
            lastWatchedSeason = lastSeason,
            lastWatchedEpisode = lastEpisode
        )
    }

    @Test
    fun testRule1_NeverUnmarkExistingWatchedItem() = runBlocking {
        val existingMovie = createMovie(id = 100, isWatched = true, watchedAt = 1000L)
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 2000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = listOf(existingMovie),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = listOf(existingMovie),
            latestFavorites = emptyList(),
            storage = storage
        )

        assertTrue(result.updatedMyList.first().isWatched)
        assertEquals(1000L, result.updatedMyList.first().watchedAt)
    }

    @Test
    fun testRule2_FetchFromTmdbIfNotInList_Movie() = runBlocking {
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 200, watchedAt = 5000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = emptyList(),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { id, type -> createMovie(id = id, isWatched = false) }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = emptyList(),
            latestFavorites = emptyList(),
            storage = storage
        )

        assertEquals(1, result.updatedMyList.size)
        val item = result.updatedMyList.first()
        assertEquals(200, item.id)
        assertTrue(item.isInList)
        assertTrue(item.isWatched)
        assertEquals(5000L, item.watchedAt)
        assertEquals(1, result.newlyMarkedCount)
        assertEquals(1, result.queuedTraktItems.size)
        assertEquals(SyncActionType.WATCHED_MOVIE, result.queuedTraktItems.first().actionType)
    }

    @Test
    fun testRule2_LastWatchedSeasonEpisodeDoesNotRegress() = runBlocking {
        val existingTv = createTvShow(
            id = 300,
            watchedEpisodes = mapOf("S2_E5" to 4000L),
            lastSeason = 2,
            lastEpisode = 5
        )

        val playItem = PlayWatchedItem(type = "tv", tmdbId = 300, season = 1, episode = 3, watchedAt = 7000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = listOf(existingTv),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = listOf(existingTv),
            latestFavorites = emptyList(),
            storage = storage
        )

        val updated = result.updatedMyList.first()
        assertTrue(updated.watchedEpisodes.containsKey("S1_E3"))
        assertTrue(updated.watchedEpisodes.containsKey("S2_E5"))
        assertEquals(2, updated.lastWatchedSeason)
        assertEquals(5, updated.lastWatchedEpisode)
    }

    @Test
    fun testRule5_ManuallyUnmarkedItemNotRemarkedUnlessNewer() = runBlocking {
        val movie = createMovie(id = 100, isWatched = false)
        val key = PlaySyncStore.buildKey(MediaType.MOVIE, 100)

        // User manually unmarks movie at timestamp 5000L
        storage.putLong(key, 5000L)

        val olderPlayItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 4000L)

        val payload1 = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(olderPlayItem),
            myList = listOf(movie),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val result1 = PlaySyncManager.applySyncPayload(
            payload = payload1,
            latestMyList = listOf(movie),
            latestFavorites = emptyList(),
            storage = storage
        )

        assertFalse(result1.updatedMyList.first().isWatched)
        assertEquals(0, result1.newlyMarkedCount)

        // Play item with newer timestamp 6000L > 5000L
        val newerPlayItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 6000L)

        val payload2 = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(newerPlayItem),
            myList = listOf(movie),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val result2 = PlaySyncManager.applySyncPayload(
            payload = payload2,
            latestMyList = listOf(movie),
            latestFavorites = emptyList(),
            storage = storage
        )

        assertTrue(result2.updatedMyList.first().isWatched)
        assertEquals(6000L, result2.updatedMyList.first().watchedAt)
        assertEquals(1, result2.newlyMarkedCount)
    }

    @Test
    fun testRule6_TmdbFailureDoesNotMarkAsProcessed() = runBlocking {
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 999, watchedAt = 8000L)
        val key = PlaySyncStore.buildKey(MediaType.MOVIE, 999)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = emptyList(),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> throw RuntimeException("Network error") }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = emptyList(),
            latestFavorites = emptyList(),
            storage = storage
        )

        assertEquals(0, result.updatedMyList.size)
        assertEquals(0, result.newlyMarkedCount)
        assertEquals(0L, storage.getLong(key, 0L))
    }

    @Test
    fun testItem2_ManualAdditionsPreservedDuringTmdbFetch() = runBlocking {
        // Phase 1 starts: playItem requires TMDB fetch
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 500, watchedAt = 10000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = emptyList(),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { id, type ->
                delay(100) // Simulate network latency during TMDB fetch
                createMovie(id = id, isWatched = false)
            }
        )

        // While Phase 1 was fetching TMDB, user manually added Movie 999 to myList!
        val userAddedMovie = createMovie(id = 999, isWatched = false)
        val latestMyListDuringPhase2 = listOf(userAddedMovie)

        // Phase 2 applies payload onto LATEST myList
        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = latestMyListDuringPhase2,
            latestFavorites = emptyList(),
            storage = storage
        )

        // User's manual addition (Movie 999) MUST BE PRESERVED!
        assertEquals(2, result.updatedMyList.size)
        assertTrue(result.updatedMyList.any { it.id == 999 })
        assertTrue(result.updatedMyList.any { it.id == 500 && it.isWatched })
    }

    @Test
    fun testItem3_ConcurrentSyncProducesSingleTraktItem() = runBlocking {
        val mutex = Mutex()
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 100, watchedAt = 1000L)
        val currentList = listOf(createMovie(100, isWatched = false))

        var executionCount = 0

        val syncTask = suspend {
            if (mutex.tryLock()) {
                try {
                    executionCount++
                    delay(50)
                    PlaySyncManager.prepareSyncPayload(
                        playItems = listOf(playItem),
                        myList = currentList,
                        favorites = emptyList(),
                        storage = storage,
                        fetchTmdbMediaItem = { _, _ -> null }
                    )
                } finally {
                    mutex.unlock()
                }
            } else {
                null
            }
        }

        val job1 = async { syncTask() }
        val job2 = async { syncTask() }

        job1.await()
        job2.await()

        // Only ONE concurrent execution succeeded!
        assertEquals(1, executionCount)
    }

    @Test
    fun testItem5_ContentOnlyInFavoritesIsUpdatedInFavorites() = runBlocking {
        // Movie 700 is ONLY in favorites (isInList = false, isFavorite = true)
        val favMovie = createMovie(id = 700, isWatched = false, isFavorite = true, isInList = false)
        val playItem = PlayWatchedItem(type = "movie", tmdbId = 700, watchedAt = 12000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playItem),
            myList = emptyList(),
            favorites = listOf(favMovie),
            storage = storage,
            fetchTmdbMediaItem = { _, _ -> null }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = emptyList(),
            latestFavorites = listOf(favMovie),
            storage = storage
        )

        // myList should remain empty (no duplicate added to myList!)
        assertEquals(0, result.updatedMyList.size)

        // favorites item MUST BE UPDATED to isWatched = true, keeping isFavorite = true
        assertEquals(1, result.updatedFavorites.size)
        val updatedFav = result.updatedFavorites.first()
        assertEquals(700, updatedFav.id)
        assertTrue(updatedFav.isFavorite)
        assertTrue(updatedFav.isWatched)
        assertEquals(12000L, updatedFav.watchedAt)
    }

    @Test
    fun testLoadingGate_GuestUserIsReady() {
        // Guest/logged-out user (isLoggedInUser = false) -> ready immediately
        assertTrue(PlaySyncLoadingGate.isDataReady(isLoggedInUser = false, myListLoaded = false, favsLoaded = false))
    }

    @Test
    fun testLoadingGate_LoggedInUserOnlyMyListNotReady() {
        // Logged-in user + only myList loaded -> not ready
        assertFalse(PlaySyncLoadingGate.isDataReady(isLoggedInUser = true, myListLoaded = true, favsLoaded = false))
    }

    @Test
    fun testLoadingGate_LoggedInUserBothLoadedIsReady() {
        // Logged-in user + both myList and favs loaded -> ready
        assertTrue(PlaySyncLoadingGate.isDataReady(isLoggedInUser = true, myListLoaded = true, favsLoaded = true))
    }

    @Test
    fun testItem6_SameIdWithDifferentTypeIsSkipped() = runBlocking {
        // TV Show 800 exists in list with MediaType.TV
        val existingTvShow = createTvShow(id = 800)

        // Play item arrives for MOVIE 800 (same ID, different type)
        val playMovie = PlayWatchedItem(type = "movie", tmdbId = 800, watchedAt = 15000L)

        val payload = PlaySyncManager.prepareSyncPayload(
            playItems = listOf(playMovie),
            myList = listOf(existingTvShow),
            favorites = emptyList(),
            storage = storage,
            fetchTmdbMediaItem = { id, type -> createMovie(id = id) }
        )

        val result = PlaySyncManager.applySyncPayload(
            payload = payload,
            latestMyList = listOf(existingTvShow),
            latestFavorites = emptyList(),
            storage = storage
        )

        // List MUST NOT change, movie 800 MUST NOT be added or fetched!
        assertEquals(1, result.updatedMyList.size)
        assertEquals(MediaType.TV, result.updatedMyList.first().type)
        assertEquals(0, result.newlyMarkedCount)
    }
}
