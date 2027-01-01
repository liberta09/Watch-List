package com.kaan.watchlist.domain.friends

import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType

/** Arkadaşın puanının açılacağı yer. */
sealed class SpoilerLock {
    /** [season]: kullanıcı başka sezondaysa dolu, aynı sezondaysa yalnızca bölüm söylenir. */
    data class UntilEpisode(val season: Int?, val episode: Int) : SpoilerLock()
    object UntilFinished : SpoilerLock()
}

object SpoilerRules {
    /**
     * Arkadaş bu dizide kullanıcıdan ilerideyse puanı gizlenir. Kullanıcıda olmayan yapımda ve filmde gizlenmez; arkadaşın nerede
     * olduğu bilinmiyorsa (o bilgiyi paylaşmıyorsa) ileride sayılmaz.
     */
    fun lock(own: MediaItem?, friendAt: EpisodeAt?, friendDone: Boolean): SpoilerLock? {
        if (own == null || own.type != MediaType.TV || own.isWatched) return null
        val mine = own.position
        if (friendAt == null) return if (friendDone) SpoilerLock.UntilFinished else null
        if (mine != null && mine >= friendAt) return null
        return SpoilerLock.UntilEpisode(friendAt.season.takeIf { it != (mine?.season ?: 1) }, friendAt.episode)
    }
}

/** İki kişinin aynı dizideki uzaklığı. */
sealed class Distance {
    object Same : Distance()
    data class Episodes(val ahead: Int) : Distance()
    data class Seasons(val ahead: Int) : Distance()

    companion object {
        /** Arkadaş ilerideyse artı, gerideyse eksi. */
        fun between(mine: EpisodeAt, friend: EpisodeAt): Distance = when {
            mine == friend -> Same
            mine.season == friend.season -> Episodes(friend.episode - mine.episode)
            else -> Seasons(friend.season - mine.season)
        }
    }
}
