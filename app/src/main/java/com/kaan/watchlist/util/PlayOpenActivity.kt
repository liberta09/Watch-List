package com.kaan.watchlist.util

import android.app.Activity
import android.os.Bundle

/** Bildirimdeki "Play'de izle": detaydaki düğmeyle aynı yolu açar ve görünmeden kapanır. */
class PlayOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmNotifier.dismiss(this, intent)
        PlayLink.open(applicationContext, intent.getStringExtra(EXTRA_URL))
        finish()
    }

    companion object {
        const val EXTRA_URL = "play_url"
    }
}
