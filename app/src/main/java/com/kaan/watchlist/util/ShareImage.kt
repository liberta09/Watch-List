package com.kaan.watchlist.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Paylaşılacak görselin hazırlanması: afişlerin yüklenmesi, dosya ve paylaşma menüsü. */
object ShareImage {
    private fun folder(context: Context) = File(context.cacheDir, "share")

    /** Önceki paylaşımlardan kalan dosyalar. */
    suspend fun clearOld(context: Context) = withContext(Dispatchers.IO) { folder(context).deleteRecursively() }

    /** Bütün görseller yüklenemezse null; eksik afişle görsel üretilmez. */
    suspend fun load(context: Context, urls: List<String>): Map<String, Bitmap>? = coroutineScope {
        urls.distinct().map { url ->
            async {
                // Bitmap yazılım tuvaline de çizilebilsin diye donanım belleğinde tutulmaz.
                val result = context.imageLoader.execute(ImageRequest.Builder(context).data(url).allowHardware(false).build())
                (result as? SuccessResult)?.let { url to it.drawable.toBitmap() }
            }
        }.awaitAll().takeIf { list -> list.all { it != null } }?.filterNotNull()?.toMap()
    }

    suspend fun save(context: Context, bitmap: Bitmap, name: String): Uri = withContext(Dispatchers.IO) {
        val folder = folder(context)
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, name)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun share(context: Context, uri: Uri, title: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        true
    } catch (e: ActivityNotFoundException) {
        Log.e("ShareImage", "Paylaşma menüsü açılamadı", e)
        false
    }
}
