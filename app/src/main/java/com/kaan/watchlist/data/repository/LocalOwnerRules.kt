package com.kaan.watchlist.data.repository

import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.PersonAlarm
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.hasMedia
import com.kaan.watchlist.domain.model.mediaKey

/**
 * Yerel verinin sahibi (hesabın uid'si veya "guest"). `my_list`, `favorites`, `notes` ve `alarms` her zaman etkin
 * sahibin kopyasıdır (widget, AlarmWorker ve WatchListItemsProvider bunları okur); diğer sahiplerin verisi
 * `{anahtar}_{sahip}` yedeğinde durur ve hiç silinmez. Android'siz, birim testli.
 */
object LocalOwnerRules {
    const val GUEST = "guest"
    const val KEY_LOCAL_OWNER = "local_owner"

    const val KEY_MY_LIST = "my_list"
    const val KEY_FAVORITES = "favorites"
    const val KEY_NOTES = "notes"
    const val KEY_ALARMS = "alarms"

    val EMPTY_VALUES: Map<String, String> = linkedMapOf(KEY_MY_LIST to "[]", KEY_FAVORITES to "[]", KEY_NOTES to "{}", KEY_ALARMS to "{}")

    fun ownerOf(uid: String?): String = uid ?: GUEST

    fun backupKey(key: String, owner: String): String = "${key}_$owner"

    /**
     * Bu hesabın bulut verisi bu cihaza en az bir kez tam indi mi. İnmediyse yerel liste eksiktir ve bulutun
     * üzerine yazılamaz.
     */
    fun cloudSyncedKey(uid: String): String = "cloud_synced_$uid"

    /**
     * Uygulamanın kendiliğinden yaptığı (kullanıcının istemediği) buluta yazma yapılabilir mi: liste bu oturumda
     * buluttan inmiş olmalı. Önceki oturumlardaki [cloudSyncedKey] yetmez; yerel kopya o zamandan beri eskimiş olabilir.
     */
    fun canAutoWrite(currentUid: String?, dataOwner: String?, loadedThisSession: Boolean): Boolean =
        currentUid != null && dataOwner == currentUid && loadedThisSession

    /**
     * Sahibi [newOwner] yapmak için tek seferde yazılacak değerler; değişiklik yoksa boş.
     * `local_owner` yoksa (eski kurulum) etkin veri olduğu gibi [newOwner]'a ait sayılır.
     */
    fun switchPlan(read: (String) -> String?, newOwner: String): Map<String, String> {
        val oldOwner = read(KEY_LOCAL_OWNER)
        if (oldOwner == newOwner) return emptyMap()

        val plan = linkedMapOf<String, String>()
        if (oldOwner == null) {
            if (newOwner != GUEST) plan[cloudSyncedKey(newOwner)] = "true"
        } else {
            for ((key, empty) in EMPTY_VALUES) {
                plan[backupKey(key, oldOwner)] = read(key) ?: empty
                plan[key] = read(backupKey(key, newOwner)) ?: empty
            }
        }
        plan[KEY_LOCAL_OWNER] = newOwner
        return plan
    }

    /** Trakt yalnızca bağlantıyı kuran hesap açıkken kullanılır; misafirken hiç kullanılmaz. */
    fun canUseTrakt(connectionOwner: String?, currentUid: String?): Boolean =
        currentUid != null && connectionOwner == currentUid

    /** Başka bir gerçek hesap girdiyse eski bağlantı kesilir; çıkış yapmak (misafir) bağlantıyı kesmez. */
    fun shouldDisconnectTrakt(connectionOwner: String?, currentUid: String?): Boolean =
        currentUid != null && connectionOwner != null && connectionOwner != currentUid
}

