package com.kaan.watchlist.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.components.PosterCollage
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.theme.AppBackground
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.ui.theme.WarmAccent
import com.kaan.watchlist.viewmodel.MediaViewModel

/**
 * Giriş ve kayıt ekranının ortak düzeni: üstte (geniş ekranda solda) afişler, altında form. Klavye açılınca afişler
 * çekilir, form bütün alanı kullanır. Afişler ana sayfa verisinden gelir; form onları beklemez.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthLayout(viewModel: MediaViewModel, form: @Composable ColumnScope.() -> Unit) {
    val movies by viewModel.popularMovies.collectAsState()
    val shows by viewModel.popularTvShows.collectAsState()
    val posters = remember(movies, shows) {
        movies.zip(shows).flatMap { listOf(it.first, it.second) }.filter { it.posterPath != null }
            .map { "https://image.tmdb.org/t/p/w342${it.posterPath}" }.distinct().take(28)
    }
    val imeVisible = WindowInsets.isImeVisible

    BoxWithConstraints(Modifier.fillMaxSize().background(AppBackground)) {
        val screenHeight = maxHeight
        if (maxWidth > maxHeight && maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                PosterCollage(posters, Modifier.weight(1f).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
                    Column(
                        Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                        content = form
                    )
                }
            }
        } else {
            if (!imeVisible) PosterCollage(posters, Modifier.fillMaxWidth().height(screenHeight * 0.49f))
            Column(
                modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(if (imeVisible) 16.dp else (screenHeight * 0.46f).coerceAtMost(screenHeight - 460.dp).coerceAtLeast(64.dp)))
                Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp), content = form)
            }
        }
    }
}

/** Cihazda hesaba eklenmemiş misafir listesi varken formun üstünde görünür. */
@Composable
fun GuestNote(viewModel: MediaViewModel) {
    val visible by viewModel.guestNoteVisible.collectAsState()
    if (!visible) return
    Row(
        modifier = Modifier
            .padding(bottom = 14.dp)
            .fillMaxWidth()
            .clip(Shapes.button)
            .background(SurfaceColor)
            .border(1.dp, OutlineColor, Shapes.button)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WlIcon(R.drawable.ic_wl_bookmark_fill, tint = WarmAccent, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.guest_note), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
    }
}

@Composable
fun AuthTitle(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.displayLarge, color = TextPrimary)
    Spacer(Modifier.height(4.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    Spacer(Modifier.height(22.dp))
}
