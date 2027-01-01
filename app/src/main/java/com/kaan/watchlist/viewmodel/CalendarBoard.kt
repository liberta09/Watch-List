package com.kaan.watchlist.viewmodel

import com.kaan.watchlist.data.repository.MediaRepository
import com.kaan.watchlist.domain.model.Airing
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.CalendarEntry
import com.kaan.watchlist.domain.model.CalendarMonth
import com.kaan.watchlist.domain.model.CalendarRules
import com.kaan.watchlist.domain.model.CalendarTitle
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.util.AlarmTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** TMDB'den alınanlar: sezonların bölümleri ve listede olmayan alarmların yatay görseli. */
data class CalendarData(val seasons: Map<MediaKey, Map<Int, List<Airing>>> = emptyMap(), val backdrops: Map<MediaKey, String> = emptyMap())

/**
 * Takvimin verisi. Yapımlar her zaman hesabın o anki listesinden ve alarmlarından hesaplanır, burada yalnızca TMDB'den alınan
 * tarihler tutulur. Aynı anda en çok 4 istek gider, alınan sezon 6 saat yeniden istenmez. Ana iş parçacığında çalışır.
 */
class CalendarBoard(private val repository: MediaRepository, private val scope: CoroutineScope, private val playKeys: () -> Set<MediaKey>) {
    private val _data = MutableStateFlow(CalendarData())
    val data: StateFlow<CalendarData> = _data.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val seasonTimes = mutableMapOf<Pair<MediaKey, Int>, Long>()
    private val refreshTimes = mutableMapOf<MediaKey, Long>()
    private val gate = Semaphore(4)
    private var monthJob: Job? = null
    private var todayJob: Job? = null

    fun titles(list: List<MediaItem>, alarms: Map<String, MediaAlarm>, infos: Map<String, AlarmInfo>, play: Set<MediaKey>, data: CalendarData): List<CalendarTitle> =
        CalendarRules.titles(list, play, alarms, infos).map { if (it.backdropPath == null) it.copy(backdropPath = data.backdrops[it.key]) else it }

    fun days(titles: List<CalendarTitle>, data: CalendarData, from: String, to: String): Map<String, List<CalendarEntry>> =
        CalendarRules.byDay(titles, titles.associate { it.key to CalendarRules.known(it, data.seasons[it.key].orEmpty().values.flatten()) }, from, to)

    private fun currentTitles() = repository.alarms.value.let { titles(repository.myList.value, it, repository.currentAlarmInfo(it), playKeys(), _data.value) }

    /** Gösterilen ay; yeni ay açılınca öncekinin kalan istekleri bırakılır. Ekran açıkken liste veya alarm değişirse yeniden bakar. */
    fun open(month: CalendarMonth) {
        monthJob?.cancel()
        monthJob = scope.launch {
            combine(repository.myList, repository.alarms) { list, alarms -> CalendarRules.titles(list, playKeys(), alarms, emptyMap()).map { it.key }.toSet() }
                .distinctUntilChanged().collect { load(month) }
        }
    }

    fun close() {
        monthJob?.cancel()
        _loading.value = false
    }

    /**
     * Keşfet kartı: bu hafta bölümü olan dizilerin sezonu. Yayın gününde TMDB "sıradaki"yi ilerletmiş, "son"u ise henüz
     * yazmamış olabildiği için bugünün bölümü yalnızca sezon listesinden kesin bilinir.
     */
    fun loadToday() {
        val day = Days.parse(AlarmTime.today()) ?: return
        todayJob?.cancel()
        todayJob = scope.launch { loadEpisodes(currentTitles(), Days.format(day - 7), Days.format(day + 7)) }
    }

    /** Hesap değişti: önceki hesap için başlamış istekler bırakılır. */
    fun clear() {
        monthJob?.cancel()
        todayJob?.cancel()
        seasonTimes.clear()
        refreshTimes.clear()
        _loading.value = false
        _data.value = CalendarData()
    }

    private suspend fun load(month: CalendarMonth) {
        _loading.value = true
        try {
            val today = AlarmTime.today()
            coroutineScope {
                currentTitles().filter { CalendarRules.isStale(it, today) || needsBackdrop(it) }.map { async { refresh(it) } }.awaitAll()
            }
            loadEpisodes(currentTitles(), month.first, month.last)
        } finally {
            _loading.value = false
        }
    }

    private fun needsBackdrop(title: CalendarTitle) = title.backdropPath == null && repository.myList.value.findMedia(title.id, title.type) == null

    private suspend fun refresh(title: CalendarTitle) = gate.withPermit {
        if (isFresh(refreshTimes[title.key])) return@withPermit
        val item = repository.myList.value.findMedia(title.id, title.type)
            ?: MediaItem(id = title.id, title = title.title, posterPath = title.posterPath, backdropPath = null, year = "", overview = "", type = title.type)
        val fresh = repository.fetchMediaDetails(item, persist = false)
        // Alınamayınca kayıt olduğu gibi döner; sonraki açılışta yeniden denenir.
        if (fresh === item) return@withPermit
        refreshTimes[title.key] = System.currentTimeMillis()
        fresh.backdropPath?.let { _data.value = _data.value.copy(backdrops = _data.value.backdrops + (title.key to it)) }
    }

    private suspend fun loadEpisodes(titles: List<CalendarTitle>, from: String, to: String) = coroutineScope {
        titles.map { title -> async { CalendarRules.episodes(title, from, to) { season(title.key, it) } } }.awaitAll()
    }

    private suspend fun season(key: MediaKey, number: Int): List<Airing>? = gate.withPermit {
        _data.value.seasons[key]?.get(number)?.takeIf { isFresh(seasonTimes[key to number]) }?.let { return@withPermit it }
        val episodes = repository.getTvSeasonDetails(key.first, number)?.episodes
            ?.mapNotNull { episode -> episode.episodeNumber?.let { Airing(number, it, episode.airDate?.ifBlank { null }) } } ?: return@withPermit null
        seasonTimes[key to number] = System.currentTimeMillis()
        _data.value = _data.value.let { it.copy(seasons = it.seasons + (key to it.seasons[key].orEmpty() + (number to episodes))) }
        episodes
    }

    private fun isFresh(time: Long?) = time != null && System.currentTimeMillis() - time < KEEP_MS

    private companion object {
        const val KEEP_MS = 6 * 60 * 60 * 1000L
    }
}
