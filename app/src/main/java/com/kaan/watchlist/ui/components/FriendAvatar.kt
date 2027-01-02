package com.kaan.watchlist.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.util.UiText

private val SelfBrush = Brush.linearGradient(listOf(AvatarTop, AvatarBottom))

/** Baş harfli daire. [color] null ise kullanıcının kendisidir. Dairenin yazısı, yazı boyutu ayarıyla büyüyüp taşmaz. */
@Composable
fun FriendAvatar(letter: String, color: Color?, size: Dp, modifier: Modifier = Modifier, border: Color? = null, borderWidth: Dp = 3.dp, textColor: Color = AppBackground) {
    val fontSize = with(LocalDensity.current) { (size * 0.4f).toSp() }
    Box(
        modifier
            .size(size)
            // Çerçeve altta tam daire, renk onun içinde: kenarda rengin ince bir hattı kalmaz.
            .then(if (border == null) Modifier else Modifier.background(border, CircleShape).padding(borderWidth))
            .background(if (color == null) SelfBrush else SolidColor(color), CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(
            letter.uppercase(UiText.locale), color = textColor, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.ExtraBold)
        )
    }
}

/** Üst üste binen daireler; her biri arkasındakinden [border] ile ayrılır. Renk null: kullanıcının kendisi. */
@Composable
fun AvatarStack(people: List<Pair<String, Color?>>, size: Dp, overlap: Dp, border: Color, modifier: Modifier = Modifier, extra: Int = 0, borderWidth: Dp = 3.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(-overlap)) {
        people.forEach { (letter, color) -> FriendAvatar(letter, color, size, border = border, borderWidth = borderWidth) }
        if (extra > 0) FriendAvatar("+$extra", SelectedSurface, size, border = border, textColor = TextPrimary)
    }
}

/** Simgenin köşesindeki altın renkli sayı. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    if (count <= 0) return
    Box(modifier.defaultMinSize(size, size).clip(CircleShape).background(WarmAccent).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        val fontSize = with(LocalDensity.current) { 11.dp.toSp() }
        Text(
            if (count > 99) "99+" else count.toString(), color = OnWarmAccent, maxLines = 1, modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize, lineHeight = fontSize * 1.2f, fontWeight = FontWeight.ExtraBold)
        )
    }
}
