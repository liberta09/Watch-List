package com.kaan.watchlist.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.NewEpisodeRules
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.ProgressTrack
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText

/** TMDB görseli; görsel yoksa yerinde yapımın adı yazar. */
@Composable
fun Artwork(url: String, title: String, modifier: Modifier = Modifier, shape: Shape = Shapes.poster, showTitle: Boolean = true) {
    Box(modifier.clip(shape).background(SurfaceColor), contentAlignment = Alignment.Center) {
        if (showTitle) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp).clearAndSetSemantics { }
            )
        }
        if (url.isNotEmpty()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** [minShown]: yuvarlak köşede kaybolmasın diye başlanmış yapımda çizilen en kısa pay. */
@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, height: Dp = 5.dp, minShown: Float = 0f, track: Color = ProgressTrack) {
    Box(modifier.fillMaxWidth().height(height).background(track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(if (progress > 0f) progress.coerceIn(minShown, 1f) else 0f).background(AccentLine))
    }
}

/** Dizide izlenen / toplam bölüm; hiç başlanmamışsa veya toplam bilinmiyorsa null. */
fun MediaItem.episodeProgress(): Float? {
    val total = totalEpisodes ?: return null
    if (type != MediaType.TV || total <= 0 || watchedEpisodes.isEmpty()) return null
    return (watchedEpisodes.size.toFloat() / total).coerceIn(0f, 1f)
}

@Composable
fun MediaCard(
    media: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    width: Dp = 124.dp,
    large: Boolean = false,
    title: String = media.title,
    subtitle: String? = null,
    subtitleColor: Color = TextSecondary,
    progress: Float? = media.episodeProgress(),
    showWatched: Boolean = media.isWatched,
    onToggleWatched: ((MediaItem) -> Unit)? = null,
    onToggleList: ((MediaItem) -> Unit)? = null
) {
    var showPreview by remember { mutableStateOf(false) }
    val shape = if (large) Shapes.wideCard else Shapes.poster

    Column(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.width(width))
            .tvFocusable(shape = shape, onClick = onClick, onLongClick = { showPreview = true })
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape)) {
            Artwork(media.posterUrl, media.title, Modifier.fillMaxSize(), shape)
            if (showWatched) {
                CheckMark(
                    checked = true,
                    description = stringResource(R.string.my_list_tab_watched),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                )
            }
            val shownProgress = progress?.takeIf { !showWatched }
            if (NewEpisodeRules.hasNew(media, System.currentTimeMillis())) {
                Text(
                    stringResource(R.string.card_new),
                    style = MaterialTheme.typography.labelSmall,
                    color = OnButtonLight,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 6.dp, bottom = if (shownProgress != null) 11.dp else 6.dp)
                        .clip(Shapes.small)
                        .background(WarmAccent)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            if (shownProgress != null) ProgressLine(shownProgress, Modifier.align(Alignment.BottomCenter), minShown = 0.14f)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle ?: media.year, style = MaterialTheme.typography.bodySmall, color = subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    if (showPreview) {
        MediaPreviewDialog(media, onDismiss = { showPreview = false }, onOpen = onClick, onToggleList, onToggleWatched)
    }
}

@Composable
fun MediaPreviewDialog(
    media: MediaItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onToggleList: ((MediaItem) -> Unit)?,
    onToggleWatched: ((MediaItem) -> Unit)?
) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss,
        buttons = {
            PrimaryButton(
                stringResource(R.string.card_go_to_details),
                onClick = { onDismiss(); onOpen() },
                modifier = Modifier.fillMaxWidth(),
                focusRequester = focus
            )
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onToggleList != null) {
                    // Listeden çıkarınca pencere kapanır; altta "Geri al" görünsün.
                    SecondaryButton(
                        stringResource(if (media.isInList) R.string.card_remove_from_list else R.string.card_add_to_list),
                        onClick = { if (media.isInList) onDismiss(); onToggleList(media) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                if (onToggleWatched != null) {
                    SecondaryButton(
                        stringResource(if (media.isWatched) R.string.card_mark_unwatched else R.string.card_mark_watched),
                        onClick = { onToggleWatched(media) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(media.posterUrl, media.title, Modifier.width(72.dp).aspectRatio(2f / 3f), Shapes.small, showTitle = false)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(media.title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        media.year.takeIf { it.isNotBlank() },
                        media.voteAverage?.takeIf { it > 0 }?.let { "${UiText.rating(it)} TMDB" },
                        media.userRating?.let { stringResource(R.string.my_list_your_rating, it) }
                    ).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary
                )
                if (media.genres.isNotEmpty()) {
                    Text(media.genres.take(2).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            media.overview.ifBlank { stringResource(R.string.card_no_description) },
            style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis
        )
    }
}
