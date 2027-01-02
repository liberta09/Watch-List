package com.kaan.watchlist.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.data.repository.GroupListBlock
import com.kaan.watchlist.domain.friends.Person
import com.kaan.watchlist.domain.model.GroupList
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.ListInvite
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.screens.friends.errorText
import com.kaan.watchlist.screens.friends.joinNames
import com.kaan.watchlist.screens.friends.rememberFriendColors
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel

internal fun letterOf(name: String): String = name.firstOrNull { it.isLetterOrDigit() }?.toString() ?: "?"

/** Üyelerin dairesi; arkadaşlar her yerdeki renkleriyle, arkadaşın arkadaşı kalan renklerden biriyle. Kullanıcının kendisi null. */
@Composable
internal fun rememberMemberColors(viewModel: MediaViewModel, group: GroupList?, me: String?): Map<String, Color?> {
    val data by viewModel.friends.data.collectAsState()
    val friends = rememberFriendColors(data.people)
    return remember(group, friends, me) {
        val others = group?.others(me).orEmpty().map { it.first }
        val free = FriendColors.filter { color -> others.none { friends[it] == color } }.ifEmpty { FriendColors }
        others.filter { it !in friends }.sorted().withIndex().associate { (index, uid) -> uid to free[index % free.size] } + others.mapNotNull { uid -> friends[uid]?.let { uid to it } } + listOfNotNull(me?.let { it to null })
    }
}

/** "Elif ve Mert ile ortak"; henüz katılan yoksa davetin beklendiği. */
@Composable
internal fun sharedWith(group: GroupList, me: String?): String {
    val names = group.others(me).map { it.second.name }
    return when {
        names.isEmpty() -> stringResource(R.string.group_nobody)
        names.size > 3 -> pluralStringResource(R.plurals.group_with_more, names.size - 2, names[0], names[1], names.size - 2)
        else -> stringResource(R.string.group_with, joinNames(names))
    }
}

internal fun blockText(block: GroupListBlock): Int = if (block == GroupListBlock.OFFLINE) R.string.group_offline else R.string.feature_unavailable

/** Listelerim'in üstündeki davet satırı. */
@Composable
internal fun InviteRow(viewModel: MediaViewModel, invite: ListInvite, focus: FocusRequester?, onJoined: (String) -> Unit) {
    val data by viewModel.friends.data.collectAsState()
    val colors = rememberFriendColors(data.people)
    val window = rememberWindowSize()
    var busy by remember { mutableStateOf(false) }
    val text: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            FriendAvatar(letterOf(invite.fromName), colors[invite.from] ?: FriendColors[0], 40.dp)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.group_invited, invite.fromName, invite.listName), color = TextPrimary, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp), modifier = Modifier.weight(1f))
        }
    }
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        DialogButtonsRow(modifier, busy, focus, onDecline = {
            busy = true
            viewModel.groupAction(onEnd = { busy = false }) { decline(invite) }
        }) {
            busy = true
            viewModel.groupAction(onDone = { onJoined(invite.id) }, onEnd = { busy = false }) { join(invite) }
        }
    }
    val frame = Modifier.fillMaxWidth().clip(Shapes.button).background(SurfaceColor).padding(14.dp)
    if (window.isPhone) Column(frame) {
        text(Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        buttons(Modifier.fillMaxWidth())
    } else Row(frame, verticalAlignment = Alignment.CenterVertically) {
        text(Modifier.weight(1f))
        Spacer(Modifier.width(20.dp))
        buttons(Modifier.width(320.dp))
    }
}

