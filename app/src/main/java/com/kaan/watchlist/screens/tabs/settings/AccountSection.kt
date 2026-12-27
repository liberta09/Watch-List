package com.kaan.watchlist.screens.tabs.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.SuccessText
import com.kaan.watchlist.viewmodel.MediaViewModel

@Composable
internal fun AccountSection(viewModel: MediaViewModel, onLogout: () -> Unit) {
    val context = LocalContext.current
    val guestAddVisible by viewModel.guestAddVisible.collectAsState()
    val email = remember { AuthRepository.currentEmail.orEmpty() }
    var askGuestAdd by remember { mutableStateOf(false) }
    var askPassword by remember { mutableStateOf(false) }
    var askLogout by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val verified by viewModel.emailVerified.collectAsState()
    var verifying by remember { mutableStateOf(false) }
    // Uygulamaya her dönüşte NavGraph da yeniler; burada sayfanın açılışı içindir.
    LaunchedEffect(Unit) { viewModel.refreshAccount() }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    val deletion by viewModel.deletion.collectAsState()

    Column {
        val verificationSent = stringResource(R.string.verify_sent)
        SettingRow(
            stringResource(R.string.login_email),
            onClick = if (verified) null else {
                {
                    val wait = AuthRepository.verificationWaitSeconds()
                    if (wait > 0) {
                        viewModel.showMessage(context.resources.getQuantityString(R.plurals.verify_wait, wait, wait))
                    } else if (!verifying) {
                        verifying = true
                        AuthRepository.sendVerification(context) { error ->
                            verifying = false
                            viewModel.showMessage(error ?: verificationSent)
                        }
                    }
                }
            },
            description = email,
            status = stringResource(if (verified) R.string.verify_done else if (verifying) R.string.login_reset_sending else R.string.verify_missing),
            statusColor = if (verified) SuccessText else AccentText,
            icon = R.drawable.ic_wl_mail, chevron = false
        )
        SettingRow(
            stringResource(R.string.settings_change_password),
            onClick = { if (!sending) askPassword = true },
            description = stringResource(if (sending) R.string.login_reset_sending else R.string.settings_change_password_desc),
            icon = R.drawable.ic_wl_lock
        )
        if (guestAddVisible) {
            val count = remember(guestAddVisible) { viewModel.pendingGuestCount() }
            SettingRow(
                stringResource(R.string.settings_add_guest_list),
                onClick = { askGuestAdd = true },
                description = if (count > 0) pluralStringResource(R.plurals.settings_guest_waiting, count, count) else null,
                icon = R.drawable.ic_wl_download
            )
        }
        SettingRow(stringResource(R.string.settings_logout), onClick = { askLogout = true }, icon = R.drawable.ic_wl_logout, titleColor = DangerText, chevron = false)
        val unfinished = remember(deletion) { viewModel.isDeletionUnfinished() }
        SettingRow(
            stringResource(R.string.delete_account),
            onClick = { askDelete = true },
            description = if (unfinished) stringResource(R.string.delete_account_unfinished) else null,
            descriptionColor = DangerText,
            icon = R.drawable.ic_wl_trash, titleColor = DangerText, chevron = false, divider = false
        )
    }

    if (askPassword) {
        val sent = stringResource(R.string.settings_change_password_sent)
        ConfirmDialog(
            question = stringResource(R.string.settings_change_password_confirm, email),
            confirm = stringResource(R.string.settings_change_password_send),
            onDismiss = { askPassword = false }
        ) {
            askPassword = false
            sending = true
            AuthRepository.sendPasswordReset(
                email = email,
                context = context,
                onSuccess = { sending = false; viewModel.showMessage(sent) },
                onError = { sending = false; viewModel.showMessage(it) }
            )
        }
    }
    if (askLogout) {
        ConfirmDialog(
            question = stringResource(R.string.settings_logout_confirm),
            confirm = stringResource(R.string.settings_logout),
            onDismiss = { askLogout = false },
            dismiss = stringResource(R.string.settings_logout_stay)
        ) {
            askLogout = false
            onLogout()
        }
    }
    if (askDelete) {
        DeleteAccountDialog(viewModel, deletion) {
            askDelete = false
            viewModel.clearDeletionError()
        }
    }
    if (askGuestAdd) {
        val added = stringResource(R.string.msg_guest_list_added)
        val failed = stringResource(R.string.msg_guest_list_failed)
        ConfirmDialog(
            question = stringResource(R.string.guest_merge_question),
            confirm = stringResource(R.string.guest_merge_add),
            onDismiss = { askGuestAdd = false }
        ) {
            askGuestAdd = false
            viewModel.showMessage(if (viewModel.addGuestListToAccount()) added else failed)
        }
    }
}

@Composable
internal fun ConfirmDialog(
    question: String,
    confirm: String,
    onDismiss: () -> Unit,
    dismiss: String = stringResource(R.string.general_cancel),
    onConfirm: () -> Unit
) {
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = onDismiss,
        buttons = {
            DialogButtons(
                confirmText = confirm,
                onConfirm = onConfirm,
                dismissText = dismiss,
                onDismiss = onDismiss,
                confirmFocus = focus
            )
        }
    ) {
        DialogText(question)
    }
}
