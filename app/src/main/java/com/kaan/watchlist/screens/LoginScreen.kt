package com.kaan.watchlist.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.kaan.watchlist.R
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.navigation.Screen
import com.kaan.watchlist.ui.components.PrimaryButton
import com.kaan.watchlist.ui.components.RequestTvFocus
import com.kaan.watchlist.ui.components.TextAction
import com.kaan.watchlist.ui.components.WlTextField
import com.kaan.watchlist.ui.theme.ErrorText
import com.kaan.watchlist.ui.theme.TextPrimary
import com.kaan.watchlist.ui.theme.TextSecondary
import com.kaan.watchlist.viewmodel.MediaViewModel

/** Kayıt ekranı, hesap açılınca e-postayı bu anahtarla giriş ekranına bırakır. */
const val KEY_REGISTERED_EMAIL = "registered_email"
const val KEY_VERIFICATION_SENT = "verification_sent"

@Composable
fun LoginScreen(navController: NavController, viewModel: MediaViewModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var isSendingReset by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val forgotFocus = remember { FocusRequester() }
    val loginFocus = remember { FocusRequester() }
    val registerFocus = remember { FocusRequester() }
    RequestTvFocus(emailFocus)

    LaunchedEffect(Unit) {
        val handle = navController.currentBackStackEntry?.savedStateHandle ?: return@LaunchedEffect
        handle.remove<String>(KEY_REGISTERED_EMAIL)?.let { registered ->
            email = registered
            val sent = handle.remove<Boolean>(KEY_VERIFICATION_SENT) == true
            infoMessage = context.getString(R.string.toast_account_created) +
                if (sent) "\n" + context.getString(R.string.login_verification_sent) else ""
        }
    }

    val notice by viewModel.loginNotice.collectAsState()
    LaunchedEffect(notice) {
        notice?.let {
            infoMessage = context.getString(it)
            viewModel.consumeLoginNotice()
        }
    }

    val onLogin: () -> Unit = onLogin@{
        if (isLoading) return@onLogin
        keyboard?.hide()
        errorMessage = null
        infoMessage = null
        isLoading = true
        AuthRepository.login(
            email = email,
            password = password,
            context = context,
            onSuccess = {
                isLoading = false
                viewModel.setLoggedIn(true)
                navController.navigate(Screen.Home.route) {
                    popUpTo(Screen.Login.route) { inclusive = true }
                    launchSingleTop = true
                }
            },
            onError = { message ->
                isLoading = false
                errorMessage = message
            }
        )
    }

    val onForgotPassword: () -> Unit = onForgotPassword@{
        if (isSendingReset || isLoading) return@onForgotPassword
        errorMessage = null
        infoMessage = null
        isSendingReset = true
        AuthRepository.sendPasswordReset(
            email = email,
            context = context,
            onSuccess = {
                isSendingReset = false
                infoMessage = context.getString(R.string.login_reset_sent)
            },
            onError = { message ->
                isSendingReset = false
                errorMessage = message
            }
        )
    }

    AuthLayout(viewModel) {
        AuthTitle(stringResource(R.string.app_name), stringResource(R.string.login_subtitle))
        GuestNote(viewModel)

        WlTextField(
            value = email,
            onValueChange = { email = it; errorMessage = null; infoMessage = null },
            label = stringResource(R.string.login_email),
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
            onImeAction = { passwordFocus.requestFocus(); keyboard?.show() },
            focusRequester = emailFocus,
            onDown = passwordFocus
        )
        Spacer(Modifier.height(12.dp))
        WlTextField(
            value = password,
            onValueChange = { password = it; errorMessage = null },
            label = stringResource(R.string.login_password),
            password = true,
            imeAction = ImeAction.Done,
            onImeAction = onLogin,
            focusRequester = passwordFocus,
            onUp = emailFocus,
            onDown = forgotFocus
        )
        TextAction(
            text = stringResource(if (isSendingReset) R.string.login_reset_sending else R.string.login_forgot_password),
            onClick = onForgotPassword,
            enabled = !isSendingReset,
            focusRequester = forgotFocus,
            modifier = Modifier
                .align(Alignment.End)
                .focusProperties { up = passwordFocus; down = loginFocus }
        )

        errorMessage?.let {
            Text(it, color = ErrorText, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 10.dp))
        }
        infoMessage?.let {
            Text(it, color = TextPrimary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 10.dp))
        }

        PrimaryButton(
            text = stringResource(if (isLoading) R.string.login_button_loading else R.string.login_button),
            onClick = onLogin,
            minHeight = 54.dp,
            focusRequester = loginFocus,
            modifier = Modifier.fillMaxWidth().focusProperties { up = forgotFocus; down = registerFocus }
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.login_no_account), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            TextAction(
                text = stringResource(R.string.login_register_btn),
                onClick = { navController.navigate(Screen.Register.route) { launchSingleTop = true } },
                color = TextPrimary,
                focusRequester = registerFocus,
                modifier = Modifier.focusProperties { up = loginFocus }
            )
        }
    }
}
