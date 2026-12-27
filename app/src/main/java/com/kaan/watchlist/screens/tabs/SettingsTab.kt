package com.kaan.watchlist.screens.tabs

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.domain.model.OpenShareResult
import com.kaan.watchlist.domain.model.ShareFilter
import com.kaan.watchlist.domain.model.ShareResult
import com.kaan.watchlist.domain.model.SharedListInfo
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.ProgressLine
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.rememberIsTv
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.CheckBlue
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.OnCheck
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.ProgressTrack
import com.kaan.watchlist.ui.theme.ScreenPadding
import com.kaan.watchlist.ui.theme.SelectedSurface
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.util.NotificationHelper
import com.kaan.watchlist.util.TraktSyncWorker
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.util.UpcomingScheduler
import com.kaan.watchlist.util.UpdateHelper
import com.kaan.watchlist.viewmodel.ImportState
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date

private const val TELEGRAM_URL = "https://t.me/+o-RFlV4U3UY5NGU8"

@Composable
fun SettingsTab(
    viewModel: MediaViewModel,
    bottomSpace: Dp,
    onLogout: () -> Unit,
    onOpenTelegramWeb: () -> Unit,
    onNavigateToSharedList: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp, bottom = bottomSpace)
    ) {
        Column(Modifier.widthIn(max = 720.dp)) {
            Text(stringResource(R.string.home_tab_settings), style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.padding(vertical = 2.dp))
            AccountGroup(viewModel, onLogout)
            TraktGroup(viewModel)
            SharingGroup(viewModel, onNavigateToSharedList)
            if (!rememberIsTv()) NotificationsGroup(viewModel)
            LanguageGroup(viewModel)
            AppGroup(viewModel, onOpenTelegramWeb)
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = TextMuted, modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp))
    Column(Modifier.fillMaxWidth().clip(Shapes.button).background(SurfaceColor).padding(4.dp), content = content)
}

/** Ayar satırı: solda ad ve açıklama, sağda değer, ok veya anahtar. [onClick] yoksa yalnızca bilgi gösterir. */
@Composable
private fun SettingRow(
    title: String,
    onClick: (() -> Unit)? = null,
    description: String? = null,
    value: String? = null,
    titleColor: Color = TextPrimary,
    descriptionColor: Color = TextMuted,
    checked: Boolean? = null
) {
    val base = Modifier.fillMaxWidth()
    val action = if (onClick == null) base else base
        .tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.01f, onClick = onClick)
        .semantics {
            role = if (checked != null) Role.Switch else Role.Button
            if (checked != null) toggleableState = ToggleableState(checked)
        }
    Row(action.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = titleColor)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = descriptionColor)
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, color = AccentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            checked != null -> {
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OnCheck,
                        checkedTrackColor = CheckBlue,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = SelectedSurface,
                        uncheckedBorderColor = OutlineColor
                    )
                )
            }
            onClick != null -> {
                Spacer(Modifier.width(8.dp))
                WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
            }
        }
    }
}

@Composable
private fun InfoLine(text: String, color: Color = TextMuted) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
}

@Composable
private fun AccountGroup(viewModel: MediaViewModel, onLogout: () -> Unit) {
    val guestAddVisible by viewModel.guestAddVisible.collectAsState()
    var askGuestAdd by remember { mutableStateOf(false) }

    Group(stringResource(R.string.settings_group_account)) {
        if (guestAddVisible) {
            SettingRow(stringResource(R.string.settings_add_guest_list), onClick = { askGuestAdd = true })
        }
        SettingRow(stringResource(R.string.settings_logout), onClick = onLogout, titleColor = ErrorText)
    }

    if (askGuestAdd) {
        val added = stringResource(R.string.msg_guest_list_added)
        val failed = stringResource(R.string.msg_guest_list_failed)
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlDialog(
            onDismissRequest = { askGuestAdd = false },
            buttons = {
                DialogButtons(
                    confirmText = stringResource(R.string.guest_merge_add),
                    onConfirm = {
                        askGuestAdd = false
                        viewModel.showMessage(if (viewModel.addGuestListToAccount()) added else failed)
                    },
                    dismissText = stringResource(R.string.general_cancel),
                    onDismiss = { askGuestAdd = false },
                    confirmFocus = focus
                )
            }
        ) {
            DialogText(stringResource(R.string.guest_merge_question))
        }
    }
}

