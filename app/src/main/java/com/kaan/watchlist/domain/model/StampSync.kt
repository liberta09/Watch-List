package com.kaan.watchlist.domain.model

/** Değiştirildiği anla ([at]) saklanan kayıt. [pending]: bu cihazdaki değişiklik henüz buluta gitmedi. */
interface Stamped {
    val at: Long
    val pending: Boolean
}

/** Cihazdaki kopyanın bulutla eşitlenmesinin ortak kuralları: iki cihazda son değişiklik geçerlidir. */
object StampSync {
    /** Saati geri kalmış cihazda da yeni değişiklik, bilinen son değişiklikten sonra sayılır. */
    fun next(now: Long, last: Long?): Long = maxOf(now, (last ?: 0) + 1)

    fun wins(mine: Stamped, cloud: Stamped?): Boolean = cloud == null || mine.at > cloud.at

    /** Buluttan inen hali; henüz gönderilmemiş ve daha yeni olan kayıt korunur. */
    fun <K, V : Stamped> receive(records: Map<K, V>, cloud: Map<K, V>): Map<K, V> =
        cloud + records.filter { (key, mine) -> mine.pending && wins(mine, cloud[key]) }
}

/** Alarm kurulan oyuncu. [name] null ise alarm kaldırılmıştır. */
data class PersonRecord(val name: String?, val photo: String?, override val at: Long, override val pending: Boolean = false) : Stamped

/** Ekranda ve kontrolde kullanılan hali. */
data class PersonAlarm(val id: Int, val name: String, val photo: String?, val at: Long)

object PeopleSync {
    fun set(records: Map<Int, PersonRecord>, id: Int, name: String, photo: String?, now: Long) =
        records + (id to PersonRecord(name, photo, StampSync.next(now, records[id]?.at), pending = true))

    fun remove(records: Map<Int, PersonRecord>, id: Int, now: Long) =
        if (records[id]?.name == null) records else records + (id to PersonRecord(null, null, StampSync.next(now, records[id]?.at), pending = true))

    fun shown(records: Map<Int, PersonRecord>): List<PersonAlarm> =
        records.mapNotNull { (id, record) -> record.name?.let { PersonAlarm(id, it, record.photo, record.at) } }.sortedByDescending { it.at }
}
