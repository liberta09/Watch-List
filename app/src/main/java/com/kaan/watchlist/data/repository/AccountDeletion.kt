package com.kaan.watchlist.data.repository

import android.content.SharedPreferences

/** Buluta yazılan bir silme isteğinin sonucu. */
enum class RemoteResult {
    DONE,
    /** Sunucu reddetti; kayıt kesin olarak duruyor. */
    REFUSED,
    /** Yanıt gelmedi; silinmiş de olabilir, duruyor da. */
    UNKNOWN
}

enum class PasswordResult { OK, WRONG, TOO_MANY, NETWORK, UNKNOWN }

/** Silmenin geri dönüşü olmayan adımları. Uygulama kapansa da cihazda durur. */
enum class DeletionStage {
    /** Arkadaşlar verisinin (kullanıcı adı, profil, kopya, arkadaşlıklar, istekler, beğeniler) silinmesi istendi. */
    SOCIAL,
    /** Buluttaki listenin silinmesi istendi. */
    CLOUD,
    /** Bulut listesi silindi, hesabın silinmesi istendi. */
    ACCOUNT,
    /** Hesap silindi; yerel kayıtların temizliği kaldı. */
    FINISHED
}

interface AccountRemote {
    suspend fun checkPassword(password: String): PasswordResult

    /** Hesabın paylaşım kodları; sunucudan okunamadıysa null. */
    suspend fun sharedCodes(uid: String): List<String>?
    suspend fun deleteShared(uid: String, code: String): RemoteResult

    /** Arkadaşlar düğümlerindeki bütün izler. Özelliği hiç açmamış hesapta yapılacak bir şey yoktur. */
    suspend fun deleteSocial(uid: String): RemoteResult
    suspend fun deleteUserData(uid: String): RemoteResult

    /** Oturum açık olan hesabı siler; hesap zaten yoksa da [RemoteResult.DONE]. */
    suspend fun deleteAccount(): RemoteResult

    /** Sunucu bu hesabın olmadığını kesin olarak söylüyorsa true. */
    suspend fun isAccountGone(): Boolean
}

interface AccountLocal {
    fun stage(uid: String): DeletionStage?
    fun setStage(uid: String, stage: DeletionStage?)

    /** Hesabın dinleyicilerini, bekleyen gönderimlerini ve Trakt işini durdurur. */
    fun pause(uid: String)
    fun resume(uid: String)

    /** Yalnızca bu hesaba ait yerel kayıtları ve [stage] bilgisini siler. */
    fun forget(uid: String)
}

sealed class DeletionResult {
    object Deleted : DeletionResult()

    /** Şifre doğrulanamadı; hiçbir şeye dokunulmadı. */
    data class NotStarted(val reason: PasswordResult) : DeletionResult()

    /** Sunucuya ulaşılamadı. [resumed]: önceki deneme yarım kalmıştı ve hâlâ öyle. */
    data class Unreachable(val resumed: Boolean) : DeletionResult()

    /** Paylaşımların bir kısmı silinemedi; liste ve hesap duruyor. */
    data class SharesLeft(val deleted: Int, val left: Int) : DeletionResult()

    /** Paylaşımlar silindi, arkadaşlar verisinin silindiği doğrulanamadı; liste ve hesap duruyor. */
    object FriendsUnknown : DeletionResult()

    /** Paylaşımlar silindi, liste ve hesap kesin olarak duruyor. */
    object ListKept : DeletionResult()

    /** Paylaşımlar silindi, listenin silindiği doğrulanamadı, hesap duruyor. */
    object ListUnknown : DeletionResult()

    /** Paylaşımlar ve liste silindi, hesap silinemedi. */
    object AccountLeft : DeletionResult()
}

/**
 * Hesap silmenin sırası. Android'siz, birim testli. Bulut listesinin silinmesi istendiği andan itibaren [DeletionStage]
 * cihazda durur ve bu hesabın yerel listesi hesap silinene kadar buluta hiç yazılmaz ([DeletionGuard]).
 */
class AccountDeletion(private val remote: AccountRemote, private val local: AccountLocal) {

    suspend fun run(uid: String, password: String): DeletionResult {
        val check = remote.checkPassword(password)
        if (check != PasswordResult.OK) {
            // Önceki denemede hesap silinmiş ama yanıtı gelmemişse şifre artık doğrulanamaz.
            if (local.stage(uid) == DeletionStage.ACCOUNT && check == PasswordResult.WRONG && remote.isAccountGone()) return finish(uid)
            return DeletionResult.NotStarted(check)
        }

        val resumed = local.stage(uid) != null
        local.pause(uid)

        val codes = remote.sharedCodes(uid)
        if (codes == null) {
            if (!resumed) local.resume(uid)
            return DeletionResult.Unreachable(resumed)
        }
        var deleted = 0
        for (code in codes) {
            // Yanıt vermeyen sunucuda her kod için ayrı ayrı beklenmez.
            if (remote.deleteShared(uid, code) != RemoteResult.DONE) break
            deleted++
        }
        if (deleted < codes.size) {
            if (!resumed) local.resume(uid)
            return DeletionResult.SharesLeft(deleted, codes.size - deleted)
        }

        // Ne silineceği users altındaki kayıttan okunduğu için listeden önce yapılır.
        if (!resumed) local.setStage(uid, DeletionStage.SOCIAL)
        when (remote.deleteSocial(uid)) {
            RemoteResult.DONE -> Unit
            RemoteResult.UNKNOWN -> return DeletionResult.FriendsUnknown
            RemoteResult.REFUSED -> {
                if (resumed) return DeletionResult.FriendsUnknown
                local.setStage(uid, null)
                local.resume(uid)
                return DeletionResult.ListKept
            }
        }

        if (local.stage(uid) == DeletionStage.SOCIAL) local.setStage(uid, DeletionStage.CLOUD)
        when (remote.deleteUserData(uid)) {
            RemoteResult.DONE -> Unit
            RemoteResult.UNKNOWN -> return DeletionResult.ListUnknown
            RemoteResult.REFUSED -> {
                if (resumed) return DeletionResult.ListUnknown
                local.setStage(uid, null)
                local.resume(uid)
                return DeletionResult.ListKept
            }
        }

        local.setStage(uid, DeletionStage.ACCOUNT)
        if (remote.deleteAccount() != RemoteResult.DONE) return DeletionResult.AccountLeft
        return finish(uid)
    }

