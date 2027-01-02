package com.kaan.watchlist.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseException
import com.google.firebase.database.FirebaseDatabase
import com.kaan.watchlist.domain.model.GroupList
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.TieRules
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    const val ATTEMPTS = 3
    private val db get() = FirebaseDatabase.getInstance()

    suspend fun read(path: String): FriendsRead {
        val task = withTimeoutOrNull(TIMEOUT_MS) { db.getReference(path).get().finished() } ?: return FriendsRead(null, FriendsError.NETWORK)
        if (task.isSuccessful) return FriendsRead(task.result.value)
        return FriendsRead(null, if (task.exception.isDenied()) FriendsError.DENIED else FriendsError.NETWORK)
    }

    /**
     * Hata yoksa null. [timeoutMs] null ise bağlantı gelene kadar beklenir. [cancel]: yanıtı gelmeyen yazma sıradan çıkarılır, kullanıcıya
     * "olmadı" dendikten sonra kendiliğinden gitmez.
     */
    suspend fun write(updates: Map<String, Any?>, timeoutMs: Long? = TIMEOUT_MS, cancel: Boolean = false): FriendsError? {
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
        if (timeoutMs == null) return send().error
        val result = withTimeoutOrNull(timeoutMs) { send() }
        if (result == null && cancel) {
            db.purgeOutstandingWrites()
            // Geri alınan yazmanın yerel izi kalkmadan dönülmez.
            kotlinx.coroutines.delay(300)
        }
        return (result ?: Result(FriendsError.NETWORK)).error
    }

    private class Result(val error: FriendsError?)

    /** [ties] ve [error] null ise birlikte seçme ve ortak liste düğümleri bu sunucuda henüz açık değildir; yapılacak bir şey yoktur. */
    class TieRead(val ties: TieRules.Ties?, val error: FriendsError? = null)

    /** Hesabın turlar dışındaki ortak izleri: üyelikler, gelen ve gönderilen davetler. */
    suspend fun ties(uid: String): TieRead = coroutineScope {
        val invites = read("listInvites/$uid")
        if (invites.error == FriendsError.DENIED) return@coroutineScope TieRead(null)
        val index = async { read("users/$uid/sharedLists") }
        val invited = async { read("users/$uid/friends/invited") }
        listOf(invites, index.await(), invited.await()).firstNotNullOfOrNull { it.error }?.let { return@coroutineScope TieRead(null, it) }
        val ids = index.await().map.keys.map { it.toString() }.filter(GroupListRules::isValidId)
        val reads = ids.map { id -> async { id to read("sharedLists/$id") } }.awaitAll()
        if (reads.any { it.second.error == FriendsError.NETWORK }) return@coroutineScope TieRead(null, FriendsError.NETWORK)
        val lists = reads.mapNotNull { (id, read) -> GroupListRules.parse(id, read.value) }
        TieRead(
            TieRules.Ties(
                lists, GroupListRules.invites(invites.value),
                invited.await().map.entries.associate { (id, people) -> id.toString() to (people as? Map<*, *>).orEmpty().keys.mapTo(mutableSetOf()) { it.toString() } },
                ids.toSet() - lists.mapTo(mutableSetOf()) { it.id }
            )
        )
    }

    /** Ortak listenin son hali; okunamıyorsa null. */
    suspend fun groupList(id: String): GroupList? = GroupListRules.parse(id, read("sharedLists/$id").value)

    /**
     * Hesabın arkadaşlar düğümlerindeki bütün izini tek yazmada siler. [keepBlocks]: yalnızca özellik kapatılıyorsa engellenenler ve
     * gizlenen yapımlar kalır, yeniden açıldığında kimse kendiliğinden görünür olmaz; sahibi olunan ortak listeler kendi listesine döner.
     * Özelliği hiç açmamış hesapta başka düğüme dokunulmaz.
     */
    suspend fun wipe(uid: String, keepBlocks: Boolean): FriendsError? {
        // Ortak listeye okunduktan sonra yapım eklendiyse yazmanın tamamı reddedilir; son haliyle yeniden denenir.
        repeat(ATTEMPTS - 1) {
            val error = wipeOnce(uid, keepBlocks)
            if (error != FriendsError.DENIED) return error
        }
        return wipeOnce(uid, keepBlocks)
    }

    private suspend fun wipeOnce(uid: String, keepBlocks: Boolean): FriendsError? {
        val own = read("users/$uid/friends")
        own.error?.let { return it }
        val index = read("users/$uid/sharedLists")
        index.error?.let { return it }
        if (own.value == null && index.value == null) return null
        val ties = ties(uid)
        ties.error?.let { return it }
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
        ties.ties?.let { updates += TieRules.all(uid, friends.map.keys.map { it.toString() }, it, keepLists = keepBlocks, time = System.currentTimeMillis()) }
        return write(TieRules.withoutNested(updates), cancel = true)
    }

    private suspend fun <T> Task<T>.finished(): Task<T> =
        suspendCancellableCoroutine { continuation -> addOnCompleteListener { if (continuation.isActive) continuation.resume(it) } }

    private fun Exception?.isDenied(): Boolean =
        this != null && ((this is DatabaseException && message?.contains("denied", ignoreCase = true) == true) || message.orEmpty().contains("Permission denied", ignoreCase = true))
}
