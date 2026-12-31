package com.kaan.watchlist.data.repository

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.sanitized

/** Hesabın buluttaki bölümleri (users/{uid}/...). */
enum class SyncNode(val path: String) { MY_LIST("myList"), FAVORITES("favorites"), NOTES("notes"), ALARMS("alarms") }

enum class PendingKind { PUT, UPDATE, REMOVE }

/**
 * Kullanıcının buluta henüz işlenmemiş tek değişikliği. [key]: listelerde ve alarmlarda "TV_1396", notlarda "1396".
 *
 * PUT: [record] eklenir; bulutta zaten varsa birleştirilir, [replace] ise yerine geçer.
 * UPDATE: yalnızca değişen alanlar ve bölümler yazılır; kayıt bulutta silinmişse hiçbir şey yapmaz.
 * REMOVE: kayıt silinir. [removed] ve [previous], "Geri al" değişikliği iz bırakmadan geri çevirsin diyedir.
 * [seed]: alarmların kendiliğinden ilk kurulumu; bulutta bu iş daha önce yapılmışsa hiçbir şey yapmaz.
 */
data class PendingChange(
    val seq: Long = 0,
    val node: SyncNode,
    val key: String,
    val kind: PendingKind,
    val record: JsonObject? = null,
    val replace: Boolean = false,
    val at: Int? = null,
    val set: JsonObject? = null,
    val unset: Set<String>? = null,
    val episodesSet: Map<String, Long>? = null,
    val episodesRemoved: Set<String>? = null,
    val removed: JsonObject? = null,
    val previous: PendingChange? = null,
    val seed: Boolean = false
)

data class PendingQueue(val nextSeq: Long = 1, val changes: List<PendingChange> = emptyList()) {
    fun of(node: SyncNode): List<PendingChange> = changes.filter { it.node == node }
}

/**
 * Yerel değişikliklerle bulut listesini birleştirme kuralları. Android'siz, birim testli.
 *
 * Kayıtlar buluttaki ham halleriyle (JSON) işlenir: dokunulmayan kayıtlar ve tanınmayan alanlar aynen kalır.
 */
object PendingSync {
    private const val EPISODES = "watchedEpisodes"
    private const val NOTE_TEXT = "text"

    /** Çok eski sürümlerin yazdığı alan adları. İkisi birden kalırsa hangisinin okunacağı belirsiz olur. */
    private val OLD_NAMES = mapOf("favorite" to "isFavorite", "inList" to "isInList", "watched" to "isWatched")
    private val gson = Gson()

    // --- Bulut biçimi ---

    /** Firebase'in bu kaydı yazdığı hal: boş alanlar yazılmaz, `isTracked` alanının adı "tracked"dır. */
    fun toRecord(item: MediaItem): JsonObject {
        val json = gson.toJsonTree(item).asJsonObject
        json.remove("isTracked")?.let { json.add("tracked", it) }
        json.entrySet().filter { (_, value) -> isEmpty(value) }.map { it.key }.forEach(json::remove)
        return json
    }

    private fun isEmpty(value: JsonElement): Boolean =
        value.isJsonNull || (value.isJsonArray && value.asJsonArray.isEmpty) || (value.isJsonObject && value.asJsonObject.size() == 0)

    fun keyOf(item: MediaItem): String = "${item.type}_${item.id}"

    private fun keyOf(record: JsonObject): String? {
        val id = (record.get("id") as? JsonPrimitive)?.takeIf { it.isNumber } ?: return null
        val type = (record.get("type") as? JsonPrimitive)?.takeIf { it.asString == "MOVIE" || it.asString == "TV" } ?: return null
        return "${type.asString}_${id.asInt}"
    }

