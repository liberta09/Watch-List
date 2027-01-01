package com.kaan.watchlist.domain.model

/** "yyyy-MM-dd" tarihleriyle gün hesabı; saat dilimi ve yaz saati karışmaz. */
object Days {
    private val DATE = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

    /** 1970-01-01'den beri geçen gün; tarih boş veya bozuksa null. */
    fun parse(date: String?): Long? {
        val (year, month, day) = DATE.matchEntire(date ?: return null)?.destructured ?: return null
        val m = month.toInt()
        val d = day.toInt()
        if (m !in 1..12 || d !in 1..31) return null
        val y = year.toLong() - if (m <= 2) 1 else 0
        val era = y.floorDiv(400L)
        val yearOfEra = y - era * 400
        val dayOfYear = (153 * (m + if (m > 2) -3 else 9) + 2) / 5 + d - 1
        return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    }

    fun until(date: String?, today: String): Long? {
        return (parse(date) ?: return null) - (parse(today) ?: return null)
    }

    private fun Long.floorDiv(other: Long): Long = Math.floorDiv(this, other)

    /** [parse] işleminin tersi. */
    fun format(day: Long): String {
        val z = day + 719_468
        val era = z.floorDiv(146_097L)
        val dayOfEra = z - era * 146_097
        val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val m = (5 * dayOfYear + 2) / 153
        val month = if (m < 10) m + 3 else m - 9
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", yearOfEra + era * 400 + if (month <= 2) 1 else 0, month, dayOfYear - (153 * m + 2) / 5 + 1)
    }

    /** 0: pazartesi, 6: pazar. */
    fun weekday(day: Long): Int = Math.floorMod(day + 3, 7L).toInt()
}

/** TMDB'deki sezon kaydı; tarih henüz açıklanmadıysa null. */
data class SeasonDate(val number: Int, val date: String?)

/** TMDB'den yeni alınan bilgi. [episodes]: yalnızca [AlarmRules.seasonsToFetch] ile istenen sezonların bölümleri. */
data class AlarmFetch(
    val info: AlarmInfo,
    val seasons: List<SeasonDate> = emptyList(),
    val episodes: Map<Int, List<Airing>> = emptyMap()
)

/**
 * Alarmın bu cihazdaki geçmişi. Her cihaz kendi bildirimini gönderdiği için hesaba yazılmaz.
 *
 * [since]: alarmın bu cihazda başladığı gün; öncesinde çıkanlar için bildirim gelmez.
 * [seasons]: duyurulduğu bilinen sezonlar ve tarihleri ("" ise tarihsiz); hiç bakılmadıysa null.
 * [sent]: gönderilmiş olaylar ve gönderildiği andaki tarihleri.
 */
data class AlarmMemory(
    val createdAt: Long,
    val since: String,
    val info: AlarmInfo? = null,
    val seasons: Map<Int, String>? = null,
    val sent: Map<String, String> = emptyMap()
)

enum class AlarmEventKind { EPISODE, SEASON_START, FULL_SEASON, SEASON_ANNOUNCED, RELEASE, RELEASE_DATE }

/** Bildirilecek tek olay. [keys]: gönderilince [AlarmMemory.sent]'e yazılacak anahtarlar. */
data class AlarmEvent(
    val kind: AlarmEventKind,
    val season: Int = 0,
    val episode: Int = 0,
    val date: String? = null,
    val keys: List<String> = emptyList()
)

/** [events] aynı yapımın tek bildiriminde toplanır; boşsa bildirim yoktur. */
data class AlarmDecision(val events: List<AlarmEvent>, val memory: AlarmMemory)

/** Alarmlarım sayfasının bölümleri. */
data class AlarmGroups(
    val thisWeek: List<Pair<MediaAlarm, AlarmInfo>>,
    val upcoming: List<Pair<MediaAlarm, AlarmInfo>>,
    val waiting: List<Pair<MediaAlarm, AlarmInfo>>
) {
    val count: Int get() = thisWeek.size + upcoming.size + waiting.size
}

/** Alarm penceresinde yapıma göre gösterilecek seçenekler. */
enum class AlarmOptions { SHOW, ENDED_SHOW, MOVIE, NONE }

/** Hangi alarm için ne zaman bildirim gönderileceği. Android'siz, birim testli. */
object AlarmRules {
    /** Cihaz kapalıyken kaçan olay en fazla bu kadar gün geriye bildirilir. */
    const val LATE_DAYS = 3
    private const val KEEP_DAYS = 90
    /** Türkiye tarihi genel tarihten bu kadar gün sonraysa ilk vizyon değil, yeniden gösterimdir. */
    private const val RERELEASE_DAYS = 365

