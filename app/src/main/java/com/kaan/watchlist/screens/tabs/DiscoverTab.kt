package com.kaan.watchlist.screens.tabs

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.ui.components.scrolledPastTop
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.PlayProgressCard
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.SectionTitle
import com.kaan.watchlist.ui.components.SkeletonBox
import com.kaan.watchlist.ui.components.SkeletonRow
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.heroScrim
import com.kaan.watchlist.ui.components.skeletonColor
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.OverlayButton
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.PlayLink
import com.kaan.watchlist.util.PlayProgressItem
import com.kaan.watchlist.util.PlayProgressRules
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.HeroState
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay

private val HeroHeight = 420.dp
private const val UPCOMING_COLLAPSED = 5

@Composable
fun DiscoverTab(viewModel: MediaViewModel, bottomSpace: Dp, onMediaClick: (MediaItem) -> Unit) {
    val context = LocalContext.current
    val popMovies by viewModel.popularMovies.collectAsState()
    val popTvShows by viewModel.popularTvShows.collectAsState()
    val trending by viewModel.trending.collectAsState()
    val nowPlaying by viewModel.nowPlaying.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val upcomingForUser by viewModel.upcomingForUser.collectAsState()
    val personalRecommendations by viewModel.personalRecommendations.collectAsState()
    val recommendationReasons by viewModel.recommendationReasons.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val playProgress by viewModel.playProgress.collectAsState()
    val playBackdrops by viewModel.playBackdrops.collectAsState()
    val hero by viewModel.hero.collectAsState()
    val isLoading by viewModel.isDiscoverLoading.collectAsState()
    val error by viewModel.discoverError.collectAsState()
    var allUpcoming by rememberSaveable { mutableStateOf(false) }

    // Yavaş bağlantıda cihazdaki liste için bütün istekler beklenmez.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading) {
        slow = false
        if (isLoading) {
            delay(3_000)
            slow = true
        }
    }
    if (isLoading && !(slow && myList.isNotEmpty())) {
        DiscoverSkeleton()
        return
    }
    // İnternet yokken de cihazdaki liste görünsün; tam ekran hata yalnızca gösterecek bir şey yoksa çıkar.
    error?.takeIf { myList.isEmpty() }?.let {
        MessagePane(it, title = stringResource(R.string.error_title), actionText = stringResource(R.string.general_retry), onAction = { viewModel.loadHomeData() })
        return
    }

    val card: @Composable (MediaItem, String?) -> Unit = { media, subtitle ->
        val userMedia = viewModel.withUserState(media, myList, favorites)
        MediaCard(
            media = userMedia,
            onClick = { onMediaClick(userMedia) },
            subtitle = subtitle,
            onToggleWatched = { viewModel.toggleWatchedOrAdd(it) },
            onToggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) }
        )
    }

    fun LazyListScope.mediaRow(@StringRes title: Int, list: List<MediaItem>, subtitle: @Composable (MediaItem) -> String? = { null }) {
        if (list.isEmpty()) return
        item(key = "row_$title") {
            Column(Modifier.padding(bottom = 28.dp)) {
                SectionTitle(stringResource(title))
                LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list) { media -> card(media, subtitle(media)) }
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.scrolledPastTop() } }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomSpace)) {
        item(key = "hero") {
            Box(Modifier.padding(bottom = 32.dp)) {
                val loadError = error
                if (loadError != null && hero !is HeroState.Episode) {
                    LoadErrorNote(loadError) { viewModel.loadHomeData() }
                } else DiscoverHero(
                    hero = hero,
                    viewModel = viewModel,
                    playItem = playProgress.firstOrNull(),
                    playBackdrop = playProgress.firstOrNull()?.let { playBackdrops[it.tmdbId to it.mediaType] },
                    trendingItem = trending.firstOrNull()?.let { viewModel.withUserState(it, myList, favorites) },
                    onMediaClick = onMediaClick
                )
                HeroHeader(viewModel)
            }
        }

        if (playProgress.isNotEmpty()) {
            item(key = "play") {
                Column(Modifier.padding(bottom = 28.dp)) {
                    SectionTitle(stringResource(R.string.discover_continue_in_play))
                    LazyRow(contentPadding = PaddingValues(horizontal = ScreenPadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(playProgress, key = { "play-${it.type}-${it.tmdbId}" }) { progress ->
                            PlayProgressCard(
                                item = progress,
                                backdropPath = playBackdrops[progress.tmdbId to progress.mediaType],
                                onClick = { PlayLink.open(context, PlayProgressRules.playLink(progress)) }
                            )
                        }
                    }
                }
            }
        }

        if (upcomingForUser.isNotEmpty()) {
            item(key = "upcoming_title") { SectionTitle(stringResource(R.string.discover_coming_up)) }
            val shown = if (allUpcoming) upcomingForUser else upcomingForUser.take(UPCOMING_COLLAPSED)
            items(shown, key = { "up-${it.type}-${it.id}" }) { media ->
                UpcomingRow(viewModel.withUserState(media, myList, favorites), onMediaClick)
            }
            item(key = "upcoming_more") {
                Box(Modifier.padding(horizontal = 14.dp).padding(bottom = 20.dp)) {
                    if (upcomingForUser.size > UPCOMING_COLLAPSED) {
                        TextAction(
                            stringResource(if (allUpcoming) R.string.general_show_less else R.string.general_show_all),
                            onClick = { allUpcoming = !allUpcoming }
                        )
                    }
                }
            }
        }

        mediaRow(R.string.discover_for_you, personalRecommendations) { media ->
            recommendationReasons[media.mediaKey]?.let { stringResource(R.string.discover_because_you_watched, it) }
        }
        mediaRow(R.string.home_tab_my_list, myList)
        mediaRow(R.string.discover_trending, trending)
        mediaRow(R.string.discover_now_playing, nowPlaying)
        mediaRow(R.string.discover_upcoming, upcoming)
        mediaRow(R.string.discover_popular_movies, popMovies)
        mediaRow(R.string.discover_popular_tv, popTvShows)
    }
    StatusBarShade(scrolled)
}

