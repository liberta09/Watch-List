package com.kaan.watchlist.screens

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.YearSummary
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.FilterChip
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.sideScrim
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.ImageDivider
import com.kaan.watchlist.ui.theme.SummaryPanel
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextOnImage
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.ShareImage
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.text.DateFormatSymbols
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val SHARE_WIDTH = 1080
private const val SHARE_HEIGHT = 1920

/** Görsel, 360x640dp'lik kartın üç katıdır; cihazın ekranından ve yazı boyutundan etkilenmez. */
private val ShareDensity = Density(3f, 1f)

/** Bir yılın özeti. Sayılar [YearSummary]'den gelir; telefonda tek kart, geniş ekranda tam sayfa görsel ve panel. */
@Composable
fun YearSummaryScreen(navController: NavController, viewModel: MediaViewModel, initialYear: Int?) {
    val myList by viewModel.myList.collectAsState()
    var year by rememberSaveable { mutableIntStateOf(initialYear ?: YearSummary.defaultYear()) }
    val years = remember(myList, year) { (YearSummary.years(myList) + year).distinct().sortedDescending() }
    val summary = remember(myList, year) { YearSummary.of(myList, year) }
    val window = rememberWindowSize()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)
    LaunchedEffect(Unit) { ShareImage.clearOld(context) }

    val layer = rememberGraphicsLayer()
    var job by remember { mutableStateOf<ShareJob?>(null) }
    var sharing by remember { mutableStateOf(false) }
    var error by remember(year) { mutableStateOf<String?>(null) }
    val shareTitle = stringResource(R.string.year_share)
    val shareFailed = stringResource(R.string.year_share_failed)
    val imagesFailed = stringResource(R.string.year_share_images)
    val share: () -> Unit = {
        if (!sharing) {
            sharing = true
            error = null
            scope.launch {
                try {
                    error = withTimeout(30_000) {
                        val images = ShareImage.load(context, summary.imageUrls()) ?: return@withTimeout imagesFailed
                        val drawn = CompletableDeferred<Unit>()
                        job = ShareJob(summary, images) { drawn.complete(Unit) }
                        drawn.await()
                        withFrameNanos { }
                        val picture = layer.toImageBitmap().asAndroidBitmap()
                        val bitmap = withContext(Dispatchers.Default) { picture.copy(Bitmap.Config.ARGB_8888, false) }
                        val uri = ShareImage.save(context, bitmap, "watch-list-${summary.year}.png")
                        if (ShareImage.share(context, uri, shareTitle)) null else shareFailed
                    }
                } catch (e: TimeoutCancellationException) {
                    error = imagesFailed
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("YearSummary", "Görsel hazırlanamadı", e)
                    error = shareFailed
                } finally {
                    job = null
                    sharing = false
                }
            }
        }
    }
    // Paylaşma menüsü TV'de yoktur.
    val canShare = !rememberIsTv() && !summary.isEmpty

    val header: @Composable (Boolean) -> Unit = { withTitle ->
        Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), { navController.popBackStack() }, focusRequester = backFocus)
            Spacer(Modifier.width(4.dp))
            if (withTitle) {
                Text(stringResource(R.string.year_title), style = MaterialTheme.typography.headlineSmall, color = TextPrimary, modifier = Modifier.semantics { heading() })
            }
            if (!withTitle && years.size > 1) YearChips(years, year) { year = it }
        }
        if (withTitle && years.size > 1) YearChips(years, year) { year = it }
    }
    val button: @Composable (Modifier) -> Unit = { modifier ->
        if (canShare) {
            PrimaryButton(stringResource(if (sharing) R.string.year_preparing else R.string.year_share), share, modifier, icon = R.drawable.ic_wl_share, enabled = !sharing, minHeight = 52.dp)
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = ErrorText)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBackground).scrollWithDpad(scroll)) {
        // Paylaşılacak kart ekranda yer kaplamaz ve görünmez, yalnızca katmana çizilir.
        job?.let { ShareCard(it, layer) }

        if (window.isWide && !summary.isEmpty) {
            WideBackground(summary)
            BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                val page = maxHeight
                Column(Modifier.verticalScroll(scroll)) {
                    WideContent(summary, page, window.side, roomy = window.width >= 1100.dp, short = window.isShort, header = { header(false) }, button = button)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().navigationBarsPadding()
                    .padding(start = window.side, end = window.side, top = 8.dp, bottom = 24.dp)
            ) {
                header(true)
                Spacer(Modifier.height(8.dp))
                if (summary.isEmpty) {
                    Text(stringResource(R.string.year_empty, year), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.padding(top = 24.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.year_empty_desc), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                } else {
                    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().align(Alignment.CenterHorizontally)) {
                        SummaryCard(summary, null, Modifier.fillMaxWidth(), RoundedCornerShape(26.dp))
                        Spacer(Modifier.height(18.dp))
                        button(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        StatusBarShade(scroll.value > 0)
    }
}

private class ShareJob(val summary: YearSummary, val images: Map<String, Bitmap>, val onDrawn: () -> Unit)

private fun YearSummary.imageUrls(): List<String> =
    (best.map { it.posterUrl } + listOfNotNull(cover?.backdropUrl)).filter { it.isNotEmpty() }

@Composable
private fun YearChips(years: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        years.forEach { FilterChip(it.toString(), it == selected, { onSelect(it) }) }
    }
}

@Composable
private fun ShareCard(job: ShareJob, layer: GraphicsLayer) {
    CompositionLocalProvider(LocalDensity provides ShareDensity) {
        SummaryCard(
            job.summary, job.images,
            Modifier
                .clearAndSetSemantics { }
                .layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints.fixed(SHARE_WIDTH, SHARE_HEIGHT))
                    layout(0, 0) { placeable.place(0, 0) }
                }
                .drawWithContent {
                    val content = this
                    layer.record(size = IntSize(SHARE_WIDTH, SHARE_HEIGHT)) { content.drawContent() }
                    job.onDrawn()
                },
            RectangleShape
        )
    }
}

/** Telefondaki kart ve paylaşılan görsel. [images] verilirse ağdan değil, önceden yüklenmiş görsellerden çizilir. */
@Composable
private fun SummaryCard(summary: YearSummary, images: Map<String, Bitmap>?, modifier: Modifier, shape: Shape) {
    Box(modifier.clip(shape).background(SurfaceColor)) {
        summary.cover?.let { CoverImage(it, images, Modifier.matchParentSize()) }
        Box(Modifier.matchParentSize().background(scrim(0f to 0.3f, 0.3f to 0.42f, 0.58f to 0.9f, 1f to 0.97f)))
        Column(
            Modifier.fillMaxWidth().heightIn(min = 640.dp).padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    stringResource(R.string.year_headline, summary.year),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), color = WarmAccent, modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(6.dp))
                BigNumber(bigText(summary), 76)
                Spacer(Modifier.height(6.dp))
                Text(countsText(summary), style = MaterialTheme.typography.bodyLarge, color = TextOnImage)
            }
            Column(Modifier.padding(top = 40.dp)) {
                if (summary.best.isNotEmpty()) {
                    Text(bestTitle(summary), style = MaterialTheme.typography.labelMedium, color = TextSoft)
                    Spacer(Modifier.height(9.dp))
                    Posters(summary.best, images, 10)
                    Spacer(Modifier.height(8.dp))
                }
                Facts(summary)
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    AppIcon()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun WideBackground(summary: YearSummary) {
    Box(Modifier.fillMaxSize()) {
        summary.cover?.let { CoverImage(it, null, Modifier.fillMaxSize()) }
        Box(Modifier.fillMaxSize().background(sideScrim(0f to 0.86f, 0.48f to 0.5f, 1f to 0.62f)))
        Box(Modifier.fillMaxSize().background(scrim(0f to 0.2f, 0.5f to 0.2f, 1f to 1f)))
    }
}

@Composable
private fun WideContent(
    summary: YearSummary, pageHeight: androidx.compose.ui.unit.Dp, side: androidx.compose.ui.unit.Dp, roomy: Boolean, short: Boolean,
    header: @Composable () -> Unit, button: @Composable (Modifier) -> Unit
) {
    val top = if (short) 8.dp else 28.dp
    val bottom = if (short) 24.dp else 56.dp
    Box(Modifier.fillMaxWidth().padding(start = side, end = side, top = top, bottom = bottom)) {
        header()
        Row(Modifier.fillMaxWidth().heightIn(min = pageHeight - top - bottom)) {
            Column(Modifier.weight(1f).align(Alignment.Bottom).padding(top = 60.dp)) {
                Text(
                    stringResource(R.string.year_headline, summary.year),
                    style = MaterialTheme.typography.headlineSmall, color = WarmAccent, modifier = Modifier.semantics { heading() }
                )
                BigNumber(bigText(summary), if (short) 56 else if (roomy) 128 else 76)
                Spacer(Modifier.height(10.dp))
                Text(countsText(summary), style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (short) 16.sp else 20.sp, lineHeight = if (short) 24.sp else 28.sp), color = TextOnImage)
                Spacer(Modifier.height(if (short) 16.dp else 28.dp))
                button(Modifier.widthIn(min = 240.dp))
            }
            Spacer(Modifier.width(if (roomy) 72.dp else 32.dp))
            Column(
                Modifier.width(if (roomy) 460.dp else 360.dp).align(Alignment.CenterVertically)
                    .clip(RoundedCornerShape(24.dp)).background(SummaryPanel).padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 14.dp)
            ) {
                if (summary.best.isNotEmpty()) {
                    Text(bestTitle(summary), style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 26.sp), color = TextPrimary, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(14.dp))
                    Posters(summary.best, null, 14)
                    Spacer(Modifier.height(12.dp))
                }
                Facts(summary)
            }
        }
    }
}

