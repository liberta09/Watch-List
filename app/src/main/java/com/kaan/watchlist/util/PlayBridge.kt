package com.kaan.watchlist.util

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import java.security.MessageDigest
import kotlin.math.roundToInt

/** Play'de yarım kalan içerik (`content://com.kaan.play.watched/progress`). Yalnızca gösterilir, hiçbir yere yazılmaz. */
data class PlayProgressItem(
    val type: String,     // "movie" or "tv"
    val tmdbId: Int,
    val season: Int,
    val episode: Int,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val title: String,
    val posterPath: String?
) {
    val percent: Int get() = PlayProgressRules.percent(positionMs, durationMs)
    val mediaType: MediaType get() = if (type == "movie") MediaType.MOVIE else MediaType.TV
    val posterUrl: String get() = if (posterPath != null) "https://image.tmdb.org/t/p/w342$posterPath" else ""
}

/** Play'deki favori (`content://com.kaan.play.watched/favorites`). */
data class PlayFavoriteItem(
    val type: String,     // "movie" or "tv"
    val tmdbId: Int,
    val addedAt: Long,
    val title: String,
    val posterPath: String?
)

/** Android'siz: Play'den gelen yarım kalan satırların temizliği. */
object PlayProgressRules {
    const val MAX_ITEMS = 20

    /**
     * Geçerli satırlar: tür movie/tv, TMDB kimliği > 0, süre biliniyor, konum 0 ile süre arasında, başlık boş değil.
     * Afiş yalnızca TMDB yolu (`/…`). Tür + kimlik başına bir satır (en yeni), yeni önce, en çok [MAX_ITEMS].
     */
    fun sanitize(rows: List<PlayProgressItem>): List<PlayProgressItem> =
        rows.asSequence()
            .mapNotNull { row ->
                val type = row.type.trim().lowercase()
                if (type != "movie" && type != "tv") return@mapNotNull null
                if (row.tmdbId <= 0 || row.durationMs <= 0 || row.positionMs <= 0 || row.positionMs >= row.durationMs) return@mapNotNull null
                val title = row.title.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                row.copy(
                    type = type,
                    title = title,
                    season = if (type == "movie") 0 else row.season.coerceAtLeast(0),
                    episode = if (type == "movie") 0 else row.episode.coerceAtLeast(0),
                    posterPath = tmdbPosterPath(row.posterPath)
                )
            }
            .sortedByDescending { it.updatedAt }
            .distinctBy { it.type to it.tmdbId }
            .take(MAX_ITEMS)
            .toList()

    /** İzlenen yüzde, 1–99'a sıkıştırılmış (yarım kalan içerik hiçbir zaman %0 ya da %100 görünmez). */
    fun percent(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0) return 0
        return (positionMs.toDouble() * 100.0 / durationMs.toDouble()).roundToInt().coerceIn(1, 99)
    }

    /** Play'de açma bağlantısı: dizide sezon/bölüm de verilir (Play Detay'ı o bölüme götürür). */
    fun playLink(item: PlayProgressItem): String? =
        if (item.type == "tv") PlayLink.build("tv", item.tmdbId, item.season, item.episode)
        else PlayLink.build("movie", item.tmdbId)

    fun tmdbPosterPath(value: String?): String? =
        value?.trim()?.takeIf { it.startsWith("/") && !it.startsWith("//") && it.length > 1 }
}

data class PlayFavoritesPayload(
    val playFavorites: List<PlayFavoriteItem>,
    val fetchedTmdbItems: Map<Pair<Int, MediaType>, MediaItem>
)

data class PlayFavoritesResult(
    val updatedMyList: List<MediaItem>,
    val updatedFavorites: List<MediaItem>,
    val addedCount: Int,
    val processedKeysToSave: List<Pair<String, Long>>
)

/**
 * Play favorilerini Watch List favorilerine YALNIZCA EKLER (hiçbir şey çıkarılmaz). İzlenenler senkronuyla aynı düzen:
 * hazırlık (ağ) + güncel liste üzerinde uygulama, id + tür eşleştirmesi, işlendi kaydı. Elle çıkarılan favori geri
 * eklenmez: çıkarma anı [markRemoved] ile kaydedilir; Play'deki favorinin eklenme zamanı bu kayıttan yeni değilse atlanır.
 */
object PlayFavoritesSync {

