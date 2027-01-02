package com.kaan.watchlist.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.data.repository.GroupListBlock
import com.kaan.watchlist.domain.model.GroupList
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.OwnListRules
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.screens.friends.ActionMenu
import com.kaan.watchlist.screens.friends.FriendsFrame
import com.kaan.watchlist.screens.friends.MenuAction
import com.kaan.watchlist.screens.tabs.fullRow
import com.kaan.watchlist.ui.components.AvatarStack
import com.kaan.watchlist.ui.components.Backdrop
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.FriendAvatar
import com.kaan.watchlist.ui.components.PosterTile
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.WindowSize
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.layoutBleed
import com.kaan.watchlist.ui.components.posterColumns
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrim
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.components.wideTitle
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.RoundOnImage
import com.kaan.watchlist.ui.theme.TextOnImage
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Kullanıcının kendi listelerinden biri. */
@Composable
fun OwnListScreen(navController: NavController, viewModel: MediaViewModel, listId: String) {
    val lists by viewModel.ownLists.collectAsState()
    // Paylaşımı biten liste, numarasından üretilen yeni numarayla kendi listelerinde sürer.
    val list = lists.find { it.id == listId } ?: lists.find { it.id == GroupListRules.afterSharing(listId) }
    // Liste silindi (başka cihazda da olabilir) veya hesap değişti.
    if (list == null) {
        LaunchedEffect(Unit) { navController.popBackStack(Screen.OwnList.route, inclusive = true) }
        FriendsFrame(viewModel) { }
        return
    }
    FriendsFrame(viewModel) { ListContent(navController, viewModel, list) }
}

