package com.kaan.watchlist.domain.model

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

enum class PickTime(val maxMinutes: Int?) { ONE_HOUR(70), TWO_HOURS(130), ANY(null) }

enum class PickKind {
    MOVIE, TV, BOTH;

    fun fits(type: MediaType) = this == BOTH || name == type.name
}

/** [tmdbId]: TMDB'nin Türkiye platform listesindeki numara; Play'in numarası yoktur. */
enum class PickPlatform(val tmdbId: Int?) { NETFLIX(8), PRIME(119), DISNEY(337), HBO(1899), PLAY(null) }

enum class PickSource { LIST, NEW }

/** "Ne izlesem?" seçimleri. [platforms] boşsa "Fark etmez". */
data class PickChoices(
    val time: PickTime = PickTime.TWO_HOURS,
    val kind: PickKind = PickKind.BOTH,
    val platforms: Set<PickPlatform> = emptySet(),
    val source: PickSource = PickSource.LIST
) {
    /** Aranacak platformlar; Play seçiliyse platform elemesi yapılmaz. */
    val providerIds: Set<Int> get() = if (PickPlatform.PLAY in platforms) emptySet() else platforms.mapNotNullTo(mutableSetOf()) { it.tmdbId }

    /** null: "Fark etmez", diğerlerini kaldırır. */
    fun toggle(platform: PickPlatform?): PickChoices = copy(
        platforms = when (platform) {
            null -> emptySet()
            in platforms -> platforms - platform
            else -> platforms + platform
        }
    )

    /** Play kaldırıldıysa eski seçim sessizce elemeyi kapatmasın. */
    fun withPlay(installed: Boolean): PickChoices = if (installed) this else copy(platforms = platforms - PickPlatform.PLAY)

    fun encode(): String = listOf(time.name, kind.name, platforms.sorted().joinToString(","), source.name).joinToString("|")

    companion object {
        fun decode(text: String?): PickChoices {
            val parts = text?.split("|")?.takeIf { it.size == 4 } ?: return PickChoices()
            val default = PickChoices()
            return PickChoices(
                PickTime.entries.find { it.name == parts[0] } ?: default.time,
                PickKind.entries.find { it.name == parts[1] } ?: default.kind,
                parts[2].split(",").mapNotNullTo(mutableSetOf()) { name -> PickPlatform.entries.find { it.name == name } },
                PickSource.entries.find { it.name == parts[3] } ?: default.source
            )
        }
    }
}

/** Uygun yapım yokken hangi adımda kalmadığı; sıralama elemenin sırasıdır. */
enum class PickBlock { LIST_EMPTY, KIND, RELEASE, TIME, PLATFORM }

sealed class PickResult {
    /** [minutes]: filmin veya bir bölümün süresi; bilinmiyorsa null. */
    data class Found(val item: MediaItem, val minutes: Int?) : PickResult()
    data class Nothing(val block: PickBlock) : PickResult()
    /** Uygun yapımların hepsi bu oturumda gösterildi. */
    object AllSeen : PickResult()
    object Offline : PickResult()
}

data class PickPage(val items: List<MediaItem>, val totalPages: Int)

/** Seçim için gereken bilgiler. Ağ hatasında null döner. */
interface PickData {
    suspend fun details(item: MediaItem): MediaItem?
    /** Dizinin kendi kaydında süre yoksa bölümlerinden bulunan süre; orada da yoksa 0. */
    suspend fun episodeMinutes(item: MediaItem): Int?
    suspend fun hasNextEpisode(item: MediaItem): Boolean?
    /** Türkiye'de üyelikle izlenebildiği platformların numaraları. */
    suspend fun providers(key: MediaKey): Set<Int>?
    suspend fun discover(type: MediaType, choices: PickChoices, page: Int): PickPage?
}

/**
 * Seçimlere uyan yapımı bulur. Karışık sırayla dörder dörder bakar, uygun yapım bulununca durur; aynı dörtlüden çıkan diğer
 * uygunlar "Başka" için bekletilir. Android'siz, birim testli.
 */
