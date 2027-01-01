package com.kaan.watchlist

import android.os.Bundle
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.navigation.SetupNavGraph
import com.kaan.watchlist.screens.RequiredUpdateScreen
import com.kaan.watchlist.ui.components.DialogButtons
import com.kaan.watchlist.ui.components.DialogText
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.WlDialog
import com.kaan.watchlist.ui.theme.WatchListTheme
import com.kaan.watchlist.util.PresenceManager
import com.kaan.watchlist.util.RemoteCommandListener
import com.kaan.watchlist.util.RequiredUpdate
import com.kaan.watchlist.util.UpdateHelper
import com.kaan.watchlist.viewmodel.MediaViewModelFactory
import kotlinx.coroutines.delay

import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.kaan.watchlist.util.AlarmNotifier
import com.kaan.watchlist.util.AlarmScheduler

class MainActivity : AppCompatActivity() {
    private val openMediaId = mutableStateOf<Int?>(null)
    private val openMediaType = mutableStateOf<MediaType?>(null)
    private val openPersonId = mutableStateOf<Int?>(null)
    private val invitedName = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) com.kaan.watchlist.domain.friends.Usernames.fromInvite(intent.dataString)?.let { invitedName.value = it }
        val id = intent?.getIntExtra("open_media_id", -1) ?: -1
        if (id != -1) {
            intent?.let { AlarmNotifier.dismiss(this, it) }
            val typeName = intent?.getStringExtra("open_media_type")
            openMediaType.value = MediaType.values().find { it.name == typeName }
            openMediaId.value = id
        }
        intent?.getIntExtra(AlarmNotifier.EXTRA_PERSON, -1)?.takeIf { it != -1 }?.let { openPersonId.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.kaan.watchlist.widget.WidgetUpdater.requestUpdate(this)
        handleIntent(intent)
        
        AlarmScheduler.ensure(this)
        try {
            val appContext = applicationContext
            // Veritabanı kuralları oturum istediği için servisleri oturum hazır olunca başlatıyoruz.
            AuthRepository.startBackgroundSession {
                try {
                    PresenceManager.initPresence(appContext)
                    RemoteCommandListener.startListening(appContext)
                } catch (e: Exception) {
                    Log.e("Firebase", "Failed to initialize Firebase services", e)
                }
            }
        } catch (e: Exception) {
            Log.e("Firebase", "Failed to start Firebase session", e)
        }
        
        // Tema hep koyu: durum ve gezinme çubuğu simgeleri açık renkli olmalı.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            WatchListTheme {
                val navController = rememberNavController()
                val downloadState by UpdateHelper.downloadState.collectAsState()
                val updateRequired by RequiredUpdate.required.collectAsState()

                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalUpdateRequired provides updateRequired) {
                        SetupNavGraph(
                            navController = navController,
                            initialMediaId = openMediaId.value,
                            initialMediaType = openMediaType.value,
                            onInitialMediaIdHandled = {
                                openMediaId.value = null
                                openMediaType.value = null
                                // Ekran yeniden kurulunca (dil değişimi) aynı yapım bir daha açılmasın.
                                intent?.removeExtra("open_media_id")
                            },
                            initialPersonId = openPersonId.value,
                            onInitialPersonIdHandled = {
                                openPersonId.value = null
                                intent?.removeExtra(AlarmNotifier.EXTRA_PERSON)
                            },
                            invitedName = invitedName.value,
                            onInviteHandled = {
                                invitedName.value = null
                                intent?.data = null
                            }
                        )
                    }
                    if (updateRequired) RequiredUpdateScreen(viewModel(factory = MediaViewModelFactory(this@MainActivity)))

                    when (val state = downloadState) {
                        is UpdateHelper.DownloadState.Downloading -> {
                            // Optionally show a small toast or overlay
                            if (!updateRequired) LaunchedEffect(Unit) {
                                Toast.makeText(this@MainActivity, getString(R.string.toast_update_downloading), Toast.LENGTH_SHORT).show()
                            }
                        }
                        is UpdateHelper.DownloadState.Completed -> {
                            Log.d("UpdateDebug", "Dialog gösterilmeye çalışılıyor")
                            val install = {
                                UpdateHelper.resetDownloadState()
                                UpdateHelper.promptInstall(this@MainActivity, state.apkFile)
                            }
                            if (!updateRequired) WlDialog(
                                onDismissRequest = { },
                                title = getString(R.string.update_download_completed),
                                dismissable = false,
                                buttons = { DialogButtons(getString(R.string.update_install), onConfirm = install) }
                            ) {
                                DialogText(getString(R.string.update_ready_to_install))
                            }

                            // Automatically trigger the prompt after showing the dialog
                            LaunchedEffect(state) {
                                delay(1000)
                                UpdateHelper.resetDownloadState()
                                UpdateHelper.promptInstall(this@MainActivity, state.apkFile)
                            }
                        }
                        is UpdateHelper.DownloadState.Error -> {
                            // Zorunlu ekranda hata, düğmenin üstünde yeni denemeye kadar durur.
                            if (!updateRequired) LaunchedEffect(state) {
                                Toast.makeText(this@MainActivity, state.message, Toast.LENGTH_LONG).show()
                                UpdateHelper.resetDownloadState()
                            }
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        RequiredUpdate.check()
    }

    override fun onResume() {
        super.onResume()
        UpdateHelper.isAppInForeground = true
        UpdateHelper.checkAndPromptPendingInstall(this)
        
        try {
            PresenceManager.initPresence(this)
        } catch (e: Exception) {
            // Ignore
        }
    }

    override fun onPause() {
        super.onPause()
        UpdateHelper.isAppInForeground = false
        
        try {
            PresenceManager.setOffline(this)
        } catch (e: Exception) {
            // Ignore
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_MOUSE != 0) {
            if (event.action == MotionEvent.ACTION_BUTTON_PRESS && 
                event.buttonState == MotionEvent.BUTTON_PRIMARY) {
                
                val downTime = event.eventTime
                val eventTime = event.eventTime
                val x = event.x
                val y = event.y

                val downEvent = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_DOWN, x, y, 0)
                dispatchTouchEvent(downEvent)
                downEvent.recycle()

                val upEvent = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_UP, x, y, 0)
                dispatchTouchEvent(upEvent)
                upEvent.recycle()

                return true
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }
}
