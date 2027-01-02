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
import com.kaan.watchlist.domain.friends.DeckBuilder
import com.kaan.watchlist.domain.friends.DeckCard
import com.kaan.watchlist.domain.friends.DeckResult
import com.kaan.watchlist.domain.friends.RoundInfo
import com.kaan.watchlist.domain.friends.RoundRules
import com.kaan.watchlist.domain.friends.RoundState
import com.kaan.watchlist.domain.friends.RoundStep
import com.kaan.watchlist.domain.friends.SocialCodec
import com.kaan.watchlist.domain.model.PickChoices
import com.kaan.watchlist.domain.model.PickData
import com.kaan.watchlist.util.AlarmTime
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Arkadaş seçme penceresindeki bir arkadaşın turu. [step] null: süren tur yok. [blocked]: okunamıyor. */
data class RoundPeek(val step: RoundStep?, val at: Long = 0, val blocked: Boolean = false)

sealed class RoundPage {
    object Loading : RoundPage()
    /** Yeni deste hazırlanıyor. */
    object Building : RoundPage()
    data class Open(val state: RoundState) : RoundPage()
    /** Seçimlere uyan yeterli yapım yok. */
    object TooFew : RoundPage()
    object Offline : RoundPage()
    object Unavailable : RoundPage()
    /** Tur, sayfa açıkken silindi: arkadaşlık bitti veya özellik kapandı. */
    object Gone : RoundPage()
}

/**
 * Arkadaşınla seç. Turun durumu yalnızca ilgili sayfalar açılınca ve en az [REFRESH_MS] arayla okunur; açık tur canlı dinlenir ve sayfadan
 * çıkınca bırakılır. Arkadaşın cevabı hiçbir zaman okunmaz: "Olur" diyen cihaz eşleşmeyi yazmayı dener, sunucu yalnızca iki cevap da
 * "Olur" ise kabul eder.
 */
