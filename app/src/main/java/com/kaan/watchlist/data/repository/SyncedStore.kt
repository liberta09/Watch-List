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
import java.lang.reflect.Type

/**
 * users/{uid}/[node] altındaki kayıtların cihazdaki, hesaba özel kopyası. Kaldırılan kayıttan geriye zaman damgası kalır, böylece
 * internetsiz kalmış başka cihazdaki eski kayıt geri gelmez. Değişiklik sunucu kabul edene kadar cihazda bekler.
 */
abstract class SyncedStore<K : Any, V : Any>(
    private val prefs: SharedPreferences,
    private val node: String,
    private val type: Type,
    private val localKey: (String) -> String
) {
    private val gson = Gson()
    private val db get() = FirebaseDatabase.getInstance()
    private var owner: String? = null
    protected val openedFor: String? get() = owner
    private var listener: Pair<String, ValueEventListener>? = null
    /** Sonucu belli olmayan büyük bir yazma sürerken gelen son hal; yazma reddedilirse cihaza hiç kaydedilmemiş olur. */
    private var held: DataSnapshot? = null
    private var isHeld = false

    protected abstract fun keyOf(name: String): K?

    /** Buluttaki kayıt; okunamıyorsa null. */
    protected abstract fun parse(value: Any?): V?
    protected abstract fun isPending(record: V): Boolean
    protected abstract fun receive(records: Map<K, V>, cloud: Map<K, V>): Map<K, V>

    /** Buluta yazılacak değer; buluttaki daha yeniyse olduğu gibi döner. */
    protected abstract fun write(record: V, cloud: Any?): Any?

    /** [sent] gönderildi, bulutta artık [cloud] var. */
    protected abstract fun finish(records: Map<K, V>, key: K, sent: V, cloud: V?): Map<K, V>
    protected abstract fun show(records: Map<K, V>)

    /** Veri sahibi değişince çağrılır; önceki sahibin kayıtları aynı anda kalkar. */
    fun open(newOwner: String) = synchronized(LOCK) {
        owner = newOwner
        show(read(newOwner))
    }

    protected fun change(edit: (Map<K, V>) -> Map<K, V>) {
        val current = synchronized(LOCK) {
            val current = owner ?: return
            val before = read(current)
            val after = edit(before)
            if (after == before) return
            save(current, after)
            current
        }
        if (listener?.first == current) flush(current)
    }

    fun attach(uid: String) {
        detach()
        val created = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = synchronized(LOCK) {
                if (isHeld) held = snapshot else apply(uid, snapshot)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("FirebaseSync", "READ ERROR $node: ${error.message}")
            }
        }
        listener = uid to created
        ref(uid).addValueEventListener(created)
    }

    private fun apply(uid: String, snapshot: DataSnapshot) {
        if (owner == uid && !DeletionGuard.isBlocked(prefs, uid)) save(uid, receive(read(uid), cloud(snapshot)))
    }

    fun hold() = synchronized(LOCK) { isHeld = true }

    fun release() = synchronized(LOCK) {
        isHeld = false
        val uid = listener?.first
        held?.let { if (uid != null) apply(uid, it) }
        held = null
    }

    fun detach() {
        held = null
        listener?.let { (uid, old) -> ref(uid).removeEventListener(old) }
        listener = null
    }

    /** Bekleyen kayıtları gönderir; buluttaki daha yeniyse ona dokunmaz. Gönderilemeyen, bağlantı gelince yeniden denenir. */
    fun flush(uid: String) {
        if (DeletionGuard.isBlocked(prefs, uid)) return
        val waiting = synchronized(LOCK) { read(uid) }.filterValues { isPending(it) }
        for ((key, record) in waiting) {
            ref(uid).child(key.toString()).runTransaction(object : Transaction.Handler {
                override fun doTransaction(currentData: MutableData): Transaction.Result {
                    if (DeletionGuard.isBlocked(prefs, uid)) return Transaction.abort()
                    val cloud = currentData.value
                    val written = write(record, cloud)
                    if (written != cloud) currentData.value = written
                    return Transaction.success(currentData)
                }

                override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {
                    if (error != null || !committed) {
                        Log.e("FirebaseSync", "WRITE FAILURE: $node: ${error?.message}")
                        return
                    }
                    synchronized(LOCK) {
                        if (prefs.contains(localKey(uid))) save(uid, finish(read(uid), key, record, parse(currentData?.value)))
                    }
                }
            }, false)
        }
    }

    private fun ref(uid: String) = db.getReference("users/$uid/$node")

    private fun cloud(snapshot: DataSnapshot): Map<K, V> = snapshot.children.mapNotNull { child ->
        val key = keyOf(child.key ?: return@mapNotNull null) ?: return@mapNotNull null
        parse(child.value)?.let { key to it }
    }.toMap()

    protected fun read(owner: String): Map<K, V> = read(prefs, localKey(owner), type)

    private fun save(target: String, records: Map<K, V>) {
        prefs.edit().putString(localKey(target), gson.toJson(records)).apply()
        if (target == owner) show(records)
    }

    companion object {
        /** Arka plan işi de ayrı bir örnek açtığı için kilit ortaktır. */
        private val LOCK = Any()

        internal fun <K, V> read(prefs: SharedPreferences, key: String, type: Type): Map<K, V> = try {
            Gson().fromJson<Map<K, V>>(prefs.getString(key, null), type).orEmpty()
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
