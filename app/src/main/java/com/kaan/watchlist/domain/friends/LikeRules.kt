package com.kaan.watchlist.domain.friends

/** Kullanıcının beğenilen bir hareketi. [likers]: yeni beğenenler önce. [fresh]: beğenisi henüz görülmemiş kişiler. */
data class LikedActivity(val id: String, val activity: SocialActivity, val likers: List<Person>, val fresh: Set<String>) {
    val isNew: Boolean get() = fresh.isNotEmpty()
}

/** Karttaki haber: kimler, hangi yapımlar. */
data class LikeNews(val people: List<Person>, val titles: List<String>, val isNew: Boolean)

/** Kullanıcının hareketlerine gelen beğeniler. Beğeninin zamanı tutulmaz; sıra hareketin zamanına göredir. */
object LikeRules {
    /** Görülen beğeninin cihazdaki kaydı. */
    fun seenKey(id: String, liker: String) = "$id|$liker"

    /** [likes]: hareket -> beğenenler. Arkadaş olmayan, sessize alınan, kullanıcının kendisi ve kaydı durmayan hareket girmez. */
    fun liked(
        activity: Map<String, SocialActivity>,
        likes: Map<String, Set<String>>,
        me: String?,
        friends: List<Person>,
        muted: Set<String>,
        seen: Set<String>
    ): List<LikedActivity> {
        val people = friends.filter { it.uid != me && it.uid !in muted }
        return arrange(
            likes.mapNotNull { (id, uids) ->
                val record = activity[id] ?: return@mapNotNull null
                val likers = people.filter { it.uid in uids }
                if (likers.isEmpty()) null else LikedActivity(id, record, likers, likers.map { it.uid }.filterTo(mutableSetOf()) { seenKey(id, it) !in seen })
            }
        )
    }

    /** Aynı beğeniler, yalnızca [keys] yeni sayılarak. Açık pencere, beğeniler görüldükten sonra da açıldığı andaki gibi kalır. */
    fun withNew(liked: List<LikedActivity>, keys: Set<String>): List<LikedActivity> =
        arrange(liked.map { item -> item.copy(fresh = item.likers.map { it.uid }.filterTo(mutableSetOf()) { seenKey(item.id, it) in keys }) })

    private fun arrange(list: List<LikedActivity>): List<LikedActivity> =
        list.map { item -> item.copy(likers = item.likers.sortedBy { it.uid !in item.fresh }) }
            .sortedWith(compareByDescending<LikedActivity> { it.isNew }.thenByDescending { it.activity.at }.thenBy { it.id })

    /** Görülmemiş beğenilerin kayıtları. */
    fun unseen(liked: List<LikedActivity>): Set<String> = liked.flatMapTo(mutableSetOf()) { item -> item.fresh.map { seenKey(item.id, it) } }

    /** Yeni beğeni varsa yalnızca yeniler, yoksa en son beğenilen hareket; hiç beğeni yoksa null. */
    fun news(liked: List<LikedActivity>): LikeNews? {
        val latest = liked.firstOrNull() ?: return null
        val items = if (latest.isNew) liked.filter { it.isNew } else listOf(latest)
        return LikeNews(
            people = items.flatMap { item -> if (latest.isNew) item.likers.filter { it.uid in item.fresh } else item.likers }.distinctBy { it.uid },
            titles = items.distinctBy { it.activity.key }.map { it.activity.title },
            isNew = latest.isNew
        )
    }

    /** Geri çekilen beğenilerin ve silinen hareketlerin kaydı düşer. Biri okunamadıysa (null) hiçbir şey silinmez. */
    fun prune(seen: Set<String>, likes: Map<String, Set<String>>?, activity: Map<String, SocialActivity>?): Set<String> {
        if (likes == null || activity == null) return seen
        return seen.filterTo(mutableSetOf()) { key -> key.substringBefore('|').let { it in activity && key.substringAfter('|') in likes[it].orEmpty() } }
    }
}
