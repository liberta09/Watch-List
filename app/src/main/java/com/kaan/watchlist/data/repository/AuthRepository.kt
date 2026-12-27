package com.kaan.watchlist.data.repository

import android.content.Context
import android.os.SystemClock
import android.util.Patterns
import com.kaan.watchlist.R
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Doğrulama e-postası arka arkaya gönderilemez. */
object VerificationRules {
    const val WAIT_MS = 60_000L

    fun waitSeconds(sentAt: Long, now: Long): Int {
        if (sentAt <= 0L || now < sentAt) return 0
        return ((WAIT_MS - (now - sentAt)).coerceAtLeast(0L) + 999).div(1000).toInt()
    }
}

/** [SESSION_ENDED]: hesap duruyor olabilir ama bu oturum artık geçersiz (şifre değişti, hesap kapatıldı). */
enum class AccountState { ACTIVE, DELETED, SESSION_ENDED, UNKNOWN }

/**
 * Firebase Authentication (e-posta / şifre) ile giriş ve kayıt.
 * Şifreler uygulamada saklanmaz; doğrulamayı Firebase yapar.
 */
object AuthRepository {

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()

    /** E-posta ile giriş yapmış gerçek bir kullanıcı var mı (anonim oturum sayılmaz). */
    val isSignedIn: Boolean get() = auth.currentUser?.isAnonymous == false

    /** E-posta ile giriş yapmış hesabın uid'si; misafirken null. */
    val currentUid: String? get() = auth.currentUser?.takeIf { !it.isAnonymous }?.uid

    /** Gerçek hesapla girilmiş mi; çıkışta ve hesap değişiminde güncellenir. */
    val signedInFlow: Flow<Boolean> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(isSignedIn) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.distinctUntilChanged()

    private var backgroundListener: FirebaseAuth.AuthStateListener? = null

