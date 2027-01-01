package com.kaan.watchlist.domain.model

/** Takvimdeki ay; [month] 1: Ocak. */
data class CalendarMonth(val year: Int, val month: Int) : Comparable<CalendarMonth> {
    val firstDay: Long get() = Days.parse(String.format(java.util.Locale.US, "%04d-%02d-01", year, month))!!
    val lastDay: Long get() = plus(1).firstDay - 1
    val first: String get() = Days.format(firstDay)
    val last: String get() = Days.format(lastDay)

    fun plus(months: Int): CalendarMonth = (year * 12 + month - 1 + months).let { CalendarMonth(Math.floorDiv(it, 12), Math.floorMod(it, 12) + 1) }

    operator fun contains(date: String): Boolean = date in first..last

    /** Pazartesiden başlayan tam haftalar; komşu ayların günleri de içindedir. */
    fun grid(): List<String> {
        val start = firstDay - Days.weekday(firstDay)
        val end = lastDay + 6 - Days.weekday(lastDay)
        return (start..end).map(Days::format)
    }

    override fun compareTo(other: CalendarMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    companion object {
        /** [date]: "yyyy-MM-dd". */
        fun of(date: String) = CalendarMonth(date.substring(0, 4).toInt(), date.substring(5, 7).toInt())
    }
}

/** Takvime giren yapım. [info]: bilinen son tarihler. */
data class CalendarTitle(
    val type: MediaType,
    val id: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val info: AlarmInfo,
    val totalSeasons: Int? = null,
    val hasAlarm: Boolean = false
) {
    val key: MediaKey get() = id to type
}

/** Bir yapımın bir gündeki kaydı; filmde [episodes] boştur. */
data class CalendarEntry(val title: CalendarTitle, val date: String, val episodes: List<Airing> = emptyList())

/** Keşfet kartının alt satırı. */
data class CalendarNews(val date: String, val episodes: Int, val movies: Int)

/** Takvimin kaynağı, sezon seçimi ve günlere dağılımı. Android'siz, birim testli. */
object CalendarRules {
    const val MONTHS_BACK = 3
    const val MONTHS_AHEAD = 6

    fun months(today: String): ClosedRange<CalendarMonth> = CalendarMonth.of(today).let { it.plus(-MONTHS_BACK)..it.plus(MONTHS_AHEAD) }

    /** Alarm kurulanlar, izlenen ve bitmemiş diziler, çıkış tarihi bilinen izlenmemiş filmler; aynı yapım bir kez. */
    fun titles(
        list: List<MediaItem>,
        playKeys: Set<MediaKey>,
        alarms: Map<String, MediaAlarm>,
        infos: Map<String, AlarmInfo>
    ): List<CalendarTitle> {
        val fromAlarms = alarms.values.map { alarm ->
            val item = list.findMedia(alarm.id, alarm.type)
            CalendarTitle(
                alarm.type, alarm.id, item?.title ?: alarm.title, item?.posterPath ?: alarm.posterPath, item?.backdropPath,
                newer(alarm.type, infos[alarm.key] ?: alarm.known, item?.let(AlarmRules::infoOf)), item?.totalSeasons, hasAlarm = true
            )
        }
        val fromList = list.filter {
            if (it.type == MediaType.MOVIE) !it.isWatched && Days.parse(it.releaseDate) != null
            else MyListTabs.tabOf(it, playKeys) == MyListTabKind.WATCHING
        }.map { CalendarTitle(it.type, it.id, it.title, it.posterPath, it.backdropPath, AlarmRules.infoOf(it), it.totalSeasons) }
        return (fromAlarms + fromList).distinctBy { it.key }
    }

    /** Alarmın kaydı ile listedeki kayıt ayrı zamanlarda yenilenir; dizide ileri tarihlisi, filmde alarmın Türkiye tarihi geçerlidir. */
    private fun newer(type: MediaType, alarm: AlarmInfo, listed: AlarmInfo?): AlarmInfo {
        fun AlarmInfo.reach(): String = listOfNotNull(next?.date, last?.date, "").max()
        return when {
            listed == null -> alarm
            type == MediaType.MOVIE -> if (Days.parse(alarm.release) != null) alarm else listed
            listed.reach() > alarm.reach() -> listed
            else -> alarm
        }
    }

