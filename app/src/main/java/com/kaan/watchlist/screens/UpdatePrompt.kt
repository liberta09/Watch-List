package com.kaan.watchlist.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.util.UpdateHelper
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Yeni sürüm penceresi; ana sayfada ve giriş ekranında gösterilir. "Daha sonra" denince o açılışta bir daha çıkmaz. */
@Composable
fun UpdatePrompt(viewModel: MediaViewModel, visible: Boolean) {
    val status by viewModel.updateStatus.collectAsState()
    var dismissed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val update = status as? UpdateStatus.UpdateAvailable ?: return
    if (dismissed || !visible || LocalUpdateRequired.current) return

    val focus = remember { FocusRequester() }
    RequestTvFocus(focus)
    WlDialog(
        onDismissRequest = { dismissed = true },
        title = stringResource(R.string.update_available),
        buttons = {
            DialogButtons(
                confirmText = stringResource(R.string.update_do_update),
                onConfirm = {
                    dismissed = true
                    UpdateHelper.downloadAndInstallApk(context, update.downloadUrl)
                },
                dismissText = stringResource(R.string.update_later),
                onDismiss = { dismissed = true },
                confirmFocus = focus
            )
        }
    ) {
        DialogText(stringResource(R.string.home_update_dialog_msg, BuildConfig.VERSION_NAME, update.version))
    }
}
