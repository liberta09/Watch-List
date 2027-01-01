package com.kaan.watchlist.data.api

import com.google.gson.annotations.SerializedName
import com.kaan.watchlist.domain.model.AlarmFetch
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PersonCredit
import com.kaan.watchlist.domain.model.PersonInfo
import com.kaan.watchlist.domain.model.PersonRules
import com.kaan.watchlist.domain.model.SeasonDate
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface TmdbApi {
    @GET("3/movie/popular")
    suspend fun getPopularMovies(
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("3/tv/popular")
    suspend fun getPopularTvShows(
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("3/search/multi")
    suspend fun searchMulti(
        @Query("api_key") apiKey: String,
        @Query("query") query: String,
        @Query("language") language: String = "tr-TR",
        @Query("page") page: Int = 1
    ): TmdbResponse

    @GET("3/trending/all/week")
    suspend fun getTrendingWeek(
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR"
    ): TmdbResponse

    @GET("3/movie/now_playing")
    suspend fun getNowPlayingMovies(
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("region") region: String = "TR"
    ): TmdbResponse

    @GET("3/movie/upcoming")
    suspend fun getUpcomingMovies(
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("region") region: String = "TR"
    ): TmdbResponse

    @GET("3/discover/movie")
    suspend fun discoverMovies(
        @Query("api_key") apiKey: String,
        @Query("language") language: String,
        @Query("page") page: Int,
        @Query("primary_release_date.lte") until: String,
        @Query("with_runtime.lte") maxMinutes: Int?,
        /** Süresi bilinmeyenler (0) elensin. */
        @Query("with_runtime.gte") minMinutes: Int?,
        /** "8|119": bunlardan herhangi biri. */
        @Query("with_watch_providers") providers: String?,
        @Query("with_watch_monetization_types") monetization: String?,
        @Query("without_genres") withoutGenres: String?,
        @Query("vote_count.gte") minVotes: Int,
        @Query("watch_region") watchRegion: String = "TR",
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET("3/discover/tv")
    suspend fun discoverTvShows(
        @Query("api_key") apiKey: String,
        @Query("language") language: String,
        @Query("page") page: Int,
        @Query("first_air_date.lte") until: String,
        @Query("with_runtime.lte") maxMinutes: Int?,
        /** Süresi bilinmeyenler (0) elensin. */
        @Query("with_runtime.gte") minMinutes: Int?,
        /** "8|119": bunlardan herhangi biri. */
        @Query("with_watch_providers") providers: String?,
        @Query("with_watch_monetization_types") monetization: String?,
        @Query("without_genres") withoutGenres: String?,
        @Query("vote_count.gte") minVotes: Int,
        @Query("watch_region") watchRegion: String = "TR",
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbResponse

    @GET("3/movie/{movie_id}/recommendations")
    suspend fun getMovieRecommendations(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR"
    ): TmdbResponse

    @GET("3/tv/{tv_id}/recommendations")
    suspend fun getTvRecommendations(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR"
    ): TmdbResponse

    @GET("3/movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("append_to_response") append: String = "credits,videos,release_dates"
    ): MediaDetailsDto

    @GET("3/tv/{tv_id}")
    suspend fun getTvDetails(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR",
        @Query("append_to_response") append: String = "credits,videos"
    ): MediaDetailsDto

    @GET("3/movie/{movie_id}/videos")
    suspend fun getMovieVideos(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): VideoResponseDto

    @GET("3/tv/{tv_id}/videos")
    suspend fun getTvVideos(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): VideoResponseDto

    @GET("3/movie/{movie_id}/watch/providers")
    suspend fun getMovieWatchProviders(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String
    ): WatchProviderResponseDto

    @GET("3/tv/{tv_id}/watch/providers")
    suspend fun getTvWatchProviders(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String
    ): WatchProviderResponseDto

    @GET("3/tv/{tv_id}/season/{season_number}")
    suspend fun getTvSeasonDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "tr-TR"
    ): TvSeasonResponseDto

    @GET("3/person/{person_id}")
    suspend fun getPerson(
        @Path("person_id") personId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String,
        @Query("append_to_response") append: String = "combined_credits"
    ): PersonDto
}

data class TmdbResponse(
    @SerializedName("results") val results: List<MediaDto>,
    @SerializedName("total_pages") val totalPages: Int? = null
)

data class MediaDto(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("media_type") val mediaType: String?,
    @SerializedName("vote_average") val voteAverage: Double?
)

data class MediaDetailsDto(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("original_title") val originalTitle: String?,
    @SerializedName("original_name") val originalName: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("vote_average") val voteAverage: Double?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("episode_run_time") val episodeRunTime: List<Int>?,
    @SerializedName("genres") val genres: List<GenreDto>?,
    @SerializedName("production_countries") val productionCountries: List<CountryDto>?,
    @SerializedName("number_of_seasons") val numberOfSeasons: Int?,
    @SerializedName("number_of_episodes") val numberOfEpisodes: Int?,
    @SerializedName("status") val status: String?,
    @SerializedName("next_episode_to_air") val nextEpisodeToAir: EpisodeAirDto?,
    @SerializedName("last_episode_to_air") val lastEpisodeToAir: EpisodeAirDto?,
    @SerializedName("credits") val credits: CreditsDto?,
    @SerializedName("videos") val videos: VideoResponseDto?,
    @SerializedName("seasons") val seasons: List<SeasonDto>?,
    @SerializedName("release_dates") val releaseDates: ReleaseDatesDto?
)

data class SeasonDto(
    @SerializedName("season_number") val number: Int?,
    @SerializedName("air_date") val airDate: String?
)

data class ReleaseDatesDto(@SerializedName("results") val results: List<CountryReleasesDto>?)
data class CountryReleasesDto(
    @SerializedName("iso_3166_1") val country: String?,
    @SerializedName("release_dates") val dates: List<ReleaseDto>?
)
data class ReleaseDto(@SerializedName("release_date") val date: String?, @SerializedName("type") val type: Int?)

/** Alarm için gereken tarihler. Filmde Türkiye'deki sinema tarihi (2: sınırlı, 3: genel vizyon) önce gelir. */
fun MediaDetailsDto.alarmFetch(type: MediaType): AlarmFetch {
    if (type == MediaType.MOVIE) {
        val turkey = releaseDates?.results?.firstOrNull { it.country == "TR" }?.dates.orEmpty()
            .filter { it.type == 2 || it.type == 3 }.mapNotNull { it.date?.take(10) }
        return AlarmFetch(AlarmInfo(release = AlarmRules.releaseDate(turkey, releaseDate), status = status))
    }
    fun airing(episode: EpisodeAirDto?) = AlarmRules.airing(episode?.seasonNumber, episode?.episodeNumber, episode?.airDate)
    return AlarmFetch(
        info = AlarmInfo(next = airing(nextEpisodeToAir), last = airing(lastEpisodeToAir), status = status),
        seasons = seasons.orEmpty().mapNotNull { season -> season.number?.let { SeasonDate(it, season.airDate?.ifBlank { null }) } }
    )
}

data class EpisodeAirDto(
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("season_number") val seasonNumber: Int?,
    @SerializedName("episode_number") val episodeNumber: Int?,
    @SerializedName("name") val name: String?
)

data class GenreDto(@SerializedName("name") val name: String?)
data class CountryDto(@SerializedName("name") val name: String?)
data class CreditsDto(
    @SerializedName("cast") val cast: List<CastDto>?,
    @SerializedName("crew") val crew: List<CrewDto>?
)
data class CastDto(
    @SerializedName("id") val id: Int?,
    @SerializedName("name") val name: String?,
    @SerializedName("character") val character: String?,
    @SerializedName("profile_path") val profilePath: String?
)
data class CrewDto(@SerializedName("name") val name: String?, @SerializedName("job") val job: String?)

data class VideoResponseDto(
    @SerializedName("results") val results: List<VideoDto>?
)

data class VideoDto(
    @SerializedName("type") val type: String?,
    @SerializedName("site") val site: String?,
    @SerializedName("key") val key: String?,
    @SerializedName("official") val official: Boolean?
)

data class WatchProviderResponseDto(
    @SerializedName("results") val results: Map<String, WatchProviderCountryDto>?
)

data class WatchProviderCountryDto(
    @SerializedName("link") val link: String?,
    @SerializedName("flatrate") val flatrate: List<WatchProviderItemDto>?,
    @SerializedName("rent") val rent: List<WatchProviderItemDto>?,
    @SerializedName("buy") val buy: List<WatchProviderItemDto>?
)

data class WatchProviderItemDto(
    @SerializedName("provider_id") val providerId: Int?,
    @SerializedName("provider_name") val providerName: String?,
    @SerializedName("logo_path") val logoPath: String?
)

data class TvSeasonResponseDto(
    @SerializedName("season_number") val seasonNumber: Int?,
    @SerializedName("name") val name: String?,
    @SerializedName("episodes") val episodes: List<EpisodeDto>?
)

data class EpisodeDto(
    @SerializedName("episode_number") val episodeNumber: Int?,
    @SerializedName("name") val name: String?,
    @SerializedName("air_date") val airDate: String?,
    @SerializedName("runtime") val runtime: Int?,
    @SerializedName("still_path") val stillPath: String?
)

data class PersonDto(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String?,
    @SerializedName("profile_path") val profilePath: String?,
    @SerializedName("birthday") val birthday: String?,
    @SerializedName("deathday") val deathday: String?,
    @SerializedName("combined_credits") val credits: PersonCreditsDto?
)

data class PersonCreditsDto(@SerializedName("cast") val cast: List<PersonCreditDto>?)

data class PersonCreditDto(
    @SerializedName("id") val id: Int?,
    @SerializedName("media_type") val mediaType: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("name") val name: String?,
    @SerializedName("character") val character: String?,
    @SerializedName("poster_path") val posterPath: String?,
    @SerializedName("backdrop_path") val backdropPath: String?,
    @SerializedName("release_date") val releaseDate: String?,
    @SerializedName("first_air_date") val firstAirDate: String?,
    @SerializedName("overview") val overview: String?,
    @SerializedName("vote_average") val voteAverage: Double?,
    @SerializedName("vote_count") val voteCount: Int?,
    @SerializedName("popularity") val popularity: Double?,
    @SerializedName("adult") val adult: Boolean?,
    @SerializedName("genre_ids") val genreIds: List<Int>?
)

/** Yapımları elenmiş ve tekilleştirilmiş kişi. Yapım listesi gelmediyse null. */
fun PersonDto.toInfo(): PersonInfo? {
    val cast = credits?.cast ?: return null
    return PersonInfo(
        id, name.orEmpty(), profilePath, birthday?.ifBlank { null }, deathday?.ifBlank { null },
        PersonRules.titles(cast.mapNotNull { dto ->
            val type = when (dto.mediaType) {
                "movie" -> MediaType.MOVIE
                "tv" -> MediaType.TV
                else -> return@mapNotNull null
            }
            PersonCredit(
                id = dto.id ?: return@mapNotNull null, type = type, title = (dto.title ?: dto.name).orEmpty(), role = dto.character.orEmpty(),
                posterPath = dto.posterPath, backdropPath = dto.backdropPath, date = (if (type == MediaType.MOVIE) dto.releaseDate else dto.firstAirDate)?.takeIf { Days.parse(it) != null },
                overview = dto.overview.orEmpty(), voteAverage = dto.voteAverage, votes = dto.voteCount ?: 0, popularity = dto.popularity ?: 0.0,
                adult = dto.adult == true, genreIds = dto.genreIds.orEmpty()
            )
        })
    )
}
