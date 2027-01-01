package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.hasMedia
import com.kaan.watchlist.domain.model.mediaKey

/** Arkadaşların gördüğü kopyanın yerel listeden üretilmesi. Not, e-posta ve yalnızca izlenecekler listesinde duran yapım girmez. */
object SocialCopyRules {
    const val MAX_WATCHING = 20

    /** [counts]: "1396_2" -> sezondaki bölüm sayısı. */
    fun build(
        myList: List<MediaItem>,
        favorites: List<MediaItem>,
        settings: FriendSettings,
        hidden: Set<String>,
        counts: Map<String, Int>,
        now: Long
    ): SocialCopy {
        if (!settings.on) return SocialCopy()
        val visibleList = myList.filter { SocialKeys.of(it.type, it.id) !in hidden }
        val items = (visibleList + favorites.filter { SocialKeys.of(it.type, it.id) !in hidden }).distinctBy { it.mediaKey }.filter { it.id > 0 }

        val titles = LinkedHashMap<String, SharedTitle>()
        for (item in items) {
            val title = SharedTitle(
                title = cleanTitle(item.title),
                poster = cleanImage(item.posterPath),
                position = if (settings.watched) item.position else null,
                done = settings.watched && item.isWatched,
                rating = if (settings.ratings) item.userRating?.takeIf { it in 1..10 } else null,
                favorite = settings.favorites && favorites.hasMedia(item.id, item.type)
            )
            if (!title.isEmpty) titles[SocialKeys.of(item.type, item.id)] = title
        }

        val watching = if (!settings.watched) emptyMap() else items
            .mapNotNull { item -> item.position?.let { Triple(item, it, item.watchedEpisodes.values.max().coerceIn(1, now)) } }
            .sortedByDescending { it.third }
            .take(MAX_WATCHING)
            .associate { (item, at, time) ->
                SocialKeys.of(item.type, item.id) to WatchingNow(
                    cleanTitle(item.title), cleanImage(item.posterPath), cleanImage(item.backdropPath),
                    at.season, at.episode, counts[countKey(item.id, at.season)]?.coerceAtLeast(at.episode), item.isWatched, time
                )
            }

        val ratings = visibleList.mapNotNull { it.userRating?.takeIf { rating -> rating in 1..10 } }
        val summary = SocialSummary(
            watched = if (settings.watched) visibleList.count { it.isWatched } else null,
            episodes = if (settings.watched) visibleList.sumOf { it.watchedEpisodes.size } else null,
            average = if (settings.ratings && ratings.isNotEmpty()) Math.round(ratings.average() * 10) / 10.0 else null
        )
        return SocialCopy(summary, watching, titles)
    }

    /** Buluttaki [base] ile olması gereken [wanted] arasındaki yazmalar; yollar social/{uid} altındadır, null siler. */
    fun diff(base: SocialCopy, wanted: SocialCopy): Map<String, Any?> = buildMap {
        if (base.summary != wanted.summary) put("summary", SocialCodec.write(wanted.summary))
        changes("watching", base.watching, wanted.watching) { SocialCodec.write(it) }
        changes("titles", base.titles, wanted.titles) { SocialCodec.write(it) }
    }

    private fun <T> MutableMap<String, Any?>.changes(node: String, base: Map<String, T>, wanted: Map<String, T>, write: (T) -> Any?) {
        for ((key, value) in wanted) if (base[key] != value) put("$node/$key", write(value))
        for (key in base.keys) if (key !in wanted) put("$node/$key", null)
    }

    fun countKey(tvId: Int, season: Int) = "${tvId}_$season"

    /** Bölüm sayısı bilinmeyen "izliyor" kayıtları: dizi ve sezon. */
    fun missingCounts(copy: SocialCopy): List<Pair<Int, Int>> =
        copy.watching.filter { it.value.count == null }.mapNotNull { (key, value) -> SocialKeys.parse(key)?.let { it.first to value.season } }

    fun cleanTitle(title: String): String = title.trim().take(200).ifEmpty { "?" }

    fun cleanImage(path: String?): String? = path?.takeIf { IMAGE.matches(it) }

    private val IMAGE = Regex("/[A-Za-z0-9._-]{1,100}")
}

/** Kaydın yapım listesindeki karşılığı; listede yoksa favorilerden. */
fun findOwn(key: String, myList: List<MediaItem>, favorites: List<MediaItem>): MediaItem? {
    val (id, type) = SocialKeys.parse(key) ?: return null
    return myList.findMedia(id, type) ?: favorites.findMedia(id, type)
}
