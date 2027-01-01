package com.kaan.watchlist.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseException
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class FriendsError { NETWORK, DENIED }

/** Okunan değer; kayıt yoksa [value] null. Okunamadıysa [error] dolu. */
class FriendsRead(val value: Any?, val error: FriendsError? = null) {
    val ok: Boolean get() = error == null
    val map: Map<*, *> get() = value as? Map<*, *> ?: emptyMap<Any, Any>()
}

/** Arkadaşlar düğümlerinin okunup yazıldığı yer. Yazmalar kökten, tek seferde yapılır: ya hepsi olur ya hiçbiri. */
object FriendsRemote {
    private const val TIMEOUT_MS = 15_000L
    private val db get() = FirebaseDatabase.getInstance()

    suspend fun read(path: String): FriendsRead {
        val task = withTimeoutOrNull(TIMEOUT_MS) { db.getReference(path).get().finished() } ?: return FriendsRead(null, FriendsError.NETWORK)
        if (task.isSuccessful) return FriendsRead(task.result.value)
        return FriendsRead(null, if (task.exception.isDenied()) FriendsError.DENIED else FriendsError.NETWORK)
    }

    /** Hata yoksa null. [timeoutMs] null ise bağlantı gelene kadar beklenir. */
    suspend fun write(updates: Map<String, Any?>, timeoutMs: Long? = TIMEOUT_MS): FriendsError? {
        if (updates.isEmpty()) return null
        suspend fun send(): Result = suspendCancellableCoroutine { continuation ->
            db.reference.updateChildren(updates) { error, _ ->
                if (continuation.isActive) continuation.resume(
                    Result(
                        when (error?.code) {
                            null -> null
                            DatabaseError.PERMISSION_DENIED -> FriendsError.DENIED
                            else -> FriendsError.NETWORK
                        }
                    )
                )
            }
        }
        return (if (timeoutMs == null) send() else withTimeoutOrNull(timeoutMs) { send() } ?: Result(FriendsError.NETWORK)).error
    }

    private class Result(val error: FriendsError?)

    /**
     * Hesabın arkadaşlar düğümlerindeki bütün izini tek yazmada siler. [keepBlocks]: yalnızca özellik kapatılıyorsa engellenenler ve
     * gizlenen yapımlar kalır, yeniden açıldığında kimse kendiliğinden görünür olmaz. Özelliği hiç açmamış hesapta başka düğüme dokunulmaz.
     */
    suspend fun wipe(uid: String, keepBlocks: Boolean): FriendsError? {
        val own = read("users/$uid/friends")
        own.error?.let { return it }
        if (own.value == null) return null
        val profile = read("profiles/$uid")
        val friends = read("friends/$uid")
        val requests = read("requests/$uid")
        listOf(profile, friends, requests).firstNotNullOfOrNull { it.error }?.let { return it }
        val updates = HashMap<String, Any?>()
        (profile.map["username"] as? String)?.let { updates["usernames/$it"] = null }
        updates["profiles/$uid"] = null
        updates["social/$uid"] = null
        updates["likes/$uid"] = null
        for (friend in friends.map.keys) {
            updates["friends/$uid/$friend"] = null
            updates["friends/$friend/$uid"] = null
        }
        for (from in requests.map.keys) updates["requests/$uid/$from"] = null
        for (to in (own.map["sent"] as? Map<*, *>).orEmpty().keys) updates["requests/$to/$uid"] = null
        for ((owner, ids) in (own.map["likes"] as? Map<*, *>).orEmpty()) {
            for (id in (ids as? Map<*, *>).orEmpty().keys) updates["likes/$owner/$id/$uid"] = null
        }
        if (keepBlocks) {
            for (node in own.map.keys) if (node != "blocks" && node != "hidden") updates["users/$uid/friends/$node"] = null
        } else {
            for (target in (own.map["reported"] as? Map<*, *>).orEmpty().keys) updates["reports/$target/$uid"] = null
            updates["blocks/$uid"] = null
            updates["users/$uid/friends"] = null
        }
        return write(updates)
    }

    private suspend fun <T> Task<T>.finished(): Task<T> =
        suspendCancellableCoroutine { continuation -> addOnCompleteListener { if (continuation.isActive) continuation.resume(it) } }

    private fun Exception?.isDenied(): Boolean =
        this != null && ((this is DatabaseException && message?.contains("denied", ignoreCase = true) == true) || message.orEmpty().contains("Permission denied", ignoreCase = true))
}
