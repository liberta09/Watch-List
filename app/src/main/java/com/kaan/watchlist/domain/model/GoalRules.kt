package com.kaan.watchlist.domain.model

import java.util.Calendar
import java.util.TimeZone

/** Yıllık film hedefi. [count] null ise kaldırılmıştır. [at]: değiştirildiği an; iki cihazda son değişiklik geçerlidir. */
data class GoalRecord(val count: Int?, val at: Long, val pending: Boolean = false)

/** Cihazdaki hedef kaydının bulutla eşitlenmesi. */
object GoalSync {
    fun set(records: Map<Int, GoalRecord>, year: Int, count: Int?, now: Long): Map<Int, GoalRecord> =
        // Saati geri kalmış cihazda da yeni değişiklik, bilinen son değişiklikten sonra sayılır.
        records + (year to GoalRecord(count, maxOf(now, (records[year]?.at ?: 0) + 1), pending = true))

    /** Buluttan inen hali; henüz gönderilmemiş ve daha yeni olan değer korunur. */
    fun receive(records: Map<Int, GoalRecord>, cloud: Map<Int, GoalRecord>): Map<Int, GoalRecord> =
        cloud + records.filter { (year, mine) -> mine.pending && wins(mine, cloud[year]) }

    fun wins(mine: GoalRecord, cloud: GoalRecord?): Boolean = cloud == null || mine.at > cloud.at

    /** [sent] gönderildi; bu arada yeniden değiştiyse yeni değer beklemeye devam eder. */
    fun sent(records: Map<Int, GoalRecord>, year: Int, sent: GoalRecord): Map<Int, GoalRecord> =
        if (records[year] == sent) records + (year to sent.copy(pending = false)) else records
}

/** Hedefin durumu. [watched]: izlenme sırasıyla o yılın filmleri. */
data class GoalProgress(val year: Int, val goal: Int, val watched: List<MediaItem>, val ahead: Int) {
    val count: Int get() = watched.size
    val isReached: Boolean get() = count >= goal
}

object GoalRules {
    const val MAX = 365
    val PRESETS = listOf(12, 24, 50, 100)
    /** Bundan büyük hedefte kareler yerine ilerleme çubuğu çıkar. */
    const val GRID_MAX = 100

    fun parse(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..MAX }

    fun watchedIn(list: List<MediaItem>, year: Int, zone: TimeZone = TimeZone.getDefault()): List<MediaItem> {
        val date = Calendar.getInstance(zone)
        return list.filter { item ->
            item.type == MediaType.MOVIE && item.isWatched && item.watchedAt != null &&
                date.apply { timeInMillis = item.watchedAt }.get(Calendar.YEAR) == year
        }.distinctBy { it.mediaKey }.sortedBy { it.watchedAt }
    }

    /** Yılın bugüne kadar geçen kısmına düşen film sayısı. */
    fun expected(goal: Int, dayOfYear: Int, daysInYear: Int): Int = goal * dayOfYear / daysInYear

    fun progress(list: List<MediaItem>, goal: Int, now: Calendar = Calendar.getInstance()): GoalProgress {
        val year = now.get(Calendar.YEAR)
        val watched = watchedIn(list, year, now.timeZone)
        return GoalProgress(year, goal, watched, watched.size - expected(goal, now.get(Calendar.DAY_OF_YEAR), now.getActualMaximum(Calendar.DAY_OF_YEAR)))
    }
}
