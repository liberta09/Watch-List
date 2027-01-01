package com.kaan.watchlist.screens.tabs.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.data.repository.BackupError
import com.kaan.watchlist.data.repository.BackupRules
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.SuccessText
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.util.BackupFiles
import com.kaan.watchlist.viewmodel.MediaViewModel
import com.kaan.watchlist.viewmodel.RestorePreview
import java.util.Date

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

    val pickerAvailable = remember { BackupFiles.isPickerAvailable(context) }
    var backupResult by remember { mutableStateOf<String?>(null) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFiles.MIME)) { uri ->
        if (uri != null) viewModel.writeBackup(uri) { saved ->
            val text = context.getString(if (saved) R.string.backup_saved else R.string.backup_save_failed)
            // Silme penceresi açıkken alttaki bilgi çubuğu görünmez, sonuç pencerede yazar.
            if (askDelete) backupResult = text else viewModel.showMessage(text)
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readBackup(uri) { viewModel.showMessage(context.getString(it.text)) }
    }
    val noPicker = stringResource(R.string.backup_no_picker)
    val nothingToSave = stringResource(R.string.backup_nothing)
    val createBackup: () -> Unit = {
        fun say(text: String) = if (askDelete) backupResult = text else viewModel.showMessage(text)
        if (!viewModel.hasBackupContent) say(nothingToSave)
        else runCatching { saveBackup.launch(BackupRules.fileName(Date())) }.onFailure { say(noPicker) }
    }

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
        val unfinished = remember(deletion) { viewModel.isDeletionUnfinished() }
        if (pickerAvailable) {
            SettingRow(stringResource(R.string.backup_create), onClick = createBackup, description = stringResource(R.string.backup_create_desc), icon = R.drawable.ic_wl_document)
            if (!unfinished) {
                SettingRow(
                    stringResource(R.string.backup_restore),
                    onClick = { runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure { viewModel.showMessage(noPicker) } },
                    description = stringResource(R.string.backup_restore_desc),
                    icon = R.drawable.ic_wl_refresh
                )
            }
        }
        SettingRow(stringResource(R.string.settings_logout), onClick = { askLogout = true }, icon = R.drawable.ic_wl_logout, titleColor = DangerText, chevron = false)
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
        DeleteAccountDialog(viewModel, deletion, onBackup = createBackup.takeIf { pickerAvailable }, backupResult = backupResult) {
            askDelete = false
            backupResult = null
            viewModel.clearDeletionError()
        }
    }
    val preview by viewModel.restore.collectAsState()
    preview?.let { RestoreDialog(viewModel, it) }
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

private val BackupError.text: Int
    get() = when (this) {
        BackupError.EMPTY -> R.string.backup_err_empty
        BackupError.TOO_LARGE -> R.string.backup_err_large
        BackupError.CORRUPT -> R.string.backup_err_corrupt
        BackupError.FOREIGN -> R.string.backup_err_foreign
        BackupError.NEWER -> R.string.backup_err_newer
        BackupError.UNREADABLE -> R.string.backup_err_unreadable
    }

/** Yedekte ne olduğu ve neyin ekleneceği; onaydan önce listeye dokunulmaz. */
@Composable
private fun RestoreDialog(viewModel: MediaViewModel, preview: RestorePreview) {
    val summary = preview.summary
    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    val done = stringResource(R.string.backup_restored)
    WlDialog(
        onDismissRequest = viewModel::dismissRestore,
        title = stringResource(R.string.backup_restore),
        buttons = {
            if (summary.changesNothing) {
                PrimaryButton(stringResource(R.string.general_ok), viewModel::dismissRestore, Modifier.fillMaxWidth(), focusRequester = focus)
            } else {
                DialogButtons(
                    confirmText = stringResource(R.string.guest_merge_add),
                    onConfirm = {
                        viewModel.confirmRestore()
                        viewModel.showMessage(done)
                    },
                    dismissText = stringResource(R.string.general_cancel),
                    onDismiss = viewModel::dismissRestore,
                    confirmFocus = focus
                )
            }
        }
    ) {
        val contents = listOfNotNull(
            pluralStringResource(R.plurals.backup_titles, summary.titles, summary.titles),
            pluralStringResource(R.plurals.backup_favorites, summary.favorites, summary.favorites),
            pluralStringResource(R.plurals.backup_notes, summary.notes, summary.notes),
            if (summary.alarms > 0) pluralStringResource(R.plurals.alarm_count, summary.alarms, summary.alarms) else null,
            if (summary.goals > 0) pluralStringResource(R.plurals.backup_goals, summary.goals, summary.goals) else null,
            if (summary.people > 0) pluralStringResource(R.plurals.backup_people, summary.people, summary.people) else null,
            if (summary.lists > 0) pluralStringResource(R.plurals.backup_lists, summary.lists, summary.lists) else null
        ).joinToString(", ")
        Text(contents, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        DialogText(
            when {
                summary.changesNothing -> stringResource(R.string.backup_all_known)
                summary.missing > 0 -> pluralStringResource(R.plurals.backup_missing, summary.missing, summary.missing) + " " + stringResource(R.string.backup_keep)
                else -> stringResource(R.string.backup_keep)
            }
        )
        if (preview.skipped > 0) {
            Spacer(Modifier.height(8.dp))
            DialogText(pluralStringResource(R.plurals.backup_skipped, preview.skipped, preview.skipped))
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
