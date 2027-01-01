package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NOW = 1_800_000_000_000L
private val ALL = FriendSettings(on = true)

private fun eps(season: Int, range: IntRange) = range.map { EpisodeAt(season, it) }.toSet()

private fun show(id: Int = 1, seen: Set<EpisodeAt> = emptySet(), watched: Boolean = false, rating: Int? = null, at: Long = NOW - 1000, title: String = "Dizi $id") =
    MediaItem(id = id, title = title, posterPath = "/p$id.jpg", backdropPath = null, year = "", overview = "", type = MediaType.TV, isWatched = watched, userRating = rating,
        watchedEpisodes = seen.associate { "S${it.season}_E${it.episode}" to at })

private fun film(id: Int = 9, watched: Boolean = false, rating: Int? = null) =
    MediaItem(id = id, title = "Film $id", posterPath = "/f$id.jpg", backdropPath = null, year = "", overview = "", type = MediaType.MOVIE, isWatched = watched, userRating = rating)

class UsernamesTest {
    @Test fun `bicim kurali`() {
        listOf("abc", "kaan_07", "a".repeat(20)).forEach { assertTrue(it, Usernames.isValid(it)) }
        listOf("ab", "a".repeat(21), "Kaan", "1kaan", "_kaan", "çınar", "ka an", "", "kaan\n").forEach { assertFalse(it, Usernames.isValid(it)) }
    }

    @Test fun `oneri turkce harfleri sadelestirir ve hep gecerlidir`() {
        assertEquals("cagri_sisik", Usernames.suggest("Çağrı Şışık"))
        assertEquals("isil_guney", Usernames.suggest("  IŞIL   Güney "))
        assertEquals("ilker", Usernames.suggest("İlker"))
        assertEquals("kaan", Usernames.suggest("kaan@example.com"))
        assertEquals("al1", Usernames.suggest("Al"))
        assertEquals("can", Usernames.suggest("42 Can"))
        assertEquals("", Usernames.suggest("李雷"))
        listOf("Çağrı Şışık", "Al", "A".repeat(50), "42 Can", "a-b.c").forEach { assertTrue(it, Usernames.isValid(Usernames.suggest(it))) }
    }

    @Test fun `gorunen ada e-posta girmez`() {
        assertEquals("kaan", Usernames.displayName("kaan@example.com", "x"))
        assertEquals("elif", Usernames.displayName("@", "elif"))
        assertEquals("elif", Usernames.displayName(null, "elif"))
        assertEquals(40, Usernames.displayName("a".repeat(90), "x").length)
    }

    @Test fun `davet baglantisi yalniz gecerli adi verir`() {
        assertEquals("kaan", Usernames.fromInvite("watchlist://davet/kaan"))
        assertEquals("kaan", Usernames.fromInvite("watchlist://davet/kaan/"))
        listOf(null, "", "watchlist://davet/", "watchlist://davet/Kaan", "watchlist://davet/kaan?x=1", "watchlist://davet/a/b", "https://davet/kaan", "watchlist://davet/<b>")
            .forEach { assertNull(it, Usernames.fromInvite(it)) }
    }

    @Test fun `ad otuz gunde bir degisir`() {
        assertEquals(0, Usernames.daysUntilChange(null, NOW))
        assertEquals(30, Usernames.daysUntilChange(NOW, NOW))
        assertEquals(1, Usernames.daysUntilChange(NOW - 30 * DAY_MS + 1, NOW))
        assertEquals(0, Usernames.daysUntilChange(NOW - 30 * DAY_MS, NOW))
    }
}

class SocialCopyRulesTest {
    private val list = listOf(
        show(1, eps(1, 1..8) + eps(2, 1..3), rating = 9).copy(overview = "gizli not"), film(2, watched = true, rating = 8), film(3), show(4, rating = 7)
    )

    private fun build(settings: FriendSettings = ALL, hidden: Set<String> = emptySet(), favorites: List<MediaItem> = listOf(film(5))) =
        SocialCopyRules.build(list, favorites, settings, hidden, mapOf("1_2" to 10), NOW)

    @Test fun `kopya listeden uretilir, izlenecekler girmez`() {
        val copy = build()
        assertEquals(setOf("TV_1", "MOVIE_2", "TV_4", "MOVIE_5"), copy.titles.keys)
        assertEquals(SharedTitle("Dizi 1", "/p1.jpg", EpisodeAt(2, 3), rating = 9), copy.titles["TV_1"])
        assertEquals(SocialSummary(1, 11, 8.0), copy.summary)
        assertEquals(setOf("TV_1"), copy.watching.keys)
        assertEquals(10, copy.watching["TV_1"]?.count)
    }

