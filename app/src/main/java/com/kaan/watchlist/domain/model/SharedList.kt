package com.kaan.watchlist.domain.model

import androidx.annotation.StringRes
import com.google.firebase.database.PropertyName
import com.kaan.watchlist.R

data class SharedList(
    val ownerUid: String = "",
    val ownerName: String = "",
    val title: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val items: List<SharedMediaItem> = emptyList()
)

data class SharedMediaItem(
    val tmdbId: Int = 0,
    val type: String = "", // "MOVIE" or "TV"
    val title: String = "",
    val posterPath: String? = null,
    val releaseDate: String? = null, // Can be nextEpisodeAirDate or releaseDate depending on what we want to display
    val userRating: Int? = null,
    // Ad verilmezse Firebase bu alanı "watched" diye yazar, okuyan taraf ise "isWatched" arar.
    @get:PropertyName("isWatched")
    val isWatched: Boolean = false
)

data class SharedListInfo(
    val code: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val itemCount: Int = 0,
    val posterPath: String? = null
)

/** Paylaşımın neden olmadığı; kullanıcıya [message] gösterilir. */
enum class ShareError(@StringRes val message: Int) {
    SIGNED_OUT(R.string.share_err_signed_out),
    EMPTY(R.string.share_err_empty),
    DENIED(R.string.share_err_denied),
    NETWORK(R.string.share_err_network),
    UNKNOWN(R.string.share_err_unknown)
}

sealed class ShareResult {
    data class Shared(val code: String) : ShareResult()
    data class Failed(val error: ShareError) : ShareResult()
}

sealed class OpenShareResult {
    data class Found(val list: SharedList) : OpenShareResult()
    object NotFound : OpenShareResult()
    data class Failed(val error: ShareError) : OpenShareResult()
}

enum class ShareFilter {
    ALL, WATCHLIST, WATCHED, MOVIES, SHOWS
}