@Composable
private fun DialogButtonsRow(modifier: Modifier, busy: Boolean, focus: FocusRequester?, onDecline: () -> Unit, onJoin: () -> Unit) {
    // Çok büyük yazıda yan yana sığmıyor, kelime ortasından bölünüyordu.
    if (LocalDensity.current.fontScale > 1.5f) Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton(stringResource(R.string.group_join), onJoin, Modifier.fillMaxWidth(), enabled = !busy, minHeight = 46.dp, focusRequester = focus)
        SecondaryButton(stringResource(R.string.group_decline), onDecline, Modifier.fillMaxWidth(), enabled = !busy, minHeight = 46.dp, background = ButtonDark)
    } else Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton(stringResource(R.string.group_decline), onDecline, Modifier.weight(1f).fillMaxHeight(), enabled = !busy, minHeight = 46.dp, background = ButtonDark)
        PrimaryButton(stringResource(R.string.group_join), onJoin, Modifier.weight(1f).fillMaxHeight(), enabled = !busy, minHeight = 46.dp, focusRequester = focus)
    }
}

@Composable
private fun PersonRow(letter: String, color: Color?, name: String, note: String?, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        FriendAvatar(letter, color, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp))
            if (note != null) Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

/** Arkadaşları listeye çağırma. Kendi listesi, onaylanınca ortak olur. */
@Composable
internal fun ShareListDialog(viewModel: MediaViewModel, list: OwnList, onFriends: () -> Unit, onDismiss: () -> Unit) {
    val data by viewModel.friends.data.collectAsState()
    val account by viewModel.friends.account.collectAsState()
    val load by viewModel.friends.load.collectAsState()
    val colors = rememberFriendColors(data.people)
    val group = list.group
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var pending by remember { mutableStateOf<Set<String>?>(if (group == null) emptySet() else null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { viewModel.friends.refresh() }
    LaunchedEffect(group?.members?.keys) { if (group != null) pending = viewModel.groups.pendingInvites(list.id) ?: pending ?: emptySet() }
    val people = data.people.filter { group == null || it.uid !in group.members }
    val none = account.status == FriendsStatus.OFF || (data.loaded && data.people.isEmpty())
    val waiting = pending
    RequestTvFocus(if (people.isEmpty()) confirmFocus else focus, people.isEmpty())
    val done = stringResource(R.string.group_invites_sent)
    WlDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = stringResource(R.string.group_invite_title),
        buttons = {
            if (none) DialogButtons(stringResource(R.string.group_open_friends), { onDismiss(); onFriends() }, stringResource(R.string.general_cancel), onDismiss, confirmFocus = confirmFocus)
            else DialogButtons(
                stringResource(if (group == null) R.string.group_share else R.string.group_invite),
                {
                    busy = true
                    problem = null
                    val chosen = people.filter { it.uid in picked }
                    viewModel.groupAction(done, onDone = onDismiss, onEnd = { busy = false }, onFail = { problem = it }) { share(list.id, chosen) }
                },
                stringResource(R.string.general_cancel), { if (!busy) onDismiss() }, confirmEnabled = picked.isNotEmpty() && !busy, confirmFocus = confirmFocus
            )
        }
    ) {
        when {
            none -> DialogText(stringResource(R.string.group_no_friends))
            people.isEmpty() && load.error != null -> DialogText(stringResource(errorText(load.error!!)))
            people.isEmpty() && data.loaded -> DialogText(stringResource(R.string.group_all_in))
            people.isEmpty() || waiting == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = WarmAccent) }
            else -> {
                DialogText(stringResource(R.string.group_share_note))
                Spacer(Modifier.height(10.dp))
                val taken = (group?.members?.size ?: 1) + waiting.size + picked.size
                people.forEachIndexed { index, person ->
                    val invited = person.uid in waiting
                    val checked = person.uid in picked
                    val enabled = !busy && !invited && (checked || taken < GroupListRules.MAX_MEMBERS)
                    PersonRow(
                        person.letter, colors[person.uid], person.name, if (invited) stringResource(R.string.group_invite_waiting) else null,
                        Modifier.alpha(if (enabled || busy) 1f else 0.55f)
                            .tvFocusable(shape = Shapes.chip, scaleOnFocus = 1f, focusRequester = if (index == 0) focus else null, onClick = { if (enabled) picked = if (checked) picked - person.uid else picked + person.uid })
                            .semantics(mergeDescendants = true) { role = Role.Checkbox; toggleableState = ToggleableState(checked) }
                    ) { if (!invited) CheckMark(checked) }
                }
                if (taken >= GroupListRules.MAX_MEMBERS) Text(stringResource(R.string.group_limit_people, GroupListRules.MAX_MEMBERS), color = TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp))
            }
        }
        if (busy) Text(stringResource(R.string.group_sending), color = TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(6.dp))
        ProblemText(problem)
    }
}

