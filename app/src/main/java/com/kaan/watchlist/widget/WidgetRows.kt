package com.kaan.watchlist.widget

/**
 * Verilen yüksekliğe "Bu Hafta" ve "Kaldığın Yer" bölümlerinden kaçar satır sığdığı. Satırlar yazı boyutuyla uzar.
 * Son satırın alt yazısı kesilmesin diye sığmayan satır hiç çizilmez; "Kaldığın Yer" en az bir satır alır.
 */
internal fun widgetRows(heightDp: Float, fontScale: Float, thisWeek: Int, continueWatching: Int): Pair<Int, Int> {
    val space = heightDp - 52f - 51f * fontScale
    val rows = (space / (4f + 33f * fontScale)).toInt().coerceAtLeast(2)
    val week = thisWeek.coerceAtMost(3).coerceAtMost(rows - 1)
    // Boş bölümün açıklama yazısı da bir satırlık yer tutar.
    return week to continueWatching.coerceAtMost(2).coerceAtMost(rows - week.coerceAtLeast(1))
}
