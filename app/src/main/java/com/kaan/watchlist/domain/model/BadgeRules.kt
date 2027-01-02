package com.kaan.watchlist.domain.model

import java.util.Calendar
import java.util.TimeZone

enum class BadgeKind(val target: Int) { FIRST_MOVIES(10), EPISODES(100), NIGHT_OWL(5), MARATHON(6), CRITIC(50), HOURS(1000), COLLECTOR(5), CREW(3) }

data class Badge(val kind: BadgeKind, val value: Int) {
    val isEarned: Boolean get() = value >= kind.target
}

/** Rozetler her seferinde izleme kaydından hesaplanır, saklanmaz. Android'siz, birim testli. */
object BadgeRules {
    private const val GAP_MS = 5 * 60 * 1000L
    private const val NIGHT_END = 5

    /** [ownLists]: kullanıcının kendi listeleri; boş olanlar ve başkasının ortak listesi "yaptığı liste" sayılmaz. */
    fun of(list: List<MediaItem>, favorites: List<MediaItem>, ownLists: List<OwnList> = emptyList(), zone: TimeZone = TimeZone.getDefault()): List<Badge> {
        val stats = WatchStats.of(list)
        val times = spaced(list.flatMap { it.watchedEpisodes.values })
        val date = Calendar.getInstance(zone)
        fun Long.at() = date.also { it.timeInMillis = this }
        val night = times.count { it.at().get(Calendar.HOUR_OF_DAY) < NIGHT_END }
        val busiest = times.groupingBy { time -> time.at().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) } }.eachCount().values.maxOrNull() ?: 0
        val rated = (list + favorites).filter { it.userRating != null }.distinctBy { it.mediaKey }.size
        return BadgeKind.entries.map { kind ->
            Badge(
                kind,
                when (kind) {
                    BadgeKind.FIRST_MOVIES -> stats.watchedMovies
                    BadgeKind.EPISODES -> stats.episodes
                    BadgeKind.NIGHT_OWL -> night
                    BadgeKind.MARATHON -> busiest
                    BadgeKind.CRITIC -> rated
                    BadgeKind.HOURS -> stats.hours
                    BadgeKind.COLLECTOR -> ownLists.count { it.isMine && it.items.isNotEmpty() }
                    BadgeKind.CREW -> ownLists.maxOfOrNull { it.group?.members?.size ?: 0 } ?: 0
                }
            )
        }
    }

    /** Sezonu topluca işaretlemek veya içe aktarmak tek kayıt sayılsın: aralarında 5 dakika olmayanlar elenir. */
    internal fun spaced(times: List<Long>): List<Long> = times.sorted().fold(mutableListOf()) { kept, time ->
        if (kept.isEmpty() || time - kept.last() >= GAP_MS) kept += time
        kept
    }
}