@Composable
private fun TraktGroup(viewModel: MediaViewModel) {
    val context = LocalContext.current
    val connected by viewModel.traktConnected.collectAsState()
    val importState by viewModel.traktImportState.collectAsState()

    LaunchedEffect(Unit) { viewModel.checkTraktConnection() }

    Group(stringResource(R.string.settings_trakt_title)) {
        if (!viewModel.traktConfigured) {
            SettingRow(stringResource(R.string.settings_trakt_not_configured), titleColor = TextMuted)
        } else if (!connected) {
            SettingRow(stringResource(R.string.settings_trakt_connect), onClick = { viewModel.startTraktAuth() })
        } else {
            var autoPush by remember { mutableStateOf(viewModel.isTraktAutoPushEnabled()) }
            var pendingCount by remember { mutableStateOf(0) }
            var lastSuccessAt by remember { mutableStateOf(0L) }
            var lastStatus by remember { mutableStateOf<String?>(null) }
            var lastEnqueue by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                while (true) {
                    pendingCount = viewModel.getTraktPendingCount(context)
                    lastSuccessAt = viewModel.getTraktLastSyncSuccessAt()
                    lastStatus = viewModel.getTraktLastSyncStatus()
                    lastEnqueue = viewModel.getTraktLastEnqueueStatus()
                    delay(2000)
                }
            }

            SettingRow(stringResource(R.string.settings_trakt_connected), titleColor = AccentText)
            SettingRow(
                stringResource(R.string.settings_trakt_auto_push),
                onClick = {
                    autoPush = !autoPush
                    viewModel.setTraktAutoPush(autoPush)
                },
                checked = autoPush
            )
            SettingRow(stringResource(R.string.settings_trakt_sync_now), onClick = { TraktSyncWorker.enqueue(context) })
            InfoLine(stringResource(R.string.settings_trakt_pending, pendingCount))
            InfoLine(
                stringResource(
                    R.string.settings_trakt_last_sync_success,
                    if (lastSuccessAt > 0) SimpleDateFormat("dd MMM HH:mm", UiText.locale).format(Date(lastSuccessAt))
                    else stringResource(R.string.settings_trakt_never_synced)
                )
            )
            lastStatus?.takeIf { it.isNotBlank() }?.let { status ->
                val text = when (status) {
                    "OK" -> stringResource(R.string.settings_trakt_status_ok)
                    "NOT_CONNECTED" -> stringResource(R.string.settings_trakt_status_not_connected)
                    "AUTO_PUSH_OFF" -> stringResource(R.string.settings_trakt_status_auto_push_off)
                    "AUTH_EXPIRED" -> stringResource(R.string.settings_trakt_auth_expired)
                    "NO_PERMISSION" -> stringResource(R.string.settings_trakt_no_permission)
                    "RATE_LIMIT" -> stringResource(R.string.settings_trakt_status_rate_limit)
                    else -> status
                }
                InfoLine(stringResource(R.string.settings_trakt_last_status, text), if (status == "OK" || status == "AUTO_PUSH_OFF") TextMuted else ErrorText)
            }
            lastEnqueue?.takeIf { it.isNotBlank() }?.let { enqueue ->
                val text = when (enqueue) {
                    "QUEUED" -> stringResource(R.string.settings_trakt_enqueue_queued)
                    "SKIPPED_NOT_CONNECTED" -> stringResource(R.string.settings_trakt_enqueue_skipped_not_connected)
                    "SKIPPED_AUTO_PUSH_OFF" -> stringResource(R.string.settings_trakt_enqueue_skipped_auto_push_off)
                    "SKIPPED_ALREADY_PUSHED" -> stringResource(R.string.settings_trakt_enqueue_skipped_already_pushed)
                    else -> enqueue
                }
                InfoLine(stringResource(R.string.settings_trakt_last_action, text))
            }
            Spacer(Modifier.height(4.dp))
            SettingRow(
                stringResource(R.string.settings_trakt_import_btn),
                onClick = { if (importState !is ImportState.InProgress) viewModel.importFromTrakt() }
            )
            SettingRow(stringResource(R.string.settings_trakt_disconnect_btn), onClick = { viewModel.disconnectTrakt() }, titleColor = ErrorText)
        }
    }
    TraktDialogs(viewModel, importState)
}

