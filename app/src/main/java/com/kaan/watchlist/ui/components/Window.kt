package com.kaan.watchlist.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** İçeriğe kalan alan. 600dp altı telefon, 840dp ve üstü geniş düzen; arası geniş düzenin dar hali. */
data class WindowSize(val width: Dp, val height: Dp, private val isTv: Boolean) {
    val isPhone: Boolean get() = width < 600.dp
    val isWide: Boolean get() = width >= 840.dp

    /** Yatay telefon gibi basık pencere: görseller ve yazılar küçülür, içerik kayar. */
    val isShort: Boolean get() = height < 480.dp

    /** Ekranın yan boşluğu. */
    val side: Dp get() = if (isPhone) 20.dp else if (isWide && !isTv) 64.dp else 32.dp
}

@Composable
fun rememberWindowSize(): WindowSize {
    val configuration = LocalConfiguration.current
    val isTv = rememberIsTv()
    val menu = if (isTv) SideMenuWidth + 16.dp else 0.dp
    return WindowSize(configuration.screenWidthDp.dp - menu, configuration.screenHeightDp.dp, isTv)
}