    // --- Yapıma uygun seçenekler ---

    fun isEnded(info: AlarmInfo?): Boolean = info != null && info.next?.date.isNullOrBlank() && (info.status == "Ended" || info.status == "Canceled")

    /** Çıkmış filmde alarm yoktur. Filmin bilgisi henüz gelmediyse de gösterilmez, sonradan kaybolan düğme olmasın. */
    fun options(type: MediaType, info: AlarmInfo?, today: String): AlarmOptions = when {
        type == MediaType.TV -> if (isEnded(info)) AlarmOptions.ENDED_SHOW else AlarmOptions.SHOW
        info == null || isReleased(info, today) -> AlarmOptions.NONE
        else -> AlarmOptions.MOVIE
    }

    fun isReleased(info: AlarmInfo, today: String): Boolean =
        Days.until(info.release, today)?.let { it <= 0 } ?: (info.status == "Released")

    /** Çıkış tarihi geçmiş film alarmının işi bitmiştir; sayılmaz ve listede görünmez. */
    fun isDone(alarm: MediaAlarm, info: AlarmInfo, today: String): Boolean =
        alarm.type == MediaType.MOVIE && (Days.until(info.release, today) ?: 0) < 0

    /** Türkiye'deki en erken vizyon tarihi, yoksa genel tarih. */
    fun releaseDate(turkey: List<String>, general: String?): String? {
        val local = turkey.filter { Days.parse(it) != null }.minOrNull() ?: return general?.ifBlank { null }
        val gap = Days.until(local, general.orEmpty())
        return if (gap != null && gap > RERELEASE_DAYS) general else local
    }

    // --- Sıradaki olay ---

    /** Alarmın seçimlerine uyan, tarihi bilinen sıradaki bölüm veya vizyon günü. */
    fun nextDate(alarm: MediaAlarm, info: AlarmInfo, today: String): String? {
        val date = if (alarm.type == MediaType.MOVIE) {
            info.release.takeIf { alarm.release }
        } else {
            info.next?.takeIf { if (it.episode == 1) alarm.seasons || alarm.episodes else alarm.episodes }?.date
        }
        return date?.takeIf { (Days.until(it, today) ?: -1) >= 0 }
    }

    /**
     * Bildirimin bugünden kaç gün sonra geleceği; tarih belli değilse null.
     * [passedToday]: bugünkü bildirim saati geçti, ilk kontrol yarın.
     */
    fun daysUntilNotice(alarm: MediaAlarm, info: AlarmInfo, today: String, passedToday: Boolean): Int? {
        val days = Days.until(nextDate(alarm, info, today), today) ?: return null
        return maxOf(days - alarm.daysBefore, if (passedToday) 1L else 0L).toInt()
    }

    /** Alarmlarım: 7 günden yakın, daha sonra ve tarihi belli olmayanlar. */
    fun group(alarms: Collection<MediaAlarm>, infos: Map<String, AlarmInfo>, today: String): AlarmGroups {
        val rows = alarms.map { it to (infos[it.key] ?: it.known) }.filterNot { (alarm, info) -> isDone(alarm, info, today) }
        val (dated, waiting) = rows.partition { (alarm, info) -> nextDate(alarm, info, today) != null }
        val (week, later) = dated.sortedWith(compareBy({ (alarm, info) -> nextDate(alarm, info, today) }, { it.first.title }))
            .partition { (alarm, info) -> (Days.until(nextDate(alarm, info, today), today) ?: 0) < 7 }
        return AlarmGroups(week, later, waiting.sortedBy { it.first.title })
    }

    // --- İlk kurulum ---

    /** İzlenmekte olan bitmemiş diziler ve listedeki henüz çıkmamış filmler. */
    fun initialAlarms(list: List<MediaItem>, today: String, now: Long): List<MediaAlarm> = list.mapNotNull { item ->
        val info = infoOf(item)
        when {
            item.type == MediaType.TV && !item.isWatched && item.watchedEpisodes.isNotEmpty() && item.showStatus != "Ended" && item.showStatus != "Canceled" ->
                create(item, info, now).copy(episodes = true, seasons = true, announcements = true)
            item.type == MediaType.MOVIE && !item.isWatched && (Days.until(item.releaseDate, today) ?: 0) > 0 -> create(item, info, now).copy(release = true)
            else -> null
        }
    }

    fun create(item: MediaItem, info: AlarmInfo, now: Long) =
        MediaAlarm(type = item.type, id = item.id, title = item.title, posterPath = item.posterPath, createdAt = now, known = info)

