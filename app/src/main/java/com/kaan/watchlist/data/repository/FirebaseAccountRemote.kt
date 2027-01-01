package com.kaan.watchlist.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** [AccountDeletion] adımlarının Firebase karşılığı. */
class FirebaseAccountRemote : AccountRemote {
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseDatabase.getInstance()

    override suspend fun checkPassword(password: String): PasswordResult {
        val user = auth.currentUser?.takeIf { !it.isAnonymous } ?: return PasswordResult.UNKNOWN
        val email = user.email ?: return PasswordResult.UNKNOWN
        val task = user.reauthenticate(EmailAuthProvider.getCredential(email, password)).finished() ?: return PasswordResult.NETWORK
        if (task.isSuccessful) return PasswordResult.OK
        return when (task.exception) {
            is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException -> PasswordResult.WRONG
            is FirebaseTooManyRequestsException -> PasswordResult.TOO_MANY
            is FirebaseNetworkException -> PasswordResult.NETWORK
            else -> PasswordResult.UNKNOWN
        }
    }

    override suspend fun sharedCodes(uid: String): List<String>? {
        val task = db.getReference("users/$uid/sharedCodes").get().finished()?.takeIf { it.isSuccessful } ?: return null
        return task.result.children.mapNotNull { it.key }
    }

    override suspend fun deleteShared(uid: String, code: String): RemoteResult {
        val ref = db.getReference("shared/$code")
        val owner = ref.child("ownerUid").get().finished()?.takeIf { it.isSuccessful } ?: return RemoteResult.UNKNOWN
        // Paylaşım zaten kapatılmış veya kod başkasınınsa silinecek bir şey yoktur.
        return if (owner.result.getValue(String::class.java) == uid) remove(ref) else RemoteResult.DONE
    }

    override suspend fun deleteSocial(uid: String): RemoteResult = when (FriendsRemote.wipe(uid, keepBlocks = false)) {
        null -> RemoteResult.DONE
        FriendsError.DENIED -> RemoteResult.REFUSED
        FriendsError.NETWORK -> {
            // Yanıtsız yazma, kullanıcı vazgeçtikten sonra kendiliğinden gitmesin.
            db.purgeOutstandingWrites()
            RemoteResult.UNKNOWN
        }
    }

    override suspend fun deleteUserData(uid: String): RemoteResult = remove(db.getReference("users/$uid"))

    override suspend fun deleteAccount(): RemoteResult {
        val user = auth.currentUser?.takeIf { !it.isAnonymous } ?: return RemoteResult.UNKNOWN
        val task = user.delete().finished() ?: return RemoteResult.UNKNOWN
        return if (task.isSuccessful || task.exception.isUserMissing()) RemoteResult.DONE else RemoteResult.UNKNOWN
    }

    override suspend fun isAccountGone(): Boolean =
        auth.currentUser?.takeIf { !it.isAnonymous }?.reload()?.finished()?.exception.isUserMissing()

    private suspend fun remove(ref: DatabaseReference): RemoteResult {
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                ref.removeValue { error, _ ->
                    if (continuation.isActive) continuation.resume(
                        when (error?.code) {
                            null -> RemoteResult.DONE
                            DatabaseError.PERMISSION_DENIED -> RemoteResult.REFUSED
                            else -> RemoteResult.UNKNOWN
                        }
                    )
                }
            }
        }
        // Yanıtsız istek sıradan çıkarılır; kullanıcıya "silinemedi" dendikten sonra kendiliğinden gitmesin.
        if (result == null) db.purgeOutstandingWrites()
        return result ?: RemoteResult.UNKNOWN
    }

    /** Biten görev; süre dolduysa null. */
    private suspend fun <T> Task<T>.finished(): Task<T>? = withTimeoutOrNull(TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation -> addOnCompleteListener { if (continuation.isActive) continuation.resume(it) } }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}

/** Yalnızca "böyle bir hesap yok" yanıtı; şifre değişince düşen veya kapatılan oturum hesabın silindiğini göstermez. */
fun Exception?.isUserMissing(): Boolean = this is FirebaseAuthInvalidUserException && errorCode == "ERROR_USER_NOT_FOUND"