    @Test fun `kapali secenek hic yazilmaz`() {
        val watchedOff = build(ALL.copy(watched = false))
        assertTrue(watchedOff.watching.isEmpty())
        assertNull(watchedOff.summary.watched)
        assertNull(watchedOff.summary.episodes)
        assertTrue(watchedOff.titles.values.all { it.position == null && !it.done })
        val ratingsOff = build(ALL.copy(ratings = false))
        assertNull(ratingsOff.summary.average)
        assertTrue(ratingsOff.titles.values.all { it.rating == null })
        assertFalse("TV_4" in ratingsOff.titles)
        assertFalse("MOVIE_5" in build(ALL.copy(favorites = false)).titles)
        assertEquals(SocialCopy(), build(FriendSettings(on = false)))
    }

    @Test fun `gizlenen yapim hicbir bolumde ve sayida yok`() {
        val copy = build(hidden = setOf("TV_1", "MOVIE_5"))
        assertEquals(setOf("MOVIE_2", "TV_4"), copy.titles.keys)
        assertTrue(copy.watching.isEmpty())
        assertEquals(SocialSummary(1, 0, 7.5), copy.summary)
    }

    @Test fun `listedeki baska alan yazilmaz`() = assertFalse(SocialCopyRules.diff(SocialCopy(), build()).toString().contains("gizli"))

    @Test fun `en cok yirmi dizi, en son izlenenler`() {
        val many = (1..30).map { show(it, eps(1, 1..1), at = NOW - it * 1000L) }
        val copy = SocialCopyRules.build(many, emptyList(), ALL, emptySet(), emptyMap(), NOW)
        assertEquals((1..20).map { "TV_$it" }.toSet(), copy.watching.keys)
        assertEquals(30, copy.titles.size)
        assertEquals(20, SocialCopyRules.missingCounts(copy).size)
    }

    @Test fun `yalniz degisen yazilir`() {
        val copy = build()
        assertTrue(SocialCopyRules.diff(copy, copy).isEmpty())
        val changed = copy.copy(titles = copy.titles - "TV_4" + ("MOVIE_2" to copy.titles.getValue("MOVIE_2").copy(rating = 5)))
        val diff = SocialCopyRules.diff(copy, changed)
        assertEquals(setOf("titles/TV_4", "titles/MOVIE_2"), diff.keys)
        assertNull(diff["titles/TV_4"])
    }

    @Test fun `yazilan kopya ayni okunur`() {
        val copy = build()
        val base = SocialCopy(
            SocialCodec.summary(SocialCodec.write(copy.summary)),
            SocialCodec.watching(copy.watching.mapValues { SocialCodec.write(it.value) }), SocialCodec.titles(copy.titles.mapValues { SocialCodec.write(it.value) })
        )
        assertEquals(copy, base)
    }

    @Test fun `bozuk afis yazilmaz, gelecek saat duzelir`() {
        val odd = show(1, eps(1, 1..1), at = NOW + DAY_MS).copy(posterPath = "https://x/y.jpg")
        val now = SocialCopyRules.build(listOf(odd), emptyList(), ALL, emptySet(), emptyMap(), NOW).watching.getValue("TV_1")
        assertNull(now.poster)
        assertEquals(NOW, now.at)
    }
}

class SocialCodecTest {
    @Test fun `bolumler kisa yazilir`() {
        val set = eps(2, 3..5) + EpisodeAt(2, 7) + EpisodeAt(3, 1)
        assertEquals("2x3-5,2x7,3x1", EpisodeRanges.write(set))
        assertEquals(set, EpisodeRanges.read("2x3-5,2x7,3x1"))
        assertEquals(emptySet<EpisodeAt>(), EpisodeRanges.read("bozuk,1x"))
    }

    @Test fun `cok parcali bolum listesi sinira sigar`() {
        val text = EpisodeRanges.write((1..400 step 2).map { EpisodeAt(1, it) }.toSet())
        assertTrue(text.length <= 300)
        assertTrue(text.endsWith("1x399"))
    }

    @Test fun `baskasinin bozuk kaydi atlanir`() {
        assertTrue(SocialCodec.titles(mapOf("TV_1" to "x", "X" to mapOf("title" to "a"), "TV_2" to mapOf("title" to 5), "TV_3" to null)).isEmpty())
        assertTrue(SocialCodec.activity(mapOf("20270101_TV_1" to mapOf("key" to "TV_2", "title" to "a", "at" to 1))).isEmpty())
        assertEquals(SocialSummary(), SocialCodec.summary("x"))
        assertTrue(SocialCodec.watching(listOf(1, 2)).isEmpty())
    }
}

