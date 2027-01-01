package com.kaan.watchlist.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary

/** Zorunlu güncelleme ekranı açık mı? Açıkken hiçbir pencere ve alttan açılan sayfa çizilmez; yoksa onun üstüne çıkarlar. */
val LocalUpdateRequired = compositionLocalOf { false }

/** Uygulamadaki bütün pencerelerin ortak görünümü. Uzun içerik kayar, düğmeler hep görünür. */
@Composable
fun WlDialog(
    onDismissRequest: () -> Unit,
    title: String? = null,
    dismissable: Boolean = true,
    buttons: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (LocalUpdateRequired.current) return
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = dismissable,
            usePlatformDefaultWidth = false
        )
    ) {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .scrollWithDpad(scroll)
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .imePadding()
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(Shapes.dialog)
                .background(SurfaceColor)
                .padding(22.dp)
        ) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Spacer(Modifier.height(12.dp))
            }
            Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(scroll), content = content)
            if (buttons != null) {
                Spacer(Modifier.height(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
            }
        }
    }
}

@Composable
fun DialogText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
}

/** Yan yana iki düğme: solda vazgeç, sağda ana işlem. */
@Composable
fun DialogButtons(
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    onDismiss: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    confirmFocus: FocusRequester? = null
) {
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (dismissText != null && onDismiss != null) {
            SecondaryButton(dismissText, onDismiss, Modifier.weight(1f).fillMaxHeight())
        }
        PrimaryButton(confirmText, onConfirm, Modifier.weight(1f).fillMaxHeight(), enabled = confirmEnabled, focusRequester = confirmFocus)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WlSheet(onDismissRequest: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    if (LocalUpdateRequired.current) return
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = SurfaceColor,
        contentColor = TextPrimary,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 14.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(OutlineColor)
            )
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
        }
    }
}

/** Seçim listesi satırı; seçili olanın sağında tik. */
@Composable
fun OptionRow(text: String, selected: Boolean, onClick: () -> Unit, focusRequester: FocusRequester? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(shape = Shapes.chip, scaleOnFocus = 1.01f, focusRequester = focusRequester, onClick = onClick)
            .semantics { role = Role.RadioButton; this.selected = selected }
            .heightIn(min = 48.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = if (selected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (selected) AccentText else TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (selected) WlIcon(R.drawable.ic_wl_check, tint = AccentText, size = 20.dp)
    }
}
