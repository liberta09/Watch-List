package com.kaan.watchlist.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.ui.theme.ButtonLight
import com.kaan.watchlist.ui.theme.OnButtonLight
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.SurfaceColor
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary

data class MenuItem(
    val route: String,
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int
)

val BottomMenuHeight = 64.dp
private val PillShape = RoundedCornerShape(25.dp)

/**
 * Yüzen alt menü. Seçili sekmenin hapı, sekme değişince yeni yerine kayar. Süre sistemin animasyon ayarıyla
 * çarpılır; animasyon kapalıysa hap anında geçer.
 */
@Composable
fun BottomMenu(items: List<MenuItem>, selectedRoute: String?, onSelect: (MenuItem) -> Unit, modifier: Modifier = Modifier) {
    val selected = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)
    val spec = tween<androidx.compose.ui.unit.Dp>(250, easing = FastOutSlowInEasing)
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .height(BottomMenuHeight)
            .shadow(16.dp, Shapes.pill)
            .clip(Shapes.pill)
            .background(SurfaceColor)
            .border(1.dp, OutlineColor, Shapes.pill)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val label = stringResource(items[selected].title)
        val labelWidth = with(density) { measurer.measure(label, labelStyle, maxLines = 1).size.width.toDp() }
        val pillWidth = (labelWidth + 66.dp).coerceAtMost(maxWidth - 44.dp * (items.size - 1))
        val slot = (maxWidth - pillWidth) / (items.size - 1)

        val pillX by animateDpAsState(slot * selected, spec, label = "pillX")
        val pillW by animateDpAsState(pillWidth, spec, label = "pillWidth")
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(pillX.roundToPx(), 0) }.width(pillW).height(50.dp).clip(PillShape).background(ButtonLight))

        items.forEachIndexed { index, item ->
            val isSelected = index == selected
            val x by animateDpAsState(if (index <= selected) slot * index else pillWidth + slot * (index - 1), spec, label = "itemX")
            val w by animateDpAsState(if (isSelected) pillWidth else slot, spec, label = "itemWidth")
            val labelAlpha by animateFloatAsState(if (isSelected) 1f else 0f, tween(if (isSelected) 250 else 90), label = "labelAlpha")
            val title = stringResource(item.title)
            Row(
                modifier = Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }
                    .width(w)
                    .height(50.dp)
                    .tvFocusable(shape = PillShape, onClick = { onSelect(item) })
                    .semantics { role = Role.Tab; this.selected = isSelected; contentDescription = title },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                WlIcon(if (isSelected) item.selectedIcon else item.icon, tint = if (isSelected) OnButtonLight else TextSecondary, size = 22.dp)
                if (isSelected) {
                    Spacer(Modifier.width(8.dp))
                    Text(title, style = labelStyle, color = OnButtonLight, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.alpha(labelAlpha).clearAndSetSemantics { })
                }
            }
        }
    }
}

val SideMenuWidth = 76.dp

/** TV'deki dikey menü: normalde yalnızca simgeler, odaklanınca adlar da görünür. İçerikten gelince odak seçili sekmeye gider. */
@Composable
fun SideMenu(items: List<MenuItem>, selectedRoute: String?, onSelect: (MenuItem) -> Unit, selectedFocus: FocusRequester, onMoveToContent: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (expanded) 196.dp else 64.dp, tween(200), label = "sideMenuWidth")

    Column(
        modifier = modifier
            .width(width)
            .shadow(16.dp, Shapes.pill)
            .clip(Shapes.pill)
            .background(SurfaceColor)
            .border(1.dp, OutlineColor, Shapes.pill)
            .onFocusChanged { expanded = it.hasFocus }
            .focusProperties { onEnter = { selectedFocus.requestFocus() } }
            .focusGroup()
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            val isSelected = item.route == selectedRoute
            val title = stringResource(item.title)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .onKeyRight(onMoveToContent)
                    .tvFocusable(
                        shape = PillShape,
                        scaleOnFocus = 1f,
                        focusRequester = if (isSelected) selectedFocus else null,
                        onClick = { onSelect(item) }
                    )
                    .semantics { role = Role.Tab; this.selected = isSelected; contentDescription = title }
                    .clip(PillShape)
                    .background(if (isSelected) ButtonLight else SurfaceColor)
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WlIcon(if (isSelected) item.selectedIcon else item.icon, tint = if (isSelected) OnButtonLight else TextSecondary, size = 22.dp)
                if (expanded) {
                    Spacer(Modifier.width(12.dp))
                    Text(title, style = MaterialTheme.typography.labelMedium, color = if (isSelected) OnButtonLight else TextPrimary, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
                }
            }
        }
    }
}