@Composable
private fun TraktDialogs(viewModel: MediaViewModel, importState: ImportState) {
    val deviceCode by viewModel.traktDeviceCode.collectAsState()
    deviceCode?.let { device ->
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlDialog(
            onDismissRequest = { viewModel.cancelTraktAuth() },
            title = stringResource(R.string.settings_trakt_connection_title),
            buttons = { SecondaryButton(stringResource(R.string.general_cancel), { viewModel.cancelTraktAuth() }, Modifier.fillMaxWidth(), focusRequester = focus) }
        ) {
            DialogText(stringResource(R.string.settings_trakt_activation_desc))
            Text(
                device.user_code.uppercase(),
                style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = 4.sp),
                color = AccentText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp)
            )
            Text(stringResource(R.string.settings_trakt_waiting), style = MaterialTheme.typography.bodySmall, color = TextMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }

    when (importState) {
        is ImportState.InProgress -> WlDialog(
            onDismissRequest = { },
            title = stringResource(R.string.settings_trakt_importing_title),
            dismissable = false
        ) {
            DialogText(stringResource(R.string.settings_trakt_importing_desc, importState.done, importState.total))
            Spacer(Modifier.height(12.dp))
            ProgressLine(
                if (importState.total > 0) importState.done.toFloat() / importState.total else 0f,
                Modifier.fillMaxWidth().clip(Shapes.small).background(ProgressTrack)
            )
        }
        is ImportState.Completed -> {
            val result = importState.result
            val focus = remember { FocusRequester() }
            RequestTvFocus(focus)
            WlDialog(
                onDismissRequest = { viewModel.resetTraktImportState() },
                title = stringResource(if (result.errorMessage != null) R.string.settings_trakt_import_failed else R.string.settings_trakt_import_success),
                buttons = { PrimaryButton(stringResource(R.string.general_ok), { viewModel.resetTraktImportState() }, Modifier.fillMaxWidth(), focusRequester = focus) }
            ) {
                if (result.errorMessage != null) {
                    DialogText(result.errorMessage)
                } else {
                    DialogText(stringResource(R.string.settings_trakt_items_added, result.itemsAdded))
                    DialogText(stringResource(R.string.settings_trakt_episodes_added, result.episodesAdded))
                    DialogText(stringResource(R.string.settings_trakt_items_updated, result.itemsUpdated))
                    if (result.unmatched > 0) {
                        Text(stringResource(R.string.settings_trakt_unmatched, result.unmatched), style = MaterialTheme.typography.bodyMedium, color = ErrorText)
                    }
                }
            }
        }
        else -> {}
    }
}

private fun sendShareCode(context: Context, code: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.settings_share_list_msg, code))
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
private fun SharingGroup(viewModel: MediaViewModel, onNavigateToSharedList: (String) -> Unit) {
    var showShare by remember { mutableStateOf(false) }
    var showOpen by remember { mutableStateOf(false) }
    var showMine by remember { mutableStateOf(false) }

    Group(stringResource(R.string.settings_group_sharing)) {
        SettingRow(stringResource(R.string.settings_share_my_list), onClick = { showShare = true })
        SettingRow(stringResource(R.string.settings_open_with_code), onClick = { showOpen = true })
        SettingRow(stringResource(R.string.settings_share_my_shares), onClick = { showMine = true })
    }
    if (showShare) ShareDialog(viewModel) { showShare = false }
    if (showOpen) OpenCodeDialog(viewModel, onNavigateToSharedList) { showOpen = false }
    if (showMine) MySharesDialog(viewModel) { showMine = false }
}

