package com.kaan.watchlist.data.repository

import android.content.SharedPreferences
import android.util.Log
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.GoalRecord
import com.kaan.watchlist.domain.model.GoalRules
import com.kaan.watchlist.domain.model.GoalSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Yıllık film hedefi: users/{uid}/goals/{yıl} = { count, at }. Kaldırılan hedefte yalnızca `at` durur, böylece internetsiz
 * kalmış başka cihazdaki eski hedef geri gelmez. Cihazda hesaba özel kopyası vardır; değişiklik sunucu kabul edene kadar bekler.
 */
class GoalStore(private val prefs: SharedPreferences) {
    private val gson = Gson()
    private val db get() = FirebaseDatabase.getInstance()
    private var owner: String? = null
    private var listener: Pair<String, ValueEventListener>? = null

    private val _goals = MutableStateFlow<Map<Int, Int>>(emptyMap())
    /** Yıl -> hedef. */
    val goals: StateFlow<Map<Int, Int>> = _goals.asStateFlow()

    /** Veri sahibi değişince çağrılır; önceki sahibin hedefi aynı anda kalkar. */
    fun open(newOwner: String) = synchronized(LOCK) {
        owner = newOwner
        show(read(newOwner))
    }

    fun set(year: Int, count: Int?) {
        val current = synchronized(LOCK) {
            val current = owner ?: return
            save(current, GoalSync.set(read(current), year, count?.coerceIn(1, GoalRules.MAX), System.currentTimeMillis()))
            current
        }
        if (listener?.first == current) flush(current)
    }

    fun attach(uid: String) {
        detach()
        val created = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = synchronized(LOCK) {
                if (owner == uid && !DeletionGuard.isBlocked(prefs, uid)) save(uid, GoalSync.receive(read(uid), cloud(snapshot)))
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("FirebaseSync", "READ ERROR goals: ${error.message}")
            }
        }
        listener = uid to created
        ref(uid).addValueEventListener(created)
    }

    fun detach() {
        listener?.let { (uid, old) -> ref(uid).removeEventListener(old) }
        listener = null
    }

    /** Bekleyen hedefleri gönderir; buluttaki daha yeniyse ona dokunmaz. Gönderilemeyen, bağlantı gelince yeniden denenir. */
    fun flush(uid: String) {
        if (DeletionGuard.isBlocked(prefs, uid)) return
        val waiting = synchronized(LOCK) { read(uid) }.filterValues { it.pending }
        for ((year, record) in waiting) {
            ref(uid).child(year.toString()).runTransaction(object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    if (DeletionGuard.isBlocked(prefs, uid)) return Transaction.abort()
                    if (GoalSync.wins(record, recordOf(currentData.value))) currentData.value = listOfNotNull(record.count?.let { "count" to it }, "at" to record.at).toMap()
                    return Transaction.success(currentData)
                }

                override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {
                    if (error != null || !committed) {
                        Log.e("FirebaseSync", "WRITE FAILURE: goals: ${error?.message}")
                        return
                    }
                    synchronized(LOCK) {
                        if (!prefs.contains(AccountKeys.goals(uid))) return
                        val sent = GoalSync.sent(read(uid), year, record)
                        // Sunucudaki değer daha yeniyse cihazdaki de onunla değişir.
                        val cloud = recordOf(currentData?.value)
                        save(uid, if (cloud != null && sent[year]?.pending == false) sent + (year to cloud) else sent)
                    }
                }
            }, false)
        }
    }

    private fun ref(uid: String) = db.getReference("users/$uid/goals")

    private fun cloud(snapshot: DataSnapshot): Map<Int, GoalRecord> = snapshot.children.mapNotNull { child ->
        val year = child.key?.toIntOrNull() ?: return@mapNotNull null
        recordOf(child.value)?.let { year to it }
    }.toMap()

    private fun recordOf(value: Any?): GoalRecord? {
        val fields = value as? Map<*, *> ?: return null
        val at = (fields["at"] as? Number)?.toLong() ?: return null
        return GoalRecord((fields["count"] as? Number)?.toInt()?.takeIf { it in 1..GoalRules.MAX }, at)
    }

    private fun read(owner: String): Map<Int, GoalRecord> = try {
        gson.fromJson<Map<Int, GoalRecord>>(prefs.getString(AccountKeys.goals(owner), null), object : TypeToken<Map<Int, GoalRecord>>() {}.type).orEmpty()
    } catch (e: Exception) {
        emptyMap()
    }

    private fun save(target: String, records: Map<Int, GoalRecord>) {
        prefs.edit().putString(AccountKeys.goals(target), gson.toJson(records)).apply()
        if (target == owner) show(records)
    }

    private fun show(records: Map<Int, GoalRecord>) {
        _goals.value = records.mapNotNull { (year, record) -> record.count?.let { year to it } }.toMap()
    }

    private companion object {
        /** Arka plan işi de ayrı bir örnek açtığı için kilit ortaktır. */
        val LOCK = Any()
    }
}
