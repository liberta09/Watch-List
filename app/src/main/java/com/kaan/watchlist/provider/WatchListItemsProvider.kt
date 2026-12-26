package com.kaan.watchlist.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.util.PlayBridgeClient
import com.kaan.watchlist.util.PlayCallerRules

/**
 * Salt okunur: `content://com.kaan.watchlist.list/items`. Yalnızca Play (paket adı `com.kaan.play` + imza sertifikası
 * SHA-256) okuyabilir; başka her çağıran [SecurityException] alır. Veriyi doğrudan yerel kayıttan (izleme listesi JSON'u)
 * okur; MediaRepository oluşturulmaz, ağ/Firebase'e dokunulmaz. Kurallar [WatchListShareRules].
 */
class WatchListItemsProvider : ContentProvider() {

    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(WatchListShareRules.AUTHORITY, WatchListShareRules.PATH_ITEMS, ITEMS)
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        enforceCaller()
        require(matcher.match(uri) == ITEMS) { "Unknown uri" }
        val columns = projection?.toList()?.takeIf { it.isNotEmpty() } ?: WatchListShareRules.COLUMNS
        require(columns.all { it in WatchListShareRules.COLUMNS }) { "Unknown column" }

        val items = WatchListShareRules.items(readMyList())
        val cursor = MatrixCursor(columns.toTypedArray(), items.size)
        for (item in items) {
            cursor.addRow(columns.map { column ->
                when (column) {
                    WatchListShareRules.COL_TYPE -> item.type
                    WatchListShareRules.COL_TMDB_ID -> item.tmdbId
                    WatchListShareRules.COL_TITLE -> item.title
                    WatchListShareRules.COL_POSTER_PATH -> item.posterPath
                    else -> item.addedAt
                }
            })
        }
        Log.i(TAG, "Play izlenecekleri okudu: ${items.size} kayıt")
        return cursor
    }

    private fun readMyList(): List<MediaItem?> {
        val ctx = context ?: return emptyList()
        val json = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MY_LIST, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<MediaItem?>>() {}.type
            Gson().fromJson<List<MediaItem?>>(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun enforceCaller() {
        val pm = context?.packageManager ?: throw SecurityException("Not allowed")
        val uid = Binder.getCallingUid()
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        val ok = PlayCallerRules.isAuthorizedCaller(
            packages, PlayBridgeClient.PLAY_PACKAGE, PlayBridgeClient.PLAY_CERT_SHA256
        ) { PlayBridgeClient.signerDigests(pm, it) }
        if (!ok) {
            Log.w(TAG, "İzlenecekler isteği reddedildi (uid=$uid)")
            throw SecurityException("Not allowed")
        }
    }

    override fun getType(uri: Uri): String? =
        if (matcher.match(uri) == ITEMS) "vnd.android.cursor.dir/vnd.${WatchListShareRules.AUTHORITY}.item" else null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    private companion object {
        const val TAG = "WatchListShare"
        const val ITEMS = 1
        // MediaRepository ile aynı yerel kayıt.
        const val PREFS = "watchlist_prefs"
        const val KEY_MY_LIST = "my_list"
    }
}
