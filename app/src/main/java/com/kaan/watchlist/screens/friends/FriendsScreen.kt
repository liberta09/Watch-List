package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.FriendsData
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.WatchStats
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay

/** Arkadaşlar: özellik kapalıysa ilk açılış, arkadaş yoksa davet, varsa birlikte izlenenler ve akış. */
@Composable
fun FriendsScreen(navController: NavController, viewModel: MediaViewModel) {
    val account by viewModel.friends.account.collectAsState()
    val data by viewModel.friends.data.collectAsState()
    val load by viewModel.friends.load.collectAsState()
    val back: () -> Unit = { navController.popBackStack() }
    val openAdd: () -> Unit = { navController.navigate(Screen.AddFriend.createRoute()) }

    LaunchedEffect(account.status) { viewModel.friends.refresh() }
    when (account.status) {
        FriendsStatus.GUEST -> LaunchedEffect(Unit) { back() }
        FriendsStatus.OFF -> FriendsIntro(viewModel, onClose = back)
        else -> FriendsFrame(viewModel) {
            val error = load.error
            when {
                !data.loaded && error != null -> StatePage(back) {
                    MessagePane(stringResource(errorText(error)), actionText = stringResource(R.string.general_retry), onAction = { viewModel.friends.refresh(force = true) })
                }
                !data.loaded -> FriendsSkeleton(back)
                data.people.isEmpty() -> EmptyFriends(viewModel, back, onSearch = openAdd)
                else -> FriendsContent(navController, viewModel, data, back, openAdd)
            }
        }
    }
}

@Composable
private fun StatePage(onBack: () -> Unit, content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FriendsHeader(onBack, focus)
        content()
    }
}

@Composable
private fun FriendsHeader(onBack: () -> Unit, focus: FocusRequester? = null, below: FocusRequester? = null, trailing: @Composable () -> Unit = {}) {
    val window = rememberWindowSize()
    Row(
        // İçerik başlığın altından geçtiği için kumanda onu "aşağıda" saymaz; yolu elle verilir.
        Modifier.focusProperties { if (below != null) down = below }.fillMaxWidth().statusBarsPadding().padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, end = if (window.isPhone) 14.dp else window.side, top = if (window.isPhone || window.isShort) 6.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, background = RoundOnImage, focusRequester = focus)
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.friends_title), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (window.isPhone) 20.sp else 22.sp, fontWeight = FontWeight.ExtraBold)
        )
        trailing()
    }
}

/** "Arkadaş ekle": telefonda yuvarlak simge, geniş ekranda yazılı düğme; köşesinde bekleyen istek sayısı. */
@Composable
private fun AddButton(viewModel: MediaViewModel, onClick: () -> Unit) {
    val requests by viewModel.friends.requests.collectAsState()
    val text = stringResource(R.string.friends_add)
    Box {
        if (rememberWindowSize().isPhone) RoundIconButton(R.drawable.ic_wl_user_add, text, onClick, background = RoundOnImage)
        else PrimaryButton(text, onClick, icon = R.drawable.ic_wl_user_add, minHeight = 48.dp)
        CountBadge(requests.size, Modifier.align(Alignment.TopEnd).offset(x = if (rememberWindowSize().isPhone) 0.dp else 4.dp, y = (-4).dp), 20.dp)
    }
}