class ActivityRulesTest {
    private val day = ActivityRules.day(NOW)
    private fun change(before: MediaItem?, after: MediaItem?, wasFav: Boolean = false, isFav: Boolean = false, at: Long = NOW, counts: Map<String, Int> = emptyMap()) =
        ActivityRules.between(before, after, wasFav, isFav, at)?.let { it.copy(finishedSeason = ActivityRules.finishedSeason(it, after, counts)) }

    private fun apply(current: Map<String, SocialActivity>, vararg changes: ManualChange?, settings: FriendSettings = ALL, hidden: Set<String> = emptySet(), now: Long = NOW) =
        ActivityRules.apply(current, changes.toList().filterNotNull(), settings, hidden, now)

    @Test fun `listeye ekleme ve ayrinti degisikligi hareket degil`() {
        assertNull(change(null, film(9)))
        assertNull(change(film(9), film(9).copy(overview = "x")))
    }

    @Test fun `ayni gunun isleri tek harekette birlesir`() {
        val a = show(1, eps(1, 1..1))
        val b = show(1, eps(1, 1..2))
        val c = b.copy(userRating = 9)
        val result = apply(emptyMap(), change(show(1), a), change(a, b, at = NOW + 1), change(b, c, at = NOW + 2), change(c, c, isFav = true, at = NOW + 3), now = NOW + 5)
        assertEquals(setOf("${day}_TV_1"), result.keys)
        val record = result.values.single()
        assertEquals(eps(1, 1..2), record.episodes)
        assertTrue(record.started && record.favorite)
        assertEquals(9, record.rating)
        assertEquals(NOW + 3, record.at)
    }

    @Test fun `geri alinan is hareketten duser`() {
        val empty = show(1)
        val one = show(1, eps(1, 1..1))
        assertTrue(apply(emptyMap(), change(empty, one), change(one, empty)).isEmpty())
        val two = show(1, eps(1, 1..2))
        assertEquals(eps(1, 1..1), apply(emptyMap(), change(empty, two), change(two, one)).values.single().episodes)
    }

    @Test fun `onceki gunun hareketi de geri alinir`() {
        val old = apply(emptyMap(), change(show(1), show(1, eps(1, 1..1)), at = NOW - DAY_MS))
        assertEquals(1, old.size)
        assertTrue(apply(old, change(show(1, eps(1, 1..1)), show(1))).isEmpty())
    }

    @Test fun `sezon bitirme`() {
        val before = show(1, eps(2, 1..9))
        val after = show(1, eps(2, 1..10))
        val done = change(before, after, counts = mapOf("1_2" to 10))
        assertEquals(2, done?.finishedSeason)
        assertNull(change(before, after)?.finishedSeason)
        val record = apply(emptyMap(), done)
        assertEquals(2, record.values.single().season)
        assertTrue(apply(record, change(after, before)).isEmpty())
    }

    @Test fun `puan degisince yenisi, silinince hareket duser`() {
        val first = apply(emptyMap(), change(film(watched = true), film(watched = true, rating = 6)))
        val second = apply(first, change(film(watched = true, rating = 6), film(watched = true, rating = 8)))
        assertEquals(8, second.values.single().rating)
        assertTrue(apply(second, change(film(watched = true, rating = 8), film(watched = true))).isEmpty())
    }

    @Test fun `listeden cikarma siler, geri alma getirir`() {
        val item = film(watched = true, rating = 8)
        val records = apply(emptyMap(), change(film(), item))
        val drop = change(item, null)!!
        assertTrue(drop.dropped)
        assertTrue(apply(records, drop).isEmpty())
        assertEquals(records, apply(emptyMap(), ManualChange("MOVIE_9", "Film 9", null, NOW, day, restored = records)))
    }

    @Test fun `kapali secenek ve gizlenen yapim harekete girmez`() {
        val work = change(film(), film(watched = true, rating = 8), isFav = true)
        assertNull(apply(emptyMap(), work, settings = ALL.copy(ratings = false)).values.single().rating)
        assertTrue(apply(emptyMap(), work, settings = ALL.copy(ratings = false, watched = false, favorites = false)).isEmpty())
        assertTrue(apply(emptyMap(), work, hidden = setOf("MOVIE_9")).isEmpty())
    }

    @Test fun `elli kayit ve otuz gun`() {
        val works = (1..60).map { change(film(it), film(it, watched = true), at = NOW - it * 1000L) }
        val kept = apply(emptyMap(), *works.toTypedArray())
        assertEquals(50, kept.size)
        assertTrue(kept.values.none { it.key == "MOVIE_60" })
        assertTrue(apply(kept, now = NOW + 31 * DAY_MS).isEmpty())
    }

