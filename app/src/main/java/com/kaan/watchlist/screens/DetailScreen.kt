package com.kaan.watchlist.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.kaan.watchlist.R
import com.kaan.watchlist.data.api.EpisodeDto
import com.kaan.watchlist.data.api.TvSeasonResponseDto
import com.kaan.watchlist.data.api.WatchProviderCountryDto
import com.kaan.watchlist.data.api.WatchProviderItemDto
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmOptions
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.CastPerson
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.NextEpisode
import com.kaan.watchlist.domain.model.NextEpisodeRules
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.domain.friends.SocialKeys
import com.kaan.watchlist.screens.friends.*
import com.kaan.watchlist.ui.components.Backdrop
import com.kaan.watchlist.ui.components.CheckMark
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.MediaCard
import com.kaan.watchlist.ui.components.MessageBar
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.PersonPhoto
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.ProgressLine
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.SectionTitle
import com.kaan.watchlist.ui.components.SkeletonBox
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.heroScrim
import com.kaan.watchlist.ui.components.leaveWithDpad
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.scrolledPastTop
import com.kaan.watchlist.ui.components.sideScrim
import com.kaan.watchlist.ui.components.skeletonColor
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.components.wideTitle
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.DetailPanel
import com.kaan.watchlist.ui.theme.EpisodeTrack
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.Hairline
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OverlayRound
import com.kaan.watchlist.ui.theme.SelectedSurface
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextOnImage
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.AlarmText
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.util.DateUtils
import com.kaan.watchlist.util.PlayLink
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.flow.first

private const val NOTE_LIMIT = 500
private val ContentWidth = 800.dp

