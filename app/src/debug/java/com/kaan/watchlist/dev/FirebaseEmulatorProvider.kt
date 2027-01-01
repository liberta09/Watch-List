package com.kaan.watchlist.dev

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.kaan.watchlist.BuildConfig

/**
 * Yalnızca debug paketinde bulunur. `-PfirebaseEmulator=10.0.2.2` ile derlenirse uygulama canlı Firebase yerine
 * bilgisayardaki Firebase Emulator Suite'e bağlanır. Proje adı da değiştiği için yerel sunucu kapalıyken bile
 * canlı projeye istek gidemez. Sağlayıcı olduğu için işçi, widget ve alıcıdan açılan süreçlerde de ilk o çalışır.
 */
class FirebaseEmulatorProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val context = context ?: return false
        if (host.isBlank()) return false
        FirebaseApp.getApps(context).forEach { it.delete() }
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setProjectId(PROJECT)
                .setApplicationId("1:1:android:demo")
                .setApiKey("demo-key")
                // useEmulator yerine doğrudan yerel adres: kitaplık useEmulator'dan sonra getInstance() çağrılınca
                // yerel adresi unutup ikinci bir bağlantıyı internete açıyor.
                .setDatabaseUrl("http://$host:9000?ns=$PROJECT-default-rtdb")
                .build()
        )
        FirebaseAuth.getInstance().useEmulator(host, 9099)
        Log.i("FirebaseEmulator", "Yerel Firebase kullanılıyor: $host")
        return true
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int = 0

    private companion object {
        const val PROJECT = "demo-watchlist"
    }
}
