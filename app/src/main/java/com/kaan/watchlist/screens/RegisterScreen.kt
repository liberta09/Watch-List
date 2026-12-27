package com.kaan.watchlist.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.navigation.InfoPage
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.components.tvFocusable
import com.kaan.watchlist.ui.theme.AccentText
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.Shapes
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.viewmodel.MediaViewModel

@Composable
fun RegisterScreen(navController: NavController, viewModel: MediaViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    val emailFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val registerFocus = remember { FocusRequester() }
    val privacyFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    RequestTvFocus(emailFocus)

    val onRegister: () -> Unit = onRegister@{
        if (isLoading) return@onRegister
        keyboard?.hide()
        errorMessage = null
        isLoading = true
        AuthRepository.register(
            email = email,
            username = username,
            password = password,
            context = context,
            onSuccess = { verificationSent ->
                isLoading = false
                // Kayıttan sonra oturumu kapatıp kullanıcıyı giriş ekranına döndürüyoruz,
                // böylece şifresiyle bir kez giriş yaparak hesabını doğrulamış olur.
                AuthRepository.logout()
                navController.previousBackStackEntry?.savedStateHandle?.set(KEY_REGISTERED_EMAIL, email.trim())
                navController.previousBackStackEntry?.savedStateHandle?.set(KEY_VERIFICATION_SENT, verificationSent)
                navController.popBackStack()
            },
            onError = { message ->
                isLoading = false
                errorMessage = message
            }
        )
    }

    AuthLayout(viewModel) {
        AuthTitle(stringResource(R.string.register_title), stringResource(R.string.login_subtitle))
        GuestNote(viewModel)

        WlTextField(
            value = email,
            onValueChange = { email = it; errorMessage = null },
            label = stringResource(R.string.login_email),
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
            onImeAction = { usernameFocus.requestFocus(); keyboard?.show() },
            focusRequester = emailFocus,
            onDown = usernameFocus
        )
        Spacer(Modifier.height(12.dp))
        WlTextField(
            value = username,
            onValueChange = { username = it; errorMessage = null },
            label = stringResource(R.string.register_username),
            imeAction = ImeAction.Next,
            onImeAction = { passwordFocus.requestFocus(); keyboard?.show() },
            focusRequester = usernameFocus,
            onUp = emailFocus,
            onDown = passwordFocus
        )
        Spacer(Modifier.height(12.dp))
        WlTextField(
            value = password,
            onValueChange = { password = it; errorMessage = null },
            label = stringResource(R.string.login_password),
            password = true,
            imeAction = ImeAction.Done,
            onImeAction = onRegister,
            focusRequester = passwordFocus,
            onUp = usernameFocus,
            onDown = registerFocus
        )
        errorMessage?.let {
            Text(it, color = ErrorText, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            text = stringResource(if (isLoading) R.string.register_button_loading else R.string.register_button),
            onClick = onRegister,
            minHeight = 54.dp,
            focusRequester = registerFocus,
            modifier = Modifier.fillMaxWidth().focusProperties { up = passwordFocus; down = privacyFocus }
        )
        PrivacyLink(privacyFocus, Modifier.align(Alignment.CenterHorizontally).focusProperties { up = registerFocus; down = backFocus }) {
            navController.navigate(Screen.Info.createRoute(InfoPage.PRIVACY)) { launchSingleTop = true }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.register_have_account), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            TextAction(
                text = stringResource(R.string.login_button),
                onClick = { if (!isLoading) navController.popBackStack() },
                color = TextPrimary,
                focusRequester = backFocus,
                modifier = Modifier.focusProperties { up = privacyFocus }
            )
        }
    }
}

@Composable
private fun PrivacyLink(focus: FocusRequester, modifier: Modifier, onClick: () -> Unit) {
    val link = stringResource(R.string.register_privacy_link)
    val sentence = stringResource(R.string.register_privacy, link)
    val start = sentence.indexOf(link)
    Box(
        modifier
            .tvFocusable(shape = Shapes.small, focusRequester = focus, onClick = onClick)
            .semantics { role = Role.Button }
            .heightIn(min = 48.dp)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            buildAnnotatedString {
                append(sentence)
                addStyle(SpanStyle(color = AccentText), start, start + link.length)
            },
            style = MaterialTheme.typography.bodySmall, color = TextSecondary, textAlign = TextAlign.Center
        )
    }
}