@Composable
private fun ShareDialog(viewModel: MediaViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ShareFilter.ALL) }
    var loading by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onClose,
        title = stringResource(R.string.settings_share_my_list),
        buttons = {
            DialogButtons(
                confirmText = stringResource(if (loading) R.string.general_loading else R.string.settings_share_btn),
                confirmEnabled = !loading,
                onConfirm = {
                    loading = true
                    viewModel.shareList(title, filter) { result ->
                        loading = false
                        when (result) {
                            is ShareResult.Shared -> { onClose(); sendShareCode(context, result.code) }
                            is ShareResult.Failed -> Toast.makeText(context, context.getString(result.error.message), Toast.LENGTH_LONG).show()
                        }
                    }
                },
                dismissText = stringResource(R.string.general_cancel),
                onDismiss = onClose
            )
        }
    ) {
        DialogText(stringResource(R.string.settings_share_desc))
        Spacer(Modifier.height(14.dp))
        WlTextField(title, { title = it }, stringResource(R.string.settings_share_list_name), focusRequester = focus)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.settings_share_content), style = MaterialTheme.typography.titleSmall, color = TextMuted)
        listOf(
            R.string.settings_share_filter_all to ShareFilter.ALL,
            R.string.settings_share_filter_watchlist to ShareFilter.WATCHLIST,
            R.string.settings_share_filter_watched to ShareFilter.WATCHED,
            R.string.settings_share_filter_movies to ShareFilter.MOVIES,
            R.string.settings_share_filter_shows to ShareFilter.SHOWS
        ).forEach { (label, value) -> OptionRow(stringResource(label), filter == value, { filter = value }) }
    }
}

@Composable
private fun OpenCodeDialog(viewModel: MediaViewModel, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onClose,
        title = stringResource(R.string.settings_open_with_code),
        buttons = {
            DialogButtons(
                confirmText = stringResource(if (loading) R.string.general_loading else R.string.settings_open_btn),
                confirmEnabled = code.length == 8 && !loading,
                onConfirm = {
                    loading = true
                    viewModel.fetchSharedList(code) { result ->
                        loading = false
                        when (result) {
                            is OpenShareResult.Found -> { onClose(); onOpen(code) }
                            is OpenShareResult.NotFound -> Toast.makeText(context, context.getString(R.string.toast_invalid_share_code), Toast.LENGTH_SHORT).show()
                            is OpenShareResult.Failed -> Toast.makeText(context, context.getString(result.error.message), Toast.LENGTH_LONG).show()
                        }
                    }
                },
                dismissText = stringResource(R.string.general_cancel),
                onDismiss = onClose
            )
        }
    ) {
        WlTextField(code, { code = it.uppercase().replace(" ", "") }, stringResource(R.string.settings_open_code_label), focusRequester = focus)
    }
}

