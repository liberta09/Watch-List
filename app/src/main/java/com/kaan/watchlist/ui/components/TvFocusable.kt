package com.kaan.watchlist.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusDirection
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaan.watchlist.ui.theme.AccentLine
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(8.dp),
    focusBorderWidth: Dp = 2.dp,
    focusBorderColor: Color = AccentLine,
    scaleOnFocus: Float = 1.04f,
    focusRequester: FocusRequester? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
): Modifier {
    var isFocused by remember { mutableStateOf(false) }
    val internalFocusRequester = focusRequester ?: remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) scaleOnFocus else 1f,
        label = "focusScale"
    )

    var modifier = this
        .focusRequester(internalFocusRequester)
        .onFocusChanged { isFocused = it.isFocused }
        .scale(scale)
        .then(
            if (isFocused) {
                Modifier.border(focusBorderWidth, focusBorderColor, shape)
            } else {
                Modifier
            }
        )

    if (onClick != null || onLongClick != null) {
        modifier = modifier
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp) {
                    if (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) {
                        onClick?.invoke()
                        return@onKeyEvent true
                    }
                    // Handle Menu button on TV remote for long click behavior
                    if (keyEvent.key == Key.Menu) {
                        onLongClick?.invoke()
                        return@onKeyEvent true
                    }
                }
                false
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick
            )
    }

    return modifier
}


/** Menüden içeriğe geçiş: sağ tuşu en yakın öğeyi aramak yerine [action]'ı çalıştırır. */
fun Modifier.onKeyRight(action: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.key == Key.DirectionRight) {
        if (event.type == KeyEventType.KeyDown) action()
        true
    } else {
        false
    }
}

/** "Geri al" çubuğu: yön tuşu veya Geri içeriğe döndürür. Çubuğa getiren tuşun tekrarı ve bırakılması sayılmaz. */
fun Modifier.leaveWithDpad(enabled: Boolean, onLeave: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    val leaves = event.key == Key.DirectionUp || event.key == Key.DirectionDown ||
        event.key == Key.DirectionLeft || event.key == Key.DirectionRight || event.key == Key.Back
    if (enabled && leaves) {
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onLeave()
        true
    } else {
        false
    }
}

/** Kumanda: yukarı/aşağı yönünde odaklanacak öğe yoksa (yalnızca yazı varsa) tuş [state]'i kaydırır. */
@Composable
fun Modifier.scrollWithDpad(state: ScrollableState): Modifier {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 220.dp.toPx() }
    return onKeyEvent { event ->
        val down = event.key == Key.DirectionDown
        if (event.type != KeyEventType.KeyDown || !(down || event.key == Key.DirectionUp)) return@onKeyEvent false
        if (focusManager.moveFocus(if (down) FocusDirection.Down else FocusDirection.Up)) return@onKeyEvent true
        scope.launch { state.animateScrollBy(if (down) step else -step) }
        true
    }
}
