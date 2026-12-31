package com.kaan.watchlist.domain.model

/** Dizinin bir bölümü ve TMDB'deki tarihi ("yyyy-MM-dd"). */
data class Airing(val season: Int, val episode: Int, val date: String? = null)

/** Yapım hakkında bilinen son tarih bilgisi; internet yokken bildirim bununla gelir. */
data class AlarmInfo(
    val next: Airing? = null,
    val last: Airing? = null,
    val release: String? = null,
    val status: String? = null
)

/**
 * Kullanıcının alarm kurduğu yapım. Listeden ayrı tutulur (users/{uid}/alarms/TV_1396): eski sürümler liste
 * kayıtlarını yeniden yazdığı için MediaItem içinde dursa kaybolurdu.
 */
data class MediaAlarm(
    val type: MediaType,
    val id: Int,
    val title: String,
    val posterPath: String? = null,
    val episodes: Boolean = false,
    val seasons: Boolean = false,
    val announcements: Boolean = false,
    val release: Boolean = false,
    /** 0: aynı gün, 1: 1 gün önce, 7: 1 hafta önce. */
    val daysBefore: Int = 0,
    val createdAt: Long = 0,
    val known: AlarmInfo = AlarmInfo()
) {
    val key: String get() = keyOf(type, id)
    val hasChoice: Boolean get() = episodes || seasons || announcements || release

    companion object {
        val DAYS_BEFORE = listOf(0, 1, 7)
        fun keyOf(type: MediaType, id: Int): String = "${type}_$id"
    }
}
