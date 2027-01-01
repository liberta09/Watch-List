package com.kaan.watchlist.data.repository

import android.content.SharedPreferences
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.GoalRecord
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.domain.model.GoalSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Yıllık film hedefi: users/{uid}/goals/{yıl} = { count, at }. Kaldırılan hedefte yalnızca `at` durur. */
class GoalStore(prefs: SharedPreferences) :
    SyncedStore<Int, GoalRecord>(prefs, "goals", object : TypeToken<Map<Int, GoalRecord>>() {}.type, AccountKeys::goals) {
    private val _goals = MutableStateFlow<Map<Int, Int>>(emptyMap())
    /** Yıl -> hedef. */
    val goals: StateFlow<Map<Int, Int>> = _goals.asStateFlow()

    fun set(year: Int, count: Int?) = change { GoalSync.set(it, year, count?.coerceIn(1, GoalRules.MAX), System.currentTimeMillis()) }

    override fun keyOf(name: String): Int? = name.toIntOrNull()
    override fun isPending(record: GoalRecord) = record.pending
    override fun receive(records: Map<Int, GoalRecord>, cloud: Map<Int, GoalRecord>) = GoalSync.receive(records, cloud)

    override fun parse(value: Any?): GoalRecord? {
        val fields = value as? Map<*, *> ?: return null
        val at = (fields["at"] as? Number)?.toLong() ?: return null
        return GoalRecord((fields["count"] as? Number)?.toInt()?.takeIf { it in 1..GoalRules.MAX }, at)
    }

    override fun write(record: GoalRecord, cloud: Any?): Any? =
        if (GoalSync.wins(record, parse(cloud))) listOfNotNull(record.count?.let { "count" to it }, "at" to record.at).toMap() else cloud

    override fun finish(records: Map<Int, GoalRecord>, key: Int, sent: GoalRecord, cloud: GoalRecord?): Map<Int, GoalRecord> {
        val settled = GoalSync.sent(records, key, sent)
        // Sunucudaki değer daha yeniyse cihazdaki de onunla değişir.
        return if (cloud != null && settled[key]?.pending == false) settled + (key to cloud) else settled
    }

    override fun show(records: Map<Int, GoalRecord>) {
        _goals.value = records.mapNotNull { (year, record) -> record.count?.let { year to it } }.toMap()
    }
}
