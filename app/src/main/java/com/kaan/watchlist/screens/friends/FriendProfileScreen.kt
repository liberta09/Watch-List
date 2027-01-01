package com.kaan.watchlist.screens.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.ActionResult
import com.kaan.watchlist.data.repository.FriendsRepository
import com.kaan.watchlist.domain.friends.*
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.tabs.settings.ConfirmDialog
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

private const val MAX_WATCHING = 3
private const val MAX_ROWS = 20
private const val MAX_LOVED = 12

private enum class Ask { REMOVE, REPORT, BLOCK }

/** Arkadaşın paylaştıkları. Paylaşmadığı bölüm hiç çizilmez ve bunun nedeni yazılmaz. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendProfileScreen(navController: NavController, viewModel: MediaViewModel, uid: String) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    val data by viewModel.friends.data.collectAsState()
    val account by viewModel.friends.account.collectAsState()
    val profiles by viewModel.friends.profiles.collectAsState()
    val load by viewModel.friends.profileLoad.collectAsState()
    val colors = rememberFriendColors(data.people)
    val friend = data.person(uid)
    val profile = profiles[uid]
    val back: () -> Unit = { navController.popBackStack() }
    var menu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val backFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)
    LaunchedEffect(uid) {
        viewModel.friends.refresh()
        viewModel.friends.loadProfile(uid)
    }

    FriendsFrame(viewModel) {
        when {
            friend == null -> Box(Modifier.fillMaxSize()) {
                if (data.loaded) MessagePane(stringResource(R.string.friends_profile_gone), actionText = stringResource(R.string.general_back), onAction = back)
            }
            else -> PullToRefreshBox(load.loading, { viewModel.friends.loadProfile(uid, force = true) }, Modifier.fillMaxSize()) {
                ProfileContent(navController, viewModel, friend, colors[uid] ?: FriendColors[0], profile, load.error?.let { stringResource(errorText(it)) }, window, contentFocus)
            }
        }
        Row(
            // İçerik düğmelerin altından geçtiği için kumanda onu "aşağıda" saymaz; yolu elle verilir.
            Modifier.focusProperties { if (friend != null) down = contentFocus }.fillMaxWidth().statusBarsPadding().padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, end = if (window.isPhone) 12.dp else window.side - 2.dp, top = if (window.isPhone || window.isShort) 6.dp else 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), back, background = RoundOnImage, focusRequester = backFocus)
            if (friend != null) RoundIconButton(R.drawable.ic_wl_more, stringResource(R.string.friends_more), { menu = true }, background = RoundOnImage)
        }
    }

    if (friend == null) return
    fun run(done: Int, leave: Boolean = false, action: suspend FriendsRepository.() -> ActionResult) = viewModel.friendAction {
        val problem = action().message
        viewModel.showMessage(if (problem != null) context.getString(problem) else context.getString(done, friend.name))
        if (problem == null && leave && navController.currentDestination?.route == Screen.FriendProfile.route) navController.popBackStack()
    }
    if (menu) {
        val muted = uid in account.muted
        ActionMenu(
            onDismiss = { menu = false },
            actions = listOf(
                MenuAction(if (muted) R.string.friends_unmute else R.string.friends_mute) { run(if (muted) R.string.friends_unmuted else R.string.friends_muted) { setMuted(friend, !muted) } },
                MenuAction(R.string.friends_remove) { ask = Ask.REMOVE },
                MenuAction(R.string.friends_report, danger = true) { ask = Ask.REPORT },
                MenuAction(R.string.friends_block, danger = true) { ask = Ask.BLOCK }
            )
        )
    }
    when (ask) {
        Ask.REMOVE -> ConfirmDialog(stringResource(R.string.friends_remove_ask, friend.name), stringResource(R.string.friends_remove), { ask = null }, stringResource(R.string.friends_cancel)) {
            ask = null
            run(R.string.friends_removed, leave = true) { removeFriend(friend) }
        }
        Ask.BLOCK -> ConfirmDialog(stringResource(R.string.friends_block_ask, friend.name), stringResource(R.string.friends_block), { ask = null }, stringResource(R.string.friends_cancel)) {
            ask = null
            run(R.string.friends_blocked, leave = true) { block(friend) }
        }
        Ask.REPORT -> ReportDialog({ ask = null }) { reason ->
            ask = null
            run(R.string.friends_reported) { report(friend, reason) }
        }
        null -> Unit
    }
}

@Composable
private fun ReportDialog(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.friends_report_ask),
        buttons = {
            DialogButtons(stringResource(R.string.friends_report), { reason?.let(onSend) }, stringResource(R.string.friends_cancel), onDismiss, confirmEnabled = reason != null)
        }
    ) {
        listOf("spam" to R.string.friends_report_spam, "name" to R.string.friends_report_name, "abuse" to R.string.friends_report_abuse, "other" to R.string.friends_report_other)
            .forEachIndexed { index, (key, text) -> OptionRow(stringResource(text), reason == key, { reason = key }, if (index == 0) focus else null) }
    }
}

internal class MenuAction(val text: Int, val danger: Boolean = false, val onClick: () -> Unit)

/** Üç nokta penceresi: telefonda alttan açılan sayfa, geniş ekranda ortada pencere. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActionMenu(actions: List<MenuAction>, onDismiss: () -> Unit) {
    if (LocalUpdateRequired.current) return
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    val rows: @Composable ColumnScope.() -> Unit = {
        actions.forEachIndexed { index, action ->
            Box(
                Modifier.fillMaxWidth().tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, focusRequester = if (index == 0) focus else null, onClick = { onDismiss(); action.onClick() })
                    .semantics { role = Role.Button }.heightIn(min = 56.dp).padding(horizontal = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) { Text(stringResource(action.text), style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = if (action.danger) DangerText else TextPrimary) }
            if (index != actions.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(OutlineColor))
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(stringResource(R.string.friends_cancel), onDismiss, Modifier.fillMaxWidth(), minHeight = 52.dp, background = ButtonDark)
    }
    if (rememberWindowSize().isPhone) {
        ModalBottomSheet(
            onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = SurfaceColor, contentColor = TextPrimary, dragHandle = null
        ) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp), content = rows) }
    } else {
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.padding(24.dp).width(420.dp).clip(RoundedCornerShape(28.dp)).background(SurfaceColor).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 22.dp), content = rows)
        }
    }
}

@Composable
private fun ProfileContent(navController: NavController, viewModel: MediaViewModel, friend: Person, color: Color, profile: com.kaan.watchlist.data.repository.FriendProfile?, error: String?, window: WindowSize, focus: FocusRequester) {
    val context = LocalContext.current
    val data by viewModel.friends.data.collectAsState()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val titles = profile?.titles.orEmpty()
    val watching = remember(data) { data.watching[friend.uid].orEmpty().filterValues { !it.done }.toList().sortedByDescending { it.second.at } }
    val ratings = remember(titles, myList, favorites) { PeopleRules.sharedRatings(titles, myList, favorites).take(MAX_ROWS) }
    // Eklenen yapım kartında tik görünsün diye liste ekran açıkken sabit kalır.
    val loved = remember(profile) { PeopleRules.lovedByFriend(titles, viewModel.myList.value, viewModel.favorites.value).take(MAX_LOVED) }
    val common = remember(titles, myList, favorites) { PeopleRules.common(titles, myList, favorites) }
    val cover = remember(watching, loved, ratings) { watching.firstNotNullOfOrNull { it.second.backdrop } ?: ratings.firstNotNullOfOrNull { it.second.backdropPath } }
    val open: (String, String, String?) -> Unit = { key, title, poster ->
        SocialKeys.parse(key)?.let { (id, type) ->
            viewModel.cacheMedia(MediaItem(id = id, title = title, posterPath = poster, backdropPath = null, year = "", overview = "", type = type))
            navController.navigate(Screen.Detail.createRoute(type, id))
        }
    }

    val watchingBlock: @Composable () -> Unit = {
        if (watching.isNotEmpty()) {
            Heading(stringResource(R.string.friends_watching_now))
            Spacer(Modifier.height(8.dp))
            watching.take(MAX_WATCHING).forEach { (key, show) ->
                val mine = findOwn(key, myList, favorites)?.takeIf { !it.isWatched }?.position
                WatchingRow(show, mine?.let { distanceText(Distance.between(it, show.position)) }, color) { open(key, show.title, show.poster) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    val ratingsBlock: @Composable () -> Unit = {
        if (ratings.isNotEmpty()) {
            val column = 52.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Heading(stringResource(R.string.friends_side_by_side), Modifier.weight(1f))
                listOf(stringResource(R.string.friends_you) to WarmAccent, friend.name to color).forEach { (name, tint) ->
                    Text(name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold), color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.width(column))
                }
            }
            Spacer(Modifier.height(6.dp))
            ratings.forEach { (key, own) ->
                val theirs = titles.getValue(key)
                val at = listOfNotNull(theirs.position, data.watching[friend.uid]?.get(key)?.position).maxOrNull()
                val lock = SpoilerRules.lock(own, at, theirs.done)
                Row(
                    Modifier.fillMaxWidth().tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, onClick = { open(key, own.title, own.posterPath) }).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Artwork(imageUrl(own.posterPath, "w185"), own.title, Modifier.width(44.dp).height(64.dp), RoundedCornerShape(9.dp), showTitle = false)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(own.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (lock != null) Text(lockText(lock), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Score(own.userRating.toString(), WarmAccent, column)
                    if (lock != null) Box(Modifier.width(column), contentAlignment = Alignment.Center) { WlIcon(R.drawable.ic_wl_lock, tint = TextSecondary, size = 20.dp) }
                    else Score(theirs.rating.toString(), color, column)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    val lovedBlock: @Composable () -> Unit = {
        if (loved.isNotEmpty()) {
            Heading(stringResource(R.string.friends_loved, friend.name))
            Spacer(Modifier.height(12.dp))
            loved.chunked(3).forEach { row ->
                Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (key, title) ->
                        val added = findOwn(key, myList, favorites) != null
                        LovedCard(title, added, color, Modifier.weight(1f), onOpen = { open(key, title.title, title.poster) }) {
                            val (id, type) = SocialKeys.parse(key) ?: return@LovedCard
                            viewModel.friendAction {
                                viewModel.showMessage(context.getString(if (viewModel.addByKey(id, type)) R.string.msg_added_to_list else R.string.friends_add_failed, title.title))
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    val stats: @Composable (Boolean) -> Unit = { wide ->
        val summary = profile?.summary ?: SocialSummary()
        val figures = listOfNotNull(
            summary.watched?.let { it.toString() to R.string.friends_sum_watched }, summary.episodes?.let { it.toString() to R.string.friends_sum_episodes },
            summary.average?.let { UiText.rating(it) to R.string.friends_sum_average }
        )
        if (figures.isNotEmpty()) Row(if (wide) Modifier else Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 44.dp else 10.dp)) {
            figures.forEach { (value, label) ->
                Column(if (wide) Modifier else Modifier.weight(1f)) {
                    Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (wide) 30.sp else 22.sp, lineHeight = if (wide) 35.sp else 27.sp), color = TextPrimary, maxLines = 1)
                    Text(stringResource(label), style = MaterialTheme.typography.bodySmall.copy(fontSize = if (wide) 14.sp else 13.sp), color = TextSecondary, maxLines = 2)
                }
            }
        }
    }
    val name: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            val big = window.isWide && !window.isShort
            Text(friend.name, style = MaterialTheme.typography.headlineLarge.copy(fontSize = if (big) 48.sp else 32.sp, lineHeight = if (big) 52.sp else 36.sp), color = TextPrimary, maxLines = if (window.isPhone) 2 else 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (common > 0) pluralStringResource(R.plurals.friends_common, common, common, friend.username) else "@${friend.username}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = if (big) 16.sp else 14.sp), color = TextSoft
            )
        }
    }

    val scroll = rememberScrollState()
    val image = if (window.isPhone) 200.dp else if (window.isShort || window.height < 620.dp) 210.dp else 270.dp
    Box(Modifier.fillMaxSize().scrollWithDpad(scroll).focusRequester(focus).focusGroup().verticalScroll(scroll)) {
        Backdrop(imageUrl(cover, "w1280"), image, scrim(0f to 0.35f, 0.4f to 0.3f, 1f to 1f))
        Column(Modifier.navigationBarsPadding().padding(start = window.side, end = window.side, bottom = 48.dp)) {
            if (window.isWide) {
                Row(Modifier.padding(top = image - 150.dp), verticalAlignment = Alignment.Bottom) {
                    FriendAvatar(friend.letter, color, 112.dp, border = AppBackground, borderWidth = 4.dp)
                    Spacer(Modifier.width(22.dp))
                    name(Modifier.weight(1f).padding(bottom = 8.dp, end = 24.dp))
                    Box(Modifier.padding(bottom = 8.dp)) { stats(true) }
                }
            } else {
                Row(Modifier.padding(top = image - 72.dp), verticalAlignment = Alignment.Bottom) {
                    FriendAvatar(friend.letter, color, 92.dp, border = AppBackground, borderWidth = 4.dp)
                    Spacer(Modifier.width(16.dp))
                    name(Modifier.weight(1f).padding(bottom = 4.dp))
                }
                stats(false)
            }
            Spacer(Modifier.height(if (window.isWide) 36.dp else 28.dp))
            if (error != null) Text(error, style = MaterialTheme.typography.labelMedium, color = ErrorText, modifier = Modifier.padding(bottom = 16.dp))
            if (profile == null) {
                if (error == null) {
                    val skeleton = skeletonColor()
                    repeat(3) { SkeletonBox(skeleton, Modifier.padding(bottom = 14.dp).fillMaxWidth().height(64.dp)) }
                }
            } else if (watching.isEmpty() && ratings.isEmpty() && loved.isEmpty()) {
                Text(stringResource(R.string.friends_profile_empty), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            } else if (window.isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(if (window.width < 1100.dp) 36.dp else 72.dp)) {
                    if (watching.isNotEmpty() || ratings.isNotEmpty()) Column(Modifier.weight(1f)) {
                        watchingBlock()
                        ratingsBlock()
                    }
                    if (loved.isNotEmpty()) Column(Modifier.width(if (window.width < 1100.dp) 360.dp else 500.dp)) { lovedBlock() }
                }
            } else {
                watchingBlock()
                ratingsBlock()
                lovedBlock()
            }
        }
    }
    StatusBarShade(scroll.value > 300)
}

@Composable
private fun Score(text: String, color: Color, width: Dp) =
    Text(text, style = MaterialTheme.typography.headlineMedium, color = color, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(width))

@Composable
private fun WatchingRow(show: WatchingNow, distance: String?, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, onClick = onClick).semantics(mergeDescendants = true) { role = Role.Button }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(imageUrl(show.backdrop ?: show.poster, "w300"), show.title, Modifier.width(112.dp).height(66.dp), showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(show.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(UiText.episode(show.season, show.episode), distance).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            show.count?.let {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(EpisodeTrack)) {
                    Box(Modifier.fillMaxWidth((show.episode / it.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
                }
            }
        }
    }
}

@Composable
private fun LovedCard(title: SharedTitle, added: Boolean, color: Color, modifier: Modifier, onOpen: () -> Unit, onAdd: () -> Unit) {
    val addText = stringResource(R.string.friends_add_title, title.title)
    val addedText = stringResource(R.string.detail_in_list)
    // Artı posterin içinde durduğu için kumanda kendiliğinden bulamaz: posterden aşağı artıya, artıdan yukarı postere.
    val posterFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    Column(modifier) {
        Box {
            Artwork(
                imageUrl(title.poster, "w342"), title.title,
                Modifier.fillMaxWidth().aspectRatio(2f / 3f).focusProperties { down = addFocus }.tvFocusable(shape = Shapes.poster, focusRequester = posterFocus, onClick = onOpen).semantics { role = Role.Button; contentDescription = title.title }
            )
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(48.dp).focusProperties { up = posterFocus }
                    .tvFocusable(shape = CircleShape, focusRequester = addFocus, onClick = { if (!added) onAdd() }).semantics { role = Role.Button; contentDescription = if (added) addedText else addText },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (added) CheckBlue else ButtonLight), contentAlignment = Alignment.Center) {
                    WlIcon(if (added) R.drawable.ic_wl_check else R.drawable.ic_wl_plus, tint = if (added) OnCheck else OnButtonLight, size = 22.dp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(title.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title.rating?.let { stringResource(R.string.friends_gave, it) } ?: stringResource(R.string.friends_its_favorite), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1)
    }
}
