package com.kaan.watchlist.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import com.kaan.watchlist.ui.components.LocalUpdateRequired
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.SecondaryButton
import com.kaan.watchlist.ui.theme.OverlayButton
import com.kaan.watchlist.ui.theme.OverlayRound
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.VideoBackground
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.kaan.watchlist.R
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

@Composable
fun TrailerScreen(navController: NavController, trailerKey: String) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var errorText by remember { mutableStateOf<String?>(null) }

    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)

    val openInYouTube: () -> Unit = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$trailerKey"))) }
    }

    Box(modifier = Modifier.fillMaxSize().background(VideoBackground)) {
        // Zorunlu güncelleme ekranının arkasında video ve sesi sürmesin.
        if (!LocalUpdateRequired.current) AndroidView(
            factory = { ctx ->
                YouTubePlayerView(ctx).apply {
                    enableAutomaticInitialization = false
                    lifecycleOwner.lifecycle.addObserver(this)
                    val options = IFramePlayerOptions.Builder(ctx)
                        .controls(1)
                        .fullscreen(0)
                        .build()
                    initialize(object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            youTubePlayer.loadVideo(trailerKey, 0f)
                        }
                        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                            errorText = context.getString(R.string.trailer_not_found)
                        }
                    }, true, options)
                }
            },
            onRelease = { it.release() },
            modifier = Modifier.fillMaxSize().align(Alignment.Center)
        )

        errorText?.let {
            Text(
                text = it,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(32.dp)
            )
        }

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), { navController.popBackStack() }, background = OverlayRound, focusRequester = backFocus)
            SecondaryButton(stringResource(R.string.trailer_open_youtube), openInYouTube, icon = R.drawable.ic_wl_play, minHeight = 44.dp, background = OverlayButton)
        }
    }
}
