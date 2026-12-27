package com.kaan.watchlist.screens.tabs.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.components.WlIcon
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.CheckBlue
import com.kaan.watchlist.ui.theme.ChipBorder
import com.kaan.watchlist.ui.theme.OnCheck
import com.kaan.watchlist.ui.theme.PanelDivider
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary

/**
 * Bölüm sayfasındaki satır. [onClick] yoksa yalnızca bilgi gösterir. [checked]: anahtar, [picked]: seçim tiki.
 */
@Composable
internal fun SettingRow(
    title: String,
    onClick: (() -> Unit)? = null,
    description: String? = null,
    @DrawableRes icon: Int? = null,
    titleColor: Color = TextPrimary,
    descriptionColor: Color = TextSecondary,
    status: String? = null,
    statusColor: Color = TextSecondary,
    checked: Boolean? = null,
    picked: Boolean? = null,
    chevron: Boolean = onClick != null && checked == null && picked == null,
    divider: Boolean = true
) {
    Column(Modifier.fillMaxWidth()) {
        val action = if (onClick == null) Modifier else Modifier
            .tvFocusable(shape = Shapes.small, scaleOnFocus = 1f, onClick = onClick)
            .semantics {
                role = if (checked != null) Role.Switch else if (picked != null) Role.RadioButton else Role.Button
                if (checked != null) toggleableState = ToggleableState(checked)
                if (picked != null) selected = picked
            }
        Row(
            Modifier.fillMaxWidth().then(action).heightIn(min = 64.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Box(Modifier.width(24.dp)) { WlIcon(icon, tint = if (titleColor == TextPrimary) TextSecondary else titleColor, size = 22.dp) }
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = titleColor)
                if (description != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(description, style = MaterialTheme.typography.bodySmall, color = descriptionColor)
                }
                if (status != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(status, style = MaterialTheme.typography.bodySmall, color = statusColor)
                }
            }
            if (checked != null || chevron || picked == true) Spacer(Modifier.width(16.dp))
            when {
                checked != null -> WlSwitch(checked)
                picked == true -> WlIcon(R.drawable.ic_wl_check, tint = AccentText, size = 22.dp)
                chevron -> WlIcon(R.drawable.ic_wl_chevron_right, tint = TextMuted, size = 18.dp)
            }
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(PanelDivider))
    }
}

@Composable
private fun WlSwitch(checked: Boolean) {
    val x by androidx.compose.animation.core.animateDpAsState(if (checked) 23.dp else 3.dp, label = "switch")
    Box(Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (checked) CheckBlue else ChipBorder), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.padding(start = x).size(24.dp).clip(CircleShape).background(OnCheck))
    }
}
