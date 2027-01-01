package com.kaan.watchlist.util

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.data.api.TmdbApi
import com.kaan.watchlist.data.api.alarmFetch
import com.kaan.watchlist.data.api.toInfo
import com.kaan.watchlist.data.repository.AlarmRecords
import com.kaan.watchlist.data.repository.DeletionGuard
import com.kaan.watchlist.data.repository.LocalOwnerRules
import com.kaan.watchlist.data.repository.PeopleStore
import com.kaan.watchlist.domain.model.Airing
import com.kaan.watchlist.domain.model.AlarmDecision
import com.kaan.watchlist.domain.model.AlarmFetch
import com.kaan.watchlist.domain.model.AlarmMemory
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.PersonAlarmRules
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.sanitized
import com.kaan.watchlist.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Günde bir kez, bildirim saatinde. Widget'taki gün sayıları da bununla yenilenir; bildirimler kapalıyken de çalışır. */
class AlarmWorker(private val context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Önce sıradaki iş planlanır; kontrol yarıda kalsa da zincir kopmaz.
        val planned = plan()
        try {
            // Gecikmeli işi sistem geç devralabilir; internet o zamana kadar kapalıysa kontrol gecikmesiz bir işe bırakılır.
            val scheduled = inputData.getLong(TARGET, 0)
            if (scheduled != 0L && !awaitNetwork(context, 2_000)) AlarmScheduler.checkNow(context, scheduled)
            else AlarmCheck(context).run(maxOf(scheduled, inputData.getLong(CHECK, 0)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Alarm", "Alarm kontrolü tamamlanamadı", e)
        }
        if (!planned) plan()
        WidgetUpdater.requestUpdate(context)
        return Result.success()
    }

    private fun plan(): Boolean = try {
        AlarmScheduler.ensure(context, running = inputData.getLong(TARGET, 0))
        true
    } catch (e: Exception) {
        Log.e("Alarm", "Sıradaki kontrol planlanamadı", e)
        false
    }

    companion object {
        /** Günlük işin zamanı. */
        const val TARGET = "target"
        /** Günlük işin yerine hemen başlatılan kontrolün ait olduğu zaman. */
        const val CHECK = "check"
    }
}

/** "Yarın hatırlat" ile ertelenen tek bildirim. */
class AlarmReminderWorker(private val context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
        val owner = inputData.getString(OWNER)
        // Bu arada hesap değiştiyse, alarm kaldırıldıysa veya bildirimler kapandıysa gösterilmez.
        if (owner != prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) || inputData.getString(KEY) !in savedAlarms(prefs)) return Result.success()
        if (!prefs.getBoolean("notifications_enabled", true) || !AlarmNotifier.canNotify(context)) return Result.success()
        awaitNetwork(context)
        try {
            AlarmNotifier.post(context, Gson().fromJson(inputData.getString(NOTICE), AlarmNotice::class.java), grouped = false, reminder = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Alarm", "Hatırlatma gösterilemedi", e)
        }
        return Result.success()
    }

    companion object {
        const val OWNER = "owner"
        const val KEY = "key"
        const val NOTICE = "notice"
    }
}

/**
 * Uygulama arka planda beklerken WorkManager işi o süreçte hemen başlatır; Android 15 ise arka plandaki sürecin
 * internetini, sistem işi üstlenene kadar keser. Bağlantı yoksa beklenmez. Süre dolduğunda hâlâ kesikse false.
 */
private suspend fun awaitNetwork(context: Context, limitMs: Long = NETWORK_WAIT_MS): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    @Suppress("DEPRECATION")
    if (manager.allNetworks.none { manager.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }) return true
    val open = CompletableDeferred<Unit>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) open.complete(Unit)
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            if (!blocked) open.complete(Unit)
        }
    }
    try {
        manager.registerDefaultNetworkCallback(callback)
    } catch (e: RuntimeException) {
        return true
    }
    return try {
        withTimeoutOrNull(limitMs) { open.await() } != null
    } finally {
        manager.unregisterNetworkCallback(callback)
    }
}

private const val NETWORK_WAIT_MS = 60_000L

private fun savedAlarms(prefs: SharedPreferences): Map<String, MediaAlarm> =
    AlarmRecords.fromJson(Gson().fromJson(prefs.getString(LocalOwnerRules.KEY_ALARMS, null), JsonElement::class.java))

