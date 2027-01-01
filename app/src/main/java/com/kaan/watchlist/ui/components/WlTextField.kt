package com.kaan.watchlist.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R
import com.kaan.watchlist.ui.theme.AccentLine
import com.kaan.watchlist.ui.theme.ChipBorder
import com.kaan.watchlist.ui.theme.FieldColor
import com.kaan.watchlist.ui.theme.OutlineColor
import com.kaan.watchlist.ui.theme.PanelColor
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextMuted
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.util.DeviceUtils

/**
 * Tek çerçeveli metin kutusu; odakta çerçeve mavi olur.
 *
 * Kumanda: aşağı/yukarı tuşu imleci oynatmak yerine kutudan çıkar ([onDown] / [onUp] verilmişse oraya, yoksa en
 * yakın öğeye). TV'de klavye odakla değil, Tamam tuşuyla açılır; böylece yön tuşlarıyla gezmek mümkün olur.
 */
@Composable
fun WlTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    password: Boolean = false,
    singleLine: Boolean = true,
    minHeight: Int = 56,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onDown: FocusRequester? = null,
    onUp: FocusRequester? = null,
    trailing: (@Composable () -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = Shapes.button,
    large: Boolean = false,
    prefix: String? = null
) {
    val textStyle = MaterialTheme.typography.bodyLarge.let { if (large) it.copy(fontSize = 20.sp, lineHeight = 26.sp) else it }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var visible by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val isTv = remember { DeviceUtils.isTv(context) }

    fun leave(target: FocusRequester?, direction: FocusDirection) {
        if (target != null) target.requestFocus() else focusManager.moveFocus(direction)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (large) PanelColor else FieldColor)
            .border(if (focused) 2.dp else 1.dp, if (focused) AccentLine else if (large) ChipBorder else OutlineColor, shape)
            .heightIn(min = minHeight.dp)
            .padding(start = if (large) 24.dp else 18.dp, end = if (password || trailing != null) 6.dp else 18.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
    ) {
        if (leadingIcon != null) {
            WlIcon(leadingIcon, tint = TextMuted, size = if (large) 26.dp else 22.dp)
            Spacer(Modifier.width(if (large) 16.dp else 12.dp))
        }
        if (prefix != null) {
            Text(prefix, style = textStyle, color = TextMuted)
            Spacer(Modifier.width(6.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = textStyle.copy(color = TextPrimary),
            cursorBrush = SolidColor(AccentLine),
            interactionSource = interaction,
            visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboardType,
                imeAction = imeAction,
                showKeyboardOnFocus = !isTv
            ),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction?.invoke() ?: focusManager.moveFocus(FocusDirection.Down) },
                onDone = { onImeAction?.invoke() ?: keyboard?.hide() },
                onSearch = { onImeAction?.invoke() ?: keyboard?.hide() }
            ),
            modifier = Modifier
                .weight(1f)
                // Boşluk da yazı alanına dahil: dokununca kutu seçilir, imleç doğru yere gider.
                .heightIn(min = minHeight.dp)
                .focusRequester(focusRequester)
                .semantics { contentDescription = label }
                .onPreviewKeyEvent { event ->
                    when (event.key) {
                        Key.DirectionDown -> {
                            if (event.type == KeyEventType.KeyDown) leave(onDown, FocusDirection.Down)
                            true
                        }
                        Key.DirectionUp -> {
                            if (event.type == KeyEventType.KeyDown) leave(onUp, FocusDirection.Up)
                            true
                        }
                        Key.DirectionCenter -> {
                            if (event.type == KeyEventType.KeyUp) keyboard?.show()
                            true
                        }
                        else -> false
                    }
                },
            decorationBox = { field ->
                Box(Modifier.padding(vertical = 14.dp), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                    if (value.isEmpty()) Text(label, style = textStyle, color = TextMuted, maxLines = 1)
                    field()
                }
            }
        )
        if (password) {
            RoundIconButton(
                icon = if (visible) R.drawable.ic_wl_eye_off else R.drawable.ic_wl_eye,
                description = stringResource(if (visible) R.string.login_hide_password else R.string.login_show_password),
                onClick = { visible = !visible },
                tint = TextMuted
            )
        }
        trailing?.invoke()
    }
}
