package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.BuildConfig
import com.example.autopilot.AutopilotController
import com.example.autopilot.AutopilotJob
import com.example.autopilot.LiveLauncher
import com.example.data.local.UserPreferencesDataStore
import com.example.data.remote.ApiResult
import com.example.data.remote.AppUpdateChecker
import com.example.data.remote.AppUpdateInfo
import com.example.data.remote.ImportedWatchlistBatch
import com.example.data.remote.OmdbApi
import com.example.data.remote.QrCodeGenerator
import com.example.data.remote.TmdbApi
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktDeviceCode
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktPollResult
import com.example.data.remote.UpdateCheckResult
import com.example.data.remote.WatchlistImporter
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.MediaHubRepository
import com.example.model.CalendarEntry
import com.example.model.EpisodeProgress
import com.example.model.EpisodeSummary
import com.example.model.GenreAffinityProfile
import com.example.model.HouseholdProfile
import com.example.model.LiveSlot
import com.example.model.MediaType
import com.example.model.RecommendationPick
import com.example.model.SearchFilter
import com.example.model.SeasonSummary
import com.example.model.SortOption
import com.example.model.TvLaunchCommand
import com.example.model.UiState
import com.example.model.UpNextItem
import com.example.model.UpNextViewMode
import com.example.model.UserAccount
import com.example.model.UserWatchlist
import com.example.model.VodAppTarget
import com.example.model.VodLaunchMode
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.model.WatchlistEntry
import com.example.worker.EpisodeReleaseWorker
import com.example.worker.WatchCompletionWorker
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class TraktPairingUi(
    val isPairing: Boolean = false,
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val qrBitmap: Bitmap? = null,
    val statusMessage: String? = null
)

data class MediaDetailState(
    val isLoading: Boolean = false,
    val title: VodTitle? = null,
    val seasons: List<SeasonSummary> = emptyList(),
    val selectedSeason: Int = 1,
    val episodesLoading: Boolean = false
)

data class ActiveWatchSession(
    val title: VodTitle,
    val startedAtMs: Long,
    val runtimeMinutes: Int,
    val season: Int? = null,
    val episode: Int? = null
)

data class AutopilotSetupPrompt(
    val target: VodAppTarget,
    val item: VodTitle,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val episodeAirDate: String? = null,
    val forceAutoPlay: Boolean? = null
)

sealed interface UpdateCheckUiState {
    data object Idle : UpdateCheckUiState
    data object Checking : UpdateCheckUiState
    data class UpToDate(val versionName: String, val versionCode: Int) : UpdateCheckUiState
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckUiState
    data class Error(val message: String) : UpdateCheckUiState
}

sealed interface WatchlistImportUiState {
    data object Idle : WatchlistImportUiState
    data class Loading(val sourceLabel: String) : WatchlistImportUiState
    data class ReadyToConfirm(
        val sourceLabel: String,
        val batches: List<ImportedWatchlistBatch>
    ) : WatchlistImportUiState {
        val totalItems: Int get() = batches.sumOf { it.items.size }
    }
    data class Importing(val progressText: String) : WatchlistImportUiState
    data class Completed(val summary: String) : WatchlistImportUiState
    data class Error(val message: String) : WatchlistImportUiState
}

class MainViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val displayName: String,
    private val firestoreRepo: FirestoreSyncRepository,
    private val mediaRepo: MediaHubRepository,
    private val tmdbApi: TmdbApi,
    private val traktAuth: TraktAuthManager,
    private val traktHub: TraktHubManager,
    private val prefs: UserPreferencesDataStore,
    private val omdbApi: OmdbApi = OmdbApi(),
    private val updateChecker: AppUpdateChecker = AppUpdateChecker()
) : ViewModel() {

    private companion object {
        const val STOP_TIMEOUT_MS = 5000L
    }

    // --- ACCOUNT & CLOUD SYNC STREAMS (Two-tier Flow unwrapping) ---

    val accountState: StateFlow<UiState<UserAccount?>> = firestoreRepo.observeUserAccount(currentUserId)
        .map<UserAccount?, UiState<UserAccount?>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load account")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val profilesState: StateFlow<UiState<List<HouseholdProfile>>> = firestoreRepo.observeProfiles(currentUserId)
        .map<List<HouseholdProfile>, UiState<List<HouseholdProfile>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load profiles")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val watchlistsState: StateFlow<UiState<List<UserWatchlist>>> = firestoreRepo.observeWatchlists(currentUserId)
        .map<List<UserWatchlist>, UiState<List<UserWatchlist>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load watchlists")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val watchlistItemsState: StateFlow<UiState<List<WatchlistEntry>>> = firestoreRepo.observeWatchlistItems(currentUserId)
        .map<List<WatchlistEntry>, UiState<List<WatchlistEntry>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load watchlist items")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val watchedHistoryState: StateFlow<UiState<List<WatchedRecord>>> = firestoreRepo.observeWatchedHistory(currentUserId)
        .map<List<WatchedRecord>, UiState<List<WatchedRecord>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load watched history")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val episodeProgressState: StateFlow<UiState<List<EpisodeProgress>>> = firestoreRepo.observeEpisodeProgress(currentUserId)
        .map<List<EpisodeProgress>, UiState<List<EpisodeProgress>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFirestoreError(error, "Failed to load episode progress")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private fun <T> unwrapFirestoreError(error: Throwable, fallback: String): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        return UiState.Error(rootError.localizedMessage ?: fallback)
    }

    // --- CONNECTIVITY, OFFLINE CACHE & PREFERENCES ---

    val isOnline: StateFlow<Boolean> = mediaRepo.observeOnlineState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), mediaRepo.isOnlineNow())

    val pendingSyncCount: StateFlow<Int> = mediaRepo.observePendingSyncCount(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val pinnedOfflineTitles: StateFlow<List<VodTitle>> = mediaRepo.pinnedOfflineMediaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val isTraktConnected: StateFlow<Boolean> = combine(prefs.isTraktConnected, accountState) { localConnected, accState ->
        val acc = (accState as? UiState.Success)?.data
        val cloudConnected = acc != null && (acc.traktAccessToken.isNotBlank() || acc.traktRefreshToken.isNotBlank())
        localConnected || cloudConnected
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val isTraktActive: StateFlow<Boolean> = combine(prefs.traktSyncEnabledFlow, isTraktConnected) { syncEnabled, connected ->
        syncEnabled && connected
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val darkModeEnabled: StateFlow<Boolean> = combine(accountState, prefs.darkModeFlow) { accState, localDark ->
        (accState as? UiState.Success)?.data?.darkModeEnabled ?: localDark
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val activeProfileId: StateFlow<String> = combine(accountState, prefs.activeProfileIdFlow) { accState, localProf ->
        (accState as? UiState.Success)?.data?.activeProfileId ?: localProf
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "prof_main")

    val upNextViewMode: StateFlow<UpNextViewMode> = combine(accountState, prefs.upNextViewModeFlow) { accState, localMode ->
        val cloudMode = (accState as? UiState.Success)?.data?.upNextViewMode?.takeIf { it.isNotBlank() }
        UpNextViewMode.fromKey(cloudMode ?: localMode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UpNextViewMode.BOTH)

    val updateFeedUrl: StateFlow<String> = combine(accountState, prefs.updateFeedUrlFlow) { accState, localFeed ->
        val cloudFeed = (accState as? UiState.Success)?.data?.updateFeedUrl
        if (!cloudFeed.isNullOrBlank()) cloudFeed else localFeed
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val lastUpdateCheckMs: StateFlow<Long> = prefs.lastUpdateCheckMsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0L)

    val tvPreviewLandscape: StateFlow<Boolean> = prefs.tvPreviewLandscapeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val vodLaunchMode: StateFlow<VodLaunchMode> = combine(accountState, prefs.vodLaunchModeFlow) { accState, localMode ->
        val cloudMode = (accState as? UiState.Success)?.data?.vodLaunchMode?.takeIf { it.isNotBlank() }
        VodLaunchMode.fromKey(cloudMode ?: localMode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VodLaunchMode.BUILT_IN_AUTOPILOT)

    val autoPlayOnLaunch: StateFlow<Boolean> = combine(accountState, prefs.autoPlayOnLaunchFlow) { accState, localAutoPlay ->
        (accState as? UiState.Success)?.data?.autoPlayOnLaunch ?: localAutoPlay
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val tvReceiverEnabled: StateFlow<Boolean> = prefs.tvReceiverEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val homeWatchlistIds: StateFlow<Set<String>> = combine(
        accountState,
        prefs.homeWatchlistIdsJsonFlow,
        activeProfileId,
        watchlistsState
    ) { accState, localJson, profId, wlState ->
        val allLists = (wlState as? UiState.Success)?.data.orEmpty()
        val profileLists = allLists.filter { it.profileId == profId }.ifEmpty { allLists }
        val validIds = profileLists.map { it.id }.toSet()
        val cloudJson = (accState as? UiState.Success)?.data?.homeWatchlistIdsJson.orEmpty()
        val effectiveJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
        val map = parseHomeWatchlistsJson(effectiveJson)
        val saved = map[profId]
        if (saved != null) {
            saved.filter { it in validIds }.toSet()
        } else {
            setOfNotNull(profileLists.firstOrNull()?.id)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val dismissedUpNextKeys: StateFlow<Set<String>> = combine(
        accountState,
        prefs.dismissedUpNextJsonFlow,
        activeProfileId
    ) { accState, localJson, profId ->
        val cloudJson = (accState as? UiState.Success)?.data?.dismissedUpNextJson.orEmpty()
        val effectiveJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
        parseHomeWatchlistsJson(effectiveJson)[profId].orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val dismissedRecommendedKeys: StateFlow<Set<String>> = combine(
        accountState,
        prefs.dismissedRecommendedJsonFlow,
        activeProfileId
    ) { accState, localJson, profId ->
        val cloudJson = (accState as? UiState.Success)?.data?.dismissedRecommendedJson.orEmpty()
        val effectiveJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
        parseHomeWatchlistsJson(effectiveJson)[profId].orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    // --- SEARCH, FILTER & CATALOG ---

    private val _filter = MutableStateFlow(SearchFilter(mediaType = MediaType.SHOW))
    val filter = _filter.asStateFlow()

    private val _catalogResults = MutableStateFlow<List<VodTitle>>(emptyList())
    val catalogResults = _catalogResults.asStateFlow()

    private val _isCatalogLoading = MutableStateFlow(false)
    val isCatalogLoading = _isCatalogLoading.asStateFlow()

    private val _catalogWarning = MutableStateFlow<String?>(null)
    val catalogWarning = _catalogWarning.asStateFlow()

    private val _availableGenres = MutableStateFlow<List<String>>(emptyList())
    val availableGenres = _availableGenres.asStateFlow()

    // --- RECOMMENDATIONS, UP NEXT & 3-WEEK CALENDAR ---

    private val _recommendations = MutableStateFlow<List<RecommendationPick>>(emptyList())
    val recommendations = _recommendations.asStateFlow()

    private val _affinityProfile = MutableStateFlow<GenreAffinityProfile?>(null)
    val affinityProfile = _affinityProfile.asStateFlow()

    private val _traktUpNext = MutableStateFlow<List<UpNextItem>>(emptyList())
    val traktUpNext = _traktUpNext.asStateFlow()

    private val _enrichedUpNext = MutableStateFlow<List<UpNextItem>>(emptyList())
    val enrichedUpNext = _enrichedUpNext.asStateFlow()

    private val _calendarEntries = MutableStateFlow<List<CalendarEntry>>(emptyList())
    val calendarEntries = _calendarEntries.asStateFlow()

    private val _isCalendarLoading = MutableStateFlow(false)
    val isCalendarLoading = _isCalendarLoading.asStateFlow()

    // --- DETAIL, TRAKT PAIRING & ACTIVE WATCH SESSION ---

    private val _detailState = MutableStateFlow(MediaDetailState())
    val detailState = _detailState.asStateFlow()

    private val _traktPairing = MutableStateFlow(TraktPairingUi())
    val traktPairing = _traktPairing.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveWatchSession?>(null)
    val activeSession = _activeSession.asStateFlow()

    private val _updateCheckState = MutableStateFlow<UpdateCheckUiState>(UpdateCheckUiState.Idle)
    val updateCheckState = _updateCheckState.asStateFlow()

    private val _importState = MutableStateFlow<WatchlistImportUiState>(WatchlistImportUiState.Idle)
    val importState = _importState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private val _incomingTvCommand = MutableStateFlow<TvLaunchCommand?>(null)
    val incomingTvCommand = _incomingTvCommand.asStateFlow()

    private val _beamedNavigationEvents = MutableSharedFlow<VodTitle>(extraBufferCapacity = 4)
    val beamedNavigationEvents = _beamedNavigationEvents.asSharedFlow()

    private val _autopilotEnabledFlag = MutableStateFlow(AutopilotController.isServiceEnabled(appContext))
    val isAutopilotServiceEnabled: StateFlow<Boolean> = combine(
        _autopilotEnabledFlag,
        AutopilotController.serviceConnected
    ) { flagEnabled, liveConnected ->
        flagEnabled || liveConnected
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        AutopilotController.isServiceEnabled(appContext)
    )

    val activeAutopilotJob: StateFlow<AutopilotJob?> = AutopilotController.activeJob

    private val _autopilotSetupPrompt = MutableStateFlow<AutopilotSetupPrompt?>(null)
    val autopilotSetupPrompt = _autopilotSetupPrompt.asStateFlow()

    // --- LIVE TV GUIDE & AUTO-TUNING (EMBER) ---

    private val _liveSlots = MutableStateFlow<List<LiveSlot>>(emptyList())
    val liveSlots = _liveSlots.asStateFlow()

    private val _isLiveLoading = MutableStateFlow(false)
    val isLiveLoading = _isLiveLoading.asStateFlow()

    private val _liveError = MutableStateFlow<String?>(null)
    val liveError = _liveError.asStateFlow()

    private val _liveCategory = MutableStateFlow("all")
    val liveCategory = _liveCategory.asStateFlow()

    private val _liveSearchQuery = MutableStateFlow("")
    val liveSearchQuery = _liveSearchQuery.asStateFlow()

    val starredLiveSlugs: StateFlow<Set<String>> = prefs.starredLiveChannelsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val isRestrictedAccessibility: Boolean
        get() = AutopilotController.isRestrictedSettings(appContext)

    private val handledTvCommandIds = mutableSetOf<String>()
    private var localDeviceId: String = ""

    private val _upNextRefreshTrigger = MutableStateFlow(0)
    private var lastAppOpenRefreshMs: Long = 0L

    private var searchJob: Job? = null
    private var liveSearchJob: Job? = null

    val isTmdbConfigured: Boolean
        get() = tmdbApi.isConfigured()

    val isTraktConfigured: Boolean
        get() = traktAuth.isClientConfigured()

    val isOmdbConfigured: Boolean
        get() = omdbApi.isConfigured()

    init {
        // Persist Trakt OAuth tokens to Firestore so Trakt stays connected across restarts & linked devices
        traktAuth.setOnTokensUpdatedListener { access, refresh, expiresAt ->
            firestoreRepo.updateAccountPreferences(
                traktAccessToken = access,
                traktRefreshToken = refresh,
                traktExpiresAt = expiresAt
            )
        }

        viewModelScope.launch {
            try {
                firestoreRepo.ensureUserInitialized(displayName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MainViewModel", "ensureUserInitialized failed on startup", e)
            }
            try {
                _availableGenres.value = mediaRepo.fetchAvailableGenres()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MainViewModel", "fetchAvailableGenres failed on startup", e)
            }
            refreshCatalogNow()
            refreshUpNextNow(showToast = false)
            refreshCalendarNow()
        }

        // Mirror synced cloud account settings & Trakt tokens into local DataStore so every linked device stays aligned
        viewModelScope.launch {
            accountState.collect { accState ->
                val acc = (accState as? UiState.Success)?.data ?: return@collect
                prefs.setActiveProfileId(acc.activeProfileId)
                prefs.setDarkMode(acc.darkModeEnabled)
                prefs.setNotificationsEnabled(acc.notificationsEnabled)
                if (acc.homeWatchlistIdsJson.isNotBlank() && acc.homeWatchlistIdsJson != "{}") {
                    prefs.setHomeWatchlistIdsJson(acc.homeWatchlistIdsJson)
                }
                if (acc.dismissedUpNextJson.isNotBlank() && acc.dismissedUpNextJson != "{}") {
                    prefs.setDismissedUpNextJson(acc.dismissedUpNextJson)
                }
                if (acc.dismissedRecommendedJson.isNotBlank() && acc.dismissedRecommendedJson != "{}") {
                    prefs.setDismissedRecommendedJson(acc.dismissedRecommendedJson)
                }
                if (acc.upNextViewMode.isNotBlank()) {
                    prefs.setUpNextViewMode(acc.upNextViewMode)
                }
                if (acc.updateFeedUrl.isNotBlank()) {
                    prefs.setUpdateFeedUrl(acc.updateFeedUrl)
                }
                if (acc.vodLaunchMode.isNotBlank()) {
                    prefs.setVodLaunchMode(acc.vodLaunchMode)
                }
                prefs.setAutoPlayOnLaunch(acc.autoPlayOnLaunch)
                val restoredTrakt = traktAuth.restoreFromCloudIfNeeded(
                    cloudAccess = acc.traktAccessToken,
                    cloudRefresh = acc.traktRefreshToken,
                    cloudExpiresAt = acc.traktExpiresAt
                )
                if (restoredTrakt) {
                    refreshUpNextNow(showToast = false)
                    refreshCalendarNow()
                }
            }
        }

        // Real-time TV Receiver: listens for Play on TV launch commands beamed from linked phones/tablets
        viewModelScope.launch {
            localDeviceId = prefs.getOrCreateDeviceId()
            combine(
                tvReceiverEnabled,
                firestoreRepo.observePendingTvCommands(currentUserId).catch { emit(emptyList()) }
            ) { receiverOn, commands ->
                if (receiverOn) commands else emptyList()
            }.collect { pendingCommands ->
                val nowSec = System.currentTimeMillis() / 1000L
                val fresh = pendingCommands.firstOrNull { cmd ->
                    cmd.id.isNotBlank() &&
                        cmd.id !in handledTvCommandIds &&
                        cmd.sourceDeviceId != localDeviceId &&
                        (cmd.createdAt == null || (nowSec - cmd.createdAt.seconds) <= 300L)
                } ?: return@collect

                handledTvCommandIds.add(fresh.id)
                val targetItem = fresh.toVodTitle()
                val seasonArg = fresh.seasonNumber.toInt().takeIf { it > 0 }
                val episodeArg = fresh.episodeNumber.toInt().takeIf { it > 0 }
                val epSuffix = if (seasonArg != null && episodeArg != null) " (S%02dE%02d)".format(seasonArg, episodeArg) else ""
                val shouldAutoPlay = fresh.autoPlay || autoPlayOnLaunch.value

                if (shouldAutoPlay) {
                    firestoreRepo.updateTvCommandStatus(fresh.id, "EXECUTED")
                    _snackbarEvents.tryEmit("Beamed from ${fresh.sourceDeviceName}: Launching '${fresh.title}'$epSuffix…")
                    val resolvedTarget = VodAppTarget.fromKey(fresh.targetVodApp)
                    launchOnVodApp(
                        target = resolvedTarget,
                        item = targetItem,
                        season = seasonArg,
                        episode = episodeArg,
                        episodeTitle = fresh.episodeTitle.takeIf { it.isNotBlank() },
                        forceAutoPlay = true
                    )
                } else {
                    _incomingTvCommand.value = fresh
                    openMediaDetail(targetItem)
                    _beamedNavigationEvents.tryEmit(targetItem)
                }
            }
        }

        // Auto-flush offline queue when connectivity returns
        viewModelScope.launch {
            isOnline.collect { online ->
                if (online) {
                    val flushed = mediaRepo.flushOfflineQueue(currentUserId)
                    if (flushed > 0) {
                        _snackbarEvents.tryEmit("Synced $flushed offline change(s) to cloud")
                    }
                }
            }
        }

        // Recompute recommendations when history, watchlists, or dismissed items update
        viewModelScope.launch {
            combine(
                combine(profilesState, watchedHistoryState, watchlistItemsState, activeProfileId) { profState, histState, wlState, profId ->
                    val profiles = (profState as? UiState.Success)?.data.orEmpty()
                    val activeProf = profiles.firstOrNull { it.id == profId } ?: profiles.firstOrNull()
                    val history = (histState as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
                    val entries = (wlState as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
                    Triple(activeProf, history, entries)
                },
                catalogResults,
                dismissedRecommendedKeys
            ) { triple, catalog, dismissed ->
                Triple(triple, catalog, dismissed)
            }.collect { (triple, catalog, dismissed) ->
                try {
                    val (affinity, picks) = mediaRepo.computePersonalizedRecommendations(
                        profile = triple.first,
                        watchedHistory = triple.second,
                        watchlistEntries = triple.third,
                        catalogFallback = catalog,
                        dismissedRecommendedKeys = dismissed
                    )
                    _affinityProfile.value = affinity
                    _recommendations.value = picks
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Recommendation computation failed", e)
                }
            }
        }

        // Recompute enriched Up Next whenever progress, dismissals, or app-open refresh trigger updates
        viewModelScope.launch {
            combine(
                combine(_traktUpNext, watchedHistoryState, watchlistItemsState, episodeProgressState, activeProfileId) { traktList, histState, wlState, epState, profId ->
                    val history = (histState as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
                    val entries = (wlState as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
                    val eps = (epState as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
                    Triple(traktList, history to entries, eps)
                },
                dismissedUpNextKeys,
                _upNextRefreshTrigger
            ) { triple, dismissed, _ ->
                triple to dismissed
            }.collect { (triple, dismissed) ->
                try {
                    _enrichedUpNext.value = mediaRepo.buildEnrichedUpNext(
                        traktItems = triple.first,
                        watchedHistory = triple.second.first,
                        watchlistEntries = triple.second.second,
                        episodeProgress = triple.third,
                        dismissedUpNextKeys = dismissed
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Up Next enrichment failed", e)
                }
            }
        }
    }

    // --- SEARCH & FILTER ACTIONS ---

    fun updateSearchQuery(query: String) {
        _filter.value = _filter.value.copy(query = query)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(380L)
            refreshCatalogNow()
        }
    }

    fun updateFilter(transform: (SearchFilter) -> SearchFilter) {
        _filter.value = transform(_filter.value)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            refreshCatalogNow()
        }
    }

    fun resetFilters(preserveMediaType: MediaType? = null) {
        val currentQuery = _filter.value.query
        _filter.value = SearchFilter(query = currentQuery, mediaType = preserveMediaType)
        viewModelScope.launch { refreshCatalogNow() }
    }

    fun refreshCatalogNow() {
        viewModelScope.launch {
            _isCatalogLoading.value = true
            val (results, warning) = mediaRepo.searchAggregatedCatalog(_filter.value)
            _catalogResults.value = results
            _catalogWarning.value = warning
            _isCatalogLoading.value = false
        }
    }

    fun refreshDiscoverAndUpNext() {
        refreshCatalogNow()
        refreshUpNextNow(showToast = false)
    }

    fun refreshWatchlistsNow() {
        viewModelScope.launch {
            val flushed = mediaRepo.flushOfflineQueue(currentUserId)
            firestoreRepo.ensureUserInitialized(displayName)
            refreshUpNextNow(showToast = false)
            _snackbarEvents.tryEmit(
                if (flushed > 0) "Synced $flushed queued change(s) & refreshed watchlists"
                else "Watchlists refreshed"
            )
        }
    }

    fun refreshUpNextOnAppOpen() {
        val now = System.currentTimeMillis()
        if (now - lastAppOpenRefreshMs < 3000L) return
        lastAppOpenRefreshMs = now
        refreshUpNextNow(showToast = false)
    }

    fun refreshUpNextNow(showToast: Boolean = true) {
        viewModelScope.launch {
            if (isTraktActive.value && prefs.isTraktActive()) {
                val fetched = traktHub.fetchUpNextEpisodes()
                if (fetched.isNotEmpty()) {
                    _traktUpNext.value = fetched
                }
            }
            _upNextRefreshTrigger.value = _upNextRefreshTrigger.value + 1
            if (showToast) {
                _snackbarEvents.tryEmit("Up Next refreshed")
            }
        }
    }

    fun dismissUpNextShow(showMediaKey: String, title: String) {
        viewModelScope.launch {
            val profId = activeProfileId.value
            val cloudJson = (accountState.value as? UiState.Success)?.data?.dismissedUpNextJson.orEmpty()
            val localJson = prefs.dismissedUpNextJsonFlow.first()
            val baseJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
            val map = parseHomeWatchlistsJson(baseJson).toMutableMap()
            val currentSet = (map[profId] ?: dismissedUpNextKeys.value).toMutableSet()
            currentSet.add(showMediaKey)
            map[profId] = currentSet
            val serialized = serializeHomeWatchlistsJson(map)
            prefs.setDismissedUpNextJson(serialized)
            firestoreRepo.updateAccountPreferences(dismissedUpNextJson = serialized)
            _snackbarEvents.tryEmit("Removed '$title' from Up Next")
        }
    }

    fun dismissRecommendedItem(mediaKey: String, title: String) {
        viewModelScope.launch {
            val profId = activeProfileId.value
            val cloudJson = (accountState.value as? UiState.Success)?.data?.dismissedRecommendedJson.orEmpty()
            val localJson = prefs.dismissedRecommendedJsonFlow.first()
            val baseJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
            val map = parseHomeWatchlistsJson(baseJson).toMutableMap()
            val currentSet = (map[profId] ?: dismissedRecommendedKeys.value).toMutableSet()
            currentSet.add(mediaKey)
            map[profId] = currentSet
            val serialized = serializeHomeWatchlistsJson(map)
            prefs.setDismissedRecommendedJson(serialized)
            firestoreRepo.updateAccountPreferences(dismissedRecommendedJson = serialized)
            _snackbarEvents.tryEmit("Removed '$title' from Recommended")
        }
    }

    fun emitSnackbarMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun refreshCalendarNow() {
        viewModelScope.launch {
            _isCalendarLoading.value = true
            val profId = activeProfileId.value
            val history = (watchedHistoryState.value as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
            val entries = (watchlistItemsState.value as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
            val eps = (episodeProgressState.value as? UiState.Success)?.data.orEmpty().filter { it.profileId == profId }
            _calendarEntries.value = mediaRepo.loadReleaseCalendar(history, entries, eps)
            _isCalendarLoading.value = false
        }
    }

    // --- LIVE TV GUIDE ACTIONS ---

    fun refreshLiveTvNow(showToast: Boolean = false) {
        viewModelScope.launch {
            _isLiveLoading.value = true
            _liveError.value = null
            val cat = _liveCategory.value
            val query = _liveSearchQuery.value.trim().takeIf { it.isNotEmpty() }
            val starred = starredLiveSlugs.value.toList()
            val result = if (cat == "starred") {
                if (starred.isEmpty()) {
                    ApiResult.Success(com.example.model.LiveNowResult(results = emptyList()))
                } else {
                    mediaRepo.fetchLiveGuide(category = null, starredSlugs = starred, query = query)
                }
            } else {
                mediaRepo.fetchLiveGuide(
                    category = cat.takeIf { it != "all" },
                    starredSlugs = null,
                    query = query
                )
            }
            when (result) {
                is ApiResult.Success -> {
                    _liveSlots.value = result.data.results
                    if (showToast) _snackbarEvents.tryEmit("Live TV guide refreshed (${result.data.results.size} channels)")
                }
                is ApiResult.Error -> {
                    _liveError.value = result.message
                }
            }
            _isLiveLoading.value = false
        }
    }

    fun selectLiveCategory(categoryKey: String) {
        if (_liveCategory.value == categoryKey && _liveSlots.value.isNotEmpty()) return
        _liveCategory.value = categoryKey
        refreshLiveTvNow(showToast = false)
    }

    fun updateLiveSearchQuery(query: String) {
        _liveSearchQuery.value = query
        liveSearchJob?.cancel()
        liveSearchJob = viewModelScope.launch {
            delay(380L)
            refreshLiveTvNow(showToast = false)
        }
    }

    fun toggleStarLiveChannel(slug: String, channelName: String) {
        viewModelScope.launch {
            val current = starredLiveSlugs.value.toMutableSet()
            val added = if (slug in current) {
                current.remove(slug)
                false
            } else {
                current.add(slug)
                true
            }
            prefs.setStarredLiveChannels(current)
            _snackbarEvents.tryEmit(
                if (added) "Starred $channelName" else "Removed $channelName from Starred"
            )
            if (_liveCategory.value == "starred") {
                refreshLiveTvNow(showToast = false)
            }
        }
    }

    fun tuneLiveChannel(slot: LiveSlot) {
        val ch = slot.channel
        val apps = LiveLauncher.appsFor(appContext, ch.app)
        val targetApp = apps.firstOrNull()
        if (targetApp == null) {
            val needed = LiveLauncher.needed(ch.app)
            val numHint = ch.number?.let { " (Ch. ${LiveLauncher.spaced(it)})" }.orEmpty()
            _snackbarEvents.tryEmit("Install $needed on your vSeeBox to watch ${ch.name}$numHint")
            return
        }
        val opened = LiveLauncher.open(appContext, targetApp, ch.number, ch.name)
        if (opened) {
            val appName = LiveLauncher.name(appContext, targetApp)
            val chText = ch.number?.let { "Ch. $it • " }.orEmpty()
            _snackbarEvents.tryEmit("Opening $chText${ch.name} in $appName")
        } else {
            _snackbarEvents.tryEmit("Could not open ${targetApp.fallbackName}")
        }
    }

    fun setUpNextViewMode(mode: UpNextViewMode) {
        viewModelScope.launch {
            prefs.setUpNextViewMode(mode.key)
            firestoreRepo.updateAccountPreferences(upNextViewMode = mode.key)
        }
    }

    fun syncAllDevicesNow() {
        viewModelScope.launch {
            val flushed = mediaRepo.flushOfflineQueue(currentUserId)
            firestoreRepo.ensureUserInitialized(displayName)
            refreshCatalogNow()
            refreshCalendarNow()
            refreshUpNextNow(showToast = false)
            _snackbarEvents.tryEmit(
                if (flushed > 0) {
                    "Synced $flushed queued change(s) across all linked devices"
                } else {
                    "Cloud sync up to date across all devices linked to your Google account"
                }
            )
        }
    }

    // --- DETAIL & EPISODE PROGRESS ---

    fun openMediaDetail(seed: VodTitle) {
        viewModelScope.launch {
            _detailState.value = MediaDetailState(isLoading = true, title = seed)
            val (enriched, seasons) = mediaRepo.loadFullTitleDetails(seed)
            val firstSeason = seasons.firstOrNull()?.seasonNumber ?: 1
            _detailState.value = MediaDetailState(
                isLoading = false,
                title = enriched,
                seasons = seasons,
                selectedSeason = firstSeason
            )
        }
    }

    fun refreshCurrentMediaDetail() {
        val currentTitle = _detailState.value.title ?: return
        openMediaDetail(currentTitle)
        _snackbarEvents.tryEmit("Refreshing details for '${currentTitle.title}'")
    }

    fun selectSeason(seasonNumber: Int) {
        val current = _detailState.value
        val title = current.title ?: return
        val existingSeason = current.seasons.firstOrNull { it.seasonNumber == seasonNumber }
        if (existingSeason != null && existingSeason.episodes.isNotEmpty()) {
            _detailState.value = current.copy(selectedSeason = seasonNumber)
            return
        }
        viewModelScope.launch {
            _detailState.value = current.copy(selectedSeason = seasonNumber, episodesLoading = true)
            val eps = mediaRepo.loadSeasonEpisodes(title.mediaKey, title.tmdbId, seasonNumber, showTitle = title)
            val updatedSeasons = _detailState.value.seasons.map { s ->
                if (s.seasonNumber == seasonNumber) s.copy(episodes = eps) else s
            }
            _detailState.value = _detailState.value.copy(
                seasons = updatedSeasons,
                episodesLoading = false
            )
        }
    }

    fun toggleEpisodeWatched(
        show: VodTitle,
        season: Int,
        episode: Int,
        episodeTitle: String,
        watched: Boolean,
        airDate: String? = null
    ) {
        if (watched && com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(airDate, fallbackYear = show.releaseYear.takeIf { it > 0 })) {
            _snackbarEvents.tryEmit(com.example.data.repository.WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        viewModelScope.launch {
            val profId = activeProfileId.value
            mediaRepo.toggleEpisodeOfflineFirst(
                userId = currentUserId,
                profileId = profId,
                showTitle = show,
                seasonNumber = season,
                episodeNumber = episode,
                episodeTitle = episodeTitle,
                watched = watched
            )
            if (watched) {
                if (show.mediaKey in dismissedUpNextKeys.value) {
                    val cloudJson = (accountState.value as? UiState.Success)?.data?.dismissedUpNextJson.orEmpty()
                    val localJson = prefs.dismissedUpNextJsonFlow.first()
                    val baseJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
                    val map = parseHomeWatchlistsJson(baseJson).toMutableMap()
                    val currentSet = (map[profId] ?: dismissedUpNextKeys.value).toMutableSet()
                    if (currentSet.remove(show.mediaKey)) {
                        map[profId] = currentSet
                        val serialized = serializeHomeWatchlistsJson(map)
                        prefs.setDismissedUpNextJson(serialized)
                        firestoreRepo.updateAccountPreferences(dismissedUpNextJson = serialized)
                    }
                }
                val totalEps = show.totalEpisodes.coerceAtLeast(1)
                val currentEpList = (episodeProgressState.value as? UiState.Success)?.data.orEmpty()
                    .filter { it.profileId == profId && it.showMediaKey == show.mediaKey && it.watched }
                val pct = (((currentEpList.size + 1) * 100) / totalEps).coerceIn(1, 100)
                mediaRepo.saveWatchedOfflineFirst(
                    userId = currentUserId,
                    profileId = profId,
                    title = show,
                    watchedCompleted = pct >= 100,
                    progressPercent = pct,
                    lastSeason = season,
                    lastEpisode = episode
                )
            }
        }
    }

    fun markSeasonWatched(show: VodTitle, seasonNumber: Int, episodes: List<EpisodeSummary>) {
        val releasedEpisodes = episodes.filter { ep ->
            !com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(ep.airDate)
        }
        if (releasedEpisodes.isEmpty()) {
            _snackbarEvents.tryEmit(com.example.data.repository.WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        viewModelScope.launch {
            val profId = activeProfileId.value
            releasedEpisodes.forEach { ep ->
                mediaRepo.toggleEpisodeOfflineFirst(
                    userId = currentUserId,
                    profileId = profId,
                    showTitle = show,
                    seasonNumber = seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    episodeTitle = ep.title,
                    watched = true
                )
            }
            val totalEps = show.totalEpisodes.coerceAtLeast(releasedEpisodes.size).coerceAtLeast(1)
            val currentWatched = (episodeProgressState.value as? UiState.Success)?.data.orEmpty()
                .filter { it.profileId == profId && it.showMediaKey == show.mediaKey && it.watched && it.seasonNumber != seasonNumber.toLong() }
            val pct = (((currentWatched.size + releasedEpisodes.size) * 100) / totalEps).coerceIn(1, 100)
            mediaRepo.saveWatchedOfflineFirst(
                userId = currentUserId,
                profileId = profId,
                title = show,
                watchedCompleted = pct >= 100,
                progressPercent = pct,
                lastSeason = seasonNumber,
                lastEpisode = releasedEpisodes.lastOrNull()?.episodeNumber ?: 1
            )
            _snackbarEvents.tryEmit("Marked Season $seasonNumber watched")
        }
    }

    fun markSeasonUnwatched(show: VodTitle, seasonNumber: Int, episodes: List<EpisodeSummary>) {
        viewModelScope.launch {
            val profId = activeProfileId.value
            episodes.forEach { ep ->
                mediaRepo.toggleEpisodeOfflineFirst(
                    userId = currentUserId,
                    profileId = profId,
                    showTitle = show,
                    seasonNumber = seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    episodeTitle = ep.title,
                    watched = false
                )
            }
            mediaRepo.removeSeasonFromTraktHistory(show, seasonNumber)
            val totalEps = show.totalEpisodes.coerceAtLeast(1)
            val remainingWatched = (episodeProgressState.value as? UiState.Success)?.data.orEmpty()
                .filter { it.profileId == profId && it.showMediaKey == show.mediaKey && it.watched && it.seasonNumber != seasonNumber.toLong() }
            val pct = ((remainingWatched.size * 100) / totalEps).coerceIn(0, 100)
            val lastWatched = remainingWatched.maxWithOrNull(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            mediaRepo.saveWatchedOfflineFirst(
                userId = currentUserId,
                profileId = profId,
                title = show,
                watchedCompleted = false,
                progressPercent = pct,
                lastSeason = (lastWatched?.seasonNumber ?: 0L).toInt(),
                lastEpisode = (lastWatched?.episodeNumber ?: 0L).toInt()
            )
            _snackbarEvents.tryEmit("Marked Season $seasonNumber unwatched")
        }
    }

    fun markTitleWatched(title: VodTitle, watched: Boolean) {
        viewModelScope.launch {
            mediaRepo.saveWatchedOfflineFirst(
                userId = currentUserId,
                profileId = activeProfileId.value,
                title = title,
                watchedCompleted = watched,
                progressPercent = if (watched) 100 else 0
            )
            _snackbarEvents.tryEmit(if (watched) "Marked '${title.title}' watched" else "Unmarked '${title.title}'")
        }
    }

    fun rateTitle(title: VodTitle, rating: Int) {
        viewModelScope.launch {
            val history = (watchedHistoryState.value as? UiState.Success)?.data.orEmpty()
                .firstOrNull { it.profileId == activeProfileId.value && it.mediaKey == title.mediaKey }
            mediaRepo.saveWatchedOfflineFirst(
                userId = currentUserId,
                profileId = activeProfileId.value,
                title = title,
                watchedCompleted = history?.watchedCompleted ?: false,
                progressPercent = (history?.progressPercent ?: 0L).toInt(),
                userRating = rating.coerceIn(1, 10),
                lastSeason = (history?.lastSeason ?: 0L).toInt(),
                lastEpisode = (history?.lastEpisode ?: 0L).toInt()
            )
            _snackbarEvents.tryEmit("Rated '${title.title}' $rating/10")
        }
    }

    // --- WATCHLISTS & OFFLINE PINNING ---

    fun createWatchlist(name: String, description: String?, iconKey: String) {
        viewModelScope.launch {
            val res = firestoreRepo.createWatchlist(activeProfileId.value, name, description, iconKey)
            if (res.isSuccess) {
                _snackbarEvents.tryEmit("Created watchlist '$name'")
            } else {
                _snackbarEvents.tryEmit(res.exceptionOrNull()?.localizedMessage ?: "Failed to create watchlist")
            }
        }
    }

    fun deleteWatchlist(watchlistId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deleteWatchlist(watchlistId)
            if (res.isSuccess) _snackbarEvents.tryEmit("Deleted watchlist")
        }
    }

    fun addToWatchlist(watchlistId: String, title: VodTitle) {
        viewModelScope.launch {
            val added = mediaRepo.saveWatchlistItemOfflineFirst(currentUserId, watchlistId, activeProfileId.value, title)
            _snackbarEvents.tryEmit(
                if (added) "Saved '${title.title}' to watchlist"
                else "'${title.title}' is already in that watchlist"
            )
        }
    }

    fun createWatchlistAndAdd(name: String, title: VodTitle) {
        viewModelScope.launch {
            val profId = activeProfileId.value
            val createRes = firestoreRepo.createWatchlist(profId, name, null, "bookmark")
            createRes.onSuccess { newListId ->
                mediaRepo.saveWatchlistItemOfflineFirst(currentUserId, newListId, profId, title)
                _snackbarEvents.tryEmit("Created '$name' & saved '${title.title}'")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to create watchlist")
            }
        }
    }

    fun toggleWatchlistOnHome(watchlistId: String, showOnHome: Boolean) {
        viewModelScope.launch {
            val profId = activeProfileId.value
            val cloudJson = (accountState.value as? UiState.Success)?.data?.homeWatchlistIdsJson.orEmpty()
            val localJson = prefs.homeWatchlistIdsJsonFlow.first()
            val baseJson = if (cloudJson.isNotBlank() && cloudJson != "{}") cloudJson else localJson
            val map = parseHomeWatchlistsJson(baseJson).toMutableMap()
            val currentSet = (map[profId] ?: homeWatchlistIds.value).toMutableSet()
            if (showOnHome) currentSet.add(watchlistId) else currentSet.remove(watchlistId)
            map[profId] = currentSet
            val serialized = serializeHomeWatchlistsJson(map)
            prefs.setHomeWatchlistIdsJson(serialized)
            firestoreRepo.updateAccountPreferences(homeWatchlistIdsJson = serialized)
            _snackbarEvents.tryEmit(
                if (showOnHome) "Pinned watchlist to Home across all devices"
                else "Removed watchlist from Home across all devices"
            )
        }
    }

    private fun parseHomeWatchlistsJson(raw: String): Map<String, Set<String>> {
        val result = mutableMapOf<String, Set<String>>()
        if (raw.isBlank()) return result
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val profKey = keys.next()
                val arr = obj.optJSONArray(profKey) ?: continue
                val set = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i)
                    if (id.isNotBlank()) set.add(id)
                }
                result[profKey] = set
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun serializeHomeWatchlistsJson(map: Map<String, Set<String>>): String {
        val root = JSONObject()
        map.forEach { (profId, ids) ->
            val arr = JSONArray()
            ids.forEach { arr.put(it) }
            root.put(profId, arr)
        }
        return root.toString()
    }

    fun removeFromWatchlist(entryId: String, watchlistId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.removeWatchlistEntry(entryId, watchlistId)
            if (res.isSuccess) _snackbarEvents.tryEmit("Removed from watchlist")
        }
    }

    // --- WATCHLIST IMPORTER (TRAKT, NABO, CSV) ---

    fun startTraktWatchlistImport() {
        if (!isTraktActive.value) {
            _importState.value = WatchlistImportUiState.Error(
                "Enable and connect optional Trakt sync in Settings first to import your Trakt watchlist & custom lists, or import a CSV export file."
            )
            return
        }
        viewModelScope.launch {
            _importState.value = WatchlistImportUiState.Loading("Trakt")
            val batches = traktHub.fetchWatchlistAndCustomLists()
            if (batches.isEmpty()) {
                _importState.value = WatchlistImportUiState.Error(
                    "No items found in your Trakt watchlist or custom lists."
                )
            } else {
                _importState.value = WatchlistImportUiState.ReadyToConfirm("Trakt", batches)
            }
        }
    }

    fun startFileWatchlistImport(sourceLabel: String, fileName: String, rawText: String) {
        viewModelScope.launch {
            _importState.value = WatchlistImportUiState.Loading(sourceLabel)
            val batches = if (sourceLabel.equals("Nabo", ignoreCase = true)) {
                WatchlistImporter.parseNaboExport(rawText, fileName)
            } else {
                val defaultName = fileName.substringBeforeLast(".").ifBlank { "Imported CSV Watchlist" }
                WatchlistImporter.parseCsv(rawText, sourceName = sourceLabel, defaultListName = defaultName)
            }
            if (batches.isEmpty()) {
                _importState.value = WatchlistImportUiState.Error(
                    "Could not find any movie or show rows in '$fileName'. Include columns like Title, Type, Year, IMDb ID, or TMDB ID."
                )
            } else {
                _importState.value = WatchlistImportUiState.ReadyToConfirm(sourceLabel, batches)
            }
        }
    }

    fun confirmWatchlistImport(targetWatchlistId: String?) {
        val ready = _importState.value as? WatchlistImportUiState.ReadyToConfirm ?: return
        viewModelScope.launch {
            val profId = activeProfileId.value
            val totalItems = ready.totalItems
            var processed = 0
            var addedCount = 0
            var skippedDupes = 0
            var createdLists = 0

            val existingWatchlists = (watchlistsState.value as? UiState.Success)?.data.orEmpty()
                .filter { it.profileId == profId }

            for (batch in ready.batches) {
                val resolvedWatchlistId = if (targetWatchlistId != null) {
                    targetWatchlistId
                } else {
                    val existing = existingWatchlists.firstOrNull {
                        it.name.equals(batch.listName, ignoreCase = true)
                    }
                    if (existing != null) {
                        existing.id
                    } else {
                        val createRes = firestoreRepo.createWatchlist(
                            profileId = profId,
                            name = batch.listName.take(40),
                            description = "Imported from ${batch.sourceName}",
                            iconKey = "bookmark"
                        )
                        val newId = createRes.getOrNull()
                        if (newId != null) {
                            createdLists++
                            newId
                        } else {
                            existingWatchlists.firstOrNull()?.id ?: continue
                        }
                    }
                }

                for (candidate in batch.items) {
                    processed++
                    _importState.value = WatchlistImportUiState.Importing(
                        "Importing $processed of $totalItems: ${candidate.title}"
                    )
                    val vod = mediaRepo.hydrateImportedCandidate(candidate)
                    val newlyAdded = mediaRepo.saveWatchlistItemOfflineFirst(
                        userId = currentUserId,
                        watchlistId = resolvedWatchlistId,
                        profileId = profId,
                        title = vod
                    )
                    if (newlyAdded) addedCount++ else skippedDupes++
                }
            }

            val summary = buildString {
                append("Imported $addedCount title(s)")
                if (createdLists > 0) append(" into $createdLists new list(s)")
                if (skippedDupes > 0) append(" ($skippedDupes duplicate(s) skipped)")
                append(".")
            }
            _importState.value = WatchlistImportUiState.Completed(summary)
            _snackbarEvents.tryEmit(summary)
        }
    }

    fun dismissWatchlistImport() {
        _importState.value = WatchlistImportUiState.Idle
    }

    fun toggleOfflinePin(title: VodTitle) {
        viewModelScope.launch {
            val nextPinned = !title.isCachedOffline
            mediaRepo.pinTitleOffline(title, nextPinned)
            if (_detailState.value.title?.mediaKey == title.mediaKey) {
                _detailState.value = _detailState.value.copy(title = title.copy(isCachedOffline = nextPinned))
            }
            _snackbarEvents.tryEmit(if (nextPinned) "Cached '${title.title}' for offline travel" else "Removed offline pin")
        }
    }

    fun cacheWatchlistForTravel(entries: List<WatchlistEntry>) {
        viewModelScope.launch {
            _snackbarEvents.tryEmit("Caching ${entries.size} item(s) for offline viewing…")
            mediaRepo.cacheWatchlistOffline(entries)
            _snackbarEvents.tryEmit("Watchlist cached offline ✓")
        }
    }

    // --- PROFILES & PREFERENCES ---

    fun switchHouseholdProfile(profileId: String) {
        viewModelScope.launch {
            prefs.setActiveProfileId(profileId)
            firestoreRepo.updateAccountPreferences(activeProfileId = profileId)
            _snackbarEvents.tryEmit("Switched active profile")
        }
    }

    fun createHouseholdProfile(name: String, colorHex: String, kidFriendly: Boolean, genres: List<String>) {
        viewModelScope.launch {
            val res = firestoreRepo.createHouseholdProfile(name, colorHex, kidFriendly, genres)
            res.onSuccess { newId ->
                prefs.setActiveProfileId(newId)
                firestoreRepo.updateAccountPreferences(activeProfileId = newId)
                _snackbarEvents.tryEmit("Created profile '$name'")
            }.onFailure {
                _snackbarEvents.tryEmit(it.localizedMessage ?: "Could not create profile")
            }
        }
    }

    fun toggleDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setDarkMode(enabled)
            firestoreRepo.updateAccountPreferences(darkModeEnabled = enabled)
        }
    }

    fun toggleTvPreviewLandscape(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setTvPreviewLandscape(enabled)
        }
    }

    fun toggleNotifications(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setNotificationsEnabled(enabled)
            firestoreRepo.updateAccountPreferences(notificationsEnabled = enabled)
        }
    }

    fun updatePreferredVodApp(target: VodAppTarget) {
        viewModelScope.launch {
            firestoreRepo.updateAccountPreferences(preferredVodApp = target.key)
            _snackbarEvents.tryEmit("Default VOD launcher: ${target.displayName}")
        }
    }

    fun updateVodLaunchMode(mode: VodLaunchMode) {
        viewModelScope.launch {
            prefs.setVodLaunchMode(mode.key)
            firestoreRepo.updateAccountPreferences(vodLaunchMode = mode.key)
            _snackbarEvents.tryEmit("Deep link mode: ${mode.displayName}")
        }
    }

    fun toggleAutoPlayOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setAutoPlayOnLaunch(enabled)
            firestoreRepo.updateAccountPreferences(autoPlayOnLaunch = enabled)
            _snackbarEvents.tryEmit(
                if (enabled) "Auto-Play on Launch enabled across devices"
                else "Auto-Play off — launches stop on detail screen"
            )
        }
    }

    fun toggleTvReceiverMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setTvReceiverEnabled(enabled)
            if (!enabled) _incomingTvCommand.value = null
            _snackbarEvents.tryEmit(
                if (enabled) "TV Receiver active — listening for Play on TV beams"
                else "TV Receiver paused on this device"
            )
        }
    }

    fun checkNewEpisodesNow() {
        WorkManager.getInstance(appContext).enqueue(OneTimeWorkRequestBuilder<EpisodeReleaseWorker>().build())
        _snackbarEvents.tryEmit("Checking tracked shows for new episodes…")
    }

    // --- CONFIGURABLE APP UPDATES (USER-PERMITTED) ---

    fun setUpdateFeedUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isNotEmpty() && AppUpdateChecker.normalizeFeedUrl(trimmed) == null) {
            _updateCheckState.value = UpdateCheckUiState.Error(
                "Enter a valid HTTPS URL or GitHub owner/repo (e.g. myuser/vseetrakr)."
            )
            return
        }
        viewModelScope.launch {
            prefs.setUpdateFeedUrl(trimmed)
            firestoreRepo.updateAccountPreferences(updateFeedUrl = trimmed)
            _updateCheckState.value = UpdateCheckUiState.Idle
            _snackbarEvents.tryEmit(
                if (trimmed.isEmpty()) "Cleared update feed URL" else "Saved update source across linked devices"
            )
        }
    }

    fun checkForAppUpdates() {
        val rawFeed = updateFeedUrl.value.trim()
        if (rawFeed.isEmpty()) {
            _updateCheckState.value = UpdateCheckUiState.Error(
                "Configure a GitHub repo or JSON release URL first."
            )
            return
        }
        viewModelScope.launch {
            _updateCheckState.value = UpdateCheckUiState.Checking
            val result = updateChecker.checkForUpdate(
                rawSource = rawFeed,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME
            )
            prefs.setLastUpdateCheckMs(System.currentTimeMillis())
            _updateCheckState.value = when (result) {
                is UpdateCheckResult.UpToDate ->
                    UpdateCheckUiState.UpToDate(result.versionName, result.versionCode)
                is UpdateCheckResult.Available ->
                    UpdateCheckUiState.UpdateAvailable(result.info)
                is UpdateCheckResult.Failure ->
                    UpdateCheckUiState.Error(result.message)
            }
        }
    }

    fun confirmAndOpenUpdate(downloadUrl: String) {
        val opened = updateChecker.launchConfirmedUpdateUrl(appContext, downloadUrl)
        _updateCheckState.value = UpdateCheckUiState.Idle
        _snackbarEvents.tryEmit(
            if (opened) {
                "Opened update download link in browser"
            } else {
                "Could not open update URL; verify HTTPS link and browser availability."
            }
        )
    }

    fun dismissUpdateResult() {
        if (_updateCheckState.value is UpdateCheckUiState.UpdateAvailable) {
            _updateCheckState.value = UpdateCheckUiState.Idle
        }
    }

    // --- TRAKT VIP DEVICE FLOW & 90% AUTO-SCROBBLE ---

    fun startTraktDevicePairing() {
        if (!traktAuth.isClientConfigured()) {
            _snackbarEvents.tryEmit("Add TRAKT_CLIENT_ID in AI Studio Secrets panel to pair Trakt VIP")
            return
        }
        viewModelScope.launch {
            _traktPairing.value = TraktPairingUi(isPairing = true, statusMessage = "Requesting pairing code…")
            val code: TraktDeviceCode? = traktAuth.requestDeviceCode()
            if (code == null) {
                _traktPairing.value = TraktPairingUi(isPairing = false, statusMessage = "Failed to reach Trakt")
                return@launch
            }
            val qr = QrCodeGenerator.generateQrBitmap(code.activationQrUrl, 380)
            _traktPairing.value = TraktPairingUi(
                isPairing = true,
                userCode = code.userCode,
                verificationUrl = code.verificationUrl,
                qrBitmap = qr,
                statusMessage = "Scan QR or visit trakt.tv/activate"
            )
            when (val res = traktAuth.pollForAccessToken(code)) {
                is TraktPollResult.Success -> {
                    _traktPairing.value = TraktPairingUi()
                    _snackbarEvents.tryEmit("Trakt VIP connected ✓")
                    refreshTraktUpNext()
                }
                is TraktPollResult.Error -> {
                    _traktPairing.value = TraktPairingUi(isPairing = false, statusMessage = res.message)
                }
            }
        }
    }

    fun cancelTraktPairing() {
        _traktPairing.value = TraktPairingUi()
    }

    fun disconnectTrakt() {
        viewModelScope.launch {
            traktAuth.disconnect()
            _traktUpNext.value = emptyList()
            _snackbarEvents.tryEmit("Disconnected Trakt VIP")
        }
    }

    fun refreshTraktUpNext() {
        viewModelScope.launch {
            if (!prefs.isTraktActive()) return@launch
            val fetched = traktHub.fetchUpNextEpisodes()
            if (fetched.isNotEmpty()) {
                _traktUpNext.value = fetched
            }
        }
    }

    fun refreshAutopilotServiceStatus() {
        _autopilotEnabledFlag.value = AutopilotController.isServiceEnabled(appContext)
    }

    fun openAccessibilitySettings() {
        val opened = AutopilotController.openAccessibilitySettings(appContext)
        if (!opened) {
            _snackbarEvents.tryEmit("Open Android Settings → Accessibility → vSeeTrakr Autopilot")
        }
    }

    fun cancelRunningAutopilot() {
        AutopilotController.cancelJob("Autopilot cancelled")
        _snackbarEvents.tryEmit("Cancelled active Autopilot launch")
    }

    fun dismissAutopilotSetupPrompt() {
        _autopilotSetupPrompt.value = null
    }

    fun openAccessibilityFromPrompt() {
        openAccessibilitySettings()
    }

    fun launchManuallyFromPrompt() {
        val prompt = _autopilotSetupPrompt.value ?: return
        _autopilotSetupPrompt.value = null
        launchOnVodApp(
            target = prompt.target,
            item = prompt.item,
            season = prompt.season,
            episode = prompt.episode,
            episodeTitle = prompt.episodeTitle,
            episodeAirDate = prompt.episodeAirDate,
            forceAutoPlay = prompt.forceAutoPlay,
            launchModeOverride = VodLaunchMode.DIRECT_VOD
        )
    }

    fun beamPlayOnTv(
        item: VodTitle,
        target: VodAppTarget? = null,
        season: Int? = null,
        episode: Int? = null,
        episodeTitle: String? = null,
        episodeAirDate: String? = null
    ) {
        viewModelScope.launch {
            val deviceId = localDeviceId.ifBlank { prefs.getOrCreateDeviceId().also { localDeviceId = it } }
            val deviceName = listOfNotNull(
                Build.MANUFACTURER?.takeIf { it.isNotBlank() },
                Build.MODEL?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(" ").trim().ifBlank { "Phone" }
            val enrichedItem = mediaRepo.enrichForVodLaunch(item)
            val epSuffix = if (season != null && episode != null) " (S%02dE%02d)".format(season, episode) else ""
            val preferred = VodAppTarget.fromKey((accountState.value as? UiState.Success)?.data?.preferredVodApp)

            val resolvedTarget = if (target != null && target != VodAppTarget.ASK) {
                if (!enrichedItem.isAvailableOn(target, season, episode, episodeAirDate)) {
                    _snackbarEvents.tryEmit("'${enrichedItem.title}'$epSuffix is not available on ${target.displayName}.")
                    return@launch
                }
                target
            } else {
                mediaRepo.resolveAvailableVodTarget(preferred, enrichedItem, season, episode, episodeAirDate)
                    ?: run {
                        _snackbarEvents.tryEmit("'${enrichedItem.title}'$epSuffix is not currently available on Heat VOD or VOD Ultra.")
                        return@launch
                    }
            }

            val autoPlay = autoPlayOnLaunch.value
            val handoffUrl = mediaRepo.buildWatchOnVseeBoxHandoffUrl(
                item = enrichedItem,
                target = resolvedTarget,
                season = season,
                episode = episode,
                autoPlay = autoPlay
            )
            val res = firestoreRepo.sendTvLaunchCommand(
                sourceDeviceId = deviceId,
                sourceDeviceName = deviceName,
                item = enrichedItem,
                watchOnVseeBoxUrl = handoffUrl,
                targetVodApp = resolvedTarget.key,
                seasonNumber = season,
                episodeNumber = episode,
                episodeTitle = episodeTitle,
                autoPlay = autoPlay
            )
            res.onSuccess { commandId ->
                _snackbarEvents.tryEmit("Sent '${enrichedItem.title}'$epSuffix (${resolvedTarget.displayName}) to your TV")
                viewModelScope.launch {
                    val executed = withTimeoutOrNull(30_000L) {
                        firestoreRepo.observeTvCommandStatus(currentUserId, commandId)
                            .first { it == "EXECUTED" }
                    }
                    if (executed == "EXECUTED") {
                        _snackbarEvents.tryEmit("Opened '${enrichedItem.title}'$epSuffix on TV ✓")
                    }
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Could not beam to TV right now")
            }
        }
    }

    fun acceptIncomingTvCommand() {
        val cmd = _incomingTvCommand.value ?: return
        _incomingTvCommand.value = null
        viewModelScope.launch {
            firestoreRepo.updateTvCommandStatus(cmd.id, "EXECUTED")
            val resolvedTarget = VodAppTarget.fromKey(cmd.targetVodApp)
            launchOnVodApp(
                target = resolvedTarget,
                item = cmd.toVodTitle(),
                season = cmd.seasonNumber.toInt().takeIf { it > 0 },
                episode = cmd.episodeNumber.toInt().takeIf { it > 0 },
                episodeTitle = cmd.episodeTitle.takeIf { it.isNotBlank() },
                forceAutoPlay = cmd.autoPlay || autoPlayOnLaunch.value
            )
        }
    }

    fun dismissIncomingTvCommand() {
        val cmd = _incomingTvCommand.value ?: return
        _incomingTvCommand.value = null
        viewModelScope.launch {
            firestoreRepo.updateTvCommandStatus(cmd.id, "DISMISSED")
        }
    }

    fun launchAutoVod(
        item: VodTitle,
        season: Int? = null,
        episode: Int? = null,
        episodeTitle: String? = null,
        episodeAirDate: String? = null
    ) {
        launchOnVodApp(
            target = VodAppTarget.ASK,
            item = item,
            season = season,
            episode = episode,
            episodeTitle = episodeTitle,
            episodeAirDate = episodeAirDate
        )
    }

    fun launchOnVodApp(
        target: VodAppTarget,
        item: VodTitle,
        season: Int? = null,
        episode: Int? = null,
        episodeTitle: String? = null,
        episodeAirDate: String? = null,
        forceAutoPlay: Boolean? = null,
        launchModeOverride: VodLaunchMode? = null
    ) {
        viewModelScope.launch {
            val enrichedItem = mediaRepo.enrichForVodLaunch(item)
            val epSuffix = if (season != null && episode != null) " (S%02dE%02d)".format(season, episode) else ""
            val preferred = VodAppTarget.fromKey((accountState.value as? UiState.Success)?.data?.preferredVodApp)

            val resolvedTarget = if (target == VodAppTarget.ASK) {
                mediaRepo.resolveAvailableVodTarget(preferred, enrichedItem, season, episode, episodeAirDate)
                    ?: run {
                        _snackbarEvents.tryEmit("'${enrichedItem.title}'$epSuffix is not currently available on Heat VOD or VOD Ultra.")
                        return@launch
                    }
            } else {
                if (!enrichedItem.isAvailableOn(target, season, episode, episodeAirDate)) {
                    _snackbarEvents.tryEmit("'${enrichedItem.title}'$epSuffix is not available on ${target.displayName}.")
                    return@launch
                }
                target
            }

            val effectiveMode = launchModeOverride ?: vodLaunchMode.value
            // Heat VOD opens directly via Ember's HeatVodLaunchActivity trampoline even without Accessibility;
            // VOD Ultra requires Accessibility Autopilot to search & open the title/episode.
            if (effectiveMode == VodLaunchMode.BUILT_IN_AUTOPILOT && resolvedTarget == VodAppTarget.VOD_ULTRA) {
                refreshAutopilotServiceStatus()
                if (!AutopilotController.isServiceEnabled(appContext)) {
                    _autopilotSetupPrompt.value = AutopilotSetupPrompt(
                        target = resolvedTarget,
                        item = enrichedItem,
                        season = season,
                        episode = episode,
                        episodeTitle = episodeTitle,
                        episodeAirDate = episodeAirDate,
                        forceAutoPlay = forceAutoPlay
                    )
                    return@launch
                }
            }

            cancelActiveWatchSession(markIfOver90 = true)
            val runtime = traktHub.fetchRuntimeMinutes(enrichedItem, season, episode)
            _activeSession.value = ActiveWatchSession(
                title = enrichedItem,
                startedAtMs = System.currentTimeMillis(),
                runtimeMinutes = runtime,
                season = season,
                episode = episode
            )
            if (isTraktActive.value && prefs.isTraktActive()) {
                traktHub.sendScrobble(
                    action = "start",
                    isTvShow = enrichedItem.mediaType == MediaType.SHOW,
                    traktId = enrichedItem.traktId,
                    tmdbId = enrichedItem.tmdbId,
                    season = season,
                    episode = episode,
                    progress = 1.0
                )
            }
            WatchCompletionWorker.scheduleAt90Percent(
                context = appContext,
                item = enrichedItem,
                profileId = activeProfileId.value,
                runtimeMinutes = runtime,
                season = season,
                episode = episode
            )
            val detailSeasonEps = if (season != null && _detailState.value.title?.mediaKey == enrichedItem.mediaKey) {
                _detailState.value.seasons.firstOrNull { it.seasonNumber == season }?.episodes.orEmpty()
            } else {
                emptyList()
            }
            val result = mediaRepo.launchVodApp(
                target = resolvedTarget,
                item = enrichedItem,
                season = season,
                episode = episode,
                episodeTitle = episodeTitle,
                episodeAirDate = episodeAirDate,
                launchMode = effectiveMode,
                autoPlay = forceAutoPlay ?: autoPlayOnLaunch.value,
                seasonEpisodes = detailSeasonEps
            )
            _snackbarEvents.tryEmit(result.message)
        }
    }

    fun stopActiveWatchSession() {
        viewModelScope.launch {
            cancelActiveWatchSession(markIfOver90 = true)
            _snackbarEvents.tryEmit("Stopped active watch timer")
        }
    }

    private suspend fun cancelActiveWatchSession(markIfOver90: Boolean) {
        WatchCompletionWorker.cancelPending(appContext)
        val prev = _activeSession.value ?: return
        _activeSession.value = null
        val elapsedMin = (System.currentTimeMillis() - prev.startedAtMs) / 60000.0
        val pct = ((elapsedMin / prev.runtimeMinutes.coerceAtLeast(1)) * 100.0).coerceIn(1.0, 100.0)
        val finalProgress = if (markIfOver90 && pct >= WatchCompletionWorker.WATCHED_THRESHOLD_PERCENT) {
            pct
        } else {
            pct.coerceAtMost(89.0)
        }
        if (isTraktActive.value && prefs.isTraktActive()) {
            traktHub.sendScrobble(
                action = "stop",
                isTvShow = prev.title.mediaType == MediaType.SHOW,
                traktId = prev.title.traktId,
                tmdbId = prev.title.tmdbId,
                season = prev.season,
                episode = prev.episode,
                progress = finalProgress
            )
        }
    }
}
