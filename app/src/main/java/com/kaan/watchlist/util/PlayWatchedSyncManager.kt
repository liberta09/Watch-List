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

class PrefsPlaySyncStorage(context: Context) : PlaySyncStorage {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("play_sync_prefs", Context.MODE_PRIVATE)

    override fun getLong(key: String, defaultValue: Long): Long {
        return prefs.getLong(key, defaultValue)
    }

    override fun putLong(key: String, value: Long) {
        val existing = prefs.getLong(key, 0L)
        val newTime = maxOf(value, existing)
        prefs.edit().putLong(key, newTime).apply()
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

data class PlaySyncResult(
    val updatedList: List<MediaItem>,
    val newlyMarkedCount: Int,
    val queuedTraktItems: List<SyncQueueItem>
)

object PlaySyncManager {

    suspend fun processSync(
        playItems: List<PlayWatchedItem>,
        currentList: List<MediaItem>,
        storage: PlaySyncStorage,
        fetchTmdbMediaItem: suspend (tmdbId: Int, type: MediaType) -> MediaItem?
    ): PlaySyncResult {
        val workingList = currentList.toMutableList()
        var newlyMarkedCount = 0
        val queuedTraktItems = mutableListOf<SyncQueueItem>()

        for (playItem in playItems) {
            val isMovie = playItem.type.equals("movie", ignoreCase = true)
            val mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV
            val key = PlaySyncStore.buildKey(playItem.type, playItem.tmdbId, playItem.season, playItem.episode)
            val lastProcessed = storage.getLong(key, 0L)

            // Rule 5: Skip if watchedAt is not newer than lastProcessed/unmarked time
            if (playItem.watchedAt <= lastProcessed) {
                continue
            }

            var index = workingList.indexOfFirst { it.id == playItem.tmdbId }
            var item: MediaItem? = if (index != -1) workingList[index] else null

            // Rule 2: If item not in list, fetch details from TMDB
            if (item == null) {
                val fetched = try {
                    fetchTmdbMediaItem(playItem.tmdbId, mediaType)
                } catch (e: Exception) {
                    null
                }
                if (fetched == null) {
                    // Rule 6: TMDB request failed -> do not mark processed, skip for retry next time
                    continue
                }
                item = fetched.copy(isInList = true)
                workingList.add(item)
                index = workingList.lastIndex
            }

            if (isMovie) {
                if (item.isWatched) {
                    // Rule 4: Already watched -> do not touch, do not send to Trakt again
                    storage.putLong(key, maxOf(lastProcessed, playItem.watchedAt))
                } else {
                    // Rule 2 & 3: Mark movie as watched using Play's watchedAt
                    val updated = item.copy(
                        isInList = true,
                        isWatched = true,
                        watchedAt = playItem.watchedAt,
                        addedAt = item.addedAt ?: playItem.watchedAt
                    )
                    workingList[index] = updated
                    newlyMarkedCount++
                    queuedTraktItems.add(
                        SyncQueueItem(
                            actionType = SyncActionType.WATCHED_MOVIE,
                            mediaType = MediaType.MOVIE,
                            tmdbId = playItem.tmdbId,
                            watchedAt = playItem.watchedAt
                        )
                    )
                    storage.putLong(key, playItem.watchedAt)
                }
            } else {
                val epKey = "S${playItem.season}_E${playItem.episode}"
                if (item.watchedEpisodes.containsKey(epKey)) {
                    // Rule 4: Already watched episode -> do not touch, do not send to Trakt again
                    storage.putLong(key, maxOf(lastProcessed, playItem.watchedAt))
                } else {
                    // Rule 2 & 3: Mark episode as watched using Play's watchedAt
                    val newWatchedEpisodes = item.watchedEpisodes.toMutableMap()
                    newWatchedEpisodes[epKey] = playItem.watchedAt

                    // Rule 2: Ensure lastWatchedSeason and lastWatchedEpisode do not regress
                    val curSeason = item.lastWatchedSeason
                    val curEp = item.lastWatchedEpisode
                    val (newSeason, newEp) = if (curSeason == null || curEp == null) {
                        playItem.season to playItem.episode
                    } else if (playItem.season > curSeason || (playItem.season == curSeason && playItem.episode > curEp)) {
                        playItem.season to playItem.episode
                    } else {
                        curSeason to curEp
                    }

                    val updated = item.copy(
                        isInList = true,
                        watchedEpisodes = newWatchedEpisodes,
                        lastWatchedSeason = newSeason,
                        lastWatchedEpisode = newEp,
                        addedAt = item.addedAt ?: playItem.watchedAt
                    )
                    workingList[index] = updated
                    newlyMarkedCount++
                    queuedTraktItems.add(
                        SyncQueueItem(
                            actionType = SyncActionType.WATCHED_EPISODES,
                            mediaType = MediaType.TV,
                            tmdbId = playItem.tmdbId,
                            season = playItem.season,
                            episode = playItem.episode,
                            watchedAt = playItem.watchedAt
                        )
                    )
                    storage.putLong(key, playItem.watchedAt)
                }
            }
        }

        return PlaySyncResult(
            updatedList = workingList,
            newlyMarkedCount = newlyMarkedCount,
            queuedTraktItems = queuedTraktItems
        )
    }
}
