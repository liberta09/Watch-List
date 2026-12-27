package com.kaan.watchlist.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private val AppColorScheme = darkColorScheme(
    primary = AccentLine,
    onPrimary = OnButtonLight,
    background = AppBackground,
    onBackground = TextPrimary,
    surface = SurfaceColor,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = SurfaceColor,
    surfaceContainerLow = SurfaceColor,
    secondary = SelectedSurface,
    onSecondary = TextPrimary,
    outline = OutlineColor,
    outlineVariant = Hairline,
    error = ErrorText
)

object Shapes {
    val poster = RoundedCornerShape(12.dp)
    val wideCard = RoundedCornerShape(14.dp)
    val button = RoundedCornerShape(14.dp)
    val chip = RoundedCornerShape(12.dp)
    val small = RoundedCornerShape(8.dp)
    val dialog = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(32.dp)
}

/** Ekranların yan boşluğu. */
val ScreenPadding = 20.dp

@Composable
fun WatchListTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColorScheme, typography = Typography) {
        CompositionLocalProvider(
            LocalContentColor provides TextPrimary,
            LocalTextStyle provides Typography.bodyLarge,
            content = content
        )
    }
}
