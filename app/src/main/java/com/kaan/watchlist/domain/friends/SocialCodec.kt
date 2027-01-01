package com.kaan.watchlist.domain.friends

/** Paylaşılan kayıtların veritabanındaki biçimi. Okunan değerler başkasının yazdığı veridir; bozuk olan atlanır. */
object SocialCodec {
    fun write(value: SocialSummary): Map<String, Any>? = mapOfNotNull("watched" to value.watched, "episodes" to value.episodes, "average" to value.average)

    fun write(value: WatchingNow): Map<String, Any>? = mapOfNotNull(
        "title" to value.title, "poster" to value.poster, "backdrop" to value.backdrop, "season" to value.season, "episode" to value.episode,
        "count" to value.count, "done" to value.done.orNull(), "at" to value.at
    )

    fun write(value: SharedTitle): Map<String, Any>? = mapOfNotNull(
        "title" to value.title, "poster" to value.poster, "season" to value.position?.season, "episode" to value.position?.episode,
        "done" to value.done.orNull(), "rating" to value.rating, "favorite" to value.favorite.orNull()
    )

    fun write(value: SocialActivity): Map<String, Any>? = mapOfNotNull(
        "key" to value.key, "title" to value.title, "poster" to value.poster, "at" to value.at,
        "episodes" to EpisodeRanges.write(value.episodes).ifEmpty { null }, "started" to value.started.orNull(), "season" to value.season,
        "done" to value.done.orNull(), "rating" to value.rating, "favorite" to value.favorite.orNull()
    )

    fun summary(raw: Any?): SocialSummary = (raw as? Map<*, *>).let { map ->
        SocialSummary(map.int("watched"), map.int("episodes"), (map?.get("average") as? Number)?.toDouble()?.takeIf { it in 1.0..10.0 })
    }

    fun watching(raw: Any?): Map<String, WatchingNow> = records(raw) { key, map ->
        if (!SocialKeys.isTv(key)) return@records null
        WatchingNow(
            map.text("title") ?: return@records null, map.image("poster"), map.image("backdrop"),
            map.int("season") ?: return@records null, map.int("episode") ?: return@records null, map.int("count")?.takeIf { it > 0 },
            map["done"] == true, (map["at"] as? Number)?.toLong() ?: 0L
        )
    }

    fun titles(raw: Any?): Map<String, SharedTitle> = records(raw) { _, map -> title(map) }

    fun title(raw: Any?): SharedTitle? {
        val map = raw as? Map<*, *> ?: return null
        val season = map.int("season")
        val episode = map.int("episode")
        return SharedTitle(
            map.text("title") ?: return null, map.image("poster"), if (season != null && episode != null) EpisodeAt(season, episode) else null,
            map["done"] == true, map.int("rating")?.takeIf { it in 1..10 }, map["favorite"] == true
        )
    }

    /** Kimliği "20270101_TV_1396" biçiminde olan hareketler. */
    fun activity(raw: Any?): Map<String, SocialActivity> = (raw as? Map<*, *>).orEmpty().entries.mapNotNull { (id, value) ->
        val map = value as? Map<*, *> ?: return@mapNotNull null
        val key = map["key"] as? String ?: return@mapNotNull null
        if (id !is String || SocialKeys.parse(key) == null || !id.endsWith("_$key")) return@mapNotNull null
        id to SocialActivity(
            key, map.text("title") ?: return@mapNotNull null, map.image("poster"), (map["at"] as? Number)?.toLong() ?: return@mapNotNull null,
            EpisodeRanges.read(map["episodes"] as? String), map["started"] == true, map.int("season"), map["done"] == true,
            map.int("rating")?.takeIf { it in 1..10 }, map["favorite"] == true
        )
    }.toMap()

    private fun <T : Any> records(raw: Any?, read: (String, Map<*, *>) -> T?): Map<String, T> = (raw as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) ->
        if (key !is String || SocialKeys.parse(key) == null || value !is Map<*, *>) null else read(key, value)?.let { key to it }
    }.toMap()

    private fun Boolean.orNull(): Boolean? = if (this) true else null
    private fun Map<*, *>?.int(key: String): Int? = (this?.get(key) as? Number)?.toInt()?.takeIf { it >= 0 }
    private fun Map<*, *>.text(key: String): String? = (this[key] as? String)?.takeIf { it.isNotBlank() }
    private fun Map<*, *>.image(key: String): String? = SocialCopyRules.cleanImage(this[key] as? String)
    private fun mapOfNotNull(vararg pairs: Pair<String, Any?>): Map<String, Any>? =
        pairs.mapNotNull { (key, value) -> value?.let { key to it } }.toMap().ifEmpty { null }
}

/** Bölümlerin kısa yazımı: "2x3-5,3x1". */
object EpisodeRanges {
    private const val MAX_LENGTH = 300
    private val PART = Regex("(\\d{1,3})x(\\d{1,4})(?:-(\\d{1,4}))?")

    /** Peş peşe bölümler: sezon, ilk, son. */
    fun of(episodes: Set<EpisodeAt>): List<Triple<Int, Int, Int>> {
        val ranges = mutableListOf<Triple<Int, Int, Int>>()
        for (at in episodes.sorted()) {
            val last = ranges.lastOrNull()
            if (last != null && last.first == at.season && last.third + 1 == at.episode) ranges[ranges.lastIndex] = last.copy(third = at.episode)
            else ranges += Triple(at.season, at.episode, at.episode)
        }
        return ranges
    }

    /** Kurala sığmayacak kadar parçalıysa en eski bölümler düşer. */
    fun write(episodes: Set<EpisodeAt>): String {
        val parts = of(episodes).map { (season, from, to) -> if (from == to) "${season}x$from" else "${season}x$from-$to" }.toMutableList()
        while (parts.sumOf { it.length + 1 } > MAX_LENGTH) parts.removeAt(0)
        return parts.joinToString(",")
    }

    fun read(text: String?): Set<EpisodeAt> = text.orEmpty().split(',').flatMapTo(mutableSetOf()) { part ->
        val match = PART.matchEntire(part) ?: return@flatMapTo emptyList()
        val season = match.groupValues[1].toInt()
        val from = match.groupValues[2].toInt()
        val to = match.groupValues[3].ifEmpty { match.groupValues[2] }.toInt()
        (from..to).map { EpisodeAt(season, it) }
    }
}