@Composable
private fun ListContent(navController: NavController, viewModel: MediaViewModel, list: OwnList) {
    val window = rememberWindowSize()
    val myList by viewModel.myList.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val media = remember(list, myList, favorites) { list.items.map { it to viewModel.mediaOf(it, myList, favorites) } }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var itemMenu by remember { mutableStateOf<OwnListItem?>(null) }
    var inviting by rememberSaveable { mutableStateOf(false) }
    var showMembers by rememberSaveable { mutableStateOf(false) }
    var ending by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val group = list.group
    val account by viewModel.friends.account.collectAsState()
    val me by viewModel.accountId.collectAsState()
    val colors = rememberMemberColors(viewModel, group, me)
    val block = viewModel.groups.block.collectAsState().value.takeIf { group != null }
    /** Ortak liste şu an değiştirilemiyorsa pencere açılmaz, nedeni yazılır. */
    val ifOpen: (() -> Unit) -> Unit = { action -> if (block == null) action() else viewModel.showMessage(context.getString(blockText(block))) }
    LaunchedEffect(Unit) { if (group != null) viewModel.friends.refresh() }
    val grid = rememberLazyGridState()
    val openedFocus = remember { FocusRequester() }
    val addFocus = remember { FocusRequester() }
    RequestTvFocus(if (list.items.any { it.key == opened }) openedFocus else addFocus)

    val copied = stringResource(R.string.group_copied)
    val limit = pluralStringResource(R.plurals.lists_limit, OwnListRules.MAX_LISTS, OwnListRules.MAX_LISTS)
    val copy: () -> Unit = { viewModel.showMessage(if (viewModel.copyList(list) != null) copied else limit) }
    val open: (OwnListItem) -> Unit = { item ->
        opened = item.key
        viewModel.cacheMedia(viewModel.mediaOf(item, myList, favorites))
        navController.navigate(Screen.Detail.createRoute(item.type, item.id))
    }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(posterColumns(window)), state = grid, modifier = Modifier.fillMaxSize().scrollWithDpad(grid),
            contentPadding = PaddingValues(start = window.side, end = window.side, bottom = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(if (window.isPhone) 12.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(if (window.isPhone) 18.dp else 22.dp)
        ) {
            fullRow("head") {
                ListHead(
                    viewModel, list, media.count { it.second.isWatched }, media.firstOrNull()?.second?.backdropUrl.orEmpty(), window, addFocus, me, colors, block,
                    onAdd = { ifOpen { adding = true } },
                    onPick = {
                        opened = null
                        viewModel.pick.startFrom(list.id)
                        navController.navigate(Screen.PickResult.route) { launchSingleTop = true }
                    }
                )
            }
            if (media.isEmpty()) fullRow("empty") { DialogText(stringResource(R.string.lists_empty)) }
            items(media, key = { it.first.key }) { (item, known) ->
                PosterTile(
                    posterUrl = known.posterUrl, title = item.title, subtitle = if (group == null) UiText.typeAndYear(known) else adderText(group, item.key, me), watched = known.isWatched,
                    onClick = { open(item) }, onLongClick = { itemMenu = item }, focusRequester = openedFocus.takeIf { item.key == opened }
                ) {
                    val by = group?.items?.get(item.key)?.by
                    group?.members?.get(by)?.let { FriendAvatar(letterOf(it.name), colors[by], 30.dp, Modifier.align(Alignment.BottomStart).padding(6.dp), border = AppBackground) }
                }
            }
        }
        // Üstteki düğmeler görselin üzerinde durur; kumandada aşağı tuşu onlardan listenin düğmesine iner.
        val toAdd = Modifier.focusProperties { down = if (grid.firstVisibleItemIndex == 0) addFocus else FocusRequester.Default }
        val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 500 } }
        StatusBarShade(scrolled)
        Row(
            Modifier.fillMaxWidth().statusBarsPadding()
                .padding(start = if (window.isPhone) 12.dp else window.side - 2.dp, end = if (window.isPhone) 12.dp else window.side - 2.dp, top = if (window.isPhone || window.isShort) 6.dp else 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), { navController.popBackStack() }, toAdd, background = RoundOnImage)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!list.isMine) RoundIconButton(R.drawable.ic_wl_users, stringResource(R.string.group_members), { showMembers = true }, toAdd, background = RoundOnImage)
                else if (account.status != FriendsStatus.GUEST) RoundIconButton(R.drawable.ic_wl_user_add, stringResource(R.string.group_share_list), { ifOpen { inviting = true } }, toAdd, background = RoundOnImage)
                RoundIconButton(R.drawable.ic_wl_more, stringResource(R.string.friends_more), { showMenu = true }, toAdd, background = RoundOnImage)
            }
        }
    }

    if (showMenu) ActionMenu(
        when {
            group == null -> listOf(MenuAction(R.string.lists_rename) { renaming = true }, MenuAction(R.string.lists_delete, danger = true) { deleting = true })
            list.isMine -> listOf(
                MenuAction(R.string.group_members) { showMembers = true }, MenuAction(R.string.lists_rename) { ifOpen { renaming = true } },
                MenuAction(R.string.group_end, danger = true) { ifOpen { ending = true } }
            )
            else -> listOf(
                MenuAction(R.string.group_members) { showMembers = true }, MenuAction(R.string.group_copy) { copy() },
                MenuAction(R.string.group_leave, danger = true) { ifOpen { ending = true } }
            )
        },
        onDismiss = { showMenu = false }
    )
    itemMenu?.let { item ->
        ActionMenu(
            listOfNotNull(
                MenuAction(R.string.card_go_to_details) { open(item) },
                MenuAction(R.string.lists_remove, danger = true) { ifOpen { viewModel.removeFromOwnList(list.id, item, undo = true) } }.takeIf { group == null || GroupListRules.canRemove(group, item.key, me) }
            ),
            onDismiss = { itemMenu = null }
        )
    }
    if (renaming) ListNameDialog(stringResource(R.string.lists_rename), list.name, stringResource(R.string.general_save), { renaming = false }) {
        renaming = false
        viewModel.renameList(list.id, it)
    }
    if (deleting) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlDialog(
            onDismissRequest = { deleting = false }, title = stringResource(R.string.lists_delete_title, list.name),
            buttons = {
                DialogButtons(
                    stringResource(R.string.lists_delete), {
                        deleting = false
                        viewModel.deleteList(list.id)
                    }, stringResource(R.string.general_cancel), { deleting = false }, confirmFocus = focus
                )
            }
        ) { DialogText(stringResource(R.string.lists_delete_text)) }
    }
    if (adding) AddTitlesDialog(viewModel, list) { adding = false }
    if (inviting) ShareListDialog(viewModel, list, onFriends = { navController.navigate(Screen.Friends.route) { launchSingleTop = true } }) { inviting = false }
    if (showMembers && group != null) MembersDialog(viewModel, group, me, onInvite = { showMembers = false; ifOpen { inviting = true } }) { showMembers = false }
    if (ending && group != null) {
        val done = stringResource(if (list.isMine) R.string.group_ended else R.string.group_left, list.name)
        ConfirmGroupDialog(
            stringResource(if (list.isMine) R.string.group_end_title else R.string.group_leave_title, list.name),
            stringResource(if (list.isMine) R.string.group_end_text else R.string.group_leave_text),
            stringResource(if (list.isMine) R.string.group_end else R.string.group_leave_short), { ending = false }
        ) {
            ending = false
            viewModel.groupAction(done) { if (list.isMine) end(list.id) else leave(list.id) }
        }
    }
}

