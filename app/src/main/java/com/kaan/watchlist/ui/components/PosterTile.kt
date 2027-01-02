package com.kaan.watchlist.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.util.UiText

/** Oyuncu ve liste sayfalarındaki afiş: izlenende açık renkli onay işareti, altında ad ve kısa bilgi. */
@Composable
fun PosterTile(
    posterUrl: String,
    title: String,
    subtitle: String?,
    watched: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleColor: Color = TextSecondary,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    corner: @Composable BoxScope.() -> Unit = {}
) {
    Column(
        modifier.fillMaxWidth().tvFocusable(shape = Shapes.poster, focusRequester = focusRequester, onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            Artwork(posterUrl, title, Modifier.fillMaxSize())
            if (watched) {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(28.dp).clip(CircleShape).background(ButtonLight), contentAlignment = Alignment.Center) {
                    WlIcon(R.drawable.ic_wl_check, tint = OnButtonLight, size = 17.dp, description = stringResource(R.string.my_list_tab_watched))
                }
            }
            corner()
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Kişinin fotoğrafı; yoksa adının baş harfi. Boyutu [modifier] verir. */
@Composable
fun PersonPhoto(photoUrl: String, name: String, modifier: Modifier, letterSize: Dp, alignment: Alignment = Alignment.Center) {
    Box(modifier.background(SurfaceColor).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (photoUrl.isEmpty()) {
            val size = with(LocalDensity.current) { letterSize.toSp() }
            Text(
                name.trim().take(1).uppercase(UiText.locale), color = TextSoft, maxLines = 1,
                style = MaterialTheme.typography.displayMedium.copy(fontSize = size, lineHeight = size * 1.2f, fontWeight = FontWeight.ExtraBold)
            )
        } else {
            AsyncImage(photoUrl, contentDescription = null, contentScale = ContentScale.Crop, alignment = alignment, modifier = Modifier.fillMaxSize())
        }
    }
}
