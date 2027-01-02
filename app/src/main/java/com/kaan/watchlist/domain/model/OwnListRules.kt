package com.kaan.watchlist.domain.model

data class OwnListItem(val id: Int, val type: MediaType, val title: String, val posterPath: String?, val at: Long = 0) {
    val mediaKey: MediaKey get() = id to type
    val key: String get() = MediaAlarm.keyOf(type, id)
}

/** Kullanıcının kendi listesi; yapımlar ekleniş sırasındadır. [group]: ortak listeyse paylaşılan hali, [isMine]: sahibi kullanıcı. */
data class OwnList(
    val id: String,
    val name: String,
    val createdAt: Long,
    val changedAt: Long,
    val items: List<OwnListItem>,
    val group: GroupList? = null,
    val isMine: Boolean = true
)

/** Listedeki yapımın kaydı. [title] null ise yapım listeden çıkarılmıştır. */
data class ListItemRecord(val title: String?, val poster: String?, override val at: Long, override val pending: Boolean = false) : Stamped

/**
 * Listenin kaydı; yapımların anahtarı "TV_1396". [name] null ise liste silinmiştir. [updatedAt] adın değiştiği veya listenin
 * silindiği andır: yapım eklemek onu değiştirmez, yoksa başka cihazda verilen yeni adı eski ad ezerdi.
 */
data class OwnListRecord(
    val name: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val pending: Boolean = false,
    val items: Map<String, ListItemRecord> = emptyMap()
) {
    val isWaiting: Boolean get() = pending || items.values.any { it.pending }
    val size: Int get() = items.values.count { it.title != null }
}

object OwnListRules {
    const val MAX_LISTS = 50
    const val MAX_ITEMS = 300
    const val NAME_MAX = 40

    /** Geçerli ad; boşsa veya uzunsa null. */
    fun cleanName(text: String): String? = text.trim().replace(Regex("\\s+"), " ").takeIf { it.length in 1..NAME_MAX }

    fun shown(records: Map<String, OwnListRecord>): List<OwnList> = records.mapNotNull { (id, record) ->
        val name = record.name ?: return@mapNotNull null
        val items = record.items.mapNotNull { (key, item) ->
            val (type, number) = parseKey(key) ?: return@mapNotNull null
            OwnListItem(number, type, item.title ?: return@mapNotNull null, item.poster, item.at)
        }.sortedWith(compareBy({ it.at }, { it.key }))
        OwnList(id, name, record.createdAt, maxOf(record.updatedAt, record.items.values.maxOfOrNull { it.at } ?: 0), items)
    }.sortedWith(compareByDescending<OwnList> { it.changedAt }.thenBy { it.id })

    /** [others]: sınıra birlikte giren ortak listelerin sayısı. */
    fun canCreate(records: Map<String, OwnListRecord>, others: Int = 0): Boolean = records.values.count { it.name != null } + others < MAX_LISTS

    fun create(records: Map<String, OwnListRecord>, id: String, name: String, now: Long, createdAt: Long = 0, others: Int = 0): Map<String, OwnListRecord> {
        val clean = cleanName(name)
        return if (clean == null || id in records || !canCreate(records, others)) records else records + (id to OwnListRecord(clean, createdAt.takeIf { it > 0 } ?: now, now, pending = true))
    }

    fun rename(records: Map<String, OwnListRecord>, id: String, name: String, now: Long): Map<String, OwnListRecord> {
        val clean = cleanName(name) ?: return records
        return edit(records, id) { if (it.name == clean) it else it.copy(name = clean, updatedAt = StampSync.next(now, it.updatedAt), pending = true) }
    }

    fun delete(records: Map<String, OwnListRecord>, id: String, now: Long): Map<String, OwnListRecord> =
        edit(records, id) { OwnListRecord(null, it.createdAt, StampSync.next(now, it.updatedAt), pending = true) }

    /** Listede olanlar olduğu gibi kalır, sınırı aşanlar eklenmez. Birlikte eklenenler verilen sırada durur. */
    fun add(records: Map<String, OwnListRecord>, id: String, items: List<OwnListItem>, now: Long): Map<String, OwnListRecord> = edit(records, id) { list ->
        val fresh = items.distinctBy { it.key }.filter { list.items[it.key]?.title == null }.take((MAX_ITEMS - list.size).coerceAtLeast(0))
        list.copy(items = list.items + fresh.mapIndexed { index, item ->
            item.key to ListItemRecord(item.title.ifBlank { item.key }, item.posterPath, StampSync.next(now + index, list.items[item.key]?.at), pending = true)
        })
    }

    fun remove(records: Map<String, OwnListRecord>, id: String, key: String, now: Long): Map<String, OwnListRecord> = edit(records, id) { list ->
        val old = list.items[key]
        if (old?.title == null) list else list.copy(items = list.items + (key to ListItemRecord(null, null, StampSync.next(now, old.at), pending = true)))
    }

    private fun edit(records: Map<String, OwnListRecord>, id: String, change: (OwnListRecord) -> OwnListRecord): Map<String, OwnListRecord> {
        val list = records[id]?.takeIf { it.name != null } ?: return records
        return records + (id to change(list))
    }

    /**
     * Cihazdaki ve buluttaki halin birleşimi. Silinmiş liste hiçbir değişiklikle geri gelmez; adın son verileni geçerlidir, yapımlar
     * ayrı ayrı birleşir.
     */
    fun merge(mine: OwnListRecord?, cloud: OwnListRecord?): OwnListRecord? {
        if (mine == null) return cloud
        if (cloud == null) return mine.takeIf { it.isWaiting }
        if (cloud.name == null) return cloud
        if (mine.name == null) return if (mine.pending) mine else cloud
        val items = StampSync.receive(mine.items, cloud.items)
        return if (mine.pending && mine.updatedAt > cloud.updatedAt) mine.copy(items = items) else cloud.copy(items = items)
    }

    /**
     * Liste başka cihazda ortak yapıldıysa (kendi kaydı silinmiş görünür) bu cihazda bekleyen yeni yapımlar. Liste gerçekten silindiyse
     * bunlar da atılır; hangisi olduğu ortak listeler okununca anlaşılır.
     */
    fun leftovers(records: Map<String, OwnListRecord>, cloud: Map<String, OwnListRecord>): Map<String, Map<String, ListItemRecord>> = records.mapNotNull { (id, mine) ->
        if (mine.name == null || cloud[id] == null || cloud.getValue(id).name != null) return@mapNotNull null
        mine.items.filterValues { it.pending && it.title != null }.ifEmpty { null }?.let { id to it }
    }.toMap()

    fun receive(records: Map<String, OwnListRecord>, cloud: Map<String, OwnListRecord>): Map<String, OwnListRecord> =
        (cloud.keys + records.keys).mapNotNull { id -> merge(records[id], cloud[id])?.let { id to it } }.toMap()

    /** [sent] gönderildi; bu arada yeniden değişen parçalar beklemeye devam eder. */
    fun settle(current: OwnListRecord, sent: OwnListRecord): OwnListRecord = current.copy(
        pending = current.pending && !(current.name == sent.name && current.updatedAt == sent.updatedAt),
        items = current.items.mapValues { (key, item) -> if (item == sent.items[key]) item.copy(pending = false) else item }
    )

    fun parseKey(key: String): Pair<MediaType, Int>? {
        val type = MediaType.entries.find { key.startsWith("${it.name}_") } ?: return null
        return type to (key.removePrefix("${type.name}_").toIntOrNull() ?: return null)
    }
}