@Composable
fun DetailScreen(navController: NavController, viewModel: MediaViewModel, mediaId: Int, mediaType: MediaType) {
    val selectedMedia by viewModel.selectedMedia.collectAsState()
    val detailNotFound by viewModel.detailNotFound.collectAsState()
    val isLoading by viewModel.isLoadingDetails.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val message by viewModel.message.collectAsState()
    val listState = rememberLazyListState()
    val back: () -> Unit = { navController.popBackStack() }
    val window = rememberWindowSize()
    val isTv = rememberIsTv()
    val contentFocus = remember { FocusRequester() }
    val undoFocus = remember { FocusRequester() }
    var undoFocused by remember { mutableStateOf(false) }
    val friendsAccount by viewModel.friends.account.collectAsState()
    val friendsOn = friendsAccount.isOn
    val moreFocus = remember { FocusRequester() }
    var showMore by remember { mutableStateOf(false) }
    var showLists by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(mediaId, mediaType) {
        viewModel.loadMediaDetails(mediaId, mediaType)
    }

    val rawMedia = selectedMedia?.takeIf { it.id == mediaId && it.type == mediaType }
    if (showMore && rawMedia != null) {
        val context = LocalContext.current
        val hidden = SocialKeys.of(mediaType, mediaId) in friendsAccount.hidden
        ActionMenu(
            onDismiss = { showMore = false },
            actions = listOfNotNull(MenuAction(R.string.lists_add_title) { showLists = true }, if (!friendsOn) null else MenuAction(if (hidden) R.string.friends_show_title else R.string.friends_hide_title) {
                viewModel.friendAction {
                    val problem = setHidden(rawMedia, !hidden).message
                    viewModel.showMessage(if (problem != null) context.getString(problem) else context.getString(if (hidden) R.string.friends_title_shown else R.string.friends_title_hidden, rawMedia.title))
                }
            })
        )
    }
    if (showLists && rawMedia != null) ChooseListsDialog(viewModel, rawMedia) { showLists = false }
    Box(Modifier.fillMaxSize().background(AppBackground)) {
        when {
            rawMedia != null -> Box(
                Modifier
                    .onPreviewKeyEvent { event ->
                        // TV: "Geri al" görünürken ilk aşağı tuşu ona gider.
                        if (isTv && message?.onUndo != null && event.key == Key.DirectionDown) {
                            if (event.type == KeyEventType.KeyDown) runCatching { undoFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    .focusRequester(contentFocus)
                    .focusRestorer()
                    .focusGroup()
            ) {
                DetailContent(viewModel.withUserState(rawMedia, myList, favorites), viewModel, navController, listState)
            }
            detailNotFound && !isLoading -> MessagePane(
                text = stringResource(R.string.detail_load_failed),
                title = stringResource(R.string.error_title),
                actionText = stringResource(R.string.general_retry),
                onAction = { viewModel.loadMediaDetails(mediaId, mediaType) }
            )
            else -> DetailSkeleton()
        }
        val scrolled by remember { derivedStateOf { listState.scrolledPastTop() } }
        StatusBarShade(scrolled)
        RoundIconButton(
            icon = R.drawable.ic_wl_back,
            description = stringResource(R.string.general_back),
            onClick = back,
            background = OverlayRound,
            modifier = Modifier.statusBarsPadding().padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, top = if (window.isPhone || window.isShort) 6.dp else 12.dp)
                // Düğme içeriğin üstünde yüzer; yön araması altındaki sayfayı kendiliğinden bulamıyor.
                .onPreviewKeyEvent { event ->
                    if (event.key == Key.DirectionRight && rawMedia != null) {
                        if (event.type == KeyEventType.KeyDown) runCatching { moreFocus.requestFocus() }
                        return@onPreviewKeyEvent true
                    }
                    if (event.key != Key.DirectionDown && event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) runCatching { contentFocus.requestFocus() }
                    true
                }
        )
        if (rawMedia != null) {
            // Geniş ekranda sağ üstte bölümler paneli var; düğme geri okunun yanında durur.
            val top = if (window.isPhone || window.isShort) 6.dp else 12.dp
            RoundIconButton(
                icon = R.drawable.ic_wl_more,
                description = stringResource(R.string.friends_more),
                onClick = { showMore = true },
                background = OverlayRound,
                focusRequester = moreFocus,
                modifier = Modifier.align(if (window.isWide) Alignment.TopStart else Alignment.TopEnd).statusBarsPadding()
                    .padding(start = if (window.isWide) window.side + 54.dp else 0.dp, end = if (window.isPhone) 12.dp else window.side - 2.dp, top = top)
                    .onPreviewKeyEvent { event ->
                        if (event.key != Key.DirectionDown && event.key != Key.DirectionRight) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyDown) runCatching { contentFocus.requestFocus() }
                        true
                    }
            )
        }
        MessageBar(
            message = message,
            onUndo = { if (isTv) runCatching { contentFocus.requestFocus() }; viewModel.undoMessage(it) },
            onTimeout = { if (undoFocused) runCatching { contentFocus.requestFocus() }; viewModel.dismissMessage(it) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
                .onFocusChanged { undoFocused = it.hasFocus }
                .leaveWithDpad(isTv) { runCatching { contentFocus.requestFocus() } },
            undoFocus = undoFocus
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    media: MediaItem,
    viewModel: MediaViewModel,
    navController: NavController,
    listState: androidx.compose.foundation.lazy.LazyListState
) {
    val context = LocalContext.current
    val notes by viewModel.notes.collectAsState()
    val watchProviders by viewModel.watchProviders.collectAsState()
    val seasonDetails by viewModel.currentSeasonDetails.collectAsState()
    val currentSeasonKey by viewModel.currentSeasonKey.collectAsState()
    val seasonError by viewModel.seasonError.collectAsState()
    val recommendations by viewModel.recommendations.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val currentNote = notes[media.id]
    val alarms by viewModel.alarms.collectAsState()
    val alarmInfos by viewModel.alarmInfo.collectAsState()
    val noticeTime by viewModel.noticeTime.collectAsState()
    val alarmKey = MediaAlarm.keyOf(media.type, media.id)
    val alarm = alarms[alarmKey]
    val today = AlarmTime.today()
    // Filmin tarihi bilinmiyorsa bilgi gelene kadar zil görünmez.
    val alarmInfo = alarmInfos[alarmKey] ?: alarm?.known ?: AlarmRules.infoOf(media).takeIf { media.type == MediaType.TV || Days.parse(it.release) != null }
    val alarmOptions = AlarmRules.options(media.type, alarmInfo, today)
    val unreleased = alarmInfo?.takeIf { alarmOptions == AlarmOptions.MOVIE }

    val titleFriends = rememberTitleFriends(viewModel, media)
    val openFriend: (String) -> Unit = { navController.navigate(Screen.FriendProfile.createRoute(it)) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showRating by remember { mutableStateOf(false) }
    var showNote by remember { mutableStateOf(false) }
    var showSeasons by remember { mutableStateOf(false) }
    // 0: kullanıcı seçmedi, sıradaki bölümün sezonu gösterilir.
    var pickedSeason by rememberSaveable(media.id, media.type) { mutableStateOf(0) }
    var next by remember(media.id, media.type) { mutableStateOf<NextEpisode?>(null) }
    var nextReady by remember(media.id, media.type) { mutableStateOf(media.type == MediaType.MOVIE) }

    LaunchedEffect(media.id, media.type, media.watchedEpisodes, media.totalSeasons) {
        if (media.type == MediaType.TV) {
            next = viewModel.findNextEpisode(media)
            nextReady = true
        }
    }

    val lastWatchedSeason = NextEpisodeRules.lastWatched(media.watchedEpisodes)?.first
    val season = if (pickedSeason > 0) pickedSeason else next?.season ?: lastWatchedSeason ?: 1
    if (media.type == MediaType.TV) {
        LaunchedEffect(media.id, season, nextReady) {
            if (nextReady) viewModel.loadTvSeasonDetails(media.id, season)
        }
    }

    val casts by viewModel.casts.collectAsState()
    val cast = casts[media.mediaKey].orEmpty()
    var openedPerson by rememberSaveable { mutableStateOf<Int?>(null) }
    val playFocus = remember { FocusRequester() }
    val personFocus = remember { FocusRequester() }
    RequestTvFocus(if (cast.any { it.id == openedPerson }) personFocus else playFocus, media.id to media.type)

    val addedText = stringResource(R.string.msg_added_to_list, media.title)
    val window = rememberWindowSize()

    val actions: @Composable (Modifier) -> Unit = { modifier ->
        // Çok büyük yazıda adlar kısalmasın diye satır ikiye bölünür.
        FlowRow(modifier, maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.25f) 3 else 5) {
            ActionIcon(
                icon = if (media.isInList) R.drawable.ic_wl_bookmark_fill else R.drawable.ic_wl_plus,
                text = stringResource(if (media.isInList) R.string.detail_in_list else R.string.detail_add),
                active = media.isInList,
                modifier = Modifier.weight(1f)
            ) { if (media.isInList) viewModel.toggleList(media) else showAddDialog = true }
            ActionIcon(
                icon = if (media.isFavorite) R.drawable.ic_wl_heart_fill else R.drawable.ic_wl_heart,
                text = stringResource(R.string.detail_favorite),
                active = media.isFavorite,
                modifier = Modifier.weight(1f)
            ) { viewModel.toggleFavorite(media) }
            if (alarmOptions != AlarmOptions.NONE) {
                ActionIcon(
                    icon = if (alarm != null) R.drawable.ic_wl_bell_fill else R.drawable.ic_wl_bell,
                    text = stringResource(if (alarm != null) R.string.alarm_on else R.string.alarm_short),
                    active = alarm != null,
                    modifier = Modifier.weight(1f),
                    activeColor = WarmAccent
                ) { viewModel.openAlarm(media) }
            }
            media.videoKey?.let { key ->
                ActionIcon(R.drawable.ic_wl_trailer, stringResource(R.string.detail_trailer), false, Modifier.weight(1f)) {
                    navController.navigate(Screen.Trailer.createRoute(key))
                }
            }
            ActionIcon(
                icon = if (currentNote != null) R.drawable.ic_wl_pencil_fill else R.drawable.ic_wl_pencil,
                text = stringResource(R.string.detail_note),
                active = currentNote != null,
                modifier = Modifier.weight(1f)
            ) { showNote = true }
        }
    }
    // Bağlantı koşulu eskisiyle aynı; dizide emin olunan sıradaki bölüm varsa o açılır.
    val playUrl = next?.let { PlayLink.build(media.type, media.id, it.season, it.episode) } ?: PlayLink.build(media.type, media.id)
    val playButton: @Composable (Modifier) -> Unit = { modifier ->
        if (unreleased != null) {
            MovieAlarmButton(alarm, unreleased, noticeTime, { viewModel.openAlarm(media) }, modifier, playFocus)
        } else if (playUrl != null) {
            PrimaryButton(
                text = next?.let { stringResource(R.string.detail_watch_on_play_episode, it.season, it.episode) }
                    ?: stringResource(R.string.detail_watch_on_play),
                onClick = { PlayLink.open(context, playUrl) },
                icon = R.drawable.ic_wl_play,
                minHeight = 52.dp,
                focusRequester = playFocus,
                modifier = modifier
            )
        }
    }
    val hasMainButton = unreleased != null || playUrl != null
    val episodes: LazyListScope.(Frame) -> Unit = { frame ->
        episodeItems(
            media = media,
            season = season,
            details = seasonDetails.takeIf { currentSeasonKey == "${media.id}_$season" },
            failed = seasonError && nextReady,
            frame = frame,
            friends = titleFriends,
            onRetry = { viewModel.loadTvSeasonDetails(media.id, season) },
            onPickSeason = { showSeasons = true },
            onToggleEpisode = { ep, watched -> viewModel.setEpisodeWatched(media, season, ep, watched) },
            onToggleSeason = { count, watched -> viewModel.setSeasonWatched(media, season, count, watched) }
        )
    }
    val people: @Composable () -> Unit = {
        if (!media.director.isNullOrBlank()) InfoBlock(stringResource(R.string.director), media.director)
        // Fotoğraflı satır varken adlar bir daha yazılmaz.
        if (media.cast.isNotEmpty() && cast.isEmpty()) InfoBlock(stringResource(R.string.cast), media.cast.joinToString(", "))
    }
    val hasPeople = !media.director.isNullOrBlank() || (media.cast.isNotEmpty() && cast.isEmpty())
    val castRow: @Composable (Dp) -> Unit = { side ->
        CastRow(cast, side, openedPerson, personFocus) {
            openedPerson = it
            navController.navigate(Screen.Person.createRoute(it))
        }
    }

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().scrollWithDpad(listState), contentPadding = PaddingValues(bottom = 60.dp)) {
        if (window.isWide) {
            item(key = "head") {
                WideHead(
                    media = media, window = window, onRate = { showRating = true }, playButton = playButton, hasPlay = hasMainButton, unreleased = unreleased, actions = actions,
                    friends = { TitleFriendsRow(titleFriends, media, Modifier.widthIn(max = 480.dp).padding(top = 14.dp), openFriend) },
                    cast = { if (cast.isNotEmpty()) castRow(0.dp) },
                    panel = {
                        if (media.type == MediaType.TV) {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp)) { episodes(PanelFrame) }
                        } else {
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 24.dp)) {
                                WatchProviders(watchProviders)
                                people()
                            }
                        }
                    }
                )
            }
            if (media.type == MediaType.TV) {
                item(key = "info") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = window.side), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                        Column(Modifier.weight(1f)) { WatchProviders(watchProviders) }
                        if (hasPeople) Column(Modifier.weight(1f)) { people() }
                    }
                }
            }
        } else {
            item(key = "head") { DetailHead(media, unreleased, onRate = { showRating = true }) }
            item(key = "actions") {
                Centered {
                    playButton(Modifier.fillMaxWidth())
                    if (hasMainButton) Spacer(Modifier.height(12.dp))
                    actions(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    Overview(media)
                    TitleFriendsRow(titleFriends, media, Modifier.padding(top = 18.dp), openFriend)
                    Spacer(Modifier.height(if (cast.isEmpty()) 28.dp else 26.dp))
                }
            }
            if (cast.isNotEmpty()) item(key = "cast") {
                castRow(window.side)
                Spacer(Modifier.height(28.dp))
            }
            if (media.type == MediaType.TV) episodes(PageFrame)
            item(key = "providers") { Centered { WatchProviders(watchProviders) } }
            if (hasPeople) item(key = "people") { Centered { people() } }
        }

        if (recommendations.isNotEmpty()) {
            item(key = "similar") {
                SectionTitle(stringResource(R.string.detail_similar), side = window.side)
                LazyRow(contentPadding = PaddingValues(horizontal = window.side), horizontalArrangement = Arrangement.spacedBy(if (window.isPhone) 12.dp else 16.dp)) {
                    items(recommendations) { rec ->
                        val userMedia = viewModel.withUserState(rec, myList, favorites)
                        MediaCard(
                            media = userMedia,
                            width = if (window.isPhone) 124.dp else 150.dp,
                            large = !window.isPhone,
                            onClick = { navController.navigate(Screen.Detail.createRoute(userMedia.type, userMedia.id)) },
                            onToggleWatched = { viewModel.toggleWatchedOrAdd(it) },
                            onToggleList = { if (!it.isInList) viewModel.addToList(it, watched = false) else viewModel.toggleList(it) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddToListDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { watched ->
                viewModel.addToList(media, watched)
                showAddDialog = false
                viewModel.showAdded(media, watched, addedText)
            }
        )
    }
    if (showRating) {
        RatingDialog(media.userRating, onDismiss = { showRating = false }) { rating ->
            viewModel.setUserRating(media, rating)
            showRating = false
        }
    }
    if (showNote) {
        NoteSheet(
            note = currentNote,
            onDismiss = { showNote = false },
            onSave = { text ->
                if (!media.isInList && !media.isFavorite) viewModel.addToList(media, watched = false)
                viewModel.saveNote(media.id, text)
                showNote = false
            },
            onDelete = {
                viewModel.removeNote(media.id)
                showNote = false
            }
        )
    }
    if (showSeasons) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlSheet({ showSeasons = false }, stringResource(R.string.seasons)) {
            for (s in 1..maxOf(media.totalSeasons ?: 1, season)) {
                OptionRow(
                    stringResource(R.string.detail_season_name, s), s == season,
                    onClick = { pickedSeason = s; showSeasons = false },
                    focusRequester = if (s == season) focus else null
                )
            }
        }
    }
}

/** Bölüm listesinin satırlarını saran düzen: sayfada ortalanır, geniş ekrandaki panelde paneli doldurur. */
private typealias Frame = @Composable (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) -> Unit

private val PageFrame: Frame = { content -> Centered(content) }
private val PanelFrame: Frame = { content -> Column(Modifier.fillMaxWidth(), content = content) }

/**
 * Geniş ekranın üst bölümü: solda başlık, puanlar ve düğmeler, sağda panel (dizide bölümler, filmde nerede izlenir
 * ve oyuncular). Pencereden biraz kısa durur; altında devamı olduğu görünür.
 */
@Composable
private fun WideHead(
    media: MediaItem,
    window: WindowSize,
    onRate: () -> Unit,
    playButton: @Composable (Modifier) -> Unit,
    hasPlay: Boolean,
    unreleased: AlarmInfo?,
    actions: @Composable (Modifier) -> Unit,
    friends: @Composable () -> Unit,
    cast: @Composable () -> Unit,
    panel: @Composable () -> Unit
) {
    val roomy = window.width >= 1100.dp
    val height = (window.height - 44.dp).coerceIn(460.dp, 900.dp)
    Box(Modifier.fillMaxWidth()) {
        Backdrop(
            media.backdropUrl.ifEmpty { media.posterUrl }, (height - 56.dp).coerceAtMost(620.dp),
            sideScrim(0f to 0.9f, 0.4f to 0.55f, 0.62f to 0.1f), scrim(0f to 0.3f, 0.4f to 0.1f, 1f to 1f)
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = window.side, end = window.side, top = if (window.isShort) 8.dp else 28.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(if (roomy) 72.dp else 32.dp)
        ) {
            val inner = height - if (window.isShort) 40.dp else 84.dp
            Column(Modifier.weight(1f).heightIn(min = inner).padding(top = 64.dp, bottom = if (roomy) 16.dp else 0.dp), verticalArrangement = Arrangement.Bottom) {
                ReleaseLine(unreleased)
                Text(media.title, style = wideTitle(window, media.title, max = 80), color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(UiText.detailMeta(media), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp), color = TextOnImage)
                if (unreleased == null) StatusLine(media)
                Ratings(media, large = true, onRate)
                Spacer(Modifier.height(4.dp))
                Column(Modifier.widthIn(max = 540.dp)) { Overview(media, large = true) }
                friends()
                Spacer(Modifier.height(18.dp))
                if (roomy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasPlay) {
                            playButton(if (unreleased != null) Modifier.width(280.dp) else Modifier.widthIn(min = 230.dp))
                            Spacer(Modifier.width(20.dp))
                        }
                        actions(Modifier.weight(1f, fill = false).widthIn(max = 380.dp))
                    }
                } else {
                    playButton(Modifier.fillMaxWidth())
                    if (hasPlay) Spacer(Modifier.height(8.dp))
                    actions(Modifier.fillMaxWidth())
                }
                cast()
            }
            Box(
                Modifier.width(if (roomy) 460.dp else 380.dp).height(inner)
                    .clip(RoundedCornerShape(24.dp)).background(DetailPanel).padding(horizontal = 24.dp)
            ) { panel() }
        }
    }
}

/** Fotoğraflı oyuncu satırı. [side]: satırın ekran kenarına uzanan boşluğu; geniş ekranda sütunun içinde durur. */
@Composable
private fun CastRow(cast: List<CastPerson>, side: Dp, opened: Int?, openedFocus: FocusRequester, onOpen: (Int) -> Unit) {
    Column(Modifier.padding(top = if (side == 0.dp) 20.dp else 0.dp)) {
        Text(
            stringResource(R.string.cast), style = MaterialTheme.typography.titleLarge, color = TextPrimary,
            modifier = Modifier.padding(start = side, end = side, bottom = 10.dp).semantics { heading() }
        )
        LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(cast, key = { it.id }) { person ->
                Column(
                    Modifier.width(86.dp).tvFocusable(shape = Shapes.chip, focusRequester = openedFocus.takeIf { person.id == opened }, onClick = { onOpen(person.id) })
                        .semantics(mergeDescendants = true) { role = Role.Button }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PersonPhoto(UiText.thumb(person.photo), person.name, Modifier.size(78.dp).clip(CircleShape), 30.dp)
                    Spacer(Modifier.height(8.dp))
                    val style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
                    Text(person.name, style = style.copy(fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (person.role.isNotBlank()) Text(person.role, style = style, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

/** Okunur genişlikte ortalanan içerik. */
@Composable
private fun Centered(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ContentWidth).fillMaxWidth().padding(horizontal = rememberWindowSize().side), content = content)
    }
}

@Composable
private fun DetailHead(media: MediaItem, unreleased: AlarmInfo?, onRate: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(if (unreleased != null) 420.dp else 300.dp)) {
            val image = media.backdropUrl.ifEmpty { media.posterUrl }
            if (image.isNotEmpty()) {
                // Alttaki boşluk: yarım piksele denk gelen yükseklikte görselin son satırı kararmanın altından taşmasın.
                AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().padding(bottom = 1.dp))
            }
            Box(Modifier.fillMaxSize().background(heroScrim()))
        }
        Column(Modifier.padding(top = if (unreleased != null) 314.dp else 242.dp)) {
            Centered {
                ReleaseLine(unreleased)
                Text(media.title, style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                Spacer(Modifier.height(8.dp))
                Text(UiText.detailMeta(media), style = MaterialTheme.typography.bodyMedium, color = TextSoft)
                if (unreleased == null) StatusLine(media)
                Ratings(media, large = false, onRate)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** Çıkmamış filmin başlığının üstünde: "15 Ocak Cuma vizyonda". */
@Composable
private fun ReleaseLine(info: AlarmInfo?) {
    val date = info?.release?.takeIf { Days.parse(it) != null } ?: return
    Text(
        stringResource(R.string.alarm_in_theaters, AlarmText.day(LocalContext.current, date)),
        style = MaterialTheme.typography.titleMedium, color = WarmAccent, modifier = Modifier.padding(bottom = 4.dp)
    )
}

/** TMDB puanı ve kullanıcının puanı; kendi puanına basınca puan penceresi açılır. */
@Composable
private fun Ratings(media: MediaItem, large: Boolean, onRate: () -> Unit) {
    val style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (large) 16.sp else 14.sp)
    val labelColor = if (large) TextSoft else TextSecondary
    val valueSize = if (large) 24.sp else 18.sp
    Row(verticalAlignment = Alignment.CenterVertically) {
        media.voteAverage?.takeIf { it > 0 }?.let {
            Text(ratingText(UiText.rating(it), "TMDB", TextPrimary, valueSize), style = style, color = labelColor)
            Spacer(Modifier.width(if (large) 22.dp else 16.dp))
        }
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .tvFocusable(shape = Shapes.small, onClick = onRate)
                .semantics { role = Role.Button }
                .heightIn(min = 44.dp)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (media.userRating != null) {
                Text(
                    ratingText(media.userRating.toString(), stringResource(R.string.detail_your_rating), WarmAccent, valueSize),
                    style = style, color = labelColor
                )
            } else {
                Text(stringResource(R.string.rate), style = MaterialTheme.typography.labelMedium, color = AccentText)
            }
        }
    }
}

private fun ratingText(value: String, label: String, color: androidx.compose.ui.graphics.Color, size: TextUnit) = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = color, fontSize = size)) { append(value) }
    append(" ")
    append(label)
}

/** Yeni bölüm / vizyon tarihi veya dizinin durumu. */
@Composable
private fun StatusLine(media: MediaItem) {
    var highlighted = true
    val text: String? = if (media.type == MediaType.TV) {
        if (!media.nextEpisodeAirDate.isNullOrBlank()) {
            val s = (media.nextEpisodeSeason ?: 1).toString()
            val e = media.nextEpisodeNumber ?: 1
            val date = DateUtils.formatDisplayDate(media.nextEpisodeAirDate)
            if (e == 1) stringResource(R.string.detail_new_season_starts, s, date)
            else stringResource(R.string.detail_next_episode, s, e.toString(), date)
        } else {
            highlighted = false
            when (media.showStatus) {
                "Ended" -> stringResource(R.string.detail_status_ended)
                "Canceled" -> stringResource(R.string.detail_status_canceled)
                "Returning Series" -> stringResource(R.string.detail_waiting_new_season)
                else -> null
            }
        }
    } else {
        DateUtils.getDaysUntil(media.releaseDate)?.takeIf { it >= 0 }
            ?.let { stringResource(R.string.detail_release_date, DateUtils.formatDisplayDate(media.releaseDate)) }
    }
    if (text != null) {
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (highlighted) AccentText else TextMuted)
    }
}

@Composable
private fun ActionIcon(@DrawableRes icon: Int, text: String, active: Boolean, modifier: Modifier, activeColor: Color = AccentText, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .tvFocusable(shape = Shapes.chip, onClick = onClick)
            .semantics { role = Role.Button }
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        WlIcon(icon, tint = if (active) activeColor else TextSecondary, size = 22.dp)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (active) activeColor else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Overview(media: MediaItem, large: Boolean = false) {
    var expanded by rememberSaveable(media.id, media.type) { mutableStateOf(false) }
    var overflows by remember(media.id, media.type) { mutableStateOf(false) }
    Text(
        media.overview.ifBlank { stringResource(R.string.detail_no_overview) },
        style = if (large) MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp) else MaterialTheme.typography.bodyMedium,
        color = if (large) TextOnImage else TextSoft,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow }
    )
    if (overflows || expanded) {
        TextAction(stringResource(if (expanded) R.string.general_show_less else R.string.detail_more), onClick = { expanded = !expanded })
    }
}

