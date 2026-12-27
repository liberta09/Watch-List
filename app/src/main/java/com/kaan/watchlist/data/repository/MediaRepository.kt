package com.kaan.watchlist.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.kaan.watchlist.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kaan.watchlist.BuildConfig
import com.kaan.watchlist.data.api.MediaDto
import com.kaan.watchlist.data.api.TvSeasonResponseDto
import com.kaan.watchlist.data.api.VideoDto
import com.kaan.watchlist.data.api.WatchProviderCountryDto
import com.kaan.watchlist.data.api.TmdbApi
import com.kaan.watchlist.domain.model.Announcement
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaListRules
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.OpenShareResult
import com.kaan.watchlist.domain.model.RemovedRecord
import com.kaan.watchlist.domain.model.ShareError
import com.kaan.watchlist.domain.model.ShareFilter
import com.kaan.watchlist.domain.model.ShareResult
import com.kaan.watchlist.domain.model.SharedList
import com.kaan.watchlist.domain.model.SharedListInfo
import com.kaan.watchlist.domain.model.SharedMediaItem
import com.kaan.watchlist.domain.model.UndoRules
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.hasMedia
import com.kaan.watchlist.domain.model.indexOfMedia
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.util.PlayBridgeClient
import com.kaan.watchlist.util.PlayFavoritesSync
import com.kaan.watchlist.util.PlaySyncLoadingGate
import com.kaan.watchlist.util.PlaySyncManager
import com.kaan.watchlist.util.PlaySyncStore
import com.kaan.watchlist.util.PlayWatchedContentProviderClient
import com.kaan.watchlist.util.PrefsPlaySyncStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class MediaRepository(val context: Context) {

    private val tmdbApi: TmdbApi by lazy {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
        }
        
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        Retrofit.Builder()
            .baseUrl("https://api.themoviedb.org/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TmdbApi::class.java)
    }

    private val apiKey = BuildConfig.TMDB_API_KEY
    private val prefs: SharedPreferences = context.getSharedPreferences("watchlist_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val announcementRepository = AnnouncementRepository(context)

    private val genreTranslations = mapOf(
        "Talk" to "Talk Show",
        "Reality" to "Gerçeklik",
        "News" to "Haber",
        "Soap" to "Pembe Dizi",
        "Kids" to "Çocuk",
        "Sci-Fi & Fantasy" to "Bilim Kurgu & Fantastik",
        "Action & Adventure" to "Aksiyon & Macera",
        "War & Politics" to "Savaş & Politika"
    )

    private val currentLanguage: String
        get() {
            val appLocales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
            return if (appLocales.isEmpty) {
                if (java.util.Locale.getDefault().language == "tr") "tr-TR" else "en-US"
            } else {
                if (appLocales.get(0)?.language == "tr") "tr-TR" else "en-US"
            }
        }

    private fun MediaItem.sanitized(): MediaItem {
        val g: List<String>? = genres
        val c: List<String>? = cast
        val pc: List<String>? = productionCountries
        val we: Map<String, Long>? = watchedEpisodes
        val t: String? = title
        val y: String? = year
        val o: String? = overview
        return copy(
            genres = g ?: emptyList(),
            cast = c ?: emptyList(),
            productionCountries = pc ?: emptyList(),
            watchedEpisodes = we ?: emptyMap(),
            title = t ?: "Bilinmeyen",
            year = y ?: "",
            overview = o ?: ""
        )
    }

    private val _myList = MutableStateFlow<List<MediaItem>>(emptyList())
    val myList: StateFlow<List<MediaItem>> = _myList.asStateFlow()

    private val _favorites = MutableStateFlow<List<MediaItem>>(emptyList())
    val favorites: StateFlow<List<MediaItem>> = _favorites.asStateFlow()

    private val _notes = MutableStateFlow<Map<Int, String>>(emptyMap())
    val notes: StateFlow<Map<Int, String>> = _notes.asStateFlow()

    private val _notificationsEnabled = MutableStateFlow(true)
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled.asStateFlow()

    private val _isDataLoaded = MutableStateFlow(false)
    val isDataLoaded: StateFlow<Boolean> = _isDataLoaded.asStateFlow()

    /** [_myList], [_favorites] ve [_notes] içeriğinin sahibi (uid veya "guest"). */
    private var dataOwner: String? = null

    private val _ownerSession = MutableStateFlow(0)
    /** Veri sahibi her değiştiğinde artar; önceki sahip için başlamış işlerin geç sonucu bununla ayıklanır. */
    val ownerSession: StateFlow<Int> = _ownerSession.asStateFlow()

    private val _guestMergePrompt = MutableStateFlow(false)
    val guestMergePrompt: StateFlow<Boolean> = _guestMergePrompt.asStateFlow()

    private val _guestNoteVisible = MutableStateFlow(false)
    /** Giriş ve kayıt ekranındaki "Listen bu cihazda duruyor" notu. */
    val guestNoteVisible: StateFlow<Boolean> = _guestNoteVisible.asStateFlow()

    private val _guestAddVisible = MutableStateFlow(false)
    /** Ayarlar > Hesap içindeki "Cihazdaki misafir listesini ekle" satırı. */
    val guestAddVisible: StateFlow<Boolean> = _guestAddVisible.asStateFlow()

    val playSyncStorage get() = PrefsPlaySyncStorage(context, dataOwner ?: LocalOwnerRules.GUEST)

    var isLoggedIn: Boolean
        get() = prefs.getBoolean("is_logged_in", false)
        set(value) = prefs.edit().putBoolean("is_logged_in", value).apply()

    private val db get() = FirebaseDatabase.getInstance()
    private val auth get() = FirebaseAuth.getInstance()

    private var authListener: FirebaseAuth.AuthStateListener? = null
    private var activeUid: String? = null

    private var myListListener: ValueEventListener? = null
    private var favsListener: ValueEventListener? = null
    private var notesListener: ValueEventListener? = null

    private var myListLoaded = false
    private var favsLoaded = false
    private var notesLoaded = false
    private var allCloudLoaded = false

    private fun resetLoadedState() {
        myListLoaded = false
        favsLoaded = false
        notesLoaded = false
        allCloudLoaded = false
        _guestMergePrompt.value = false
        _guestAddVisible.value = false
        _isDataLoaded.value = false
    }

    private fun checkLoaded() {
        val isLoggedInUser = activeUid != null
        if (PlaySyncLoadingGate.isDataReady(isLoggedInUser, myListLoaded, favsLoaded)) {
            _isDataLoaded.value = true
        }
        val uid = activeUid
        if (uid != null && !allCloudLoaded && myListLoaded && favsLoaded && notesLoaded) {
            allCloudLoaded = true
            prefs.edit().putString(LocalOwnerRules.cloudSyncedKey(uid), "true").apply()
            _guestMergePrompt.value = !prefs.getBoolean(guestDeclinedKey(uid), false) && !pendingGuestData().isEmpty
            refreshGuestVisibility()
        } else if (uid == null) {
            refreshGuestVisibility()
        }
    }

    private fun refreshGuestVisibility() {
        val signedIn = dataOwner != null && dataOwner != LocalOwnerRules.GUEST
        val pending = pendingGuestData()
        _guestNoteVisible.value = GuestMergeRules.isLoginNoteVisible(signedIn, pending)
        _guestAddVisible.value = GuestMergeRules.isSettingsRowVisible(signedIn, allCloudLoaded, pending)
    }

    private fun isCloudSynced(uid: String): Boolean =
        prefs.getString(LocalOwnerRules.cloudSyncedKey(uid), null) != null

    private fun isLocalOwner(uid: String): Boolean =
        dataOwner == uid && prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) == uid

    /**
     * Yerel veriyi [uid] hesabına (null: misafir) geçirir: etkin kopya eski sahibin yedeğine yazılır, yeni sahibin
     * yedeği yüklenir. Firebase dinleyicileri bağlanmadan önce çağrılır.
     */
    private fun switchOwner(uid: String?) {
        val newOwner = LocalOwnerRules.ownerOf(uid)
        val previousOwner = dataOwner
        synchronized(ownerLock) {
            if (!prefs.contains(LocalOwnerRules.KEY_LOCAL_OWNER)) {
                PrefsPlaySyncStorage.adoptLegacyRecords(context, newOwner)
                TraktRepository.adoptLegacyConnection(context, newOwner)
            }
            val plan = LocalOwnerRules.switchPlan({ prefs.getString(it, null) }, newOwner)
            if (plan.isNotEmpty()) {
                // Yedek, etkin kopya ve sahip tek seferde yazılır; yarım geçiş olmaz.
                prefs.edit().apply { plan.forEach { (key, value) -> putString(key, value) } }.commit()
            }
            dataOwner = newOwner
            loadLocalData()
        }
        TraktRepository(context, this).disconnectIfOtherAccount(uid)
        if (previousOwner != null && previousOwner != newOwner) {
            _ownerSession.value++
            com.kaan.watchlist.widget.WidgetUpdater.requestUpdate(context)
            // Hesap kapalıyken bekleyen Trakt gönderimleri, sahibi geri gelince sürer.
            val traktRepo = TraktRepository(context, this)
            if (traktRepo.isConnected() && traktRepo.isAutoPushEnabled()) {
                com.kaan.watchlist.util.TraktSyncWorker.enqueue(context)
            }
        }
    }

    private fun guestDeclinedKey(uid: String) = "guest_merge_declined_$uid"

    private fun guestData(): OwnerData =
        // Misafir etkin sahipken verisi yedekte değil, etkin kopyadadır.
        if (dataOwner == LocalOwnerRules.GUEST) OwnerData(_myList.value, _favorites.value, _notes.value) else guestBackup()

    private fun guestBackup(): OwnerData = try {
        val listType = object : TypeToken<List<MediaItem>>() {}.type
        val notesType = object : TypeToken<Map<Int, String>>() {}.type
        fun read(key: String) = prefs.getString(LocalOwnerRules.backupKey(key, LocalOwnerRules.GUEST), null)
        val list: List<MediaItem>? = gson.fromJson(read(LocalOwnerRules.KEY_MY_LIST), listType)
        val favs: List<MediaItem>? = gson.fromJson(read(LocalOwnerRules.KEY_FAVORITES), listType)
        val guestNotes: Map<Int, String>? = gson.fromJson(read(LocalOwnerRules.KEY_NOTES), notesType)
        OwnerData(
            list.orEmpty().map { it.sanitized() },
            favs.orEmpty().map { it.sanitized() },
            guestNotes.orEmpty()
        )
    } catch (e: Exception) {
        Log.e("MediaRepository", "Misafir verisi okunamadı", e)
        OwnerData()
    }

    private fun mergedGuestKeys(): Set<String> = prefs.getStringSet(KEY_GUEST_MERGED, null).orEmpty()

    private fun pendingGuestData(): OwnerData = GuestMergeRules.pending(guestData(), mergedGuestKeys())

    /** "Misafir listen bu hesaba eklensin mi?" sorusunun cevabı. Misafirin kendi verisi her durumda korunur. */
    fun answerGuestMerge(add: Boolean) {
        val uid = activeUid ?: return
        if (!_guestMergePrompt.value || !isLocalOwner(uid)) return
        if (add) {
            mergePendingGuestData()
        } else {
            prefs.edit().putBoolean(guestDeclinedKey(uid), true).apply()
        }
        _guestMergePrompt.value = false
        refreshGuestVisibility()
    }

    /** Ayarlar'daki satırdan, kullanıcı onayladıktan sonra çağrılır. Eklenecek bir şey yoksa false. */
    fun addGuestListToAccount(): Boolean {
        val uid = activeUid ?: return false
        if (!allCloudLoaded || !isLocalOwner(uid) || pendingGuestData().isEmpty) return false
        mergePendingGuestData()
        _guestMergePrompt.value = false
        refreshGuestVisibility()
        return true
    }

    private fun mergePendingGuestData() {
        val pending = pendingGuestData()
        val merged = GuestMergeRules.merge(OwnerData(_myList.value, _favorites.value, _notes.value), pending)
        _myList.value = merged.myList
        _favorites.value = merged.favorites
        _notes.value = merged.notes
        saveLocalData()
        updateFirebase()
        prefs.edit().putStringSet(KEY_GUEST_MERGED, mergedGuestKeys() + GuestMergeRules.keys(pending)).apply()
    }

    init {
        switchOwner(AuthRepository.currentUid)
        setupAuthStateListener()
    }

    private fun setupAuthStateListener() {
        authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            val newUid = if (user != null && !user.isAnonymous) user.uid else null

            Log.d("FirebaseSync", "AUTH STATE CHANGED: signedIn=${user != null}, anonymous=${user?.isAnonymous}, uid=$newUid")

            if (newUid != activeUid) {
                detachFirebaseListeners()
                switchOwner(newUid)
                activeUid = newUid

                if (newUid != null) {
                    attachFirebaseListeners(newUid)
                } else {
                    // Logged out or anonymous
                    checkLoaded()
                }
            } else if (newUid == null && !_isDataLoaded.value) {
                // Initial call when user is not logged in / anonymous (activeUid is null and newUid is null)
                switchOwner(null)
                checkLoaded()
            }
        }
        auth.addAuthStateListener(authListener!!)
    }

    private fun detachFirebaseListeners() {
        resetLoadedState()
        val oldUid = activeUid ?: return
        myListListener?.let { db.getReference("users/$oldUid/myList").removeEventListener(it) }
        favsListener?.let { db.getReference("users/$oldUid/favorites").removeEventListener(it) }
        notesListener?.let { db.getReference("users/$oldUid/notes").removeEventListener(it) }

        myListListener = null
        favsListener = null
        notesListener = null
        activeUid = null
        Log.d("FirebaseSync", "DETACH LISTENERS for old uid=$oldUid")
    }

    private fun attachFirebaseListeners(uid: String) {
        resetLoadedState()
        Log.d("FirebaseSync", "ATTACH LISTENERS for uid=$uid")

        // 1. My List Listener
        myListListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (activeUid != uid || !isLocalOwner(uid)) return
                Log.d("FirebaseSync", "READ myList: exists=${snapshot.exists()}, count=${snapshot.childrenCount}")
                if (snapshot.exists() && snapshot.value != null) {
                    val type = object : TypeToken<List<MediaItem>>() {}.type
                    val jsonStr = gson.toJson(snapshot.value)
                    val list: List<MediaItem>? = gson.fromJson(jsonStr, type)
                    if (list != null) {
                        val cloud = list.map { it.sanitized() }
                        // Bulut ilk kez inerken bu arada eklenenler kaybolmasın.
                        val early = if (myListLoaded || isCloudSynced(uid)) emptyList()
                            else _myList.value.filterNot { cloud.hasMedia(it.id, it.type) }
                        _myList.value = cloud + early
                        saveLocalData()
                        if (early.isNotEmpty()) db.getReference("users/$uid/myList").setValue(_myList.value)
                    }
                } else {
                    // If Firebase is empty but local has data, upload local data for first sync
                    if (_myList.value.isNotEmpty()) {
                        Log.d("FirebaseSync", "Firebase myList empty, uploading local myList count=${_myList.value.size}")
                        db.getReference("users/$uid/myList").setValue(_myList.value)
                    }
                }
                myListLoaded = true
                checkLoaded()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("FirebaseSync", "READ ERROR myList: ${error.message}", error.toException())
            }
        }
        db.getReference("users/$uid/myList").addValueEventListener(myListListener!!)

        // 2. Favorites Listener
        favsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (activeUid != uid || !isLocalOwner(uid)) return
                Log.d("FirebaseSync", "READ favorites: exists=${snapshot.exists()}, count=${snapshot.childrenCount}")
                if (snapshot.exists() && snapshot.value != null) {
                    val type = object : TypeToken<List<MediaItem>>() {}.type
                    val jsonStr = gson.toJson(snapshot.value)
                    val list: List<MediaItem>? = gson.fromJson(jsonStr, type)
                    if (list != null) {
                        val cloud = list.map { it.sanitized() }
                        val early = if (favsLoaded || isCloudSynced(uid)) emptyList()
                            else _favorites.value.filterNot { cloud.hasMedia(it.id, it.type) }
                        _favorites.value = cloud + early
                        saveLocalData()
                        if (early.isNotEmpty()) db.getReference("users/$uid/favorites").setValue(_favorites.value)
                    }
                } else {
                    if (_favorites.value.isNotEmpty()) {
                        Log.d("FirebaseSync", "Firebase favorites empty, uploading local favorites count=${_favorites.value.size}")
                        db.getReference("users/$uid/favorites").setValue(_favorites.value)
                    }
                }
                favsLoaded = true
                checkLoaded()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("FirebaseSync", "READ ERROR favorites: ${error.message}", error.toException())
            }
        }
        db.getReference("users/$uid/favorites").addValueEventListener(favsListener!!)

        // 3. Notes Listener
        notesListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (activeUid != uid || !isLocalOwner(uid)) return
                Log.d("FirebaseSync", "READ notes: exists=${snapshot.exists()}, count=${snapshot.childrenCount}")
                if (snapshot.exists() && snapshot.value != null) {
                    val type = object : TypeToken<Map<String, String>>() {}.type
                    val jsonStr = gson.toJson(snapshot.value)
                    val map: Map<String, String>? = gson.fromJson(jsonStr, type)
                    if (map != null) {
                        val intMap = map.mapKeys { it.key.toIntOrNull() ?: -1 }.filterKeys { it != -1 }
                        val early = if (notesLoaded || isCloudSynced(uid)) emptyMap()
                            else _notes.value.filterKeys { it !in intMap }
                        _notes.value = intMap + early
                        saveLocalData()
                        if (early.isNotEmpty()) {
                            db.getReference("users/$uid/notes").setValue(_notes.value.mapKeys { it.key.toString() })
                        }
                    }
                } else {
                    if (_notes.value.isNotEmpty()) {
                        Log.d("FirebaseSync", "Firebase notes empty, uploading local notes count=${_notes.value.size}")
                        val stringNotes = _notes.value.mapKeys { it.key.toString() }
                        db.getReference("users/$uid/notes").setValue(stringNotes)
                    }
                }
                notesLoaded = true
                checkLoaded()
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("FirebaseSync", "READ ERROR notes: ${error.message}", error.toException())
            }
        }
        db.getReference("users/$uid/notes").addValueEventListener(notesListener!!)
    }

    data class ImportStats(
        val itemsUpdated: Int,
        val itemsAdded: Int
    )

    fun importItems(items: List<MediaItem>): ImportStats {
        val currentList = _myList.value.toMutableList()
        var updatedCount = 0
        var addedCount = 0

        for (newItem in items) {
            val existingIndex = currentList.indexOfFirst { it.id == newItem.id && it.type == newItem.type }
            if (existingIndex >= 0) {
                val existing = currentList[existingIndex]
                
                // Merge episodes
                val mergedEpisodes = existing.watchedEpisodes.toMutableMap()
                for ((key, time) in newItem.watchedEpisodes) {
                    val existingTime = mergedEpisodes[key]
                    if (existingTime == null || time > existingTime) {
                        mergedEpisodes[key] = time
                    }
                }

                val merged = existing.copy(
                    isWatched = existing.isWatched || newItem.isWatched,
                    userRating = existing.userRating ?: newItem.userRating,
                    watchedAt = existing.watchedAt ?: newItem.watchedAt,
                    addedAt = existing.addedAt ?: newItem.addedAt,
                    watchedEpisodes = mergedEpisodes,
                    lastWatchedSeason = newItem.lastWatchedSeason ?: existing.lastWatchedSeason,
                    lastWatchedEpisode = newItem.lastWatchedEpisode ?: existing.lastWatchedEpisode,
                    isInList = true
                ).sanitized()
                
                if (merged != existing) {
                    currentList[existingIndex] = merged
                    updatedCount++
                }
            } else {
                currentList.add(newItem.copy(isInList = true).sanitized())
                addedCount++
            }
        }

        if (updatedCount > 0 || addedCount > 0) {
            _myList.value = currentList
            saveLocalData()
            updateFirebase()
        }

        return ImportStats(updatedCount, addedCount)
    }

    private fun updateFirebase() {
        val user = auth.currentUser
        if (user != null && !user.isAnonymous) {
            val uid = user.uid
            if (!isLocalOwner(uid)) {
                Log.d("FirebaseSync", "WRITE SKIPPED: local data belongs to another owner")
                return
            }
            // Hesap bu cihazda ilk kez açıldıysa, bulut verisi inmeden eksik yerel liste üzerine yazılmaz.
            val synced = isCloudSynced(uid)
            Log.d("FirebaseSync", "WRITE REQUEST: uid=$uid, myListCount=${_myList.value.size}, favsCount=${_favorites.value.size}, notesCount=${_notes.value.size}")

            if (synced || myListLoaded) db.getReference("users/$uid/myList").setValue(_myList.value)
                .addOnSuccessListener { Log.d("FirebaseSync", "WRITE SUCCESS: users/$uid/myList") }
                .addOnFailureListener { e -> Log.e("FirebaseSync", "WRITE FAILURE: users/$uid/myList", e) }

            if (synced || favsLoaded) db.getReference("users/$uid/favorites").setValue(_favorites.value)
                .addOnSuccessListener { Log.d("FirebaseSync", "WRITE SUCCESS: users/$uid/favorites") }
                .addOnFailureListener { e -> Log.e("FirebaseSync", "WRITE FAILURE: users/$uid/favorites", e) }

            val stringNotes = _notes.value.mapKeys { it.key.toString() }
            if (synced || notesLoaded) db.getReference("users/$uid/notes").setValue(stringNotes)
                .addOnSuccessListener { Log.d("FirebaseSync", "WRITE SUCCESS: users/$uid/notes") }
                .addOnFailureListener { e -> Log.e("FirebaseSync", "WRITE FAILURE: users/$uid/notes", e) }
        } else {
            Log.d("FirebaseSync", "WRITE SKIPPED: User is guest or anonymous")
        }
    }

    /**
     * Otomatik yenilemelerin buluta yazması: yalnızca bu oturumda buluttan inmiş listeler, o anki halleriyle yazılır.
     * Notlara dokunulmaz. İki liste de yazılabildiyse true.
     */
    private fun autoUpdateFirebase(): Boolean {
        val uid = auth.currentUser?.takeIf { !it.isAnonymous }?.uid
        val owner = if (uid != null && activeUid == uid && isLocalOwner(uid)) uid else null
        val writeList = LocalOwnerRules.canAutoWrite(uid, owner, myListLoaded)
        val writeFavorites = LocalOwnerRules.canAutoWrite(uid, owner, favsLoaded)
        Log.d("FirebaseSync", "AUTO WRITE: myList=$writeList (${_myList.value.size}), favorites=$writeFavorites (${_favorites.value.size})")
        if (writeList) db.getReference("users/$uid/myList").setValue(_myList.value)
        if (writeFavorites) db.getReference("users/$uid/favorites").setValue(_favorites.value)
        return writeList && writeFavorites
    }

    private fun loadLocalData() {
        val listJson = prefs.getString("my_list", "[]")
        val favJson = prefs.getString("favorites", "[]")
        val notesJson = prefs.getString("notes", "{}")
        
        val type = object : TypeToken<List<MediaItem>>() {}.type
        val notesType = object : TypeToken<Map<Int, String>>() {}.type
        
        val list: List<MediaItem> = gson.fromJson(listJson, type) ?: emptyList()
        val favs: List<MediaItem> = gson.fromJson(favJson, type) ?: emptyList()
        val loadedNotes: Map<Int, String> = gson.fromJson(notesJson, notesType) ?: emptyMap()
        
        _myList.value = list.map { it.sanitized() }
        _favorites.value = favs.map { it.sanitized() }
        _notes.value = loadedNotes
        _notificationsEnabled.value = prefs.getBoolean("notifications_enabled", true)
    }

    private fun saveLocalData() {
        synchronized(ownerLock) {
            // Etkin kopya başka sahibe geçtiyse eski sahibin verisi üzerine yazılmaz.
            if (prefs.getString(LocalOwnerRules.KEY_LOCAL_OWNER, null) != dataOwner) return
            prefs.edit().apply {
                putString("my_list", gson.toJson(_myList.value))
                putString("favorites", gson.toJson(_favorites.value))
                putString("notes", gson.toJson(_notes.value))
                apply()
            }
        }
        com.kaan.watchlist.widget.WidgetUpdater.requestUpdate(context)
    }

    fun saveNote(mediaId: Int, note: String) {
        val currentNotes = _notes.value.toMutableMap()
        currentNotes[mediaId] = note
        _notes.value = currentNotes
        saveLocalData()
        updateFirebase()
    }

    fun removeNote(mediaId: Int) {
        val currentNotes = _notes.value.toMutableMap()
        currentNotes.remove(mediaId)
        _notes.value = currentNotes
        saveLocalData()
        updateFirebase()
    }

    fun toggleNotifications(enabled: Boolean) {
        _notificationsEnabled.value = enabled
        prefs.edit().putBoolean("notifications_enabled", enabled).apply()
    }

    suspend fun fetchAnnouncement(): Announcement? {
        return announcementRepository.fetchAnnouncement()
    }

    fun dismissAnnouncement(id: String) {
        announcementRepository.dismissAnnouncement(id)
    }

    suspend fun getPopularMovies(): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") throw Exception(context.getString(R.string.err_api_key_missing))
        val response = tmdbApi.getPopularMovies(apiKey, language = currentLanguage)
        return response.results.map { dto -> 
            mapDtoToMediaItem(dto, MediaType.MOVIE) 
        }
    }

    suspend fun getPopularTvShows(): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") throw Exception(context.getString(R.string.err_api_key_missing))
        val response = tmdbApi.getPopularTvShows(apiKey, language = currentLanguage)
        return response.results.map { dto -> 
            mapDtoToMediaItem(dto, MediaType.TV) 
        }
    }

    suspend fun getTrending(): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return emptyList()
        return try {
            val res = tmdbApi.getTrendingWeek(apiKey, language = currentLanguage)
            res.results.filter { it.mediaType == "movie" || it.mediaType == "tv" }.map { dto ->
                val type = if (dto.mediaType == "movie") MediaType.MOVIE else MediaType.TV
                mapDtoToMediaItem(dto, type)
            }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getNowPlaying(): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return emptyList()
        return try {
            val res = tmdbApi.getNowPlayingMovies(apiKey, language = currentLanguage)
            res.results.map { dto -> mapDtoToMediaItem(dto, MediaType.MOVIE) }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getUpcoming(): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return emptyList()
        return try {
            val res = tmdbApi.getUpcomingMovies(apiKey, language = currentLanguage)
            res.results.map { dto -> mapDtoToMediaItem(dto, MediaType.MOVIE) }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun getRecommendations(mediaId: Int, type: MediaType): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return emptyList()
        return try {
            val res = if (type == MediaType.MOVIE) {
                tmdbApi.getMovieRecommendations(mediaId, apiKey, language = currentLanguage)
            } else {
                tmdbApi.getTvRecommendations(mediaId, apiKey, language = currentLanguage)
            }
            res.results.take(15).map { dto -> mapDtoToMediaItem(dto, type) }
        } catch (e: Exception) { emptyList() }
    }

    suspend fun search(query: String): List<MediaItem> {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") throw Exception(context.getString(R.string.err_api_key_missing))
        if (query.isBlank()) return emptyList()
        val response = tmdbApi.searchMulti(apiKey, query, language = currentLanguage)
        return response.results.filter { it.mediaType == "movie" || it.mediaType == "tv" }.map { dto -> 
            val type = if (dto.mediaType == "movie") MediaType.MOVIE else MediaType.TV
            mapDtoToMediaItem(dto, type)
        }
    }

    suspend fun getTrailerKey(mediaId: Int, type: MediaType): String? {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return null
        
        suspend fun fetch(lang: String?): List<VideoDto>? {
            return try {
                val res = if (type == MediaType.MOVIE) {
                    tmdbApi.getMovieVideos(mediaId, apiKey, lang)
                } else {
                    tmdbApi.getTvVideos(mediaId, apiKey, lang)
                }
                Log.d("TRAILER", "Fetched videos lang=$lang, count=${res.results?.size ?: 0}")
                res.results
            } catch (e: Exception) {
                Log.e("TRAILER", "Error fetching videos lang=$lang: ${e.message}")
                null
            }
        }

        var videos = fetch(currentLanguage)
        if (videos.isNullOrEmpty() && currentLanguage != "en-US") videos = fetch("en-US")
        if (videos.isNullOrEmpty()) videos = fetch(null)

        if (videos.isNullOrEmpty()) {
            Log.d("TRAILER", "No videos found for mediaId=$mediaId, type=$type")
            return null
        }

        val officialTrailer = videos.firstOrNull { it.type == "Trailer" && it.site == "YouTube" && it.official == true }
        if (officialTrailer != null) {
            Log.d("TRAILER", "Selected official trailer key=${officialTrailer.key}")
            return officialTrailer.key
        }

        val anyTrailer = videos.firstOrNull { it.type == "Trailer" && it.site == "YouTube" }
        if (anyTrailer != null) {
            Log.d("TRAILER", "Selected trailer key=${anyTrailer.key}")
            return anyTrailer.key
        }

        val teaser = videos.firstOrNull { it.type == "Teaser" && it.site == "YouTube" }
        if (teaser != null) {
            Log.d("TRAILER", "Selected teaser key=${teaser.key}")
            return teaser.key
        }

        val anyYoutube = videos.firstOrNull { it.site == "YouTube" }
        Log.d("TRAILER", "Selected fallback youtube key=${anyYoutube?.key}")
        return anyYoutube?.key
    }

    private fun mapDtoToMediaItem(dto: MediaDto, fallbackType: MediaType): MediaItem {
        val existingFav = _favorites.value.findMedia(dto.id, fallbackType)
        val existingList = _myList.value.findMedia(dto.id, fallbackType)
        
        val isFav = existingFav != null
        val inList = existingList != null
        val isWatched = existingList?.isWatched ?: existingFav?.isWatched ?: false
        
        val rawDate = dto.releaseDate ?: dto.firstAirDate ?: ""
        val year = if (rawDate.length >= 4) rawDate.substring(0, 4) else ""
        
        return MediaItem(
            id = dto.id,
            title = dto.title ?: dto.name ?: "Bilinmeyen",
            posterPath = dto.posterPath,
            backdropPath = dto.backdropPath,
            year = year,
            overview = dto.overview ?: "",
            type = fallbackType,
            isFavorite = isFav,
            isInList = inList,
            isWatched = isWatched,
            voteAverage = dto.voteAverage ?: existingList?.voteAverage ?: existingFav?.voteAverage,
            addedAt = existingList?.addedAt ?: existingFav?.addedAt,
            watchedAt = existingList?.watchedAt ?: existingFav?.watchedAt,
            userRating = existingList?.userRating ?: existingFav?.userRating,
            watchedEpisodes = existingList?.watchedEpisodes ?: existingFav?.watchedEpisodes ?: emptyMap()
        )
    }

    fun toggleFavorite(item: MediaItem) {
        val currentFavs = _favorites.value.toMutableList()
        val exists = currentFavs.findMedia(item.id, item.type)
        if (exists != null) {
            currentFavs.remove(exists)
            // Elle çıkarılan favori Play'den geri eklenmesin.
            PlayFavoritesSync.markRemoved(playSyncStorage, exists.type, exists.id)
            if (!MediaListRules.isNoteStillUsed(item.id, _myList.value, currentFavs)) {
                removeNote(item.id)
            }
        } else {
            val now = System.currentTimeMillis()
            currentFavs.add(item.copy(isFavorite = true, addedAt = item.addedAt ?: now))
        }
        _favorites.value = currentFavs
        saveLocalData()
        updateListIfNecessary(item.id, item.type, isFavorite = exists == null)
        updateFirebase()
    }

    private fun enqueueTraktSyncBatch(items: List<SyncQueueItem>) {
        if (items.isEmpty()) return
        val traktRepo = TraktRepository(context, this)
        if (!traktRepo.isConnected()) {
            traktRepo.setLastEnqueueStatus("SKIPPED_NOT_CONNECTED")
            return
        }
        if (!traktRepo.isAutoPushEnabled()) {
            traktRepo.setLastEnqueueStatus("SKIPPED_AUTO_PUSH_OFF")
            return
        }
        val owner = traktRepo.ownerUid
        if (owner != dataOwner) return

        CoroutineScope(Dispatchers.IO).launch {
            val filteredItems = mutableListOf<SyncQueueItem>()
            for (item in items) {
                val key = when (item.actionType) {
                    SyncActionType.WATCHED_MOVIE -> TraktPushedStore.movieKey(item.tmdbId)
                    SyncActionType.WATCHED_EPISODES -> {
                        if (item.season != null && item.episode != null) {
                            TraktPushedStore.episodeKey(item.tmdbId, item.season, item.episode)
                        } else null
                    }
                    else -> null
                }
                if (key == null || !TraktPushedStore.isPushed(context, key)) {
                    filteredItems.add(item)
                }
            }
            // Bu arada hesap değiştiyse eski hesabın gönderimi yenisinin kuyruğuna girmesin.
            if (!traktRepo.isConnected() || traktRepo.ownerUid != owner) return@launch
            if (filteredItems.isNotEmpty()) {
                for (item in filteredItems) {
                    TraktSyncQueue.enqueue(context, item)
                }
                traktRepo.setLastEnqueueStatus("QUEUED")
                com.kaan.watchlist.util.TraktSyncWorker.enqueue(context)
            } else {
                traktRepo.setLastEnqueueStatus("SKIPPED_ALREADY_PUSHED")
            }
        }
    }

    private fun enqueueTraktSync(item: SyncQueueItem) {
        enqueueTraktSyncBatch(listOf(item))
    }

    fun toggleList(item: MediaItem) {
        val exists = _myList.value.findMedia(item.id, item.type)
        val currentList = MediaListRules.toggleInList(_myList.value, item, System.currentTimeMillis())
        if (exists != null) {
            if (!MediaListRules.isNoteStillUsed(item.id, currentList, _favorites.value)) {
                removeNote(item.id)
            }
        } else {
            enqueueTraktSync(
                SyncQueueItem(
                    actionType = SyncActionType.WATCHLIST,
                    mediaType = item.type,
                    tmdbId = item.id
                )
            )
        }
        _myList.value = currentList
        saveLocalData()
        updateFavIfNecessary(item.id, item.type, isInList = exists == null)
        updateFirebase()
    }

    /** Listeden çıkarılmadan önceki tam kayıt; [restoreRemoved] ile geri konur. */
    fun captureForUndo(item: MediaItem): RemovedRecord? =
        UndoRules.capture(_myList.value, _notes.value, item.id, item.type)

    /** Çıkarma Trakt'a bildirilmediği için geri alma da bildirilmez. */
    fun restoreRemoved(record: RemovedRecord) {
        val restored = UndoRules.restore(_myList.value, _favorites.value, _notes.value, record)
        _myList.value = restored.myList
        _favorites.value = restored.favorites
        _notes.value = restored.notes
        saveLocalData()
        updateFirebase()
    }

    /** "İzledim" işaretini geri alır; [before] işaretlemeden önceki kayıttır. */
    fun undoEpisodeWatched(before: MediaItem, season: Int, episode: Int) {
        if (!_myList.value.hasMedia(before.id, before.type)) return
        setEpisodeWatched(before, season, episode, watched = false)
        val current = _myList.value.findMedia(before.id, before.type) ?: return
        val updated = UndoRules.undoEpisode(current, before, season, episode)
        updateListIfNecessary(before.id, before.type, updatedItem = updated)
        updateFavIfNecessary(before.id, before.type, updatedItem = updated)
        updateFirebase()
    }

    fun addToList(item: MediaItem, watched: Boolean) {
        val currentList = _myList.value.toMutableList()
        val exists = currentList.findMedia(item.id, item.type)
        if (exists != null) {
            return // Zaten listedeyse hiçbir şey yapma
        }

        val now = System.currentTimeMillis()
        val newItem = item.copy(
            isInList = true,
            isWatched = watched,
            addedAt = now,
            watchedAt = if (watched) now else null
        )
        currentList.add(newItem)
        _myList.value = currentList

        val currentFavs = _favorites.value.toMutableList()
        val favIndex = currentFavs.indexOfMedia(item.id, item.type)
        if (favIndex != -1) {
            currentFavs[favIndex] = currentFavs[favIndex].copy(
                isInList = true,
                isWatched = watched,
                addedAt = now,
                watchedAt = if (watched) now else null
            )
            _favorites.value = currentFavs
        }

        saveLocalData()
        updateFirebase()

        if (watched) {
            if (item.type == MediaType.MOVIE) {
                enqueueTraktSync(
                    SyncQueueItem(
                        actionType = SyncActionType.WATCHED_MOVIE,
                        mediaType = MediaType.MOVIE,
                        tmdbId = item.id,
                        watchedAt = now
                    )
                )
            }
        } else {
            enqueueTraktSync(
                SyncQueueItem(
                    actionType = SyncActionType.WATCHLIST,
                    mediaType = item.type,
                    tmdbId = item.id
                )
            )
        }
    }

    fun toggleWatchedStatus(item: MediaItem) {
        val newWatchedStatus = !item.isWatched
        val now = System.currentTimeMillis()
        val newWatchedAt = if (newWatchedStatus) now else null

        if (!newWatchedStatus) {
            PlaySyncStore.markUnmarked(playSyncStorage, item.type, item.id)
        }

        _myList.value = MediaListRules.setWatched(_myList.value, item, newWatchedStatus, newWatchedAt)
        _favorites.value = MediaListRules.setWatched(_favorites.value, item, newWatchedStatus, newWatchedAt)

        saveLocalData()
        updateFirebase()

        if (newWatchedStatus) {
            if (item.type == MediaType.MOVIE) {
                enqueueTraktSync(
                    SyncQueueItem(
                        actionType = SyncActionType.WATCHED_MOVIE,
                        mediaType = MediaType.MOVIE,
                        tmdbId = item.id,
                        watchedAt = now
                    )
                )
            }
        }
    }

    fun setUserRating(item: MediaItem, rating: Int?) {
        val now = System.currentTimeMillis()
        val inList = _myList.value.hasMedia(item.id, item.type)
        val inFav = _favorites.value.hasMedia(item.id, item.type)

        if (!inList && !inFav) {
            addToList(item, watched = true)
        }

        val currentList = _myList.value.toMutableList()
        val listIndex = currentList.indexOfMedia(item.id, item.type)
        if (listIndex != -1) {
            currentList[listIndex] = currentList[listIndex].copy(userRating = rating)
            _myList.value = currentList
        }

        val currentFavs = _favorites.value.toMutableList()
        val favIndex = currentFavs.indexOfMedia(item.id, item.type)
        if (favIndex != -1) {
            currentFavs[favIndex] = currentFavs[favIndex].copy(userRating = rating)
            _favorites.value = currentFavs
        }

        saveLocalData()
        updateFirebase()

        if (rating != null) {
            enqueueTraktSync(
                SyncQueueItem(
                    actionType = SyncActionType.RATING,
                    mediaType = item.type,
                    tmdbId = item.id,
                    rating = rating,
                    ratedAt = now
                )
            )
        }
    }

    fun setEpisodeWatched(item: MediaItem, season: Int, episode: Int, watched: Boolean) {
        val inList = _myList.value.hasMedia(item.id, item.type)
        if (!inList) {
            addToList(item, watched = false)
        }

        if (!watched) {
            PlaySyncStore.markUnmarked(playSyncStorage, MediaType.TV, item.id, season, episode)
        }

        val key = "S${season}_E${episode}"
        val targetItem = _myList.value.findMedia(item.id, item.type) ?: item
        val newEpisodes = targetItem.watchedEpisodes.toMutableMap()
        val now = System.currentTimeMillis()

        if (watched) {
            newEpisodes[key] = now
        } else {
            newEpisodes.remove(key)
        }

        val updatedItem = targetItem.copy(
            watchedEpisodes = newEpisodes,
            lastWatchedSeason = if (watched) season else targetItem.lastWatchedSeason,
            lastWatchedEpisode = if (watched) episode else targetItem.lastWatchedEpisode
        )

        updateListIfNecessary(item.id, item.type, isInList = true, updatedItem = updatedItem)
        updateFavIfNecessary(item.id, item.type, isInList = true, updatedItem = updatedItem)
        saveLocalData()
        updateFirebase()

        if (watched) {
            enqueueTraktSync(
                SyncQueueItem(
                    actionType = SyncActionType.WATCHED_EPISODES,
                    mediaType = MediaType.TV,
                    tmdbId = item.id,
                    season = season,
                    episode = episode,
                    watchedAt = now
                )
            )
        }
    }

    fun setSeasonWatched(item: MediaItem, season: Int, episodeCount: Int, watched: Boolean) {
        val inList = _myList.value.hasMedia(item.id, item.type)
        if (!inList) {
            addToList(item, watched = false)
        }

        if (!watched) {
            for (ep in 1..episodeCount) {
                PlaySyncStore.markUnmarked(playSyncStorage, MediaType.TV, item.id, season, ep)
            }
        }

        val targetItem = _myList.value.findMedia(item.id, item.type) ?: item
        val newEpisodes = targetItem.watchedEpisodes.toMutableMap()
        val now = System.currentTimeMillis()

        for (ep in 1..episodeCount) {
            val key = "S${season}_E${ep}"
            if (watched) {
                newEpisodes[key] = now
            } else {
                newEpisodes.remove(key)
            }
        }

        val updatedItem = targetItem.copy(
            watchedEpisodes = newEpisodes,
            lastWatchedSeason = if (watched) season else targetItem.lastWatchedSeason,
            lastWatchedEpisode = if (watched) episodeCount else targetItem.lastWatchedEpisode
        )

        updateListIfNecessary(item.id, item.type, isInList = true, updatedItem = updatedItem)
        updateFavIfNecessary(item.id, item.type, isInList = true, updatedItem = updatedItem)
        saveLocalData()
        updateFirebase()

        if (watched) {
            val syncItems = mutableListOf<SyncQueueItem>()
            for (ep in 1..episodeCount) {
                val epKey = "S${season}_E${ep}"
                if (!targetItem.watchedEpisodes.containsKey(epKey)) {
                    syncItems.add(
                        SyncQueueItem(
                            actionType = SyncActionType.WATCHED_EPISODES,
                            mediaType = MediaType.TV,
                            tmdbId = item.id,
                            season = season,
                            episode = ep,
                            watchedAt = now
                        )
                    )
                }
            }
            if (syncItems.isNotEmpty()) {
                enqueueTraktSyncBatch(syncItems)
            }
        }
    }
    
    private fun updateListIfNecessary(id: Int, type: MediaType, isFavorite: Boolean? = null, isInList: Boolean? = null, updatedItem: MediaItem? = null) {
        val currentList = _myList.value.toMutableList()
        val index = currentList.indexOfMedia(id, type)
        if (index != -1) {
            val base = updatedItem ?: currentList[index]
            val withFav = if (isFavorite != null) base.copy(isFavorite = isFavorite) else base
            currentList[index] = if (isInList != null) withFav.copy(isInList = isInList) else withFav
            _myList.value = currentList
            saveLocalData()
        }
    }

    private fun updateFavIfNecessary(id: Int, type: MediaType, isInList: Boolean? = null, isFavorite: Boolean? = null, updatedItem: MediaItem? = null) {
        val currentFavs = _favorites.value.toMutableList()
        val index = currentFavs.indexOfMedia(id, type)
        if (index != -1) {
            val base = updatedItem ?: currentFavs[index]
            val withList = if (isInList != null) base.copy(isInList = isInList) else base
            currentFavs[index] = if (isFavorite != null) withList.copy(isFavorite = isFavorite) else withList
            _favorites.value = currentFavs
            saveLocalData()
        }
    }
    
    suspend fun getTvSeasonDetails(tvId: Int, seasonNumber: Int): TvSeasonResponseDto? {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return null
        return try {
            tmdbApi.getTvSeasonDetails(tvId, seasonNumber, apiKey, language = currentLanguage)
        } catch (e: Exception) {
            Log.e("MediaRepository", "Error fetching tv season details: ${e.message}")
            null
        }
    }

    /** Play kartlarının geniş görseli; yoksa veya ağ hatasında null. */
    suspend fun getBackdropPath(mediaId: Int, type: MediaType): String? = try {
        if (type == MediaType.MOVIE) {
            tmdbApi.getMovieDetails(mediaId, apiKey, language = currentLanguage, append = "").backdropPath
        } else {
            tmdbApi.getTvDetails(mediaId, apiKey, language = currentLanguage, append = "").backdropPath
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    suspend fun getWatchProviders(mediaId: Int, type: MediaType): WatchProviderCountryDto? {
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return null
        return try {
            val response = if (type == MediaType.MOVIE) {
                tmdbApi.getMovieWatchProviders(mediaId, apiKey)
            } else {
                tmdbApi.getTvWatchProviders(mediaId, apiKey)
            }
            response.results?.get("TR")
        } catch (e: Exception) {
            Log.e("MediaRepository", "Error fetching watch providers: ${e.message}")
            null
        }
    }

    private fun mergeTmdbFields(current: MediaItem, fresh: MediaItem): MediaItem {
        return current.copy(
            originalTitle = fresh.originalTitle,
            voteAverage = fresh.voteAverage,
            runtime = fresh.runtime,
            episodeRuntime = fresh.episodeRuntime,
            genres = fresh.genres,
            productionCountries = fresh.productionCountries,
            director = fresh.director,
            cast = fresh.cast,
            videoKey = fresh.videoKey,
            totalSeasons = fresh.totalSeasons,
            totalEpisodes = fresh.totalEpisodes,
            showStatus = fresh.showStatus,
            nextEpisodeAirDate = fresh.nextEpisodeAirDate,
            nextEpisodeSeason = fresh.nextEpisodeSeason,
            nextEpisodeNumber = fresh.nextEpisodeNumber,
            nextEpisodeName = fresh.nextEpisodeName,
            lastAiredSeason = fresh.lastAiredSeason,
            lastAiredEpisode = fresh.lastAiredEpisode,
            lastAiredDate = fresh.lastAiredDate,
            releaseDate = fresh.releaseDate
        )
    }

    suspend fun fetchMediaDetails(item: MediaItem, persist: Boolean = true): MediaItem {
        val session = _ownerSession.value
        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") return item
        return try {
            val dto = if (item.type == MediaType.MOVIE) {
                tmdbApi.getMovieDetails(item.id, apiKey, language = currentLanguage)
            } else {
                tmdbApi.getTvDetails(item.id, apiKey, language = currentLanguage)
            }
            
            val newGenres = dto.genres?.mapNotNull { it.name }?.map {
                if (currentLanguage.startsWith("tr")) genreTranslations[it] ?: it else it
            } ?: item.genres
            val newCountries = dto.productionCountries?.mapNotNull { it.name } ?: item.productionCountries
            val newCast = dto.credits?.cast?.take(5)?.mapNotNull { it.name } ?: item.cast
            val newDirector = dto.credits?.crew?.firstOrNull { it.job == "Director" }?.name ?: item.director
            val newVoteAverage = dto.voteAverage ?: item.voteAverage
            val newRuntime = dto.runtime ?: dto.episodeRunTime?.firstOrNull() ?: item.runtime
            
            val videoList = dto.videos?.results ?: emptyList()
            val officialTrailer = videoList.firstOrNull { it.type == "Trailer" && it.site == "YouTube" && it.official == true }?.key
                ?: videoList.firstOrNull { it.type == "Trailer" && it.site == "YouTube" }?.key
                ?: videoList.firstOrNull { it.type == "Teaser" && it.site == "YouTube" }?.key
                ?: videoList.firstOrNull { it.site == "YouTube" }?.key

            val newVideoKey = officialTrailer ?: getTrailerKey(item.id, item.type) ?: item.videoKey
            Log.d("TRAILER", "fetchMediaDetails for mediaId=${item.id}, type=${item.type}, resolvedVideoKey=$newVideoKey")
            
            val freshItem = item.copy(
                originalTitle = dto.originalTitle ?: dto.originalName ?: item.originalTitle,
                voteAverage = newVoteAverage,
                runtime = newRuntime,
                episodeRuntime = dto.episodeRunTime?.firstOrNull() ?: item.episodeRuntime,
                genres = newGenres,
                productionCountries = newCountries,
                director = newDirector,
                cast = newCast,
                videoKey = newVideoKey,
                totalSeasons = dto.numberOfSeasons ?: item.totalSeasons,
                totalEpisodes = dto.numberOfEpisodes ?: item.totalEpisodes,
                showStatus = dto.status,
                nextEpisodeAirDate = dto.nextEpisodeToAir?.airDate,
                nextEpisodeSeason = dto.nextEpisodeToAir?.seasonNumber,
                nextEpisodeNumber = dto.nextEpisodeToAir?.episodeNumber,
                nextEpisodeName = dto.nextEpisodeToAir?.name,
                lastAiredSeason = dto.lastEpisodeToAir?.seasonNumber,
                lastAiredEpisode = dto.lastEpisodeToAir?.episodeNumber,
                lastAiredDate = dto.lastEpisodeToAir?.airDate,
                releaseDate = if (item.type == MediaType.MOVIE) dto.releaseDate else item.releaseDate
            )
            
            // Listeye yazma Main'de tek adımda yapılır; istek sürerken hesap değiştiyse listeye dokunulmaz.
            withContext(Dispatchers.Main.immediate) {
                if (session != _ownerSession.value) return@withContext freshItem
                val latest = _myList.value.findMedia(item.id, item.type)
                    ?: _favorites.value.findMedia(item.id, item.type)
                    ?: return@withContext freshItem
                val finalItem = mergeTmdbFields(latest, freshItem)

                updateListIfNecessary(item.id, item.type, updatedItem = finalItem)
                updateFavIfNecessary(item.id, item.type, updatedItem = finalItem)
                if (persist) {
                    saveLocalData()
                    autoUpdateFirebase()
                }
                finalItem
            }
        } catch (e: Exception) {
            Log.e("MediaRepository", "Error fetching details for id=${item.id}: ${e.message}")
            item
        }
    }

    suspend fun refreshUpcomingInfo(): List<MediaItem> = coroutineScope {
        val session = _ownerSession.value
        val allItems = (_myList.value + _favorites.value).distinctBy { it.mediaKey }.take(40)
        if (allItems.isEmpty()) return@coroutineScope emptyList()

        val lastRefresh = prefs.getLong("upcoming_last_refresh", 0L)
        val now = System.currentTimeMillis()
        // Son 12 saat içinde yenilenmişse tekrar istek atma
        if (now - lastRefresh < 12 * 60 * 60 * 1000L) {
            return@coroutineScope getUpcomingFromLocal(allItems)
        }

        if (apiKey.isBlank() || apiKey == "BURAYA_KULLANICININ_TMDB_API_KEY_DEGERI_GELECEK") {
            return@coroutineScope getUpcomingFromLocal(allItems)
        }

        val loadedAtStart = myListLoaded && favsLoaded
        for (chunk in allItems.chunked(5)) {
            chunk.map { item -> async { fetchMediaDetails(item, persist = false) } }.awaitAll()
        }
        if (session != _ownerSession.value) return@coroutineScope emptyList()

        // Bulut listesi beklenmez; inmediyse yalnızca yerel kayıt güncellenir ve yenileme sonra tekrarlanabilir.
        saveLocalData()
        if (autoUpdateFirebase() && loadedAtStart) prefs.edit().putLong("upcoming_last_refresh", now).apply()
        // Yenileme sürerken buluttan inen kayıtlar da görünsün diye güncel liste kullanılır.
        return@coroutineScope getUpcomingFromLocal((_myList.value + _favorites.value).distinctBy { it.mediaKey }.take(40))
    }

    private fun getUpcomingFromLocal(items: List<MediaItem>): List<MediaItem> {
        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale("tr"))
        // Günü başlangıcına yuvarla, dünü de saymasın
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val todayMs = cal.timeInMillis
        val sixtyDaysMs = todayMs + 60L * 24 * 60 * 60 * 1000L

        return items.filter { item ->
            try {
                val dateStr = if (item.type == MediaType.TV) item.nextEpisodeAirDate else item.releaseDate
                if (dateStr.isNullOrBlank()) false
                else {
                    val date = formatter.parse(dateStr)
                    if (date != null) {
                        date.time in todayMs..sixtyDaysMs
                    } else false
                }
            } catch (e: Exception) {
                false
            }
        }.sortedBy { item ->
            val dateStr = if (item.type == MediaType.TV) item.nextEpisodeAirDate else item.releaseDate
            try {
                formatter.parse(dateStr!!)?.time ?: Long.MAX_VALUE
            } catch (e: Exception) {
                Long.MAX_VALUE
            }
        }
    }

    private fun generateShareCode(): String {
        val chars = "ABCDEFGHJKMNPQRSTUVWXYZ23456789" // Excluded 0, O, 1, I, L
        return (1..8).map { chars.random() }.joinToString("")
    }

    /** Sunucu yanıt vermezse (internet yok) istek sonsuza dek beklemesin; [onResult] yalnızca bir kez çağrılır. */
    private fun <T> answerOnce(onTimeout: T, onResult: (T) -> Unit): (T) -> Unit {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var answered = false
        val answer: (T) -> Unit = { result ->
            if (!answered) {
                answered = true
                handler.removeCallbacksAndMessages(null)
                onResult(result)
            }
        }
        handler.postDelayed({ answer(onTimeout) }, SHARE_TIMEOUT_MS)
        return answer
    }

    private fun shareError(error: DatabaseError?): ShareError = when (error?.code) {
        DatabaseError.PERMISSION_DENIED -> ShareError.DENIED
        DatabaseError.DISCONNECTED, DatabaseError.NETWORK_ERROR, DatabaseError.UNAVAILABLE -> ShareError.NETWORK
        else -> ShareError.UNKNOWN
    }

    fun shareList(title: String, filter: ShareFilter, onResult: (ShareResult) -> Unit) {
        val user = auth.currentUser
        if (user == null || user.isAnonymous) {
            onResult(ShareResult.Failed(ShareError.SIGNED_OUT))
            return
        }

        val filteredItems = _myList.value.filter { item ->
            when (filter) {
                ShareFilter.ALL -> true
                ShareFilter.WATCHLIST -> !item.isWatched
                ShareFilter.WATCHED -> item.isWatched
                ShareFilter.MOVIES -> item.type == MediaType.MOVIE
                ShareFilter.SHOWS -> item.type == MediaType.TV
            }
        }.map {
            SharedMediaItem(
                tmdbId = it.id,
                type = it.type.name,
                title = it.title,
                posterPath = it.posterPath,
                releaseDate = if (it.type == MediaType.TV) it.nextEpisodeAirDate else it.releaseDate,
                userRating = it.userRating,
                isWatched = it.isWatched
            )
        }
        // Firebase boş listeyi hiç yazmaz; kural da "items" istediği için boş paylaşım reddedilir.
        if (filteredItems.isEmpty()) {
            onResult(ShareResult.Failed(ShareError.EMPTY))
            return
        }

        val code = generateShareCode()
        val now = System.currentTimeMillis()
        val sharedList = SharedList(
            ownerUid = user.uid,
            ownerName = user.displayName ?: context.getString(R.string.default_user_name),
            title = title,
            createdAt = now,
            updatedAt = now,
            items = filteredItems
        )

        val answer = answerOnce<ShareResult>(ShareResult.Failed(ShareError.NETWORK), onResult)
        db.getReference("shared/$code").setValue(sharedList) { error, _ ->
            if (error == null) {
                db.getReference("users/${user.uid}/sharedCodes/$code").setValue(true)
                answer(ShareResult.Shared(code))
            } else {
                Log.e("FirebaseSync", "SHARE FAILURE: ${error.message}")
                answer(ShareResult.Failed(shareError(error)))
            }
        }
    }

    fun fetchSharedList(code: String, onResult: (OpenShareResult) -> Unit) {
        val answer = answerOnce<OpenShareResult>(OpenShareResult.Failed(ShareError.NETWORK), onResult)
        db.getReference("shared/$code").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = try {
                    readSharedList(snapshot)
                } catch (e: Exception) {
                    Log.e("FirebaseSync", "Paylaşılan liste okunamadı", e)
                    null
                }
                answer(if (list == null) OpenShareResult.NotFound else OpenShareResult.Found(list))
            }

            override fun onCancelled(error: DatabaseError) {
                answer(OpenShareResult.Failed(shareError(error)))
            }
        })
    }

    private fun readSharedList(snapshot: DataSnapshot): SharedList? {
        val items = snapshot.child("items").children.map { item ->
            SharedMediaItem(
                tmdbId = item.child("tmdbId").getValue(Int::class.java) ?: 0,
                type = item.child("type").getValue(String::class.java) ?: "",
                title = item.child("title").getValue(String::class.java) ?: "",
                posterPath = item.child("posterPath").getValue(String::class.java),
                releaseDate = item.child("releaseDate").getValue(String::class.java),
                userRating = item.child("userRating").getValue(Int::class.java),
                // 1.2.0 ve öncesi bu alanı "watched" adıyla yazıyordu.
                isWatched = item.child("isWatched").getValue(Boolean::class.java)
                    ?: item.child("watched").getValue(Boolean::class.java) ?: false
            )
        }
        val ownerUid = snapshot.child("ownerUid").getValue(String::class.java) ?: ""
        if (ownerUid.isBlank() && items.isEmpty()) return null
        return SharedList(
            ownerUid = ownerUid,
            ownerName = snapshot.child("ownerName").getValue(String::class.java) ?: "",
            title = snapshot.child("title").getValue(String::class.java) ?: "",
            createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: 0L,
            updatedAt = snapshot.child("updatedAt").getValue(Long::class.java) ?: 0L,
            items = items
        )
    }

    /** Hesabın etkin paylaşımları, yeniden eskiye; alınamadıysa null. */
    fun getMySharedLists(onResult: (List<SharedListInfo>?) -> Unit) {
        val user = auth.currentUser
        if (user == null || user.isAnonymous) {
            onResult(emptyList())
            return
        }

        val answer = answerOnce<List<SharedListInfo>?>(null, onResult)
        db.getReference("users/${user.uid}/sharedCodes").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val codes = snapshot.children.mapNotNull { it.key }
                if (codes.isEmpty()) {
                    answer(emptyList())
                    return
                }

                val results = mutableListOf<SharedListInfo>()
                var failed = 0
                var pending = codes.size
                fun finishOne() {
                    pending--
                    if (pending == 0) answer(if (failed == codes.size) null else results.sortedByDescending { it.createdAt })
                }

                codes.forEach { code ->
                    db.getReference("shared/$code").addListenerForSingleValueEvent(object : ValueEventListener {
                        override fun onDataChange(shareSnapshot: DataSnapshot) {
                            val title = shareSnapshot.child("title").getValue(String::class.java)
                            val createdAt = shareSnapshot.child("createdAt").getValue(Long::class.java)
                            val updatedAt = shareSnapshot.child("updatedAt").getValue(Long::class.java)

                            if (title != null && createdAt != null && updatedAt != null) {
                                val items = shareSnapshot.child("items")
                                results.add(
                                    SharedListInfo(
                                        code, title, createdAt, updatedAt,
                                        itemCount = items.childrenCount.toInt(),
                                        posterPath = items.children.firstNotNullOfOrNull { it.child("posterPath").getValue(String::class.java) }
                                    )
                                )
                            } else {
                                // If shared list doesn't exist anymore, remove from user's codes
                                db.getReference("users/${user.uid}/sharedCodes/$code").removeValue()
                            }
                            finishOne()
                        }

                        override fun onCancelled(error: DatabaseError) {
                            failed++
                            finishOne()
                        }
                    })
                }
            }

            override fun onCancelled(error: DatabaseError) {
                answer(null)
            }
        })
    }

    fun removeSharedList(code: String, onResult: (Boolean) -> Unit) {
        val user = auth.currentUser
        if (user == null || user.isAnonymous) {
            onResult(false)
            return
        }

        val answer = answerOnce(false, onResult)
        db.getReference("shared/$code").removeValue { error, _ ->
            if (error == null) db.getReference("users/${user.uid}/sharedCodes/$code").removeValue()
            answer(error == null)
        }
    }

    suspend fun refreshAllMediaLanguage() = coroutineScope {
        val session = _ownerSession.value
        val allItems = (_myList.value + _favorites.value).distinctBy { it.mediaKey }
        if (allItems.isEmpty()) return@coroutineScope

        for (chunk in allItems.chunked(5)) {
            val jobs = chunk.map { item ->
                async { fetchMediaDetails(item, persist = false) }
            }
            jobs.awaitAll()
        }
        if (session != _ownerSession.value) return@coroutineScope

        saveLocalData()
        autoUpdateFirebase()
    }

    suspend fun syncPlayWatched() {
        if (!syncMutex.tryLock()) {
            return
        }
        try {
            // Senkron sürerken hesap değiştiyse eski sonuç atılır; yeni sahip için baştan çalışır.
            do {
                val session = _ownerSession.value
                syncPlayWatchedLocked(session)
                syncPlayFavoritesLocked(session)
            } while (session != _ownerSession.value)
        } finally {
            syncMutex.unlock()
        }
    }

    /**
     * Play'den yalnızca gerçek hesapla girilmişken ve veri o oturumun sahibine aitken aktarılır;
     * giriş ekranındaki veya kayıt anındaki kısa oturuma kayıt eklenmez.
     */
    private fun canSyncPlay(session: Int): Boolean =
        _isDataLoaded.value && isLoggedIn && AuthRepository.isSignedIn && session == _ownerSession.value &&
            dataOwner == LocalOwnerRules.ownerOf(AuthRepository.currentUid)

    /** Yalnızca kimliği bilinen yapımın kaydı (Play, bildirim ve widget'tan gelenler); ağ hatasında null. */
    suspend fun fetchMediaById(tmdbId: Int, type: MediaType): MediaItem? =
        try {
            val dto = if (type == MediaType.MOVIE) {
                tmdbApi.getMovieDetails(tmdbId, apiKey, language = currentLanguage)
            } else {
                tmdbApi.getTvDetails(tmdbId, apiKey, language = currentLanguage)
            }
            val rawDate = dto.releaseDate ?: dto.firstAirDate ?: ""
            val year = if (rawDate.length >= 4) rawDate.substring(0, 4) else ""
            val basicItem = MediaItem(
                id = tmdbId,
                title = dto.title ?: dto.name ?: "Bilinmeyen",
                posterPath = dto.posterPath,
                backdropPath = dto.backdropPath,
                year = year,
                overview = dto.overview ?: "",
                type = type
            )
            fetchMediaDetails(basicItem, persist = false)
        } catch (e: Exception) {
            null
        }

    /**
     * Play favorilerini yalnızca EKLER. İzlenenlerle aynı korumalar: bulut yüklenmeden yazma yok, ortak Mutex (çağıran
     * tutar), ağ aşaması IO'da, uygulama Main'de güncel liste üzerinde, id + tür eşleştirme, işlendi kaydı
     * saveLocalData()'dan sonra. Elle çıkarılan favori geri eklenmez ([PlayFavoritesSync.markRemoved]).
     */
    private suspend fun syncPlayFavoritesLocked(session: Int) {
        val (snapshotMyList, snapshotFavorites) = withContext(Dispatchers.Main) {
            if (!canSyncPlay(session)) {
                return@withContext null
            }
            _myList.value to _favorites.value
        } ?: return

        val storage = playSyncStorage
        val payload = withContext(Dispatchers.IO) {
            val playFavorites = PlayBridgeClient.queryFavorites(context)
            if (playFavorites.isNullOrEmpty()) return@withContext null
            PlayFavoritesSync.preparePayload(
                playFavorites = playFavorites,
                myList = snapshotMyList,
                favorites = snapshotFavorites,
                storage = storage,
                fetchTmdbMediaItem = { tmdbId, type -> fetchMediaById(tmdbId, type) }
            )
        } ?: return

        if (payload.playFavorites.isEmpty()) return

        withContext(Dispatchers.Main) {
            if (!canSyncPlay(session)) {
                return@withContext
            }
            val result = PlayFavoritesSync.applyPayload(
                payload = payload,
                latestMyList = _myList.value,
                latestFavorites = _favorites.value,
                storage = storage
            )
            if (result.addedCount > 0) {
                _myList.value = result.updatedMyList
                _favorites.value = result.updatedFavorites
                saveLocalData()
                updateFirebase()
            }
            // İşlendi kaydı ancak yerel kayıttan SONRA (eklenen yoksa veri değişmedi).
            for ((key, timestamp) in result.processedKeysToSave) {
                storage.putLong(key, timestamp)
            }
            if (result.addedCount > 0) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.play_favorites_sync_toast, result.addedCount),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private suspend fun syncPlayWatchedLocked(session: Int) {
        run {
            // Snapshot current lists on Dispatchers.Main before async IO phase
            val (snapshotMyList, snapshotFavorites) = withContext(Dispatchers.Main) {
                if (!canSyncPlay(session)) {
                    return@withContext null
                }
                _myList.value to _favorites.value
            } ?: return

            val storage = playSyncStorage

            // Phase 1: Async network phase on Dispatchers.IO
            val payload = withContext(Dispatchers.IO) {
                val playItems = PlayWatchedContentProviderClient.queryPlayWatchedItems(context)
                if (playItems.isEmpty()) return@withContext null

                PlaySyncManager.prepareSyncPayload(
                    playItems = playItems,
                    myList = snapshotMyList,
                    favorites = snapshotFavorites,
                    storage = storage,
                    fetchTmdbMediaItem = { tmdbId, type -> fetchMediaById(tmdbId, type) }
                )
            } ?: return

            if (payload.playItems.isEmpty()) return

            // Phase 2: Atomic state update on Dispatchers.Main (no suspension points)
            withContext(Dispatchers.Main) {
                if (!canSyncPlay(session)) {
                    return@withContext
                }
                val syncResult = PlaySyncManager.applySyncPayload(
                    payload = payload,
                    latestMyList = _myList.value,
                    latestFavorites = _favorites.value,
                    storage = storage
                )

                if (syncResult.newlyMarkedCount > 0) {
                    _myList.value = syncResult.updatedMyList
                    _favorites.value = syncResult.updatedFavorites

                    // Item 4: Save local data FIRST
                    saveLocalData()
                    updateFirebase()

                    // ONLY AFTER saveLocalData(), mark processed timestamps in storage
                    for ((key, timestamp) in syncResult.processedKeysToSave) {
                        storage.putLong(key, timestamp)
                    }

                    if (syncResult.queuedTraktItems.isNotEmpty()) {
                        enqueueTraktSyncBatch(syncResult.queuedTraktItems)
                    }

                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.play_sync_toast, syncResult.newlyMarkedCount),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    companion object {
        private val syncMutex = Mutex()
        private val ownerLock = Any()
        private const val KEY_GUEST_MERGED = "guest_merged_keys"
        private const val SHARE_TIMEOUT_MS = 15_000L
    }
}
