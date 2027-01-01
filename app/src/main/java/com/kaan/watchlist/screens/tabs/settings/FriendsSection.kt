package com.kaan.watchlist.screens.tabs.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.ActionResult
import com.kaan.watchlist.data.repository.FriendsRepository
import com.kaan.watchlist.data.repository.FriendsStatus
import com.kaan.watchlist.data.repository.NameCheck
import com.kaan.watchlist.domain.friends.Usernames
import com.kaan.watchlist.screens.friends.LockNote
import com.kaan.watchlist.screens.friends.ShareToggles
import com.kaan.watchlist.screens.friends.UsernameField
import com.kaan.watchlist.screens.friends.imageUrl
import com.kaan.watchlist.screens.friends.message
import com.kaan.watchlist.screens.friends.rememberNameCheck
import com.kaan.watchlist.ui.components.*
import com.kaan.watchlist.ui.theme.*
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Ayarlar > Arkadaşlar: kullanıcı adı, görünenler, gizlenenler, engellenenler ve kapatma. */
@Composable
internal fun FriendsSection(viewModel: MediaViewModel, onOpenFriends: () -> Unit) {
    val context = LocalContext.current
    val window = rememberWindowSize()
    val account by viewModel.friends.account.collectAsState()
    var changeName by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var askOff by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun run(done: String?, action: suspend FriendsRepository.() -> ActionResult) {
        if (saving) return
        saving = true
        viewModel.friendAction {
            try {
                val problem = action().message
                if (problem != null) viewModel.showMessage(context.getString(problem)) else if (done != null) viewModel.showMessage(done)
            } finally {
                saving = false
            }
        }
    }

    if (account.status != FriendsStatus.ON) {
        if (account.status == FriendsStatus.LOADING) {
            Text(stringResource(R.string.general_loading), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            return
        }
        Text(stringResource(R.string.friends_off_text), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(Modifier.height(18.dp))
        PrimaryButton(stringResource(R.string.friends_enable), onOpenFriends, if (window.isPhone) Modifier.fillMaxWidth() else Modifier)
        // Kapatıldıktan sonra da engellenen kişilerin engeli kaldırılabilsin.
        if (account.blocked.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SettingRow(stringResource(R.string.friends_blocked_list), { showBlocked = true }, value = account.blocked.size.toString(), divider = false)
        }
    } else {
        val username: @Composable (Boolean) -> Unit = { divider ->
            SettingRow(stringResource(R.string.friends_username), { changeName = true }, value = account.me?.let { "@${it.username}" }, divider = divider)
        }
        val toggles: @Composable () -> Unit = { ShareToggles(account.settings) { new -> run(null) { setSettings { new } } } }
        val lists: @Composable (Boolean) -> Unit = { divider ->
            SettingRow(stringResource(R.string.friends_hidden), { showHidden = true }, stringResource(R.string.friends_hidden_desc), value = account.hidden.size.toString())
            SettingRow(stringResource(R.string.friends_blocked_list), { showBlocked = true }, value = account.blocked.size.toString(), divider = divider)
        }
        val off: @Composable () -> Unit = {
            SettingRow(stringResource(R.string.friends_turn_off), { askOff = true }, stringResource(R.string.friends_turn_off_desc), titleColor = DangerText, chevron = false, divider = false)
        }
        val visibleTitle: @Composable () -> Unit = { Text(stringResource(R.string.friends_what_visible), style = MaterialTheme.typography.labelMedium, color = TextSoft) }
        val note: @Composable () -> Unit = { LockNote(stringResource(R.string.friends_private_note), Modifier.padding(vertical = 10.dp), color = TextSoft, tint = WarmAccent, size = 18.dp) }
        if (window.isWide && window.width >= 1100.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Column(Modifier.weight(1f)) { visibleTitle(); toggles(); note() }
                Column(Modifier.weight(1f)) { username(true); lists(true); off() }
            }
        } else if (window.isWide) {
            username(true)
            Spacer(Modifier.height(14.dp))
            visibleTitle(); toggles(); note(); lists(true); off()
        } else {
            SectionCard { username(false) }
            Spacer(Modifier.height(20.dp))
            visibleTitle()
            Spacer(Modifier.height(8.dp))
            SectionCard { toggles() }
            note()
            Spacer(Modifier.height(8.dp))
            SectionCard { lists(false) }
            Spacer(Modifier.height(14.dp))
            SectionCard { off() }
        }
    }

    if (changeName) ChangeNameDialog(viewModel, account.me?.username.orEmpty()) { changeName = false }
    if (askOff) ConfirmDialog(stringResource(R.string.friends_turn_off_ask), stringResource(R.string.friends_turn_off), { askOff = false }, stringResource(R.string.friends_cancel)) {
        askOff = false
        run(context.getString(R.string.friends_turned_off)) { disable() }
    }
    if (showHidden) WlSheet({ showHidden = false }, stringResource(R.string.friends_hidden)) {
        if (account.hidden.isEmpty()) DialogText(stringResource(R.string.friends_hidden_none))
        account.hidden.entries.sortedBy { it.value.title }.forEach { (key, title) ->
            ListRow(title.title, stringResource(R.string.friends_show_title), image = { Artwork(imageUrl(title.poster, "w185"), title.title, Modifier.width(38.dp).height(56.dp), Shapes.small, showTitle = false) }) {
                run(null) { setHidden(key, title.title, title.poster, hide = false) }
            }
        }
    }
    if (showBlocked) WlSheet({ showBlocked = false }, stringResource(R.string.friends_blocked_list)) {
        if (account.blocked.isEmpty()) DialogText(stringResource(R.string.friends_blocked_none))
        account.blocked.forEach { person ->
            val done = stringResource(R.string.friends_unblocked, person.name)
            ListRow(person.name, stringResource(R.string.friends_unblock), subtitle = "@${person.username}", image = { FriendAvatar(person.letter, SelectedSurface, 44.dp, textColor = TextSoft) }) {
                run(done) { unblock(person) }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(PanelColor).padding(horizontal = 18.dp), content = content)

@Composable
private fun ListRow(title: String, action: String, subtitle: String? = null, image: @Composable () -> Unit, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        image()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextAction(action, onAction)
    }
}

@Composable
private fun ChangeNameDialog(viewModel: MediaViewModel, current: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val wait = remember { viewModel.friends.daysUntilNameChange() }
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    if (wait > 0) {
        WlDialog(onDismiss, stringResource(R.string.friends_change_name), buttons = { PrimaryButton(stringResource(R.string.general_ok), onDismiss, Modifier.fillMaxWidth(), focusRequester = focus) }) {
            DialogText(pluralStringResource(R.plurals.friends_change_wait, wait, wait))
        }
        return
    }
    var name by remember { mutableStateOf(current) }
    var saving by remember { mutableStateOf(false) }
    val check = rememberNameCheck(viewModel, name)
    val ready = !saving && name != current && Usernames.isValid(name) && check == NameCheck.FREE
    WlDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.friends_change_name),
        buttons = {
            DialogButtons(stringResource(R.string.general_save), {
                if (ready) {
                    saving = true
                    viewModel.friendAction {
                        val result = changeName(name)
                        saving = false
                        if (result == NameCheck.MINE) {
                            viewModel.showMessage(context.getString(R.string.friends_name_changed, name))
                            onDismiss()
                        } else viewModel.showMessage(context.getString(if (result == NameCheck.NETWORK) R.string.friends_offline else if (result == NameCheck.TAKEN) R.string.friends_name_taken else R.string.friends_action_failed))
                    }
                }
            }, stringResource(R.string.friends_cancel), onDismiss, confirmEnabled = ready)
        }
    ) {
        UsernameField(name, { name = it }, check, focus)
        Spacer(Modifier.height(12.dp))
        DialogText(stringResource(R.string.friends_change_name_note))
    }
}
