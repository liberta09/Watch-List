package com.kaan.watchlist.screens.tabs.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.ProgressLine
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.ProgressTrack
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.util.TraktSyncWorker
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.ImportState
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay

internal class TraktStatus {
    var connected by mutableStateOf(false)
    var pending by mutableStateOf(0)
    var lastSuccessAt by mutableStateOf(0L)
    var lastStatus by mutableStateOf<String?>(null)
    var lastEnqueue by mutableStateOf<String?>(null)
    val expired: Boolean get() = connected && lastStatus == "AUTH_EXPIRED"
}

/** Bağlantı ve gönderim durumu; Ayarlar açıkken iki saniyede bir yenilenir. */
@Composable
internal fun rememberTraktStatus(viewModel: MediaViewModel): TraktStatus {
    val context = LocalContext.current
    val connected by viewModel.traktConnected.collectAsState()
    val status = remember { TraktStatus() }
    LaunchedEffect(Unit) { viewModel.checkTraktConnection() }
    LaunchedEffect(connected) {
        status.connected = connected
        while (connected) {
            status.pending = viewModel.getTraktPendingCount(context)
            status.lastSuccessAt = viewModel.getTraktLastSyncSuccessAt()
            status.lastStatus = viewModel.getTraktLastSyncStatus()
            status.lastEnqueue = viewModel.getTraktLastEnqueueStatus()
            delay(2000)
        }
    }
    return status
}

@Composable
internal fun TraktSection(viewModel: MediaViewModel, trakt: TraktStatus) {
    val importState by viewModel.traktImportState.collectAsState()
    Column {
        when {
            !viewModel.traktConfigured -> SettingRow(stringResource(R.string.settings_trakt_not_configured), titleColor = TextMuted, divider = false)
            !trakt.connected -> {
                Intro(stringResource(R.string.settings_trakt_intro))
                PrimaryButton(stringResource(R.string.settings_trakt_connect), { viewModel.startTraktAuth() }, Modifier.fillMaxWidth(), R.drawable.ic_wl_sync, minHeight = 52.dp)
                Spacer(Modifier.height(10.dp))
                SettingRow(
                    stringResource(R.string.settings_trakt_import_title),
                    description = stringResource(R.string.settings_trakt_import_later), titleColor = TextMuted, divider = false
                )
            }
            else -> Connected(viewModel, trakt, importState)
        }
    }
    TraktDialogs(viewModel, importState)
}

@Composable
private fun Intro(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp), color = TextSoft, modifier = Modifier.padding(top = 2.dp, bottom = 18.dp))
}

@Composable
private fun Connected(viewModel: MediaViewModel, trakt: TraktStatus, importState: ImportState) {
    val context = LocalContext.current
    var autoPush by remember { mutableStateOf(viewModel.isTraktAutoPushEnabled()) }

    if (trakt.expired) {
        Intro(stringResource(R.string.settings_trakt_expired_note))
        PrimaryButton(stringResource(R.string.settings_trakt_reconnect), { viewModel.startTraktAuth() }, Modifier.fillMaxWidth(), R.drawable.ic_wl_sync, minHeight = 52.dp)
        Spacer(Modifier.height(10.dp))
    }

    val status = trakt.lastStatus?.takeIf { it.isNotBlank() }
    val statusText = when (status) {
        null -> null
        "OK" -> stringResource(R.string.settings_trakt_status_ok)
        "NOT_CONNECTED" -> stringResource(R.string.settings_trakt_status_not_connected)
        "AUTO_PUSH_OFF" -> stringResource(R.string.settings_trakt_status_auto_push_off)
        "AUTH_EXPIRED" -> stringResource(R.string.settings_trakt_auth_expired)
        "NO_PERMISSION" -> stringResource(R.string.settings_trakt_no_permission)
        "RATE_LIMIT" -> stringResource(R.string.settings_trakt_status_rate_limit)
        else -> status
    }
    val enqueueText = trakt.lastEnqueue?.takeIf { it.isNotBlank() }?.let { enqueue ->
        when (enqueue) {
            "QUEUED" -> stringResource(R.string.settings_trakt_enqueue_queued)
            "SKIPPED_NOT_CONNECTED" -> stringResource(R.string.settings_trakt_enqueue_skipped_not_connected)
            "SKIPPED_AUTO_PUSH_OFF" -> stringResource(R.string.settings_trakt_enqueue_skipped_auto_push_off)
            "SKIPPED_ALREADY_PUSHED" -> stringResource(R.string.settings_trakt_enqueue_skipped_already_pushed)
            else -> enqueue
        }
    }
    val lastSuccess = if (trakt.lastSuccessAt > 0) SimpleDateFormat("dd MMM HH:mm", UiText.locale).format(Date(trakt.lastSuccessAt))
        else stringResource(R.string.settings_trakt_never_synced)

    SettingRow(
        stringResource(R.string.settings_trakt_connected),
        description = listOfNotNull(
            stringResource(R.string.settings_trakt_pending, trakt.pending),
            stringResource(R.string.settings_trakt_last_sync_success, lastSuccess),
            statusText?.let { stringResource(R.string.settings_trakt_last_status, it) },
            enqueueText?.let { stringResource(R.string.settings_trakt_last_action, it) }
        ).joinToString("\n"),
        icon = R.drawable.ic_wl_check,
        titleColor = AccentText,
        descriptionColor = if (status == null || status == "OK" || status == "AUTO_PUSH_OFF") TextSecondary else ErrorText
    )
    SettingRow(
        stringResource(R.string.settings_trakt_auto_push),
        onClick = {
            autoPush = !autoPush
            viewModel.setTraktAutoPush(autoPush)
        },
        description = stringResource(R.string.settings_trakt_auto_push_desc),
        checked = autoPush
    )
    SettingRow(stringResource(R.string.settings_trakt_sync_now), onClick = { TraktSyncWorker.enqueue(context) })
    SettingRow(
        stringResource(R.string.settings_trakt_import_title),
        onClick = { if (importState !is ImportState.InProgress) viewModel.importFromTrakt() },
        description = stringResource(R.string.settings_trakt_import_desc)
    )
    SettingRow(stringResource(R.string.settings_trakt_disconnect_btn), onClick = { viewModel.disconnectTrakt() }, titleColor = DangerText, chevron = false, divider = false)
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