@Composable
private fun TvRefresh(viewModel: MediaViewModel) {
    if (!rememberIsTv()) return
    RoundIconButton(R.drawable.ic_wl_refresh, stringResource(R.string.general_refresh), { viewModel.friends.refresh(force = true) }, background = RoundOnImage)
    Spacer(Modifier.width(12.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendsContent(navController: NavController, viewModel: MediaViewModel, data: FriendsData, onBack: () -> Unit, onAdd: () -> Unit) {
    val window = rememberWindowSize()
    val account by viewModel.friends.account.collectAsState()
    val load by viewModel.friends.load.collectAsState()
    val counts by viewModel.friends.counts.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val colors = rememberFriendColors(data.people)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(data) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    val shows = remember(myList, data.watching, account.muted, counts) { TogetherRules.shows(myList, data.watching.filterKeys { it !in account.muted }, counts, now) }
    val feed = remember(data.activity, account.muted) { FeedRules.feed(data.activity, account.muted) }
    val days = remember(feed, now / 60_000) { FeedRules.days(feed, now, ::localDay) }
    LaunchedEffect(shows.map { it.key to it.season }) { shows.forEach { show -> SocialKeys.parse(show.key)?.let { viewModel.friends.loadCount(it.first, show.season) } } }

    val openTitle: (String, String, String?) -> Unit = { key, title, poster ->
        SocialKeys.parse(key)?.let { (id, type) ->
            viewModel.cacheMedia(MediaItem(id = id, title = title, posterPath = poster, backdropPath = null, year = "", overview = "", type = type))
            navController.navigate(Screen.Detail.createRoute(type, id))
        }
    }
    val openProfile: (String) -> Unit = { navController.navigate(Screen.FriendProfile.createRoute(it)) }
    val person: (String?) -> String = { uid -> if (uid == null) account.me?.letter.orEmpty() else data.person(uid)?.letter.orEmpty() }
    val color: (String) -> Color = { colors[it] ?: TextSecondary }

    val hero: @Composable (Modifier) -> Unit = { modifier ->
        if (shows.isNotEmpty()) TogetherPager(shows, data, person, color, modifier, onOpen = { openTitle(it.key, it.title, it.poster) })
        else if (feed.isNotEmpty()) LatestHero(feed.first(), data, myList, favorites, modifier) { openTitle(it.key, it.title, it.poster) }
        else Spacer(Modifier.height(if (window.isPhone) 84.dp else 110.dp))
    }
    val row: @Composable (FeedEntry, Modifier) -> Unit = { entry, modifier ->
        FeedRow(
            entry, data, findOwn(entry.activity.key, myList, favorites), now, color(entry.uid), account.me?.uid, modifier,
            onOpen = { openTitle(entry.activity.key, entry.activity.title, entry.activity.poster) },
            onLike = { liked -> viewModel.friendAction { setLiked(entry.uid, entry.id, liked) } }
        )
    }
    val headFocus = remember { FocusRequester() }
    RequestTvFocus(headFocus)

    val liked = rememberLiked(viewModel)
    val likeNews = remember(liked) { LikeRules.news(liked) }
    // Pencere açıldığında yeni olan beğeniler; null: kapalı. Görüldükten sonra da pencere kapanana kadar "Yeni"de dururlar.
    var openedLikes by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    val shownLikes = remember(openedLikes, liked.isEmpty()) { openedLikes?.let { LikeRules.withNew(liked, it.toSet()) }.orEmpty() }
    val likesCard: @Composable (LikeNews, Modifier) -> Unit = { news, modifier ->
        LikesCard(news, colors, modifier) {
            val unseen = LikeRules.unseen(liked)
            openedLikes = ArrayList(unseen)
            viewModel.friends.markLikesSeen(unseen)
        }
    }
    if (shownLikes.isNotEmpty()) {
        LikesWindow(shownLikes, color, now, onClose = { openedLikes = null }) {
            openedLikes = null
            openTitle(it.key, it.title, it.poster)
        }
    }

    PullToRefreshBox(isRefreshing = load.loading, onRefresh = { viewModel.friends.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        if (window.isWide && !window.isShort) {
            Column(Modifier.fillMaxSize()) {
                Box {
                    hero(Modifier)
                    FriendsHeader(onBack, headFocus) {
                        TvRefresh(viewModel)
                        AddButton(viewModel, onAdd)
                    }
                }
                LoadNote(load.error, window.side)
                Row(Modifier.padding(horizontal = window.side).weight(1f), horizontalArrangement = Arrangement.spacedBy(if (window.width < 1100.dp) 32.dp else 64.dp)) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(top = if (window.height < 620.dp) 12.dp else 32.dp, bottom = 40.dp)) {
                        item { Heading(stringResource(R.string.friends_feed)) }
                        if (days.isEmpty()) item { FeedEmpty() }
                        wideFeed(days, row)
                    }
                    LazyColumn(Modifier.width(if (window.width < 1100.dp) 260.dp else 320.dp).fillMaxHeight(), contentPadding = PaddingValues(top = if (window.height < 620.dp) 12.dp else 32.dp, bottom = 40.dp)) {
                        if (likeNews != null) item { likesCard(likeNews, Modifier.padding(bottom = 26.dp)) }
                        item { Heading(androidx.compose.ui.res.pluralStringResource(R.plurals.friends_count, data.people.size, data.people.size)) }
                        items(data.people, key = { it.uid }) { friend -> FriendRow(friend, data.watching[friend.uid], color(friend.uid)) { openProfile(friend.uid) } }
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            val scrolled by remember { derivedStateOf { listState.scrolledPastTop() } }
            LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
                item(key = "hero") {
                    Box {
                        hero(Modifier)
                        FriendsHeader(onBack, headFocus) {
                            TvRefresh(viewModel)
                            AddButton(viewModel, onAdd)
                        }
                    }
                }
                if (load.error != null) item(key = "error") { LoadNote(load.error, window.side) }
                item(key = "people") {
                    LazyRow(Modifier.padding(top = 22.dp), contentPadding = PaddingValues(horizontal = window.side), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(data.people, key = { it.uid }) { friend ->
                            val description = stringResource(R.string.friends_open_profile, friend.name)
                            Column(
                                Modifier.width(62.dp).tvFocusable(shape = Shapes.poster, onClick = { openProfile(friend.uid) }).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                FriendAvatar(friend.letter, color(friend.uid), 56.dp)
                                Spacer(Modifier.height(7.dp))
                                Text(friend.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (likeNews != null) item(key = "likes") { likesCard(likeNews, Modifier.padding(start = window.side, end = window.side, top = 22.dp)) }
                item(key = "feed") { Heading(stringResource(R.string.friends_feed), Modifier.padding(start = window.side, end = window.side, top = 26.dp)) }
                if (days.isEmpty()) item { FeedEmpty(Modifier.padding(horizontal = window.side)) }
                days.forEach { day ->
                    item(key = "day_${day.daysAgo}") { DayTitle(dayTitle(day), Modifier.padding(start = window.side, end = window.side, top = 12.dp)) }
                    items(day.entries, key = { it.uid + it.id }) { entry -> row(entry, Modifier.padding(horizontal = window.side)) }
                }
            }
            StatusBarShade(scrolled)
        }
    }
}

/** Geniş ekranda günler yan yana iki sütundur; satırlar eşleşerek çizilir ki uzun akış da akıcı kaysın. */
private fun LazyListScope.wideFeed(days: List<FeedDay>, row: @Composable (FeedEntry, Modifier) -> Unit) {
    days.chunked(2).forEach { pair ->
        item {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(44.dp)) {
                pair.forEach { DayTitle(dayTitle(it), Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        // Tek gün kaldıysa o günün kayıtları iki sütuna dağılır.
        val columns = if (pair.size == 2) pair.map { it.entries } else pair[0].entries.withIndex().partition { it.index % 2 == 0 }.toList().map { half -> half.map { it.value } }
        items(maxOf(columns[0].size, columns[1].size)) { index ->
            Row(horizontalArrangement = Arrangement.spacedBy(44.dp)) {
                columns.forEach { entries ->
                    val entry = entries.getOrNull(index)
                    if (entry == null) Spacer(Modifier.weight(1f)) else row(entry, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge.copy(fontSize = if (rememberWindowSize().isPhone) 19.sp else 21.sp, lineHeight = 26.sp), color = TextPrimary, modifier = modifier)

@Composable
private fun DayTitle(text: String, modifier: Modifier) = Text(text, style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = modifier.padding(top = 4.dp, bottom = 2.dp))

@Composable
private fun FeedEmpty(modifier: Modifier = Modifier) = Text(stringResource(R.string.friends_feed_empty), style = MaterialTheme.typography.bodyMedium, color = TextMuted, modifier = modifier.padding(top = 10.dp))

@Composable
private fun LoadNote(error: com.kaan.watchlist.data.repository.FriendsError?, side: Dp) {
    if (error == null) return
    Text(stringResource(errorText(error)), style = MaterialTheme.typography.labelMedium, color = ErrorText, modifier = Modifier.padding(start = side, end = side, top = 12.dp))
}

private fun heroSize(window: WindowSize): Dp = when {
    window.isPhone -> 262.dp
    window.isShort -> 230.dp
    window.height < 620.dp -> 232.dp
    window.isWide -> 296.dp
    else -> 300.dp
}

@Composable
private fun HeroImage(path: String?, height: Dp) {
    val window = rememberWindowSize()
    Backdrop(
        imageUrl(path, "w1280"), height,
        if (window.isPhone) scrim(0f to 0.35f, 0.3f to 0.1f, 0.6f to 0.5f, 1f to 1f) else scrim(0f to 0.5f, 0.35f to 0.3f, 1f to 1f),
        *(if (window.isPhone) emptyArray() else arrayOf(sideScrim(0f to 0.7f, 0.5f to 0.3f, 1f to 0.25f)))
    )
}

/** Birlikte izlenen diziler; birden çoksa yana kaydırılır. */
@Composable
private fun TogetherPager(shows: List<SharedShow>, data: FriendsData, letter: (String?) -> String, color: (String) -> Color, modifier: Modifier, onOpen: (SharedShow) -> Unit) {
    val window = rememberWindowSize()
    val pager = rememberPagerState { shows.size }
    val sideBySide = window.isWide && !window.isShort
    Column(modifier) {
        HorizontalPager(pager, key = { shows[it].key }, beyondViewportPageCount = 1, verticalAlignment = Alignment.Top) { page ->
            val show = shows[page]
            val notes = TogetherRules.notes(show).map { note -> noteText(note, data.person(note.uid)?.name.orEmpty()) }
            val season = stringResource(R.string.friends_season, show.season)
            val text = buildAnnotatedString {
                append(season)
                notes.forEachIndexed { index, note ->
                    append(", ")
                    if (index == 0) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) { append(note) } else append(note)
                }
                append(".")
            }
            val you = stringResource(R.string.friends_you)
            val description = (listOf(you to show.mine) + show.friends.map { data.person(it.uid)?.name.orEmpty() to it.episode }).map { (name, episode) -> stringResource(R.string.friends_at, name, episode) }.joinToString(", ")
            val title: @Composable (Modifier) -> Unit = { titleModifier ->
                Column(titleModifier.tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, onClick = { onOpen(show) }).semantics(mergeDescendants = true) { role = Role.Button }) {
                    Text(stringResource(R.string.friends_together), style = MaterialTheme.typography.labelMedium.copy(fontSize = if (window.isPhone) 14.sp else 15.sp), color = WarmAccent)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        show.title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = if (window.isPhone) MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, lineHeight = 40.sp) else wideTitle(window, show.title, max = if (window.height < 620.dp) 44 else 56)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = if (window.isPhone) 14.sp else 16.sp, lineHeight = 21.sp), color = TextOnImage)
                }
            }
            val line: @Composable (Modifier, Dp) -> Unit = { lineModifier, size ->
                EpisodeLine(show.count, show.mine, show.friends, letter, color, description, lineModifier, size)
            }
            Box {
                HeroImage(show.backdrop ?: show.poster, heroSize(window))
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth().align(Alignment.BottomStart).heightIn(min = heroSize(window)).padding(start = window.side, end = window.side, top = 96.dp), verticalAlignment = Alignment.Bottom) {
                        title(Modifier.width(if (window.width < 1100.dp) 320.dp else 400.dp))
                        Spacer(Modifier.width(56.dp))
                        line(Modifier.weight(1f), 44.dp)
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        Column(Modifier.heightIn(min = heroSize(window)).fillMaxWidth().statusBarsPadding().padding(start = window.side, end = window.side, top = 76.dp), verticalArrangement = Arrangement.Bottom) { title(Modifier) }
                        line(Modifier.padding(start = (window.side - 4.dp), end = (window.side - 4.dp), top = 18.dp), 36.dp)
                    }
                }
            }
        }
        if (shows.size > 1) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                repeat(shows.size.coerceAtMost(12)) { index ->
                    Box(Modifier.padding(horizontal = 3.dp).size(6.dp).background(if (index == pager.currentPage) TextPrimary else LineTrack, RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

/** Ortak dizi yokken en yeni hareket öne çıkar. */
@Composable
private fun LatestHero(entry: FeedEntry, data: FriendsData, myList: List<MediaItem>, favorites: List<MediaItem>, modifier: Modifier, onOpen: (SocialActivity) -> Unit) {
    val window = rememberWindowSize()
    val activity = entry.activity
    val own = findOwn(activity.key, myList, favorites)
    val watching = data.watching[entry.uid]?.get(activity.key)
    Box(modifier) {
        HeroImage(own?.backdropPath ?: watching?.backdrop ?: activity.poster, heroSize(window))
        Column(Modifier.heightIn(min = heroSize(window)).fillMaxWidth().statusBarsPadding().padding(start = window.side, end = window.side, top = 76.dp), verticalArrangement = Arrangement.Bottom) {
            Column(Modifier.tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, onClick = { onOpen(activity) }).semantics(mergeDescendants = true) { role = Role.Button }) {
                Text(stringResource(R.string.friends_latest), style = MaterialTheme.typography.labelMedium.copy(fontSize = if (window.isPhone) 14.sp else 15.sp), color = WarmAccent)
                Spacer(Modifier.height(2.dp))
                Text(
                    activity.title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = if (window.isPhone) MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, lineHeight = 40.sp) else wideTitle(window, activity.title, max = if (window.height < 620.dp) 44 else 56)
                )
                Spacer(Modifier.height(6.dp))
                val action = feedText(activity, own, FeedRules.position(activity, watching))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) { append(data.person(entry.uid)?.name.orEmpty()) }
                        append(", ")
                        append(action.replaceFirstChar { it.lowercase(com.kaan.watchlist.util.UiText.locale) })
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = if (window.isPhone) 14.sp else 16.sp, lineHeight = 21.sp), color = TextOnImage
                )
            }
        }
    }
}

@Composable
private fun FeedRow(entry: FeedEntry, data: FriendsData, own: MediaItem?, now: Long, color: Color, me: String?, modifier: Modifier, onOpen: () -> Unit, onLike: (Boolean) -> Unit) {
    val activity = entry.activity
    val friend = data.person(entry.uid) ?: return
    val watching = data.watching[entry.uid]?.get(activity.key)
    val at = FeedRules.position(activity, watching)
    val lock = SpoilerRules.lock(own, at, friendDone = activity.done || watching?.done == true).takeIf { activity.rating != null }
    val likers = data.likes[entry.uid]?.get(entry.id).orEmpty()
    val liked = me in likers
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = onOpen).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.padding(end = 10.dp, bottom = 6.dp)) {
                Artwork(imageUrl(activity.poster, "w185"), activity.title, Modifier.width(54.dp).height(80.dp), RoundedCornerShape(10.dp), showTitle = false)
                FriendAvatar(friend.letter, color, 32.dp, Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 6.dp), border = AppBackground)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Text(friend.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(7.dp))
                    Text(timeText(activity.at, now), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
                }
                Text(activity.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(feedText(activity, own, at), style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = TextSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (lock != null) LockNote(lockText(lock), Modifier.padding(top = 2.dp))
                else activity.rating?.let { Text(stringResource(R.string.friends_gave, it), style = MaterialTheme.typography.labelMedium, color = WarmAccent, modifier = Modifier.padding(top = 1.dp)) }
            }
        }
        // Tasarımdaki gibi kilitli satırda kalp yok; daha önce beğenilmişse sayısı görünür kalır.
        if (lock != null && likers.isEmpty()) return@Row
        val likeText = stringResource(if (liked) R.string.friends_unlike else R.string.friends_like)
        val countText = androidx.compose.ui.res.pluralStringResource(R.plurals.friends_like_count, likers.size, likers.size)
        Column(
            Modifier.width(48.dp).heightIn(min = 56.dp)
                .tvFocusable(shape = Shapes.chip, onClick = { onLike(!liked) })
                .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "$likeText, ${friend.name}, ${activity.title}"; stateDescription = countText },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            WlIcon(if (liked) R.drawable.ic_wl_heart_fill else R.drawable.ic_wl_heart, tint = if (liked) LikeActive else TextSecondary, size = 22.dp)
            if (likers.isNotEmpty()) Text(likers.size.toString(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (liked) LikeActive else TextSecondary)
        }
    }
}

@Composable
private fun FriendRow(friend: Person, watching: Map<String, WatchingNow>?, color: Color, onClick: () -> Unit) {
    val latest = watching?.values?.maxByOrNull { it.at }
    val description = stringResource(R.string.friends_open_profile, friend.name)
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = onClick).semantics { role = Role.Button; contentDescription = description }.heightIn(min = 60.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FriendAvatar(friend.letter, color, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(friend.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                latest?.let { stringResource(R.string.friends_at, it.title, it.episode) } ?: "@${friend.username}",
                style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
    }
}

@Composable
private fun FriendsSkeleton(onBack: () -> Unit) {
    val window = rememberWindowSize()
    val color = skeletonColor()
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = window.side)) {
            Spacer(Modifier.height(heroSize(window) - 70.dp))
            SkeletonBox(color, Modifier.width(150.dp).height(16.dp))
            Spacer(Modifier.height(10.dp))
            SkeletonBox(color, Modifier.width(240.dp).height(38.dp))
            Spacer(Modifier.height(40.dp))
            repeat(4) {
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkeletonBox(color, Modifier.width(54.dp).height(80.dp))
                    Spacer(Modifier.width(22.dp))
                    Column {
                        SkeletonBox(color, Modifier.width(90.dp).height(13.dp))
                        Spacer(Modifier.height(8.dp))
                        SkeletonBox(color, Modifier.width(180.dp).height(18.dp))
                    }
                }
            }
        }
        FriendsHeader(onBack, focus)
    }
}

/** Henüz arkadaş yok: yalnızca kullanıcının kendi dairesi, çizgide ve başlığın üstünde. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmptyFriends(viewModel: MediaViewModel, onBack: () -> Unit, onSearch: () -> Unit) {
    val load by viewModel.friends.load.collectAsState()
    val context = LocalContext.current
    val window = rememberWindowSize()
    val account by viewModel.friends.account.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val cover = remember(myList) { WatchStats.coverItem(myList)?.backdropUrl }
    val letter = account.me?.letter.orEmpty()
    val username = account.me?.username
    val focus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    RequestTvFocus(focus)
    val line: @Composable (Modifier) -> Unit = { modifier ->
        EpisodeLine(8, 4, emptyList(), { letter }, { TextSecondary }, "", modifier, if (window.isPhone) 36.dp else 44.dp, showNumbers = false)
    }
    val text: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            FriendAvatar(letter, null, if (window.isPhone) 60.dp else 72.dp, border = AppBackground)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.friends_empty_title), style = MaterialTheme.typography.headlineLarge.copy(fontSize = if (window.isPhone) 34.sp else 48.sp, lineHeight = if (window.isPhone) 38.sp else 52.sp), color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.friends_empty_text), style = MaterialTheme.typography.bodyLarge.copy(fontSize = if (window.isPhone) 16.sp else 18.sp), color = TextSoft)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(stringResource(R.string.friends_invite), { username?.let { shareInvite(context, it) } }, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_send, minHeight = 52.dp, focusRequester = focus)
                SecondaryButton(stringResource(R.string.friends_search_by_name), onSearch, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_search, minHeight = 52.dp, background = ButtonDark)
            }
        }
    }
    PullToRefreshBox(isRefreshing = load.loading, onRefresh = { viewModel.friends.refresh(force = true) }, modifier = Modifier.fillMaxSize()) {
        CoverPage(cover, phoneImage = 470.dp, focus = contentFocus) {
            if (window.isWide) {
                Row(Modifier.fillMaxWidth().padding(horizontal = window.side).padding(bottom = 64.dp), verticalAlignment = Alignment.Bottom) {
                    text(Modifier.width(if (window.width < 1100.dp) 420.dp else 480.dp))
                    Spacer(Modifier.width(72.dp))
                    line(Modifier.weight(1f).padding(bottom = 8.dp))
                }
            } else {
                Column(Modifier.padding(horizontal = window.side).widthIn(max = 560.dp).padding(bottom = 32.dp)) {
                    line(Modifier)
                    Spacer(Modifier.height(36.dp))
                    text(Modifier)
                }
            }
        }
    }
    FriendsHeader(onBack, below = contentFocus) {
        TvRefresh(viewModel)
        AddButton(viewModel, onSearch)
    }
}
