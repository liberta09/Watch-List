package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem

data class FeedEntry(val uid: String, val id: String, val activity: SocialActivity)

/** [daysAgo]: 0 bugün, 1 dün. */
data class FeedDay(val daysAgo: Int, val time: Long, val entries: List<FeedEntry>)

/** Hareketin ilk satırı. */
sealed class FeedText {
    object MovieWatched : FeedText()
    object ShowFinished : FeedText()
    data class SeasonFinished(val season: Int) : FeedText()
    data class Ahead(val distance: Distance) : FeedText()
    object Started : FeedText()
    data class Episodes(val count: Int, val season: Int, val numbers: List<Int>) : FeedText()
    /** Birden çok sezona yayılan veya dağınık bölümler. */
    data class EpisodeCount(val count: Int) : FeedText()
    object Favorite : FeedText()
    object Rated : FeedText()
}

object FeedRules {
    const val MAX = 100

    fun feed(activity: Map<String, Map<String, SocialActivity>>, muted: Set<String>): List<FeedEntry> =
        activity.filterKeys { it !in muted }
            .flatMap { (uid, records) -> records.map { FeedEntry(uid, it.key, it.value) } }
            .sortedWith(compareByDescending<FeedEntry> { it.activity.at }.thenBy { it.uid }.thenBy { it.id })
            .take(MAX)

    /** [dayOf]: zamanın yerel gün numarası. */
    fun days(feed: List<FeedEntry>, now: Long, dayOf: (Long) -> Long): List<FeedDay> {
        val today = dayOf(now)
        return feed.groupBy { (today - dayOf(it.activity.at)).coerceAtLeast(0) }
            .toSortedMap().map { (ago, entries) -> FeedDay(ago.toInt(), entries.first().activity.at, entries) }
    }

    /** Arkadaşın bu dizide geldiği yer: kopyasındaki ve hareketindeki bölümlerden ilerideki. */
    fun position(activity: SocialActivity, watching: WatchingNow?): EpisodeAt? = listOfNotNull(activity.episodes.maxOrNull(), watching?.position).maxOrNull()

    fun text(activity: SocialActivity, own: MediaItem?, friendAt: EpisodeAt?): FeedText {
        if (activity.done) return if (SocialKeys.isTv(activity.key)) FeedText.ShowFinished else FeedText.MovieWatched
        activity.season?.let { return FeedText.SeasonFinished(it) }
        if (activity.episodes.isNotEmpty()) {
            val mine = own?.position
            if (mine != null && !own.isWatched && friendAt != null && friendAt > mine) return FeedText.Ahead(Distance.between(mine, friendAt))
            if (activity.started && activity.episodes.size == 1) return FeedText.Started
            val seasons = activity.episodes.map { it.season }.distinct()
            return if (seasons.size == 1 && (activity.episodes.size <= 3 || EpisodeRanges.of(activity.episodes).size == 1)) {
                FeedText.Episodes(activity.episodes.size, seasons[0], activity.episodes.map { it.episode }.sorted())
            } else FeedText.EpisodeCount(activity.episodes.size)
        }
        if (activity.started) return FeedText.Started
        return if (activity.favorite) FeedText.Favorite else FeedText.Rated
    }
}

/** Arkadaşın kimliği. [since]: arkadaşlığın başladığı an. */
data class Person(val uid: String, val username: String, val name: String, val since: Long = 0L) {
    val letter: String get() = name.firstOrNull { it.isLetterOrDigit() }?.toString() ?: username.take(1)
}

object PeopleRules {
    const val COLORS = 6
    const val MAX_FRIENDS = 200
    const val MAX_SENT = 50

    /** Kişinin rengi adına bağlıdır ve değişmez; aynı renge düşenler, boş renk kaldıkça sıradakini alır. */
    fun colors(people: List<Person>): Map<String, Int> {
        val used = IntArray(COLORS)
        return people.sortedWith(compareBy({ it.since }, { it.uid })).associate { person ->
            val start = Math.floorMod(person.uid.hashCode(), COLORS)
            val color = (0 until COLORS).map { (start + it) % COLORS }.minBy { used[it] }
            used[color]++
            person.uid to color
        }
    }

    /** İkisinin de puanladığı yapımlar; iki puanın toplamı yüksek olan önce. */
    fun sharedRatings(titles: Map<String, SharedTitle>, myList: List<MediaItem>, favorites: List<MediaItem>): List<Pair<String, MediaItem>> =
        titles.filterValues { it.rating != null }.mapNotNull { (key, _) -> findOwn(key, myList, favorites)?.takeIf { it.userRating != null }?.let { key to it } }
            .sortedWith(compareByDescending<Pair<String, MediaItem>> { it.second.userRating }.thenByDescending { titles[it.first]?.rating }.thenBy { it.second.title })

    fun common(titles: Map<String, SharedTitle>, myList: List<MediaItem>, favorites: List<MediaItem>): Int = titles.keys.count { findOwn(it, myList, favorites) != null }

    /** Arkadaşın sevdiği (8 ve üstü veya favori), kullanıcının listesinde ve favorilerinde olmayanlar. */
    fun lovedByFriend(titles: Map<String, SharedTitle>, myList: List<MediaItem>, favorites: List<MediaItem>): List<Pair<String, SharedTitle>> =
        titles.filter { (key, title) -> ((title.rating ?: 0) >= 8 || title.favorite) && findOwn(key, myList, favorites) == null }.toList()
            .sortedWith(compareByDescending<Pair<String, SharedTitle>> { it.second.rating ?: 0 }.thenByDescending { it.second.favorite }.thenBy { it.second.title })
}
