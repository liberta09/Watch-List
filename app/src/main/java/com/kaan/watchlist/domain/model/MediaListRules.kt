package com.kaan.watchlist.domain.model

/** TMDB'de bir film ile bir dizi aynı id'yi taşıyabilir; bir yapımın kimliği her zaman id + türdür. */
typealias MediaKey = Pair<Int, MediaType>

val MediaItem.mediaKey: MediaKey get() = id to type

fun List<MediaItem>.indexOfMedia(id: Int, type: MediaType?): Int = indexOfFirst { it.id == id && it.type == type }

fun List<MediaItem>.findMedia(id: Int, type: MediaType?): MediaItem? = find { it.id == id && it.type == type }

fun List<MediaItem>.hasMedia(id: Int, type: MediaType?): Boolean = indexOfMedia(id, type) != -1

/** İzleme listesi ve favorilerde id + tür ile çalışan, Android'siz işlemler. */
object MediaListRules {

    /** Listede varsa çıkarır, yoksa izlenmemiş olarak ekler. */
    fun toggleInList(list: List<MediaItem>, item: MediaItem, now: Long): List<MediaItem> =
        if (list.hasMedia(item.id, item.type)) {
            remove(list, item)
        } else {
            list + item.copy(isInList = true, isWatched = false, addedAt = item.addedAt ?: now)
        }

    fun remove(list: List<MediaItem>, item: MediaItem): List<MediaItem> {
        val index = list.indexOfMedia(item.id, item.type)
        return if (index == -1) list else list.filterIndexed { i, _ -> i != index }
    }

    /** Yalnızca aynı id + türdeki kaydı değiştirir; kayıt yoksa liste aynen döner. */
    fun update(list: List<MediaItem>, id: Int, type: MediaType?, transform: (MediaItem) -> MediaItem): List<MediaItem> {
        val index = list.indexOfMedia(id, type)
        if (index == -1) return list
        return list.toMutableList().also { it[index] = transform(it[index]) }
    }

    fun setWatched(list: List<MediaItem>, item: MediaItem, watched: Boolean, watchedAt: Long?): List<MediaItem> =
        update(list, item.id, item.type) { it.copy(isWatched = watched, watchedAt = watchedAt) }

    /** Notların anahtarı düz id: aynı id'li herhangi bir tür listede veya favorilerde kaldıysa not silinmez. */
    fun isNoteStillUsed(id: Int, myList: List<MediaItem>, favorites: List<MediaItem>): Boolean =
        myList.any { it.id == id } || favorites.any { it.id == id }

    /** Türü olmayan eski bildirimler için: kaydın türünü listeden, yoksa favorilerden bulur. */
    fun findType(id: Int, myList: List<MediaItem>, favorites: List<MediaItem>): MediaType? =
        (myList.find { it.id == id } ?: favorites.find { it.id == id })?.type
}
