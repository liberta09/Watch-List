package com.kaan.watchlist.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary

/** Yuvarlak geri düğmesi, yanında başlık, en sağda sayfanın düğmesi. */
@Composable
fun PageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = SurfaceColor,
    focusRequester: FocusRequester? = null,
    trailing: @Composable () -> Unit = {}
) {
    val window = rememberWindowSize()
    val low = window.isPhone || window.isShort
    Row(
        modifier.fillMaxWidth().padding(
            start = if (window.isPhone) 12.dp else window.side - 2.dp, end = if (window.isPhone) 16.dp else window.side,
            top = if (low) 8.dp else if (window.height < 600.dp) 16.dp else 26.dp, bottom = if (low) 8.dp else 14.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundIconButton(R.drawable.ic_wl_back, stringResource(R.string.general_back), onBack, background = background, focusRequester = focusRequester)
        Spacer(Modifier.width(10.dp))
        Text(
            title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (window.isPhone) 20.sp else 22.sp, fontWeight = FontWeight.ExtraBold)
        )
        trailing()
    }
}