/** Alarm kurulu yapımları kontrol edip bildirimlerini gösterir. Yalnızca cihazdaki kayıtları okur; hesaba yazmaz. */
class AlarmCheck(private val context: Context) {
    private val prefs = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val api: TmdbApi = Retrofit.Builder()
        .baseUrl("https://api.themoviedb.org/")
        .client(OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(TmdbApi::class.java)
    private val language = if (AlarmText.locale(AlarmText.localized(context)).language == "tr") "tr-TR" else "en-US"

    private val permits = Semaphore(PARALLEL)
    private val resumeAt = AtomicLong(0)
    private val failures = AtomicInteger(0)

    /**
     * Elle başlatılan kontrol günlük işle çakışırsa aynı bildirim iki kez gitmesin. [target]: günlük kontrolün zamanı,
     * elle başlatılanda 0; aynı zaman için bir kez çalışır.
     */
    suspend fun run(target: Long) = lock.withLock {
        if (target != 0L && prefs.getLong(LAST_CHECK, 0) == target) return@withLock
        check()
        if (target != 0L) prefs.edit().putLong(LAST_CHECK, target).apply()
        // Oyuncular en son ve ayrı: buradaki hata yapım alarmlarını etkilemez.
        try {
            checkPeople()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Alarm", "Oyuncu kontrolü tamamlanamadı", e)
        }
    }

    /** Alarm kurulan oyuncuların yeni duyurulan yapımları. Bildirim gösterilemiyorsa bilinenler değişmez; haber izin gelince kaybolmasın. */
    private suspend fun checkPeople() {
        val owner = prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) ?: return
        if (!prefs.getBoolean("notifications_enabled", true) || DeletionGuard.isBlocked(prefs, owner)) return
        val people = PeopleStore.saved(prefs, owner)
        if (people.isEmpty()) return

        awaitNetwork(context)
        val canNotify = AlarmNotifier.canNotify(context)
        val today = AlarmTime.today()
        var shown = 0
        for (chunk in people.chunked(PEOPLE_PARALLEL)) {
            val fetched = coroutineScope {
                chunk.map { person -> async { person to request { api.getPerson(person.id, BuildConfig.TMDB_API_KEY, language) }?.toInfo() } }.awaitAll()
            }
            for ((person, info) in fetched) {
                if (info == null) continue
                val decision = PersonAlarmRules.decide(info.titles, person.at, KnownTitlesStore.read(prefs, owner)[person.id], today)
                if (decision.news.isNotEmpty() && !canNotify) continue
                // Kontrol sürerken hesap değiştiyse veya alarm kaldırıldıysa bildirim gösterilmez.
                if (!isOwner(owner)) return
                if (PeopleStore.saved(prefs, owner).none { it.id == person.id && it.at == person.at }) continue
                if (decision.news.isNotEmpty()) {
                    AlarmNotifier.postPerson(context, person, decision.news)
                    shown++
                }
                KnownTitlesStore.update(prefs, owner) { it + (person.id to decision.known) }
            }
        }
        Log.i("Alarm", "Oyuncu kontrolü: ${people.size} oyuncu, $shown bildirim")
    }

    private suspend fun check() {
        val owner = prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) ?: return
        if (!prefs.getBoolean("notifications_enabled", true) || DeletionGuard.isBlocked(prefs, owner)) return
        val today = AlarmTime.today()
        val memories = AlarmStore.read(prefs, owner)
        val alarms = savedAlarms(prefs).values.filterNot { alarm ->
            // Çıkışının üzerinden üç gün geçmiş film artık kontrol edilmez.
            val release = (memories[alarm.key]?.info ?: alarm.known).release
            alarm.type == MediaType.MOVIE && (Days.until(release, today) ?: 0) < -AlarmRules.LATE_DAYS
        }
        if (alarms.isEmpty()) return

        awaitNetwork(context)
        val canNotify = AlarmNotifier.canNotify(context)
        val items = savedItems(LocalOwnerRules.KEY_MY_LIST) + savedItems(LocalOwnerRules.KEY_FAVORITES)
        val oldKeys = prefs.getStringSet("notified_keys", null).orEmpty()

        // Süre dolarsa yetişmeyenler için son bilinen tarih kullanılır.
        val fetched = ConcurrentHashMap<String, Fetched>()
        withTimeoutOrNull(FETCH_LIMIT_MS) {
            coroutineScope {
                alarms.map { alarm -> async { permits.withPermit { fetch(alarm, memories[alarm.key], today) }?.let { fetched[alarm.key] = it } } }.awaitAll()
            }
        }

