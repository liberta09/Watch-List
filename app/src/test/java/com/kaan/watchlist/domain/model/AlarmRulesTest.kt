package com.kaan.watchlist.domain.model

import com.kaan.watchlist.domain.model.AlarmEventKind.EPISODE
import com.kaan.watchlist.domain.model.AlarmEventKind.FULL_SEASON
import com.kaan.watchlist.domain.model.AlarmEventKind.RELEASE
import com.kaan.watchlist.domain.model.AlarmEventKind.RELEASE_DATE
import com.kaan.watchlist.domain.model.AlarmEventKind.SEASON_ANNOUNCED
import com.kaan.watchlist.domain.model.AlarmEventKind.SEASON_START
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmRulesTest {
    private val show = MediaAlarm(MediaType.TV, 1396, "Dizi", episodes = true, seasons = true, announcements = true, createdAt = 10)
    private val movie = MediaAlarm(MediaType.MOVIE, 7, "Film", release = true, createdAt = 10, known = AlarmInfo(release = "2027-01-10"))
    private val start = AlarmMemory(createdAt = 10, since = "2026-12-01", seasons = mapOf(1 to "2025-01-01", 2 to "2026-12-07"))

    private fun tv(
        next: Airing? = null, last: Airing? = null, seasons: List<SeasonDate> = emptyList(), episodes: Map<Int, List<Airing>> = emptyMap()
    ) = AlarmFetch(AlarmInfo(next, last, status = "Returning Series"), seasons, episodes)

    private fun film(date: String?) = AlarmFetch(AlarmInfo(release = date))
    private fun AlarmDecision.kinds() = events.map { it.kind }

    /** Bildirim gösterildi; bir sonraki kontrol bu geçmişle yapılır. */
    private fun AlarmDecision.sent() = AlarmRules.markSent(memory, events)

    // --- Gün hesabı ---

    @Test
    fun `gun hesabi`() {
        assertEquals(0L, Days.parse("1970-01-01"))
        assertEquals(20_818L, Days.parse("2026-12-31"))
        assertEquals(1L, Days.until("2027-01-01", "2026-12-31"))
        assertEquals(2L, Days.until("2028-03-01", "2028-02-28"))
        for (bad in listOf(null, "", "2027", "2027-13-01", "2027-1-1", "abc")) assertNull(Days.parse(bad))
    }

    // --- Bölüm ---

    @Test
    fun `yeni bolum yayin gunu bir kez bildirilir`() {
        val fetch = tv(next = Airing(2, 5, "2027-01-04"))
        assertTrue(AlarmRules.decide(show, fetch, start, "2027-01-03").events.isEmpty())
        val day = AlarmRules.decide(show, fetch, start, "2027-01-04")
        assertEquals(listOf(AlarmEvent(EPISODE, 2, 5, "2027-01-04", listOf("S2_E5_0"))), day.events)
        assertTrue(AlarmRules.decide(show, fetch, day.sent(), "2027-01-04").events.isEmpty())
        assertTrue(AlarmRules.decide(show, fetch, day.sent(), "2027-01-05").events.isEmpty())
    }

    @Test
    fun `bir gun ve bir hafta once`() {
        val fetch = tv(next = Airing(2, 5, "2027-01-08"))
        assertTrue(AlarmRules.decide(show.copy(daysBefore = 1), fetch, start, "2027-01-06").events.isEmpty())
        assertEquals(listOf(EPISODE), AlarmRules.decide(show.copy(daysBefore = 1), fetch, start, "2027-01-07").kinds())
        val week = AlarmRules.decide(show.copy(daysBefore = 7), fetch, start, "2027-01-01")
        assertEquals(listOf("S2_E5_7"), week.events.single().keys)
        // Önceden haber verilen bölüm yayın günü yeniden bildirilmez.
        assertTrue(AlarmRules.decide(show.copy(daysBefore = 7), fetch, week.sent(), "2027-01-08").events.isEmpty())
    }

    @Test
    fun `ayni gun bildirimi geldikten sonra gun secimi degisince tekrar gelmez`() {
        val fetch = tv(next = Airing(2, 5, "2027-01-04"))
        val sent = AlarmRules.decide(show, fetch, start, "2027-01-04").sent()
        assertTrue(AlarmRules.decide(show.copy(daysBefore = 7), fetch, sent, "2027-01-04").events.isEmpty())
    }

    @Test
    fun `kacan bolum en fazla uc gun geriye gelir`() {
        // TMDB yayından sonra next_episode_to_air'ı ilerletir.
        val fetch = tv(next = Airing(2, 6, "2027-01-11"), last = Airing(2, 5, "2027-01-04"))
        for (day in listOf("2027-01-05", "2027-01-07")) assertEquals(5, AlarmRules.decide(show, fetch, start, day).events.single().episode)
        assertTrue(AlarmRules.decide(show, fetch, start, "2027-01-08").events.isEmpty())
    }

    @Test
    fun `alarmdan once cikan, izlenen ve ozel bolumler bildirilmez`() {
        val fetch = tv(last = Airing(2, 5, "2027-01-04"))
        assertTrue(AlarmRules.decide(show, fetch, start.copy(since = "2027-01-05"), "2027-01-05").events.isEmpty())
        assertTrue(AlarmRules.decide(show, fetch, null, "2027-01-05").events.isEmpty())
        assertTrue(AlarmRules.decide(show, fetch, start, "2027-01-04", watched = setOf("S2_E5")).events.isEmpty())
        assertTrue(AlarmRules.decide(show, tv(next = Airing(0, 3, "2027-01-04")), start, "2027-01-04").events.isEmpty())
        // Yayın günü kurulan alarm o günün bölümünü bildirir.
        assertEquals(1, AlarmRules.decide(show, fetch, null, "2027-01-04").events.size)
    }

    @Test
    fun `kaldirilip yeniden kurulan alarm eskiyi unutmaz ama baslangici yenilenir`() {
        val fetch = tv(next = Airing(2, 5, "2027-01-04"), seasons = listOf(SeasonDate(3, null)))
        val sent = AlarmRules.decide(show, fetch, start, "2027-01-04").sent()
        val again = AlarmRules.decide(show.copy(createdAt = 99), fetch, sent, "2027-01-04")
        assertTrue(again.events.isEmpty())
        assertEquals("2027-01-04", again.memory.since)
    }

    @Test
    fun `tarih ertelenirse yeni tarih icin yeniden bildirilir`() {
        val sent = AlarmRules.decide(show, tv(next = Airing(2, 5, "2027-01-04")), start, "2027-01-04").sent()
        val moved = tv(next = Airing(2, 5, "2027-01-18"))
        assertTrue(AlarmRules.decide(show, moved, sent, "2027-01-05").events.isEmpty())
        assertEquals(listOf(EPISODE), AlarmRules.decide(show, moved, sent, "2027-01-18").kinds())
        // Geriye çekilen tarih aynı bölümü tekrar bildirmez.
        assertTrue(AlarmRules.decide(show, tv(last = Airing(2, 5, "2027-01-03")), sent, "2027-01-05").events.isEmpty())
    }

    @Test
    fun `secimler`() {
        val episode = tv(next = Airing(2, 5, "2027-01-04"))
        val premiere = tv(next = Airing(3, 1, "2027-01-04"))
        val onlySeasons = show.copy(episodes = false)
        assertTrue(AlarmRules.decide(onlySeasons, episode, start, "2027-01-04").events.isEmpty())
        assertEquals(listOf(SEASON_START), AlarmRules.decide(onlySeasons, premiere, start, "2027-01-04").kinds())
        assertEquals(listOf(SEASON_START), AlarmRules.decide(show, premiere, start, "2027-01-04").kinds())
        val onlyNews = show.copy(episodes = false, seasons = false)
        assertTrue(AlarmRules.decide(onlyNews, episode, start, "2027-01-04").events.isEmpty())
        assertTrue(AlarmRules.seasonsToFetch(onlyNews, episode.info, start, "2027-01-04").isEmpty())
        assertEquals(setOf(2), AlarmRules.seasonsToFetch(show, episode.info, start, "2027-01-04"))
        assertTrue(AlarmRules.seasonsToFetch(show, episode.info, start, "2027-01-02").isEmpty())
    }

    @Test
    fun `internet yoksa kayitli tarihle bildirilir`() {
        val known = show.copy(known = AlarmInfo(next = Airing(2, 5, "2027-01-04")))
        assertEquals(5, AlarmRules.decide(known, null, start, "2027-01-04").events.single().episode)
        val fresher = start.copy(info = AlarmInfo(next = Airing(2, 6, "2027-01-04")))
        val decision = AlarmRules.decide(known, null, fresher, "2027-01-04")
        assertEquals(6, decision.events.single().episode)
        assertEquals(start.seasons, decision.memory.seasons)
    }

    @Test
    fun `eski surumun gonderdigi bolum guncellemeden sonra tekrar gelmez`() {
        val old = setOf("1396_2027-01-04_tv_today", "7_2027-01-04_movie_today", "1396_2027-02-01_tv_7days")
        assertTrue(AlarmRules.decide(show, tv(last = Airing(2, 5, "2027-01-04")), start, "2027-01-05", oldKeys = old).events.isEmpty())
        assertTrue(AlarmRules.decide(movie, film("2027-01-04"), start, "2027-01-04", oldKeys = old).events.isEmpty())
        assertEquals(1, AlarmRules.decide(show, tv(next = Airing(2, 6, "2027-01-11")), start, "2027-01-11", oldKeys = old).events.size)
        assertTrue(AlarmRules.decide(show.copy(daysBefore = 7, announcements = false), tv(next = Airing(3, 1, "2027-02-01")), start, "2027-01-25", oldKeys = old).events.isEmpty())
    }

    // --- Birden çok bölüm ---

    private fun season(number: Int, vararg dates: String) = mapOf(number to dates.mapIndexed { i, date -> Airing(number, i + 1, date) })

    @Test
    fun `butun sezon ayni gun cikarsa tek olay`() {
        val day = "2027-01-04"
        val fetch = tv(last = Airing(2, 3, day), episodes = season(2, day, day, day))
        val decision = AlarmRules.decide(show, fetch, start, day)
        assertEquals(listOf(FULL_SEASON), decision.kinds())
        assertEquals(3, decision.events.single().keys.size)
        assertTrue(AlarmRules.decide(show, fetch, decision.sent(), "2027-01-05").events.isEmpty())
        // İçinden bölüm izlediyse sezonun çıktığını biliyordur.
        assertTrue(AlarmRules.decide(show, fetch, start, day, watched = setOf("S2_E1")).events.isEmpty())
        // Sezondan önce internetsiz bildirildiyse sonradan bütün sezon diye tekrar gelmez.
        val offline = AlarmRules.decide(show, null, start.copy(info = AlarmInfo(next = Airing(2, 1, day))), day)
        assertEquals(listOf(SEASON_START), offline.kinds())
        assertTrue(AlarmRules.decide(show, fetch, offline.sent(), day).events.isEmpty())
    }

    @Test
    fun `ayni gun cikan iki bolum ve kacan bolumler ayni yapimda toplanir`() {
        val fetch = tv(next = Airing(2, 4, "2027-01-11"), last = Airing(2, 3, "2027-01-05"), episodes = season(2, "2026-12-28", "2027-01-04", "2027-01-05", "2027-01-11"))
        val decision = AlarmRules.decide(show, fetch, start, "2027-01-05", watched = setOf("S2_E9"))
        assertEquals(listOf(2, 3), decision.events.map { it.episode })
        assertEquals(listOf(3), AlarmRules.decide(show, fetch, start, "2027-01-05", watched = setOf("S2_E2")).events.map { it.episode })
    }

    // --- Sezon duyurusu ---

    @Test
    fun `yeni sezon bir kez, tarihi belli olunca bir kez daha duyurulur`() {
        val undated = tv(seasons = listOf(SeasonDate(2, "2026-12-07"), SeasonDate(3, null)))
        val first = AlarmRules.decide(show, undated, start, "2027-01-04")
        assertEquals(listOf(AlarmEvent(SEASON_ANNOUNCED, 3, 1, null, listOf("S3_NEW"))), first.events)
        assertTrue(AlarmRules.decide(show, undated, first.sent(), "2027-01-05").events.isEmpty())

        val dated = tv(seasons = listOf(SeasonDate(3, "2027-03-12")))
        val second = AlarmRules.decide(show, dated, first.sent(), "2027-01-10")
        assertEquals("2027-03-12", second.events.single().date)
        assertTrue(AlarmRules.decide(show, dated, second.sent(), "2027-01-11").events.isEmpty())
        // Başlayınca ayrıca haber verilir, duyuru olarak değil.
        assertEquals(listOf(SEASON_START), AlarmRules.decide(show, tv(next = Airing(3, 1, "2027-03-12"), seasons = dated.seasons), second.sent(), "2027-03-12").kinds())
    }

    @Test
    fun `tarihiyle birlikte gorunen sezon tek kez duyurulur`() {
        val fetch = tv(next = Airing(3, 1, "2027-03-12"), seasons = listOf(SeasonDate(3, null)))
        val decision = AlarmRules.decide(show, fetch, start, "2027-01-04")
        assertEquals("2027-03-12", decision.events.single().date)
        assertTrue(AlarmRules.decide(show, fetch, decision.sent(), "2027-01-05").events.isEmpty())
    }

    @Test
    fun `ilk kontrolde bilinen sezon duyurulmaz`() {
        val fetch = tv(seasons = listOf(SeasonDate(0, null), SeasonDate(2, "2026-12-07"), SeasonDate(3, null)))
        val first = AlarmRules.decide(show, fetch, null, "2027-01-04")
        assertTrue(first.events.isEmpty())
        assertEquals(mapOf(2 to "2026-12-07", 3 to ""), first.memory.seasons)
        assertTrue(AlarmRules.decide(show, fetch, first.memory, "2027-01-05").events.isEmpty())
    }

    @Test
    fun `duyuru kapaliyken gorunen sezon, duyuru acilinca bildirilmez`() {
        val fetch = tv(seasons = listOf(SeasonDate(3, null)))
        val off = AlarmRules.decide(show.copy(announcements = false), fetch, start, "2027-01-04")
        assertTrue(off.events.isEmpty())
        assertTrue(AlarmRules.decide(show, fetch, off.memory, "2027-01-05").events.isEmpty())
    }

    @Test
    fun `eski, izlenmis veya o gun baslayan sezon duyurulmaz`() {
        assertTrue(AlarmRules.decide(show, tv(seasons = listOf(SeasonDate(3, "2026-10-01"))), start, "2027-01-04").events.isEmpty())
        assertTrue(AlarmRules.decide(show, tv(seasons = listOf(SeasonDate(3, null))), start, "2027-01-04", watched = setOf("S3_E1")).events.isEmpty())
        val today = tv(next = Airing(3, 1, "2027-01-04"), seasons = listOf(SeasonDate(3, "2027-01-04")))
        assertEquals(listOf(SEASON_START), AlarmRules.decide(show, today, start, "2027-01-04").kinds())
    }

    // --- Film ---

    @Test
    fun `film cikis gunu bir kez, ertelenirse yeniden`() {
        assertTrue(AlarmRules.decide(movie, film("2027-01-15"), start, "2027-01-14").events.isEmpty())
        val day = AlarmRules.decide(movie, film("2027-01-15"), start, "2027-01-15")
        assertEquals(listOf(RELEASE), day.kinds())
        assertTrue(AlarmRules.decide(movie, film("2027-01-15"), day.sent(), "2027-01-16").events.isEmpty())
        assertEquals(listOf(RELEASE), AlarmRules.decide(movie, film("2027-02-15"), day.sent(), "2027-02-15").kinds())
        assertEquals(listOf(RELEASE), AlarmRules.decide(movie, film("2027-01-15"), start, "2027-01-18").kinds())
        assertTrue(AlarmRules.decide(movie, film("2027-01-15"), start, "2027-01-19").events.isEmpty())
        assertTrue(AlarmRules.decide(movie, film("2027-01-15"), start, "2027-01-15", movieWatched = true).events.isEmpty())
    }

    @Test
    fun `tarihi bilinmeyen filmin tarihi aciklaninca haber verilir`() {
        val unknown = AlarmRules.decide(movie.copy(known = AlarmInfo()), film(null), start, "2027-01-04")
        assertTrue(unknown.events.isEmpty())
        val known = AlarmRules.decide(movie, film("2027-06-01"), unknown.memory, "2027-01-05")
        assertEquals(listOf(RELEASE_DATE), known.kinds())
        assertTrue(AlarmRules.decide(movie, film("2027-06-01"), known.sent(), "2027-01-06").events.isEmpty())
        assertEquals(listOf(RELEASE), AlarmRules.decide(movie, film("2027-06-01"), known.sent(), "2027-06-01").kinds())
    }

    @Test
    fun `turkiye tarihi`() {
        assertEquals("2027-01-22", AlarmRules.releaseDate(listOf("2027-02-01", "2027-01-22"), "2027-01-10"))
        assertEquals("2027-01-10", AlarmRules.releaseDate(emptyList(), "2027-01-10"))
        assertEquals("2027-01-22", AlarmRules.releaseDate(listOf("2027-01-22"), null))
        assertEquals("1999-03-31", AlarmRules.releaseDate(listOf("2027-01-22"), "1999-03-31"))
        assertNull(AlarmRules.releaseDate(listOf("x"), ""))
    }

    // --- Seçenekler, sıradaki tarih, ilk kurulum ---

    @Test
    fun `yapima uygun secenekler`() {
        val today = "2027-01-04"
        assertEquals(AlarmOptions.SHOW, AlarmRules.options(MediaType.TV, null, today))
        assertEquals(AlarmOptions.ENDED_SHOW, AlarmRules.options(MediaType.TV, AlarmInfo(status = "Canceled"), today))
        assertEquals(AlarmOptions.SHOW, AlarmRules.options(MediaType.TV, AlarmInfo(next = Airing(5, 1, "2027-02-01"), status = "Ended"), today))
        assertEquals(AlarmOptions.NONE, AlarmRules.options(MediaType.MOVIE, null, today))
        assertEquals(AlarmOptions.NONE, AlarmRules.options(MediaType.MOVIE, AlarmInfo(release = today), today))
        assertEquals(AlarmOptions.NONE, AlarmRules.options(MediaType.MOVIE, AlarmInfo(status = "Released"), today))
        assertEquals(AlarmOptions.MOVIE, AlarmRules.options(MediaType.MOVIE, AlarmInfo(release = "2027-01-05"), today))
        assertEquals(AlarmOptions.MOVIE, AlarmRules.options(MediaType.MOVIE, AlarmInfo(status = "In Production"), today))
    }

    @Test
    fun `bildirim gunu`() {
        val info = AlarmInfo(next = Airing(2, 5, "2027-01-04"))
        assertEquals(4, AlarmRules.daysUntilNotice(show, info, "2026-12-31", passedToday = true))
        assertEquals(3, AlarmRules.daysUntilNotice(show.copy(daysBefore = 1), info, "2026-12-31", passedToday = false))
        assertEquals(0, AlarmRules.daysUntilNotice(show.copy(daysBefore = 7), info, "2026-12-31", passedToday = false))
        assertEquals(1, AlarmRules.daysUntilNotice(show, info, "2027-01-04", passedToday = true))
        assertNull(AlarmRules.daysUntilNotice(show.copy(episodes = false), info, "2026-12-31", passedToday = false))
        assertNull(AlarmRules.daysUntilNotice(show, AlarmInfo(), "2026-12-31", passedToday = false))
        assertTrue(AlarmRules.isDone(movie, AlarmInfo(release = "2027-01-03"), "2027-01-04"))
        assertFalse(AlarmRules.isDone(movie, AlarmInfo(release = "2027-01-04"), "2027-01-04"))
        assertFalse(AlarmRules.isDone(movie, AlarmInfo(), "2027-01-04"))
    }

    @Test
    fun `ilk kurulum izlenen bitmemis dizilere ve cikmamis filmlere`() {
        fun item(id: Int, type: MediaType = MediaType.TV, watching: Boolean = true) = MediaItem(
            id = id, title = "Y$id", posterPath = null, backdropPath = null, year = "", overview = "", type = type,
            watchedEpisodes = if (watching) mapOf("S1_E1" to 1L) else emptyMap()
        )
        val list = listOf(
            item(1).copy(showStatus = "Returning Series", nextEpisodeSeason = 2, nextEpisodeNumber = 5, nextEpisodeAirDate = "2027-01-04"),
            item(2), item(3).copy(showStatus = "Ended"), item(4).copy(showStatus = "Canceled"), item(5, watching = false), item(6).copy(isWatched = true),
            item(7, MediaType.MOVIE, false).copy(releaseDate = "2027-02-01"),
            item(8, MediaType.MOVIE, false).copy(releaseDate = "2026-02-01"), item(9, MediaType.MOVIE, false)
        )
        val alarms = AlarmRules.initialAlarms(list, "2026-12-31", 42)
        assertEquals(listOf("TV_1", "TV_2", "MOVIE_7"), alarms.map { it.key })
        assertTrue(alarms[0].run { episodes && seasons && announcements && daysBefore == 0 && createdAt == 42L })
        assertEquals("2027-01-04", AlarmRules.nextDate(alarms[0], alarms[0].known, "2026-12-31"))
        assertTrue(alarms[2].release && alarms[2].known.release == "2027-02-01")
    }

    @Test
    fun `alarmlarim uc bolume ayrilir`() {
        val day = "2026-12-31"
        fun show(id: Int, date: String?, episode: Int = 5) =
            MediaAlarm(MediaType.TV, id, "Dizi $id", episodes = true, announcements = true, known = AlarmInfo(next = Airing(2, episode, date)))
        fun film(id: Int, date: String?) = MediaAlarm(MediaType.MOVIE, id, "Film $id", release = true, known = AlarmInfo(release = date))
        val groups = AlarmRules.group(
            listOf(show(1, "2027-01-06"), show(2, day), show(3, "2027-01-07"), show(4, null), film(5, "2027-01-15"), film(6, "2026-12-30"), film(7, null)), emptyMap(), day
        )
        assertEquals(listOf(2, 1), groups.thisWeek.map { it.first.id })
        assertEquals(listOf(3, 5), groups.upcoming.map { it.first.id })
        assertEquals(listOf(4, 7), groups.waiting.map { it.first.id })
        assertEquals(6, groups.count)
    }
}