@Composable
private fun BigNumber(text: String, sizeSp: Int) {
    BasicText(
        text,
        style = MaterialTheme.typography.displayLarge.copy(color = TextPrimary, letterSpacing = (-0.046).em, lineHeight = 1.05.em),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 26.sp, maxFontSize = sizeSp.sp, stepSize = 2.sp),
        modifier = Modifier.fillMaxWidth()
    )
}

/** Süresi bilinen bir şey izlenmemişse sayı yapımlarındır. */
@Composable
private fun bigText(summary: YearSummary): String = when {
    summary.hours > 0 -> stringResource(R.string.stats_hours, summary.hours)
    summary.totalMinutes > 0 -> stringResource(R.string.stats_minutes, summary.totalMinutes)
    else -> pluralStringResource(R.plurals.backup_titles, summary.titles, summary.titles)
}

@Composable
private fun countsText(summary: YearSummary): String {
    val parts = mutableListOf<String>()
    if (summary.movies > 0) parts += pluralStringResource(R.plurals.year_movies, summary.movies, summary.movies)
    if (summary.shows > 0) parts += pluralStringResource(R.plurals.year_shows, summary.shows, summary.shows)
    if (summary.episodes > 0) parts += pluralStringResource(R.plurals.year_episodes, summary.episodes, summary.episodes)
    return stringResource(R.string.year_counts, parts.joinToString(", "))
}

