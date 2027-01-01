package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.NextEpisodeRules

/** Sezon ve bölüm; karşılaştırma dizideki sıraya göredir. */
data class EpisodeAt(val season: Int, val episode: Int) : Comparable<EpisodeAt> {
    override fun compareTo(other: EpisodeAt): Int = compareValuesBy(this, other, { it.season }, { it.episode })
}

/** Arkadaşların neleri görebileceği. Kapalı olan hiç yazılmaz; kural da reddeder. */
data class FriendSettings(
    val on: Boolean = false,
    val watched: Boolean = true,
    val ratings: Boolean = true,
    val favorites: Boolean = true,
    val nameChangedAt: Long? = null
)

data class SocialSummary(val watched: Int? = null, val episodes: Int? = null, val average: Double? = null)

/** "Şu an izliyor" ve bölüm çizgisi için. [count]: sezondaki bölüm sayısı, bilinmiyorsa null. */
data class WatchingNow(
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val season: Int,
    val episode: Int,
    val count: Int?,
    val done: Boolean,
    val at: Long
) {
    val position: EpisodeAt get() = EpisodeAt(season, episode)
}

data class SharedTitle(
    val title: String,
    val poster: String?,
    val position: EpisodeAt? = null,
    val done: Boolean = false,
    val rating: Int? = null,
    val favorite: Boolean = false
) {
    val isEmpty: Boolean get() = position == null && !done && rating == null && !favorite
}

/** Anahtarlar "TV_1396". */
data class SocialCopy(
    val summary: SocialSummary = SocialSummary(),
    val watching: Map<String, WatchingNow> = emptyMap(),
    val titles: Map<String, SharedTitle> = emptyMap()
)

/** Bir yapımın bir gündeki bütün işleri. Kimliği "20270101_TV_1396". */
data class SocialActivity(
    val key: String,
    val title: String,
    val poster: String?,
    val at: Long,
    val episodes: Set<EpisodeAt> = emptySet(),
    val started: Boolean = false,
    /** O gün bitirilen sezon. */
    val season: Int? = null,
    /** Filmi izledi veya diziyi bitirdi. */
    val done: Boolean = false,
    val rating: Int? = null,
    val favorite: Boolean = false
) {
    val isEmpty: Boolean get() = episodes.isEmpty() && !started && season == null && !done && rating == null && !favorite
}

object SocialKeys {
    private val KEY = Regex("(TV|MOVIE)_([0-9]{1,9})")

    fun of(type: MediaType, id: Int) = "${type.name}_$id"

    fun parse(key: String): Pair<Int, MediaType>? = KEY.matchEntire(key)?.let { it.groupValues[2].toInt() to MediaType.valueOf(it.groupValues[1]) }

    fun isTv(key: String) = key.startsWith("TV_")
}

/** İzlenen bölümler; özel bölümler (0. sezon) sayılmaz. */
val MediaItem.episodesSeen: Set<EpisodeAt>
    get() = if (type != MediaType.TV) emptySet() else watchedEpisodes.keys.mapNotNullTo(mutableSetOf()) { key ->
        NextEpisodeRules.parseKey(key)?.takeIf { it.first in 1..999 && it.second in 1..9999 }?.let { EpisodeAt(it.first, it.second) }
    }

/** Dizide gelinen en ileri bölüm. */
val MediaItem.position: EpisodeAt? get() = episodesSeen.maxOrNull()