    fun buildKey(type: String, tmdbId: Int): String =
        if (type.equals("movie", ignoreCase = true)) "fav_movie_$tmdbId" else "fav_tv_$tmdbId"

    fun buildKey(type: MediaType, tmdbId: Int): String =
        if (type == MediaType.MOVIE) "fav_movie_$tmdbId" else "fav_tv_$tmdbId"

    /** Kullanıcı Watch List'te favoriden çıkardı: o andan eski Play favorisi bir daha eklenmez. */
    fun markRemoved(storage: PlaySyncStorage, type: MediaType, tmdbId: Int, now: Long = System.currentTimeMillis()) {
        storage.putLong(buildKey(type, tmdbId), now)
    }

    private fun mediaType(type: String): MediaType? = when (type.trim().lowercase()) {
        "movie" -> MediaType.MOVIE
        "tv" -> MediaType.TV
        else -> null
    }

    suspend fun preparePayload(
        playFavorites: List<PlayFavoriteItem>,
        myList: List<MediaItem>,
        favorites: List<MediaItem>,
        storage: PlaySyncStorage,
        fetchTmdbMediaItem: suspend (tmdbId: Int, type: MediaType) -> MediaItem?
    ): PlayFavoritesPayload {
        val pending = mutableListOf<PlayFavoriteItem>()
        val fetched = mutableMapOf<Pair<Int, MediaType>, MediaItem>()

        for (fav in playFavorites) {
            val type = mediaType(fav.type) ?: continue
            val id = fav.tmdbId
            if (id <= 0) continue
            if (fav.addedAt <= storage.getLong(buildKey(type, id), 0L)) continue

            // Watch List favorileri id ile eşleşir: aynı id başka türle varsa dokunulmaz.
            if (favorites.any { it.id == id && it.type != type }) continue
            if (favorites.any { it.id == id && it.type == type }) {
                pending.add(fav) // zaten favori: yalnızca işlendi kaydı
                continue
            }
            if (myList.any { it.id == id && it.type != type }) continue
            if (myList.any { it.id == id && it.type == type }) {
                pending.add(fav)
                continue
            }
            val cacheKey = id to type
            if (!fetched.containsKey(cacheKey)) {
                val item = try {
                    fetchTmdbMediaItem(id, type)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                }
                if (item != null) {
                    fetched[cacheKey] = item
                    pending.add(fav)
                }
            } else {
                pending.add(fav)
            }
        }
        return PlayFavoritesPayload(pending, fetched)
    }

    fun applyPayload(
        payload: PlayFavoritesPayload,
        latestMyList: List<MediaItem>,
        latestFavorites: List<MediaItem>,
        storage: PlaySyncStorage
    ): PlayFavoritesResult {
        val workingMyList = latestMyList.toMutableList()
        val workingFavorites = latestFavorites.toMutableList()
        val processed = mutableListOf<Pair<String, Long>>()
        var added = 0

        for (fav in payload.playFavorites) {
            val type = mediaType(fav.type) ?: continue
            val id = fav.tmdbId
            val key = buildKey(type, id)
            if (fav.addedAt <= storage.getLong(key, 0L)) continue

            if (workingFavorites.any { it.id == id && it.type != type }) continue
            if (workingFavorites.any { it.id == id && it.type == type }) {
                processed.add(key to fav.addedAt)
                continue
            }
            if (workingMyList.any { it.id == id && it.type != type }) continue

            val listIndex = workingMyList.indexOfFirst { it.id == id && it.type == type }
            val base = if (listIndex != -1) workingMyList[listIndex] else payload.fetchedTmdbItems[id to type] ?: continue

            workingFavorites.add(base.copy(isFavorite = true, addedAt = base.addedAt ?: fav.addedAt))
            if (listIndex != -1) {
                workingMyList[listIndex] = workingMyList[listIndex].copy(isFavorite = true)
            }
            added++
            processed.add(key to fav.addedAt)
        }

        return PlayFavoritesResult(workingMyList, workingFavorites, added, processed)
    }
}

/** Play'in yeni sağlayıcı adreslerini okur; Play'i sunan uygulamanın paket adı + imzası doğrulanır. */
object PlayBridgeClient {
    const val PLAY_PACKAGE = "com.kaan.play"
    private const val AUTHORITY = "com.kaan.play.watched"

    /** Play release imza sertifikasının SHA-256'sı (`apksigner verify --print-certs`, Play 1.4.2). */
    const val PLAY_CERT_SHA256 = "5c7cd2bd91946586d125e59a848544f7db10b42ab0c0d3d6dd30c5b8c4e9f44f"

