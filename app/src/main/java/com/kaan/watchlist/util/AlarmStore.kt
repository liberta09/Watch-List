package com.kaan.watchlist.util

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.data.repository.AccountKeys
import com.kaan.watchlist.domain.model.AlarmMemory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Alarmların bu cihazdaki geçmişi, hesap başına. Ekran ve günlük iş aynı anda yazabildiği için süreç genelinde tektir. */
object AlarmStore {
    private val gson = Gson()
    private val type = object : TypeToken<Map<String, AlarmMemory>>() {}.type

    private val _changes = MutableStateFlow(0)
    /** Kayıt her değiştiğinde artar. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    @Synchronized
    fun read(prefs: SharedPreferences, owner: String): Map<String, AlarmMemory> = try {
        gson.fromJson(prefs.getString(AccountKeys.alarmMemory(owner), null), type) ?: emptyMap()
    } catch (e: Exception) {
        Log.e("Alarm", "Alarm geçmişi okunamadı", e)
        emptyMap()
    }

    /** Hemen diske yazılır: bildirim gösterilip kayıt kaybolursa aynı bildirim ikinci kez gelir. */
    @SuppressLint("ApplySharedPref")
    @Synchronized
    fun update(prefs: SharedPreferences, owner: String, edit: (Map<String, AlarmMemory>) -> Map<String, AlarmMemory>) {
        val before = read(prefs, owner)
        val after = edit(before)
        if (after == before) return
        prefs.edit().putString(AccountKeys.alarmMemory(owner), gson.toJson(after)).commit()
        _changes.value++
    }
}
