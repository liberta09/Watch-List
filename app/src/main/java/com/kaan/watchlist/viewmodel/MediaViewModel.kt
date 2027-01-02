package com.kaan.watchlist.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kaan.watchlist.data.repository.AccountState
import com.kaan.watchlist.data.repository.AuthRepository
import com.kaan.watchlist.data.repository.BackupError
import com.kaan.watchlist.data.repository.BackupReadResult
import com.kaan.watchlist.data.repository.BackupRules
import com.kaan.watchlist.data.repository.BackupSummary
import com.kaan.watchlist.data.repository.ActionResult
import com.kaan.watchlist.data.repository.DeletionResult
import com.kaan.watchlist.data.repository.GroupListBlock
import com.kaan.watchlist.data.repository.GroupListRepository
import com.kaan.watchlist.data.repository.RoundRepository
import com.kaan.watchlist.domain.friends.DeckCard
import com.kaan.watchlist.domain.friends.SocialKeys
import com.kaan.watchlist.domain.model.GroupListRules
import com.kaan.watchlist.domain.model.OwnList
import com.kaan.watchlist.data.repository.MediaRepository
import com.kaan.watchlist.data.repository.OwnerData
import com.kaan.watchlist.data.api.TvSeasonResponseDto
import com.kaan.watchlist.data.api.WatchProviderCountryDto
import com.kaan.watchlist.domain.model.AlarmInfo
import com.kaan.watchlist.domain.model.AlarmOptions
import com.kaan.watchlist.domain.model.AlarmRules
import com.kaan.watchlist.domain.model.Announcement
import com.kaan.watchlist.domain.model.Days
import com.kaan.watchlist.domain.model.MediaAlarm
import com.kaan.watchlist.domain.model.MediaType
import com.kaan.watchlist.domain.model.MediaItem
import com.kaan.watchlist.domain.model.MediaKey
import com.kaan.watchlist.domain.model.EpisodeInfo
import com.kaan.watchlist.domain.model.MediaListRules
import com.kaan.watchlist.domain.model.NextEpisode
import com.kaan.watchlist.domain.model.NextEpisodeRules
import com.kaan.watchlist.domain.model.OwnListItem
import com.kaan.watchlist.domain.model.PersonInfo
import com.kaan.watchlist.domain.model.findMedia
import com.kaan.watchlist.domain.model.hasMedia
import com.kaan.watchlist.domain.model.mediaKey
import com.kaan.watchlist.R
import com.kaan.watchlist.util.AlarmTime
import com.kaan.watchlist.util.BackupFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

import com.kaan.watchlist.data.repository.UpdateRepository
import com.kaan.watchlist.data.repository.UpdateStatus