class RoundRepository(context: Context, private val media: MediaRepository, private val friends: FriendsRepository, private val source: PickData) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val db get() = FirebaseDatabase.getInstance()

    private val _peeks = MutableStateFlow<Map<String, RoundPeek>>(emptyMap())
    /** Arkadaşların turları; okunmadıysa boş. */
    val peeks: StateFlow<Map<String, RoundPeek>> = _peeks.asStateFlow()
    private val _peekLoad = MutableStateFlow(LoadState())
    val peekLoad: StateFlow<LoadState> = _peekLoad.asStateFlow()
    private val _page = MutableStateFlow<RoundPage>(RoundPage.Loading)
    val page: StateFlow<RoundPage> = _page.asStateFlow()

    private var uid: String? = null
    private var peekedAt = 0L
    private var peekJob: Job? = null

    /** Turu gösteren sayfa. */
    private var holder: Any? = null
    private var friend: String? = null
    private var choices = PickChoices()
    private var work: Job? = null
    private val listeners = mutableListOf<Pair<String, ValueEventListener>>()
    private var info: RoundInfo? = null
    private var deck: List<DeckCard>? = null
    private var votes: Map<String, Boolean>? = null
    private var friendSeen: Int? = null
    private var matches: Map<String, Long>? = null
    /** Bu açılışta eşleşmesi yeniden denenmiş yapımlar. */
    private val retried = mutableSetOf<String>()

    init {
        scope.launch {
            media.activeAccount.collect {
                if (it == uid) return@collect
                leave()
                uid = it
                _peeks.value = emptyMap()
                _peekLoad.value = LoadState()
                peekJob?.cancel()
                peekedAt = 0L
            }
        }
    }

    fun shutdown() {
        leave()
        scope.cancel()
    }

    // --- Durumlar ---

    /** "Ne izlesem?" sayfası ve arkadaş seçme penceresi açılınca çağrılır. */
    fun refresh(force: Boolean = false) {
        val current = uid ?: return
        if (peekJob?.isActive == true && !force) return
        if (!force && System.currentTimeMillis() - peekedAt < REFRESH_MS) return
        peekJob?.cancel()
        friends.refresh()
        peekJob = scope.launch {
            _peekLoad.value = LoadState(loading = true)
            val people = withTimeoutOrNull(20_000) { friends.data.first { it.loaded } }?.people
            if (uid != current) return@launch
            if (people == null) {
                _peekLoad.value = LoadState(error = if (friends.account.value.status == FriendsStatus.OFF) null else FriendsError.NETWORK)
                return@launch
            }
            val found = coroutineScope { people.map { person -> async { person.uid to peek(current, person.uid, person.since) } }.awaitAll() }
            if (uid != current) return@launch
            val failed = found.any { it.second == null }
            // Okunamayanın son bilinen hali kalır.
            _peeks.value = found.mapNotNull { (id, peek) -> (peek ?: _peeks.value[id])?.let { id to it } }.toMap()
            if (!failed) peekedAt = System.currentTimeMillis()
            _peekLoad.value = LoadState(error = if (failed) FriendsError.NETWORK else null)
        }
    }

    private suspend fun peek(me: String, other: String, since: Long): RoundPeek? {
        val path = RoundRules.path(me, other)
        val read = FriendsRemote.read("$path/round")
        if (read.error == FriendsError.NETWORK) return null
        if (read.error == FriendsError.DENIED) return RoundPeek(null, blocked = true)
        val info = RoundRules.info(read.value)?.takeIf { RoundRules.isCurrent(it, since) } ?: return RoundPeek(null)
        val seen = FriendsRemote.read("$path/seen/${info.id}")
        if (!seen.ok) return null
        fun count(of: String) = (seen.map[of] as? Number)?.toInt() ?: 0
        return RoundPeek(RoundRules.step(info, me, count(me), count(other)), info.at)
    }

    // --- Açık tur ---

    /** Süren turu açar, yoksa [with] seçimleriyle yenisini kurar. Aynı arkadaşın turu zaten açıksa bir şey yapmaz. */
    fun open(other: String, with: PickChoices, by: Any) {
        holder = by
        if (friend == other) return
        leave()
        friend = other
        choices = with
        load(createIfMissing = true)
    }

    fun retry() {
        if (friend != null) load(createIfMissing = true)
    }

    /** Ekrandan çıkıldı: canlı dinleme biter, verilmiş cevapların gönderimi sürer. [by] yerini yeni açılan sayfaya bıraktıysa bir şey olmaz. */
    fun close(by: Any) {
        if (holder === by) leave()
    }

    private fun leave() {
        unlisten()
        work?.cancel()
        friend = null
        _page.value = RoundPage.Loading
    }

    private fun unlisten() {
        listeners.forEach { (path, listener) -> db.getReference(path).removeEventListener(listener) }
        listeners.clear()
        info = null
        forgetRound()
    }

    private fun forgetRound() {
        deck = null
        votes = null
        friendSeen = null
        matches = null
        retried.clear()
    }

    private fun load(createIfMissing: Boolean) {
        unlisten()
        work?.cancel()
        _page.value = RoundPage.Loading
        work = scope.launch {
            val me = uid ?: return@launch
            val other = friend ?: return@launch
            if (withTimeoutOrNull(CONNECT_MS) { friends.online.first { it } } == null) return@launch show(RoundPage.Offline)
            val read = FriendsRemote.read("${RoundRules.path(me, other)}/round")
            if (read.error != null) return@launch show(if (read.error == FriendsError.NETWORK) RoundPage.Offline else RoundPage.Unavailable)
            val found = RoundRules.info(read.value)
            if (found != null && RoundRules.isCurrent(found, friends.data.value.person(other)?.since ?: 0L)) return@launch listenRound(me, other)
            if (createIfMissing) build(me, other, found?.id) else show(RoundPage.Gone)
        }
    }

    /** Süren turun yerine yenisini kurar. */
    fun startNew() {
        val me = uid ?: return
        val other = friend ?: return
        val previous = info?.id
        unlisten()
        work?.cancel()
        work = scope.launch { build(me, other, previous) }
    }

    private fun show(page: RoundPage) {
        _page.value = page
    }

    private suspend fun build(me: String, other: String, previous: String?) {
        show(RoundPage.Building)
        if (!friends.online.value) return show(RoundPage.Offline)
        media.isDataLoaded.first { it }
        val theirs = FriendsRemote.read("social/$other/titles")
        if (theirs.error == FriendsError.NETWORK) return show(RoundPage.Offline)
        val done = SocialCodec.titles(theirs.value).filterValues { it.done }.keys
        val result = DeckBuilder(choices, source, AlarmTime.today()).build(media.myList.value, media.favorites.value, friends.account.value.hidden.keys, done)
        if (friend != other) return
        val cards = when (result) {
            DeckResult.TooFew -> return show(RoundPage.TooFew)
            DeckResult.Offline -> return show(RoundPage.Offline)
            // Deste hazırlanırken gizlenen yapım da girmez; kural da böyle bir desteyi bütünüyle reddeder.
            is DeckResult.Ready -> result.cards.filter { it.key !in friends.account.value.hidden }
        }
        if (cards.size < RoundRules.MIN_DECK) return show(RoundPage.TooFew)
        val path = RoundRules.path(me, other)
        when (FriendsRemote.write(mapOf(path to RoundRules.write(RoundRules.newId(), previous, me, cards, ServerValue.TIMESTAMP)))) {
            null -> listenRound(me, other)
            FriendsError.NETWORK -> show(RoundPage.Offline)
            FriendsError.DENIED -> {
                // Arkadaş aynı anda kendi turunu kurduysa o geçerlidir.
                val there = RoundRules.info(FriendsRemote.read("$path/round").value)
                if (there != null && there.id != previous) listenRound(me, other) else show(RoundPage.Unavailable)
            }
        }
    }

    private fun listen(path: String, onData: (Any?) -> Unit) {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = onData(snapshot.value)
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Dinleme kapandı: ${error.message}")
                if (listeners.any { it.second === this }) {
                    unlisten()
                    show(RoundPage.Gone)
                }
            }
        }
        listeners += path to listener
        db.getReference(path).addValueEventListener(listener)
    }

    private fun listenRound(me: String, other: String) {
        if (friend != other || uid != me) return
        val path = RoundRules.path(me, other)
        listen("$path/round") { value ->
            val found = RoundRules.info(value)
            if (found == null) {
                unlisten()
                return@listen show(RoundPage.Gone)
            }
            if (found.id == info?.id) return@listen
            // Arkadaş yeni tur başlattı: eskisinin dinleyicileri kalkar.
            listeners.filter { it.first != "$path/round" }.forEach { (old, listener) ->
                db.getReference(old).removeEventListener(listener)
                listeners.removeAll { it.second === listener }
            }
            forgetRound()
            info = found
            show(RoundPage.Loading)
            val id = found.id
            listen("$path/deck") { raw -> if (info?.id == id) { deck = RoundRules.deck(raw); publish() } }
            listen("$path/votes/$id/$me") { raw -> if (info?.id == id) { votes = RoundRules.votes(raw); publish() } }
            listen("$path/seen/$id") { raw -> if (info?.id == id) { friendSeen = ((raw as? Map<*, *>)?.get(other) as? Number)?.toInt() ?: 0; publish() } }
            listen("$path/matches/$id") { raw -> if (info?.id == id) { matches = RoundRules.times(raw); publish() } }
        }
    }

    private fun publish() {
        val cards = deck ?: return
        // Yeni tur yazılırken eski destenin silinmiş hali bir an görünebilir.
        if (cards.isEmpty()) return
        val state = RoundState(info ?: return, cards, votes ?: return, friendSeen ?: return, matches ?: return)
        show(RoundPage.Open(state))
        notePeek(state)
        // Cihaz "Olur" ile eşleşme arasında kapanmış olabilir; tur her açıldığında bir kez daha denenir.
        if (retried.isEmpty()) {
            retried += "opened"
            val me = uid ?: return
            val other = friend ?: return
            scope.launch { state.unmatched.forEach { tryMatch(RoundRules.path(me, other), state.info.id, it) } }
        }
    }

    /** Pencerelerdeki durum yeniden okunmadan güncel kalır. */
    private fun notePeek(state: RoundState) {
        val step = RoundRules.step(state.info, uid ?: return, state.votes.size, state.friendSeen)
        _peeks.value = _peeks.value + ((friend ?: return) to RoundPeek(step, state.info.at))
    }

    /** Cevap hemen görünür; bağlantı yoksa gelince gider. Ekrandan çıkılsa da gönderim sürer. */
    fun vote(key: String, yes: Boolean) {
        val me = uid ?: return
        val other = friend ?: return
        val state = (_page.value as? RoundPage.Open)?.state ?: return
        if (key in state.votes || state.deck.none { it.key == key }) return
        val path = RoundRules.path(me, other)
        val round = state.info.id
        scope.launch {
            val updates = mapOf("$path/votes/$round/$me/$key" to yes, "$path/seen/$round/$me" to state.votes.size + 1)
            // Başka bir yazmanın iptali bunu da sıradan düşürebilir; kabul veya ret gelene kadar yeniden gönderilir.
            while (true) {
                when (FriendsRemote.write(updates, timeoutMs = null)) {
                    // Ret, önceki denemenin yerine ulaştığı anlamına da gelebilir; eşleşmeyi yine sunucu değerlendirir.
                    null, FriendsError.DENIED -> break
                    FriendsError.NETWORK -> delay(1_000)
                }
                if (uid != me) return@launch
            }
            if (yes) tryMatch(path, round, key)
        }
    }

    /**
     * Ret olağandır: arkadaş henüz bakmamış veya "Olmaz" demiştir. Hangisi olduğu bilinmez. Yerel olay üretmeyen işlem kullanılır, yoksa
     * yanıt gelene kadar ekranda yanlış bir eşleşme belirirdi.
     */
    private fun tryMatch(path: String, round: String, key: String) {
        db.getReference("$path/matches/$round/$key").runTransaction(object : Transaction.Handler {
            override fun doTransaction(data: MutableData): Transaction.Result {
                if (data.value != null) return Transaction.abort()
                data.value = ServerValue.TIMESTAMP
                return Transaction.success(data)
            }

            override fun onComplete(error: DatabaseError?, committed: Boolean, snapshot: DataSnapshot?) {
                // Bağlantı hatasında tur yeniden açılınca denenir.
                if (error != null && error.code != DatabaseError.PERMISSION_DENIED) Log.w(TAG, "Eşleşme gönderilemedi: ${error.message}")
            }
        }, false)
    }

    // --- Kendiliğinden açılan eşleşmeler ---

    /** Bu cihazda henüz gösterilmemiş eşleşmelerin en yenisi. */
    fun unseenMatch(state: RoundState): DeckCard? {
        val me = uid ?: return null
        val other = friend ?: return null
        val shown = prefs.getStringSet(AccountKeys.roundMatches(me), null).orEmpty()
        return state.matched.firstOrNull { RoundRules.shownKey(other, state.info.id, it.key) !in shown }
    }

    fun markShown(state: RoundState) {
        val me = uid ?: return
        val other = friend ?: return
        val old = prefs.getStringSet(AccountKeys.roundMatches(me), null).orEmpty()
        val new = RoundRules.pruneShown(old, other, state.info.id) + state.matched.map { RoundRules.shownKey(other, state.info.id, it.key) }
        if (new != old) prefs.edit().putStringSet(AccountKeys.roundMatches(me), new).apply()
    }

    private companion object {
        const val TAG = "Together"
        const val REFRESH_MS = 5 * 60_000L
        const val CONNECT_MS = 6_000L
    }
}
