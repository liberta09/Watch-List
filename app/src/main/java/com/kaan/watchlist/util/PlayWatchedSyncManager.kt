package com.kaan.watchlist.util

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.kaan.watchlist.data.repository.SyncActionType
import com.kaan.watchlist.data.repository.SyncQueueItem
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType

data class PlayWatchedItem(
    val type: String,     // "movie" or "tv"
    val tmdbId: Int,
    val season: Int = 0,
    val episode: Int = 0, // 0 for movie
    val watchedAt: Long   // epoch ms
)

interface PlaySyncStorage {
    fun getLong(key: String, defaultValue: Long = 0L): Long
    fun putLong(key: String, value: Long)
}

/** "Daha önce işlendi" kayıtları; her veri sahibinin (uid veya "guest") kendi dosyası vardır. */
class PrefsPlaySyncStorage(context: Context, owner: String) : PlaySyncStorage {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("${LEGACY_PREFS}_$owner", Context.MODE_PRIVATE)

    override fun getLong(key: String, defaultValue: Long): Long {
        return prefs.getLong(key, defaultValue)
    }

    override fun putLong(key: String, value: Long) {
        val existing = prefs.getLong(key, 0L)
        val newTime = maxOf(value, existing)
        prefs.edit().putLong(key, newTime).apply()
    }

    companion object {
        private const val LEGACY_PREFS = "play_sync_prefs_v2"

        fun delete(context: Context, owner: String) {
            context.deleteSharedPreferences("${LEGACY_PREFS}_$owner")
        }

        /** Güncellemede sahipsiz eski kayıtlar mevcut sahibe kopyalanır; eski dosya silinmez. */
        fun adoptLegacyRecords(context: Context, owner: String) {
            val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).all
            if (legacy.isEmpty()) return
            context.getSharedPreferences("${LEGACY_PREFS}_$owner", Context.MODE_PRIVATE).edit().apply {
                for ((key, value) in legacy) if (value is Long) putLong(key, value)
            }.commit()
        }
    }
}

object PlaySyncLoadingGate {
    fun isDataReady(isLoggedInUser: Boolean, myListLoaded: Boolean, favsLoaded: Boolean): Boolean {
        return if (!isLoggedInUser) {
            true
        } else {
            myListLoaded && favsLoaded
        }
    }
}

object PlaySyncStore {
    fun buildKey(type: String, tmdbId: Int, season: Int = 0, episode: Int = 0): String {
        return if (type.equals("movie", ignoreCase = true)) {
            "movie_$tmdbId"
        } else {
            if (season > 0 && episode > 0) {
                "tv_${tmdbId}_S${season}_E${episode}"
            } else {
                "tv_$tmdbId"
            }
        }
    }

    fun buildKey(mediaType: MediaType, tmdbId: Int, season: Int? = null, episode: Int? = null): String {
        return if (mediaType == MediaType.MOVIE) {
            "movie_$tmdbId"
        } else {
            if (season != null && episode != null && season > 0 && episode > 0) {
                "tv_${tmdbId}_S${season}_E${episode}"
            } else {
                "tv_$tmdbId"
            }
        }
    }

    fun markUnmarked(storage: PlaySyncStorage, mediaType: MediaType, tmdbId: Int, season: Int? = null, episode: Int? = null) {
        val key = buildKey(mediaType, tmdbId, season, episode)
        val now = System.currentTimeMillis()
        val existing = storage.getLong(key, 0L)
        storage.putLong(key, maxOf(now, existing))
    }
}

