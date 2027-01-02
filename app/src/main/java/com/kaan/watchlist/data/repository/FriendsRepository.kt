package com.kaan.watchlist.data.repository

import android.content.Context
import android.util.Log
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.ServerValue
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.TieRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class FriendsStatus { GUEST, LOADING, OFF, ON }

/** Hesabın kendi arkadaşlar kaydı (users/{uid}/friends) ve kimliği. */
data class FriendsAccount(
    val status: FriendsStatus = FriendsStatus.GUEST,
    val me: Person? = null,
    val settings: FriendSettings = FriendSettings(),
    val sent: List<Person> = emptyList(),
    val muted: Set<String> = emptySet(),
    val hidden: Map<String, SharedTitle> = emptyMap(),
    val blocked: List<Person> = emptyList(),
    val reported: Set<String> = emptySet(),
    val likes: Map<String, Set<String>> = emptyMap()
) {
    val isOn: Boolean get() = status == FriendsStatus.ON
}

/** Son okunan arkadaş verisi; yalnızca bellekte durur. */
data class FriendsData(
    val people: List<Person> = emptyList(),
    val watching: Map<String, Map<String, WatchingNow>> = emptyMap(),
    val activity: Map<String, Map<String, SocialActivity>> = emptyMap(),
    /** sahip -> hareket -> beğenenler */
    val likes: Map<String, Map<String, Set<String>>> = emptyMap(),
    val loaded: Boolean = false
) {
    fun person(uid: String): Person? = people.find { it.uid == uid }
}

data class FriendProfile(val summary: SocialSummary, val titles: Map<String, SharedTitle>)

/** Ekranların okuduğu yükleme durumu. */
data class LoadState(val loading: Boolean = false, val error: FriendsError? = null)

enum class NameCheck { FREE, MINE, TAKEN, UNAVAILABLE, NETWORK }

sealed class FoundUser {
    data class Found(val person: Person) : FoundUser()
    object None : FoundUser()
    object Self : FoundUser()
    data class Failed(val error: FriendsError) : FoundUser()
}

/** [LIMIT]: en çok 200 arkadaş veya 50 bekleyen istek. */
enum class ActionResult { OK, NETWORK, DENIED, LIMIT }

/** İstek gönderilirken karşı tarafın isteği zaten varsa doğrudan arkadaş olunur. */
enum class SendResult { SENT, FRIENDS, NETWORK, DENIED, LIMIT }

/**
 * Arkadaşlar: hesabın kaydı, bekleyen istekler (canlı), arkadaşların verisi (ekran açılınca, en az [REFRESH_MS] arayla) ve
 * paylaşılan kopyanın yazılması. Liste eşitlemesinden ayrıdır; buradaki bir hata asıl listeyi etkilemez. Özellik kapalıyken
 * users/{uid}/friends dışında hiçbir düğüme istek gitmez.
 */
