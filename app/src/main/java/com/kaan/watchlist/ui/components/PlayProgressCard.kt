package com.kaan.watchlist.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.util.PlayProgressItem
import com.kaan.watchlist.util.UiText

/** "Play'de devam et" kartı: geniş görsel + ilerleme çizgisi, ad, kalan süre (dizide sezon/bölüm). */
@Composable
fun PlayProgressCard(item: PlayProgressItem, backdropPath: String?, onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false) {
    Column(modifier = modifier.width(if (large) 272.dp else 214.dp).tvFocusable(shape = Shapes.wideCard, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(if (large) 153.dp else 120.dp).clip(Shapes.wideCard)) {
            Artwork(UiText.backdropUrl(backdropPath) ?: item.posterUrl, item.title, Modifier.fillMaxSize(), Shapes.wideCard)
            ProgressLine(item.percent / 100f, Modifier.align(Alignment.BottomCenter), minShown = 0.08f)
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(UiText.playProgress(item, withType = true), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
