package com.kaan.watchlist.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kaan.watchlist.ui.theme.AppBackground

/** Zemin renginin verilen yerlerdeki saydamlıkları (0: yer, 1: örtücülük). */
fun scrim(vararg stops: Pair<Float, Float>): Brush =
    Brush.verticalGradient(*stops.map { (at, alpha) -> at to AppBackground.copy(alpha = alpha) }.toTypedArray())

fun sideScrim(vararg stops: Pair<Float, Float>): Brush =
    Brush.horizontalGradient(*stops.map { (at, alpha) -> at to AppBackground.copy(alpha = alpha) }.toTypedArray())

/** Sayfanın üstündeki sinema görseli; altı zemine karışır. Görsel yoksa koyu zemin kalır. */
@Composable
fun Backdrop(url: String?, height: Dp, vararg scrims: Brush, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(height)) {
        if (!url.isNullOrEmpty()) {
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.25f), modifier = Modifier.fillMaxSize()
            )
            scrims.forEach { Box(Modifier.fillMaxSize().background(it)) }
            // Yuvarlama yüzünden görselin son piksel satırı kararmanın altından görünebiliyor.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(AppBackground))
        }
    }
}

/** Izgaranın yan boşluğunu aşıp ekranın kenarına kadar uzar. */
fun Modifier.layoutBleed(side: Dp): Modifier = layout { measurable, constraints ->
    val extra = side.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** Ayarlar görselinin kararması; ad ve sayılar açık renkli sahnede de okunur. */
val ProfileScrim: Brush = scrim(0f to 0.35f, 0.28f to 0.4f, 0.5f to 0.68f, 0.8f to 0.9f, 1f to 1f)