class FriendsRepository(private val context: Context, private val media: MediaRepository) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val db get() = FirebaseDatabase.getInstance()

    private val _account = MutableStateFlow(FriendsAccount())
    val account: StateFlow<FriendsAccount> = _account.asStateFlow()
    private val _requests = MutableStateFlow<List<Person>>(emptyList())
    /** Gelen istekler, yeniden eskiye. */
    val requests: StateFlow<List<Person>> = _requests.asStateFlow()
    private val _data = MutableStateFlow(FriendsData())
    val data: StateFlow<FriendsData> = _data.asStateFlow()
    private val _load = MutableStateFlow(LoadState())
    val load: StateFlow<LoadState> = _load.asStateFlow()
    private val _profiles = MutableStateFlow<Map<String, FriendProfile>>(emptyMap())
    val profiles: StateFlow<Map<String, FriendProfile>> = _profiles.asStateFlow()
    private val _titles = MutableStateFlow<Map<String, Map<String, SharedTitle>>>(emptyMap())
    /** Detayda açılan yapımın arkadaşlardaki kaydı: yapım -> arkadaş -> kayıt. */
    val titles: StateFlow<Map<String, Map<String, SharedTitle>>> = _titles.asStateFlow()
    private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** Sezonlardaki bölüm sayısı: "1396_2" -> 10. */
    val counts: StateFlow<Map<String, Int>> = _counts.asStateFlow()

    private val connected = MutableStateFlow(false)
    val online: StateFlow<Boolean> = connected.asStateFlow()
    private var clockOffset = 0L
    private val now: Long get() = System.currentTimeMillis() + clockOffset
    /** Sunucunun saati. */
    val serverNow: Long get() = now

    /** Ortak listelere de dokunan yazmaların çevresi; sonuç belli olana kadar listelerin ara hali gösterilmez ([GroupListRepository]). */
    var aroundLists: suspend (suspend () -> ActionResult) -> ActionResult = { it() }

    /** Hesabın bağlantısı; hesap değişince iptal edilir ve her şey sıfırlanır. */
    private var session: Job? = null
    private var uid: String? = null
    private val listeners = mutableListOf<Pair<String, ValueEventListener>>()
    private var requestsListener: Pair<String, ValueEventListener>? = null

    private var own: Map<*, *>? = null
    private var ownLoaded = false
    private var ownProfile: Person? = null

    /** Paylaşılan kopyanın buluttaki güncel hali; canlı dinlenir, böylece başka cihazın yazdığı yeniden yazılmaz. */
    private val cloudCopy = MutableStateFlow<SocialCopy?>(null)
    private val cloudActivity = MutableStateFlow<Map<String, SocialActivity>>(emptyMap())
    /** Kullanıcının kendi hareketleri. */
    val ownActivity: StateFlow<Map<String, SocialActivity>> = cloudActivity.asStateFlow()
    private val _likesSeen = MutableStateFlow<Set<String>>(emptySet())
    /** Bu cihazda görülmüş beğeniler ([LikeRules.seenKey]). */
    val likesSeen: StateFlow<Set<String>> = _likesSeen.asStateFlow()
    /** Kullanıcının beğenileri son okumada alınabildi. */
    private var ownLikesRead = false
    private val writing = Mutex()
    private val changes = MutableStateFlow<List<ManualChange>>(emptyList())
    private val newChange = MutableStateFlow(0)
    private val dropped = mutableMapOf<String, Map<String, SocialActivity>>()
    private val refused = mutableSetOf<String>()
    private var localChange = false
    private var loadedAt = 0L
    private var refreshJob: Job? = null
    private val profileTimes = mutableMapOf<String, Long>()
    private val titleTimes = mutableMapOf<String, Long>()

    init {
        media.manualListener = object : MediaRepository.ManualListener {
            override fun onManual(before: BeforeChange, after: BeforeChange) {
                val current = uid ?: return
                localChange = true
                if (!sharesActivity()) return
                val change = ActivityRules.between(before.item, after.item, before.favorite, after.favorite, now) ?: return
                if (change.dropped) {
                    dropped[change.key] = ActivityRules.apply(cloudActivity.value, changes.value, _account.value.settings, _account.value.hidden.keys, now)
                        .filterValues { it.key == change.key }
                }
                addChange(current, change)
            }

            override fun onRestored(item: MediaItem) {
                val current = uid ?: return
                localChange = true
                val key = SocialKeys.of(item.type, item.id)
                val records = dropped.remove(key)?.takeIf { it.isNotEmpty() } ?: return
                if (sharesActivity()) addChange(current, ManualChange(key, item.title, item.posterPath, now, ActivityRules.day(now), restored = records))
            }
        }
        scope.launch { media.activeAccount.collect { attach(it) } }
    }

    fun close() {
        media.manualListener = null
        detach()
        scope.cancel()
    }

    // --- Oturum ---

    private fun attach(newUid: String?) {
        if (newUid == uid) return
        val previous = uid
        detach()
        if (previous != null) forgetLocal(previous)
        uid = newUid ?: return
        val current = newUid
        _account.value = FriendsAccount(FriendsStatus.LOADING, settings = cachedSettings(current))
        changes.value = readChanges(current)
        _likesSeen.value = prefs.getStringSet(AccountKeys.friendLikesSeen(current), null).orEmpty().toSet()
        val job = SupervisorJob(scope.coroutineContext[Job])
        session = job
        val sessionScope = CoroutineScope(job + Dispatchers.Main.immediate)
        listen(".info/connected") { connected.value = it.getValue(Boolean::class.java) == true }
        listen(".info/serverTimeOffset") { clockOffset = (it.value as? Number)?.toLong() ?: 0L }
        listen("users/$current/friends") { snapshot ->
            own = snapshot.value as? Map<*, *>
            ownLoaded = true
            applyOwn(current)
        }
        sessionScope.launch {
            _account.map { it.isOn }.distinctUntilChanged().collectLatest { on ->
                if (!on) return@collectLatest stopSharing()
                listenRequests(current)
                coroutineScope {
                    launch { loadOwnProfile(current) }
                    launch { publishLoop(current) }
                }
            }
        }
    }

    private fun detach() {
        session?.cancel()
        session = null
        refreshJob?.cancel()
        listeners.forEach { (path, listener) -> db.getReference(path).removeEventListener(listener) }
        listeners.clear()
        stopSharing()
        uid = null
        own = null
        ownLoaded = false
        ownProfile = null
        changes.value = emptyList()
        _likesSeen.value = emptySet()
        connected.value = false
        localChange = false
        _account.value = FriendsAccount()
        _counts.value = emptyMap()
    }

    /** Özellik kapanınca veya hesap değişince arkadaşlara ait hiçbir şey bellekte kalmaz. */
    private fun stopSharing() {
        requestsListener?.let { (path, listener) -> db.getReference(path).removeEventListener(listener) }
        requestsListener = null
        listeners.filter { it.first.startsWith("social/") }.forEach { entry ->
            db.getReference(entry.first).removeEventListener(entry.second)
            listeners.remove(entry)
        }
        refreshJob?.cancel()
        cloudCopy.value = null
        cloudActivity.value = emptyMap()
        ownLikesRead = false
        dropped.clear()
        refused.clear()
        profileTimes.clear()
        titleTimes.clear()
        loadedAt = 0L
        _requests.value = emptyList()
        _data.value = FriendsData()
        _profiles.value = emptyMap()
        _titles.value = emptyMap()
        _load.value = LoadState()
    }

    private fun forgetLocal(oldUid: String) {
        prefs.edit().remove(AccountKeys.friendSettings(oldUid)).remove(AccountKeys.friendChanges(oldUid)).remove(AccountKeys.friendLikesSeen(oldUid)).apply()
    }

    private fun listen(path: String, onDenied: () -> Unit = {}, onData: (DataSnapshot) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = onData(snapshot)
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Dinleme kapandı: ${error.message}")
                onDenied()
            }
        }
        listeners += path to listener
        db.getReference(path).addValueEventListener(listener)
        return listener
    }

    private fun applyOwn(current: String) {
        if (uid != current || !ownLoaded) return
        val node = own.orEmpty()
        val settings = (node["settings"] as? Map<*, *>).let { map ->
            FriendSettings(
                on = map?.get("on") == true, watched = map?.get("watched") == true, ratings = map?.get("ratings") == true, favorites = map?.get("favorites") == true,
                nameChangedAt = (map?.get("nameAt") as? Number)?.toLong()
            )
        }
        prefs.edit().apply {
            if (settings.on) putString(AccountKeys.friendSettings(current), gson.toJson(settings)) else remove(AccountKeys.friendSettings(current))
        }.apply()
        if (!settings.on) {
            changes.value = emptyList()
            prefs.edit().remove(AccountKeys.friendChanges(current)).apply()
            ownProfile = null
        }
        _account.value = FriendsAccount(
            status = if (settings.on) FriendsStatus.ON else FriendsStatus.OFF,
            me = ownProfile,
            settings = settings,
            sent = people(node["sent"]),
            muted = keys(node["mutedPeople"]),
            hidden = SocialCodec.titles(node["hidden"]),
            blocked = people(node["blocks"]),
            reported = keys(node["reported"]),
            likes = (node["likes"] as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to keys(it.value) }
        )
    }

    private fun keys(raw: Any?): Set<String> = (raw as? Map<*, *>).orEmpty().keys.mapTo(mutableSetOf()) { it.toString() }

    private fun people(raw: Any?): List<Person> = (raw as? Map<*, *>).orEmpty().mapNotNull { (key, value) -> (value as? Map<*, *>)?.let { person(key.toString(), it, (it["at"] as? Number)?.toLong() ?: 0L) } }
        .sortedByDescending { it.since }

    private fun person(id: String, map: Map<*, *>, since: Long): Person? {
        val username = (map["username"] as? String)?.takeIf(Usernames::isValid) ?: return null
        return Person(id, username, (map["name"] as? String)?.trim()?.take(40)?.ifEmpty { null } ?: username, since)
    }

    private suspend fun loadOwnProfile(current: String) {
        while (uid == current && ownProfile == null) {
            val read = FriendsRemote.read("profiles/$current")
            ownProfile = person(current, read.map, 0L)
            if (ownProfile != null) return applyOwn(current)
            connected.first { it }
            delay(5_000)
        }
    }

    private fun listenRequests(current: String) {
        val path = "requests/$current"
        val names = mutableMapOf<String, Person>()
        var latest: Map<String, Long>? = null
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val times = (snapshot.value as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to ((it.value as? Number)?.toLong() ?: 0L) }
                latest = times
                _requests.value = _requests.value.filter { it.uid in times }
                scope.launch {
                    val found = times.entries.map { (from, at) ->
                        async { names[from]?.copy(since = at) ?: person(from, FriendsRemote.read("profiles/$from").map, at)?.also { names[from] = it } }
                    }.awaitAll().filterNotNull()
                    // Yanıt beklenirken liste değiştiyse yenisi geçerlidir.
                    if (uid == current && requestsListener != null && latest === times) _requests.value = found.sortedByDescending { it.since }
                }
            }

            override fun onCancelled(error: DatabaseError) {
                _requests.value = emptyList()
            }
        }
        requestsListener = path to listener
        db.getReference(path).addValueEventListener(listener)
    }

    // --- Özelliği açma ve kullanıcı adı ---

    val suggestedName: String get() = Usernames.suggest(AuthRepository.currentUserName.orEmpty())
    private val displayName: String? get() = AuthRepository.currentUserName

    suspend fun checkName(name: String): NameCheck {
        if (!Usernames.isValid(name)) return NameCheck.TAKEN
        val current = uid ?: return NameCheck.UNAVAILABLE
        val read = FriendsRemote.read("usernames/$name")
        return when {
            read.error == FriendsError.NETWORK -> NameCheck.NETWORK
            // Adın sahibi bu hesabı engellemiş olabilir; kurallar henüz yayında değilse hiçbir ad okunamaz.
            read.error == FriendsError.DENIED -> if (isAvailable()) NameCheck.TAKEN else NameCheck.UNAVAILABLE
            read.value == null -> NameCheck.FREE
            read.value == current -> NameCheck.MINE
            else -> NameCheck.TAKEN
        }
    }

    /** Arkadaşlar düğümleri bu sunucuda okunabiliyor mu. Denenen ad kimseye ait olamayacak kadar rastgeledir. */
    private suspend fun isAvailable(): Boolean {
        val probe = "x" + java.util.UUID.randomUUID().toString().replace("-", "").take(18)
        return FriendsRemote.read("usernames/$probe").error != FriendsError.DENIED
    }

    suspend fun enable(name: String, watched: Boolean, ratings: Boolean, favorites: Boolean): NameCheck {
        val current = uid ?: return NameCheck.UNAVAILABLE
        if (!connected.value) return NameCheck.NETWORK
        val person = Person(current, name, Usernames.displayName(displayName, name))
        val error = FriendsRemote.write(
            mapOf(
                "usernames/$name" to current,
                "profiles/$current" to mapOf("username" to name, "name" to person.name),
                "users/$current/friends/settings" to mapOf("on" to true, "watched" to watched, "ratings" to ratings, "favorites" to favorites)
            )
        )
        if (error == null) {
            ownProfile = person
            applyOwn(current)
            return NameCheck.MINE
        }
        if (error == FriendsError.NETWORK) return NameCheck.NETWORK
        val check = checkName(name)
        return if (check == NameCheck.FREE || check == NameCheck.MINE) NameCheck.UNAVAILABLE else check
    }

    /** Başarılıysa [NameCheck.MINE]. */
    suspend fun changeName(name: String): NameCheck {
        val current = uid ?: return NameCheck.UNAVAILABLE
        val me = _account.value.me ?: return NameCheck.NETWORK
        if (name == me.username) return NameCheck.MINE
        if (Usernames.daysUntilChange(_account.value.settings.nameChangedAt, now) > 0) return NameCheck.UNAVAILABLE
        val error = FriendsRemote.write(
            mapOf(
                "usernames/${me.username}" to null, "usernames/$name" to current, "profiles/$current/username" to name,
                "users/$current/friends/settings/nameAt" to ServerValue.TIMESTAMP
            )
        )
        if (error == null) {
            ownProfile = me.copy(username = name)
            applyOwn(current)
            return NameCheck.MINE
        }
        return if (error == FriendsError.NETWORK) NameCheck.NETWORK else checkName(name).let { if (it == NameCheck.FREE) NameCheck.UNAVAILABLE else it }
    }

    fun daysUntilNameChange(): Int = Usernames.daysUntilChange(_account.value.settings.nameChangedAt, now)

    /** Arkadaşlıklar, istekler, kopya, beğeniler ve kullanıcı adı silinir; liste olduğu gibi kalır. */
    suspend fun disable(): ActionResult = writing.withLock {
        val current = uid ?: return ActionResult.DENIED
        if (!connected.value) return ActionResult.NETWORK
        aroundLists { FriendsRemote.wipe(current, keepBlocks = true).toResult() }
    }

    /** Seçeneği değiştirir. Kapatılan seçenek kopyadan aynı yazmada silinir. */
    suspend fun setSettings(change: (FriendSettings) -> FriendSettings): ActionResult = writing.withLock {
        val current = uid ?: return ActionResult.DENIED
        if (!connected.value) return ActionResult.NETWORK
        val old = _account.value.settings
        val new = change(old)
        val updates = hashMapOf<String, Any?>(
            "users/$current/friends/settings/watched" to new.watched, "users/$current/friends/settings/ratings" to new.ratings, "users/$current/friends/settings/favorites" to new.favorites
        )
        // Açılan seçenek bu yazmadan sonra, kopya yeniden üretilirken eklenir.
        localChange = true
        val kept = new.copy(watched = new.watched && old.watched, ratings = new.ratings && old.ratings, favorites = new.favorites && old.favorites)
        if (kept != old) {
            val copy = cloudCopy.value ?: return ActionResult.NETWORK
            val stripped = SocialCopy(
                SocialSummary(copy.summary.watched.takeIf { kept.watched }, copy.summary.episodes.takeIf { kept.watched }, copy.summary.average.takeIf { kept.ratings }),
                if (kept.watched) copy.watching else emptyMap(),
                copy.titles.mapValues { (_, title) ->
                    title.copy(position = title.position.takeIf { kept.watched }, done = title.done && kept.watched, rating = title.rating.takeIf { kept.ratings }, favorite = title.favorite && kept.favorites)
                }.filterValues { !it.isEmpty }
            )
            val activity = cloudActivity.value.mapValues { ActivityRules.strip(it.value, kept) }
            updates["social/$current/summary"] = SocialCodec.write(stripped.summary)
            updates["social/$current/watching"] = stripped.watching.mapValues { SocialCodec.write(it.value) }.ifEmpty { null }
            updates["social/$current/titles"] = stripped.titles.mapValues { SocialCodec.write(it.value) }.ifEmpty { null }
            updates["social/$current/activity"] = activity.filterValues { !it.isEmpty }.mapValues { SocialCodec.write(it.value) }.ifEmpty { null }
            for (id in activity.filterValues { it.isEmpty }.keys) updates["likes/$current/$id"] = null
        }
        FriendsRemote.write(updates).toResult()
    }

    /** Yapımı arkadaşlardan gizler ve bütün kopyalardan siler, ya da gizlemeyi kaldırır. */
    suspend fun setHidden(item: MediaItem, hide: Boolean): ActionResult = setHidden(SocialKeys.of(item.type, item.id), item.title, item.posterPath, hide)

    suspend fun setHidden(key: String, title: String, poster: String?, hide: Boolean): ActionResult = writing.withLock {
        val current = uid ?: return ActionResult.DENIED
        if (!connected.value) return ActionResult.NETWORK
        val path = "users/$current/friends/hidden/$key"
        if (!hide) localChange = true
        if (!hide) return FriendsRemote.write(mapOf(path to null)).toResult()
        val updates = hashMapOf<String, Any?>(
            path to SocialCodec.write(SharedTitle(SocialCopyRules.cleanTitle(title), SocialCopyRules.cleanImage(poster))),
            "social/$current/titles/$key" to null, "social/$current/watching/$key" to null
        )
        for (id in cloudActivity.value.filterValues { it.key == key }.keys) {
            updates["social/$current/activity/$id"] = null
            updates["likes/$current/$id"] = null
        }
        FriendsRemote.write(updates).toResult()
    }

    private fun FriendsError?.toResult() = when (this) {
        null -> ActionResult.OK
        FriendsError.NETWORK -> ActionResult.NETWORK
        FriendsError.DENIED -> ActionResult.DENIED
    }

    // --- Kişiler ---

    /** Yalnızca tam ad. Kullanıcıyı engelleyen kişi, hiç yokmuş gibi görünür. */
    suspend fun find(name: String): FoundUser {
        val current = uid ?: return FoundUser.Failed(FriendsError.DENIED)
        if (!Usernames.isValid(name)) return FoundUser.None
        val read = FriendsRemote.read("usernames/$name")
        if (read.error == FriendsError.NETWORK) return FoundUser.Failed(FriendsError.NETWORK)
        if (read.error == FriendsError.DENIED) return if (isAvailable()) FoundUser.None else FoundUser.Failed(FriendsError.DENIED)
        val found = read.value as? String ?: return FoundUser.None
        if (found == current) return FoundUser.Self
        // Ad ancak istek veya arkadaşlık varken okunabilir.
        val known = _data.value.person(found) ?: _requests.value.find { it.uid == found } ?: _account.value.sent.find { it.uid == found }
        return FoundUser.Found(known?.copy(username = name) ?: Person(found, name, name))
    }

    suspend fun sendRequest(person: Person): SendResult {
        val current = uid ?: return SendResult.DENIED
        if (!connected.value) return SendResult.NETWORK
        suspend fun acceptInstead() = when (accept(person)) {
            ActionResult.OK -> SendResult.FRIENDS
            ActionResult.NETWORK -> SendResult.NETWORK
            ActionResult.LIMIT -> SendResult.LIMIT
            ActionResult.DENIED -> SendResult.DENIED
        }
        if (_requests.value.any { it.uid == person.uid }) return acceptInstead()
        if (_account.value.sent.size >= PeopleRules.MAX_SENT || _data.value.people.size >= PeopleRules.MAX_FRIENDS) return SendResult.LIMIT
        return when (FriendsRemote.write(mapOf("requests/${person.uid}/$current" to ServerValue.TIMESTAMP, "users/$current/friends/sent/${person.uid}" to record(person)))) {
            null -> {
                // Artık görünen adı da okunabilir; "Gönderdiklerin" satırında o yazar.
                person(person.uid, FriendsRemote.read("profiles/${person.uid}").map, 0L)?.takeIf { it.name != person.name }?.let {
                    FriendsRemote.write(mapOf("users/$current/friends/sent/${person.uid}/name" to it.name))
                }
                SendResult.SENT
            }
            FriendsError.NETWORK -> SendResult.NETWORK
            FriendsError.DENIED -> if (FriendsRemote.read("requests/$current/${person.uid}").value != null) acceptInstead() else SendResult.DENIED
        }
    }

    private fun record(person: Person) = mapOf("username" to person.username, "name" to person.name, "at" to ServerValue.TIMESTAMP)

    suspend fun withdraw(person: Person): ActionResult = act { mapOf("requests/${person.uid}/$it" to null, "users/$it/friends/sent/${person.uid}" to null) }

    suspend fun decline(person: Person): ActionResult = act { mapOf("requests/$it/${person.uid}" to null) }

    suspend fun accept(person: Person): ActionResult {
        if (_data.value.people.size >= PeopleRules.MAX_FRIENDS) return ActionResult.LIMIT
        val result = act {
            mapOf(
                "friends/$it/${person.uid}" to ServerValue.TIMESTAMP, "friends/${person.uid}/$it" to ServerValue.TIMESTAMP,
                "requests/$it/${person.uid}" to null, "requests/${person.uid}/$it" to null, "users/$it/friends/sent/${person.uid}" to null
            )
        }
        if (result == ActionResult.OK) refresh(force = true)
        return result
    }

    suspend fun removeFriend(person: Person): ActionResult = part(person) { unlink(it, person.uid) }.also { if (it == ActionResult.OK) forgetPerson(person.uid) }

    suspend fun block(person: Person): ActionResult = part(person) {
        unlink(it, person.uid) + mapOf(
            "requests/$it/${person.uid}" to null, "requests/${person.uid}/$it" to null, "users/$it/friends/sent/${person.uid}" to null,
            "blocks/$it/${person.uid}" to ServerValue.TIMESTAMP, "users/$it/friends/blocks/${person.uid}" to record(person)
        )
    }.also { if (it == ActionResult.OK) forgetPerson(person.uid) }

    suspend fun unblock(person: Person): ActionResult = act { mapOf("blocks/$it/${person.uid}" to null, "users/$it/friends/blocks/${person.uid}" to null) }

    /** [reason]: spam, name, abuse veya other. */
    suspend fun report(person: Person, reason: String): ActionResult {
        val me = _account.value.me ?: return ActionResult.NETWORK
        // Ad bu arada değişmiş olabilir; kural güncel adı ister.
        val username = person(person.uid, FriendsRemote.read("profiles/${person.uid}").map, 0L)?.username ?: person.username
        return act {
            mapOf(
                "reports/${person.uid}/$it" to mapOf("reason" to reason, "at" to ServerValue.TIMESTAMP, "username" to username, "by" to me.username),
                "users/$it/friends/reported/${person.uid}" to true
            )
        }
    }

    suspend fun setMuted(person: Person, muted: Boolean): ActionResult = act { mapOf("users/$it/friends/mutedPeople/${person.uid}" to if (muted) true else null) }

    /** Arkadaşlığı bitiren yazma; aradaki tur, davetler ve birinin sahibi olduğu listede öbürünün üyeliği de aynı anda kalkar. */
    private suspend fun part(person: Person, updates: (String) -> Map<String, Any?>): ActionResult {
        val current = uid ?: return ActionResult.DENIED
        if (!connected.value) return ActionResult.NETWORK
        return aroundLists {
            repeat(FriendsRemote.ATTEMPTS) {
                val read = FriendsRemote.ties(current)
                if (read.error == FriendsError.NETWORK) return@aroundLists ActionResult.NETWORK
                val ties = read.ties ?: return@aroundLists act(updates)
                val result = FriendsRemote.write(TieRules.withoutNested(updates(current) + TieRules.between(current, person.uid, ties)), cancel = true).toResult()
                if (result != ActionResult.DENIED) return@aroundLists result
            }
            // Ortak düğümlerdeki bir engel, birini engellemeyi hiçbir zaman önlemesin; arkadaşlık bitince onlara erişim de kapanır.
            act(updates)
        }
    }

    /** Arkadaşlığın iki yönü ve iki tarafın birbirine verdiği beğeniler. */
    private fun unlink(me: String, other: String): Map<String, Any?> = buildMap {
        put("friends/$me/$other", null)
        put("friends/$other/$me", null)
        put("users/$me/friends/mutedPeople/$other", null)
        put("users/$me/friends/likes/$other", null)
        for (id in _account.value.likes[other].orEmpty()) put("likes/$other/$id/$me", null)
        for ((id, likers) in _data.value.likes[me].orEmpty()) if (other in likers) put("likes/$me/$id/$other", null)
    }

    private fun forgetPerson(other: String) {
        _data.value = _data.value.let { it.copy(people = it.people.filter { person -> person.uid != other }, watching = it.watching - other, activity = it.activity - other, likes = it.likes - other) }
        _profiles.value = _profiles.value - other
        _titles.value = _titles.value.mapValues { it.value - other }
    }

    private suspend fun act(updates: (String) -> Map<String, Any?>): ActionResult {
        val current = uid ?: return ActionResult.DENIED
        if (!connected.value) return ActionResult.NETWORK
        return FriendsRemote.write(updates(current)).toResult()
    }

    /** Beğeniyi hemen gösterir; yazılamazsa geri alır. */
    suspend fun setLiked(owner: String, id: String, liked: Boolean): ActionResult {
        val current = uid ?: return ActionResult.DENIED
        fun show(value: Boolean) {
            val likes = _data.value.likes.toMutableMap()
            val records = likes[owner].orEmpty().toMutableMap()
            records[id] = records[id].orEmpty().let { if (value) it + current else it - current }
            likes[owner] = records
            _data.value = _data.value.copy(likes = likes)
        }
        show(liked)
        val value = if (liked) true else null
        val updates = hashMapOf<String, Any?>("likes/$owner/$id/$current" to value, "users/$current/friends/likes/$owner/$id" to value)
        // Süresi dolmuş hareketlerin beğeni kaydı burada tutulmaz; asıl beğeniyi hareketin sahibi siler.
        val oldest = ActivityRules.day(now - ActivityRules.KEEP_MS - 2 * 24L * 60 * 60 * 1000)
        for ((other, ids) in _account.value.likes) for (old in ids) if (old.take(8) < oldest) updates["users/$current/friends/likes/$other/$old"] = null
        val result = act { updates }
        if (result != ActionResult.OK && uid == current) show(!liked)
        return result
    }

    // --- Arkadaşların verisi ---

    /** Ekran açılınca çağrılır; son okumadan beri [REFRESH_MS] geçmediyse hiçbir istek gitmez. */
    fun refresh(force: Boolean = false) {
        val current = uid ?: return
        if (_account.value.status == FriendsStatus.LOADING) return waitForAccount(current)
        if (!_account.value.isOn) return
        if (!force && refreshJob?.isActive == true) return
        if (!force && System.currentTimeMillis() - loadedAt < REFRESH_MS) {
            // Arkadaş verisi yeniden okunmaz; yalnızca gönderilen istek kabul edildiyse yeni arkadaş hemen görünür.
            if (_account.value.sent.isNotEmpty()) refreshJob = scope.launch { if (connected.value && cleanSent(current)) refresh(force = true) }
            return
        }
        refreshJob?.cancel()
        _load.value = LoadState(loading = true)
        refreshJob = scope.launch {
            val error = readFriends(current)
            if (uid != current) return@launch
            if (error == null) loadedAt = System.currentTimeMillis()
            if (force) {
                profileTimes.clear()
                titleTimes.clear()
            }
            _load.value = LoadState(error = error)
        }
    }

    /** İnternetsiz açılışta özelliğin açık olup olmadığı bilinmez; ekran sonsuza dek beklemesin. Bağlantı gelince kendiliğinden sürer. */
    private fun waitForAccount(current: String) {
        if (refreshJob?.isActive == true) return
        _load.value = LoadState(loading = true)
        refreshJob = scope.launch {
            val arrived = withTimeoutOrNull(6_000) { _account.first { it.status != FriendsStatus.LOADING } } != null
            if (uid != current) return@launch
            _load.value = LoadState(error = if (arrived) null else FriendsError.NETWORK)
            refreshJob = null
            if (arrived) refresh()
        }
    }

    private class FriendRead(val person: Person?, val orphan: Boolean, val watching: Map<String, WatchingNow>, val activity: Map<String, SocialActivity>, val likes: Map<String, Set<String>>)

    private suspend fun readFriends(current: String): FriendsError? = coroutineScope {
        // İnternet yokken Firebase'in zaman aşımı beklenmez; yeni açılışta bağlantıya kısa süre tanınır.
        if (withTimeoutOrNull(5_000) { connected.first { it } } == null) return@coroutineScope FriendsError.NETWORK
        val list = FriendsRemote.read("friends/$current")
        list.error?.let { return@coroutineScope it }
        val ownLikes = async { FriendsRemote.read("likes/$current") }
        val reads = list.map.entries.map { (key, since) ->
            async {
                val friend = key.toString()
                val profile = async { FriendsRemote.read("profiles/$friend") }
                val watching = async { FriendsRemote.read("social/$friend/watching") }
                val activity = async { FriendsRemote.read("social/$friend/activity") }
                val likes = async { FriendsRemote.read("likes/$friend") }
                val person = person(friend, profile.await().map, (since as? Number)?.toLong() ?: 0L)
                val failed = listOf(profile.await(), watching.await(), activity.await()).any { it.error == FriendsError.NETWORK }
                if (failed) return@async null
                val raw = watching.await().value to activity.await().value
                val (shows, records) = withContext(Dispatchers.Default) { SocialCodec.watching(raw.first) to SocialCodec.activity(raw.second) }
                FriendRead(person, profile.await().let { it.error == FriendsError.DENIED || it.value == null }, shows, records, likes(likes.await().value))
            }
        }.awaitAll()
        if (reads.any { it == null }) return@coroutineScope FriendsError.NETWORK
        val people = reads.filterNotNull().filter { it.person != null }
        // Hesabı eski sürümden silinmiş arkadaş: profili okunamaz, arkadaşlık kaydı ortada kalmıştır.
        val gone = list.map.keys.map { it.toString() }.filterIndexed { index, _ -> reads[index]?.orphan == true }
        if (gone.isNotEmpty()) FriendsRemote.write(gone.flatMap { listOf("friends/$current/$it" to null, "friends/$it/$current" to null) }.toMap())
        if (uid != current) return@coroutineScope null
        val colored = people.associateBy { it.person!!.uid }
        // Okunamayan beğeniler "beğeni yok" sayılmaz; son bilinen hal kalır.
        val likesRead = ownLikes.await()
        if (uid != current) return@coroutineScope null
        ownLikesRead = likesRead.ok
        val myLikes = if (likesRead.ok) likes(likesRead.value) else _data.value.likes[current].orEmpty()
        _data.value = FriendsData(
            people = people.sortedByDescending { read -> maxOf(read.activity.values.maxOfOrNull { it.at } ?: 0L, read.watching.values.maxOfOrNull { it.at } ?: 0L) }.map { it.person!! },
            watching = colored.mapValues { it.value.watching },
            activity = colored.mapValues { it.value.activity },
            likes = colored.mapValues { it.value.likes } + (current to myLikes),
            loaded = true
        )
        pruneLikesSeen(current)
        launch { cleanSent(current) }
        null
    }

    /** Ekranda gösterilen beğeniler bir daha "yeni" sayılmaz. */
    fun markLikesSeen(keys: Set<String>) {
        val current = uid ?: return
        saveLikesSeen(current, _likesSeen.value + keys)
    }

    /** Artık var olmayan beğenilerin kaydını siler; yalnızca beğeniler ve hareketler gerçekten okunduysa. */
    private fun pruneLikesSeen(current: String) =
        saveLikesSeen(current, LikeRules.prune(_likesSeen.value, _data.value.likes[current].takeIf { ownLikesRead }, cloudActivity.value.takeIf { cloudCopy.value != null }))

    private fun saveLikesSeen(current: String, seen: Set<String>) {
        if (seen == _likesSeen.value) return
        prefs.edit().putStringSet(AccountKeys.friendLikesSeen(current), seen).apply()
        _likesSeen.value = seen
    }

    private fun likes(raw: Any?): Map<String, Set<String>> = (raw as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to keys(it.value) }

    /** Kabul veya reddedilen istekler "Gönderdiklerin" listesinden düşer; düşen varsa true. */
    private suspend fun cleanSent(current: String): Boolean {
        val answered = coroutineScope {
            _account.value.sent.map { person -> async { person.uid.takeIf { FriendsRemote.read("requests/$it/$current").let { read -> read.ok && read.value == null } } } }.awaitAll().filterNotNull()
        }
        if (uid != current || answered.isEmpty()) return false
        FriendsRemote.write(answered.associate { "users/$current/friends/sent/$it" to null })
        return true
    }

    private val _profileLoad = MutableStateFlow(LoadState())
    val profileLoad: StateFlow<LoadState> = _profileLoad.asStateFlow()

    fun loadProfile(friend: String, force: Boolean = false) {
        val current = uid ?: return
        if (!force && System.currentTimeMillis() - (profileTimes[friend] ?: 0L) < REFRESH_MS) {
            _profileLoad.value = LoadState()
            return
        }
        _profileLoad.value = LoadState(loading = true)
        scope.launch {
            val reads = if (withTimeoutOrNull(5_000) { connected.first { it } } == null) null else coroutineScope {
                listOf(async { FriendsRemote.read("social/$friend/summary") }, async { FriendsRemote.read("social/$friend/titles") }).awaitAll()
            }
            if (uid != current) return@launch
            val error = if (reads == null) FriendsError.NETWORK else reads.firstNotNullOfOrNull { it.error }
            if (error == null && reads != null) {
                val titles = withContext(Dispatchers.Default) { SocialCodec.titles(reads[1].value) }
                if (uid != current) return@launch
                profileTimes[friend] = System.currentTimeMillis()
                _profiles.value = _profiles.value + (friend to FriendProfile(SocialCodec.summary(reads[0].value), titles))
            }
            // Arkadaşlık bu arada bittiyse listeden de düşer.
            if (error == FriendsError.DENIED) refresh(force = true)
            _profileLoad.value = LoadState(error = error)
        }
    }

    /** Detayı açılan yapımın arkadaşlardaki kayıtları. */
    fun loadTitle(key: String) {
        val current = uid ?: return
        if (!_account.value.isOn || System.currentTimeMillis() - (titleTimes[key] ?: 0L) < REFRESH_MS) return
        titleTimes[key] = System.currentTimeMillis()
        scope.launch {
            if (!_data.value.loaded) refresh()
            val people = withTimeoutOrNull(20_000) { _data.first { it.loaded } }?.people
            if (people == null || uid != current) {
                titleTimes.remove(key)
                return@launch
            }
            val found = coroutineScope {
                people.map { person -> async { person.uid to FriendsRemote.read("social/${person.uid}/titles/$key") } }.awaitAll()
            }
            if (uid != current) return@launch
            if (found.any { it.second.error == FriendsError.NETWORK }) titleTimes.remove(key)
            _titles.value = _titles.value + (key to found.mapNotNull { (friend, read) -> SocialCodec.title(read.value)?.let { friend to it } }.toMap())
        }
    }

    /** Ekranda açılan sezonun bölüm sayısı; çizgi ve kopya bunu kullanır. */
    fun noteSeason(tvId: Int, season: Int, count: Int) {
        val key = SocialCopyRules.countKey(tvId, season)
        if (uid != null && season > 0 && count > 0 && _counts.value[key] != count) _counts.value = _counts.value + (key to count)
    }

    /** "Kim nerede" çizgisi için bölüm sayısı bilinmeyen sezonu TMDB'den okur. */
    suspend fun loadCount(tvId: Int, season: Int) {
        if (SocialCopyRules.countKey(tvId, season) in _counts.value) return
        media.getTvSeasonDetails(tvId, season)?.episodes?.mapNotNull { it.episodeNumber }?.maxOrNull()?.let { noteSeason(tvId, season, it) }
    }

    // --- Kopyanın ve hareketlerin yazılması ---

    private fun cachedSettings(current: String): FriendSettings = try {
        gson.fromJson(prefs.getString(AccountKeys.friendSettings(current), null), FriendSettings::class.java) ?: FriendSettings()
    } catch (e: Exception) {
        FriendSettings()
    }

    private fun sharesActivity(): Boolean = _account.value.settings.on

    private fun readChanges(current: String): List<ManualChange> = try {
        gson.fromJson<List<ManualChange>>(prefs.getString(AccountKeys.friendChanges(current), null), object : TypeToken<List<ManualChange>>() {}.type).orEmpty()
    } catch (e: Exception) {
        emptyList()
    }

    private fun addChange(current: String, change: ManualChange) {
        saveChanges(current, (changes.value + change).takeLast(MAX_CHANGES))
        newChange.value++
    }

    private fun saveChanges(current: String, list: List<ManualChange>) {
        prefs.edit().apply { if (list.isEmpty()) remove(AccountKeys.friendChanges(current)) else putString(AccountKeys.friendChanges(current), gson.toJson(list)) }.apply()
        changes.value = list
    }

    private suspend fun publishLoop(current: String) {
        listen("social/$current") { snapshot ->
            val raw = snapshot.value as? Map<*, *>
            scope.launch {
                val (copy, activity) = withContext(Dispatchers.Default) {
                    SocialCopy(SocialCodec.summary(raw?.get("summary")), SocialCodec.watching(raw?.get("watching")), SocialCodec.titles(raw?.get("titles"))) to SocialCodec.activity(raw?.get("activity"))
                }
                if (uid != current || !_account.value.isOn) return@launch
                cloudActivity.value = activity
                cloudCopy.value = copy
                pruneLikesSeen(current)
            }
        }
        combine(
            listOf(media.myList, media.favorites, _account.map { Triple(it.settings, it.hidden.keys, it.status) }.distinctUntilChanged(), cloudCopy.map { it != null }.distinctUntilChanged(), newChange)
        ) { it }.collectLatest {
            // Başka cihazdan gelen değişikliği o cihaz da yazar; burada biraz beklenir ki iki kez yazılmasın.
            delay(if (localChange || changes.value.isNotEmpty()) LOCAL_WAIT_MS else REMOTE_WAIT_MS)
            media.isDataLoaded.first { it }
            connected.first { it }
            while (media.hasPendingLists(current)) delay(1_000)
            var wait = 5_000L
            while (!publish(current)) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(5 * 60_000L)
                connected.first { it }
            }
            localChange = false
        }
    }

    /** Yazılacak bir şey kalmadıysa true. */
    private suspend fun publish(current: String): Boolean = writing.withLock {
        val account = _account.value
        if (uid != current || !account.isOn || media.isDeletionBlocked(current)) return true
        val cloud = cloudCopy.value ?: return false
        val known = cloud.watching.entries.mapNotNull { (key, show) ->
            val (id, _) = SocialKeys.parse(key) ?: return@mapNotNull null
            show.count?.let { SocialCopyRules.countKey(id, show.season) to it }
        }.toMap() + _counts.value
        suspend fun build(counts: Map<String, Int>) = withContext(Dispatchers.Default) {
            SocialCopyRules.build(media.myList.value, media.favorites.value, account.settings, account.hidden.keys, counts, now)
        }
        val missing = SocialCopyRules.missingCounts(build(known))
        for (chunk in missing.chunked(4)) coroutineScope { chunk.forEach { (id, season) -> launch { loadCount(id, season) } } }
        val counts = known + _counts.value
        val wanted = build(counts)
        val updates = withContext(Dispatchers.Default) { SocialCopyRules.diff(cloud, wanted) }.filterKeys { it !in refused }.entries.map { "social/$current/${it.key}" to it.value }
        for (chunk in updates.chunked(CHUNK)) if (!writeCopy(current, chunk)) return false
        flushChanges(current, account, counts)
    }

    /** Reddedilen parça bölünerek denenir; tek bir bozuk kayıt kalanların yazılmasını engellemesin. */
    private suspend fun writeCopy(current: String, updates: List<Pair<String, Any?>>): Boolean {
        when (FriendsRemote.write(updates.toMap(), timeoutMs = null)) {
            null -> return true
            FriendsError.NETWORK -> return false
            FriendsError.DENIED -> Unit
        }
        if (uid != current || !_account.value.isOn) return true
        if (updates.size == 1) {
            Log.w(TAG, "Kopya kaydı reddedildi")
            refused += updates[0].first.removePrefix("social/$current/")
            return true
        }
        return updates.chunked((updates.size + 1) / 2).all { writeCopy(current, it) }
    }

    private suspend fun flushChanges(current: String, account: FriendsAccount, counts: Map<String, Int>): Boolean {
        val sending = changes.value
        val stale = cloudActivity.value.values.any { it.at <= now - ActivityRules.KEEP_MS }
        if (sending.isEmpty() && !stale) return true
        for ((id, season) in sending.flatMap { change -> SocialKeys.parse(change.key)?.let { key -> change.added.map { key.first to it.season } }.orEmpty() }.distinct()) loadCount(id, season)
        val known = counts + _counts.value
        val ready = sending.map { it.copy(finishedSeason = ActivityRules.finishedSeason(it, findOwn(it.key, media.myList.value, media.favorites.value), known)) }
        var removed = emptySet<String>()
        val result = suspendCancellableCoroutine<DatabaseError?> { continuation ->
            db.getReference("social/$current/activity").runTransaction(object : Transaction.Handler {
                override fun doTransaction(data: MutableData): Transaction.Result {
                    val before = SocialCodec.activity(data.value)
                    val after = ActivityRules.apply(before, ready, account.settings, account.hidden.keys, now)
                    removed = before.keys - after.keys
                    data.value = after.mapValues { SocialCodec.write(it.value) }.ifEmpty { null }
                    return Transaction.success(data)
                }

                override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                    if (continuation.isActive) continuation.resume(error)
                }
            }, false)
        }
        if (result != null && result.code != DatabaseError.PERMISSION_DENIED) return false
        if (uid != current) return true
        if (result != null) Log.w(TAG, "Hareketler reddedildi")
        saveChanges(current, changes.value.drop(sending.size))
        if (result == null && removed.isNotEmpty()) FriendsRemote.write(removed.associate { "likes/$current/$it" to null })
        return true
    }

    private companion object {
        const val TAG = "Friends"
        const val REFRESH_MS = 5 * 60_000L
        const val LOCAL_WAIT_MS = 1_500L
        const val REMOTE_WAIT_MS = 8_000L
        const val CHUNK = 200
        const val MAX_CHANGES = 300
    }
}
