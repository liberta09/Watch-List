package com.kaan.watchlist.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.SelectedSurface
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.util.DeviceUtils
import com.kaan.watchlist.viewmodel.UiMessage
import kotlinx.coroutines.delay

@Composable
fun rememberIsTv(): Boolean {
    val context = LocalContext.current
    return remember { DeviceUtils.isTv(context) }
}

/** TV'de açılan ekranın veya pencerenin ilk odağı; dokunmatik cihazda bir şey yapmaz. */
@Composable
fun RequestTvFocus(requester: FocusRequester, key: Any? = Unit) {
    val isTv = rememberIsTv()
    LaunchedEffect(key) {
        if (!isTv) return@LaunchedEffect
        repeat(10) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(50)
        }
    }
}

/** Görselin üst kısmı durum çubuğunun altından çıktı mı? */
fun LazyListState.scrolledPastTop(): Boolean = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 600

/** Sayfa kaydırılınca içerik saat ve simgelerin arkasına karışmasın diye durum çubuğunu koyulaştırır. */
@Composable
fun StatusBarShade(visible: Boolean) {
    if (visible) Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(AppBackground.copy(alpha = 0.88f)))
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary,
        modifier = modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = 12.dp)
    )
}

/** Telefonda 3 sütun, geniş ekranda sığdığı kadar. */
@Composable
fun posterGridCells(): GridCells =
    if (LocalConfiguration.current.screenWidthDp < 600) GridCells.Fixed(3) else GridCells.Adaptive(128.dp)

/** Yazının altındaki görselle karıştığı kararma: üstte hafif, altta zemine tam karışır. */
fun heroScrim(): Brush = Brush.verticalGradient(
    0f to AppBackground.copy(alpha = 0.55f),
    0.25f to AppBackground.copy(alpha = 0.12f),
    0.45f to AppBackground.copy(alpha = 0.25f),
    0.68f to AppBackground.copy(alpha = 0.78f),
    0.9f to AppBackground,
    1f to AppBackground
)

@Composable
fun skeletonColor(): Color {
    val alpha by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "skeletonAlpha"
    )
    return SurfaceColor.copy(alpha = alpha)
}

@Composable
fun SkeletonBox(color: Color, modifier: Modifier) = Box(modifier.clip(Shapes.poster).background(color))

@Composable
fun SkeletonGrid(modifier: Modifier = Modifier, rows: Int = 3) {
    val color = skeletonColor()
    val label = stringResource(R.string.general_loading)
    BoxWithConstraints(modifier.semantics { contentDescription = label }) {
        val columns = if (maxWidth < 600.dp) 3 else (maxWidth / 140.dp).toInt()
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(columns) {
                        Column(Modifier.weight(1f)) {
                            SkeletonBox(color, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                            Spacer(Modifier.height(8.dp))
                            SkeletonBox(color, Modifier.fillMaxWidth(0.8f).height(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkeletonRow(color: Color, wide: Boolean = false) {
    Column(Modifier.padding(start = ScreenPadding, bottom = 28.dp).clipToBounds()) {
        SkeletonBox(color, Modifier.width(150.dp).height(20.dp))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(if (wide) 2 else 3) {
                SkeletonBox(color, if (wide) Modifier.width(214.dp).height(120.dp) else Modifier.width(116.dp).height(174.dp))
            }
        }
    }
}

/**
 * Giriş ve kayıt ekranının üst yarısı: hafif eğik, yan yana kayık duran afişler. Yalnızca dekor; tıklanmaz, odak
 * almaz, ekran okuyucuda okunmaz. Afiş yoksa sade zemin kalır.
 */
@Composable
fun PosterCollage(posters: List<String>, modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().focusProperties { canFocus = false }.clearAndSetSemantics { }) {
        if (posters.size >= 8) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columns = maxOf(4, (maxWidth / 125.dp).toInt() + 2)
                val rows = 4
                val cardWidth = 122.dp
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { rotationZ = -9f }
                        .wrapUnbounded(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    repeat(columns) { column ->
                        Column(
                            modifier = Modifier.graphicsLayer { translationY = (if (column % 2 == 0) -46.dp else 34.dp).toPx() },
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            repeat(rows) { row ->
                                AsyncImage(
                                    model = posters[(column * rows + row) % posters.size],
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.width(cardWidth).aspectRatio(2f / 3f).clip(Shapes.poster)
                                )
                            }
                        }
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to AppBackground.copy(alpha = 0.25f),
                        0.45f to AppBackground.copy(alpha = 0.45f),
                        0.8f to AppBackground.copy(alpha = 0.92f),
                        1f to AppBackground
                    )
                )
            )
        }
    }
}

private fun Modifier.wrapUnbounded(): Modifier = wrapContentSize(Alignment.Center, unbounded = true)

/** Ekranın altındaki kısa bilgi; "Geri al" varsa daha uzun durur. */
@Composable
fun MessageBar(message: UiMessage?, onUndo: (UiMessage) -> Unit, onTimeout: (Int) -> Unit, modifier: Modifier = Modifier, undoFocus: FocusRequester? = null) {
    if (message == null) return
    val isTv = rememberIsTv()
    LaunchedEffect(message.id) {
        delay(if (message.onUndo == null) 2_500L else if (isTv) 12_000L else 6_000L)
        onTimeout(message.id)
    }
    Row(
        modifier = modifier
            .padding(horizontal = ScreenPadding)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .shadow(12.dp, Shapes.button)
            .clip(Shapes.button)
            .background(SelectedSurface)
            .heightIn(min = 52.dp)
            .padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(message.text, style = MaterialTheme.typography.labelMedium, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (message.onUndo != null) {
            TextAction(stringResource(R.string.general_undo), { onUndo(message) }, color = AccentText, focusRequester = undoFocus)
        }
    }
}
