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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.CheckBlue
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.SelectedSurface
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.util.DeviceUtils
import com.kaan.watchlist.viewmodel.UiMessage
import kotlin.math.ceil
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
fun SectionTitle(title: String, modifier: Modifier = Modifier, side: Dp = ScreenPadding) {
    val style = MaterialTheme.typography.titleLarge
    Text(
        title,
        style = if (side > ScreenPadding) style.copy(fontSize = 21.sp, lineHeight = 26.sp) else style,
        color = TextPrimary,
        modifier = modifier.padding(start = side, end = side, bottom = if (side > ScreenPadding) 14.dp else 12.dp)
    )
}

/** Telefonda 3 sütun, geniş ekranda sığdığı kadar. */
@Composable
fun posterGridCells(): GridCells =
    if (LocalConfiguration.current.screenWidthDp < 600) GridCells.Fixed(3) else GridCells.Adaptive(128.dp)

/** Afiş ızgarasının sütun sayısı: telefonda 3, geniş ekranda 6 (sığmazsa daha az). */
fun posterColumns(window: WindowSize): Int = when {
    window.isPhone -> 3
    window.width >= 1100.dp -> 6
    window.isWide -> 5
    else -> 4
}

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
fun SkeletonRow(color: Color, wide: Boolean = false, side: Dp = ScreenPadding) {
    Column(Modifier.padding(start = side, bottom = 28.dp).clipToBounds()) {
        SkeletonBox(color, Modifier.width(150.dp).height(20.dp))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat((if (wide) 2 else 3) * (if (side > ScreenPadding) 3 else 1)) {
                SkeletonBox(color, if (wide) Modifier.width(214.dp).height(120.dp) else Modifier.width(116.dp).height(174.dp))
            }
        }
    }
}

/**
 * Giriş ve kayıt ekranının zemini: hafif eğik, yan yana kayık duran afişler. Telefonda üst yarıda, geniş ekranda sağda.
 * Yalnızca dekor; tıklanmaz, odak almaz, ekran okuyucuda okunmaz. Afiş yoksa sade zemin kalır.
 */
@Composable
fun PosterCollage(posters: List<String>, wide: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.clipToBounds().focusProperties { canFocus = false }.clearAndSetSemantics { }) {
        if (posters.size < 8) return@Box
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val gap = if (wide) 18.dp else 12.dp
            val cardWidth = if (wide) 178.dp else 121.dp
            val columns = if (wide) ceil(maxWidth * 0.75f / (cardWidth + gap)).toInt().coerceAtLeast(3) else ceil((maxWidth + 130.dp) / (cardWidth + gap)).toInt()
            val rows = if (wide) ceil((maxHeight + 300.dp) / (cardWidth * 1.5f + gap)).toInt() else 3
            val tops = if (wide) listOf(0, -120, -40, -170, -80) else listOf(0, -64, -18, -90, -40)
            Row(
                modifier = Modifier
                    .align(if (wide) Alignment.TopEnd else Alignment.TopStart)
                    .wrapContentSize(if (wide) Alignment.TopEnd else Alignment.TopStart, unbounded = true)
                    .offset(x = if (wide) 90.dp else (-60).dp, y = if (wide) (-130).dp else (-70).dp)
                    .graphicsLayer { rotationZ = -9f },
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                repeat(columns) { column ->
                    Column(Modifier.graphicsLayer { translationY = tops[column % tops.size].dp.toPx() }, verticalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(rows) { row ->
                            AsyncImage(
                                model = posters[(column * rows + row) % posters.size],
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(cardWidth).aspectRatio(2f / 3f).clip(if (wide) RoundedCornerShape(16.dp) else Shapes.poster)
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(if (wide) sideScrim(0.34f to 1f, 0.52f to 0.75f, 0.8f to 0.12f) else scrim(0f to 0.18f, 0.22f to 0.3f, 0.41f to 0.9f, 0.48f to 1f)))
    }
}

/** Ekranın altındaki kısa bilgi; "Geri al" varsa daha uzun durur. */
@Composable
fun MessageBar(message: UiMessage?, onUndo: (UiMessage) -> Unit, onTimeout: (Int) -> Unit, modifier: Modifier = Modifier, undoFocus: FocusRequester? = null) {
    if (message == null) return
    val isTv = rememberIsTv()
    LaunchedEffect(message.id) {
        delay(if (message.onUndo == null) (if (message.highlight) 7_000L else 2_500L) else if (isTv) 12_000L else if (message.highlight) 10_000L else 6_000L)
        onTimeout(message.id)
    }
    Row(
        modifier = modifier
            .padding(horizontal = ScreenPadding)
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .shadow(12.dp, Shapes.button)
            .clip(Shapes.button)
            .background(if (message.highlight) ButtonLight else SelectedSurface)
            .heightIn(min = 52.dp)
            .padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            message.text,
            style = if (message.highlight) MaterialTheme.typography.titleMedium.copy(lineHeight = 21.sp) else MaterialTheme.typography.labelMedium,
            color = if (message.highlight) OnButtonLight else TextPrimary,
            maxLines = if (message.highlight) 5 else 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = if (message.highlight) 10.dp else 0.dp)
        )
        if (message.onUndo != null) {
            TextAction(stringResource(message.action), { onUndo(message) }, color = if (message.highlight) CheckBlue else AccentText, focusRequester = undoFocus)
        }
    }
}