data class OwnerData(
    val myList: List<MediaItem> = emptyList(),
    val favorites: List<MediaItem> = emptyList(),
    val notes: Map<Int, String> = emptyMap(),
    /** Anahtar: "TV_1396". */
    val alarms: Map<String, MediaAlarm> = emptyMap(),
    /** Yıl -> film hedefi. Bu ve sonrakiler yalnızca yedekte doludur; misafir listesiyle taşınmaz. */
    val goals: Map<Int, Int> = emptyMap(),
    val people: List<PersonAlarm> = emptyList(),
    val lists: List<OwnList> = emptyList()
) {
    val isEmpty: Boolean
        get() = myList.isEmpty() && favorites.isEmpty() && notes.isEmpty() && alarms.isEmpty() && goals.isEmpty() && people.isEmpty() && lists.isEmpty()
}

object GuestMergeRules {

    /** Misafir verisindeki kayıtların kimlikleri; hesaba eklenmiş olanlar bunlarla hatırlanır. */
    fun keys(data: OwnerData): Set<String> =
        (data.myList.map { "L_${it.type}_${it.id}" } +
            data.favorites.map { "F_${it.type}_${it.id}" } +
            data.notes.keys.map { "N_$it" } +
            data.alarms.keys.map { "A_$it" }).toSet()

    /** Daha önce bir hesaba eklenmemiş misafir kayıtları. */
    fun pending(guest: OwnerData, mergedKeys: Set<String>): OwnerData = OwnerData(
        myList = guest.myList.filter { "L_${it.type}_${it.id}" !in mergedKeys },
        favorites = guest.favorites.filter { "F_${it.type}_${it.id}" !in mergedKeys },
        notes = guest.notes.filterKeys { "N_$it" !in mergedKeys },
        alarms = guest.alarms.filterKeys { "A_$it" !in mergedKeys }
    )

    /** Giriş yapılmamışken ve cihazda henüz bir hesaba eklenmemiş misafir verisi varken. */
    fun isLoginNoteVisible(signedIn: Boolean, pending: OwnerData): Boolean = !signedIn && !pending.isEmpty

    /** Hesabın bulut verisi inmeden ekleme yapılamaz; satır da o zamana kadar görünmez. */
    fun isSettingsRowVisible(signedIn: Boolean, cloudLoaded: Boolean, pending: OwnerData): Boolean =
        signedIn && cloudLoaded && !pending.isEmpty

    /**
     * [extra] içindeki yalnızca eksik kayıtları ekler (id + tür). Hesaptaki kayıt, puan ve notlar değişmez; yapım
     * hesabın diğer listesinde zaten varsa oradaki kayıt (puanı, izlenme durumu) esas alınır.
     */
    fun merge(account: OwnerData, extra: OwnerData): OwnerData {
        val addedToList = extra.myList.distinctBy { it.mediaKey }
            .filterNot { account.myList.hasMedia(it.id, it.type) }
            .map { account.favorites.findMedia(it.id, it.type) ?: it }
        val addedToFavorites = extra.favorites.distinctBy { it.mediaKey }
            .filterNot { account.favorites.hasMedia(it.id, it.type) }
            .map { account.myList.findMedia(it.id, it.type) ?: addedToList.findMedia(it.id, it.type) ?: it }

        val listKeys = (account.myList + addedToList).map { it.mediaKey }.toSet()
        val favoriteKeys = (account.favorites + addedToFavorites).map { it.mediaKey }.toSet()
        fun flagged(item: MediaItem) =
            item.copy(isInList = item.mediaKey in listKeys, isFavorite = item.mediaKey in favoriteKeys)

        return OwnerData(
            myList = account.myList.map {
                if (addedToFavorites.hasMedia(it.id, it.type)) it.copy(isFavorite = true) else it
            } + addedToList.map(::flagged),
            favorites = account.favorites.map {
                if (addedToList.hasMedia(it.id, it.type)) it.copy(isInList = true) else it
            } + addedToFavorites.map(::flagged),
            notes = extra.notes + account.notes,
            alarms = extra.alarms + account.alarms
        )
    }
}
