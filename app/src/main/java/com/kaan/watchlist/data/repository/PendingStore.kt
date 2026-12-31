package com.kaan.watchlist.data.repository

import android.content.SharedPreferences
import android.util.Log
import com.google.gson.Gson

/**
 * Hesap başına bekleyen değişiklikler. Uygulama kapansa da kaybolmaz; aynı anda birden çok [MediaRepository] (ekran
 * ve Trakt işi) olabildiği için süreç genelinde tektir. Çağıranlar yerel listeyle aynı kilidi tutar.
 */
object PendingStore {
    private val gson = Gson()
    private val queues = mutableMapOf<String, PendingQueue>()
    private val inFlight = mutableMapOf<Pair<String, SyncNode>, Long>()

    private fun key(uid: String) = AccountKeys.pendingSync(uid)

    @Synchronized
    fun queue(prefs: SharedPreferences, uid: String): PendingQueue = queues.getOrPut(uid) {
        val json = prefs.getString(key(uid), null) ?: return@getOrPut PendingQueue()
        try {
            gson.fromJson(json, PendingQueue::class.java) ?: PendingQueue()
        } catch (e: Exception) {
            // Okunamayan kuyruk sessizce silinmez; yanında saklanır.
            Log.e("FirebaseSync", "Bekleyen değişiklikler okunamadı", e)
            prefs.edit().putString("${key(uid)}_unreadable", json).apply()
            PendingQueue()
        }
    }

    /** Değişiklikleri kuyruğa koyar; [editor] ile yerel liste aynı anda kaydedilir. */
    @Synchronized
    fun add(prefs: SharedPreferences, editor: SharedPreferences.Editor, uid: String, changes: List<PendingChange>) {
        if (changes.isEmpty()) return
        val queue = PendingSync.enqueue(queue(prefs, uid), changes) { node -> inFlight[uid to node] ?: 0L }
        queues[uid] = queue
        editor.putString(key(uid), gson.toJson(queue))
    }

    /** Başka cihazın çoktan yaptığı ilk alarm kurulumunu kuyruktan çıkarır. */
    @Synchronized
    fun dropSeeds(prefs: SharedPreferences, uid: String) {
        val queue = queue(prefs, uid)
        if (queue.changes.none { it.seed }) return
        val kept = queue.copy(changes = queue.changes.filterNot { it.seed })
        queues[uid] = kept
        prefs.edit().putString(key(uid), gson.toJson(kept)).apply()
    }

    /** Buluta yazılacak değişiklikler; yoksa veya bu bölüm için yazma sürüyorsa null. */
    @Synchronized
    fun begin(prefs: SharedPreferences, uid: String, node: SyncNode): List<PendingChange>? {
        if (uid to node in inFlight) return null
        val changes = queue(prefs, uid).of(node).ifEmpty { return null }
        inFlight[uid to node] = changes.maxOf { it.seq }
        return changes
    }

    /** Silinen hesabın kuyruğunu bellekten düşürür; kayıtlı anahtarını çağıran siler. */
    @Synchronized
    fun forget(uid: String) {
        queues.remove(uid)
        inFlight.keys.removeAll { it.first == uid }
    }

    /** Yazma bitti. Değişiklikler ancak [committed] ise kuyruktan düşer. */
    @Synchronized
    fun finish(prefs: SharedPreferences, uid: String, node: SyncNode, committed: Boolean) {
        val upTo = inFlight.remove(uid to node) ?: return
        if (!committed) return
        val queue = PendingSync.confirm(queue(prefs, uid), node, upTo)
        queues[uid] = queue
        prefs.edit().putString(key(uid), gson.toJson(queue)).apply()
    }
}
