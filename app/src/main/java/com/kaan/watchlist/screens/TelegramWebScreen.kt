package com.kaan.watchlist.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.components.MessagePane
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.ScreenHeader
import com.kaan.watchlist.ui.theme.AppBackground

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TelegramWebScreen(navController: NavController) {
    val telegramUrl = "https://t.me/+o-RFlV4U3UY5NGU8"
    var isLoading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)

    Column(Modifier.fillMaxSize().background(AppBackground).statusBarsPadding().navigationBarsPadding()) {
        ScreenHeader(
            title = stringResource(R.string.telegram_channel),
            onBack = { navController.popBackStack() },
            backDescription = stringResource(R.string.general_back),
            focusRequester = backFocus
        )
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webView = this
                        setBackgroundColor(AppBackground.toArgb())
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val url = request?.url?.toString() ?: return false
                                // tg:// gibi özel adresler engellenir, sayfa WebView'de kalır.
                                return !url.startsWith("http://") && !url.startsWith("https://")
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                isLoading = true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                                isLoading = false
                                failed = true
                            }
                        }
                        loadUrl(telegramUrl)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (failed) {
                MessagePane(
                    text = stringResource(R.string.toast_page_load_error),
                    modifier = Modifier.background(AppBackground),
                    actionText = stringResource(R.string.general_retry),
                    onAction = {
                        failed = false
                        webView?.loadUrl(telegramUrl)
                    }
                )
            } else if (isLoading) {
                MessagePane(stringResource(R.string.general_loading), Modifier.background(AppBackground))
            }
        }
    }
}
