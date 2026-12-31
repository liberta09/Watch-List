package com.kaan.watchlist.domain.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Listem'in sekmeleri; her yapım tam olarak birinde durur. */
enum class MyListTabKind { WATCHING, TO_WATCH, WATCHED }

object MyListTabs {
    /** [playKeys]: Play'de yarım kalan yapımlar (id + tür). */
    fun tabOf(item: MediaItem, playKeys: Set<MediaKey>): MyListTabKind = when {
        item.isWatched -> MyListTabKind.WATCHED
        item.watchedEpisodes.isNotEmpty() || item.mediaKey in playKeys -> MyListTabKind.WATCHING
        else -> MyListTabKind.TO_WATCH
    }

    fun split(list: List<MediaItem>, playKeys: Set<MediaKey>): Map<MyListTabKind, List<MediaItem>> {
        val groups = list.groupBy { tabOf(it, playKeys) }
        return MyListTabKind.entries.associateWith { groups[it].orEmpty() }
    }
}

data class EpisodeInfo(val number: Int, val name: String?, val airDate: String?)

data class NextEpisode(val season: Int, val episode: Int, val name: String?)

/** Sıradaki bölümü bulma. Tarihler TMDB'nin "yyyy-MM-dd" biçimindedir ve metin olarak karşılaştırılır. */
object NextEpisodeRules {
    private val KEY = Regex("S(\\d+)_E(\\d+)")
    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

    fun parseKey(key: String): Pair<Int, Int>? =
        KEY.matchEntire(key)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }

    /** Listedeki en son izlenen, bitirilmemiş dizi. */
    fun latestShow(list: List<MediaItem>): MediaItem? =
        list.filter { it.type == MediaType.TV && !it.isWatched && it.watchedEpisodes.isNotEmpty() }
            .maxByOrNull { it.watchedEpisodes.values.max() }

    /** En son işaretlenen bölüm; aynı anda işaretlenenlerde (sezonu tamamla) en ilerideki. Özel bölümler sayılmaz. */
    fun lastWatched(watched: Map<String, Long>): Pair<Int, Int>? =
        watched.entries
            .mapNotNull { (key, time) -> parseKey(key)?.takeIf { it.first > 0 }?.let { it to time } }
            .maxWithOrNull(
                compareBy<Pair<Pair<Int, Int>, Long>> { it.second }.thenBy { it.first.first }.thenBy { it.first.second }
            )?.first

    /**
     * Son izlenenden sonraki ilk izlenmemiş bölüm. Yayınlanmamışsa, tarihi bilinmiyorsa veya sezon bilgisi
     * alınamadıysa null: emin olunamayan bölüm gösterilmez.
     */
    suspend fun find(
        watched: Map<String, Long>,
        totalSeasons: Int?,
        today: String,
        season: suspend (Int) -> List<EpisodeInfo>?
    ): NextEpisode? {
        val last = lastWatched(watched)
        val firstSeason = last?.first ?: 1
        val lastSeason = maxOf(totalSeasons ?: firstSeason, firstSeason)
        for (s in firstSeason..lastSeason) {
            val episodes = season(s) ?: return null
            val next = episodes.sortedBy { it.number }.firstOrNull {
                it.number > 0 && (last == null || s > last.first || it.number > last.second) && "S${s}_E${it.number}" !in watched
            } ?: continue
            return if (isAired(next.airDate, today)) NextEpisode(s, next.number, next.name) else null
        }
        return null
    }

    fun isAired(airDate: String?, today: String): Boolean =
        airDate != null && DATE.matches(airDate) && airDate <= today
}

/** Karttaki "Yeni" rozeti. */
object NewEpisodeRules {
    const val DAYS = 14
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * Başlanmış dizinin son yayınlanan bölümü izlenmemişse ve son [DAYS] gün içinde yayınlandıysa true.
     * Tarih bilinmiyorsa (eski kayıt) veya ilerideyse rozet çıkmaz.
     */
    fun hasNew(item: MediaItem, now: Long): Boolean {
        val season = item.lastAiredSeason ?: return false
        val episode = item.lastAiredEpisode ?: return false
        if (!item.isInList || item.type != MediaType.TV || item.watchedEpisodes.isEmpty()) return false
        if ("S${season}_E$episode" in item.watchedEpisodes) return false
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return NextEpisodeRules.isAired(item.lastAiredDate, format.format(Date(now))) &&
            item.lastAiredDate!! >= format.format(Date(now - DAYS * DAY_MS))
    }
}

/** Listeden çıkarılan kaydın, "Geri al" için saklanan tam hali. */
data class RemovedRecord(val item: MediaItem, val index: Int, val note: String?, val alarm: MediaAlarm? = null)

data class RestoredLists(val myList: List<MediaItem>, val favorites: List<MediaItem>, val notes: Map<Int, String>)

object UndoRules {
    fun capture(list: List<MediaItem>, notes: Map<Int, String>, id: Int, type: MediaType): RemovedRecord? {
        val index = list.indexOfMedia(id, type)
        return if (index == -1) null else RemovedRecord(list[index], index, notes[id])
    }

    /** Kaydı eski yerine, puanı, bölümleri ve izlenme bilgisiyle koyar. Bu arada yeniden eklendiyse kopya oluşturmaz. */
    fun restore(
        myList: List<MediaItem>,
        favorites: List<MediaItem>,
        notes: Map<Int, String>,
        record: RemovedRecord
    ): RestoredLists {
        val item = record.item
        val restored = item.copy(isInList = true, isFavorite = favorites.hasMedia(item.id, item.type))
        val list = if (myList.hasMedia(item.id, item.type)) {
            MediaListRules.update(myList, item.id, item.type) { restored }
        } else {
            myList.toMutableList().also { it.add(record.index.coerceIn(0, it.size), restored) }
        }
        return RestoredLists(
            myList = list,
            favorites = MediaListRules.update(favorites, item.id, item.type) { it.copy(isInList = true) },
            notes = if (record.note != null && item.id !in notes) notes + (item.id to record.note) else notes
        )
    }

    /** "İzledim" geri alınınca bölüm işareti kalkar, son izlenen bilgisi önceki haline döner. */
    fun undoEpisode(current: MediaItem, before: MediaItem?, season: Int, episode: Int): MediaItem = current.copy(
        watchedEpisodes = current.watchedEpisodes - "S${season}_E$episode",
        lastWatchedSeason = before?.lastWatchedSeason,
        lastWatchedEpisode = before?.lastWatchedEpisode
    )
}
