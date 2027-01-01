package com.kaan.watchlist.screens

import android.graphics.Color
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.util.UpdateConfig
import com.kaan.watchlist.util.UpdateHelper
import com.kaan.watchlist.util.UpdateHelper.DownloadState
import com.kaan.watchlist.viewmodel.MediaViewModel

/**
 * Bu sürüm artık kullanılamıyorsa her şeyin üstünde durur. Kendi penceresinde olduğu için dokunma, kumanda ve ekran
 * okuyucu arkaya geçmez; uygulamanın öteki pencereleri bu sırada çizilmez (LocalUpdateRequired).
 */
@Composable
fun RequiredUpdateScreen(viewModel: MediaViewModel) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val status by viewModel.updateStatus.collectAsState()
    val download by UpdateHelper.downloadState.collectAsState()
    val update = status as? UpdateStatus.UpdateAvailable

    // Yeni sürüm, uygulama açıldıktan sonra yayınlanmış olabilir.
    LaunchedEffect(Unit) {
        if (update == null && status !is UpdateStatus.Checking) viewModel.checkForUpdates()
    }

    Dialog(
        onDismissRequest = { activity?.moveTaskToBack(true) },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                // Afişler durum çubuğunun altından da görünsün.
                addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) attributes = attributes.apply { fitInsetsTypes = 0 }
                @Suppress("DEPRECATION")
                statusBarColor = Color.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    attributes = attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
                }
            }
        }

        val size = rememberWindowSize()
        val large = size.isWide && !size.isShort
        val busy = download is DownloadState.Downloading || download is DownloadState.Completed
        val focus = remember { FocusRequester() }
        RequestTvFocus(focus)

        AuthLayout(viewModel) {
            Image(painterResource(R.drawable.wl_logo), contentDescription = null, modifier = Modifier.size(if (size.isPhone || size.isShort) 84.dp else 96.dp))
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.update_required_title), color = TextPrimary, modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmall.let { if (large) it.copy(fontSize = 52.sp, lineHeight = 57.sp) else it }
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.update_required_text), color = TextSoft,
                style = MaterialTheme.typography.bodyLarge.let { if (large) it.copy(fontSize = 18.sp, lineHeight = 26.sp) else it }
            )
            Spacer(Modifier.height(28.dp))
            (download as? DownloadState.Error)?.let {
                Text(it.message, color = ErrorText, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
            PrimaryButton(
                text = stringResource(if (busy) R.string.update_required_downloading else R.string.update_required_button),
                onClick = { UpdateHelper.downloadAndInstallApk(context, update?.downloadUrl ?: UpdateConfig.LATEST_APK_URL) },
                enabled = !busy,
                minHeight = 56.dp,
                focusRequester = focus,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Text(
                if (update == null) stringResource(R.string.update_required_current, BuildConfig.VERSION_NAME)
                else stringResource(R.string.update_required_versions, BuildConfig.VERSION_NAME, update.version.removePrefix("v").removePrefix("V")),
                color = TextMuted, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp)
            )
        }
    }
}
