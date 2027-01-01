package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kullanıcının elle yaptığı tek işin sonucu. Buluta gidene kadar cihazda bekler; uygulanması [ActivityRules.apply]
 * ile sunucudaki güncel hareketlerin üstüne yapılır, böylece iki cihazın işleri birleşir.
 */
data class ManualChange(
    val key: String,
    val title: String,
    val poster: String?,
    val at: Long,
    /** İşin yapıldığı yerel gün, "20270101". */
    val day: String,
    val added: Set<EpisodeAt> = emptySet(),
    val removed: Set<EpisodeAt> = emptySet(),
    /** true: diziye başladı, false: bütün bölümler geri alındı. */
    val started: Boolean? = null,
    val finishedSeason: Int? = null,
    val done: Boolean? = null,
    val ratingChanged: Boolean = false,
    val rating: Int? = null,
    val favorite: Boolean? = null,
    /** Yapım listeden ve favorilerden çıktı. */
    val dropped: Boolean = false,
    /** Listeden çıkarma geri alındı: o sırada düşen hareketler. */
    val restored: Map<String, SocialActivity> = emptyMap()
)

object ActivityRules {
    const val MAX = 50
    const val KEEP_MS = 30 * DAY_MS

    fun day(time: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(time))

    /** İşten önceki ve sonraki kayıt arasındaki fark; paylaşılacak bir şey değişmediyse null. Kayıt yoksa (listede ve favoride değil) null verilir. */
    fun between(before: MediaItem?, after: MediaItem?, wasFavorite: Boolean, isFavorite: Boolean, now: Long): ManualChange? {
        val item = after ?: before ?: return null
        val change = ManualChange(
            SocialKeys.of(item.type, item.id), SocialCopyRules.cleanTitle(item.title), SocialCopyRules.cleanImage(item.posterPath), now, day(now)
        )
        if (after == null) return change.copy(dropped = true)
        val seenBefore = before?.episodesSeen.orEmpty()
        val seenAfter = after.episodesSeen
        val added = seenAfter - seenBefore
        val result = change.copy(
            added = added,
            removed = seenBefore - seenAfter,
            started = when {
                seenBefore.isEmpty() && seenAfter.isNotEmpty() -> true
                seenBefore.isNotEmpty() && seenAfter.isEmpty() -> false
                else -> null
            },
            done = after.isWatched.takeIf { it != (before?.isWatched == true) },
            ratingChanged = before?.userRating != after.userRating,
            rating = after.userRating,
            favorite = isFavorite.takeIf { it != wasFavorite }
        )
        val nothing = result.added.isEmpty() && result.removed.isEmpty() && result.done == null && !result.ratingChanged && result.favorite == null
        return if (nothing) null else result
    }

    /** İşte izlenen bölümlerle tamamlanmış en son sezon; bölüm sayısı bilinmiyorsa null. Gönderilirken, [own] kaydın son haliyle bakılır. */
    fun finishedSeason(change: ManualChange, own: MediaItem?, counts: Map<String, Int>): Int? {
        val seen = own?.episodesSeen ?: return null
        return change.added.map { it.season }.distinct().filter { season ->
            val count = counts[SocialCopyRules.countKey(own.id, season)] ?: return@filter false
            count > 0 && (1..count).all { EpisodeAt(season, it) in seen }
        }.maxOrNull()
    }

    fun apply(
        current: Map<String, SocialActivity>,
        changes: List<ManualChange>,
        settings: FriendSettings,
        hidden: Set<String>,
        now: Long
    ): Map<String, SocialActivity> {
        val records = current.toMutableMap()
        for (change in changes) {
            val brokenSeasons = change.removed.map { it.season }.toSet()
            for ((id, record) in records.filterValues { it.key == change.key }) {
                records[id] = if (change.dropped) record.copy(episodes = emptySet(), started = false, season = null, done = false, rating = null, favorite = false)
                else record.copy(
                    episodes = record.episodes - change.removed,
                    started = record.started && change.started != false,
                    season = record.season?.takeIf { it !in brokenSeasons },
                    done = record.done && change.done != false,
                    rating = if (change.ratingChanged) null else record.rating,
                    favorite = record.favorite && change.favorite != false
                )
            }
            for ((id, record) in change.restored) records[id] = record

            val id = "${change.day}_${change.key}"
            val old = records[id] ?: SocialActivity(change.key, change.title, change.poster, change.at)
            val merged = old.copy(
                episodes = old.episodes + change.added,
                started = old.started || change.started == true,
                season = change.finishedSeason ?: old.season,
                done = old.done || change.done == true,
                rating = if (change.ratingChanged) change.rating else old.rating,
                favorite = old.favorite || change.favorite == true
            )
            val adds = change.added.isNotEmpty() || change.done == true || (change.ratingChanged && change.rating != null) || change.favorite == true
            if (adds) records[id] = merged.copy(title = change.title, poster = change.poster ?: old.poster, at = maxOf(old.at, change.at))
        }
        return records.mapValues { strip(it.value, settings) }
            .filterValues { !it.isEmpty && it.key !in hidden && it.at > now - KEEP_MS }
            .mapValues { (_, record) -> if (record.at > now) record.copy(at = now) else record }
            .entries.sortedByDescending { it.value.at }.take(MAX).associate { it.key to it.value }
    }

    /** Kapalı olan seçeneğin bilgisi kayıttan çıkar. */
    fun strip(record: SocialActivity, settings: FriendSettings): SocialActivity = record.copy(
        episodes = if (settings.watched) record.episodes else emptySet(),
        started = settings.watched && record.started,
        season = record.season.takeIf { settings.watched },
        done = settings.watched && record.done,
        rating = record.rating.takeIf { settings.ratings },
        favorite = settings.favorites && record.favorite
    )
}

/** Elle yapılan iş sırasında alınan öncesi kaydı. */
data class BeforeChange(val item: MediaItem?, val favorite: Boolean)

