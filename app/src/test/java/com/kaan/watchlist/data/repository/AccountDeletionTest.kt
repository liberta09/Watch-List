package com.kaan.watchlist.data.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountDeletionTest {
    private val log = mutableListOf<String>()

    private inner class Remote : AccountRemote {
        var password = PasswordResult.OK
        var codes: List<String>? = listOf("A", "B")
        var shared: (String) -> RemoteResult = { RemoteResult.DONE }
        var social = RemoteResult.DONE
        var data = RemoteResult.DONE
        var account = RemoteResult.DONE
        var gone = false
        override suspend fun checkPassword(password: String) = this.password.also { log += "şifre" }
        override suspend fun sharedCodes(uid: String) = codes
        override suspend fun deleteShared(uid: String, code: String) = shared(code).also { log += "paylaşım $code" }
        override suspend fun deleteSocial(uid: String) = social.also { log += "arkadaşlar" }
        override suspend fun deleteUserData(uid: String) = data.also { log += "liste" }
        override suspend fun deleteAccount() = account.also { log += "hesap" }
        override suspend fun isAccountGone() = gone
    }

    private inner class Local : AccountLocal {
        var stage: DeletionStage? = null
        var paused = false
        override fun stage(uid: String) = stage
        override fun setStage(uid: String, stage: DeletionStage?) { this.stage = stage }
        override fun pause(uid: String) { paused = true; log += "durdur" }
        override fun resume(uid: String) { paused = false; log += "sürdür" }
        override fun forget(uid: String) { stage = null; log += "yerel" }
    }

    private val remote = Remote()
    private val local = Local()
    private fun run() = runBlocking { AccountDeletion(remote, local).run("u1", "x") }

    @Test
    fun `sira - sifre, durdurma, paylasimlar, arkadaslar, liste, hesap, yerel`() {
        assertEquals(DeletionResult.Deleted, run())
        assertEquals(listOf("şifre", "durdur", "paylaşım A", "paylaşım B", "arkadaşlar", "liste", "hesap", "yerel"), log)
    }

    @Test
    fun `sifre yanlissa veya internet yoksa hicbir seye dokunulmaz`() {
        for (reason in listOf(PasswordResult.WRONG, PasswordResult.NETWORK, PasswordResult.TOO_MANY, PasswordResult.UNKNOWN)) {
            log.clear()
            remote.password = reason
            assertEquals(DeletionResult.NotStarted(reason), run())
            assertEquals(listOf("şifre"), log)
            assertNull(local.stage)
        }
    }

    @Test
    fun `kodlar okunamazsa hicbir sey silinmez ve esitleme surer`() {
        remote.codes = null
        assertEquals(DeletionResult.Unreachable(resumed = false), run())
        assertEquals(listOf("şifre", "durdur", "sürdür"), log)
        assertFalse(local.paused)
    }

    @Test
    fun `paylasim silinemezse liste ve hesap durur, esitleme surer`() {
        remote.codes = listOf("A", "B", "C")
        remote.shared = { if (it == "A") RemoteResult.DONE else RemoteResult.UNKNOWN }
        assertEquals(DeletionResult.SharesLeft(1, 2), run())
        assertFalse("liste" in log || "hesap" in log || "paylaşım C" in log)
        assertFalse(local.paused)
        assertNull(local.stage)
    }

    @Test
    fun `arkadaslar silindigi dogrulanamazsa liste ve hesap durur, kaldigi yerden surer`() {
        remote.social = RemoteResult.UNKNOWN
        assertEquals(DeletionResult.FriendsUnknown, run())
        assertEquals(DeletionStage.SOCIAL, local.stage)
        assertTrue(local.paused)
        assertFalse("liste" in log || "hesap" in log)

        remote.social = RemoteResult.DONE
        assertEquals(DeletionResult.Deleted, run())
        assertNull(local.stage)
    }

    @Test
    fun `sunucu arkadaslari silmeyi reddederse her sey eskisi gibi surer`() {
        remote.social = RemoteResult.REFUSED
        assertEquals(DeletionResult.ListKept, run())
        assertNull(local.stage)
        assertFalse(local.paused || "liste" in log)
    }

    @Test
    fun `yarim kalan silmede asama geri gitmez`() {
        local.stage = DeletionStage.ACCOUNT
        remote.social = RemoteResult.UNKNOWN
        assertEquals(DeletionResult.FriendsUnknown, run())
        assertEquals(DeletionStage.ACCOUNT, local.stage)
    }

    @Test
    fun `sunucu listeyi silmeyi reddederse her sey eskisi gibi surer`() {
        remote.data = RemoteResult.REFUSED
        assertEquals(DeletionResult.ListKept, run())
        assertNull(local.stage)
        assertFalse(local.paused)
    }

    @Test
    fun `liste icin yanit gelmezse yerel liste buluta geri yuklenmez`() {
        remote.data = RemoteResult.UNKNOWN
        assertEquals(DeletionResult.ListUnknown, run())
        assertEquals(DeletionStage.CLOUD, local.stage)
        assertTrue(local.paused)
        assertFalse("hesap" in log || "yerel" in log)
    }

    @Test
    fun `hesap silinemezse yarim kalir, yeniden denenince tamamlanir`() {
        remote.account = RemoteResult.UNKNOWN
        assertEquals(DeletionResult.AccountLeft, run())
        assertEquals(DeletionStage.ACCOUNT, local.stage)
        assertFalse("yerel" in log)

        // İkinci denemede sunucuya ulaşılamaması kilidi kaldırmaz.
        remote.codes = null
        assertEquals(DeletionResult.Unreachable(resumed = true), run())
        assertEquals(DeletionStage.ACCOUNT, local.stage)
        assertFalse("sürdür" in log)

        remote.codes = emptyList()
        remote.account = RemoteResult.DONE
        assertEquals(DeletionResult.Deleted, run())
        assertNull(local.stage)
    }

    @Test
    fun `hesap silinmis ama yaniti gelmemisse yeniden denemede temizlik yapilir`() {
        local.stage = DeletionStage.ACCOUNT
        remote.password = PasswordResult.WRONG
        assertEquals(DeletionResult.NotStarted(PasswordResult.WRONG), run())
        remote.gone = true
        assertEquals(DeletionResult.Deleted, run())
        assertTrue("yerel" in log)
    }

    @Test
    fun `yalnizca silinen hesabin anahtarlari temizlenir`() {
        val keys = AccountKeys.of("u1")
        assertTrue(
            keys.containsAll(
                listOf("my_list_u1", "favorites_u1", "notes_u1", "pending_sync_u1", "cloud_seen_myList_u1", "cloud_seen_favorites_u1", "cloud_seen_notes_u1", "cloud_synced_u1", "friends_likes_seen_u1", "goals_u1", "people_u1", "people_known_u1", "own_lists_u1", "shared_lists_u1", "own_lists_leftover_u1", "together_seen_u1")
            )
        )
        assertTrue(keys.all { it.endsWith("_u1") || it == "pending_sync_u1_unreadable" })
        assertTrue(listOf("my_list", "my_list_guest", "favorites_guest", "notes_guest", "guest_merged_keys", "my_list_u2").none { it in keys })
    }
}