    @Test fun `ayni is iki kez uygulaninca ayni kalir`() {
        val work = change(show(1), show(1, eps(1, 1..3)))
        val once = apply(emptyMap(), work)
        assertEquals(once, apply(once, work))
    }

    @Test fun `iki cihazin isleri birlesir`() {
        val phone = apply(emptyMap(), change(show(1), show(1, eps(1, 1..1))))
        val tv = apply(phone, change(show(2), show(2, eps(1, 1..1))))
        assertEquals(setOf("TV_1", "TV_2"), tv.values.map { it.key }.toSet())
    }

    @Test fun `yazilan hareket ayni okunur`() {
        val records = apply(emptyMap(), change(show(1), show(1, eps(1, 1..3), rating = 9), isFav = true))
        assertEquals(records, SocialCodec.activity(records.mapValues { SocialCodec.write(it.value) }))
    }
}

class SpoilerRulesTest {
    @Test fun `arkadas ilerideyse kilitli, o bolume gelince acilir`() {
        assertEquals(SpoilerLock.UntilEpisode(null, 6), SpoilerRules.lock(show(seen = eps(2, 1..4)), EpisodeAt(2, 6), false))
        assertNull(SpoilerRules.lock(show(seen = eps(2, 1..6)), EpisodeAt(2, 6), false))
        assertNull(SpoilerRules.lock(show(seen = eps(2, 1..7)), EpisodeAt(2, 6), false))
    }

    @Test fun `baska sezondaysa sezon da soylenir`() {
        assertEquals(SpoilerLock.UntilEpisode(3, 2), SpoilerRules.lock(show(seen = eps(2, 1..4)), EpisodeAt(3, 2), false))
        assertEquals(SpoilerLock.UntilEpisode(null, 2), SpoilerRules.lock(show(), EpisodeAt(1, 2), false))
    }

    @Test fun `filmde, bitirilmis ve bende olmayan dizide kilit yok`() {
        assertNull(SpoilerRules.lock(null, EpisodeAt(2, 6), false))
        assertNull(SpoilerRules.lock(film(), null, true))
        assertNull(SpoilerRules.lock(show(watched = true), EpisodeAt(2, 6), true))
        assertNull(SpoilerRules.lock(show(), null, false))
    }

    @Test fun `bolumleri bilinmeyen ama bitirmis arkadas`() = assertEquals(SpoilerLock.UntilFinished, SpoilerRules.lock(show(), null, true))
}

class TogetherRulesTest {
    private fun now(season: Int, episode: Int, count: Int? = 10, at: Long = NOW - 1000) = WatchingNow("Dizi 1", null, "/b.jpg", season, episode, count, false, at)

    private fun shows(vararg friends: Pair<String, WatchingNow>, mine: MediaItem = show(1, eps(2, 1..4))) =
        TogetherRules.shows(listOf(mine), friends.associate { it.first to mapOf("TV_1" to it.second) }, emptyMap(), NOW)

    @Test fun `ayni sezondaki ve yakin zamanda izlenen dizi`() {
        val show = shows("e" to now(2, 6), "k" to now(2, 2), "x" to now(3, 1), "y" to now(2, 5, at = NOW - 90 * DAY_MS)).single()
        assertEquals(listOf(FriendSpot("k", 2), FriendSpot("e", 6)), show.friends)
        assertEquals(4, show.mine)
        assertEquals(10, show.count)
        assertTrue(shows("x" to now(3, 1)).isEmpty())
        assertTrue(shows("e" to now(2, 6), mine = show(1, eps(2, 1..4), watched = true)).isEmpty())
        assertTrue(shows("e" to now(2, 6), mine = show(1, eps(2, 1..4), at = NOW - 90 * DAY_MS)).isEmpty())
    }

    @Test fun `bolum sayisi bilinmiyorsa en ilerideki kadar`() = assertEquals(6, shows("e" to now(2, 6, null)).single().count)

    @Test fun `cumlede once onde olan`() {
        assertEquals(listOf(PlaceNote.Ahead("e", 2), PlaceNote.Behind("k", 2)), TogetherRules.notes(shows("e" to now(2, 6), "k" to now(2, 2)).single()))
        assertEquals(listOf(PlaceNote.Same("e")), TogetherRules.notes(shows("e" to now(2, 4)).single()))
        assertEquals(listOf(PlaceNote.Finished("e")), TogetherRules.notes(shows("e" to now(2, 10)).single()))
    }