class MediaViewModel(
    private val repository: MediaRepository,
    private val traktRepository: com.kaan.watchlist.data.repository.TraktRepository,
    val friends: com.kaan.watchlist.data.repository.FriendsRepository,
    val groups: com.kaan.watchlist.data.repository.GroupListRepository
) : ViewModel() {

    private val updateRepository by lazy { UpdateRepository(repository.context) }
    private val _updateStatus = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val updateStatus: StateFlow<UpdateStatus> = _updateStatus.asStateFlow()

    private val _currentAnnouncement = MutableStateFlow<Announcement?>(null)
    val currentAnnouncement: StateFlow<Announcement?> = _currentAnnouncement.asStateFlow()

    private var searchJob: Job? = null

    private val _popularMovies = MutableStateFlow<List<MediaItem>>(emptyList())
    val popularMovies: StateFlow<List<MediaItem>> = _popularMovies.asStateFlow()

    private val _popularTvShows = MutableStateFlow<List<MediaItem>>(emptyList())
    val popularTvShows: StateFlow<List<MediaItem>> = _popularTvShows.asStateFlow()

    private val _trending = MutableStateFlow<List<MediaItem>>(emptyList())
    val trending: StateFlow<List<MediaItem>> = _trending.asStateFlow()

    private val _nowPlaying = MutableStateFlow<List<MediaItem>>(emptyList())
    val nowPlaying: StateFlow<List<MediaItem>> = _nowPlaying.asStateFlow()

    private val _upcoming = MutableStateFlow<List<MediaItem>>(emptyList())
    val upcoming: StateFlow<List<MediaItem>> = _upcoming.asStateFlow()

    private val _upcomingForUser = MutableStateFlow<List<MediaItem>>(emptyList())
    val upcomingForUser: StateFlow<List<MediaItem>> = _upcomingForUser.asStateFlow()

    private val _personalRecommendations = MutableStateFlow<List<MediaItem>>(emptyList())
    val personalRecommendations: StateFlow<List<MediaItem>> = _personalRecommendations.asStateFlow()

    private val _recommendationReasons = MutableStateFlow<Map<MediaKey, String>>(emptyMap())
    val recommendationReasons: StateFlow<Map<MediaKey, String>> = _recommendationReasons.asStateFlow()

    private val _recommendations = MutableStateFlow<List<MediaItem>>(emptyList())
    val recommendations: StateFlow<List<MediaItem>> = _recommendations.asStateFlow()

    private val _isDiscoverLoading = MutableStateFlow(true)
    val isDiscoverLoading = _isDiscoverLoading.asStateFlow()

    private val _discoverError = MutableStateFlow<String?>(null)
    val discoverError = _discoverError.asStateFlow()

    private val _searchResults = MutableStateFlow<List<MediaItem>>(emptyList())
    val searchResults: StateFlow<List<MediaItem>> = _searchResults.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError = _searchError.asStateFlow()

    private val _selectedMedia = MutableStateFlow<MediaItem?>(null)
    val selectedMedia = _selectedMedia.asStateFlow()
    
    private val _isLoadingDetails = MutableStateFlow(false)
    val isLoadingDetails = _isLoadingDetails.asStateFlow()

    private val _watchProviders = MutableStateFlow<WatchProviderCountryDto?>(null)
    val watchProviders = _watchProviders.asStateFlow()

    private val tvSeasonsCache = mutableMapOf<String, TvSeasonResponseDto>()
    private val _currentSeasonDetails = MutableStateFlow<TvSeasonResponseDto?>(null)
    val currentSeasonDetails = _currentSeasonDetails.asStateFlow()
    
    private val _currentSeasonKey = MutableStateFlow<String?>(null)
    val currentSeasonKey = _currentSeasonKey.asStateFlow()
    
    private val _seasonError = MutableStateFlow(false)
    val seasonError = _seasonError.asStateFlow()

    private val mediaCache = mutableMapOf<MediaKey, MediaItem>()
    private var detailJob: Job? = null
    private var homeJob: Job? = null

    private val _detailNotFound = MutableStateFlow(false)
    val detailNotFound = _detailNotFound.asStateFlow()

    val myList = repository.myList
    val favorites = repository.favorites
    val notes = repository.notes
    val notificationsEnabled = repository.notificationsEnabled

    fun withUserState(item: MediaItem, myList: List<MediaItem>, favorites: List<MediaItem>): MediaItem {
        val listRecord = myList.findMedia(item.id, item.type)
        val favRecord = favorites.findMedia(item.id, item.type)

        val inList = listRecord != null
        val isFav = favRecord != null
        val isWatched = listRecord?.isWatched ?: favRecord?.isWatched ?: item.isWatched
        val userRating = listRecord?.userRating ?: favRecord?.userRating ?: item.userRating
        val watchedAt = listRecord?.watchedAt ?: favRecord?.watchedAt ?: item.watchedAt
        val addedAt = listRecord?.addedAt ?: favRecord?.addedAt ?: item.addedAt
        val tempEpisodes = listRecord?.watchedEpisodes ?: favRecord?.watchedEpisodes ?: item.watchedEpisodes
        val watchedEpisodes = tempEpisodes ?: emptyMap()
        val isTracked = listRecord?.isTracked ?: favRecord?.isTracked ?: item.isTracked
        val lastWatchedSeason = listRecord?.lastWatchedSeason ?: favRecord?.lastWatchedSeason ?: item.lastWatchedSeason
        val lastWatchedEpisode = listRecord?.lastWatchedEpisode ?: favRecord?.lastWatchedEpisode ?: item.lastWatchedEpisode

        return item.copy(
            isInList = inList,
            isFavorite = isFav,
            isWatched = isWatched,
            userRating = userRating,
            watchedAt = watchedAt,
            addedAt = addedAt,
            watchedEpisodes = watchedEpisodes,
            isTracked = isTracked,
            lastWatchedSeason = lastWatchedSeason,
            lastWatchedEpisode = lastWatchedEpisode
        )
    }

    fun setLoggedIn(loggedIn: Boolean) {
        if (!loggedIn) clearRecentSearches()
        repository.isLoggedIn = loggedIn
        if (loggedIn) syncPlayWatched()
    }

    /** Kayıt, gerçek oturumla aynı olsun: eski sürümde misafir kalan veya oturumu düşen kişi "girmiş" sayılmaz. */
    fun alignLoginState() {
        val signedIn = com.kaan.watchlist.data.repository.AuthRepository.isSignedIn
        if (repository.isLoggedIn != signedIn) setLoggedIn(signedIn)
    }

    // --- Hesap ---
    private val _loginNotice = MutableStateFlow<Int?>(null)
    /** Oturum kullanıcı istemeden veya hesap silinerek kapandığında giriş ekranında gösterilecek yazı. */
    val loginNotice: StateFlow<Int?> = _loginNotice.asStateFlow()

    fun consumeLoginNotice() {
        _loginNotice.value = null
    }

    private val _emailVerified = MutableStateFlow(AuthRepository.isEmailVerified)
    val emailVerified: StateFlow<Boolean> = _emailVerified.asStateFlow()

    private val _deletion = MutableStateFlow<DeletionState>(DeletionState.Idle)
    val deletion: StateFlow<DeletionState> = _deletion.asStateFlow()

    fun isDeletionUnfinished(): Boolean = AuthRepository.currentUid?.let(repository::isDeletionUnfinished) == true

    fun deleteAccount(password: String) {
        if (_deletion.value is DeletionState.Running) return
        _deletion.value = DeletionState.Running
        // Ekran kapansa da başlamış silme yarıda kesilmez.
        deletionScope.launch {
            val result = repository.deleteAccount(password)
            if (result is DeletionResult.Deleted) {
                _loginNotice.value = R.string.delete_account_done
                clearRecentSearches()
                _deletion.value = DeletionState.Idle
            } else {
                _deletion.value = DeletionState.Failed(result)
            }
        }
    }

    fun clearDeletionError() {
        if (_deletion.value is DeletionState.Failed) _deletion.value = DeletionState.Idle
    }

    /** Hesap başka cihazda silindiyse oturumu kapatır. İnternet hatasında hiçbir şey değişmez. */
    fun refreshAccount() {
        val uid = AuthRepository.currentUid ?: return
        if (_deletion.value is DeletionState.Running) return
        _emailVerified.value = AuthRepository.isEmailVerified
        AuthRepository.refreshAccount { state ->
            if (state == AccountState.ACTIVE) _emailVerified.value = AuthRepository.isEmailVerified
            if (state != AccountState.DELETED && state != AccountState.SESSION_ENDED) return@refreshAccount
            // Bu arada başka hesaba geçildiyse veya silme bu cihazda sürüyorsa karışılmaz.
            val current = AuthRepository.currentUid
            if (_deletion.value is DeletionState.Running || (current != null && current != uid)) return@refreshAccount
            if (state == AccountState.DELETED && repository.isDeletionUnfinished(uid)) repository.forgetAccount(uid)
            _loginNotice.value = if (state == AccountState.DELETED) R.string.login_account_gone else R.string.login_session_ended
            AuthRepository.logout()
        }
    }

    val closedYearCard = repository.closedYearCard
    fun closeYearCard(year: Int) = repository.closeYearCard(year)

    val goals = repository.goals
    fun setGoal(year: Int, count: Int?) = repository.setGoal(year, count)

    // --- Takvim ---
    val calendar = CalendarBoard(repository, viewModelScope) { playKeys(_playProgress.value) }

    fun playKeys(items: List<com.kaan.watchlist.util.PlayProgressItem>): Set<MediaKey> = items.map { it.tmdbId to it.mediaType }.toSet()

    // --- Oyuncular ---
    val casts = repository.casts
    val person = PersonBoard(repository, viewModelScope)
    val people = repository.people

    /** Alarm sınırı dolduysa false. */
    fun setPersonAlarm(person: PersonInfo): Boolean = repository.setPersonAlarm(person)

    fun removePersonAlarm(id: Int, undo: Boolean) {
        val alarm = people.value.find { it.id == id } ?: return
        val session = repository.ownerSession.value
        val known = repository.knownTitles(id)
        repository.removePersonAlarm(id)
        if (undo) showMessage(repository.context.getString(R.string.alarm_removed, alarm.name)) {
            if (session == repository.ownerSession.value && people.value.none { it.id == id }) repository.restorePersonAlarm(alarm, known)
        }
    }

    // --- Kendi listeleri ---
    /** Kullanıcının kendi listeleri ve üyesi olduğu ortak listeler, son değişen önde. */
    val ownLists: StateFlow<List<OwnList>> = combine(repository.ownLists, groups.lists, repository.activeAccount) { own, shared, account -> GroupListRules.merge(own, shared, account) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, GroupListRules.merge(repository.ownLists.value, groups.lists.value, repository.activeAccount.value))

    val accountId = repository.activeAccount

    private fun groupOf(id: String) = ownLists.value.find { it.id == id }?.group

    fun createList(name: String): String? = repository.createList(name)
    fun renameList(id: String, name: String) {
        if (groupOf(id) == null) repository.renameList(id, name) else groupAction { rename(id, name) }
    }
    fun deleteList(id: String) = repository.deleteList(id)
    fun addToOwnList(id: String, items: List<OwnListItem>) {
        if (groupOf(id) == null) repository.addToOwnList(id, items) else groupAction { addItems(id, items) }
    }

    /** Ekran kapansa da başlamış işlem sürer. Başarılıysa [done] yazılır; başarısızsa nedeni [onFail]e, yoksa ekranın altına. */
    fun groupAction(done: String? = null, onDone: () -> Unit = {}, onEnd: () -> Unit = {}, onFail: ((String) -> Unit)? = null, action: suspend GroupListRepository.() -> ActionResult) {
        viewModelScope.launch {
            val result = groups.action()
            onEnd()
            if (result == ActionResult.OK) {
                done?.let { showMessage(it) }
                onDone()
            } else {
                groupProblem(result).let { onFail?.invoke(it) ?: showMessage(it) }
            }
        }
    }

    private fun groupProblem(result: ActionResult): String = repository.context.resources.let { text ->
        when {
            result == ActionResult.LIMIT -> text.getString(R.string.group_limit)
            result == ActionResult.NETWORK -> text.getString(R.string.group_offline)
            groups.block.value == GroupListBlock.UNAVAILABLE -> text.getString(R.string.feature_unavailable)
            else -> text.getString(R.string.group_failed)
        }
    }

    /** "Kendime kopyala": ortak listenin bugünkü hali, kullanıcının kendi listesi olur. */
    fun copyList(list: OwnList): String? = repository.createList(list.name)?.also { repository.addToOwnList(it, list.items) }

    fun removeFromOwnList(id: String, item: OwnListItem, undo: Boolean) {
        val session = repository.ownerSession.value
        val group = groupOf(id)
        if (group != null) {
            // Başkasının eklediği yapım geri alınınca kullanıcının adına eklenmiş olurdu; geri al yalnızca kendi eklediğinde çıkar.
            val mine = group.items[item.key]?.by == repository.activeAccount.value
            return groupAction(onDone = {
                if (undo) showMessage(repository.context.getString(R.string.lists_removed, item.title), onUndo = if (!mine) null else ({
                    if (session == repository.ownerSession.value) addToOwnList(id, listOf(item))
                }))
            }) { removeItem(id, item.key) }
        }
        repository.removeFromOwnList(id, item.key)
        if (undo) showMessage(repository.context.getString(R.string.lists_removed, item.title)) {
            if (session == repository.ownerSession.value) repository.addToOwnList(id, listOf(item))
        }
    }

    /** Listedeki yapımın bilinen kaydı; kendi listesine eklemek Listem'e eklemediği için çoğu zaman yalnızca adı ve afişi vardır. */
    fun mediaOf(item: OwnListItem, myList: List<MediaItem>, favorites: List<MediaItem>): MediaItem =
        PickSession.mediaOf(item, myList, favorites) ?: mediaCache[item.mediaKey]?.let { withUserState(it, myList, favorites) } ?: PickSession.stubOf(item)

    private val backdrops = mutableMapOf<MediaKey, String>()
    suspend fun backdropUrl(item: OwnListItem): String? =
        backdrops[item.mediaKey] ?: repository.getBackdropPath(item.id, item.type)?.let { "https://image.tmdb.org/t/p/w1280$it" }?.also { backdrops[item.mediaKey] = it }

    /** Yapım ekleme penceresinin araması; Arama sekmesinin sonuçlarına dokunmaz. Hata fırlatılır. */
    suspend fun findTitles(query: String): List<MediaItem> = repository.search(query).also { list -> list.forEach(::cacheMedia) }

    // --- Ne izlesem? ---
    val pick = PickSession(repository, viewModelScope, { ownLists.value }) { id, season -> seasonDetails(id, season) }

    // --- Arkadaşınla seç ---
    val rounds = RoundRepository(repository.context, repository, friends, pick.source)
    private val _cardDetails = MutableStateFlow<Map<String, MediaItem>>(emptyMap())
    /** Destedeki yapımların ayrıntısı; tür, açıklama ve sahne görseli herkesin kendi cihazında TMDB'den okunur. */
    val cardDetails: StateFlow<Map<String, MediaItem>> = _cardDetails.asStateFlow()

    fun cardOf(card: DeckCard): MediaItem? = SocialKeys.parse(card.key)?.let { (id, type) ->
        PickSession.mediaOf(OwnListItem(id, type, card.title, card.poster), myList.value, favorites.value)
            ?: MediaItem(id = id, title = card.title, posterPath = card.poster, backdropPath = null, year = card.year?.toString().orEmpty(), overview = "", type = type)
    }

    suspend fun loadCard(card: DeckCard) {
        if (card.key in _cardDetails.value) return
        val item = cardOf(card) ?: return
        val found = repository.fetchMediaDetails(item, persist = false).takeIf { it !== item } ?: return
        _cardDetails.value = _cardDetails.value + (card.key to found)
    }

    // --- Yedek ---
    private val _restore = MutableStateFlow<RestorePreview?>(null)
    /** Okunmuş ve onay bekleyen yedek. */
    val restore: StateFlow<RestorePreview?> = _restore.asStateFlow()

    val hasBackupContent: Boolean get() = !repository.backupData().isEmpty

    fun writeBackup(uri: android.net.Uri, onResult: (Boolean) -> Unit) {
        val data = repository.backupData()
        viewModelScope.launch {
            onResult(withContext(Dispatchers.IO) { BackupFiles.write(repository.context, uri, BackupRules.write(data, java.util.Date())) })
        }
    }

    fun readBackup(uri: android.net.Uri, onError: (BackupError) -> Unit) {
        val session = repository.ownerSession.value
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { BackupFiles.read(repository.context, uri) }
            if (session != repository.ownerSession.value) return@launch
            when (result) {
                is BackupReadResult.Failed -> onError(result.error)
                is BackupReadResult.Ok -> {
                    val current = repository.backupData()
                    val summary = withContext(Dispatchers.Default) { BackupRules.summary(current, result.data) }
                    _restore.value = RestorePreview(result.data, summary, result.skipped)
                }
            }
        }
    }

    /** Onaylanan yedeği ekler ve listeye yeni giren yapım sayısını döndürür. */
    fun confirmRestore(): Int {
        val preview = _restore.value ?: return 0
        _restore.value = null
        return repository.restoreBackup(preview.data)
    }

    fun dismissRestore() {
        _restore.value = null
    }

    // --- Alarm ---
    val alarms = repository.alarms
    val alarmInfo = repository.alarmInfo
    val noticeTime = repository.noticeTime
    private val _alarmTarget = MutableStateFlow<MediaItem?>(null)
    /** Alarm penceresi açık olan yapım. */
    val alarmTarget: StateFlow<MediaItem?> = _alarmTarget.asStateFlow()
    private val _alarmLoading = MutableStateFlow(false)
    val alarmLoading: StateFlow<Boolean> = _alarmLoading.asStateFlow()
    private var alarmJob: Job? = null

    fun currentAlarmInfo(alarms: Map<String, MediaAlarm>): Map<String, AlarmInfo> = repository.currentAlarmInfo(alarms)
    fun setNoticeTime(minutes: Int) = repository.setNoticeTime(minutes)
    fun setAlarm(alarm: MediaAlarm) = repository.setAlarm(alarm)

    fun openAlarm(item: MediaItem) {
        _alarmTarget.value = item
        alarmJob?.cancel()
        _alarmLoading.value = false
        if (MediaAlarm.keyOf(item.type, item.id) in alarmInfo.value) return
        // Detayı açılmamış yapımın tarihleri pencere açıkken gelir.
        _alarmLoading.value = true
        alarmJob = viewModelScope.launch {
            repository.fetchMediaDetails(item, persist = false)
            _alarmLoading.value = false
        }
    }

    fun closeAlarm() {
        alarmJob?.cancel()
        _alarmLoading.value = false
        _alarmTarget.value = null
    }

    fun removeAlarm(key: String) {
        val alarm = alarms.value[key] ?: return
        val session = repository.ownerSession.value
        repository.removeAlarm(key)
        showMessage(repository.context.getString(R.string.alarm_removed, alarm.title)) {
            if (session == repository.ownerSession.value && key !in alarms.value) repository.setAlarm(alarm)
        }
    }

    /** Listeye ekleme bilgisi; alarm kurulabilen yapımda "Alarm kur" düğmesiyle. */
    fun showAdded(item: MediaItem, watched: Boolean, text: String) {
        val key = MediaAlarm.keyOf(item.type, item.id)
        val today = AlarmTime.today()
        val info = alarmInfo.value[key] ?: AlarmRules.infoOf(item).takeIf { item.type == MediaType.TV || Days.until(it.release, today) != null }
        val fits = key !in alarms.value && AlarmRules.options(item.type, info, today) != AlarmOptions.NONE && !(watched && item.type == MediaType.MOVIE)
        if (fits) showMessage(text, action = R.string.alarm_setup) { openAlarm(item) } else showMessage(text)
    }

    val alarmIntro = repository.alarmIntro
    fun closeAlarmIntro() = repository.closeAlarmIntro()

    val guestMergePrompt = repository.guestMergePrompt
    val guestNoteVisible = repository.guestNoteVisible
    val guestAddVisible = repository.guestAddVisible

    fun pendingGuestCount(): Int = repository.pendingGuestCount()

    fun addGuestListToAccount(): Boolean = repository.addGuestListToAccount()

    /** Bildirimde tür yoksa kayıt listeden bulunur; yeni girilmişse önce hesabın listesinin inmesi beklenir. */
    suspend fun awaitMediaType(mediaId: Int): MediaType? =
        findMediaType(mediaId) ?: run {
            withTimeoutOrNull(8_000) { repository.isDataLoaded.first { it } }
            findMediaType(mediaId)
        }

    // --- Arkadaşlar ---

    /** Ekran kapansa da başlamış işlem yarıda kesilmez. */
    fun friendAction(block: suspend com.kaan.watchlist.data.repository.FriendsRepository.() -> Unit) {
        viewModelScope.launch { friends.block() }
    }

    /** Arkadaşın profilinden listeye ekleme; yapımın bilgisi alınamazsa false. */
    suspend fun addByKey(id: Int, type: MediaType): Boolean {
        if (myList.value.hasMedia(id, type)) return true
        val session = repository.ownerSession.value
        val item = repository.fetchMediaById(id, type) ?: return false
        if (session != repository.ownerSession.value) return false
        repository.addToList(item, watched = false)
        return true
    }

    // --- Alt bilgi çubuğu ve "Geri al" ---
    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()
    private var messageId = 0

    /** [action]: düğme yazısı; [onUndo] "Geri al" dışında bir iş yapıyorsa verilir. */
    fun showMessage(text: String, highlight: Boolean = false, action: Int = R.string.general_undo, onUndo: (() -> Unit)? = null) {
        _message.value = UiMessage(++messageId, text, onUndo, action, highlight)
    }

    fun dismissMessage(id: Int) {
        if (_message.value?.id == id) _message.value = null
    }

    fun undoMessage(message: UiMessage) {
        if (_message.value?.id != message.id) return
        _message.value = null
        message.onUndo?.invoke()
    }

    // --- Sıradaki bölüm ---
    private val _nextEpisodes = MutableStateFlow<Map<MediaKey, NextEpisode?>>(emptyMap())
    /** Başlanmış dizilerin sıradaki bölümü. Anahtar yoksa henüz bakılmadı, değer null ise yayınlanmış bölüm yok. */
    val nextEpisodes: StateFlow<Map<MediaKey, NextEpisode?>> = _nextEpisodes.asStateFlow()

    private val _hero = MutableStateFlow<HeroState>(HeroState.Loading)
    val hero: StateFlow<HeroState> = _hero.asStateFlow()
    /** Dil değişince bölüm adı yeni dilde yeniden alınsın. */
    private val languageVersion = MutableStateFlow(0)

    private suspend fun seasonDetails(tvId: Int, season: Int): TvSeasonResponseDto? {
        val key = "${tvId}_$season"
        tvSeasonsCache[key]?.let { return it }
        return repository.getTvSeasonDetails(tvId, season)?.also { tvSeasonsCache[key] = it }
    }

    suspend fun findNextEpisode(item: MediaItem): NextEpisode? {
        if (item.type != MediaType.TV) return null
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        return NextEpisodeRules.find(item.watchedEpisodes, item.totalSeasons, today) { season ->
            seasonDetails(item.id, season)?.episodes?.mapNotNull { ep ->
                ep.episodeNumber?.let { EpisodeInfo(it, ep.name, ep.airDate) }
            }
        }
    }

    /** Listem'deki "İzliyorum" kartlarının bilgi satırı için; ekran açıkken çağrılır. */
    suspend fun loadNextEpisodes(items: List<MediaItem>) {
        for (chunk in items.filter { it.type == MediaType.TV && it.watchedEpisodes.isNotEmpty() }.chunked(4)) {
            kotlinx.coroutines.coroutineScope {
                val found = chunk.map { item -> async { item.mediaKey to findNextEpisode(item) } }.awaitAll()
                _nextEpisodes.value = _nextEpisodes.value + found
            }
        }
    }

    /** Ana sayfadaki "İzledim": bölümü işaretler ve "Geri al" sunar. */
    fun markNextWatched(item: MediaItem, next: NextEpisode, text: String) {
        val before = myList.value.findMedia(item.id, item.type) ?: item
        val session = repository.ownerSession.value
        repository.setEpisodeWatched(before, next.season, next.episode, watched = true)
        showMessage(text) {
            if (session == repository.ownerSession.value) {
                repository.undoEpisodeWatched(before, next.season, next.episode)
            }
        }
    }

    /** Uzun basma penceresi: kayıt yoksa izlendi olarak ekler, varsa durumunu değiştirir. */
    fun toggleWatchedOrAdd(item: MediaItem) {
        if (myList.value.hasMedia(item.id, item.type) || favorites.value.hasMedia(item.id, item.type)) {
            repository.toggleWatchedStatus(item)
        } else {
            repository.addToList(item, watched = true)
        }
    }

    /** Listede olmayan yapımın temel bilgisi; detay ekranı açılmadan önce konur. */
    fun cacheMedia(item: MediaItem) {
        if (mediaCache[item.mediaKey] == null) mediaCache[item.mediaKey] = item
    }

    private val _playBackdrops = MutableStateFlow<Map<MediaKey, String>>(emptyMap())
    /** Play'de yarım kalanların geniş görsel yolu (Play yalnızca afişi verir). */
    val playBackdrops: StateFlow<Map<MediaKey, String>> = _playBackdrops.asStateFlow()

    private suspend fun loadPlayBackdrops(items: List<com.kaan.watchlist.util.PlayProgressItem>) {
        for (item in items) {
            val key = item.tmdbId to item.mediaType
            if (key in _playBackdrops.value) continue
            val known = (myList.value.findMedia(item.tmdbId, item.mediaType)
                ?: favorites.value.findMedia(item.tmdbId, item.mediaType)
                ?: mediaCache[key])?.backdropPath
            val path = known ?: repository.getBackdropPath(item.tmdbId, item.mediaType) ?: continue
            _playBackdrops.value = _playBackdrops.value + (key to path)
        }
    }

    fun answerGuestMerge(add: Boolean) {
        repository.answerGuestMerge(add)
    }

    fun findMediaType(mediaId: Int): MediaType? =
        MediaListRules.findType(mediaId, myList.value, favorites.value)
    
    private val _isSearching = MutableStateFlow(false)
    val isSearching = _isSearching.asStateFlow()

    private val searchPrefs by lazy { repository.context.getSharedPreferences("recent_searches", android.content.Context.MODE_PRIVATE) }
    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    init {
        loadHomeData()
        viewModelScope.launch {
            var heroSession = repository.ownerSession.value
            combine(repository.isDataLoaded, myList, repository.ownerSession, languageVersion) { loaded, list, session, language ->
                Triple(loaded, NextEpisodeRules.latestShow(list), session) to language
            }
                .distinctUntilChanged()
                .collectLatest { (state, _) ->
                    val (loaded, show, session) = state
                    if (session != heroSession) {
                        heroSession = session
                        _hero.value = HeroState.Loading
                    }
                    val next = show?.let { findNextEpisode(it) }
                    _hero.value = when {
                        show != null && next != null -> HeroState.Episode(show, next)
                        // Liste inmeden "sıradaki bölüm yok" denmez; internet yoksa yerel liste kullanılır.
                        !loaded && show == null -> {
                            delay(4_000)
                            HeroState.None
                        }
                        else -> HeroState.None
                    }
                }
        }
        loadRecentSearches()
        checkForUpdates()
        loadAnnouncement()
        viewModelScope.launch {
            repository.isDataLoaded.collect { loaded ->
                if (loaded) {
                    repository.syncPlayWatched()
                }
            }
        }
        viewModelScope.launch {
            repository.ownerSession.drop(1).collectLatest {
                clearPreviousOwnerState()
                // Öneriler yeni sahibin listesine göre hazırlansın; internet yoksa sonsuza dek beklenmez.
                withTimeoutOrNull(5_000) { repository.isDataLoaded.first { it } }
                calendar.loadToday()
                loadHomeData()
                repository.syncPlayWatched()
            }
        }
    }

    override fun onCleared() {
        // Önce bu kapanır: liste deposunun kapanması hesap değişimi sanılmasın.
        rounds.shutdown()
        groups.close()
        friends.close()
        repository.close()
    }

    /** Katalog kayıtları önceki sahibin puan/izlenme durumunu taşır; yeni sahibin listesine geçmesin. */
    private fun clearPreviousOwnerState() {
        homeJob?.cancel()
        searchJob?.cancel()
        detailJob?.cancel()
        mediaCache.clear()
        calendar.clear()
        pick.clear()
        _cardDetails.value = emptyMap()
        _isDiscoverLoading.value = true
        _popularMovies.value = emptyList()
        _popularTvShows.value = emptyList()
        _trending.value = emptyList()
        _nowPlaying.value = emptyList()
        _upcoming.value = emptyList()
        _upcomingForUser.value = emptyList()
        _personalRecommendations.value = emptyList()
        _recommendationReasons.value = emptyMap()
        _recommendations.value = emptyList()
        _nextEpisodes.value = emptyMap()
        _message.value = null
        _restore.value = null
        _searchResults.value = emptyList()
        clearRecentSearches()
        _isSearching.value = false
        _selectedMedia.value = null
        _traktDeviceCode.value = null
        _traktImportState.value = ImportState.Idle
        _traktConnected.value = traktRepository.isConnected()
    }

    fun loadHomeData() {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            _isDiscoverLoading.value = true
            _discoverError.value = null
            
            val popMoviesDef = async {
                try { repository.getPopularMovies() } catch (e: Exception) { emptyList<MediaItem>() }
            }
            val popTvDef = async {
                try { repository.getPopularTvShows() } catch (e: Exception) { emptyList<MediaItem>() }
            }
            val trendDef = async {
                try { repository.getTrending() } catch (e: Exception) { emptyList<MediaItem>() }
            }
            val nowPlayDef = async {
                try { repository.getNowPlaying() } catch (e: Exception) { emptyList<MediaItem>() }
            }
            val upcomingDef = async {
                try { repository.getUpcoming() } catch (e: Exception) { emptyList<MediaItem>() }
            }
            val upcomingUserDef = async {
                try { repository.refreshUpcomingInfo() } catch (e: Exception) { emptyList<MediaItem>() }
            }

            // Personal Recommendations Logic
            val currentMyList = repository.myList.value
            val currentFavorites = repository.favorites.value
            val allUserMedia = (currentMyList + currentFavorites).distinctBy { it.mediaKey }
            
            val highlyRated = allUserMedia.filter { (it.userRating ?: 0) >= 7 }
                .sortedByDescending { it.userRating }
                .take(3)
                
            val recentlyWatched = allUserMedia.filter { it.isWatched }
                .sortedByDescending { it.watchedAt ?: 0L }
                .take(3)
                
            val seeds = (highlyRated + recentlyWatched).distinctBy { it.mediaKey }.take(5)
                
            val personalRecsMap = mutableMapOf<MediaKey, Int>()
            val personalRecsReasons = mutableMapOf<MediaKey, String>()
            val fetchedRecs = mutableMapOf<MediaKey, MediaItem>()
            
            if (seeds.isNotEmpty()) {
                val recJobs = seeds.map { seed ->
                    async {
                        try {
                            val recs = repository.getRecommendations(seed.id, seed.type)
                            Pair(seed.title, recs)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
                val results = recJobs.awaitAll().filterNotNull()
                
                val favList = repository.favorites.value
                for ((seedTitle, recs) in results) {
                    for (rec in recs) {
                        val inList = currentMyList.hasMedia(rec.id, rec.type)
                        val inFav = favList.hasMedia(rec.id, rec.type)
                        if (!inList && !inFav) {
                            personalRecsMap[rec.mediaKey] = personalRecsMap.getOrDefault(rec.mediaKey, 0) + 1
                            if (!personalRecsReasons.containsKey(rec.mediaKey)) {
                                personalRecsReasons[rec.mediaKey] = seedTitle
                            }
                            fetchedRecs[rec.mediaKey] = rec
                        }
                    }
                }
            }

            val sortedPersonalRecs = fetchedRecs.values.sortedWith(compareByDescending<MediaItem> { personalRecsMap[it.mediaKey] ?: 0 }
                .thenByDescending { it.voteAverage ?: 0.0 })
                .take(20)

            if (!isActive) return@launch
            _personalRecommendations.value = sortedPersonalRecs.also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _recommendationReasons.value = personalRecsReasons

            _popularMovies.value = popMoviesDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _popularTvShows.value = popTvDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _trending.value = trendDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _nowPlaying.value = nowPlayDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _upcoming.value = upcomingDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            _upcomingForUser.value = upcomingUserDef.await().also { list -> list.forEach { mediaCache[it.mediaKey] = it } }

            if (!isActive) return@launch
            if (_popularMovies.value.isEmpty() && _popularTvShows.value.isEmpty()) {
                _discoverError.value = repository.context.getString(R.string.toast_page_load_error)
            }
            
            _isDiscoverLoading.value = false
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        
        if (query.length < 3) {
            _searchResults.value = emptyList()
            _searchError.value = null
            _isSearching.value = false
            return
        }
        
        searchJob = viewModelScope.launch {
            delay(400) // Debounce for 400ms
            
            _isSearching.value = true
            _searchError.value = null
            try {
                val results = repository.search(query)
                if (!isActive) return@launch
                if (results.isEmpty()) {
                    _searchError.value = repository.context.getString(R.string.err_no_results)
                }
                _searchResults.value = results.also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
            } catch (e: Exception) {
                _searchError.value = repository.context.getString(R.string.err_search_failed, e.localizedMessage ?: "")
            } finally {
                _isSearching.value = false
            }
        }
    }
    
    // --- Son aramalar: yalnızca cihazda durur, çıkışta silinir ---

    fun loadRecentSearches() {
        _recentSearches.value = searchPrefs.getString("queries", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    }

    fun rememberSearch(query: String) {
        _recentSearches.value = com.kaan.watchlist.domain.model.RecentSearches.add(_recentSearches.value, query)
        searchPrefs.edit().putString("queries", _recentSearches.value.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        searchPrefs.edit().clear().apply()
    }

    fun clearSearch() {
        _searchResults.value = emptyList()
    }
    
    fun loadMediaDetails(mediaId: Int, type: MediaType) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            _isLoadingDetails.value = true
            _detailNotFound.value = false

            val baseMedia = myList.value.findMedia(mediaId, type)
                ?: favorites.value.findMedia(mediaId, type)
                ?: mediaCache[mediaId to type]
                ?: repository.fetchMediaById(mediaId, type)
            if (!isActive) return@launch

            _recommendations.value = emptyList()
            _watchProviders.value = null
            _currentSeasonDetails.value = null

            if (baseMedia != null) {
                // First set what we have so UI can show it immediately
                _selectedMedia.value = baseMedia
                loadWatchProviders(baseMedia.id, baseMedia.type)
                loadRecommendations(baseMedia.id, baseMedia.type)
                // Then fetch details
                val detailedMedia = repository.fetchMediaDetails(baseMedia)
                // Bu arada başka bir detay açıldıysa veya hesap değiştiyse geç gelen sonuç yazılmaz.
                if (!isActive) return@launch
                mediaCache[detailedMedia.mediaKey] = detailedMedia
                _selectedMedia.value = detailedMedia
            } else {
                _selectedMedia.value = null
                _detailNotFound.value = true
            }
            _isLoadingDetails.value = false
        }
    }

    fun loadRecommendations(mediaId: Int, type: MediaType) {
        viewModelScope.launch {
            _recommendations.value = repository.getRecommendations(mediaId, type).also { list -> list.forEach { mediaCache[it.mediaKey] = it } }
        }
    }

    fun loadWatchProviders(mediaId: Int, type: MediaType) {
        viewModelScope.launch {
            _watchProviders.value = repository.getWatchProviders(mediaId, type)
        }
    }

    fun loadTvSeasonDetails(tvId: Int, seasonNumber: Int) {
        val cacheKey = "${tvId}_$seasonNumber"
        _currentSeasonKey.value = cacheKey
        _seasonError.value = false
        if (tvSeasonsCache.containsKey(cacheKey)) {
            _currentSeasonDetails.value = tvSeasonsCache[cacheKey]
            return
        }

        viewModelScope.launch {
            val details = repository.getTvSeasonDetails(tvId, seasonNumber)
            if (details != null) {
                tvSeasonsCache[cacheKey] = details
                friends.noteSeason(tvId, seasonNumber, details.episodes?.mapNotNull { it.episodeNumber }?.maxOrNull() ?: 0)
            }
            if (_currentSeasonKey.value == cacheKey) {
                _currentSeasonDetails.value = details
                _seasonError.value = details == null
            }
        }
    }
    
    fun clearSelectedMedia() {
        _selectedMedia.value = null
    }

    fun toggleFavorite(item: MediaItem) {
        repository.toggleFavorite(item)
    }

    fun addToList(item: MediaItem, watched: Boolean) {
        repository.addToList(item, watched)
    }

    fun importList(items: List<Pair<MediaItem, Boolean>>) = repository.importList(items)

    /** Listeden çıkarırken "Geri al" sunulur; puan, not, bölüm ve izlenme bilgisi eksiksiz geri gelir. */
    fun toggleList(item: MediaItem) {
        val removed = repository.captureForUndo(item)
        val session = repository.ownerSession.value
        repository.toggleList(item)
        if (removed != null) {
            showMessage(repository.context.getString(R.string.msg_removed_from_list, removed.item.title)) {
                if (session == repository.ownerSession.value) repository.restoreRemoved(removed)
            }
        }
    }

    fun toggleWatchedStatus(item: MediaItem) {
        repository.toggleWatchedStatus(item)
    }

    fun setUserRating(item: MediaItem, rating: Int?) {
        repository.setUserRating(item, rating)
    }

    fun setEpisodeWatched(item: MediaItem, season: Int, episode: Int, watched: Boolean) {
        repository.setEpisodeWatched(item, season, episode, watched)
    }

    fun setSeasonWatched(item: MediaItem, season: Int, episodeCount: Int, watched: Boolean) {
        repository.setSeasonWatched(item, season, episodeCount, watched)
    }

    fun saveNote(mediaId: Int, note: String) {
        repository.saveNote(mediaId, note)
    }

    fun removeNote(mediaId: Int) {
        repository.removeNote(mediaId)
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        repository.toggleNotifications(enabled)
    }

    fun loadAnnouncement() {
        viewModelScope.launch {
            _currentAnnouncement.value = repository.fetchAnnouncement()
        }
    }

    fun dismissAnnouncement(id: String) {
        repository.dismissAnnouncement(id)
        _currentAnnouncement.value = null
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _updateStatus.value = UpdateStatus.Checking
            _updateStatus.value = updateRepository.checkForUpdates()
        }
    }

    // --- TRAKT.TV ---
    fun isTraktAutoPushEnabled(): Boolean = traktRepository.isAutoPushEnabled()
    fun setTraktAutoPush(enabled: Boolean) {
        traktRepository.setAutoPush(enabled)
    }
    fun getTraktLastSyncSuccessAt(): Long = traktRepository.getLastSyncSuccessAt()
    fun getTraktLastSyncStatus(): String? = traktRepository.getLastSyncStatus()
    fun getTraktLastEnqueueStatus(): String? = traktRepository.getLastEnqueueStatus()
    suspend fun getTraktPendingCount(context: android.content.Context): Int = com.kaan.watchlist.data.repository.TraktSyncQueue.pendingCount(context)
    private val _traktConnected = MutableStateFlow(false)
    val traktConnected: StateFlow<Boolean> = _traktConnected

    val traktConfigured: Boolean get() = traktRepository.isConfigured

    private val _traktImportState = MutableStateFlow<ImportState>(ImportState.Idle)
    val traktImportState: StateFlow<ImportState> = _traktImportState

    private val _traktDeviceCode = MutableStateFlow<com.kaan.watchlist.data.api.DeviceCodeResponse?>(null)
    val traktDeviceCode: StateFlow<com.kaan.watchlist.data.api.DeviceCodeResponse?> = _traktDeviceCode

    fun checkTraktConnection() {
        viewModelScope.launch {
            traktRepository.refreshIfNeeded()
            _traktConnected.value = traktRepository.isConnected()
        }
    }

    fun startTraktAuth() {
        // Bağlantı bir hesaba ait olmalı; misafirken kurulmaz.
        if (!com.kaan.watchlist.data.repository.AuthRepository.isSignedIn) {
            android.widget.Toast.makeText(
                repository.context,
                repository.context.getString(R.string.toast_login_required),
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        viewModelScope.launch {
            _traktDeviceCode.value = null
            val code = traktRepository.startDeviceAuth()
            if (code != null) {
                _traktDeviceCode.value = code
                val success = traktRepository.pollForToken(code.device_code, code.interval, code.expires_in)
                _traktDeviceCode.value = null
                if (success) {
                    _traktConnected.value = true
                }
            }
        }
    }

    fun cancelTraktAuth() {
        _traktDeviceCode.value = null
    }

    fun disconnectTrakt() {
        traktRepository.disconnect()
        _traktConnected.value = false
    }

    fun resetTraktImportState() {
        _traktImportState.value = ImportState.Idle
    }

    fun importFromTrakt() {
        if (_traktImportState.value is ImportState.InProgress) return
        viewModelScope.launch {
            val session = repository.ownerSession.value
            _traktImportState.value = ImportState.InProgress(0, 0)
            val result = traktRepository.importAll { done, total ->
                if (session == repository.ownerSession.value) {
                    _traktImportState.value = ImportState.InProgress(done, total)
                }
            }
            if (session != repository.ownerSession.value) return@launch
            _traktImportState.value = ImportState.Completed(result)
            if (result.errorMessage == null) {
                repository.refreshUpcomingInfo()
                loadHomeData()
                com.kaan.watchlist.widget.WidgetUpdater.requestUpdate(repository.context)
            }
        }
    }

    // --- Sharing ---
    fun shareList(title: String, filter: com.kaan.watchlist.domain.model.ShareFilter, onResult: (com.kaan.watchlist.domain.model.ShareResult) -> Unit) {
        repository.shareList(title, filter, onResult)
    }

    fun onLanguageChanged() {
        _trending.value = emptyList()
        _nowPlaying.value = emptyList()
        _upcoming.value = emptyList()
        _popularMovies.value = emptyList()
        _popularTvShows.value = emptyList()
        _discoverError.value = null
        tvSeasonsCache.clear()
        person.clear()
        pick.clear()
        _cardDetails.value = emptyMap()
        _nextEpisodes.value = emptyMap()
        languageVersion.value++
        loadHomeData()
        
        viewModelScope.launch {
            repository.refreshAllMediaLanguage()
        }
    }

    fun fetchSharedList(code: String, onResult: (com.kaan.watchlist.domain.model.OpenShareResult) -> Unit) {
        repository.fetchSharedList(code, onResult)
    }

    fun getMySharedLists(onResult: (List<com.kaan.watchlist.domain.model.SharedListInfo>?) -> Unit) {
        repository.getMySharedLists(onResult)
    }

    fun removeSharedList(code: String, onResult: (Boolean) -> Unit) {
        repository.removeSharedList(code, onResult)
    }

    fun syncPlayWatched() {
        viewModelScope.launch {
            repository.syncPlayWatched()
        }
    }

    // Play'de devam et: Play'den canlı okunur; listeye, yerel kayda, buluta ve Trakt'a YAZILMAZ.
    private val _playProgress = MutableStateFlow<List<com.kaan.watchlist.util.PlayProgressItem>>(emptyList())
    val playProgress: StateFlow<List<com.kaan.watchlist.util.PlayProgressItem>> = _playProgress.asStateFlow()
    private var playProgressJob: Job? = null

    /** Uygulama öne gelince çağrılır; Play yok/eski/hata ise sıra boş kalır (görünmez). */
    fun refreshPlayProgress() {
        playProgressJob?.cancel()
        playProgressJob = viewModelScope.launch {
            val items = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kaan.watchlist.util.PlayBridgeClient.queryProgress(repository.context)
            }
            _playProgress.value = items.orEmpty()
            loadPlayBackdrops(items.orEmpty())
        }
    }
}

private val deletionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

data class RestorePreview(val data: OwnerData, val summary: BackupSummary, val skipped: Int)

sealed class DeletionState {
    object Idle : DeletionState()
    object Running : DeletionState()
    data class Failed(val result: DeletionResult) : DeletionState()
}

/**
 * Ekranın altında kısa süre görünen bilgi; [onUndo] varsa [action] yazılı düğme (genelde "Geri al") çıkar.
 * [highlight]: açık zeminli ve daha uzun duran bilgi.
 */
data class UiMessage(val id: Int, val text: String, val onUndo: (() -> Unit)?, val action: Int = R.string.general_undo, val highlight: Boolean = false)

/** Ana sayfanın büyük alanı: sıradaki bölüm varsa o, yoksa ekran Play'e veya trendlere düşer. */
sealed class HeroState {
    object Loading : HeroState()
    object None : HeroState()
    data class Episode(val show: MediaItem, val next: NextEpisode) : HeroState()
}

sealed class ImportState {
    object Idle : ImportState()
    data class InProgress(val done: Int, val total: Int) : ImportState()
    data class Completed(val result: com.kaan.watchlist.data.repository.ImportResult) : ImportState()
}

/** Veri katmanı ViewModel ile birlikte kurulur; ekran yeniden oluşunca ikinci bir kopyası açılmaz. */
class MediaViewModelFactory(private val context: android.content.Context) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MediaViewModel::class.java)) {
            val repository = MediaRepository(context)
            val traktRepository = com.kaan.watchlist.data.repository.TraktRepository(context, repository)
            @Suppress("UNCHECKED_CAST")
            val friends = com.kaan.watchlist.data.repository.FriendsRepository(context, repository)
            return MediaViewModel(repository, traktRepository, friends, GroupListRepository(context, repository, friends)) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