    /** Okunamazsa (Play yok/eski, imza tutmuyor, izin yok, hata) null. Ana iş parçacığında çağrılmaz. */
    fun queryProgress(context: Context): List<PlayProgressItem>? = query(context, "progress") { c ->
        val type = c.getColumnIndexOrThrow("type")
        val id = c.getColumnIndexOrThrow("tmdb_id")
        val s = c.getColumnIndexOrThrow("season")
        val e = c.getColumnIndexOrThrow("episode")
        val pos = c.getColumnIndexOrThrow("position_ms")
        val dur = c.getColumnIndexOrThrow("duration_ms")
        val at = c.getColumnIndexOrThrow("updated_at")
        val title = c.getColumnIndexOrThrow("title")
        val poster = c.getColumnIndexOrThrow("poster_path")
        val list = mutableListOf<PlayProgressItem>()
        while (c.moveToNext() && list.size < 500) {
            list.add(
                PlayProgressItem(
                    type = c.getString(type) ?: "",
                    tmdbId = c.getInt(id),
                    season = c.getInt(s),
                    episode = c.getInt(e),
                    positionMs = c.getLong(pos),
                    durationMs = c.getLong(dur),
                    updatedAt = c.getLong(at),
                    title = c.getString(title) ?: "",
                    posterPath = c.getString(poster)
                )
            )
        }
        PlayProgressRules.sanitize(list)
    }

    fun queryFavorites(context: Context): List<PlayFavoriteItem>? = query(context, "favorites") { c ->
        val type = c.getColumnIndexOrThrow("type")
        val id = c.getColumnIndexOrThrow("tmdb_id")
        val at = c.getColumnIndexOrThrow("added_at")
        val title = c.getColumnIndexOrThrow("title")
        val poster = c.getColumnIndexOrThrow("poster_path")
        val list = mutableListOf<PlayFavoriteItem>()
        while (c.moveToNext() && list.size < 2000) {
            val t = (c.getString(type) ?: "").lowercase()
            val tmdbId = c.getInt(id)
            if (tmdbId > 0 && (t == "movie" || t == "tv")) {
                list.add(PlayFavoriteItem(t, tmdbId, c.getLong(at), c.getString(title) ?: "", c.getString(poster)))
            }
        }
        list
    }

    private fun <T> query(context: Context, path: String, read: (android.database.Cursor) -> T): T? = try {
        val pm = context.packageManager
        val owner = pm.resolveContentProvider(AUTHORITY, 0)?.packageName
        if (!PlayCallerRules.isTrusted(owner, PLAY_PACKAGE, PLAY_CERT_SHA256) { signerDigests(pm, it) }) {
            null
        } else {
            context.contentResolver.query(Uri.parse("content://$AUTHORITY/$path"), null, null, null, null)?.use(read)
        }
    } catch (e: SecurityException) {
        null
    } catch (e: Exception) {
        null
    }

    @Suppress("DEPRECATION")
    fun signerDigests(pm: PackageManager, packageName: String): List<String>? {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures
        } ?: return null
        return signatures.map { PlayCallerRules.sha256Hex(it.toByteArray()) }
    }
}

/** Android'siz: paket adı + tüm imza sertifikalarının SHA-256'sı beklenen değer mi. */
object PlayCallerRules {
    fun isTrusted(
        packageName: String?,
        expectedPackage: String,
        expectedDigest: String,
        signerDigests: (String) -> Collection<String>?
    ): Boolean {
        if (packageName != expectedPackage) return false
        val digests = runCatching { signerDigests(expectedPackage) }.getOrNull()
        if (digests.isNullOrEmpty()) return false
        val expected = normalize(expectedDigest)
        return digests.all { normalize(it) == expected }
    }

    /** Çağıranın UID'sindeki paketlerden biri beklenen paket ve imzası tutuyor mu (sağlayıcı tarafı). */
    fun isAuthorizedCaller(
        callerPackages: Collection<String>,
        expectedPackage: String,
        expectedDigest: String,
        signerDigests: (String) -> Collection<String>?
    ): Boolean =
        expectedPackage in callerPackages && isTrusted(expectedPackage, expectedPackage, expectedDigest, signerDigests)

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun normalize(value: String): String = value.replace(":", "").trim().lowercase()
}