private fun LazyListScope.episodeItems(
    media: MediaItem,
    season: Int,
    details: TvSeasonResponseDto?,
    failed: Boolean,
    frame: Frame,
    friends: List<TitleFriend>,
    onRetry: () -> Unit,
    onPickSeason: () -> Unit,
    onToggleEpisode: (Int, Boolean) -> Unit,
    onToggleSeason: (Int, Boolean) -> Unit
) {
    val episodes = details?.episodes.orEmpty()
    val isWatched = { ep: EpisodeDto -> "S${season}_E${ep.episodeNumber}" in media.watchedEpisodes }

    item(key = "episodes_head") {
        frame {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.detail_episodes), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                Row(
                    Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusable(shape = Shapes.small, onClick = onPickSeason)
                        .semantics { role = Role.DropdownList }
                        .heightIn(min = 44.dp)
                        .padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.detail_season_name, season), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Spacer(Modifier.width(4.dp))
                    WlIcon(R.drawable.ic_wl_chevron_down, size = 18.dp)
                }
            }
            if (episodes.isNotEmpty()) {
                val watchedInSeason = episodes.count(isWatched)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProgressLine(watchedInSeason.toFloat() / episodes.size, Modifier.weight(1f).clip(Shapes.small), track = EpisodeTrack)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.detail_season_progress, watchedInSeason, episodes.size), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val total = media.totalEpisodes
                    Text(
                        if (total != null) stringResource(R.string.detail_watched_count, media.watchedEpisodes.size, total)
                        else stringResource(R.string.detail_watched_count_no_total, media.watchedEpisodes.size),
                        style = MaterialTheme.typography.bodySmall, color = TextMuted, modifier = Modifier.weight(1f)
                    )
                    val all = watchedInSeason == episodes.size
                    TextAction(
                        stringResource(if (all) R.string.detail_season_undo else R.string.detail_season_complete),
                        onClick = { onToggleSeason(episodes.size, !all) }
                    )
                }
            }
        }
    }

    if (details == null) {
        item(key = "episodes_loading") {
            frame {
                if (failed) {
                    DialogText(stringResource(R.string.detail_episodes_failed))
                    TextAction(stringResource(R.string.general_retry), onRetry)
                } else {
                    val color = skeletonColor()
                    repeat(4) { SkeletonBox(color, Modifier.padding(vertical = 6.dp).fillMaxWidth().height(50.dp)) }
                }
            }
        }
    }
    items(episodes) { ep ->
        frame { EpisodeRow(media, season, ep, isWatched(ep), friends) { onToggleEpisode(ep.episodeNumber ?: 1, !isWatched(ep)) } }
    }
    item(key = "episodes_end") { Spacer(Modifier.height(28.dp)) }
}