    @Test fun `ayni bolumdekiler ust uste, uctan fazlasi sayiyla`() {
        val stacks = TogetherRules.stacks(4, listOf(FriendSpot("a", 4), FriendSpot("b", 4), FriendSpot("c", 4), FriendSpot("d", 4), FriendSpot("e", 6)), 1.0)
        assertEquals(listOf(LineStack(4, listOf(null, "a", "b"), 2), LineStack(6, listOf("e"), 0)), stacks)
    }

    @Test fun `uzun sezonda yakinlar toplanir`() {
        val stacks = TogetherRules.stacks(50, listOf(FriendSpot("a", 52), FriendSpot("b", 90)), 8.0)
        assertEquals(listOf(50, 90), stacks.map { it.episode })
        assertEquals(listOf(null, "a"), stacks[0].uids)
    }

    @Test fun `numaralar sigar ve seyreklesir`() {
        assertEquals((1..8).toList(), TogetherRules.labels(8, 4, 12))
        val long = TogetherRules.labels(24, 7, 8)
        assertTrue(long.size <= 9)
        assertTrue(7 in long)
        val huge = TogetherRules.labels(1100, 437, 8)
        assertTrue(huge.toString(), huge.size <= 9 && 437 in huge)
    }
}

class FeedRulesTest {
    private fun act(at: Long, key: String = "TV_1", episodes: Set<EpisodeAt> = eps(1, 1..1), started: Boolean = false, rating: Int? = null) =
        SocialActivity(key, "Dizi", null, at, episodes, started, rating = rating)

    @Test fun `gunlere ayrilir, susturulan girmez`() {
        val feed = FeedRules.feed(mapOf("a" to mapOf("1" to act(NOW), "2" to act(NOW - DAY_MS)), "b" to mapOf("3" to act(NOW - 5 * DAY_MS)), "c" to mapOf("4" to act(NOW))), setOf("c"))
        assertEquals(listOf("1", "2", "3"), feed.map { it.id })
        assertEquals(listOf(0, 1, 5), FeedRules.days(feed, NOW) { it / DAY_MS }.map { it.daysAgo })
    }

    @Test fun `metin`() {
        val mine = show(seen = eps(1, 1..4))
        assertEquals(FeedText.Ahead(Distance.Episodes(2)), FeedRules.text(act(NOW, episodes = eps(1, 6..6)), mine, EpisodeAt(1, 6)))
        assertEquals(FeedText.Ahead(Distance.Seasons(1)), FeedRules.text(act(NOW, episodes = eps(2, 1..1)), mine, EpisodeAt(2, 1)))
        assertEquals(FeedText.Episodes(2, 1, listOf(1, 2)), FeedRules.text(act(NOW, episodes = eps(1, 1..2)), mine, EpisodeAt(1, 2)))
        assertEquals(FeedText.Started, FeedRules.text(act(NOW, started = true), null, EpisodeAt(1, 1)))
        assertEquals(FeedText.EpisodeCount(11), FeedRules.text(act(NOW, episodes = eps(1, 1..8) + eps(2, 1..3)), null, EpisodeAt(2, 3)))
        assertEquals(FeedText.Rated, FeedRules.text(act(NOW, episodes = emptySet(), rating = 8), null, null))
        assertEquals(FeedText.MovieWatched, FeedRules.text(SocialActivity("MOVIE_1", "F", null, NOW, done = true), null, null))
    }
}

class PeopleRulesTest {
    @Test fun `alti kisiye alti ayri renk, sira degisse de ayni`() {
        val people = (1..6).map { Person("uid$it", "ad$it", "Ad $it", it.toLong()) }
        val colors = PeopleRules.colors(people)
        assertEquals(6, colors.values.toSet().size)
        assertEquals(colors, PeopleRules.colors(people.reversed()))
    }

    @Test fun `ortak puanlar ve sende olmayanlar`() {
        val titles = mapOf(
            "TV_1" to SharedTitle("Dizi 1", null, rating = 9), "MOVIE_7" to SharedTitle("Film 7", null, rating = 9),
            "MOVIE_8" to SharedTitle("Film 8", null, favorite = true), "MOVIE_6" to SharedTitle("Film 6", null, rating = 5)
        )
        val mine = listOf(show(1, rating = 7), film(3))
        assertEquals(listOf("TV_1"), PeopleRules.sharedRatings(titles, mine, emptyList()).map { it.first })
        assertEquals(listOf("MOVIE_7", "MOVIE_8"), PeopleRules.lovedByFriend(titles, mine, emptyList()).map { it.first })
        assertEquals(1, PeopleRules.common(titles, mine, emptyList()))
    }
}
