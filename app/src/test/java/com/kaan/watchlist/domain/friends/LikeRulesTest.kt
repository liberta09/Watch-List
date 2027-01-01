package com.kaan.watchlist.domain.friends

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NOW = 1_800_000_000_000L

class LikeRulesTest {
    private val elif = Person("e", "elif", "Elif")
    private val mert = Person("m", "mert", "Mert")
    private val can = Person("c", "can1", "Can")
    private val friends = listOf(elif, mert, can)

    private fun record(key: String, minutesAgo: Int, title: String = key) = SocialActivity(key, title, null, NOW - minutesAgo * 60_000L, done = true)

    private val activity = mapOf(
        "20270101_MOVIE_1" to record("MOVIE_1", 20, "Çöl Haritası"),
        "20270101_TV_2" to record("TV_2", 120, "Son Fener"),
        "20261231_TV_3" to record("TV_3", 1500, "Üçüncü Kat")
    )

    private fun liked(likes: Map<String, Set<String>>, seen: Set<String> = emptySet(), muted: Set<String> = emptySet(), people: List<Person> = friends, me: String? = "ben") =
        LikeRules.liked(activity, likes, me, people, muted, seen)

    @Test fun `gorulmemis begeni yeni, gorulmus olan eskidir`() {
        val list = liked(mapOf("20270101_MOVIE_1" to setOf("e"), "20270101_TV_2" to setOf("m")), seen = setOf("20270101_MOVIE_1|e"))
        assertEquals(listOf("20270101_TV_2" to true, "20270101_MOVIE_1" to false), list.map { it.id to it.isNew })
        assertEquals(setOf("20270101_TV_2|m"), LikeRules.unseen(list))
    }

    @Test fun `once yeniler, her grupta hareketin zamani yeniden eskiye`() {
        val all = activity.keys.associateWith { setOf("e") }
        assertEquals(listOf("20270101_MOVIE_1", "20270101_TV_2", "20261231_TV_3"), liked(all).map { it.id })
        assertEquals(listOf("20261231_TV_3", "20270101_MOVIE_1", "20270101_TV_2"), liked(all, seen = setOf("20270101_MOVIE_1|e", "20270101_TV_2|e")).map { it.id })
    }

    @Test fun `eski arkadas, sessize alinan, kullanicinin kendisi ve silinmis hareket gorunmez`() {
        val id = "20270101_MOVIE_1"
        assertTrue(liked(mapOf(id to setOf("eski"))).isEmpty())
        assertTrue(liked(mapOf(id to setOf("e")), muted = setOf("e")).isEmpty())
        assertTrue(liked(mapOf(id to setOf("ben")), people = friends + Person("ben", "kaan", "Kaan")).isEmpty())
        assertTrue(liked(mapOf("20270101_TV_99" to setOf("e"))).isEmpty())
        assertEquals(listOf(mert), liked(mapOf(id to setOf("e", "m", "eski")), muted = setOf("e")).single().likers)
    }

    @Test fun `ayni harekette eski ve yeni begenen varsa satir yenidir ve hepsi yazilir`() {
        val item = liked(mapOf("20270101_MOVIE_1" to setOf("e", "m")), seen = setOf("20270101_MOVIE_1|e")).single()
        assertTrue(item.isNew)
        assertEquals(listOf(mert, elif), item.likers)
        assertEquals(setOf("m"), item.fresh)
        assertEquals(LikeNews(listOf(mert), listOf("Çöl Haritası"), true), LikeRules.news(listOf(item)))
    }

    @Test fun `kart yalniz yenileri, yeni yoksa son begenileni anlatir`() {
        val likes = mapOf("20270101_MOVIE_1" to setOf("e", "m"), "20270101_TV_2" to setOf("e"), "20261231_TV_3" to setOf("c"))
        assertEquals(LikeNews(listOf(elif, mert), listOf("Çöl Haritası", "Son Fener"), true), LikeRules.news(liked(likes, seen = setOf("20261231_TV_3|c"))))
        val seen = LikeRules.unseen(liked(likes))
        assertEquals(LikeNews(listOf(elif, mert), listOf("Çöl Haritası"), false), LikeRules.news(liked(likes, seen = seen)))
        assertNull(LikeRules.news(liked(emptyMap())))
    }

    @Test fun `ayni yapim kartta bir kez yazilir`() {
        val two = mapOf("20270101_TV_2" to record("TV_2", 5, "Son Fener"), "20261231_TV_2" to record("TV_2", 1500, "Son Fener"))
        val list = LikeRules.liked(two, two.keys.associateWith { setOf("e") }, "ben", friends, emptySet(), emptySet())
        assertEquals(listOf("Son Fener"), LikeRules.news(list)?.titles)
        assertEquals(2, list.size)
    }

    @Test fun `acik pencere gorulmeden onceki haliyle kalir`() {
        val likes = mapOf("20270101_MOVIE_1" to setOf("e"), "20270101_TV_2" to setOf("e", "m"))
        val seen = setOf("20270101_MOVIE_1|e", "20270101_TV_2|e")
        val before = liked(likes, seen)
        val opened = LikeRules.unseen(before)
        val after = liked(likes, seen + opened)
        assertFalse(after.any { it.isNew })
        assertEquals(before, LikeRules.withNew(after, opened))
    }

    @Test fun `gorulenler yalniz basarili okumadan sonra arinir`() {
        val seen = setOf("20270101_MOVIE_1|e", "20270101_MOVIE_1|m", "20270101_TV_99|e")
        val likes = mapOf("20270101_MOVIE_1" to setOf("e"), "20270101_TV_99" to setOf("e"))
        assertEquals(seen, LikeRules.prune(seen, null, activity))
        assertEquals(seen, LikeRules.prune(seen, likes, null))
        assertEquals(setOf("20270101_MOVIE_1|e"), LikeRules.prune(seen, likes, activity))
        assertEquals(emptySet<String>(), LikeRules.prune(seen, emptyMap(), activity))
    }

    @Test fun `sessize alinanin gorulmus begenisi geri acilinca yeniden yeni olmaz`() {
        val likes = mapOf("20270101_MOVIE_1" to setOf("e"))
        val seen = LikeRules.prune(setOf("20270101_MOVIE_1|e"), likes, activity)
        assertFalse(liked(likes, seen).single().isNew)
    }
}