@Composable
private fun EpisodeRow(media: MediaItem, season: Int, ep: EpisodeDto, watched: Boolean, friends: List<TitleFriend>, onToggle: () -> Unit) {
    val context = LocalContext.current
    val number = ep.episodeNumber ?: 1
    val state = stringResource(if (watched) R.string.my_list_tab_watched else R.string.episode_not_watched)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(shape = Shapes.small, scaleOnFocus = 1.01f, onClick = onToggle)
                .semantics { role = Role.Checkbox; stateDescription = state }
                .heightIn(min = 62.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(number.toString(), style = MaterialTheme.typography.titleMedium, color = TextMuted, modifier = Modifier.widthIn(min = 36.dp).padding(end = 10.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    ep.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.detail_episode_fallback, number),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (watched) TextSecondary else TextPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (!ep.airDate.isNullOrBlank()) {
                    Text(DateUtils.formatEpisodeDate(ep.airDate), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
            EpisodeFriends(friends, season, number)
            PlayLink.build(media.type, media.id, season, number)?.let { url ->
                RoundIconButton(R.drawable.ic_wl_play, stringResource(R.string.detail_watch_on_play), { PlayLink.open(context, url) }, tint = TextSecondary)
            }
            CheckMark(watched, Modifier.padding(start = 6.dp, end = 9.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
    }
}

@Composable
private fun InfoBlock(title: String, text: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun WatchProviders(providers: WatchProviderCountryDto?) {
    val context = LocalContext.current
    Text(stringResource(R.string.where_to_watch_short), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
    Spacer(Modifier.height(8.dp))
    val groups = listOf(
        R.string.provider_flatrate to providers?.flatrate,
        R.string.provider_rent to providers?.rent,
        R.string.provider_buy to providers?.buy
    ).filter { !it.second.isNullOrEmpty() }
    if (groups.isEmpty()) {
        DialogText(stringResource(R.string.where_to_watch_not_found))
    } else {
        groups.forEach { (title, items) -> ProviderRow(stringResource(title), items.orEmpty(), providers?.link, context) }
        Text(stringResource(R.string.source_justwatch), style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
    Spacer(Modifier.height(24.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderRow(title: String, items: List<WatchProviderItemDto>, link: String?, context: Context) {
    Text(title, style = MaterialTheme.typography.bodySmall, color = TextMuted)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.filter { !it.logoPath.isNullOrBlank() }.forEach { item ->
            AsyncImage(
                model = "https://image.tmdb.org/t/p/w92${item.logoPath}",
                contentDescription = item.providerName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(44.dp)
                    .tvFocusable(shape = Shapes.chip, onClick = {
                        if (!link.isNullOrBlank()) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    })
                    .clip(Shapes.chip)
            )
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun AddToListDialog(onDismiss: () -> Unit, onAdd: (Boolean) -> Unit) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.detail_dialog_add_title),
        buttons = {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(stringResource(R.string.detail_dialog_to_watch), { onAdd(false) }, Modifier.weight(1f).fillMaxHeight(), focusRequester = focus)
                SecondaryButton(stringResource(R.string.detail_dialog_watched), { onAdd(true) }, Modifier.weight(1f).fillMaxHeight())
            }
            TextAction(stringResource(R.string.general_cancel), onDismiss, Modifier.align(Alignment.CenterHorizontally), color = TextSecondary)
        }
    ) {
        DialogText(stringResource(R.string.detail_dialog_add_desc))
    }
}

@Composable
private fun RatingDialog(current: Int?, onDismiss: () -> Unit, onSelect: (Int?) -> Unit) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.detail_your_rating_title),
        buttons = {
            if (current != null) {
                SecondaryButton(stringResource(R.string.detail_remove_rating), { onSelect(null) }, Modifier.fillMaxWidth(), contentColor = ErrorText)
            }
            TextAction(stringResource(R.string.general_cancel), onDismiss, Modifier.align(Alignment.CenterHorizontally), color = TextSecondary)
        }
    ) {
        for (row in listOf(1..5, 6..10)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (value in row) {
                    val selected = value == current
                    val description = stringResource(R.string.detail_rating_stars, value.toString())
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .tvFocusable(shape = Shapes.chip, focusRequester = if (value == (current ?: 5)) focus else null, onClick = { onSelect(value) })
                            .semantics { role = Role.Button; contentDescription = description }
                            .clip(Shapes.chip)
                            .background(if (selected) WarmAccent else SelectedSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(value.toString(), style = MaterialTheme.typography.labelLarge, color = if (selected) OnButtonLight else TextPrimary, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteSheet(note: String?, onDismiss: () -> Unit, onSave: (String) -> Unit, onDelete: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(note.orEmpty()) }
    val fieldFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    RequestTvFocus(fieldFocus)
    WlSheet(onDismiss, stringResource(R.string.detail_personal_note)) {
        WlTextField(
            value = text,
            onValueChange = { if (it.length <= NOTE_LIMIT) text = it },
            label = stringResource(R.string.detail_note_placeholder),
            singleLine = false,
            minHeight = 130,
            focusRequester = fieldFocus,
            onDown = saveFocus
        )
        Text(
            "${text.length}/$NOTE_LIMIT",
            style = MaterialTheme.typography.bodySmall,
            color = if (text.length == NOTE_LIMIT) ErrorText else TextMuted,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (note != null) {
                SecondaryButton(stringResource(R.string.detail_delete_note), onDelete, Modifier.weight(1f), contentColor = ErrorText)
            }
            PrimaryButton(
                stringResource(R.string.general_save),
                onClick = { if (text.isNotBlank()) onSave(text) },
                enabled = text.isNotBlank(),
                focusRequester = saveFocus,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DetailSkeleton() {
    val color = skeletonColor()
    val window = rememberWindowSize()
    val lines: @Composable () -> Unit = {
        SkeletonBox(color, Modifier.width(240.dp).height(38.dp))
        Spacer(Modifier.height(12.dp))
        SkeletonBox(color, Modifier.width(180.dp).height(16.dp))
        Spacer(Modifier.height(24.dp))
        SkeletonBox(color, Modifier.fillMaxWidth().height(52.dp))
        Spacer(Modifier.height(24.dp))
        repeat(4) { SkeletonBox(color, Modifier.padding(vertical = 5.dp).fillMaxWidth().height(14.dp)) }
    }
    if (window.isWide) {
        Row(Modifier.fillMaxSize().padding(horizontal = window.side, vertical = 40.dp), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) { lines() }
            SkeletonBox(color, Modifier.weight(0.8f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(240.dp))
            Centered { lines() }
        }
    }
}