    /** Firebase listeyi, arada boş sıra varsa sayı anahtarlı nesne olarak da verebilir. */
    private fun rawRecords(cloud: JsonElement?): List<JsonElement> = when {
        cloud == null || cloud.isJsonNull -> emptyList()
        cloud.isJsonArray -> cloud.asJsonArray.filterNot { it.isJsonNull }
        cloud.isJsonObject -> cloud.asJsonObject.entrySet().sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }.map { it.value }
        else -> emptyList()
    }

    fun recordCount(cloud: JsonElement?): Int = rawRecords(cloud).size

    /** Ekranda gösterilecek kayıtlar; bozuk kayıt atlanır, aynı yapım bir kez gösterilir. */
    fun toItems(cloud: JsonElement?): List<MediaItem> = rawRecords(cloud)
        .mapNotNull { raw -> (raw as? JsonObject)?.takeIf { keyOf(it) != null } }
        .distinctBy { keyOf(it) }
        .map { gson.fromJson(it, MediaItem::class.java).sanitized() }

    fun toNotes(cloud: JsonElement?): Map<Int, String> = noteMap(cloud).entries
        .mapNotNull { (key, value) -> key.toIntOrNull()?.let { id -> (value as? JsonPrimitive)?.let { id to it.asString } } }
        .toMap()

    private fun noteMap(cloud: JsonElement?): LinkedHashMap<String, JsonElement> {
        val map = LinkedHashMap<String, JsonElement>()
        when {
            cloud is JsonObject -> cloud.entrySet().forEach { map[it.key] = it.value }
            cloud is JsonArray -> cloud.forEachIndexed { index, value -> if (!value.isJsonNull) map[index.toString()] = value }
        }
        return map
    }

    // --- Değişiklikleri çıkarma ---

    /** [before] halinden [after] haline getiren değişiklikler. */
    fun diff(before: OwnerData, after: OwnerData): List<PendingChange> =
        diffList(SyncNode.MY_LIST, before.myList, after.myList) +
            diffList(SyncNode.FAVORITES, before.favorites, after.favorites) +
            diffNotes(before.notes, after.notes) +
            diffAlarms(before.alarms, after.alarms)

    private fun diffList(node: SyncNode, before: List<MediaItem>, after: List<MediaItem>): List<PendingChange> {
        if (before === after) return emptyList()
        val old = before.associateByFirst()
        val new = after.associateByFirst()
        val changes = mutableListOf<PendingChange>()
        old.forEach { (key, item) ->
            if (key !in new) changes += PendingChange(node = node, key = key, kind = PendingKind.REMOVE, removed = toRecord(item))
        }
        after.forEachIndexed { index, item ->
            val key = keyOf(item)
            val previous = old[key]
            when {
                new[key] !== item -> Unit
                previous == null -> changes += put(node, item, index.takeIf { it < after.lastIndex })
                previous !== item && previous != item -> diffRecord(node, key, toRecord(previous), toRecord(item))?.let { changes += it }
            }
        }
        return changes
    }

    private fun List<MediaItem>.associateByFirst(): Map<String, MediaItem> {
        val map = LinkedHashMap<String, MediaItem>()
        forEach { item -> keyOf(item).let { if (it !in map) map[it] = item } }
        return map
    }

    private fun put(node: SyncNode, item: MediaItem, at: Int?) =
        PendingChange(node = node, key = keyOf(item), kind = PendingKind.PUT, record = toRecord(item), at = at)

    private fun diffRecord(node: SyncNode, key: String, old: JsonObject, new: JsonObject): PendingChange? {
        val set = JsonObject()
        new.entrySet().forEach { (name, value) -> if (name != EPISODES && old.get(name) != value) set.add(name, value) }
        val unset = old.keySet().filter { it != EPISODES && !new.has(it) }.toSet()
        val oldEpisodes = episodes(old)
        val newEpisodes = episodes(new)
        val added = newEpisodes.filter { (episode, time) -> oldEpisodes[episode] != time }
        val removed = oldEpisodes.keys - newEpisodes.keys
        if (set.size() == 0 && unset.isEmpty() && added.isEmpty() && removed.isEmpty()) return null
        return PendingChange(
            node = node, key = key, kind = PendingKind.UPDATE,
            set = set, unset = unset, episodesSet = added, episodesRemoved = removed
        )
    }

    private fun diffNotes(before: Map<Int, String>, after: Map<Int, String>): List<PendingChange> {
        if (before === after) return emptyList()
        val removed = before.filterKeys { it !in after }.map { (id, text) ->
            PendingChange(node = SyncNode.NOTES, key = id.toString(), kind = PendingKind.REMOVE, removed = note(text))
        }
        val written = after.filter { (id, text) -> before[id] != text }.map { (id, text) ->
            PendingChange(node = SyncNode.NOTES, key = id.toString(), kind = PendingKind.PUT, record = note(text), replace = true)
        }
        return removed + written
    }

    private fun diffAlarms(before: Map<String, MediaAlarm>, after: Map<String, MediaAlarm>): List<PendingChange> {
        if (before === after) return emptyList()
        val removed = before.filterKeys { it !in after }.map { (key, alarm) ->
            PendingChange(node = SyncNode.ALARMS, key = key, kind = PendingKind.REMOVE, removed = AlarmRecords.toRecord(alarm))
        }
        return removed + after.filter { (key, alarm) -> before[key] != alarm }.map { (key, alarm) -> putAlarm(key, alarm) }
    }

    private fun putAlarm(key: String, alarm: MediaAlarm) =
        PendingChange(node = SyncNode.ALARMS, key = key, kind = PendingKind.PUT, record = AlarmRecords.toRecord(alarm), replace = true)

    /** Kendiliğinden kurulan alarmlar ve bu işin yapıldığının kaydı; tek seferde kuyruğa girer. */
    fun seedAlarms(alarms: Map<String, MediaAlarm>, now: Long): List<PendingChange> {
        val done = JsonObject().apply { addProperty("at", now) }
        return listOf(PendingChange(node = SyncNode.ALARMS, key = AlarmRecords.SEEDED, kind = PendingKind.PUT, record = done, seed = true)) +
            alarms.map { (key, alarm) -> putAlarm(key, alarm).copy(seed = true) }
    }

    fun isSeeded(cloud: JsonElement?): Boolean = (cloud as? JsonObject)?.has(AlarmRecords.SEEDED) == true

    private fun note(text: String) = JsonObject().apply { addProperty(NOTE_TEXT, text) }

    /**
     * Bulut bu cihaza ilk kez inerken yalnızca cihazda duran kayıtlar: hesaba eklenecek değişikliklere çevrilir.
     * Bekleyen değişikliği olan yapımlar atlanır.
     */
    fun localOnly(node: SyncNode, local: OwnerData, cloud: JsonElement?, queue: PendingQueue): List<PendingChange> {
        val waiting = queue.of(node).map { it.key }.toSet()
        if (node == SyncNode.NOTES) {
            val known = noteMap(cloud).keys + waiting
            return diffNotes(emptyMap(), local.notes.filterKeys { it.toString() !in known })
        }
        if (node == SyncNode.ALARMS) {
            val known = noteMap(cloud).keys + waiting
            return diffAlarms(emptyMap(), local.alarms.filterKeys { it !in known })
        }
        val known = rawRecords(cloud).mapNotNull { raw -> (raw as? JsonObject)?.let(::keyOf) }.toSet() + waiting
        val items = if (node == SyncNode.MY_LIST) local.myList else local.favorites
        return items.associateByFirst().filterKeys { it !in known }.values.map { put(node, it, null) }
    }

    // --- Kuyruk ---

    /**
     * Yeni değişiklikleri sıraya koyar. Aynı yapımın art arda değişiklikleri birleşir; [sealed] ve öncesi o an
     * buluta yazıldığı için onlara dokunulmaz, yeni değişiklik arkalarına eklenir.
     */
    fun enqueue(queue: PendingQueue, changes: List<PendingChange>, sealed: (SyncNode) -> Long = { 0L }): PendingQueue {
        var next = queue.nextSeq
        val list = queue.changes.toMutableList()
        for (change in changes) {
            val index = list.indexOfLast { it.node == change.node && it.key == change.key }
            val last = list.getOrNull(index)
            if (last == null || last.seq <= sealed(change.node)) {
                list += change.copy(seq = next++)
            } else {
                val merged = compose(last, change)
                if (merged == null) list.removeAt(index) else list[index] = merged.copy(seq = last.seq)
            }
        }
        return PendingQueue(next, list)
    }

    /** Buluta yazıldığı kesinleşen değişiklikleri kuyruktan düşürür. */
    fun confirm(queue: PendingQueue, node: SyncNode, upTo: Long): PendingQueue =
        queue.copy(changes = queue.changes.filterNot { it.node == node && it.seq <= upTo })

    /** Aynı yapımın iki değişikliğinin toplam etkisi; birbirini götürüyorsa null. */
    private fun compose(first: PendingChange, second: PendingChange): PendingChange? = when (second.kind) {
        PendingKind.REMOVE ->
            if (first.kind == PendingKind.REMOVE) first else second.copy(previous = first)

        PendingKind.PUT -> when {
            first.kind != PendingKind.REMOVE -> second
            first.removed == second.record -> first.previous
            // Silinip yeniden eklenen yapım buluttaki eski puan ve bölümleriyle geri gelmesin.
            else -> second.copy(replace = true)
        }

        PendingKind.UPDATE -> when (first.kind) {
            PendingKind.REMOVE -> first
            PendingKind.PUT -> first.copy(record = update(first.record!!, second))
            PendingKind.UPDATE -> {
                val set = (first.set ?: JsonObject()).deepCopy()
                second.unset.orEmpty().forEach(set::remove)
                second.set?.entrySet()?.forEach { (name, value) -> set.add(name, value) }
                first.copy(
                    set = set,
                    unset = first.unset.orEmpty() + second.unset.orEmpty() - second.set?.keySet().orEmpty(),
                    episodesSet = first.episodesSet.orEmpty() - second.episodesRemoved.orEmpty() + second.episodesSet.orEmpty(),
                    episodesRemoved = first.episodesRemoved.orEmpty() + second.episodesRemoved.orEmpty() - second.episodesSet.orEmpty().keys
                )
            }
        }
    }

    // --- Buluta uygulama ---

    /** Sunucudaki güncel değere yalnızca [changes] uygulanmış hali; geriye bir şey kalmıyorsa null. */
    fun apply(node: SyncNode, cloud: JsonElement?, changes: List<PendingChange>): JsonElement? {
        val ordered = changes.filter { it.node == node }.sortedBy { it.seq }
        if (node == SyncNode.NOTES) {
            val notes = noteMap(cloud)
            ordered.forEach { change ->
                if (change.kind == PendingKind.REMOVE) notes.remove(change.key)
                else change.record?.get(NOTE_TEXT)?.let { notes[change.key] = it }
            }
            return if (notes.isEmpty()) null else JsonObject().apply { notes.forEach { (key, value) -> add(key, value) } }
        }

        if (node == SyncNode.ALARMS) {
            val alarms = noteMap(cloud)
            val seeded = AlarmRecords.SEEDED in alarms
            ordered.forEach { change ->
                when {
                    // Başka cihaz ilk kurulumu yaptıysa kullanıcının o günden beri kapattığı alarm geri açılmaz.
                    change.seed && (seeded || change.key in alarms) -> Unit
                    change.kind == PendingKind.REMOVE -> alarms.remove(change.key)
                    else -> change.record?.let { alarms[change.key] = it }
                }
            }
            return if (alarms.isEmpty()) null else JsonObject().apply { alarms.forEach { (key, value) -> add(key, value) } }
        }

        val records = rawRecords(cloud).toMutableList()
        fun indexOf(key: String) = records.indexOfFirst { it is JsonObject && keyOf(it) == key }
        for (change in ordered) {
            val index = indexOf(change.key)
            when (change.kind) {
                PendingKind.REMOVE -> records.removeAll { it is JsonObject && keyOf(it) == change.key }
                PendingKind.UPDATE -> if (index != -1) records[index] = update(records[index].asJsonObject, change)
                PendingKind.PUT -> {
                    val record = change.record ?: continue
                    when {
                        index == -1 -> records.add((change.at ?: records.size).coerceIn(0, records.size), record)
                        change.replace -> records[index] = record
                        else -> records[index] = merge(records[index].asJsonObject, record)
                    }
                }
            }
        }
        return if (records.isEmpty()) null else JsonArray().apply { records.forEach(::add) }
    }

    private fun withCurrentNames(record: JsonObject): JsonObject = record.deepCopy().apply {
        OLD_NAMES.forEach { (old, current) -> remove(old)?.let { if (!has(current)) add(current, it) } }
    }

    /** Cihazdaki listelere kuyruğun uygulanmış hali. */
    fun applyTo(data: OwnerData, queue: PendingQueue): OwnerData {
        fun list(node: SyncNode, items: List<MediaItem>) =
            if (queue.of(node).isEmpty()) items
            else toItems(apply(node, JsonArray().apply { items.forEach { add(toRecord(it)) } }, queue.of(node)))
        val notes = JsonObject().apply { data.notes.forEach { (id, text) -> addProperty(id.toString(), text) } }
        return OwnerData(
            list(SyncNode.MY_LIST, data.myList),
            list(SyncNode.FAVORITES, data.favorites),
            toNotes(apply(SyncNode.NOTES, notes, queue.of(SyncNode.NOTES))),
            AlarmRecords.fromJson(apply(SyncNode.ALARMS, AlarmRecords.toJson(data.alarms), queue.of(SyncNode.ALARMS)))
        )
    }

    private fun update(record: JsonObject, change: PendingChange): JsonObject {
        val result = withCurrentNames(record)
        change.unset.orEmpty().forEach(result::remove)
        change.set?.entrySet()?.forEach { (name, value) -> result.add(name, value) }
        writeEpisodes(result, episodes(record) - change.episodesRemoved.orEmpty() + change.episodesSet.orEmpty())
        return result
    }

    /** İki cihazın ayrı ayrı eklediği aynı yapım: buluttaki kayıt esastır, bölümler birleşir, puan ve işaretler kaybolmaz. */
    private fun merge(cloud: JsonObject, local: JsonObject): JsonObject {
        val result = withCurrentNames(cloud)
        local.entrySet().forEach { (name, value) -> if (!result.has(name)) result.add(name, value) }
        for (flag in listOf("isInList", "isFavorite", "isWatched")) {
            if (isTrue(local.get(flag))) result.addProperty(flag, true)
        }
        local.get("userRating")?.let { result.add("userRating", it) }
        writeEpisodes(result, episodes(local) + episodes(cloud))
        return result
    }

    private fun isTrue(value: JsonElement?): Boolean = value is JsonPrimitive && value.isBoolean && value.asBoolean

    private fun episodes(record: JsonObject): Map<String, Long> =
        (record.get(EPISODES) as? JsonObject)?.entrySet().orEmpty()
            .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isNumber }?.let { key to it.asLong } }.toMap()

    private fun writeEpisodes(record: JsonObject, episodes: Map<String, Long>) {
        if (episodes.isEmpty()) {
            record.remove(EPISODES)
        } else {
            record.add(EPISODES, JsonObject().apply { episodes.forEach { (key, time) -> addProperty(key, time) } })
        }
    }

    // --- Firebase değeri ---

    /** Firebase'in yazabildiği düz değer: Map, List, String, Boolean, Long veya Double. */
    fun toPlain(value: JsonElement?): Any? = when {
        value == null || value.isJsonNull -> null
        value.isJsonArray -> value.asJsonArray.map(::toPlain)
        value.isJsonObject -> value.asJsonObject.entrySet().associate { it.key to toPlain(it.value) }
        else -> value.asJsonPrimitive.let { primitive ->
            when {
                primitive.isBoolean -> primitive.asBoolean
                primitive.isNumber -> primitive.asString.toLongOrNull() ?: primitive.asDouble
                else -> primitive.asString
            }
        }
    }
}