@Composable
private fun bestTitle(summary: YearSummary) = stringResource(if (summary.bestIsRated) R.string.year_best else R.string.year_most_watched)

@Composable
private fun Posters(items: List<MediaItem>, images: Map<String, Bitmap>?, gap: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
        repeat(3) { index ->
            val media = items.getOrNull(index)
            if (media == null) {
                Spacer(Modifier.weight(1f))
            } else {
                val shape = RoundedCornerShape(12.dp)
                val modifier = Modifier.weight(1f).aspectRatio(2f / 3f).semantics { contentDescription = media.title }
                val bitmap = images?.get(media.posterUrl)
                if (bitmap == null) Artwork(media.posterUrl, media.title, modifier, shape)
                else Image(remember(bitmap) { bitmap.asImageBitmap() }, null, modifier.clip(shape), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
private fun CoverImage(media: MediaItem, images: Map<String, Bitmap>?, modifier: Modifier) {
    val bitmap = images?.get(media.backdropUrl)
    if (bitmap == null) AsyncImage(media.backdropUrl, null, modifier, contentScale = ContentScale.Crop)
    else Image(remember(bitmap) { bitmap.asImageBitmap() }, null, modifier, contentScale = ContentScale.Crop)
}

@Composable
private fun Facts(summary: YearSummary) {
    summary.topGenre?.let { Fact(stringResource(R.string.year_genre), it) }
    summary.busiestMonth?.let { month ->
        val name = DateFormatSymbols(UiText.locale).months[month]
        Fact(stringResource(R.string.year_month), pluralStringResource(R.plurals.year_month_value, summary.busiestMonthCount, name, summary.busiestMonthCount))
    }
    summary.topActor?.let { Fact(stringResource(R.string.year_actor), it) }
}

@Composable
private fun Fact(label: String, value: String) {
    // Çok büyük yazıda sığmayan değer alt satıra iner, kelime ortasından bölünmez.
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 11.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp), color = TextSoft, modifier = Modifier.alignByBaseline().padding(end = 16.dp))
        Text(
            value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 20.sp), color = TextPrimary,
            textAlign = TextAlign.End, modifier = Modifier.alignByBaseline()
        )
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(ImageDivider))
}

@Composable
private fun AppIcon() {
    val context = LocalContext.current
    val icon = remember { context.packageManager.getApplicationIcon(context.packageName).toBitmap(96, 96).asImageBitmap() }
    Image(icon, null, Modifier.size(26.dp))
}