@Composable
private fun adderText(group: GroupList, key: String, me: String?): String {
    val by = group.items[key]?.by
    if (by != null && by == me) return stringResource(R.string.group_added_you)
    return group.members[by]?.let { stringResource(R.string.group_added, it.name) } ?: stringResource(R.string.group_added_left)
}

/** İlk yapımın sahnesi, listenin adı, izlenen sayısı ve düğmeler. */
@Composable
private fun ListHead(
    viewModel: MediaViewModel, list: OwnList, watched: Int, knownBackdrop: String, window: WindowSize, addFocus: FocusRequester,
    me: String?, colors: Map<String, Color?>, block: GroupListBlock?, onAdd: () -> Unit, onPick: () -> Unit
) {
    val first = list.items.firstOrNull()
    val image by produceState(knownBackdrop.ifEmpty { null }, first?.key, knownBackdrop) {
        value = knownBackdrop.ifEmpty { first?.let { viewModel.backdropUrl(it) ?: UiText.posterUrl(it.posterPath) } }
    }
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.lists_add_titles), onAdd, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_plus, minHeight = 52.dp, focusRequester = addFocus)
            if (first != null) SecondaryButton(stringResource(R.string.lists_pick), onPick, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_dice, minHeight = 52.dp, background = ButtonDark)
        }
    }
    val title: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            val size = if (list.name.length > 16) 30 else 38
            Text(
                list.name, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                style = if (window.isWide) wideTitle(window, list.name, max = 60) else MaterialTheme.typography.displayMedium.copy(fontSize = size.sp, lineHeight = (size + 3).sp, fontWeight = FontWeight.ExtraBold)
            )
            val group = list.group
            val counted = if (first != null) stringResource(R.string.lists_watched, watched, list.items.size) else null
            val line = listOfNotNull(group?.let { sharedWith(it, me) }, counted).joinToString(", ")
            if (line.isNotEmpty()) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (group != null) {
                    val people = listOfNotNull(me?.let { group.members[it]?.let { member -> letterOf(member.name) to null } }) + group.others(me).map { (uid, member) -> letterOf(member.name) to colors[uid] }
                    AvatarStack(people.take(if (people.size > 4) 3 else 4), 32.dp, 10.dp, AppBackground, extra = if (people.size > 4) people.size - 3 else 0)
                    Spacer(Modifier.width(10.dp))
                }
                Text(line, color = TextOnImage, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
            }
            if (block != null) Text(stringResource(if (block == GroupListBlock.OFFLINE) R.string.group_offline_note else R.string.feature_unavailable), color = WarmAccent, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), modifier = Modifier.padding(top = 6.dp))
        }
    }
    val height = if (window.isShort) 190.dp else if (window.isWide) 300.dp else 270.dp
    Box(Modifier.layoutBleed(window.side)) {
        Backdrop(image, height, scrim(0f to 0.5f, 0.4f to 0.25f, 1f to 1f))
        Column(Modifier.fillMaxWidth().heightIn(min = height).padding(start = window.side, end = window.side, top = 96.dp, bottom = 6.dp), Arrangement.Bottom) {
            if (window.isWide) {
                Row(verticalAlignment = Alignment.Bottom) {
                    title(Modifier.weight(1f))
                    Spacer(Modifier.width(32.dp))
                    buttons(Modifier.width(if (first == null) 200.dp else 360.dp))
                }
            } else {
                title(Modifier)
                Spacer(Modifier.height(20.dp))
                buttons(Modifier.fillMaxWidth())
            }
        }
    }
}
