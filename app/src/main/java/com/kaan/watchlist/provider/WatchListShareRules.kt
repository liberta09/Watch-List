package com.kaan.watchlist.provider

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType

/**
 * Play'e verilen izlenecekler (`content://com.kaan.watchlist.list/items`). Android'siz, birim testli.
 * Yalnızca izleme listesindeki, izlenmemiş film ve tamamlanmamış diziler; başlık + afiş + eklenme zamanı.
 */
object WatchListShareRules {
    const val AUTHORITY = "com.kaan.watchlist.list"
    const val PATH_ITEMS = "items"

    const val COL_TYPE = "type"
    const val COL_TMDB_ID = "tmdb_id"
    const val COL_TITLE = "title"
    const val COL_POSTER_PATH = "poster_path"
    const val COL_ADDED_AT = "added_at"
    val COLUMNS: List<String> = listOf(COL_TYPE, COL_TMDB_ID, COL_TITLE, COL_POSTER_PATH, COL_ADDED_AT)

    data class SharedItem(val type: String, val tmdbId: Int, val title: String, val posterPath: String?, val addedAt: Long)

    /**
     * Film: izlendi değilse. Dizi: izlendi değilse ve bilinen bölüm sayısının tamamı izlenmemişse
     * (`totalEpisodes` bilinmiyorsa izlenen bölüm sayısına bakılmaz). TMDB kimliği > 0, başlık boş değil.
     * Tür + kimlik başına bir satır; yeni eklenen önce.
     */
    fun items(myList: List<MediaItem?>): List<SharedItem> =
        myList.asSequence()
            .filterNotNull()
            .mapNotNull { item -> runCatching { toShared(item) }.getOrNull() }
            .sortedByDescending { it.addedAt }
            .distinctBy { it.type to it.tmdbId }
            .toList()

    @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
    private fun toShared(item: MediaItem): SharedItem? {
        val type = item.type ?: return null // Gson kayıtlarında null gelebilir
        if (item.id <= 0 || item.isWatched) return null
        if (type == MediaType.TV && isCompleted(item)) return null
        val title = (item.title ?: "").trim().takeIf { it.isNotEmpty() } ?: return null
        val poster = item.posterPath?.trim()?.takeIf { it.startsWith("/") && !it.startsWith("//") && it.length > 1 }
        return SharedItem(
            type = if (type == MediaType.MOVIE) "movie" else "tv",
            tmdbId = item.id,
            title = title,
            posterPath = poster,
            addedAt = item.addedAt ?: 0L
        )
    }

    @Suppress("USELESS_ELVIS")
    fun isCompleted(item: MediaItem): Boolean {
        val total = item.totalEpisodes ?: return false
        if (total <= 0) return false
        return (item.watchedEpisodes ?: emptyMap()).size >= total
    }
}