    private fun finish(uid: String): DeletionResult {
        local.setStage(uid, DeletionStage.FINISHED)
        local.forget(uid)
        return DeletionResult.Deleted
    }
}

/** Silinen hesabın verisi geri yazılmasın diye bütün gönderimlerin baktığı yer; süreç genelinde tektir. */
object DeletionGuard {
    private const val PREFIX = "account_deletion_"

    /** Şu an silinmekte olan hesap. Hiçbir şey silinmeden vazgeçilirse kalkar, uygulama kapanınca da unutulur. */
    @Volatile var pausedUid: String? = null

    fun key(uid: String) = PREFIX + uid

    fun stage(prefs: SharedPreferences, uid: String): DeletionStage? =
        prefs.getString(key(uid), null)?.let { name -> DeletionStage.entries.find { it.name == name } }

    fun isBlocked(prefs: SharedPreferences, uid: String): Boolean = pausedUid == uid || prefs.contains(key(uid))

    /** Silindiği halde uygulama kapandığı için yerel kayıtları temizlenememiş hesaplar. */
    fun unfinished(prefs: SharedPreferences): List<String> =
        prefs.all.filter { (key, value) -> key.startsWith(PREFIX) && value == DeletionStage.FINISHED.name }.keys.map { it.removePrefix(PREFIX) }
}

/** Bir hesabın `watchlist_prefs` içindeki kayıtları. Misafirin ve başka hesapların anahtarları buraya girmez. */
object AccountKeys {
    const val SHARED_LISTS = "shared_lists_"

    fun of(uid: String): Set<String> =
        LocalOwnerRules.EMPTY_VALUES.keys.map { LocalOwnerRules.backupKey(it, uid) }.toSet() +
            SyncNode.entries.map { cloudSeen(uid, it) } +
            setOf(
                LocalOwnerRules.cloudSyncedKey(uid), pendingSync(uid), "${pendingSync(uid)}_unreadable",
                guestDeclined(uid), yearCard(uid), alarmMemory(uid), alarmIntro(uid), DeletionGuard.key(uid),
                friendSettings(uid), friendChanges(uid), friendLikesSeen(uid), goals(uid), people(uid), knownTitles(uid), lists(uid), sharedLists(uid), listLeftovers(uid), roundMatches(uid)
            )

    fun cloudSeen(uid: String, node: SyncNode) = "cloud_seen_${node.path}_$uid"
    fun pendingSync(uid: String) = "pending_sync_$uid"
    fun alarmMemory(owner: String) = "alarm_memory_$owner"
    fun alarmIntro(owner: String) = "alarm_intro_$owner"
    fun yearCard(owner: String) = "year_card_closed_$owner"
    /** Arkadaşlar ayarının son bilinen hali; internetsiz açılışta hareketlerin yazılıp yazılmayacağını söyler. */
    fun friendSettings(uid: String) = "friends_settings_$uid"
    /** Arkadaşlara gidecek, henüz gönderilmemiş hareketler. */
    fun friendChanges(uid: String) = "friends_changes_$uid"
    /** Kullanıcının gördüğü beğeniler: "hareketId|beğenenUid". */
    fun friendLikesSeen(uid: String) = "friends_likes_seen_$uid"
    /** Yıllık film hedefleri ve buluta gönderilmeyi bekleyen değişiklikleri. */
    fun goals(owner: String) = "goals_$owner"
    /** Alarm kurulan oyuncular ve buluta gönderilmeyi bekleyen değişiklikleri. */
    fun people(owner: String) = "people_$owner"
    /** Alarm kurulan oyuncuların bilinen yapımları; yalnızca bu cihazda. */
    fun knownTitles(owner: String) = "people_known_$owner"
    /** Kullanıcının kendi listeleri ve buluta gönderilmeyi bekleyen değişiklikleri. */
    fun lists(owner: String) = "own_lists_$owner"
    /** Ortak listelerin son görülen hali; internetsiz açılınca gösterilir, çıkış yapınca silinir. */
    fun sharedLists(uid: String) = "$SHARED_LISTS$uid"
    /** Liste başka cihazda ortak yapılınca bu cihazda bekleyen yapımlar. */
    fun listLeftovers(uid: String) = "own_lists_leftover_$uid"
    /** Kendiliğinden açılmış eşleşmeler: "arkadaş|tur|yapım". */
    fun roundMatches(uid: String) = "together_seen_$uid"
    fun guestDeclined(uid: String) = "guest_merge_declined_$uid"
}