@Composable
private fun LoadErrorNote(text: String, onRetry: () -> Unit) {
    Column(Modifier.statusBarsPadding().padding(start = ScreenPadding, end = ScreenPadding, top = 72.dp).widthIn(max = 560.dp)) {
        Text(stringResource(R.string.error_title), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(Modifier.height(16.dp))
        PrimaryButton(stringResource(R.string.general_retry), onRetry)
    }
}

/** Büyük görselin üstündeki küçük ad ve yenile düğmesi. */
@Composable
private fun HeroHeader(viewModel: MediaViewModel) {
    val context = LocalContext.current
    val updateStatus by viewModel.updateStatus.collectAsState()
    val checking = updateStatus is UpdateStatus.Checking
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = ScreenPadding, end = 8.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
        RoundIconButton(
            icon = R.drawable.ic_wl_refresh,
            description = stringResource(R.string.general_refresh),
            tint = if (checking) TextMuted else TextPrimary,
            onClick = {
                if (!checking) {
                    viewModel.checkForUpdates()
                    viewModel.loadHomeData()
                    if (updateStatus is UpdateStatus.UpToDate) {
                        Toast.makeText(context, context.getString(R.string.toast_app_up_to_date), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

/**
 * Büyük alan: önce listedeki son izlenen dizinin sıradaki bölümü, yoksa Play'de yarım kalan ilk yapım, o da yoksa
 * trendlerin ilk yapımı.
 */
@Composable
private fun DiscoverHero(
    hero: HeroState,
    viewModel: MediaViewModel,
    playItem: PlayProgressItem?,
    playBackdrop: String?,
    trendingItem: MediaItem?,
    onMediaClick: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    when {
        hero is HeroState.Loading -> SkeletonBox(skeletonColor(), Modifier.fillMaxWidth().height(HeroHeight))

        hero is HeroState.Episode -> {
            val (show, next) = hero
            val episodeText = UiText.episode(next.season, next.episode)
            val markedText = stringResource(R.string.msg_episode_watched, show.title, episodeText)
            HeroFrame(
                image = show.backdropUrl.ifEmpty { show.posterUrl },
                eyebrow = stringResource(R.string.hero_next_episode),
                title = show.title,
                subtitle = listOfNotNull(episodeText, next.name?.takeIf { it.isNotBlank() }).joinToString(", "),
                onOpen = { onMediaClick(show) }
            ) {
                PlayLink.build(show.type, show.id, next.season, next.episode)?.let { url ->
                    PrimaryButton(stringResource(R.string.detail_watch_on_play), { PlayLink.open(context, url) }, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_play)
                }
                SecondaryButton(
                    stringResource(R.string.hero_watched),
                    onClick = { viewModel.markNextWatched(show, next, markedText) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = R.drawable.ic_wl_check,
                    background = OverlayButton
                )
            }
        }

        playItem != null -> {
            val media = MediaItem(
                id = playItem.tmdbId, title = playItem.title, posterPath = playItem.posterPath, backdropPath = playBackdrop,
                year = "", overview = "", type = playItem.mediaType
            )
            HeroFrame(
                image = media.backdropUrl.ifEmpty { playItem.posterUrl },
                eyebrow = stringResource(R.string.hero_continue_play),
                title = playItem.title,
                subtitle = UiText.playProgress(playItem, withType = true),
                onOpen = { onMediaClick(media) }
            ) {
                PrimaryButton(stringResource(R.string.detail_watch_on_play), { PlayLink.open(context, PlayProgressRules.playLink(playItem)) }, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_play)
                SecondaryButton(stringResource(R.string.hero_details), { onMediaClick(media) }, Modifier.weight(1f).fillMaxHeight(), background = OverlayButton)
            }
        }

        trendingItem != null -> {
            val addedText = stringResource(R.string.msg_added_to_list, trendingItem.title)
            HeroFrame(
                image = trendingItem.backdropUrl.ifEmpty { trendingItem.posterUrl },
                eyebrow = stringResource(R.string.hero_trending),
                title = trendingItem.title,
                subtitle = listOfNotNull(
                    trendingItem.year.takeIf { it.isNotBlank() },
                    stringResource(if (trendingItem.type == MediaType.TV) R.string.my_list_tv else R.string.my_list_movie).lowercase(UiText.locale)
                ).joinToString(", "),
                onOpen = { onMediaClick(trendingItem) }
            ) {
                PrimaryButton(
                    stringResource(if (trendingItem.isInList) R.string.detail_in_list else R.string.hero_add_to_list),
                    onClick = {
                        if (trendingItem.isInList) {
                            viewModel.toggleList(trendingItem)
                        } else {
                            viewModel.addToList(trendingItem, watched = false)
                            viewModel.showMessage(addedText)
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    icon = if (trendingItem.isInList) R.drawable.ic_wl_check else R.drawable.ic_wl_plus
                )
                SecondaryButton(stringResource(R.string.hero_details), { onMediaClick(trendingItem) }, Modifier.weight(1f).fillMaxHeight(), background = OverlayButton)
            }
        }

        else -> Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun HeroFrame(
    image: String,
    eyebrow: String,
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
    buttons: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Box(Modifier.fillMaxWidth().heightIn(min = HeroHeight)) {
        if (image.isNotEmpty()) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        Box(
            Modifier
                .matchParentSize()
                .background(heroScrim())
                // Görsele dokununca detay açılır; kumandada düğmeler yeterli, ayrı odak durağı olmaz.
                .focusProperties { canFocus = false }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = title, onClick = onOpen)
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .statusBarsPadding()
                .padding(start = ScreenPadding, end = ScreenPadding, top = 72.dp)
                .widthIn(max = 560.dp)
        ) {
            Text(eyebrow, style = MaterialTheme.typography.labelMedium, color = WarmAccent)
            Spacer(Modifier.height(4.dp))
            Text(title, style = MaterialTheme.typography.displayMedium, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = buttons)
        }
    }
}

/** Yaklaşanlar satırı: küçük afiş, ad, bölüm, sağda gün. */
@Composable
private fun UpcomingRow(media: MediaItem, onMediaClick: (MediaItem) -> Unit) {
    val context = LocalContext.current
    val info = if (media.type == MediaType.TV) {
        val episode = UiText.episode(media.nextEpisodeSeason ?: 1, media.nextEpisodeNumber ?: 1)
        if (media.nextEpisodeNumber == 1) "${stringResource(R.string.discover_new_season)}, $episode" else episode
    } else {
        stringResource(R.string.discover_movie_release)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .tvFocusable(shape = Shapes.poster, scaleOnFocus = 1.01f, onClick = { onMediaClick(media) })
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(media.posterUrl, media.title, Modifier.width(44.dp).height(62.dp), Shapes.small, showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(media.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(info, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Text(UiText.dayLabel(context, UiText.releaseDate(media)), style = MaterialTheme.typography.labelMedium, color = AccentText)
    }
}

@Composable
private fun DiscoverSkeleton() {
    val color = skeletonColor()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(HeroHeight)) {
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = ScreenPadding)) {
                SkeletonBox(color, Modifier.width(120.dp).height(16.dp))
                Spacer(Modifier.height(10.dp))
                SkeletonBox(color, Modifier.width(240.dp).height(40.dp))
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonBox(color, Modifier.weight(1f).height(50.dp))
                    SkeletonBox(color, Modifier.weight(1f).height(50.dp))
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        SkeletonRow(color, wide = true)
        SkeletonRow(color)
    }
}
