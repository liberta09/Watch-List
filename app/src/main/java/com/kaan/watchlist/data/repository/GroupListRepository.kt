package com.kaan.watchlist.data.repository

import android.content.Context
import android.util.Log
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.friends.Person
import com.kaan.watchlist.domain.friends.SocialKeys
import com.kaan.watchlist.domain.model.GroupList
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.ListInvite
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Ortak listeye neden dokunulamadığı. */
enum class GroupListBlock { OFFLINE, UNAVAILABLE }

/**
 * Ortak listeler ve davetleri. Liste sunucudadır ve canlı dinlenir; cihazda yalnızca son görülen hali durur, internetsizken değiştirilemez.
 * Üyesi olunan listeler users/{uid}/sharedLists altında yazar.
 */
class GroupListRepository(context: Context, private val media: MediaRepository, private val friends: FriendsRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val db get() = FirebaseDatabase.getInstance()

    private val _lists = MutableStateFlow<List<GroupList>>(emptyList())
    val lists: StateFlow<List<GroupList>> = _lists.asStateFlow()
    private val _invites = MutableStateFlow<List<ListInvite>>(emptyList())
    val invites: StateFlow<List<ListInvite>> = _invites.asStateFlow()
    private val _block = MutableStateFlow<GroupListBlock?>(null)
    val block: StateFlow<GroupListBlock?> = _block.asStateFlow()

    private var uid: String? = null
    private val shown = mutableMapOf<String, GroupList>()
    /** Kullanıcının kaydındaki listeler; henüz okunmadıysa null. */
    private var index: Set<String>? = null
    private val listeners = mutableMapOf<String, ValueEventListener>()
    private val changing = Mutex()
    /** Sonucu belli olmayan yazma sürerken dinleyicilerden gelen ara hal gösterilmez ve ona göre bir şey silinmez. */
    private var held = 0
    private val swept = mutableSetOf<String>()
    /** Davet kayıtları bu oturumda ayıklanmış listeler; üyeler değişince yeniden bakılır. */
    private val invitesChecked = mutableSetOf<String>()
    private var unavailable = false
    private var isCut = false

    init {
        // Eski oturumdan kalan kopya, uygulama çıkıştan hemen sonra kapandıysa da durmaz.
        val current = AuthRepository.currentUid
        prefs.all.keys.filter { it.startsWith(AccountKeys.SHARED_LISTS) && it != current?.let(AccountKeys::sharedLists) }.let { old ->
            if (old.isNotEmpty()) prefs.edit().apply { old.forEach(::remove) }.apply()
        }
        media.countSharedLists { shown.size }
        friends.aroundLists = { action -> quietly(action) }
        scope.launch { media.activeAccount.collect { attach(it) } }
        scope.launch {
            friends.online.collectLatest { online ->
                // Kısa kopmalarda sayfa "internet yok" demesin.
                if (!online) delay(OFFLINE_MS)
                isCut = !online
                showBlock()
                if (online) retryListening()
            }
        }
        scope.launch {
            combine(friends.account.map { it.status }.distinctUntilChanged(), media.activeAccount) { status, account -> account.takeIf { status == FriendsStatus.ON } }
                .distinctUntilChanged().collect { account -> if (account != null) listenInvites(account) else stopInvites() }
        }
        // Eski sürümle arkadaşlıktan çıkarılan kişi listede kalmış olabilir.
        scope.launch { friends.data.map { it.loaded to it.people.map(Person::uid).toSet() }.distinctUntilChanged().collect { (loaded, people) -> if (loaded) dropStrangers(people) } }
    }

    fun close() {
        detach()
        scope.cancel()
    }

    // --- Oturum ---

    private fun attach(newUid: String?) {
        if (newUid == uid) return
        val previous = uid
        detach()
        if (previous != null) prefs.edit().remove(AccountKeys.sharedLists(previous)).remove(AccountKeys.roundMatches(previous)).apply()
        uid = newUid ?: return
        shown += readCache(newUid)
        publish(save = false)
        listen("users/$newUid/sharedLists", onDenied = { }) { snapshot ->
            index = snapshot.children.mapNotNull { it.key }.filterTo(mutableSetOf(), GroupListRules::isValidId)
            settle()
        }
    }

    private fun detach() {
        listeners.forEach { (path, listener) -> db.getReference(path).removeEventListener(listener) }
        listeners.clear()
        uid = null
        index = null
        shown.clear()
        swept.clear()
        invitesChecked.clear()
        unavailable = false
        _lists.value = emptyList()
        _invites.value = emptyList()
        showBlock()
    }

    private fun readCache(current: String): Map<String, GroupList> = try {
        gson.fromJson<Map<String, GroupList>>(prefs.getString(AccountKeys.sharedLists(current), null), object : TypeToken<Map<String, GroupList>>() {}.type).orEmpty()
    } catch (e: Exception) {
        emptyMap()
    }

    private fun publish(save: Boolean = true) {
        val current = uid ?: return
        _lists.value = shown.values.toList()
        if (save) prefs.edit().apply { if (shown.isEmpty()) remove(AccountKeys.sharedLists(current)) else putString(AccountKeys.sharedLists(current), gson.toJson(shown)) }.apply()
    }

    private fun showBlock() {
        _block.value = if (isCut) GroupListBlock.OFFLINE else if (unavailable) GroupListBlock.UNAVAILABLE else null
    }

    private fun listen(path: String, onDenied: () -> Unit, onData: (DataSnapshot) -> Unit) {
        if (path in listeners) return
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = onData(snapshot)
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Dinleme kapandı: ${error.message}")
                listeners.remove(path)
                onDenied()
            }
        }
        listeners[path] = listener
        db.getReference(path).addValueEventListener(listener)
    }

    private fun unlisten(path: String) {
        listeners.remove(path)?.let { db.getReference(path).removeEventListener(it) }
    }

    /** Dinlenen listeleri kullanıcının kaydıyla aynı yapar. */
    private fun settle() {
        val current = uid ?: return
        val ids = index ?: return
        if (held > 0) return
        for (path in listeners.keys.filter { it.startsWith(LISTS) && it.removePrefix(LISTS) !in ids }) unlisten(path)
        if (shown.keys.retainAll(ids)) publish()
        for (id in ids) listen(LISTS + id, onDenied = { check(current, id) }) { snapshot ->
            if (held > 0) return@listen
            receive(current, id, GroupListRules.parse(id, snapshot.value))
        }
        moveLeftovers(current)
    }

    private fun receive(current: String, id: String, list: GroupList?) {
        if (list == null || current !in list.members) return check(current, id)
        if (unavailable) {
            unavailable = false
            showBlock()
        }
        if (shown[id] != list) {
            shown[id] = list
            publish()
        }
        // Katılan veya hesabını silen kişinin numarası, sahibinin davet kayıtlarında da kalmaz.
        if (list.owner == current && invitesChecked.add("$id|${list.members.keys.sorted()}")) scope.launch { pendingInvites(id) }
        val sweep = GroupListRules.sweep(list)
        if (sweep.isNotEmpty() && swept.add("$id|${list.rev}")) scope.launch { FriendsRemote.write(sweep) }
    }

    /** Liste artık okunamıyor: silinmiş, kullanıcı çıkarılmış, sahibiyle arkadaşlık bitmiş veya düğümler henüz açık değil. */
    private fun check(current: String, id: String) {
        scope.launch {
            if (held > 0) return@launch
            val member = FriendsRemote.read("$LISTS$id/members/$current")
            if (uid != current || held > 0 || member.error == FriendsError.NETWORK) return@launch
            if (member.error == FriendsError.DENIED) {
                unavailable = true
                return@launch showBlock()
            }
            val updates = mutableMapOf<String, Any?>("users/$current/sharedLists/$id" to null)
            if (member.value != null) {
                // Üye duruyor ama okuyamıyor: sahibiyle arkadaş değil. Kısa süreli bir hata olmasın diye bir kez daha bakılır.
                if (FriendsRemote.groupList(id) != null) return@launch settle()
                updates += shown[id]?.let { GroupListRules.leave(it, current) } ?: mapOf("$LISTS$id/members/$current" to null)
            }
            if (uid == current && held == 0) FriendsRemote.write(updates)
        }
    }

    private fun retryListening() {
        if (uid != null) settle()
    }

    private fun listenInvites(current: String) = listen("listInvites/$current", onDenied = { _invites.value = emptyList() }) { _invites.value = GroupListRules.invites(it.value) }

    private fun stopInvites() {
        listeners.keys.filter { it.startsWith("listInvites/") }.forEach(::unlisten)
        _invites.value = emptyList()
    }

    /** Başka cihazda ortak yapılan listeye bu cihazda eklenmiş, gönderilmemiş yapımlar. */
    private fun moveLeftovers(current: String) {
        val kept = OwnListStore.leftovers(prefs, current)
        if (kept.isEmpty() || !friends.online.value) return
        scope.launch {
            for ((id, items) in kept) {
                if (uid != current) return@launch
                val titles = items.mapNotNull { (key, item) -> SocialKeys.parse(key)?.let { (number, type) -> OwnListItem(number, type, item.title ?: return@mapNotNull null, item.poster, item.at) } }
                val done = id !in index.orEmpty() || addItems(id, titles.sortedBy { it.at }).let { it == ActionResult.OK || it == ActionResult.LIMIT }
                if (done && uid == current) OwnListStore.saveLeftovers(prefs, current, OwnListStore.leftovers(prefs, current) - id)
            }
        }
    }

    private suspend fun dropStrangers(people: Set<String>) {
        val current = uid ?: return
        for (list in _lists.value.filter { it.owner == current }) for (member in list.members.keys - people - current) {
            // Arkadaş listesi eski olabilir; kaydın kendisine bakılır.
            val read = FriendsRemote.read("friends/$current/$member")
            if (uid == current && read.ok && read.value == null) FriendsRemote.write(GroupListRules.leave(list, member))
        }
    }

    // --- Değişiklikler ---

    private fun newRev(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    /** Yazmanın sonucu belli olana kadar ekran ve cihazdaki kopya eski halinde kalır: yarıda kesilirse liste ne kaybolur ne iki kez görünür. */
    private suspend fun quietly(action: suspend () -> ActionResult): ActionResult {
        held++
        media.holdOwnLists()
        return try {
            action()
        } finally {
            held--
            if (held == 0) {
                media.releaseOwnLists()
                // Ara haller atlandı; dinleyiciler son hali yeniden versin.
                listeners.keys.filter { it.startsWith(LISTS) }.forEach(::unlisten)
                settle()
            }
        }
    }

    private suspend fun change(action: suspend (String) -> ActionResult): ActionResult = changing.withLock {
        val current = uid ?: return ActionResult.DENIED
        if (!friends.online.value) return ActionResult.NETWORK
        val result = action(current)
        // Düğümler sunucuda henüz açık değilse ekran bunu söyler.
        if (result == ActionResult.DENIED && uid == current && FriendsRemote.read("listInvites/$current").error == FriendsError.DENIED) {
            unavailable = true
            showBlock()
        }
        result
    }

    private fun FriendsError?.toResult() = when (this) {
        null -> ActionResult.OK
        FriendsError.NETWORK -> ActionResult.NETWORK
        FriendsError.DENIED -> ActionResult.DENIED
    }

    private suspend fun send(updates: Map<String, Any?>): ActionResult = FriendsRemote.write(updates, cancel = true).toResult()

    private fun inviteUpdates(me: String, myName: String, id: String, listName: String, people: List<Person>): Map<String, Any?> = people.flatMap {
        listOf(
            "listInvites/${it.uid}/$id" to mapOf("from" to me, "fromName" to myName, "listName" to listName, "at" to ServerValue.TIMESTAMP),
            "users/$me/friends/invited/$id/${it.uid}" to true
        )
    }.toMap()

    /** Kendi listesini ortak yapar ve seçilenleri çağırır; liste zaten ortaksa yalnızca çağırır. */
    suspend fun share(id: String, people: List<Person>): ActionResult = change { current ->
        val myName = friends.account.value.me?.name ?: return@change ActionResult.NETWORK
        shown[id]?.let { list ->
            val pending = pendingInvites(id) ?: return@change ActionResult.NETWORK
            val fresh = people.filter { it.uid !in list.members && it.uid !in pending }
            if (list.members.size + pending.size + fresh.size > GroupListRules.MAX_MEMBERS) return@change ActionResult.LIMIT
            return@change send(inviteUpdates(current, myName, id, list.name, fresh))
        }
        if (people.size + 1 > GroupListRules.MAX_MEMBERS) return@change ActionResult.LIMIT
        if (!media.settleOwnList(current, id)) return@change ActionResult.NETWORK
        quietly {
            val read = FriendsRemote.read("users/$current/lists/$id")
            if (read.error != null) return@quietly read.error.toResult()
            val record = media.ownListRecord(read.value)?.takeIf { it.name != null && OwnListRules.cleanName(it.name) != null } ?: return@quietly ActionResult.DENIED
            val updates = GroupListRules.share(id, record, current, myName, newRev(), friends.serverNow, ServerValue.TIMESTAMP)
            val result = send(updates + inviteUpdates(current, myName, id, record.name.orEmpty(), people))
            if (result == ActionResult.OK) collectLate(current, id)
            // Önceki denemenin yanıtı gelmemiş ama yazılmış olabilir.
            if (result == ActionResult.NETWORK || !showNow(current, id)) result else ActionResult.OK
        }
    }

    /** Listeyi dinleyiciyi beklemeden gösterir: yeni üye boş sayfa görmesin, kendi listesi ortak olurken ekrandan bir an kaybolmasın. */
    private suspend fun showNow(current: String, id: String): Boolean {
        val list = FriendsRemote.groupList(id)?.takeIf { uid == current && current in it.members } ?: return false
        shown[id] = list
        publish()
        return true
    }

    /** Okuma ile yazma arasında başka cihazın eklediği yapım kendi kaydında kalmıştır; ortak listeye taşınır. */
    private suspend fun collectLate(current: String, id: String) {
        val left = FriendsRemote.read("users/$current/lists/$id/items").map
        if (left.isEmpty()) return
        val list = FriendsRemote.groupList(id) ?: return
        val items = left.mapNotNull { (key, value) ->
            val (number, type) = SocialKeys.parse(key.toString()) ?: return@mapNotNull null
            OwnListItem(number, type, (value as? Map<*, *>)?.get("title") as? String ?: return@mapNotNull null, value["poster"] as? String)
        }
        val moved = GroupListRules.add(list, items, current, newRev(), friends.serverNow, ServerValue.TIMESTAMP)
        FriendsRemote.write(moved + left.keys.associate { "users/$current/lists/$id/items/$it" to null })
    }

    /** Henüz yanıtlanmamış davetler; okunamadıysa null. Yanıtlananların kaydı silinir. */
    suspend fun pendingInvites(id: String): Set<String>? {
        val current = uid ?: return null
        val record = FriendsRemote.read("users/$current/friends/invited/$id")
        if (!record.ok) return null
        val reads = coroutineScope { record.map.keys.map { it.toString() }.map { to -> async { to to FriendsRemote.read("listInvites/$to/$id") } }.awaitAll() }
        if (reads.any { !it.second.ok }) return null
        val (pending, answered) = reads.partition { it.second.value != null }
        if (answered.isNotEmpty() && uid == current) FriendsRemote.write(answered.associate { "users/$current/friends/invited/$id/${it.first}" to null })
        return pending.mapTo(mutableSetOf()) { it.first }
    }

    suspend fun withdraw(id: String, to: String): ActionResult = change { send(mapOf("listInvites/$to/$id" to null, "users/$it/friends/invited/$id/$to" to null)) }

    suspend fun join(invite: ListInvite): ActionResult = change { current ->
        val myName = friends.account.value.me?.name ?: return@change ActionResult.NETWORK
        if (media.ownLists.value.size + shown.size >= OwnListRules.MAX_LISTS) return@change ActionResult.LIMIT
        quietly {
            val result = send(
                mapOf(
                    "sharedLists/${invite.id}/members/$current" to mapOf("name" to myName, "at" to ServerValue.TIMESTAMP),
                    "listInvites/$current/${invite.id}" to null, "users/$current/sharedLists/${invite.id}" to ServerValue.TIMESTAMP
                )
            )
            if (result == ActionResult.OK) showNow(current, invite.id)
            result
        }
    }

    suspend fun decline(invite: ListInvite): ActionResult = change { send(mapOf("listInvites/$it/${invite.id}" to null)) }

    suspend fun rename(id: String, name: String): ActionResult = change { current ->
        val clean = OwnListRules.cleanName(name) ?: return@change ActionResult.DENIED
        val base = mapOf("$LISTS$id/name" to clean, "$LISTS$id/updatedAt" to ServerValue.TIMESTAMP)
        // Bekleyen davetlerde de yeni ad yazsın; o arada yanıtlandılarsa yalnızca liste değişir.
        val waiting = pendingInvites(id).orEmpty().associate { "listInvites/$it/$id/listName" to clean }
        val result = send(base + waiting)
        if (result == ActionResult.DENIED && waiting.isNotEmpty() && uid == current) send(base) else result
    }

    suspend fun addItems(id: String, items: List<OwnListItem>): ActionResult = change { current ->
        edit(id) { list ->
            val updates = GroupListRules.add(list, items, current, newRev(), friends.serverNow, ServerValue.TIMESTAMP)
            if (updates.isEmpty() && items.any { it.key !in list.items }) return@change ActionResult.LIMIT
            updates
        }
    }

    suspend fun removeItem(id: String, key: String): ActionResult = change { edit(id) { list -> if (key in list.items) GroupListRules.remove(list, key, newRev(), ServerValue.TIMESTAMP) else emptyMap() } }

    /** Liste ekrandaki haliyle değiştirilir; o arada başkası değiştirdiği için reddedilirse son haliyle bir kez daha. */
    private suspend inline fun edit(id: String, updates: (GroupList) -> Map<String, Any?>): ActionResult {
        val first = send(updates(shown[id] ?: return ActionResult.DENIED))
        if (first != ActionResult.DENIED) return first
        return send(updates(FriendsRemote.groupList(id) ?: return ActionResult.DENIED))
    }

    /** Sahibi başka üyeyi çıkarır. */
    suspend fun removeMember(id: String, member: String): ActionResult = change { send(GroupListRules.leave(shown[id] ?: return@change ActionResult.DENIED, member)) }

    suspend fun leave(id: String): ActionResult = change { current ->
        val list = shown[id] ?: return@change ActionResult.DENIED
        quietly { send(GroupListRules.leave(list, current) + ("users/$current/sharedLists/$id" to null)) }
    }

    /** Listeyi sahibinin kendi listesine çevirir. O arada yapım eklendiyse yazma reddedilir ve listenin son haliyle yeniden denenir. */
    suspend fun end(id: String): ActionResult = change { current ->
        quietly {
            repeat(FriendsRemote.ATTEMPTS) {
                val read = FriendsRemote.read("$LISTS$id")
                if (read.error == FriendsError.NETWORK) return@quietly ActionResult.NETWORK
                val list = GroupListRules.parse(id, read.value)
                if (list == null) {
                    // Önceki denemenin yanıtı gelmemiş ama yazılmış olabilir.
                    val own = FriendsRemote.read("users/$current/lists/${GroupListRules.afterSharing(id)}")
                    return@quietly if (own.value != null) ActionResult.OK else ActionResult.DENIED
                }
                val invited = FriendsRemote.read("users/$current/friends/invited/$id")
                if (!invited.ok) return@quietly ActionResult.NETWORK
                val result = send(GroupListRules.end(list, current, invited.map.keys.map { it.toString() }, friends.serverNow))
                if (result != ActionResult.DENIED) return@quietly result
            }
            ActionResult.DENIED
        }
    }

    private companion object {
        const val TAG = "GroupLists"
        const val LISTS = "sharedLists/"
        const val OFFLINE_MS = 4_000L
    }
}
