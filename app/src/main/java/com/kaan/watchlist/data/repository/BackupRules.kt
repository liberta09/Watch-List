package com.kaan.watchlist.data.repository

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.domain.model.sanitized
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BackupError { EMPTY, TOO_LARGE, CORRUPT, FOREIGN, NEWER, UNREADABLE }

sealed class BackupReadResult {
    /** [skipped]: bozuk olduğu için atlanan kayıt sayısı. */
    data class Ok(val data: OwnerData, val skipped: Int) : BackupReadResult()
    data class Failed(val error: BackupError) : BackupReadResult()
}

data class BackupSummary(val titles: Int, val favorites: Int, val notes: Int, val missing: Int, val changesNothing: Boolean, val alarms: Int = 0, val goals: Int = 0, val people: Int = 0, val lists: Int = 0)

/**
 * Yedek dosyasının biçimi ve listeye eklenme kuralları. Android'siz, birim testli.
 *
 * Dosyada yalnızca yapım kayıtları, notlar, alarmlar, hedefler ve kendi listeleri bulunur; hesap, paylaşım ve cihaz bilgisi [write]'a hiç verilmez.
 */
object BackupRules {
    const val MAX_BYTES = 20 * 1024 * 1024
    private const val FORMAT = "watch-list-backup"
    private const val VERSION = 1
    private val EPISODE = Regex("S\\d{1,4}_E\\d{1,5}")
    private val gson = Gson()

    fun fileName(now: Date): String = "watch-list-yedek-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)}.json"