    /** Kayıttaki tarihler eskimiş olabilir: sıradaki bölümü bilinmeyen veya tarihi geçmiş, bitmemiş dizi. */
    fun isStale(title: CalendarTitle, today: String): Boolean =
        title.type == MediaType.TV && title.info.status != "Ended" && title.info.status != "Canceled" && (Days.until(title.info.next?.date, today) ?: -1) < 0

    /**
     * Dizinin [from]..[to] arasındaki bölümleri. Yalnızca o günlere bölüm düşebilecek sezonlar [season] ile istenir;
     * alınamayan sezonda bilinen sıradaki ve son bölümle yetinilir.
     */
    suspend fun episodes(title: CalendarTitle, from: String, to: String, season: suspend (Int) -> List<Airing>?): List<Airing> {
        if (title.type != MediaType.TV) return emptyList()
        val next = title.info.next?.takeIf { it.season > 0 && Days.parse(it.date) != null }
        val last = title.info.last?.takeIf { it.season > 0 && Days.parse(it.date) != null }
        val found = mutableMapOf<Int, List<Airing>?>()
        suspend fun load(number: Int): List<String> {
            if (number !in found) found[number] = season(number)
            return found[number].orEmpty().mapNotNull { airing -> airing.date?.takeIf { Days.parse(it) != null } }
        }

        // Geriye: son yayınlanan sezon ay içinde başladıysa önceki sezon da aynı aya düşebilir.
        if (last != null && last.date!! >= from) {
            var number = last.season
            while (number > 0) {
                val start = load(number).minOrNull() ?: break
                if (start <= from) break
                number--
            }
        }
        // İleriye: beklenen sezon bu günlerde bitiyorsa duyurulmuş sonraki sezon.
        if (next != null && next.date!! <= to) {
            var number = next.season
            while (number == next.season || number <= (title.totalSeasons ?: 0)) {
                val end = load(number).maxOrNull() ?: break
                if (end >= to) break
                number++
            }
        }
        return known(title, found.values.flatMap { it.orEmpty() }).filter { it.date!! in from..to }.sortedWith(compareBy({ it.date }, { it.season }, { it.episode }))
    }

    /** Alınan sezonların bölümleri ve kayıtta bilinen sıradaki ile son bölüm; aynı bölümde sezondaki tarih geçerlidir. */
    fun known(title: CalendarTitle, loaded: List<Airing>): List<Airing> =
        (loaded + listOfNotNull(title.info.last, title.info.next)).filter { it.season > 0 && Days.parse(it.date) != null }.distinctBy { it.season to it.episode }

    /** Gün -> kayıtlar. Aynı dizinin aynı gündeki bölümleri tek kayıtta toplanır. */
    fun byDay(titles: List<CalendarTitle>, episodes: Map<MediaKey, List<Airing>>, from: String, to: String): Map<String, List<CalendarEntry>> =
        titles.distinctBy { it.key }.flatMap { title ->
            if (title.type == MediaType.MOVIE) {
                listOfNotNull(title.info.release?.takeIf { Days.parse(it) != null && it in from..to }?.let { CalendarEntry(title, it) })
            } else {
                episodes[title.key].orEmpty().filter { it.date != null && it.date in from..to }.distinctBy { it.season to it.episode }
                    .groupBy { it.date!! }.map { (date, list) -> CalendarEntry(title, date, list.sortedWith(compareBy({ it.season }, { it.episode }))) }
            }
        }.sortedWith(compareBy({ !it.title.hasAlarm }, { it.title.title })).groupBy { it.date }.toSortedMap()

    /** Bugünden başlar; bugünden önceki [selected] güne basıldıysa oradan. Geçmiş ayda bütün günler görünür. */
    fun listed(days: Map<String, List<CalendarEntry>>, month: CalendarMonth, today: String, selected: String?): Map<String, List<CalendarEntry>> {
        val start = if (month < CalendarMonth.of(today)) month.first else minOf(today, selected ?: today)
        return days.filterKeys { it >= start && it in month }
    }

    /** Bugünün, yoksa en yakın günün kayıtları. */
    fun news(days: Map<String, List<CalendarEntry>>, today: String): CalendarNews? =
        days.filter { it.key >= today && it.value.isNotEmpty() }.minByOrNull { it.key }?.let { (date, entries) ->
            CalendarNews(date, entries.sumOf { it.episodes.size }, entries.count { it.title.type == MediaType.MOVIE })
        }
}
