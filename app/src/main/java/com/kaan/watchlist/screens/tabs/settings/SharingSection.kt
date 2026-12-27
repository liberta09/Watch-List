package com.kaan.watchlist.screens.tabs.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.OpenShareResult
import com.kaan.watchlist.domain.model.ShareFilter
import com.kaan.watchlist.domain.model.ShareResult
import com.kaan.watchlist.domain.model.SharedListInfo
import com.kaan.watchlist.ui.components.Artwork
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.OptionRow
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlSheet
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.ButtonDark
import com.kaan.watchlist.ui.theme.ChipBorder
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.PanelDivider
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.util.UiText
import com.kaan.watchlist.viewmodel.MediaViewModel
import java.text.SimpleDateFormat
import java.util.Date

/** Paylaşımlarım; [list] null ise henüz inmedi veya [failed]. */
internal class SharesState(private val viewModel: MediaViewModel) {
    var list by mutableStateOf<List<SharedListInfo>?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    fun reload() {
        failed = false
        viewModel.getMySharedLists { result ->
            failed = result == null
            if (result != null) list = result
        }
    }
}

@Composable
internal fun rememberSharesState(viewModel: MediaViewModel): SharesState {
    val state = remember { SharesState(viewModel) }
    LaunchedEffect(Unit) { state.reload() }
    return state
}

@Composable
internal fun SharingSection(viewModel: MediaViewModel, shares: SharesState, onNavigateToSharedList: (String) -> Unit) {
    var showShare by rememberSaveable { mutableStateOf(false) }
    var showOpen by rememberSaveable { mutableStateOf(false) }
    var options by remember { mutableStateOf<SharedListInfo?>(null) }

    Column {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(stringResource(R.string.settings_share_my_list), { showShare = true }, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_upload, minHeight = 52.dp)
            SecondaryButton(stringResource(R.string.settings_open_code_short), { showOpen = true }, Modifier.weight(1f).fillMaxHeight(), R.drawable.ic_wl_code, minHeight = 52.dp, background = ButtonDark)
        }
        Spacer(Modifier.height(12.dp))
        val list = shares.list
        when {
            shares.failed && list == null -> {
                DialogText(stringResource(R.string.settings_share_load_failed))
                TextAction(stringResource(R.string.general_retry), shares::reload)
            }
            list == null -> DialogText(stringResource(R.string.general_loading))
            list.isEmpty() -> DialogText(stringResource(R.string.settings_share_empty_hint))
            else -> list.forEach { share -> ShareRow(viewModel, share) { options = share } }
        }
    }

    if (showShare) ShareDialog(viewModel, onShared = shares::reload) { showShare = false }
    if (showOpen) OpenCodeDialog(viewModel, onNavigateToSharedList) { showOpen = false }
    options?.let { share -> ShareOptions(viewModel, share, shares::reload) { options = null } }
}

@Composable
private fun shareTitle(share: SharedListInfo): String = share.title.ifBlank { stringResource(R.string.settings_unnamed_list) }

@Composable
private fun ShareRow(viewModel: MediaViewModel, share: SharedListInfo, onOptions: () -> Unit) {
    val context = LocalContext.current
    val title = shareTitle(share)
    val date = SimpleDateFormat("d MMMM", UiText.locale).format(Date(if (share.createdAt > 0) share.createdAt else share.updatedAt))
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(share.posterPath?.let { "https://image.tmdb.org/t/p/w154$it" }.orEmpty(), title, Modifier.width(42.dp).height(58.dp), Shapes.small, showTitle = false)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(pluralStringResource(R.plurals.settings_share_info, share.itemCount, share.itemCount, date), style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2)
        }
        Spacer(Modifier.width(8.dp))
        val copyLabel = stringResource(R.string.settings_share_copy_code, title)
        Box(
            Modifier.minimumInteractiveComponentSize()
                .tvFocusable(shape = Shapes.chip, onClick = { copyCode(context, viewModel, share.code) })
                .semantics { role = Role.Button; contentDescription = copyLabel }
                .border(1.dp, ChipBorder, Shapes.chip)
                .heightIn(min = 44.dp)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(share.code, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = TextPrimary, maxLines = 1)
        }
        RoundIconButton(R.drawable.ic_wl_more, stringResource(R.string.settings_share_more, title), onOptions, tint = TextMuted)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(PanelDivider))
}

@Composable
private fun ShareOptions(viewModel: MediaViewModel, share: SharedListInfo, onChanged: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val failed = stringResource(R.string.settings_share_stop_failed)
    WlSheet(onClose, shareTitle(share)) {
        SettingRow(stringResource(R.string.settings_share_copy), onClick = { onClose(); copyCode(context, viewModel, share.code) }, description = share.code, chevron = false)
        SettingRow(stringResource(R.string.settings_share_send), onClick = { onClose(); sendShareCode(context, share.code) }, chevron = false)
        SettingRow(
            stringResource(R.string.settings_stop_sharing),
            onClick = {
                onClose()
                viewModel.removeSharedList(share.code) { ok -> if (ok) onChanged() else viewModel.showMessage(failed) }
            },
            titleColor = DangerText, chevron = false, divider = false
        )
    }
}

private fun copyCode(context: Context, viewModel: MediaViewModel, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), code))
    // Android 13 ve sonrası kopyalamayı kendisi bildirir.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) viewModel.showMessage(context.getString(R.string.settings_share_copied))
}

private fun sendShareCode(context: Context, code: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.settings_share_list_msg, code))
        type = "text/plain"
    }
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
private fun ShareDialog(viewModel: MediaViewModel, onShared: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ShareFilter.ALL) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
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
                    error = null
                    viewModel.shareList(title, filter) { result ->
                        loading = false
                        when (result) {
                            is ShareResult.Shared -> { onClose(); onShared(); sendShareCode(context, result.code) }
                            is ShareResult.Failed -> error = result.error.message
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
        ShareErrorText(error)
    }
}

@Composable
private fun OpenCodeDialog(viewModel: MediaViewModel, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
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
                    error = null
                    viewModel.fetchSharedList(code) { result ->
                        loading = false
                        when (result) {
                            is OpenShareResult.Found -> { onClose(); onOpen(code) }
                            is OpenShareResult.NotFound -> error = R.string.toast_invalid_share_code
                            is OpenShareResult.Failed -> error = result.error.message
                        }
                    }
                },
                dismissText = stringResource(R.string.general_cancel),
                onDismiss = onClose
            )
        }
    ) {
        WlTextField(code, { code = it.uppercase().replace(" ", "") }, stringResource(R.string.settings_open_code_label), focusRequester = focus)
        ShareErrorText(error)
    }
}

/** Pencere açık kaldığı için hata da pencerenin içinde durur. */
@Composable
private fun ShareErrorText(message: Int?) {
    if (message != null) Text(
        stringResource(message), color = ErrorText, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}
