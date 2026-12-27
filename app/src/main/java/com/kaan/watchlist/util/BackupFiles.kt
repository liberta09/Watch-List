package com.kaan.watchlist.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.kaan.watchlist.data.repository.BackupError
import com.kaan.watchlist.data.repository.BackupReadResult
import com.kaan.watchlist.data.repository.BackupRules
import java.io.ByteArrayOutputStream

/** Yedek dosyasını sistemin dosya penceresinden seçilen yere yazar ve okur. Ana iş parçacığında çağrılmaz. */
object BackupFiles {
    const val MIME = "application/json"

    /** Dosya kaydetme ve seçme penceresi var mı. Android TV'de bu işlemleri yalnızca "yapılamıyor" diyen boş uygulama karşılar. */
    fun isPickerAvailable(context: Context): Boolean =
        listOf(Intent.ACTION_CREATE_DOCUMENT to MIME, Intent.ACTION_OPEN_DOCUMENT to "*/*").all { (action, type) ->
            val intent = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
            val target = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            target != null && "frameworkpackagestubs" !in target
        }

    fun write(context: Context, uri: Uri, text: String): Boolean = try {
        // "wt": var olan daha uzun bir dosyanın üzerine yazılırsa sonunda eski içerik kalmasın.
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
        true
    } catch (e: Exception) {
        Log.e("Backup", "Yedek yazılamadı", e)
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        false
    }

    fun read(context: Context, uri: Uri): BackupReadResult = try {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        context.contentResolver.openInputStream(uri)!!.use { input ->
            while (bytes.size() <= BackupRules.MAX_BYTES) {
                val count = input.read(buffer)
                if (count < 0) break
                bytes.write(buffer, 0, count)
            }
        }
        if (bytes.size() > BackupRules.MAX_BYTES) BackupReadResult.Failed(BackupError.TOO_LARGE) else BackupRules.read(bytes.toString("UTF-8"))
    } catch (e: Exception) {
        Log.e("Backup", "Yedek okunamadı", e)
        BackupReadResult.Failed(BackupError.UNREADABLE)
    }
}
