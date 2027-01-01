package com.kaan.watchlist.util

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.data.repository.AccountKeys
import com.kaan.watchlist.domain.model.KnownTitles

/** Alarm kurulan oyuncuların bilinen yapımları; hesap başına, yalnızca bu cihazda. Ekran ve günlük iş aynı anda yazabilir. */
object KnownTitlesStore {
    private val type = object : TypeToken<Map<Int, KnownTitles>>() {}.type

    @Synchronized
    fun read(prefs: SharedPreferences, owner: String): Map<Int, KnownTitles> = try {
        Gson().fromJson(prefs.getString(AccountKeys.knownTitles(owner), null), type) ?: emptyMap()
    } catch (e: Exception) {
        Log.e("Alarm", "Bilinen yapımlar okunamadı", e)
        emptyMap()
    }

    /** Hemen diske yazılır: bildirim gösterilip kayıt kaybolursa aynı bildirim ikinci kez gelir. */
    @SuppressLint("ApplySharedPref")
    @Synchronized
    fun update(prefs: SharedPreferences, owner: String, edit: (Map<Int, KnownTitles>) -> Map<Int, KnownTitles>) {
        val before = read(prefs, owner)
        val after = edit(before)
        if (after != before) prefs.edit().putString(AccountKeys.knownTitles(owner), Gson().toJson(after)).commit()
    }
}
