package com.kaan.watchlist.viewmodel

import android.util.Log
import com.kaan.watchlist.data.repository.MediaRepository
import com.kaan.watchlist.domain.model.PersonInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

sealed class PersonState {
    object Loading : PersonState()
    object Offline : PersonState()
    object Failed : PersonState()
    object NotFound : PersonState()
    data class Ready(val person: PersonInfo) : PersonState()
}

/** Açılan oyuncu sayfaları; uygulama açıkken bellekte durur, geri dönünce yeniden istenmez. */
class PersonBoard(private val repository: MediaRepository, private val scope: CoroutineScope) {
    private val _states = MutableStateFlow<Map<Int, PersonState>>(emptyMap())
    val states: StateFlow<Map<Int, PersonState>> = _states.asStateFlow()
    private var version = 0

    fun load(personId: Int) {
        val state = _states.value[personId]
        if (state is PersonState.Ready || state == PersonState.Loading) return
        _states.value = _states.value + (personId to PersonState.Loading)
        val started = version
        scope.launch {
            val result = try {
                repository.fetchPerson(personId)?.let { PersonState.Ready(it) } ?: PersonState.NotFound
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                PersonState.Offline
            } catch (e: Exception) {
                Log.e("MediaRepository", "Oyuncu alınamadı: $personId", e)
                PersonState.Failed
            }
            if (started == version) _states.value = _states.value + (personId to result)
        }
    }

    /** Dil değişti: rol ve yapım adları yeniden alınır. */
    fun clear() {
        version++
        _states.value = emptyMap()
    }
}
