package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PickChoices
import com.kaan.watchlist.domain.model.PickData
import com.kaan.watchlist.domain.model.PickResult
import com.kaan.watchlist.domain.model.PickSource
import com.kaan.watchlist.domain.model.Picker
import com.kaan.watchlist.domain.model.mediaKey
import java.security.SecureRandom
import kotlin.random.Random

/** Destedeki yapım. Hangisinin başlatanın listesinden geldiği hiçbir yerde tutulmaz. */
data class DeckCard(val key: String, val title: String, val poster: String?, val year: Int?, val minutes: Int?, val order: Int)

data class RoundInfo(val id: String, val by: String, val at: Long, val size: Int)

/** Turun kullanıcıya göre durumu. [INVITED]: arkadaşı başlattı, kullanıcı henüz hiç bakmadı. */
enum class RoundStep { INVITED, CONTINUE, WAITING, FINISHED }

/** Açık turun son okunan hali. [votes] yalnız kullanıcının kendi cevaplarıdır; arkadaşınınki sunucudan da okunamaz. */
data class RoundState(
    val info: RoundInfo,
    val deck: List<DeckCard>,
    val votes: Map<String, Boolean> = emptyMap(),
    val friendSeen: Int = 0,
    /** Yapım -> eşleşme anı. */
    val matches: Map<String, Long> = emptyMap()
) {
    val next: DeckCard? get() = deck.firstOrNull { it.key !in votes }
    val upcoming: List<DeckCard> get() = deck.filter { it.key !in votes }
    val isFriendDone: Boolean get() = friendSeen >= deck.size
    /** Yeni eşleşme önde. */
    val matched: List<DeckCard> get() = deck.filter { it.key in matches }.sortedByDescending { matches[it.key] }
    /** "Olur" denmiş, eşleşmesi yazılmamış yapımlar; tur açılınca bir kez daha denenir. */
    val unmatched: List<String> get() = votes.filter { it.value && it.key !in matches }.keys.toList()
}

/** together/{küçükUid}/{büyükUid}; aynı kurallar database.rules.json içinde de doğrulanır. */
object RoundRules {
    const val DECK = 18
    const val MIN_DECK = 6

    fun path(one: String, other: String): String = if (one < other) "together/$one/$other" else "together/$other/$one"

    fun newId(): String = "r" + ByteArray(10).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    /** Arkadaşlık bitip yeniden kurulduysa öncekinden kalmış tur sayılmaz. */
    fun isCurrent(info: RoundInfo, friendsSince: Long): Boolean = info.at >= friendsSince

    fun step(info: RoundInfo, me: String, mine: Int, theirs: Int): RoundStep = when {
        mine == 0 && info.by != me -> RoundStep.INVITED
        mine < info.size -> RoundStep.CONTINUE
        theirs < info.size -> RoundStep.WAITING
        else -> RoundStep.FINISHED
    }

    fun info(raw: Any?): RoundInfo? {
        val map = raw as? Map<*, *> ?: return null
        return RoundInfo(map["id"] as? String ?: return null, map["by"] as? String ?: return null, number(map["at"]) ?: return null, number(map["size"])?.toInt() ?: return null)
    }

    fun deck(raw: Any?): List<DeckCard> = (raw as? Map<*, *>).orEmpty().mapNotNull { (key, value) ->
        val name = (key as? String)?.takeIf { SocialKeys.parse(it) != null } ?: return@mapNotNull null
        val map = value as? Map<*, *> ?: return@mapNotNull null
        DeckCard(name, map["title"] as? String ?: return@mapNotNull null, SocialCopyRules.cleanImage(map["poster"] as? String), number(map["year"])?.toInt(), number(map["minutes"])?.toInt(), number(map["order"])?.toInt() ?: return@mapNotNull null)
    }.sortedWith(compareBy({ it.order }, { it.key }))

    fun votes(raw: Any?): Map<String, Boolean> = (raw as? Map<*, *>).orEmpty().mapNotNull { (key, value) -> (value as? Boolean)?.let { key.toString() to it } }.toMap()

    fun times(raw: Any?): Map<String, Long> = (raw as? Map<*, *>).orEmpty().mapNotNull { (key, value) -> number(value)?.let { key.toString() to it } }.toMap()

