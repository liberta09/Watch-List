package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.navigation.InfoPage
import com.kaan.watchlist.screens.tabs.settings.SettingRow
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.RoundIconButton
import com.kaan.watchlist.ui.components.StatusBarShade
import com.kaan.watchlist.ui.components.rememberWindowSize
import com.kaan.watchlist.ui.components.scrollWithDpad
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.TextSoft
import com.kaan.watchlist.util.UiText

/** Gizlilik politikası ile kaynaklar ve lisanslar. Bütün yazılar uygulamanın içindedir, internet gerekmez. */
@Composable
fun InfoScreen(navController: NavController, page: InfoPage) {
    val window = rememberWindowSize()
    val scroll = rememberScrollState()
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(backFocus)

    Box(Modifier.fillMaxSize().background(AppBackground).scrollWithDpad(scroll)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).statusBarsPadding().navigationBarsPadding()
                .padding(start = window.side, end = window.side, top = 8.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), { navController.popBackStack() }, Modifier.offset(x = (-12).dp), focusRequester = backFocus)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(if (page == InfoPage.PRIVACY) R.string.privacy_title else R.string.sources_title),
                    style = MaterialTheme.typography.headlineLarge, color = TextPrimary, modifier = Modifier.semantics { heading() }
                )
                if (page == InfoPage.PRIVACY) PrivacyText() else Sources()
            }
        }
        StatusBarShade(scroll.value > 0)
    }
}

/** Metin satır satır tutulur: "# " başlık, "- " madde, diğerleri paragraf. panel/gizlilik.html ile aynıdır. */
@Composable
private fun PrivacyText() {
    SelectionContainer {
        Column {
            stringArrayResource(R.array.privacy_text).forEach { line ->
                when {
                    line.startsWith("# ") -> Heading(line.drop(2))
                    line.startsWith("- ") -> Body(line.drop(2), Modifier.padding(start = 14.dp))
                    else -> Body(line)
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Spacer(Modifier.height(24.dp))
    Text(text, style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) {
    Spacer(Modifier.height(8.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSoft, modifier = modifier)
}

private const val APACHE = "Apache License 2.0"

/** Release paketine giren kütüphaneler. */
private val libraries = listOf(
    "AndroidX (Activity, AppCompat, Compose, Core, Glance, Lifecycle, Navigation, Work)" to APACHE,
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to APACHE,
    "Firebase Android SDK (Authentication, Realtime Database)" to APACHE,
    "Retrofit, OkHttp, Okio" to APACHE,
    "Gson" to APACHE,
    "Coil" to APACHE,
    "Accompanist Drawable Painter" to APACHE,
    "Guava ListenableFuture, Error Prone Annotations, JSpecify, javax.inject" to APACHE,
    "Android YouTube Player, Pierfrancesco Soffritti" to "MIT License",
    "Protocol Buffers" to "BSD 3-Clause License",
    "Google Play services, Play Integrity, reCAPTCHA" to "Android Software Development Kit License"
)

private val licenseTexts = listOf(
    APACHE to "apache-2.0.txt",
    "MIT License, Android YouTube Player" to "youtube-player_MIT.txt",
    "BSD 3-Clause License, Protocol Buffers" to "protobuf_BSD.txt",
    "SIL Open Font License 1.1, Figtree" to "figtree_OFL.txt"
)

@Composable
private fun Sources() {
    Heading(stringResource(R.string.sources_data))
    Body(stringResource(R.string.sources_tmdb_original))
    if (UiText.locale.language != "en") Body(stringResource(R.string.sources_tmdb))
    Body(stringResource(R.string.sources_justwatch))

    Heading(stringResource(R.string.sources_font))
    Body("Figtree, " + stringResource(R.string.sources_font_license))

    Heading(stringResource(R.string.sources_libraries))
    libraries.forEachIndexed { index, (name, license) -> SettingRow(name, description = license, divider = index != libraries.lastIndex) }

    Heading(stringResource(R.string.sources_texts))
    licenseTexts.forEachIndexed { index, (name, file) -> LicenseRow(name, file, divider = index != licenseTexts.lastIndex) }
}

@Composable
private fun LicenseRow(name: String, file: String, divider: Boolean) {
    var open by rememberSaveable(file) { mutableStateOf(false) }
    val context = LocalContext.current
    SettingRow(
        name, onClick = { open = !open },
        description = stringResource(if (open) R.string.sources_hide else R.string.sources_show),
        chevron = false, divider = divider && !open
    )
    if (open) {
        val text = remember(file) { runCatching { context.assets.open(file).bufferedReader().use { it.readText() } }.getOrDefault("") }
        Text(text.trim(), style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
    }
}