    /** Listedeki kayıtta bilinen tarihler. */
    fun infoOf(item: MediaItem): AlarmInfo = if (item.type == MediaType.MOVIE) {
        AlarmInfo(release = item.releaseDate?.ifBlank { null })
    } else {
        AlarmInfo(
            next = airing(item.nextEpisodeSeason, item.nextEpisodeNumber, item.nextEpisodeAirDate),
            last = airing(item.lastAiredSeason, item.lastAiredEpisode, item.lastAiredDate),
            status = item.showStatus
        )
    }

    fun airing(season: Int?, episode: Int?, date: String?): Airing? =
        if (season == null || episode == null) null else Airing(season, episode, date?.ifBlank { null })

    // --- Günlük kontrol ---

    /** Alarm yeni kurulduysa (veya kaldırılıp yeniden kurulduysa) geçmişi baştan başlar; gönderilmiş olaylar hatırlanır. */
    fun memoryFor(alarm: MediaAlarm, memory: AlarmMemory?, today: String): AlarmMemory =
        if (memory != null && memory.createdAt == alarm.createdAt) memory
        else AlarmMemory(alarm.createdAt, since = today, sent = memory?.sent.orEmpty())

    /** Zamanı gelmiş bölümü olan sezonlar. Bölüm listesi bütün sezonun aynı gün çıkıp çıkmadığını gösterir. */
    fun seasonsToFetch(alarm: MediaAlarm, info: AlarmInfo, memory: AlarmMemory, today: String): Set<Int> =
        if (alarm.type != MediaType.TV || !(alarm.episodes || alarm.seasons)) emptySet()
        else listOfNotNull(info.next, info.last).filter { it.season > 0 && isDue(alarm, it.date, memory, today) }.map { it.season }.toSet()

    /**
     * [fetch]: internet yoksa null, karar son bilinen tarihle verilir. [watched]: izlenmiş bölümler ("S1_E2").
     * [oldKeys]: 1.2.2 ve öncesinin gönderdiği bildirimler ("1396_2027-01-04_tv_today").
     */
    fun decide(
        alarm: MediaAlarm,
        fetch: AlarmFetch?,
        previous: AlarmMemory?,
        today: String,
        watched: Set<String> = emptySet(),
        movieWatched: Boolean = false,
        oldKeys: Set<String> = emptySet()
    ): AlarmDecision {
        val memory = memoryFor(alarm, previous, today)
        val before = memory.info ?: alarm.known
        val info = fetch?.info ?: before
        val events = if (alarm.type == MediaType.MOVIE) {
            if (movieWatched || !alarm.release) emptyList() else movieEvents(alarm, info, before, memory, today, oldKeys)
        } else {
            val aired = if (alarm.episodes || alarm.seasons) episodeEvents(alarm, info, fetch, memory, today, watched, oldKeys) else emptyList()
            val started = aired.filter { it.kind != AlarmEventKind.EPISODE }.map { it.season }.toSet()
            aired + announcements(alarm, fetch, memory, today, watched).filter { it.season !in started }
        }
        val seasons = if (fetch == null || fetch.seasons.isEmpty()) memory.seasons else memory.seasons.orEmpty() + knownSeasons(fetch)
        val sent = memory.sent.filterValues { date -> date.isEmpty() || (Days.until(date, today) ?: 0) > -KEEP_DAYS }
        return AlarmDecision(events, memory.copy(info = info, seasons = seasons, sent = sent))
    }

    /** Bildirim gösterildikten sonraki geçmiş. */
    fun markSent(memory: AlarmMemory, events: List<AlarmEvent>): AlarmMemory =
        memory.copy(sent = memory.sent + events.flatMap { event -> event.keys.map { it to event.date.orEmpty() } })

    private fun isDue(alarm: MediaAlarm, date: String?, memory: AlarmMemory, today: String): Boolean {
        val days = Days.until(date, today) ?: return false
        return days in -LATE_DAYS.toLong()..alarm.daysBefore.toLong() && (Days.until(date, memory.since) ?: -1) >= 0
    }

    /**
     * Aynı olay bir kez bildirilir; TMDB tarihi ileri alırsa yeni tarih için yeniden bildirilebilir. "Aynı gün" bildirimi
     * gelmişse sonradan "1 gün önce" seçmek aynı bölümü ikinci kez bildirmez.
     */
    private fun isSent(alarm: MediaAlarm, memory: AlarmMemory, event: String, date: String?): Boolean =
        MediaAlarm.DAYS_BEFORE.filter { it <= alarm.daysBefore }.any { days ->
            val sentFor = memory.sent["${event}_$days"]
            sentFor != null && (date == null || date <= sentFor)
        }