    fun write(data: OwnerData, now: Date): String {
        fun list(items: List<MediaItem>) = JsonArray().apply { items.forEach { add(PendingSync.toRecord(it)) } }
        val json = JsonObject().apply {
            addProperty("format", FORMAT)
            addProperty("version", VERSION)
            addProperty("createdAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(now))
            add("myList", list(data.myList))
            add("favorites", list(data.favorites))
            add("notes", JsonObject().apply { data.notes.forEach { (id, text) -> addProperty(id.toString(), text) } })
            // İsteğe bağlı bölümler: eski sürümler tanımadığı bölümü atlar, bu yüzden biçim sürümü artmaz.
            if (data.alarms.isNotEmpty()) add("alarms", AlarmRecords.toJson(data.alarms))
            BackupExtras.write(this, data)
        }
        return gson.toJson(json)
    }

    fun read(text: String): BackupReadResult {
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return BackupReadResult.Failed(BackupError.EMPTY)
        val root = try {
            JsonParser.parseString(clean)
        } catch (e: Exception) {
            return BackupReadResult.Failed(BackupError.CORRUPT)
        } catch (e: StackOverflowError) {
            return BackupReadResult.Failed(BackupError.CORRUPT)
        }
        if (root !is JsonObject || (root.get("format") as? JsonPrimitive)?.asString != FORMAT) return BackupReadResult.Failed(BackupError.FOREIGN)
        val version = (root.get("version") as? JsonPrimitive)?.takeIf { it.isNumber }?.asInt
            ?: return BackupReadResult.Failed(BackupError.CORRUPT)
        if (version > VERSION) return BackupReadResult.Failed(BackupError.NEWER)

        val rawList = root.get("myList") as? JsonArray
        val rawFavorites = root.get("favorites") as? JsonArray
        val rawNotes = root.get("notes") as? JsonObject
        if (rawList == null || rawFavorites == null || rawNotes == null) return BackupReadResult.Failed(BackupError.CORRUPT)

        val list = rawList.mapNotNull(::readItem)
        val favorites = rawFavorites.mapNotNull(::readItem)
        val notes = rawNotes.entrySet().mapNotNull { (key, value) ->
            val id = key.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            (value as? JsonPrimitive)?.takeIf { it.isString }?.let { id to it.asString }
        }.toMap()
        val rawAlarms = root.get("alarms") as? JsonObject
        val alarms = AlarmRecords.fromJson(rawAlarms)
        val goals = BackupExtras.goals(root)
        val people = BackupExtras.people(root)
        val lists = BackupExtras.lists(root)
        val total = rawList.size() + rawFavorites.size() + rawNotes.size() + (rawAlarms?.size() ?: 0) + BackupExtras.size(root)
        val read = list.size + favorites.size + notes.size + alarms.size + goals.size + people.size + lists.size
        if (total > 0 && read == 0) return BackupReadResult.Failed(BackupError.CORRUPT)
        return BackupReadResult.Ok(OwnerData(list.distinctBy { it.mediaKey }, favorites.distinctBy { it.mediaKey }, notes, alarms, goals, people, lists), total - read)
    }

    /** Eksik veya yanlış türde alanı olan kayıt listeyi bozmasın diye ya düzeltilir ya atlanır (null). */
    @Suppress("USELESS_CAST", "UNCHECKED_CAST")
    private fun readItem(raw: JsonElement): MediaItem? = try {
        val record = raw.asJsonObject.deepCopy()
        record.remove("tracked")?.let { record.add("isTracked", it) }
        val item = gson.fromJson(record, MediaItem::class.java)
        if (item.id <= 0 || (item.type as Any?) == null || (item.title as String?).isNullOrBlank()) {
            null
        } else {
            val clean = item.sanitized()
            clean.copy(
                posterPath = clean.posterPath?.takeIf { it.startsWith("/") },
                backdropPath = clean.backdropPath?.takeIf { it.startsWith("/") },
                genres = (clean.genres as List<String?>).filterNotNull(),
                cast = (clean.cast as List<String?>).filterNotNull(),
                productionCountries = (clean.productionCountries as List<String?>).filterNotNull(),
                userRating = clean.userRating?.takeIf { it in 1..10 },
                watchedEpisodes = (clean.watchedEpisodes as Map<String, Long?>)
                    .mapNotNull { (key, time) -> if (time != null && EPISODE.matches(key)) key to time else null }.toMap()
            )
        }
    } catch (e: Exception) {
        null
    }

    fun summary(current: OwnerData, backup: OwnerData): BackupSummary {
        val known = current.myList.map { it.mediaKey }.toSet()
        return BackupSummary(
            titles = backup.myList.size,
            favorites = backup.favorites.size,
            notes = backup.notes.size,
            missing = backup.myList.count { it.mediaKey !in known },
            changesNothing = merge(current, backup) == current,
            alarms = backup.alarms.size,
            goals = backup.goals.size,
            people = backup.people.size,
            lists = backup.lists.size
        )
    }

    /**
     * Yedeği listeye ekler. Hiçbir kayıt silinmez, sırası değişmez; bölümler birleşir. Aynı yapımda şimdiki puan, not,
     * tarih ve yapım bilgisi korunur, yedek yalnızca boş olanı doldurur. İkinci kez eklemek bir şey değiştirmez.
     */
    fun merge(current: OwnerData, backup: OwnerData): OwnerData {
        val fromBackup = LinkedHashMap<MediaKey, MediaItem>()
        (backup.myList + backup.favorites).forEach { item ->
            fromBackup[item.mediaKey] = fromBackup[item.mediaKey]?.let { fill(it, item) } ?: item
        }
        val listKeys = (current.myList + backup.myList).map { it.mediaKey }.toSet()
        val favoriteKeys = (current.favorites + backup.favorites).map { it.mediaKey }.toSet()

        fun merged(existing: MediaItem?, other: MediaItem?, saved: MediaItem): MediaItem {
            // Puan iki listeden yalnızca birinde kayıtlı olabilir; şimdiki puan yine yedektekinden önce gelir.
            val rating = existing?.userRating ?: other?.userRating
            val base = (existing ?: other)?.copy(userRating = rating)
            return (if (base == null) saved else fill(base, saved))
                .copy(isInList = saved.mediaKey in listKeys, isFavorite = saved.mediaKey in favoriteKeys)
        }

        fun mergeList(now: List<MediaItem>, others: List<MediaItem>, saved: List<MediaItem>): List<MediaItem> {
            val updated = now.map { item ->
                fromBackup[item.mediaKey]?.let { merged(item, others.findMedia(item.id, item.type), it) } ?: item
            }
            val known = now.map { it.mediaKey }.toSet()
            return updated + saved.filter { it.mediaKey !in known }
                .map { merged(null, others.findMedia(it.id, it.type), fromBackup.getValue(it.mediaKey)) }
        }

        return OwnerData(
            myList = mergeList(current.myList, current.favorites, backup.myList),
            favorites = mergeList(current.favorites, current.myList, backup.favorites),
            notes = current.notes + backup.notes.filterKeys { it !in current.notes },
            alarms = current.alarms + backup.alarms.filterKeys { it !in current.alarms },
            goals = current.goals + backup.goals.filterKeys { it !in current.goals },
            people = (current.people + BackupExtras.newPeople(current.people, backup.people)),
            lists = BackupExtras.mergeLists(current.lists, backup.lists)
        )
    }

    private fun fill(item: MediaItem, saved: MediaItem): MediaItem = item.copy(
        userRating = item.userRating ?: saved.userRating,
        isWatched = item.isWatched || saved.isWatched,
        watchedAt = item.watchedAt ?: saved.watchedAt,
        addedAt = item.addedAt ?: saved.addedAt,
        isTracked = item.isTracked || saved.isTracked,
        watchedEpisodes = item.watchedEpisodes + saved.watchedEpisodes.filterKeys { it !in item.watchedEpisodes },
        lastWatchedSeason = item.lastWatchedSeason ?: saved.lastWatchedSeason,
        lastWatchedEpisode = item.lastWatchedEpisode ?: saved.lastWatchedEpisode
    )
}