@Composable
private fun MySharesDialog(viewModel: MediaViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    var shares by remember { mutableStateOf<List<SharedListInfo>?>(null) }
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    LaunchedEffect(Unit) { viewModel.getMySharedLists { shares = it.orEmpty() } }
    WlDialog(
        onDismissRequest = onClose,
        title = stringResource(R.string.settings_share_my_shares),
        buttons = { SecondaryButton(stringResource(R.string.general_close), onClose, Modifier.fillMaxWidth(), focusRequester = focus) }
    ) {
        val list = shares
        when {
            list == null -> DialogText(stringResource(R.string.general_loading))
            list.isEmpty() -> DialogText(stringResource(R.string.settings_no_active_shares))
            else -> list.forEach { share ->
                Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(Shapes.chip).background(SelectedSurface).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(share.title.ifBlank { stringResource(R.string.settings_unnamed_list) }, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(stringResource(R.string.settings_share_code, share.code), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextAction(stringResource(R.string.settings_share_btn), { sendShareCode(context, share.code) })
                        TextAction(
                            stringResource(R.string.settings_stop_sharing),
                            { viewModel.removeSharedList(share.code) { viewModel.getMySharedLists { shares = it.orEmpty() } } },
                            color = ErrorText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationsGroup(viewModel: MediaViewModel) {
    val context = LocalContext.current
    val enabled by viewModel.notificationsEnabled.collectAsState()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.setNotificationsEnabled(granted)
        if (granted) {
            UpcomingScheduler.schedule(context)
            NotificationHelper.sendTestNotification(context)
        } else {
            UpcomingScheduler.cancel(context)
            Toast.makeText(context, context.getString(R.string.toast_notification_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }
    fun permissionMissing() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    Group(stringResource(R.string.settings_notifications_title)) {
        SettingRow(
            stringResource(R.string.settings_notifications_enable),
            onClick = {
                val turnOn = !enabled
                if (turnOn && permissionMissing()) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.setNotificationsEnabled(turnOn)
                    if (turnOn) UpcomingScheduler.schedule(context) else UpcomingScheduler.cancel(context)
                }
            },
            checked = enabled
        )
        SettingRow(stringResource(R.string.settings_test_notification), onClick = {
            when {
                !enabled -> Toast.makeText(context, context.getString(R.string.toast_notifications_disabled), Toast.LENGTH_SHORT).show()
                permissionMissing() -> permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> NotificationHelper.sendTestNotification(context)
            }
        })
        SettingRow(stringResource(R.string.settings_check_upcoming_now), onClick = {
            UpcomingScheduler.checkNow(context)
            Toast.makeText(context, context.getString(R.string.toast_check_started), Toast.LENGTH_SHORT).show()
        })
    }
}

@Composable
private fun LanguageGroup(viewModel: MediaViewModel) {
    var showSheet by remember { mutableStateOf(false) }
    val locales = AppCompatDelegate.getApplicationLocales()
    val current = if (locales.isEmpty) "system" else locales.get(0)?.language ?: "system"
    val options = listOf(
        "system" to stringResource(R.string.settings_lang_system),
        "tr" to stringResource(R.string.settings_lang_tr),
        "en" to stringResource(R.string.settings_lang_en)
    )

    Group(stringResource(R.string.settings_group_language)) {
        SettingRow(
            stringResource(R.string.settings_language),
            onClick = { showSheet = true },
            value = (options.firstOrNull { it.first == current } ?: options.first()).second
        )
    }
    if (showSheet) {
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)
        WlSheet({ showSheet = false }, stringResource(R.string.settings_language)) {
            options.forEach { (code, label) ->
                OptionRow(
                    label, code == current,
                    onClick = {
                        showSheet = false
                        AppCompatDelegate.setApplicationLocales(
                            if (code == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(code)
                        )
                        viewModel.onLanguageChanged()
                    },
                    focusRequester = if (code == current) focus else null
                )
            }
        }
    }
}

@Composable
private fun AppGroup(viewModel: MediaViewModel, onOpenTelegramWeb: () -> Unit) {
    val context = LocalContext.current
    val updateStatus by viewModel.updateStatus.collectAsState()

    Group(stringResource(R.string.settings_group_app)) {
        val version = stringResource(R.string.settings_current_version, BuildConfig.VERSION_NAME)
        when (val status = updateStatus) {
            is UpdateStatus.Idle -> SettingRow(stringResource(R.string.settings_check_update), { viewModel.checkForUpdates() }, version)
            is UpdateStatus.Checking -> SettingRow(stringResource(R.string.settings_checking), {}, version)
            is UpdateStatus.UpToDate -> SettingRow(
                stringResource(R.string.settings_recheck), { viewModel.checkForUpdates() },
                "$version\n${stringResource(R.string.settings_up_to_date)}"
            )
            is UpdateStatus.UpdateAvailable -> SettingRow(
                stringResource(R.string.settings_download_update),
                { UpdateHelper.downloadAndInstallApk(context, status.downloadUrl) },
                "$version\n${stringResource(R.string.settings_new_version_available, status.version)}",
                titleColor = AccentText
            )
            is UpdateStatus.Error -> SettingRow(
                stringResource(R.string.general_retry), { viewModel.checkForUpdates() },
                "$version\n${status.message}", descriptionColor = ErrorText
            )
        }
        SettingRow(stringResource(R.string.telegram_channel), onClick = {
            // Telegram yüklüyse orada, değilse uygulama içindeki sayfada açılır.
            val opened = listOf("org.telegram.messenger", "org.telegram.messenger.web").any { pkg ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_URL)).setPackage(pkg)) }.isSuccess
            }
            if (!opened) onOpenTelegramWeb()
        })
    }
}
