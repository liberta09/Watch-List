package com.kaan.watchlist.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kaan.watchlist.R
import com.kaan.watchlist.util.AlarmNotifier
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Alarm kurulu olsa da haber gelmemesinin nedeni ve düzeltme düğmesinin yazısı. */
enum class NotificationProblem(@StringRes val text: Int, @StringRes val action: Int) {
    OFF(R.string.alarm_warning_off, R.string.alarm_turn_on),
    BLOCKED(R.string.alarm_warning_blocked, R.string.alarm_allow)
}

class NotificationAccess internal constructor(
    val problem: NotificationProblem?,
    /** İzin eksikse ister; sonuçta kalan sorunu bildirir. Ana anahtar kapalıysa izin sormaz. */
    val askPermission: ((NotificationProblem?) -> Unit) -> Unit,
    /** Ana anahtarı açar, eksikse izni ister; izin artık sorulamıyorsa sistem ayarını açar. */
    val fix: () -> Unit
)

@Composable
fun rememberNotificationAccess(viewModel: MediaViewModel): NotificationAccess {
    val context = LocalContext.current
    val enabled by viewModel.notificationsEnabled.collectAsState()
    var allowed by remember { mutableStateOf(AlarmNotifier.canNotify(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = AlarmNotifier.canNotify(context)
        onPauseOrDispose { }
    }
    val waiting = remember { arrayOfNulls<() -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = AlarmNotifier.canNotify(context)
        waiting[0]?.invoke()
        waiting[0] = null
    }
    fun request(then: () -> Unit) {
        waiting[0] = then
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    return NotificationAccess(
        problem = if (!enabled) NotificationProblem.OFF else if (!allowed) NotificationProblem.BLOCKED else null,
        askPermission = { onResult ->
            val finish = { onResult(if (AlarmNotifier.canNotify(context)) null else NotificationProblem.BLOCKED) }
            when {
                !viewModel.notificationsEnabled.value -> onResult(NotificationProblem.OFF)
                canAsk && !AlarmNotifier.canNotify(context) -> request(finish)
                else -> finish()
            }
        },
        fix = {
            viewModel.setNotificationsEnabled(true)
            if (!AlarmNotifier.canNotify(context)) {
                if (canAsk) {
                    val activity = context.findActivity()
                    fun explains() = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                    val before = explains()
                    // İki yanıt da "sorulamaz" ise sistem pencereyi hiç göstermemiştir.
                    request { if (!AlarmNotifier.canNotify(context) && !before && !explains()) openNotificationSettings(context) }
                } else {
                    openNotificationSettings(context)
                }
            }
        }
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun openNotificationSettings(context: Context) {
    val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    val page = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        app
    }
    runCatching { context.startActivity(page) }.onFailure { runCatching { context.startActivity(app) } }
}