    private fun oldKey(alarm: MediaAlarm, date: String?): String = "${alarm.id}_${date}_" + when {
        alarm.type == MediaType.MOVIE -> "movie_today"
        alarm.daysBefore == 7 -> "tv_7days"
        else -> "tv_today"
    }

    private fun episodeEvents(
        alarm: MediaAlarm, info: AlarmInfo, fetch: AlarmFetch?, memory: AlarmMemory, today: String, watched: Set<String>, oldKeys: Set<String>
    ): List<AlarmEvent> {
        val listed = fetch?.episodes?.values?.flatten().orEmpty()
        val due = (listed + listOfNotNull(info.next, info.last))
            .filter { it.season > 0 && it.episode > 0 }
            .distinctBy { it.season to it.episode }
            .filter { isDue(alarm, it.date, memory, today) }
            .sortedWith(compareBy({ it.season }, { it.episode }))
        return due.groupBy { it.season }.flatMap { (season, airings) ->
            val all = fetch?.episodes?.get(season).orEmpty().filter { it.episode > 0 }
            val whole = all.size > 1 && all.all { it.date == all[0].date } && airings.size == all.size
            val seen = airings.filter { "S${season}_E${it.episode}" in watched }
            fun keys(items: List<Airing>) = items.map { "S${season}_E${it.episode}_${alarm.daysBefore}" }
            fun isNew(airing: Airing) = airing !in seen && !isSent(alarm, memory, "S${season}_E${airing.episode}", airing.date) && oldKey(alarm, airing.date) !in oldKeys
            if (whole) {
                // Sezondan bir bölüm izlediyse çıktığını zaten biliyordur.
                if (seen.isEmpty() && isNew(airings[0])) listOf(AlarmEvent(AlarmEventKind.FULL_SEASON, season, 1, airings[0].date, keys(airings))) else emptyList()
            } else {
                airings.filter { (alarm.episodes || it.episode == 1) && isNew(it) }.map {
                    val kind = if (it.episode == 1) AlarmEventKind.SEASON_START else AlarmEventKind.EPISODE
                    AlarmEvent(kind, season, it.episode, it.date, keys(listOf(it)))
                }
            }
        }
    }

    private fun knownSeasons(fetch: AlarmFetch): Map<Int, String> {
        val dates = fetch.seasons.filter { it.number > 0 }.associate { it.number to it.date.orEmpty() }.toMutableMap()
        fetch.info.next?.takeIf { it.season > 0 }?.let { next ->
            if (dates[next.season].isNullOrEmpty()) dates[next.season] = next.date.takeIf { next.episode == 1 }.orEmpty()
        }
        return dates
    }

    /** İlk kez görünen sezon bir kez, tarihi sonradan belli olursa bir kez daha. İlk kontrolde görülenler zaten biliniyordur. */
    private fun announcements(alarm: MediaAlarm, fetch: AlarmFetch?, memory: AlarmMemory, today: String, watched: Set<String>): List<AlarmEvent> {
        val known = memory.seasons ?: return emptyList()
        if (fetch == null || !alarm.announcements) return emptyList()
        return knownSeasons(fetch).toSortedMap().mapNotNull { (season, date) ->
            val old = known[season]
            val news = old == null || (old.isEmpty() && date.isNotEmpty())
            if (!news || watched.any { it.startsWith("S${season}_") }) return@mapNotNull null
            if (date.isNotEmpty() && (Days.until(date, today) ?: 0) < -LATE_DAYS) return@mapNotNull null
            val key = if (date.isEmpty()) "S${season}_NEW" else "S${season}_DATE"
            if (key in memory.sent) null
            else AlarmEvent(AlarmEventKind.SEASON_ANNOUNCED, season, 1, date.ifEmpty { null }, listOf(key))
        }
    }

    private fun movieEvents(
        alarm: MediaAlarm, info: AlarmInfo, before: AlarmInfo, memory: AlarmMemory, today: String, oldKeys: Set<String>
    ): List<AlarmEvent> {
        val date = info.release ?: return emptyList()
        if (isDue(alarm, date, memory, today)) {
            return if (isSent(alarm, memory, "RELEASE", date) || oldKey(alarm, date) in oldKeys) emptyList()
            else listOf(AlarmEvent(AlarmEventKind.RELEASE, date = date, keys = listOf("RELEASE_${alarm.daysBefore}")))
        }
        // Alarm kurulurken "tarih açıklanınca haber veririz" denmişti.
        val announced = before.release == null && (Days.until(date, today) ?: -1) > 0 && "DATE" !in memory.sent
        return if (announced) listOf(AlarmEvent(AlarmEventKind.RELEASE_DATE, date = date, keys = listOf("DATE"))) else emptyList()
    }
}