/** Listedekiler; sahibi üye çıkarır ve yanıtlanmamış daveti geri çeker. */
@Composable
internal fun MembersDialog(viewModel: MediaViewModel, group: GroupList, me: String?, onInvite: () -> Unit, onDismiss: () -> Unit) {
    val data by viewModel.friends.data.collectAsState()
    val colors = rememberMemberColors(viewModel, group, me)
    val friendColors = rememberFriendColors(data.people)
    val mine = group.owner == me
    var pending by remember { mutableStateOf<Set<String>>(emptySet()) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(group.members.keys, busy) { if (mine && !busy) viewModel.groups.pendingInvites(group.id)?.let { pending = it } }
    val target = removing?.let { uid -> group.members[uid]?.let { uid to it } }
    if (target != null) {
        val (uid, member) = target
        val removed = stringResource(R.string.group_removed, member.name)
        ConfirmGroupDialog(stringResource(R.string.group_remove_title, member.name), stringResource(R.string.group_remove_text), stringResource(R.string.group_remove), { removing = null }) {
            removing = null
            busy = true
            problem = null
            viewModel.groupAction(removed, onEnd = { busy = false }, onFail = { problem = it }) { removeMember(group.id, uid) }
        }
        return
    }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss, title = stringResource(R.string.group_members),
        buttons = {
            if (mine) DialogButtons(stringResource(R.string.group_invite), onInvite, stringResource(R.string.general_close), onDismiss, confirmFocus = focus)
            else SecondaryButton(stringResource(R.string.general_close), onDismiss, Modifier.fillMaxWidth(), focusRequester = focus)
        }
    ) {
        (listOfNotNull(me?.let { uid -> group.members[uid]?.let { uid to it } }) + group.others(me)).forEach { (uid, member) ->
            val note = listOfNotNull(R.string.friends_you.takeIf { uid == me }, R.string.group_owner.takeIf { uid == group.owner }).mapIndexed { index, text -> stringResource(text).let { if (index == 0) it else it.replaceFirstChar { first -> first.lowercase(UiText.locale) } } }.joinToString(", ").ifEmpty { null }
            PersonRow(letterOf(member.name), colors[uid], member.name, note) {
                if (mine && uid != me) TextAction(stringResource(R.string.group_remove), { removing = uid }, color = DangerText, enabled = !busy)
            }
        }
        for (uid in pending) {
            val person: Person = data.person(uid) ?: continue
            PersonRow(person.letter, friendColors[uid], person.name, stringResource(R.string.group_invite_waiting)) {
                TextAction(stringResource(R.string.group_withdraw), {
                    busy = true
                    problem = null
                    viewModel.groupAction(onEnd = { busy = false }, onFail = { problem = it }) { withdraw(group.id, uid) }
                }, enabled = !busy)
            }
        }
        ProblemText(problem)
    }
}

/** Pencere açıkken ekranın altındaki yazı karanlıkta kalır; neden pencerenin içinde yazar. */
@Composable
private fun ProblemText(text: String?) {
    if (text != null) Text(text, color = DangerText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(6.dp).semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun ConfirmGroupDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss, title = title,
        buttons = { DialogButtons(confirm, onConfirm, stringResource(R.string.general_cancel), onDismiss, confirmFocus = focus) }
    ) { DialogText(text) }
}
