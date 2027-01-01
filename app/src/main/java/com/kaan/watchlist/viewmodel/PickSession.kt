package com.kaan.watchlist.viewmodel

import android.content.Context
import com.kaan.watchlist.data.api.TvSeasonResponseDto
import com.kaan.watchlist.data.repository.MediaRepository
import com.kaan.watchlist.domain.model.EpisodeInfo
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.NextEpisode
import com.kaan.watchlist.domain.model.NextEpisodeRules
import com.kaan.watchlist.domain.model.PickChoices
import com.kaan.watchlist.domain.model.PickData
import com.kaan.watchlist.domain.model.PickPlatform
import com.kaan.watchlist.domain.model.PickResult
import com.kaan.watchlist.domain.model.Picker
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.util.AlarmTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class PickState {
    object Idle : PickState()
    object Loading : PickState()

    /** [platform]: Türkiye'de üyelikle izlenebildiği platform; bilinmiyorsa null. [next]: dizide sıradaki bölüm. */
    data class Found(val item: MediaItem, val minutes: Int?, val choices: PickChoices, val platform: PickPlatform?, val next: NextEpisode?) : PickState()
    data class None(val result: PickResult, val choices: PickChoices) : PickState()
}

/** "Ne izlesem?" oturumu: seçimler cihazda hatırlanır, gösterilenler ve platform bilgileri uygulama açıkken bellekte durur. */
class PickSession(
    private val repository: MediaRepository,
    private val scope: CoroutineScope,
    private val seasonDetails: suspend (Int, Int) -> TvSeasonResponseDto?
) {
    private val prefs = repository.context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val _choices = MutableStateFlow(PickChoices.decode(prefs.getString(KEY_CHOICES, null)))
    val choices: StateFlow<PickChoices> = _choices.asStateFlow()
    private val _state = MutableStateFlow<PickState>(PickState.Idle)
    val state: StateFlow<PickState> = _state.asStateFlow()

    private val seen = mutableSetOf<MediaKey>()
    private val providers = mutableMapOf<MediaKey, Set<Int>>()
    private val nextEpisodes = mutableMapOf<MediaKey, NextEpisode>()
    private var picker: Picker? = null
    private var used = PickChoices()
    private var job: Job? = null

    fun choose(choices: PickChoices) {
        _choices.value = choices
        prefs.edit().putString(KEY_CHOICES, choices.encode()).apply()
    }

    fun start(playInstalled: Boolean) {
        used = _choices.value.withPlay(playInstalled)
        picker = Picker(used, source, AlarmTime.today(), seen)
        next()
    }

    /** "Başka" ve yeniden deneme. */
    fun next() {
        val current = picker ?: return
        job?.cancel()
        _state.value = PickState.Loading
        job = scope.launch {
            val list = repository.myList.value
            val found = when (val result = current.next(list, list + repository.favorites.value)) {
                is PickResult.Found -> result
                else -> {
                    _state.value = PickState.None(result, used)
                    return@launch
                }
            }
            val key = found.item.mediaKey
            seen += key
            val state = PickState.Found(found.item, found.minutes, used, platformOf(key), nextEpisodes[key])
            _state.value = state
            // Platform seçilmediyse bilgisi öneri gösterildikten sonra gelir; beklenmez.
            if (providers[key] == null && source.providers(key) != null) _state.value = state.copy(platform = platformOf(key))
        }
    }

    fun restart(playInstalled: Boolean) {
        seen.clear()
        start(playInstalled)
    }

    /** Ekrandan çıkıldı; süren istekler bırakılır. */
    fun stop() {
        job?.cancel()
    }

    /** Hesap veya dil değişti. */
    fun clear() {
        job?.cancel()
        picker = null
        seen.clear()
        nextEpisodes.clear()
        _state.value = PickState.Idle
    }

    private fun platformOf(key: MediaKey): PickPlatform? {
        val ids = providers[key] ?: return null
        val order = if (used.providerIds.isEmpty()) PickPlatform.entries else used.platforms.sorted()
        return order.firstOrNull { it.tmdbId != null && it.tmdbId in ids }
    }

    private val source = object : PickData {
        override suspend fun details(item: MediaItem): MediaItem? = repository.fetchMediaDetails(item, persist = false).takeIf { it !== item }

        override suspend fun episodeMinutes(item: MediaItem): Int? {
            val season = NextEpisodeRules.lastWatched(item.watchedEpisodes)?.first ?: 1
            val lengths = (seasonDetails(item.id, season) ?: return null).episodes.orEmpty().mapNotNull { it.runtime?.takeIf { minutes -> minutes > 0 } }
            return if (lengths.isEmpty()) 0 else Math.round(lengths.average()).toInt()
        }

        override suspend fun hasNextEpisode(item: MediaItem): Boolean? {
            var failed = false
            val next = NextEpisodeRules.find(item.watchedEpisodes, item.totalSeasons, AlarmTime.today()) { season ->
                val details = seasonDetails(item.id, season)
                if (details == null) failed = true
                details?.episodes?.mapNotNull { episode -> episode.episodeNumber?.let { EpisodeInfo(it, episode.name, episode.airDate) } }
            }
            if (next == null) return if (failed) null else false
            nextEpisodes[item.mediaKey] = next
            return true
        }

        override suspend fun providers(key: MediaKey): Set<Int>? =
            providers[key] ?: repository.getFlatrateProviders(key.first, key.second)?.also { providers[key] = it }

        override suspend fun discover(type: MediaType, choices: PickChoices, page: Int) = repository.discover(type, choices, page)
    }

    private companion object {
        const val KEY_CHOICES = "pick_choices"
    }
}
