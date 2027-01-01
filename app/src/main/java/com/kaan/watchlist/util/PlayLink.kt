package com.kaan.watchlist.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.kaan.watchlist.R
import com.kaan.watchlist.domain.model.MediaType

object PlayLink {
    fun build(type: MediaType?, tmdbId: Int, season: Int? = null, episode: Int? = null): String? {
        if (tmdbId <= 0 || type == null) return null
        val typeStr = when (type) {
            MediaType.MOVIE -> "movie"
            MediaType.TV -> "tv"
        }
        return build(typeStr, tmdbId, season, episode)
    }

    fun build(type: String?, tmdbId: Int, season: Int? = null, episode: Int? = null): String? {
        if (tmdbId <= 0 || type.isNullOrBlank()) return null
        val normalizedType = type.lowercase()
        if (normalizedType != "movie" && normalizedType != "tv") return null

        return if (normalizedType == "tv" && season != null && season > 0 && episode != null && episode > 0) {
            "play://open?type=tv&tmdb=$tmdbId&s=$season&e=$episode"
        } else {
            "play://open?type=$normalizedType&tmdb=$tmdbId"
        }
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PlayBridgeClient.PLAY_PACKAGE, 0)
        true
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        false
    }

    fun open(context: Context, url: String?) {
        if (url.isNullOrBlank()) return
        val playIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(playIntent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.play_not_installed),
                Toast.LENGTH_SHORT
            ).show()
            try {
                val browserIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/liberta09/Play/releases/latest")
                ).apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(browserIntent)
            } catch (browserEx: Exception) {
                browserEx.printStackTrace()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