class Picker(
    private val choices: PickChoices,
    private val data: PickData,
    private val today: String,
    /** Bu oturumda gösterilenler; seçimler değişse de geçerlidir. */
    private val seen: Set<MediaKey>,
    private val random: Random = Random.Default
) {
    private sealed class Check {
        data class Fits(val found: PickResult.Found) : Check()
        data class Out(val block: PickBlock) : Check()
        object Failed : Check()
    }

    private val ready = ArrayDeque<PickResult.Found>()
    private val checked = mutableSetOf<MediaKey>()
    private val pages = mutableMapOf<MediaType, MutableList<Int>>()
    /** Keşif sayfalarından öneri çıkınca bakılmadan kalanlar; sayfalar bitince onlara da bakılır. */
    private val rest = mutableListOf<MediaItem>()
    private var block = PickBlock.LIST_EMPTY
    private var failed = false

    /** [list]: izlenecekler listesinin güncel hali; [known]: yeni öneride çıkarılacak bütün kayıtlar. */
    suspend fun next(list: List<MediaItem>, known: List<MediaItem>): PickResult {
        while (ready.isNotEmpty()) {
            val found = ready.removeFirst()
            val valid = if (choices.source == PickSource.LIST) list.findMedia(found.item.id, found.item.type)?.isWatched == false else !known.hasMedia(found.item.id, found.item.type)
            if (valid && found.item.mediaKey !in seen) return found
        }
        failed = false
        return if (choices.source == PickSource.LIST) fromList(list) else fromDiscover(known)
    }

    /** Uyan yapımlardan en çok [limit] tanesi; her yapıma bir kez bakılır. */
    suspend fun collect(items: List<MediaItem>, limit: Int): List<PickResult.Found> {
        val found = mutableListOf<PickResult.Found>()
        for (chunk in items.shuffled(random).chunked(CHUNK)) {
            if (found.size >= limit) break
            found += check(chunk).filterIsInstance<Check.Fits>().map { it.found }
        }
        return found.take(limit)
    }

    private suspend fun fromList(list: List<MediaItem>): PickResult {
        block = PickBlock.LIST_EMPTY
        val waiting = list.filter { !it.isWatched }.distinctBy { it.mediaKey }
        if (waiting.isEmpty()) return PickResult.Nothing(PickBlock.LIST_EMPTY)
        val fitting = waiting.filter { choices.kind.fits(it.type) }
        if (fitting.isEmpty()) return PickResult.Nothing(PickBlock.KIND)
        val (old, fresh) = fitting.partition { it.mediaKey in seen }
        search(fresh)?.let { return it }
        val lostConnection = failed
        // Gösterilenlerden uyan varsa sebep seçimler değil, hepsinin görülmüş olmasıdır.
        for (chunk in old.chunked(CHUNK)) if (check(chunk).any { it is Check.Fits }) return if (lostConnection) PickResult.Offline else PickResult.AllSeen
        return if (failed) PickResult.Offline else PickResult.Nothing(block)
    }

    private suspend fun fromDiscover(known: List<MediaItem>): PickResult {
        val types = MediaType.entries.filter { choices.kind.fits(it) }.toMutableList()
        var skippedSeen = false
        while (types.isNotEmpty()) {
            val type = types.random(random)
            val left = pages[type]
            if (left != null && left.isEmpty()) {
                types -= type
                continue
            }
            val number = left?.removeAt(0) ?: (random.nextInt(FIRST_PAGES) + 1)
            val page = data.discover(type, choices, number)
            if (page == null) {
                left?.add(0, number)
                return PickResult.Offline
            }
            if (left == null) pages[type] = (1..minOf(page.totalPages, MAX_PAGES)).filter { it != number }.shuffled(random).toMutableList()
            if (page.items.any { it.mediaKey in seen }) skippedSeen = true
            val fresh = page.items.filter { it.mediaKey !in seen && it.mediaKey !in checked && !known.hasMedia(it.id, it.type) }
            search(fresh)?.let { found ->
                rest += fresh.filter { it.mediaKey !in checked }
                return found
            }
            if (failed) return PickResult.Offline
        }
        val left = rest.filter { it.mediaKey !in seen && it.mediaKey !in checked && !known.hasMedia(it.id, it.type) }.distinctBy { it.mediaKey }
        search(left)?.let { return it }
        if (failed) return PickResult.Offline
        return if (skippedSeen || seen.any { it in checked }) PickResult.AllSeen
        else PickResult.Nothing(if (choices.providerIds.isNotEmpty()) PickBlock.PLATFORM else PickBlock.TIME)
    }

    private suspend fun search(items: List<MediaItem>): PickResult.Found? {
        for (chunk in items.shuffled(random).chunked(CHUNK)) {
            val results = check(chunk)
            checked += chunk.map { it.mediaKey }
            val fits = results.filterIsInstance<Check.Fits>().map { it.found }
            if (fits.isEmpty()) continue
            ready += fits.drop(1)
            return fits.first()
        }
        return null
    }

    private suspend fun check(chunk: List<MediaItem>): List<Check> = coroutineScope { chunk.map { async { check(it) } }.awaitAll() }.onEach {
        if (it is Check.Out && it.block > block) block = it.block
        if (it is Check.Failed) failed = true
    }

    private suspend fun check(start: MediaItem): Check {
        var item = start
        var tried = false
        var offline = false
        suspend fun load() {
            if (tried) return
            tried = true
            data.details(item)?.let { item = it } ?: run { offline = true }
        }

        if (item.type == MediaType.MOVIE) {
            if (Days.parse(item.releaseDate) == null) load()
            val out = Days.until(item.releaseDate, today)?.let { it <= 0 } ?: (item.year.isNotBlank() && item.year < today.take(4))
            if (!out) return if (offline && item.year.isBlank()) Check.Failed else Check.Out(PickBlock.RELEASE)
        }

        var minutes = minutesOf(item)
        if (choices.time.maxMinutes != null) {
            if (minutes == null) {
                load()
                minutes = minutesOf(item)
            }
            if (minutes == null && item.type == MediaType.TV) {
                val found = data.episodeMinutes(item)
                if (found == null) offline = true
                minutes = found?.takeIf { it > 0 }
            }
            if (minutes == null) return if (offline) Check.Failed else Check.Out(PickBlock.TIME)
            if (minutes > choices.time.maxMinutes) return Check.Out(PickBlock.TIME)
        }

        if (item.type == MediaType.TV && choices.source == PickSource.LIST && !(data.hasNextEpisode(item) ?: knownToBeAired(item))) return Check.Out(PickBlock.RELEASE)

        if (choices.providerIds.isNotEmpty()) {
            val providers = data.providers(item.mediaKey) ?: return Check.Failed
            if (providers.none { it in choices.providerIds }) return Check.Out(PickBlock.PLATFORM)
        }
        if (item.genres.isEmpty() || item.backdropPath.isNullOrBlank()) load()
        return Check.Fits(PickResult.Found(item, minutes ?: minutesOf(item)))
    }

    /** İnternet yokken: kayıttaki son yayınlanan bölüm izlenmemişse izlenecek bölüm vardır. */
    private fun knownToBeAired(item: MediaItem): Boolean {
        val season = item.lastAiredSeason ?: return false
        val episode = item.lastAiredEpisode ?: return false
        return "S${season}_E$episode" !in item.watchedEpisodes && (item.lastAiredDate == null || NextEpisodeRules.isAired(item.lastAiredDate, today))
    }

    companion object {
        const val CHUNK = 4
        private const val FIRST_PAGES = 3
        private const val MAX_PAGES = 20

        fun minutesOf(item: MediaItem): Int? = (if (item.type == MediaType.TV) item.episodeRuntime else item.runtime)?.takeIf { it > 0 }
    }
}

/** Yapımın listede ne zamandır beklediği; bir haftadan azsa söylenmez. */
sealed class PickWait {
    data class Weeks(val count: Int) : PickWait()
    data class Months(val count: Int) : PickWait()
    data class Years(val count: Int) : PickWait()

    companion object {
        fun of(addedAt: Long?, now: Long): PickWait? {
            val days = ((now - (addedAt?.takeIf { it > 0 } ?: return null)) / 86_400_000L).toInt()
            return when {
                days < 7 -> null
                days < 30 -> Weeks(days / 7)
                days < 365 -> Months(days / 30)
                else -> Years(days / 365)
            }
        }
    }
}
