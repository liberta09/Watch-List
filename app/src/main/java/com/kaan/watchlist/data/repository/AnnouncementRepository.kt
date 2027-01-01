package com.kaan.watchlist.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.kaan.watchlist.data.api.AnnouncementApi
import com.kaan.watchlist.data.api.AnnouncementDto
import com.kaan.watchlist.domain.model.Announcement
import com.kaan.watchlist.util.UpdateConfig
import com.kaan.watchlist.R
import java.util.Locale
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class AnnouncementRepository(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)

    private val announcementApi: AnnouncementApi by lazy {
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl("https://raw.githubusercontent.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AnnouncementApi::class.java)
    }

    private fun getDismissedAnnouncementId(): String? {
        return prefs.getString("last_dismissed_announcement_id", null)
    }

    fun dismissAnnouncement(id: String) {
        prefs.edit().putString("last_dismissed_announcement_id", id).apply()
    }

    suspend fun fetchAnnouncement(): Announcement? {
        val url = "https://raw.githubusercontent.com/${UpdateConfig.GITHUB_OWNER}/${UpdateConfig.GITHUB_REPO}/master/announcement.json"
        val lastDismissedId = getDismissedAnnouncementId()

        return loadAnnouncement(
            lastDismissedId,
            isEnglish = {
                androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().let {
                    if (it.isEmpty) Locale.getDefault().language == "en" else it.get(0)?.language == "en"
                }
            },
            text = { context.getString(it) }
        ) { announcementApi.getAnnouncement(url) }
    }
}

/** Sunucudaki duyuru; kapalıysa, daha önce kapatıldıysa veya alınamadıysa null. */
internal suspend fun loadAnnouncement(
    lastDismissedId: String?,
    isEnglish: () -> Boolean,
    text: (Int) -> String,
    fetch: suspend () -> AnnouncementDto
): Announcement? = try {
    val dto = fetch()
    val id = dto.id ?: "announcement_001"
    val enabled = dto.enabled ?: true
    val english = isEnglish()

    val finalTitle = if (english && !dto.titleEn.isNullOrBlank()) dto.titleEn else dto.title
    val finalMessage = if (english && !dto.messageEn.isNullOrBlank()) dto.messageEn else dto.message
    val finalButton = if (english && !dto.buttonTextEn.isNullOrBlank()) dto.buttonTextEn else dto.buttonText

    if (enabled && id != lastDismissedId) {
        Announcement(
            id = id,
            title = finalTitle ?: text(R.string.announcement_fallback_title),
            message = finalMessage ?: text(R.string.announcement_fallback_message),
            buttonText = finalButton ?: text(R.string.announcement_fallback_btn)
        )
    } else {
        null
    }
} catch (e: Exception) {
    null
}
