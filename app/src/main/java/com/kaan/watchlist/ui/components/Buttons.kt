package com.kaan.watchlist.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.CheckBlue
import com.kaan.watchlist.ui.theme.ChipBorder
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OnCheck
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.SelectedSurface
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary

@Composable
fun WlIcon(@DrawableRes icon: Int, tint: Color = TextPrimary, size: Dp = 24.dp, description: String? = null) {
    Icon(painterResource(icon), contentDescription = description, tint = tint, modifier = Modifier.size(size))
}

@Composable
private fun BaseButton(
    text: String,
    onClick: () -> Unit,
    background: Color,
    content: Color,
    modifier: Modifier,
    @DrawableRes icon: Int?,
    enabled: Boolean,
    minHeight: Dp,
    focusRequester: FocusRequester?
) {
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .tvFocusable(shape = Shapes.button, focusRequester = focusRequester, onClick = { if (enabled) onClick() })
            .semantics { role = Role.Button; if (!enabled) disabled() }
            .clip(Shapes.button)
            .background(background)
            .heightIn(min = minHeight)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            WlIcon(icon, tint = content, size = 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = content, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Açık renkli ana düğme. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    minHeight: Dp = 50.dp,
    focusRequester: FocusRequester? = null
) = BaseButton(text, onClick, ButtonLight, OnButtonLight, modifier, icon, enabled, minHeight, focusRequester)

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    minHeight: Dp = 50.dp,
    background: Color = SelectedSurface,
    contentColor: Color = TextPrimary,
    focusRequester: FocusRequester? = null
) = BaseButton(text, onClick, background, contentColor, modifier, icon, enabled, minHeight, focusRequester)

/** Yalnızca yazıdan oluşan küçük düğme / bağlantı. */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = AccentText,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvFocusable(shape = Shapes.small, focusRequester = focusRequester, onClick = { if (enabled) onClick() })
            .semantics { role = Role.Button }
            .heightIn(min = 44.dp)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** Simge düğmesi: 44dp görünür, 48dp dokunma alanı kaplar. */
@Composable
fun RoundIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    tint: Color = TextPrimary,
    focusRequester: FocusRequester? = null
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .tvFocusable(shape = CircleShape, focusRequester = focusRequester, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = description }
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        WlIcon(icon, tint = tint)
    }
}

@Composable
fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvFocusable(shape = Shapes.chip, onClick = onClick)
            .semantics { role = Role.Button; this.selected = selected }
            .clip(Shapes.chip)
            .background(if (selected) SelectedSurface else Color.Transparent)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) TextPrimary else TextMuted, maxLines = 1)
    }
}

/** İzlendi tiki: işaretliyse mavi yuvarlak, değilse ince halka. */
@Composable
fun CheckMark(checked: Boolean, modifier: Modifier = Modifier, description: String? = null) {
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .then(if (checked) Modifier.background(CheckBlue) else Modifier.border(2.dp, OutlineColor, CircleShape)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) WlIcon(R.drawable.ic_wl_check, tint = OnCheck, size = 16.dp, description = description)
    }
}

/** Ortada kısa açıklama ve isteğe bağlı düğme: boş liste, hata, sonuç yok. */
@Composable
fun MessagePane(
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = TextPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextMuted, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.size(20.dp))
            PrimaryButton(actionText, onAction, focusRequester = focusRequester, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

/** Alt ekranların üst satırı: geri düğmesi ve başlık. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, backDescription: String, subtitle: String? = null, focusRequester: FocusRequester? = null) {
    Row(modifier = modifier.padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIconButton(R.drawable.ic_wl_back, backDescription, onBack, focusRequester = focusRequester)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Aç/kapat anahtarı; dokunma ve erişilebilirlik bilgisi bulunduğu satırdadır. */
@Composable
fun WlSwitch(checked: Boolean) {
    val x by animateDpAsState(if (checked) 23.dp else 3.dp, label = "switch")
    Box(Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (checked) CheckBlue else ChipBorder), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.padding(start = x).size(24.dp).clip(CircleShape).background(OnCheck))
    }
}
