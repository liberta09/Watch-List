package com.kaan.watchlist.util

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayBridgeTest {

    private fun media(id: Int, type: MediaType, isFavorite: Boolean = false, isInList: Boolean = false, addedAt: Long? = null) =
        MediaItem(
            id = id, title = "T$id", posterPath = "/p$id.jpg", backdropPath = null, year = "2020", overview = "",
            type = type, isFavorite = isFavorite, isInList = isInList, addedAt = addedAt
        )

    private fun progress(
        type: String = "movie", id: Int = 603, s: Int = 0, e: Int = 0,
        pos: Long = 45_000, dur: Long = 100_000, at: Long = 1, title: String = "Matrix", poster: String? = "/m.jpg"
    ) = PlayProgressItem(type, id, s, e, pos, dur, at, title, poster)

    // --- Play'de devam et ---

    @Test fun progressSanitizeKeepsValidNewestFirst() {
        val items = PlayProgressRules.sanitize(
            listOf(
                progress(id = 1, at = 5),
                progress(type = "TV", id = 2, s = 1, e = 3, at = 9),
                progress(id = 3, dur = 0),          // süre yok
                progress(id = 4, pos = 100_000),    // bitmiş
                progress(id = 5, pos = 0),          // başlamamış
                progress(id = 0),                   // TMDB yok
                progress(type = "anime", id = 6),   // tür yok
                progress(id = 7, title = "  "),     // başlık yok
                progress(id = 1, at = 2)            // tekrar (eski)
            )
        )
        assertEquals(listOf(2, 1), items.map { it.tmdbId })
        assertEquals("tv", items[0].type)
        assertEquals(1 to 3, items[0].season to items[0].episode)
    }

    @Test fun progressMovieHasNoEpisodeAndBadPosterIsDropped() {
        val item = PlayProgressRules.sanitize(listOf(progress(s = 2, e = 4, poster = "https://evil/x.jpg"))).single()
        assertEquals(0 to 0, item.season to item.episode)
        assertNull(item.posterPath)
    }

    @Test fun progressIsCapped() {
        val rows = (1..40).map { progress(id = it, at = it.toLong()) }
        assertEquals(PlayProgressRules.MAX_ITEMS, PlayProgressRules.sanitize(rows).size)
    }

    @Test fun percentIsClamped() {
        assertEquals(45, PlayProgressRules.percent(45_000, 100_000))
        assertEquals(1, PlayProgressRules.percent(100, 100_000))
        assertEquals(99, PlayProgressRules.percent(99_900, 100_000))
        assertEquals(0, PlayProgressRules.percent(10, 0))
    }

    @Test fun playLinkOpensEpisodeOrMovie() {
        assertEquals("play://open?type=tv&tmdb=1396&s=2&e=5", PlayProgressRules.playLink(progress(type = "tv", id = 1396, s = 2, e = 5)))
        assertEquals("play://open?type=movie&tmdb=603", PlayProgressRules.playLink(progress()))
    }

    // --- Favoriler: yalnızca ekle ---

    private val fetchCalls = mutableListOf<Pair<Int, MediaType>>()
    private val fetch: suspend (Int, MediaType) -> MediaItem? = { id, type -> fetchCalls.add(id to type); media(id, type) }

    private fun sync(
        play: List<PlayFavoriteItem>,
        myList: List<MediaItem> = emptyList(),
        favorites: List<MediaItem> = emptyList(),
        storage: PlaySyncStorage = InMemoryPlaySyncStorage()
    ): PlayFavoritesResult = runBlocking {
        val payload = PlayFavoritesSync.preparePayload(play, myList, favorites, storage, fetch)
        PlayFavoritesSync.applyPayload(payload, myList, favorites, storage)
    }

    @Test fun newPlayFavoriteIsAdded() {
        val r = sync(listOf(PlayFavoriteItem("movie", 603, 50, "Matrix", "/m.jpg")))
        assertEquals(1, r.addedCount)
        val fav = r.updatedFavorites.single()
        assertEquals(603 to MediaType.MOVIE, fav.id to fav.type)
        assertTrue(fav.isFavorite)
        assertEquals(50L, fav.addedAt)
        assertEquals(listOf("fav_movie_603" to 50L), r.processedKeysToSave)
    }

    @Test fun listItemIsReusedAndMarkedFavoriteWithoutFetch() {
        val inList = media(1396, MediaType.TV, isInList = true, addedAt = 7)
        val r = sync(listOf(PlayFavoriteItem("tv", 1396, 50, "BB", null)), myList = listOf(inList))
        assertEquals(1, r.addedCount)
        assertTrue(fetchCalls.isEmpty())
        assertTrue(r.updatedMyList.single().isFavorite)
        assertEquals(7L, r.updatedFavorites.single().addedAt)
    }

    @Test fun existingFavoriteIsOnlyMarkedProcessed() {
        val r = sync(listOf(PlayFavoriteItem("movie", 603, 50, "M", null)), favorites = listOf(media(603, MediaType.MOVIE, isFavorite = true)))
        assertEquals(0, r.addedCount)
        assertEquals(1, r.updatedFavorites.size)
        assertEquals(listOf("fav_movie_603" to 50L), r.processedKeysToSave)
    }

    @Test fun sameIdDifferentTypeIsSkipped() {
        val r1 = sync(listOf(PlayFavoriteItem("tv", 603, 50, "M", null)), favorites = listOf(media(603, MediaType.MOVIE, isFavorite = true)))
        assertEquals(0, r1.addedCount)
        assertTrue(r1.processedKeysToSave.isEmpty())
        val r2 = sync(listOf(PlayFavoriteItem("tv", 603, 50, "M", null)), myList = listOf(media(603, MediaType.MOVIE, isInList = true)))
        assertEquals(0, r2.addedCount)
        assertTrue(r2.updatedFavorites.isEmpty())
    }

    @Test fun manuallyRemovedFavoriteIsNotReAdded() {
        val storage = InMemoryPlaySyncStorage()
        val first = sync(listOf(PlayFavoriteItem("movie", 603, 50, "M", null)), storage = storage)
        first.processedKeysToSave.forEach { (k, v) -> storage.putLong(k, v) }
        // Kullanıcı Watch List'te çıkardı.
        PlayFavoritesSync.markRemoved(storage, MediaType.MOVIE, 603, now = 100)
        val again = sync(listOf(PlayFavoriteItem("movie", 603, 50, "M", null)), storage = storage)
        assertEquals(0, again.addedCount)
        assertTrue(again.updatedFavorites.isEmpty())
    }

    @Test fun removedBeforeFirstSyncIsNotAddedButNewerPlayFavoriteIs() {
        val storage = InMemoryPlaySyncStorage()
        PlayFavoritesSync.markRemoved(storage, MediaType.MOVIE, 603, now = 100)
        assertEquals(0, sync(listOf(PlayFavoriteItem("movie", 603, 99, "M", null)), storage = storage).addedCount)
        assertEquals(1, sync(listOf(PlayFavoriteItem("movie", 603, 150, "M", null)), storage = storage).addedCount)
    }

    @Test fun fetchFailureLeavesItemUnprocessed() {
        runBlocking {
            val storage = InMemoryPlaySyncStorage()
            val play = listOf(PlayFavoriteItem("movie", 9, 50, "X", null))
            val payload = PlayFavoritesSync.preparePayload(play, emptyList(), emptyList(), storage) { _, _ -> throw RuntimeException("ağ") }
            val r = PlayFavoritesSync.applyPayload(payload, emptyList(), emptyList(), storage)
            assertEquals(0, r.addedCount)
            assertTrue(r.processedKeysToSave.isEmpty())
        }
    }

    @Test fun applyUsesLatestListsAddedMeanwhile() {
        runBlocking {
            val storage = InMemoryPlaySyncStorage()
            val play = listOf(PlayFavoriteItem("movie", 603, 50, "M", null))
            val payload = PlayFavoritesSync.preparePayload(play, emptyList(), emptyList(), storage, fetch)
            // Hazırlıktan sonra kullanıcı aynı içeriği favoriye ekledi: çift kayıt olmamalı.
            val latest = listOf(media(603, MediaType.MOVIE, isFavorite = true))
            val r = PlayFavoritesSync.applyPayload(payload, emptyList(), latest, storage)
            assertEquals(0, r.addedCount)
            assertEquals(1, r.updatedFavorites.size)
        }
    }

    @Test fun neverRemovesAnything() {
        val existing = listOf(media(1, MediaType.MOVIE, isFavorite = true), media(2, MediaType.TV, isFavorite = true))
        val r = sync(listOf(PlayFavoriteItem("movie", 3, 50, "X", null)), favorites = existing)
        assertEquals(listOf(1, 2, 3), r.updatedFavorites.map { it.id })
    }

    // --- İmza denetimi ---

    @Test fun callerRules() {
        val good = "AA:BB"
        assertTrue(PlayCallerRules.isTrusted("com.kaan.play", "com.kaan.play", "aabb") { listOf(good) })
        assertFalse(PlayCallerRules.isTrusted("com.evil", "com.kaan.play", "aabb") { listOf(good) })
        assertFalse(PlayCallerRules.isTrusted("com.kaan.play", "com.kaan.play", "aabb") { listOf("ccdd") })
        assertFalse(PlayCallerRules.isTrusted("com.kaan.play", "com.kaan.play", "aabb") { listOf(good, "ccdd") })
        assertFalse(PlayCallerRules.isTrusted("com.kaan.play", "com.kaan.play", "aabb") { null })
        assertFalse(PlayCallerRules.isTrusted(null, "com.kaan.play", "aabb") { listOf(good) })
        assertTrue(PlayCallerRules.isAuthorizedCaller(listOf("x", "com.kaan.play"), "com.kaan.play", "aabb") { listOf(good) })
        assertFalse(PlayCallerRules.isAuthorizedCaller(listOf("com.android.shell"), "com.kaan.play", "aabb") { listOf(good) })
    }

    @Test fun playCertIsRealSha256() {
        assertTrue(Regex("[0-9a-f]{64}").matches(PlayBridgeClient.PLAY_CERT_SHA256))
    }
}
