package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType

data class FriendSpot(val uid: String, val episode: Int)

/** Kullanıcının ve en az bir arkadaşının aynı sezonunda olduğu dizi. */
data class SharedShow(
    val key: String,
    val title: String,
    val poster: String?,
    val backdrop: String?,
    val season: Int,
    val count: Int,
    val mine: Int,
    /** Bölüm sırasıyla. */
    val friends: List<FriendSpot>
) {
    fun isFinished(spot: FriendSpot) = spot.episode >= count
}

/** Çizginin altındaki cümlenin parçaları. */
sealed class PlaceNote {
    abstract val uid: String

    data class Ahead(override val uid: String, val episodes: Int) : PlaceNote()
    data class Behind(override val uid: String, val episodes: Int) : PlaceNote()
    data class Same(override val uid: String) : PlaceNote()
    data class Finished(override val uid: String) : PlaceNote()
}

/** Çizgide aynı yerde duranlar. [uids] içinde null kullanıcının kendisidir ve hep başta durur. */
data class LineStack(val episode: Int, val uids: List<String?>, val extra: Int)

/** "Kim nerede": birlikte izlenen diziler ve bölüm çizgisi. */
object TogetherRules {
    /** Bu süredir dokunulmayan dizi "aynı anda izleniyor" sayılmaz. */
    const val ACTIVE_MS = 60 * DAY_MS
    const val MAX_IN_STACK = 3
    const val LONG_SEASON = 12
    private val STEPS = listOf(1, 2, 5, 10, 20, 25, 50, 100, 200, 500)

    fun shows(myList: List<MediaItem>, watching: Map<String, Map<String, WatchingNow>>, counts: Map<String, Int>, now: Long): List<SharedShow> =
        myList.filter { it.type == MediaType.TV && !it.isWatched && it.watchedEpisodes.isNotEmpty() }
            .sortedByDescending { it.watchedEpisodes.values.max() }
            .mapNotNull { item ->
                val mine = item.position ?: return@mapNotNull null
                if (item.watchedEpisodes.values.max() < now - ACTIVE_MS) return@mapNotNull null
                val key = SocialKeys.of(item.type, item.id)
                val same = watching.mapNotNull { (uid, shows) -> shows[key]?.takeIf { it.season == mine.season && it.at >= now - ACTIVE_MS }?.let { uid to it } }
                if (same.isEmpty()) return@mapNotNull null
                val known = listOfNotNull(counts[SocialCopyRules.countKey(item.id, mine.season)]).ifEmpty { same.mapNotNull { it.second.count } }
                SharedShow(
                    key, item.title, item.posterPath, item.backdropPath ?: same.firstNotNullOfOrNull { it.second.backdrop }, mine.season,
                    maxOf(known.maxOrNull() ?: 0, mine.episode, same.maxOf { it.second.episode }), mine.episode,
                    same.map { FriendSpot(it.first, it.second.episode) }.sortedWith(compareBy({ it.episode }, { it.uid }))
                )
            }

    /** En yakın öndeki, ardından en yakın gerideki; ikisi de yoksa aynı yerde olan ya da sezonu bitiren. */
    fun notes(show: SharedShow): List<PlaceNote> {
        val ahead = show.friends.filter { it.episode > show.mine && !show.isFinished(it) }.minByOrNull { it.episode }?.let { PlaceNote.Ahead(it.uid, it.episode - show.mine) }
        val same = show.friends.firstOrNull { it.episode == show.mine }?.let { PlaceNote.Same(it.uid) }
        val finished = show.friends.firstOrNull { it.episode > show.mine && show.isFinished(it) }?.let { PlaceNote.Finished(it.uid) }
        val behind = show.friends.filter { it.episode < show.mine }.maxByOrNull { it.episode }?.let { PlaceNote.Behind(it.uid, show.mine - it.episode) }
        return listOfNotNull(ahead, same, behind, finished).take(2)
    }

    /**
     * Çizgideki daireler. Bölümler birbirine [minGap] bölümden yakınsa (uzun sezonda) tek yığında toplanır; yığın kullanıcıyı
     * içeriyorsa onun yerinde durur. [MAX_IN_STACK] kişiden fazlası sayıyla gösterilir.
     */
    fun stacks(mine: Int, friends: List<FriendSpot>, minGap: Double): List<LineStack> {
        val people = (listOf(mine to null) + friends.map { it.episode to it.uid }).sortedBy { it.first }
        val groups = mutableListOf<MutableList<Pair<Int, String?>>>()
        for (person in people) {
            val group = groups.lastOrNull()
            if (group != null && person.first - group.first().first < minGap.coerceAtLeast(1.0)) group += person else groups += mutableListOf(person)
        }
        return groups.map { group ->
            val ordered = group.sortedBy { it.second != null }
            val shown = if (ordered.size > MAX_IN_STACK) MAX_IN_STACK else ordered.size
            LineStack(if (group.any { it.second == null }) mine else group[group.size / 2].first, ordered.take(shown).map { it.second }, ordered.size - shown)
        }
    }

    /** Çizginin altında yazılacak bölüm numaraları. Kısa sezonda hepsi; uzunda [fits] kadar yer açılacak biçimde seyrek, kullanıcınınki hep var. */
    fun labels(count: Int, mine: Int, fits: Int): List<Int> {
        if (count <= fits.coerceAtLeast(1)) return (1..count).toList()
        val step = STEPS.firstOrNull { (count + it - 1) / it <= fits } ?: STEPS.last()
        val marks = listOf(1) + (step..count step step)
        return (marks.distinct().filter { it == mine || kotlin.math.abs(it - mine) >= step } + mine).distinct().sorted()
    }
}
