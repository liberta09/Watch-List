package com.kaan.watchlist.screens.tabs.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.LocaleListCompat
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.UpdateStatus
import com.kaan.watchlist.navigation.InfoPage
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.PanelDivider
import com.kaan.watchlist.ui.theme.SuccessText
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.util.NotificationHelper
import com.kaan.watchlist.util.UpcomingScheduler
import com.kaan.watchlist.util.UpdateHelper
import com.kaan.watchlist.viewmodel.MediaViewModel
import kotlinx.coroutines.launch

private const val TELEGRAM_URL = "https://t.me/+o-RFlV4U3UY5NGU8"

@Composable
internal fun NotificationsSection(viewModel: MediaViewModel) {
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

    Column {
        SettingRow(
            stringResource(R.string.settings_notifications_new),
            onClick = {
                val turnOn = !enabled
                if (turnOn && permissionMissing()) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.setNotificationsEnabled(turnOn)
                    if (turnOn) UpcomingScheduler.schedule(context) else UpcomingScheduler.cancel(context)
                }
            },
            description = stringResource(R.string.settings_notifications_new_desc),
            checked = enabled
        )
        SettingRow(
            stringResource(R.string.settings_check_upcoming_now),
            onClick = {
                UpcomingScheduler.checkNow(context)
                Toast.makeText(context, context.getString(R.string.toast_check_started), Toast.LENGTH_SHORT).show()
            },
            description = stringResource(R.string.settings_check_upcoming_desc)
        )
        SettingRow(
            stringResource(R.string.settings_test_notification),
            onClick = {
                when {
                    !enabled -> Toast.makeText(context, context.getString(R.string.toast_notifications_disabled), Toast.LENGTH_SHORT).show()
                    permissionMissing() -> permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> NotificationHelper.sendTestNotification(context)
                }
            },
            divider = false
        )
    }
}

@Composable
internal fun LanguageSection(viewModel: MediaViewModel) {
    val locales = AppCompatDelegate.getApplicationLocales()
    val current = (if (locales.isEmpty) null else locales.get(0)?.language)?.takeIf { it == "tr" || it == "en" } ?: "system"
    val options = listOf(
        Triple("system", R.string.settings_lang_system_title, R.string.settings_lang_system_desc),
        Triple("tr", R.string.settings_lang_tr, R.string.settings_lang_tr_desc),
        Triple("en", R.string.settings_lang_en, R.string.settings_lang_en_desc)
    )
    Column {
        options.forEachIndexed { index, (code, title, description) ->
            SettingRow(
                stringResource(title),
                onClick = {
                    if (code != current) {
                        AppCompatDelegate.setApplicationLocales(
                            if (code == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(code)
                        )
                        viewModel.onLanguageChanged()
                    }
                },
                description = stringResource(description),
                picked = code == current,
                divider = index != options.lastIndex
            )
        }
    }
}

@Composable
internal fun AppSection(viewModel: MediaViewModel, onOpenTelegramWeb: () -> Unit, onOpenInfo: (InfoPage) -> Unit) {
    val context = LocalContext.current
    val updateStatus by viewModel.updateStatus.collectAsState()
    val icon = remember { context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap() }

    Column {
        Row(Modifier.padding(top = 4.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(icon, contentDescription = null, modifier = Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), color = TextPrimary)
                val (text, color) = when (val status = updateStatus) {
                    is UpdateStatus.Idle -> null to TextSecondary
                    is UpdateStatus.Checking -> stringResource(R.string.settings_checking) to TextSecondary
                    is UpdateStatus.UpToDate -> stringResource(R.string.settings_latest_version) to SuccessText
                    is UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_new_version_available, status.version) to AccentText
                    is UpdateStatus.Error -> status.message to ErrorText
                }
                if (text != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp), color = color)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(PanelDivider))
        val status = updateStatus
        if (status is UpdateStatus.UpdateAvailable) {
            SettingRow(
                stringResource(R.string.settings_download_update),
                onClick = { UpdateHelper.downloadAndInstallApk(context, status.downloadUrl) },
                icon = R.drawable.ic_wl_download, titleColor = AccentText
            )
        }
        SettingRow(
            stringResource(if (status is UpdateStatus.Error) R.string.general_retry else R.string.settings_check_update),
            onClick = { if (status !is UpdateStatus.Checking) viewModel.checkForUpdates() },
            icon = R.drawable.ic_wl_sync
        )
        SettingRow(
            stringResource(R.string.telegram_channel),
            onClick = {
                // Telegram yüklüyse orada, değilse uygulama içindeki sayfada açılır.
                val opened = listOf("org.telegram.messenger", "org.telegram.messenger.web").any { pkg ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_URL)).setPackage(pkg)) }.isSuccess
                }
                if (!opened) onOpenTelegramWeb()
            },
            description = stringResource(R.string.settings_telegram_desc),
            icon = R.drawable.ic_wl_telegram
        )
        SettingRow(stringResource(R.string.privacy_title), onClick = { onOpenInfo(InfoPage.PRIVACY) }, icon = R.drawable.ic_wl_shield)
        SettingRow(stringResource(R.string.sources_title), onClick = { onOpenInfo(InfoPage.SOURCES) }, icon = R.drawable.ic_wl_document, divider = false)
    }
}
