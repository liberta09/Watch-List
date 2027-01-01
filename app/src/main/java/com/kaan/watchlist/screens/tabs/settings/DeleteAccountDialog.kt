package com.kaan.watchlist.screens.tabs.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.DeletionResult
import com.kaan.watchlist.data.repository.PasswordResult
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.theme.DangerText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.viewmodel.DeletionState
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Hesap silme penceresi. Silme sürerken kapanmaz; bitince giriş ekranına geçildiği için kendiliğinden gider. */
@Composable
internal fun DeleteAccountDialog(viewModel: MediaViewModel, state: DeletionState, onBackup: (() -> Unit)?, backupResult: String?, onDismiss: () -> Unit) {
    // Şifre bilerek kaydedilmez: ekran yeniden kurulursa baştan yazılır.
    var password by remember { mutableStateOf("") }
    val running = state is DeletionState.Running
    val passwordFocus = remember { FocusRequester() }
    RequestTvFocus(passwordFocus)
    val delete = { if (password.isNotEmpty() && !running) viewModel.deleteAccount(password) }

    WlDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = stringResource(R.string.delete_account_title),
        dismissable = !running,
        buttons = {
            DialogButtons(
                confirmText = stringResource(if (running) R.string.delete_account_running else R.string.delete_account),
                onConfirm = delete,
                dismissText = stringResource(R.string.general_cancel),
                onDismiss = { if (!running) onDismiss() },
                confirmEnabled = password.isNotEmpty() && !running
            )
        }
    ) {
        DialogText(stringResource(R.string.delete_account_what))
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.delete_account_irreversible), style = MaterialTheme.typography.titleMedium, color = DangerText)
        if (onBackup != null) {
            Spacer(Modifier.height(14.dp))
            SecondaryButton(stringResource(R.string.backup_create), { if (!running) onBackup() }, Modifier.fillMaxWidth(), icon = R.drawable.ic_wl_document)
            if (backupResult != null) {
                Spacer(Modifier.height(8.dp))
                DialogText(backupResult)
            }
        }
        Spacer(Modifier.height(16.dp))
        WlTextField(
            value = password,
            onValueChange = { if (!running) { password = it; viewModel.clearDeletionError() } },
            label = stringResource(R.string.delete_account_password),
            password = true,
            imeAction = ImeAction.Done,
            focusRequester = passwordFocus
        )
        if (state is DeletionState.Failed) {
            Spacer(Modifier.height(12.dp))
            Text(
                deletionMessage(state.result), style = MaterialTheme.typography.labelMedium, color = ErrorText,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/** Neyin silinip neyin silinmediği. */
@Composable
private fun deletionMessage(result: DeletionResult): String = when (result) {
    is DeletionResult.Deleted -> ""
    is DeletionResult.NotStarted -> stringResource(
        when (result.reason) {
            PasswordResult.WRONG -> R.string.delete_err_password
            PasswordResult.TOO_MANY -> R.string.delete_err_too_many
            PasswordResult.NETWORK -> R.string.delete_err_network
            else -> R.string.delete_err_unknown
        }
    )
    is DeletionResult.Unreachable -> stringResource(if (result.resumed) R.string.delete_err_network_resumed else R.string.delete_err_network)
    is DeletionResult.SharesLeft -> stringResource(R.string.delete_err_shares, result.deleted, result.left)
    is DeletionResult.FriendsUnknown -> stringResource(R.string.delete_err_friends_unknown)
    is DeletionResult.ListKept -> stringResource(R.string.delete_err_list_kept)
    is DeletionResult.ListUnknown -> stringResource(R.string.delete_err_list_unknown)
    is DeletionResult.AccountLeft -> stringResource(R.string.delete_err_account_left)
}