    /**
     * Veritabanı kuralları yazma için oturum istediğinden, e-postayla giriş yapılmamışken
     * (giriş ekranı, çıkış sonrası) uygulama Firebase'e anonim olarak bağlanır.
     * Her oturum hazır olduğunda [onReady] çağrılır.
     */
    fun startBackgroundSession(onReady: () -> Unit) {
        if (backgroundListener != null) return
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            if (firebaseAuth.currentUser == null) {
                firebaseAuth.signInAnonymously()
                    .addOnFailureListener { e ->
                        android.util.Log.e("AuthRepository", "Anonim oturum açılamadı", e)
                    }
            } else {
                onReady()
            }
        }
        backgroundListener = listener
        auth.addAuthStateListener(listener)
    }

    val currentUserName: String?
        get() = auth.currentUser?.takeIf { !it.isAnonymous }?.let { it.displayName ?: it.email }

    val currentEmail: String?
        get() = auth.currentUser?.takeIf { !it.isAnonymous }?.email

    fun login(
        email: String,
        password: String,
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.isEmpty()) {
            onError(context.getString(R.string.auth_err_empty))
            return
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            onError(context.getString(R.string.auth_err_invalid_email))
            return
        }

        auth.signInWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(toMessage(e, context)) }
    }

    fun register(
        email: String,
        username: String,
        password: String,
        context: Context,
        onSuccess: (verificationSent: Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim()
        val cleanUser = username.trim()

        when {
            cleanEmail.isEmpty() || cleanUser.isEmpty() || password.isEmpty() ->
                return onError(context.getString(R.string.auth_err_fill_all))
            !Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches() ->
                return onError(context.getString(R.string.auth_err_invalid_email))
            cleanUser.length < 3 ->
                return onError(context.getString(R.string.auth_err_user_short))
            password.length < 6 ->
                return onError(context.getString(R.string.auth_err_pass_short))
        }

        auth.createUserWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { result ->
                val profile = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanUser)
                    .build()
                // Kullanıcı adı kaydedilemese veya doğrulama e-postası gitmese bile hesap açılmıştır; akışı durdurmuyoruz.
                val user = result.user
                if (user == null) {
                    onSuccess(false)
                } else {
                    user.updateProfile(profile).addOnCompleteListener {
                        sendVerification(context) { error -> onSuccess(error == null) }
                    }
                }
            }
            .addOnFailureListener { e -> onError(toMessage(e, context)) }
    }

    /**
     * Şifre yenileme e-postası gönderir. Hesabın var olup olmadığı belli edilmez: kullanıcı bulunamadığında da
     * [onSuccess] çağrılır.
     */
    fun sendPasswordReset(
        email: String,
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            onError(context.getString(R.string.auth_err_invalid_email))
            return
        }

        useAppLanguage(context)
        auth.sendPasswordResetEmail(cleanEmail)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e ->
                when (e) {
                    is FirebaseAuthInvalidUserException -> onSuccess()
                    is FirebaseAuthInvalidCredentialsException ->
                        onError(context.getString(R.string.auth_err_invalid_email))
                    else -> onError(toMessage(e, context))
                }
            }
    }

    /** Firebase'in e-postaları. Arayüz İngilizce dışındaki dillerde Türkçedir (values / values-en). */
    private fun useAppLanguage(context: Context) {
        val language = context.resources.configuration.locales[0]?.language
        auth.setLanguageCode(if (language == "en") "en" else "tr")
    }

    val isEmailVerified: Boolean get() = auth.currentUser?.isEmailVerified == true

    private var verificationSentTo: String? = null
    private var verificationSentAt = 0L

    /** Yeni doğrulama e-postası için kalan bekleme; gönderilebiliyorsa 0. */
    fun verificationWaitSeconds(): Int =
        if (verificationSentTo != currentUid) 0
        else VerificationRules.waitSeconds(verificationSentAt, SystemClock.elapsedRealtime())

    /** Doğrulama e-postası gönderir; [onResult] hata yazısını, başarıda null alır. */
    fun sendVerification(context: Context, onResult: (String?) -> Unit) {
        val user = auth.currentUser?.takeIf { !it.isAnonymous } ?: return onResult(context.getString(R.string.toast_login_required))
        useAppLanguage(context)
        user.sendEmailVerification().addOnCompleteListener { task ->
            if (task.isSuccessful) {
                verificationSentTo = user.uid
                verificationSentAt = SystemClock.elapsedRealtime()
            }
            onResult(task.exception?.let { toMessage(it, context) })
        }
    }

    /** Hesabın sunucudaki güncel hali; internet yoksa veya sunucu yanıt vermezse [AccountState.UNKNOWN]. */
    fun refreshAccount(onResult: (AccountState) -> Unit) {
        val user = auth.currentUser?.takeIf { !it.isAnonymous } ?: return onResult(AccountState.UNKNOWN)
        user.reload().addOnCompleteListener { task ->
            val error = task.exception
            onResult(
                when {
                    task.isSuccessful -> AccountState.ACTIVE
                    error.isUserMissing() -> AccountState.DELETED
                    error is FirebaseAuthInvalidUserException -> AccountState.SESSION_ENDED
                    else -> AccountState.UNKNOWN
                }
            )
        }
    }

    /** E-posta oturumunu kapatır; arka plan oturumu ardından otomatik olarak anonim açılır. */
    fun logout() {
        if (auth.currentUser?.isAnonymous == true) return
        auth.signOut()
    }

    private fun toMessage(e: Exception, context: Context): String = when (e) {
        is FirebaseAuthWeakPasswordException -> context.getString(R.string.auth_err_weak_pass)
        is FirebaseAuthUserCollisionException -> context.getString(R.string.auth_err_collision)
        is FirebaseAuthInvalidUserException,
        is FirebaseAuthInvalidCredentialsException -> context.getString(R.string.auth_err_invalid_creds)
        is FirebaseTooManyRequestsException -> context.getString(R.string.auth_err_too_many)
        is FirebaseNetworkException -> context.getString(R.string.auth_err_network)
        else -> if (e.message?.contains("CONFIGURATION_NOT_FOUND") == true ||
            e.message?.contains("OPERATION_NOT_ALLOWED") == true
        ) {
            context.getString(R.string.auth_err_not_enabled)
        } else {
            context.getString(R.string.auth_err_unknown, e.localizedMessage ?: "unknown error")
        }
    }
}