        val due = mutableListOf<Pair<AlarmNotice, AlarmDecision>>()
        val quiet = mutableMapOf<String, AlarmMemory>()
        for (alarm in alarms) {
            val result = fetched[alarm.key]
            val memory = memories[alarm.key]
            if (!canNotify) {
                // Bildirim gösterilemiyorsa yalnızca tarih yenilenir; duyurular izin gelince kaybolmasın.
                if (result != null) quiet[alarm.key] = AlarmRules.memoryFor(alarm, memory, today).copy(info = result.fetch.info)
                continue
            }
            val item = items.findMedia(alarm.id, alarm.type)
            val decision = AlarmRules.decide(alarm, result?.fetch, memory, today, item?.watchedEpisodes?.keys.orEmpty(), item?.isWatched == true, oldKeys)
            if (decision.events.isEmpty()) quiet[alarm.key] = decision.memory
            else due += AlarmNotice(alarm.type, alarm.id, result?.name ?: alarm.title, result?.posterPath ?: alarm.posterPath, decision.events) to decision
        }
        if (!isOwner(owner)) return
        AlarmStore.update(prefs, owner) { it + quiet }

        val grouped = due.size > GROUP_AFTER
        val shown = mutableListOf<AlarmNotice>()
        // Başlık önce gösterilir: Android uygulama başına 50 bildirimden sonrasını kabul etmez. Tek tek gösterilmeyenler de sayısında vardır.
        if (grouped) AlarmNotifier.postSummary(context, due.map { it.first })
        for ((notice, decision) in due) {
            val key = MediaAlarm.keyOf(notice.type, notice.id)
            // Kontrol sürerken hesap değiştiyse veya alarm kaldırıldıysa bildirim gösterilmez.
            if (!isOwner(owner)) return
            if (key !in savedAlarms(prefs)) continue
            if (shown.size < MAX_SHOWN) AlarmNotifier.post(context, notice, grouped)
            AlarmStore.update(prefs, owner) { it + (key to AlarmRules.markSent(decision.memory, decision.events)) }
            shown += notice
        }
        Log.i("Alarm", "Kontrol: ${alarms.size} alarm, ${fetched.size} yenilendi, ${shown.size} bildirim")
    }

    private fun isOwner(owner: String) = prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) == owner && !DeletionGuard.isBlocked(prefs, owner)

    private fun savedItems(key: String): List<MediaItem> = try {
        val items: List<MediaItem>? = gson.fromJson(prefs.getString(key, null), object : TypeToken<List<MediaItem>>() {}.type)
        items.orEmpty().map { it.sanitized() }
    } catch (e: Exception) {
        emptyList()
    }

    private class Fetched(val fetch: AlarmFetch, val name: String?, val posterPath: String?)

    /** İnternet yoksa veya TMDB yanıt vermiyorsa null. */
    private suspend fun fetch(alarm: MediaAlarm, memory: AlarmMemory?, today: String): Fetched? {
        val key = BuildConfig.TMDB_API_KEY
        val details = request {
            if (alarm.type == MediaType.MOVIE) api.getMovieDetails(alarm.id, key, language, append = "release_dates")
            else api.getTvDetails(alarm.id, key, language, append = "")
        } ?: return null
        val base = details.alarmFetch(alarm.type)
        val episodes = AlarmRules.seasonsToFetch(alarm, base.info, AlarmRules.memoryFor(alarm, memory, today), today).mapNotNull { season ->
            val list = request { api.getTvSeasonDetails(alarm.id, season, key, language) }?.episodes ?: return@mapNotNull null
            season to list.mapNotNull { episode -> episode.episodeNumber?.let { Airing(season, it, episode.airDate) } }
        }.toMap()
        return Fetched(base.copy(episodes = episodes), details.title ?: details.name, details.posterPath)
    }

    /** 429 yanıtında bütün istekler TMDB'nin istediği kadar bekler. Art arda bağlantı hatasında internet yok sayılır. */
    private suspend fun <T> request(call: suspend () -> T): T? {
        repeat(4) { attempt ->
            if (failures.get() >= OFFLINE_AFTER) return null
            (resumeAt.get() - System.currentTimeMillis()).takeIf { it > 0 }?.let { delay(it) }
            try {
                return call().also { failures.set(0) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.code() != 429) return null
                val seconds = e.response()?.headers()?.get("Retry-After")?.toLongOrNull()?.coerceIn(1, 60) ?: (2L shl attempt)
                resumeAt.set(System.currentTimeMillis() + seconds * 1000)
            } catch (e: IOException) {
                failures.incrementAndGet()
                return null
            } catch (e: Exception) {
                Log.e("Alarm", "TMDB yanıtı okunamadı", e)
                return null
            }
        }
        return null
    }

    private companion object {
        val lock = Mutex()
        const val LAST_CHECK = "alarm_last_check"
        const val PARALLEL = 5
        const val PEOPLE_PARALLEL = 4
        const val GROUP_AFTER = 4
        const val MAX_SHOWN = 40
        const val OFFLINE_AFTER = 5
        const val FETCH_LIMIT_MS = 5 * 60_000L
    }
}