object PlayWatchedContentProviderClient {
    fun queryPlayWatchedItems(context: Context): List<PlayWatchedItem> {
        val items = mutableListOf<PlayWatchedItem>()
        val uri = Uri.parse("content://com.kaan.play.watched/items")
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val typeIdx = cursor.getColumnIndex("type")
                val idIdx = cursor.getColumnIndex("tmdb_id")
                val seasonIdx = cursor.getColumnIndex("season")
                val episodeIdx = cursor.getColumnIndex("episode")
                val watchedAtIdx = cursor.getColumnIndex("watched_at")

                if (typeIdx != -1 && idIdx != -1 && watchedAtIdx != -1) {
                    while (cursor.moveToNext()) {
                        val type = cursor.getString(typeIdx) ?: ""
                        val tmdbId = cursor.getInt(idIdx)
                        val season = if (seasonIdx != -1) cursor.getInt(seasonIdx) else 0
                        val episode = if (episodeIdx != -1) cursor.getInt(episodeIdx) else 0
                        val watchedAt = cursor.getLong(watchedAtIdx)

                        if (tmdbId > 0 && (type.equals("movie", ignoreCase = true) || type.equals("tv", ignoreCase = true))) {
                            items.add(
                                PlayWatchedItem(
                                    type = type.lowercase(),
                                    tmdbId = tmdbId,
                                    season = season,
                                    episode = episode,
                                    watchedAt = watchedAt
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: SecurityException) {
            // Play app not installed or no permission -> handle silently
        } catch (e: Exception) {
            // Any other exception -> handle silently
        }
        return items
    }
}

data class PlaySyncPayload(
    val playItems: List<PlayWatchedItem>,
    val fetchedTmdbItems: Map<Pair<Int, MediaType>, MediaItem>
)

data class PlaySyncResult(
    val updatedMyList: List<MediaItem>,
    val updatedFavorites: List<MediaItem>,
    val newlyMarkedCount: Int,
    val queuedTraktItems: List<SyncQueueItem>,
    val processedKeysToSave: List<Pair<String, Long>>
)

object PlaySyncManager {

    suspend fun prepareSyncPayload(
        playItems: List<PlayWatchedItem>,
        myList: List<MediaItem>,
        favorites: List<MediaItem>,
        storage: PlaySyncStorage,
        fetchTmdbMediaItem: suspend (tmdbId: Int, type: MediaType) -> MediaItem?
    ): PlaySyncPayload {
        val pendingItems = mutableListOf<PlayWatchedItem>()
        val fetchedTmdbItems = mutableMapOf<Pair<Int, MediaType>, MediaItem>()

        for (playItem in playItems) {
            val isMovie = playItem.type.equals("movie", ignoreCase = true)
            val mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV
            val tmdbId = playItem.tmdbId
            val key = PlaySyncStore.buildKey(playItem.type, tmdbId, playItem.season, playItem.episode)
            val lastProcessed = storage.getLong(key, 0L)

            if (playItem.watchedAt <= lastProcessed) {
                continue
            }

            val existsInMyList = myList.any { it.id == tmdbId && it.type == mediaType }
            val existsInFavs = favorites.any { it.id == tmdbId && it.type == mediaType }

            if (!existsInMyList && !existsInFavs) {
                val hasDifferentTypeInList = myList.any { it.id == tmdbId && it.type != mediaType }
                val hasDifferentTypeInFavs = favorites.any { it.id == tmdbId && it.type != mediaType }
                if (hasDifferentTypeInList || hasDifferentTypeInFavs) {
                    continue
                }

                val cacheKey = tmdbId to mediaType
                if (!fetchedTmdbItems.containsKey(cacheKey)) {
                    val fetched = try {
                        fetchTmdbMediaItem(tmdbId, mediaType)
                    } catch (e: Exception) {
                        null
                    }
                    if (fetched != null) {
                        fetchedTmdbItems[cacheKey] = fetched
                        pendingItems.add(playItem)
                    }
                } else {
                    pendingItems.add(playItem)
                }
            } else {
                pendingItems.add(playItem)
            }
        }

        return PlaySyncPayload(
            playItems = pendingItems,
            fetchedTmdbItems = fetchedTmdbItems
        )
    }

    fun applySyncPayload(
        payload: PlaySyncPayload,
        latestMyList: List<MediaItem>,
        latestFavorites: List<MediaItem>,
        storage: PlaySyncStorage
    ): PlaySyncResult {
        val workingMyList = latestMyList.toMutableList()
        val workingFavorites = latestFavorites.toMutableList()
        var newlyMarkedCount = 0
        val queuedTraktItems = mutableListOf<SyncQueueItem>()
        val processedKeysToSave = mutableListOf<Pair<String, Long>>()

        for (playItem in payload.playItems) {
            val isMovie = playItem.type.equals("movie", ignoreCase = true)
            val mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV
            val tmdbId = playItem.tmdbId
            val key = PlaySyncStore.buildKey(playItem.type, tmdbId, playItem.season, playItem.episode)
            val lastProcessed = storage.getLong(key, 0L)

            if (playItem.watchedAt <= lastProcessed) {
                continue
            }

            var listIndex = workingMyList.indexOfFirst { it.id == tmdbId && it.type == mediaType }
            val favIndex = workingFavorites.indexOfFirst { it.id == tmdbId && it.type == mediaType }

            if (listIndex == -1 && favIndex == -1) {
                val hasDifferentTypeInList = workingMyList.any { it.id == tmdbId && it.type != mediaType }
                val hasDifferentTypeInFavs = workingFavorites.any { it.id == tmdbId && it.type != mediaType }
                if (hasDifferentTypeInList || hasDifferentTypeInFavs) {
                    continue
                }

                val fetched = payload.fetchedTmdbItems[tmdbId to mediaType] ?: continue
                val newItem = fetched.copy(isInList = true)
                workingMyList.add(newItem)
                listIndex = workingMyList.lastIndex
            }

            val targetItem = if (listIndex != -1) workingMyList[listIndex] else workingFavorites[favIndex]

            if (isMovie) {
                if (targetItem.isWatched) {
                    processedKeysToSave.add(key to playItem.watchedAt)
                } else {
                    val updated = targetItem.copy(
                        isWatched = true,
                        watchedAt = playItem.watchedAt,
                        addedAt = targetItem.addedAt ?: playItem.watchedAt
                    )
                    if (listIndex != -1) workingMyList[listIndex] = updated
                    if (favIndex != -1) workingFavorites[favIndex] = updated

                    newlyMarkedCount++
                    queuedTraktItems.add(
                        SyncQueueItem(
                            actionType = SyncActionType.WATCHED_MOVIE,
                            mediaType = MediaType.MOVIE,
                            tmdbId = tmdbId,
                            watchedAt = playItem.watchedAt
                        )
                    )
                    processedKeysToSave.add(key to playItem.watchedAt)
                }
            } else {
                val epKey = "S${playItem.season}_E${playItem.episode}"
                if (targetItem.watchedEpisodes.containsKey(epKey)) {
                    processedKeysToSave.add(key to playItem.watchedAt)
                } else {
                    val newWatchedEpisodes = targetItem.watchedEpisodes.toMutableMap()
                    newWatchedEpisodes[epKey] = playItem.watchedAt

                    val curSeason = targetItem.lastWatchedSeason
                    val curEp = targetItem.lastWatchedEpisode
                    val (newSeason, newEp) = if (curSeason == null || curEp == null) {
                        playItem.season to playItem.episode
                    } else if (playItem.season > curSeason || (playItem.season == curSeason && playItem.episode > curEp)) {
                        playItem.season to playItem.episode
                    } else {
                        curSeason to curEp
                    }

                    val updated = targetItem.copy(
                        watchedEpisodes = newWatchedEpisodes,
                        lastWatchedSeason = newSeason,
                        lastWatchedEpisode = newEp,
                        addedAt = targetItem.addedAt ?: playItem.watchedAt
                    )
                    if (listIndex != -1) workingMyList[listIndex] = updated
                    if (favIndex != -1) workingFavorites[favIndex] = updated

                    newlyMarkedCount++
                    queuedTraktItems.add(
                        SyncQueueItem(
                            actionType = SyncActionType.WATCHED_EPISODES,
                            mediaType = MediaType.TV,
                            tmdbId = tmdbId,
                            season = playItem.season,
                            episode = playItem.episode,
                            watchedAt = playItem.watchedAt
                        )
                    )
                    processedKeysToSave.add(key to playItem.watchedAt)
                }
            }
        }

        return PlaySyncResult(
            updatedMyList = workingMyList,
            updatedFavorites = workingFavorites,
            newlyMarkedCount = newlyMarkedCount,
            queuedTraktItems = queuedTraktItems,
            processedKeysToSave = processedKeysToSave
        )
    }
}