    /** Düğümün tamamı; eski turun yerine tek yazmada geçer. [previous]: görülen eski tur, [now]: sunucu zamanı. */
    fun write(id: String, previous: String?, me: String, deck: List<DeckCard>, now: Any): Map<String, Any> = mapOf(
        "round" to listOfNotNull("id" to id, previous?.let { "prev" to it }, "by" to me, "at" to now, "size" to deck.size).toMap(),
        "deck" to deck.associate { card ->
            card.key to listOfNotNull("title" to card.title, card.poster?.let { "poster" to it }, card.year?.let { "year" to it }, card.minutes?.let { "minutes" to it }, "order" to card.order).toMap()
        }
    )

    /** Kendiliğinden açılmış eşleşmelerin kaydı: "arkadaş|tur|yapım". Arkadaşın önceki turundan kalanlar düşer. */
    fun shownKey(friend: String, round: String, key: String) = "$friend|$round|$key"
    fun pruneShown(shown: Set<String>, friend: String, round: String): Set<String> = shown.filterTo(mutableSetOf()) { !it.startsWith("$friend|") || it.startsWith("$friend|$round|") }

    private fun number(value: Any?): Long? = (value as? Number)?.toLong()
}

sealed class DeckResult {
    data class Ready(val cards: List<DeckCard>) : DeckResult()
    /** Seçimlere uyan yeterli yapım yok. */
    object TooFew : DeckResult()
    object Offline : DeckResult()
}

/** Desteyi kurar. Android'siz, birim testli. */
class DeckBuilder(private val choices: PickChoices, private val data: PickData, private val today: String, private val random: Random = Random.Default) {

    /**
     * [hidden]: başlatanın arkadaşlardan gizledikleri, [friendDone]: arkadaşın bitirdikleri ("TV_1396"); ikisi de desteye girmez.
     * Başlatanın listesinden gelenler hiçbir zaman destenin yarısını aşmaz, yoksa deste onun listesini gösterirdi.
     */
    suspend fun build(myList: List<MediaItem>, favorites: List<MediaItem>, hidden: Set<String>, friendDone: Set<String>): DeckResult {
        val known = myList + favorites
        val started = known.filter { it.isWatched || it.watchedEpisodes.isNotEmpty() }.mapTo(mutableSetOf()) { it.mediaKey }
        val excluded = (hidden + friendDone).mapNotNullTo(mutableSetOf<MediaKey>()) { SocialKeys.parse(it) }
        val waiting = myList.filter { it.mediaKey !in started && it.mediaKey !in excluded && choices.kind.fits(it.type) && it.id > 0 }.distinctBy { it.mediaKey }
        val mine = Picker(choices.copy(source = PickSource.LIST), data, today, emptySet(), random).collect(waiting, RoundRules.DECK / 2)

        val fresh = mutableListOf<PickResult.Found>()
        val discover = Picker(choices.copy(source = PickSource.NEW), data, today, excluded, random)
        var offline = false
        while (fresh.size < RoundRules.DECK - mine.size) {
            val found = discover.next(emptyList(), known)
            if (found !is PickResult.Found) {
                offline = found is PickResult.Offline
                break
            }
            excluded += found.item.mediaKey
            fresh += found
        }
        val picked = (mine.take(fresh.size) + fresh).filter { SocialKeys.of(it.item.type, it.item.id) !in hidden }.shuffled(random)
        if (picked.size < RoundRules.MIN_DECK) return if (offline) DeckResult.Offline else DeckResult.TooFew
        return DeckResult.Ready(picked.mapIndexed { index, found -> card(found, index) })
    }

    /** Süresi bilinmeyen kart öbürlerinden ayrılmasın diye burada tamamlanır; yoksa nereden geldiği anlaşılabilirdi. */
    private suspend fun card(found: PickResult.Found, order: Int): DeckCard {
        val item = found.item
        val minutes = found.minutes ?: data.details(item)?.let(Picker::minutesOf) ?: (if (item.type == MediaType.TV) data.episodeMinutes(item) else null)
        return DeckCard(
            SocialKeys.of(item.type, item.id), SocialCopyRules.cleanTitle(item.title), SocialCopyRules.cleanImage(item.posterPath),
            item.year.take(4).toIntOrNull()?.takeIf { it in 1870..2200 }, minutes?.takeIf { it in 1..2000 }, order
        )
    }
}
