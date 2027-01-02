package com.example.ember

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.autopilot.AutopilotController
import com.example.autopilot.AutopilotStage
import com.example.autopilot.EpisodeLaunchPayload
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.LiveLauncher
import com.example.autopilot.WatchSessionTracker
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.KidsContentFilter
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.TmdbPosterCacheEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.ExportedWatchlistPayload
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.GoogleDeviceCode
import com.example.data.remote.GoogleDeviceCodeResult
import com.example.data.remote.GoogleDevicePollResult
import com.example.data.remote.GoogleSignInResult
import com.example.data.remote.GoogleUserSummary
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.LocalImportServerState
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktDeviceCode
import com.example.data.remote.TraktDeviceCodeResult
import com.example.data.remote.TraktHubManager
import com.example.data.remote.TraktMediaItem
import com.example.data.remote.TraktPlaybackItem
import com.example.data.remote.TraktPollResult
import com.example.data.remote.UploadedWatchlistPayload
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.CastCrewProfileUiModel
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.WatchlistNameSanitizer
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.EpisodeMetadataSeed
import com.example.data.repository.EpisodeMilestoneFlags
import com.example.data.repository.EpisodeMilestoneTagger
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.GeminiRecommendationProvider
import com.example.data.repository.HeroMetadataEnrichment
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.SeasonalHoliday
import com.example.data.repository.TraktListSyncRepository
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.data.repository.WatchHistorySeed
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchProgressSummary
import com.example.data.repository.WatchlistImportPreview
import com.example.data.repository.WatchlistImportRepository
import com.example.data.repository.WatchlistImportSource
import com.example.diagnostics.DebugLogBuffer
import com.example.model.CalendarEntry
import com.example.model.LiveSlot
import com.example.model.MediaType
import com.example.model.UpNextItem
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import com.example.worker.CloudTraktSyncWorker
import com.example.worker.WatchCompletionWorker
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

enum class EmberScreen(val label: String) {
    Home("Home"),
    Lists("Lists"),
    Calendar("Calendar"),
    Discover("Discover"),
    Trakt("Trakt"),
    Watchlists("Watchlists"),
    Live("Live TV"),
    Settings("Settings")
}

data class TraktUpNextCard(
    val upNext: UpNextItem,
    val emberCard: EmberCard?,
    val posterUrl: String?,
    val hasHeatVod: Boolean,
    val hasVodUltra: Boolean
)

data class TraktResolvedCard(
    val media: TraktMediaItem,
    val emberCard: EmberCard,
    val posterUrl: String?,
    val hasHeatVod: Boolean,
    val hasVodUltra: Boolean
)

data class TraktResolvedList(
    val id: String,
    val name: String,
    val items: List<TraktResolvedCard>
)

data class PendingVodUltraLaunch(
    val card: EmberCard,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val episodeMinutes: Int? = null
)

data class EmberHomeWatchlistRail(
    val watchlistId: String,
    val name: String,
    val source: String,
    val isVipList: Boolean = false,
    val showOnHome: Boolean = true,
    val homeOrder: Int = 0,
    val items: List<EmberCard> = emptyList(),
    val isBuiltinCurated: Boolean = false
)

data class EmberUiState(
    val currentScreen: EmberScreen = EmberScreen.Home,
    val selectedListsSection: String = "watchlists",

    // Home catalog (watchonvseebox.com)
    val query: String = "",
    val listsQuery: String = "",
    val filters: EmberFilters = EmberFilters(),
    val cards: List<EmberCard> = emptyList(),
    val facets: EmberFacets = EmberFacets(),
    val totalResults: Int = 0,
    val currentPage: Int = 1,
    val hasMore: Boolean = false,
    val isCatalogLoading: Boolean = false,
    val fullCatalogHasMore: Boolean = false,
    val isFullCatalogLoadingMore: Boolean = false,
    val fullCatalogStreamingNowOnly: Boolean = false,
    val fullCatalogStreamingAutoStopped: Boolean = false,
    val fullCatalogStreamingPagesUsed: Int = 0,
    val roomVodAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
    val catalogError: String? = null,

    // Full-screen Title Overlay
    val activeCard: EmberCard? = null,
    val activeDetail: EmberTitleDetail? = null,
    val activeSeasons: List<EmberSeason> = emptyList(),
    val selectedSeasonNumber: Int? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val watchedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    val isMovieWatchedOnTrakt: Boolean = false,
    val isOnTraktWatchlist: Boolean = false,
    val activeTraktId: Int = 0,

    // Trakt.tv integration (Customization #1)
    val isTraktConfigured: Boolean = false,
    val isTraktSecretConfigured: Boolean = false,
    val isTmdbConfigured: Boolean = false,
    val isOmdbConfigured: Boolean = false,
    val traktSyncEnabled: Boolean = false,
    val isTraktConnected: Boolean = false,
    val traktUsername: String? = null,
    val traktDisplayName: String? = null,
    val linkedTraktAccount: String = "",
    val traktIsVip: Boolean = false,
    val autoScrobbleTrakt: Boolean = true,
    val traktDeviceCode: TraktDeviceCode? = null,
    val traktPairingError: String? = null,
    val isTraktPairingLoading: Boolean = false,
    val isTraktSyncing: Boolean = false,
    val traktUpNext: List<TraktUpNextCard> = emptyList(),
    val traktCalendar: List<CalendarEntry> = emptyList(),
    val traktWatchlist: List<TraktResolvedCard> = emptyList(),
    val traktCustomLists: List<TraktResolvedList> = emptyList(),
    val selectedTraktTab: String = "up_next",

    // Global Media Type ("Shows" default; strictly SHOW or MOVIE across all screens — no "All" mode)
    val activeMediaType: MediaType = MediaType.SHOW,

    // Trakt.tv Weekly Grid & Day-Grouped Agenda Calendar controls
    val calendarWeekStartIso: String = "",
    val calendarViewMode: String = "grid",
    val calendarMediaType: String = "shows",
    val calendarShowWatched: Boolean = true,
    val calendarWatchedFilter: WatchedFilterMode = WatchedFilterMode.DIM_WATCHED,
    val calendarWatchlistFilterEnabled: Boolean = false,
    val calendarSelectedWatchlistIds: Set<String>? = null,
    val calendarPremieresFinalesOnly: Boolean = false,
    val isCalendarLoading: Boolean = false,
    val watchedEpisodeKeys: Set<String> = emptySet(),
    val globalStreamingServices: List<String> = emptyList(),
    val previewCastCache: Map<String, com.example.data.repository.PreviewMetadataSnapshot> = emptyMap(),
    val episodePreviewCache: Map<String, com.example.data.repository.PreviewMetadataSnapshot> = emptyMap(),
    val serviceEnrichmentByKey: Map<String, CachedCardServiceInfo> = emptyMap(),

    // Optional Watch on vSeeBox account & lists
    val vseeEmail: String? = null,
    val vseeLists: List<EmberWatchList> = emptyList(),
    val selectedVseeListId: Int? = null,
    val vseeListCards: List<EmberCard> = emptyList(),
    val isVseeListLoading: Boolean = false,
    val showVseeSignInDialog: Boolean = false,
    val vseePairing: EmberPairing? = null,
    val vseeSignInError: String? = null,
    val isVseeSigningIn: Boolean = false,

    // Live TV (toggled in Settings, defaulted to OFF)
    val isLiveTvEnabled: Boolean = false,
    val liveSlots: List<LiveSlot> = emptyList(),
    val isLiveLoading: Boolean = false,
    val liveError: String? = null,
    val liveCategory: String = "all",
    val liveQuery: String = "",
    val starredLiveSlugs: Set<String> = emptySet(),

    // Box apps & Autopilot settings
    val isAutopilotEnabled: Boolean = false,
    val isAutopilotRestricted: Boolean = false,
    val autopilotAdbCommand: String = "",
    val isHeatVodInstalled: Boolean = false,
    val isVodUltraInstalled: Boolean = false,
    val isHeatLiveInstalled: Boolean = false,
    val isLiveUltraInstalled: Boolean = false,
    val autoPlayOnLaunch: Boolean = true,
    val pendingVodUltraLaunch: PendingVodUltraLaunch? = null,
    val autopilotFallbackGuidance: com.example.autopilot.AutopilotFallbackGuidance? = null,

    val snackbarMessage: String? = null,

    // Pillar 1 & 2: Watch Progress, Unwatched Badges, Nabo Top IMDb Header & Episode Detail
    val watchedThreshold: Float = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD,
    val unwatchedEpisodeCounts: Map<String, Int> = emptyMap(),
    val movieProgressMap: Map<String, Float> = emptyMap(),
    val movieWatchedMap: Map<String, Boolean> = emptyMap(),
    val showWatchedMap: Map<String, Boolean> = emptyMap(),
    val traktWatchedMovieKeys: Set<String> = emptySet(),
    val traktWatchedShowKeys: Set<String> = emptySet(),
    val personalRatings: Map<String, Int> = emptyMap(),
    val activeImdbHeaderBar: ImdbHeaderBarUiModel? = null,
    val activeWatchSummary: WatchProgressSummary? = null,
    val focusedHomeCard: EmberCard? = null,
    val focusedHomeWatchSummary: WatchProgressSummary? = null,
    val focusedHomeHero: FocusedMediaHeroUiModel? = null,
    val selectedEpisodeDetail: EpisodeDetailUiModel? = null,
    val isEpisodeDetailLoading: Boolean = false,

    // Pillar 3: Google TV Sign-In & Cloud Firestore Sync (completely decoupled from Trakt.tv)
    val googleUser: GoogleUserSummary? = null,
    val linkedEmails: List<String> = emptyList(),
    val activeAccountEmail: String = "",
    val isGoogleSigningIn: Boolean = false,
    val googleDeviceCode: GoogleDeviceCode? = null,
    val googleSignInError: String? = null,
    val googleFallbackReason: String? = null,
    val showGoogleSignInDialog: Boolean = false,
    val isGoogleTvOAuthConfigured: Boolean = false,
    val isCloudSyncing: Boolean = false,

    // Pillar 3 & 5: Continue Watching, Unified Watchlists & Customizable Home Rails
    val continueWatchingItems: List<ContinueWatchingRailItem> = emptyList(),
    val dismissedContinueWatchingCount: Int = 0,
    val expandHomeWatchlistsOnSettingsOpen: Boolean = false,
    val syncedWatchlists: List<SyncedWatchlistEntity> = emptyList(),
    val combinedWatchlists: List<CombinedWatchlistDefinition> = emptyList(),
    val unifiedWatchlists: List<UnifiedWatchlistSummary> = emptyList(),
    val selectedUnifiedWatchlistId: String? = null,
    val selectedUnifiedWatchlistCards: List<EmberCard> = emptyList(),
    val homeRailConfigs: List<HomeRailConfigItem> = emptyList(),
    val homeWatchlistRails: List<EmberHomeWatchlistRail> = emptyList(),
    val lastViewedHomeRailId: String = "",
    val defaultStartupWatchlistId: String = "",
    val startupForceContinueWatching: Boolean = false,
    val pendingDrillDownReturn: DrillDownReturnTarget? = null,
    val selectedSyncedWatchlistId: String? = null,
    val selectedSyncedWatchlistCards: List<EmberCard> = emptyList(),

    // Pillar 4: Manage Lists (Add, 5-Source Import, Export JSON/CSV via QR+Device, Safe Delete)
    val showImportOverlay: Boolean = false,
    val showManageListsOverlay: Boolean = false,
    val manageListsInitialTab: String = "manage",
    val importServerState: LocalImportServerState = LocalImportServerState(),
    val importPreview: WatchlistImportPreview? = null,
    val isImportLoading: Boolean = false,
    val importError: String? = null,
    val importSuccessMessage: String? = null,
    val isExportingWatchlist: Boolean = false,
    val activeExportFileName: String? = null,
    val activeExportWatchlistName: String? = null,
    val activeExportFormat: String = "json",
    val activeExportSavedPath: String? = null,
    val activeExportDownloadUrl: String? = null,
    val activeExportError: String? = null,

    // Optional Trakt.tv Hub toggle (default false — Calendar stays always available under Lists)
    val showTraktHub: Boolean = false,

    // Discover experience (Shows / Movies synced globally + dropdown selector defaulting to Recommended)
    val discoverMediaType: String = "show",
    val discoverCategory: DiscoverCategory = DiscoverCategory.RECOMMENDED_FOR_YOU,
    val activeSeasonalHoliday: SeasonalHoliday = SeasonalHoliday.currentForIsoDate(),
    val discoverItems: List<CuratedDiscoverItem> = emptyList(),
    val fullCatalogLocalSearchItems: List<CuratedDiscoverItem> = emptyList(),
    val curatedSupplementItems: List<CuratedDiscoverItem> = emptyList(),
    val curatedHasMore: Boolean = false,
    val isCuratedLoadingMore: Boolean = false,
    val discoverQuery: String = "",
    val discoverFilters: EmberFilters = EmberFilters(type = "show"),
    val isDiscoverLoading: Boolean = false,
    val discoverError: String? = null,
    val focusedDiscoverItem: CuratedDiscoverItem? = null,
    val focusedDiscoverHero: FocusedMediaHeroUiModel? = null,
    val watchlistMediaKeys: Set<String> = emptySet(),
    val episodeMilestonesByShowKey: Map<String, EpisodeMilestoneFlags> = emptyMap(),
    val episodeAirDatesByShowKey: Map<String, List<String>> = emptyMap(),

    // Prompt 4: Frozen Title Header reactive episode metadata, unified watchlist membership & Cast/Crew Profile
    val activeEpisodeProgressMap: Map<Pair<Int, Int>, EpisodeWatchProgressEntity> = emptyMap(),
    val watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
    val selectedPersonProfile: CastCrewProfileUiModel? = null,
    val isPersonProfileLoading: Boolean = false,

    // Trakt Filters Right-Hand Drawer, Default Filter & Smart Lists
    val showTraktFiltersDrawer: Boolean = false,
    val traktFiltersDrawerContext: String = "home",
    val traktFiltersDrawerMode: String = "simple",
    val defaultFilters: EmberFilters? = null,
    val smartLists: List<SmartFilterList> = emptyList(),
    val selectedSmartListId: String? = null,
    val favoriteStreamingServices: List<String> = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES,

    // Theatre Guide (Discover -> Movies -> In Theatres Now)
    val theatreGuideFilter: String = "all", // "all" | "in_theaters_only" | "streaming_now"
    val theatreReminders: List<com.example.data.repository.TheatreReleaseReminder> = emptyList(),
    val theatreReminderTmdbIds: Set<Int> = emptySet(),
    val inlineTrailerItem: CuratedDiscoverItem? = null,

    // Household Profiles ("Who's Watching?")
    val profiles: List<UserProfileEntity> = listOf(UserProfileEntity.defaultPrimaryProfile()),
    val activeProfileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val showProfilePickerOnLaunch: Boolean = false,
    val showProfilePickerOverlay: Boolean = false,
    val pendingPinProfile: UserProfileEntity? = null,
    val pinErrorMessage: String? = null,
    val profileTraktConnectedMap: Map<String, Boolean> = emptyMap(),
    val profileAvatarUrls: Map<String, String> = emptyMap(),

    // Voice Search & Google Drive Import/Export
    val preferredVoiceAppPackage: String? = null,
    val googleDriveStatusMessage: String? = null,
    val isGoogleDriveBusy: Boolean = false,

    // Global Poster & Font Scaling (persisted per profile in UserPreferencesDataStore)
    val posterScale: Float = com.example.ember.ui.UiScalingConfig.POSTER_SCALE_DEFAULT,
    val fontScale: Float = com.example.ember.ui.UiScalingConfig.FONT_SCALE_DEFAULT,

    // GitHub Releases Startup Auto-Updater
    val availableAppUpdate: com.example.data.remote.GitHubReleaseInfo? = null,
    val showAppUpdateDialog: Boolean = false,
    val isCheckingAppUpdate: Boolean = false,
    val isDownloadingAppUpdate: Boolean = false,
    val isInstallingAppUpdate: Boolean = false,
    val appUpdateStatusMessage: String? = null,
    val appUpdateDownloadProgress: Float = 0f,
    val appUpdateDownloadedBytes: Long = 0L,
    val appUpdateTotalBytes: Long = 0L,
    val appUpdateError: String? = null,
    val downloadedApkPath: String? = null
) {
    val activeProfile: UserProfileEntity
        get() = profiles.firstOrNull { it.id == activeProfileId }
            ?: profiles.firstOrNull()
            ?: UserProfileEntity.defaultPrimaryProfile()

    val isKidsModeActive: Boolean
        get() = activeProfile.isKidsProfile
    val activeMediaTypeKey: String
        get() = if (activeMediaType == MediaType.MOVIE) "movie" else "show"

    val activeCalendarMediaTypeKey: String
        get() = if (activeMediaType == MediaType.MOVIE) "movies" else "shows"

    private val cachedWatchedMediaKeys: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildSet {
            val explicitlyUnwatchedMovieAliases = buildSet {
                movieWatchedMap.forEach { (key, watched) ->
                    if (!watched) addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
                }
            }
            val explicitlyUnwatchedShowAliases = buildSet {
                showWatchedMap.forEach { (key, watched) ->
                    if (!watched) addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
                }
            }
            movieWatchedMap.forEach { (key, watched) ->
                if (watched) addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
            }
            showWatchedMap.forEach { (key, watched) ->
                if (watched) addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
            }
            traktWatchedMovieKeys.forEach { key ->
                val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(key)
                if (aliases.none { it in explicitlyUnwatchedMovieAliases }) {
                    addAll(aliases)
                }
            }
            traktWatchedShowKeys.forEach { key ->
                val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(key)
                if (aliases.none { it in explicitlyUnwatchedShowAliases }) {
                    addAll(aliases)
                }
            }
        }
    }

    fun watchedMediaKeys(): Set<String> = cachedWatchedMediaKeys

    fun isCardWatched(card: EmberCard): Boolean {
        val mediaKey = card.toProgressMediaKey()
        val watched = watchedMediaKeys()
        return mediaKey in watched || card.key in watched
    }

    fun personalRatingFor(card: EmberCard): Int? {
        val mediaKey = card.toProgressMediaKey()
        return personalRatings[mediaKey] ?: personalRatings[card.key]
    }

    private val cachedAllWatchlistMediaKeys: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildSet {
            watchlistMediaKeys.forEach { key ->
                addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
            }
            watchlistMembershipByKey.keys.forEach { key ->
                addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(key))
            }
            vseeLists.forEach { wl ->
                wl.items.forEach { rawKey ->
                    addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(rawKey))
                }
            }
            traktWatchlist.forEach { item ->
                addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(item.emberCard.toProgressMediaKey()))
                addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(item.emberCard.key))
            }
            traktCustomLists.forEach { list ->
                list.items.forEach { item ->
                    addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(item.emberCard.toProgressMediaKey()))
                    addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(item.emberCard.key))
                }
            }
        }
    }

    /**
     * Returns canonical + aliased media keys across ALL local, synced, Trakt, and vSeeBox watchlists
     * so every poster card can reliably display a clean Watchlist badge.
     */
    fun allWatchlistMediaKeys(): Set<String> = cachedAllWatchlistMediaKeys

    fun isCardInWatchlist(card: EmberCard): Boolean {
        val mediaKey = card.toProgressMediaKey()
        val keys = allWatchlistMediaKeys()
        return mediaKey in keys || card.key in keys || watchlistIdsContaining(card).isNotEmpty()
    }

    fun activeDrawerFilters(): EmberFilters =
        if (traktFiltersDrawerContext == "discover") discoverFilters else filters

    fun allKnownCardsForSmartLists(): List<EmberCard> {
        val seen = LinkedHashMap<String, EmberCard>()
        cards.forEach { seen.putIfAbsent(it.key, it) }
        homeWatchlistRails.forEach { rail ->
            rail.items.forEach { seen.putIfAbsent(it.key, it) }
        }
        discoverItems.forEach { seen.putIfAbsent(it.card.key, it.card) }
        selectedUnifiedWatchlistCards.forEach { seen.putIfAbsent(it.key, it) }
        selectedSyncedWatchlistCards.forEach { seen.putIfAbsent(it.key, it) }
        return seen.values.toList()
    }
    /**
     * Single canonical Trakt activation gate for UI and ViewModel logic:
     * requires explicit opt-in (`traktSyncEnabled`) AND an active OAuth session (`isTraktConnected`).
     */
    val isTraktActive: Boolean
        get() = traktSyncEnabled && isTraktConnected

    /**
     * Returns all unified watchlist IDs that currently contain [card], combining the reactive
     * membership index with live vSeeBox lists and Trakt watchlist state.
     */
    fun watchlistIdsContaining(card: EmberCard): Set<String> {
        val out = LinkedHashSet<String>()
        val progressKey = card.toProgressMediaKey()
        watchlistMembershipByKey[progressKey]?.let { out.addAll(it) }
        watchlistMembershipByKey[card.key]?.let { out.addAll(it) }
        vseeLists.forEach { wl ->
            if (card.key in wl.items || progressKey in wl.items) {
                out.add("vsee_list_${wl.id}")
            }
        }
        if (isOnTraktWatchlist && activeCard?.key == card.key) {
            if (unifiedWatchlists.any { it.id == "trakt_watchlist" } || isTraktActive) {
                out.add("trakt_watchlist")
            }
        }
        return out
    }

    /**
     * Collects canonical streaming services & networks available across loaded Home, Discover,
     * Watchlist, and Calendar titles alongside the 8 major US streamers.
     */
    fun availableStreamingServices(): List<String> {
        val dynamic = LinkedHashSet<String>()
        facets.service.forEach { if (it.value.isNotBlank()) dynamic.add(it.value) }
        facets.network.forEach { if (it.value.isNotBlank()) dynamic.add(it.value) }
        cards.forEach { card ->
            dynamic.addAll(card.services)
            dynamic.addAll(card.networks)
        }
        homeWatchlistRails.forEach { rail ->
            rail.items.forEach { card ->
                dynamic.addAll(card.services)
                dynamic.addAll(card.networks)
            }
        }
        discoverItems.forEach { item ->
            dynamic.addAll(item.networks)
            dynamic.addAll(item.card.services)
            dynamic.addAll(item.card.networks)
        }
        traktCalendar.forEach { entry ->
            if (entry.network.isNotBlank()) dynamic.add(entry.network)
        }
        dynamic.addAll(globalStreamingServices)
        dynamic.addAll(filters.services)
        dynamic.addAll(discoverFilters.services)
        return StreamingServiceCatalog.buildAvailableOptions(dynamic)
    }

    /** Returns the watchlist IDs currently enabled as Home Screen rails. */
    fun homeEnabledWatchlistIds(): Set<String> {
        val fromConfig = homeRailConfigs
            .filter { it.isEnabled && !it.isBuiltinCurated }
            .map { it.railId }
            .toSet()
        if (fromConfig.isNotEmpty()) return fromConfig
        return homeWatchlistRails
            .filter { it.showOnHome && !it.isBuiltinCurated }
            .map { it.watchlistId }
            .toSet()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class EmberViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val prefs = UserPreferencesDataStore(appContext)
    private val db = VSeeTrakrDatabase.getInstance(appContext)
    private val session = EmberSession(appContext)
    private val api = EmberApi(
        session = session,
        liveApps = { LiveLauncher.installedKeys(appContext) }
    )
    private val traktAuth = TraktAuthManager(prefs)
    private val traktHub = TraktHubManager(traktAuth)
    private val watchProgressRepo = WatchProgressRepository(
        dao = db.watchProgressDao(),
        prefs = prefs,
        appContext = appContext
    )
    private val metadataRepo = MetadataRepository(
        omdbCacheDao = db.omdbCacheDao(),
        posterCacheDao = db.tmdbPosterCacheDao()
    )
    private val geminiRecommendationEngine = com.example.data.repository.GeminiRecommendationEngine()
    private val googleAuthManager: GoogleAuthManager? = runCatching {
        com.example.data.repository.FirebaseRuntimeGuard.isFirebaseInitialized(appContext)
        GoogleAuthManager(
            auth = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(appContext)
        )
    }.getOrNull()
    private val firestoreRepo: FirestoreSyncRepository? = runCatching { FirestoreSyncRepository(appContext) }.getOrNull()
    private val traktListSyncRepo = TraktListSyncRepository(
        watchlistDao = db.syncedWatchlistDao(),
        watchProgressRepo = watchProgressRepo,
        traktHub = traktHub,
        firestoreRepo = firestoreRepo,
        posterCacheDao = db.tmdbPosterCacheDao()
    )
    private val watchlistImportRepo = WatchlistImportRepository(
        watchlistDao = db.syncedWatchlistDao(),
        watchProgressRepo = watchProgressRepo,
        metadataRepo = metadataRepo,
        traktHub = traktHub,
        traktSyncRepo = traktListSyncRepo
    )
    private val seasonalWatchlistRepo = com.example.data.repository.SeasonalWatchlistSyncRepository(
        watchlistDao = db.syncedWatchlistDao(),
        metadataRepo = metadataRepo
    )
    private val fullCatalogPaginator = com.example.data.repository.CatalogPaginationManager()
    private val appUpdateManager: com.example.updater.AppUpdateManager
        get() = com.example.updater.AppUpdateManager.from(getApplication())

    private val entitlementManager: com.example.auth.EntitlementManager
        get() = com.example.auth.EntitlementManager.from(getApplication())

    val entitlements: StateFlow<com.example.auth.UserEntitlements>
        get() = entitlementManager.entitlements

    private val _uiState = MutableStateFlow(EmberUiState())
    val uiState: StateFlow<EmberUiState> = _uiState.asStateFlow()

    private fun isFirebaseSignedIn(): Boolean =
        com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(appContext)?.currentUser != null

    private fun currentFirebaseUid(): String? =
        com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(appContext)?.currentUser?.uid

    private var searchJob: Job? = null
    private var liveJob: Job? = null
    private var traktPollJob: Job? = null
    private var vseePairJob: Job? = null
    private var googleDevicePollJob: Job? = null
    private var activeWatchSummaryJob: Job? = null
    private var activeEpisodesObserveJob: Job? = null
    private var activeMetadataJob: Job? = null
    private var personProfileJob: Job? = null
    private var focusedHomeSummaryJob: Job? = null
    private var discoverLoadJob: Job? = null
    private var focusedDiscoverJob: Job? = null
    private var cloudAccountJob: Job? = null
    private var cloudWatchlistsJob: Job? = null
    private var cloudProgressJob: Job? = null
    private var cloudPersonalRatingsJob: Job? = null
    private var cloudProfileWatchlistsJob: Job? = null
    private var cloudProfileProgressJob: Job? = null
    private var cloudProfileRatingsJob: Job? = null
    private var firebaseAuthStateListener: FirebaseAuth.AuthStateListener? = null
    @Volatile
    private var activeCloudListenersUid: String? = null
    @Volatile
    private var activeCloudListenersProfileId: String? = null
    private var localImportServer: LocalImportHttpServer? = null
    private val googleDriveBackupManager: com.example.data.remote.GoogleDriveBackupManager by lazy {
        com.example.data.remote.GoogleDriveBackupManager(appContext)
    }
    private var calendarLoadJob: Job? = null
    private var activeCalendarLoadMonday: String? = null
    private var calendarTailHydrationJob: Job? = null
    private var calendarPreviewHydrationJob: Job? = null
    private var detailEpisodeHydrationJob: Job? = null
    private var seasonHydrationJob: Job? = null
    private var openTitleJob: Job? = null
    private var traktRefreshJob: Job? = null
    private var manualSyncJob: Job? = null
    private var appOpenSyncJob: Job? = null
    private val calendarWeekCache = java.util.concurrent.ConcurrentHashMap<String, List<CalendarEntry>>()
    private val discoverCategoryCache = java.util.concurrent.ConcurrentHashMap<String, List<CuratedDiscoverItem>>()
    private val attemptedPreviewCastKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val attemptedEpisodePreviewKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val hydratedShowSeasonKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var watchedMovieTmdbIds: Set<Int> = emptySet()
    private var watchlistTmdbKeys: Set<String> = emptySet()
    private val heroMetadataCache = mutableMapOf<String, HeroMetadataEnrichment>()
    private val serviceEnrichmentCache = java.util.concurrent.ConcurrentHashMap<String, CachedCardServiceInfo>()
    private val attemptedServiceHydrationKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val serviceHydrationSemaphore = Semaphore(5)
    private val calendarHydrationSemaphore = Semaphore(4)
    private val traktHydrationSemaphore = Semaphore(4)
    private var serviceHydrationJob: Job? = null
    private val resolvedPosterCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val roomPosterMapFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val inFlightPosterKeys = mutableSetOf<String>()
    private val attemptedNoArtworkKeys = mutableSetOf<String>()
    private val posterBackfillSemaphore = Semaphore(4)
    private val traktUpNextFlow = MutableStateFlow<List<TraktUpNextCard>>(emptyList())
    private val traktPlaybackFlow = MutableStateFlow<List<TraktPlaybackItem>>(emptyList())
    private val traktListsFlow = MutableStateFlow<Pair<List<TraktResolvedCard>, List<TraktResolvedList>>>(
        emptyList<TraktResolvedCard>() to emptyList()
    )
    private val vseeListsFlow = MutableStateFlow<List<EmberWatchList>>(emptyList())
    private val vseeListCardsByIdFlow = MutableStateFlow<Map<Int, List<EmberCard>>>(emptyMap())
    private val vseeFetchingListIds = mutableSetOf<Int>()
    private val vseeCatalogCardsFlow = MutableStateFlow<List<EmberCard>>(emptyList())
    private val builtinRailCardsFlow = MutableStateFlow<Map<String, List<EmberCard>>>(emptyMap())
    private val builtinRailLoadingIds = mutableSetOf<String>()
    private val builtinRailAttemptedIds = mutableSetOf<String>()
    private val appCloseSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastAppOpenSyncMs: Long = 0L
    private val lastAppCloseSyncMs = AtomicLong(0L)
    private var activeDrillDownOrigin: DrillDownReturnTarget? = null
    private var activeLongPressOrigin: DrillDownReturnTarget? = null
    private val autoRefreshThrottle = AutoRefreshThrottle()
    private val listsAutoRefreshJobs = mutableMapOf<String, Job>()
    private var calendarAutoRefreshJob: Job? = null
    private val roomAvailabilityByCompositeKeyFlow =
        MutableStateFlow<Map<Pair<Int, Boolean>, VSeeBoxCatalogCrossReferencer.RoomVodAvailability>>(emptyMap())
    private val streamingNowController =
        com.example.data.repository.FullCatalogStreamingNowController()
    private var fullCatalogLoadJob: Job? = null
    private var fullCatalogLocalSearchJob: Job? = null
    private var curatedSupplementJob: Job? = null
    private val curatedNextPageByKey = mutableMapOf<String, Int>()

    init {
        val tmdbKey = BuildConfig.TMDB_API_KEY.trim().trim('"', '\'')
        val omdbKey = BuildConfig.OMDB_API_KEY.trim().trim('"', '\'')
        val defaultFilters = EmberFilters.fromQuery(session.defaultFilters)
        val initialGoogleUser = googleAuthManager?.currentUserFor(appContext)
        _uiState.update {
            it.copy(
                filters = defaultFilters,
                isTraktConfigured = traktAuth.isClientConfigured(),
                isTraktSecretConfigured = traktAuth.isClientSecretConfigured(),
                isTmdbConfigured = tmdbKey.isNotBlank() && !tmdbKey.startsWith("MY_"),
                isOmdbConfigured = omdbKey.isNotBlank() && !omdbKey.startsWith("MY_"),
                isLiveTvEnabled = session.liveTvEnabled,
                autoScrobbleTrakt = session.autoScrobbleTrakt,
                autoPlayOnLaunch = session.autoPlayOnLaunch,
                vseeEmail = session.email,
                autopilotAdbCommand = AutopilotController.adbUnlockCommand(appContext),
                googleUser = initialGoogleUser,
                isGoogleTvOAuthConfigured = googleAuthManager?.isDeviceFlowConfigured() == true
            )
        }
        refreshBoxStatus()
        observeSettingsAndConnection()
        observeWatchProgressAndSyncedLists()
        if (initialGoogleUser != null) {
            val verifiedUid = currentFirebaseUid()
            if (verifiedUid == initialGoogleUser.uid) {
                startCloudSyncListeners(verifiedUid)
            } else {
                DebugLogBuffer.add(
                    "FIRESTORE_SYNC",
                    "init_listener_deferred googleUid=${initialGoogleUser.uid} authUid=${verifiedUid ?: "null"}"
                )
            }
        } else {
            viewModelScope.launch {
                val resumed = runCatching {
                    googleAuthManager?.checkPendingWebAuthResult(appContext)
                }.getOrNull()
                if (resumed != null && _uiState.value.googleUser == null) {
                    onGoogleSignedIn(resumed)
                }
            }
        }
        registerFirebaseAuthStateListener()
        loadCatalog(reset = true)
        syncAllSyncedDataOnAppOpen(force = true)
        com.example.worker.SeasonalWatchlistSyncWorker.schedulePeriodic(appContext)
    }

    private fun registerFirebaseAuthStateListener() {
        val auth = com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(appContext) ?: run {
            DebugLogBuffer.add("FIRESTORE_SYNC", "auth_state_listener_skipped firebaseAuth=null")
            return
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val fbUser = firebaseAuth.currentUser
            val authUid = fbUser?.uid
            if (!authUid.isNullOrBlank()) {
                val resolvedSummary = googleAuthManager?.currentUserFor(appContext)
                    ?: GoogleUserSummary(
                        uid = authUid,
                        email = fbUser.email.orEmpty(),
                        displayName = fbUser.displayName?.takeIf { it.isNotBlank() }
                            ?: fbUser.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                            ?: "Viewer",
                        photoUrl = fbUser.photoUrl?.toString()
                    )
                val normalizedEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(resolvedSummary.email)
                if (_uiState.value.googleUser?.uid != authUid) {
                    _uiState.update { state ->
                        state.copy(
                            googleUser = resolvedSummary,
                            activeAccountEmail = state.activeAccountEmail.ifBlank { normalizedEmail }
                        )
                    }
                }
                val needsAttach = activeCloudListenersUid != authUid ||
                    cloudWatchlistsJob?.isActive != true ||
                    cloudProgressJob?.isActive != true ||
                    cloudPersonalRatingsJob?.isActive != true
                if (needsAttach) {
                    val prevUid = activeCloudListenersUid
                    DebugLogBuffer.add(
                        "FIRESTORE_SYNC",
                        "auth_state_ready uid=$authUid prevUid=${prevUid ?: "null"} attaching_listeners"
                    )
                    startCloudSyncListeners(authUid)
                    if (prevUid != authUid) {
                        syncAllSyncedDataOnAppOpen(force = true)
                    }
                }
            } else if (activeCloudListenersUid != null) {
                DebugLogBuffer.add(
                    "FIRESTORE_SYNC",
                    "auth_state_signed_out prevUid=$activeCloudListenersUid stopping_listeners"
                )
                stopCloudSyncListeners()
            }
        }
        firebaseAuthStateListener = listener
        runCatching { auth.addAuthStateListener(listener) }
            .onFailure { e ->
                DebugLogBuffer.add("FIRESTORE_SYNC", "auth_state_listener_register_failed err=${e.message}")
            }
    }

    override fun onCleared() {
        firebaseAuthStateListener?.let { listener ->
            runCatching {
                com.example.data.repository.FirebaseRuntimeGuard.safeFirebaseAuth(appContext)
                    ?.removeAuthStateListener(listener)
            }
        }
        firebaseAuthStateListener = null
        streamingNowController.cancelActiveFill()
        fullCatalogLoadJob?.cancel()
        fullCatalogLoadJob = null
        calendarAutoRefreshJob?.cancel()
        calendarAutoRefreshJob = null
        listsAutoRefreshJobs.values.forEach { it.cancel() }
        listsAutoRefreshJobs.clear()
        stopCloudSyncListeners()
        googleDevicePollJob?.cancel()
        googleDevicePollJob = null
        localImportServer?.stop()
        localImportServer = null
        // Strictly fire-and-forget flush on appCloseSyncScope (never touches viewModelScope or _uiState)
        syncAllSyncedDataBeforeClose()
        super.onCleared()
    }

    private fun observeSettingsAndConnection() {
        viewModelScope.launch {
            val isExitReset = prefs.consumePendingCleanStartupReset()
            val savedDefault = runCatching { prefs.getDefaultFilter() }.getOrNull()
            val hideCam = runCatching { prefs.getHideCam() }.getOrDefault(UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS)
            val savedDefaultWatchlist = runCatching { prefs.getDefaultStartupWatchlistId() }
                .getOrDefault("")
                .takeIf { HomeRailConfigItem.isHomeEligibleRailId(it) }
                .orEmpty()
            val startupFilters = (savedDefault ?: EmberFilters(type = "show", hideCam = hideCam))
                .copy(type = "show", hideCam = savedDefault?.hideCam ?: hideCam)
            val startupRailId = if (isExitReset) {
                "continue_watching"
            } else {
                savedDefaultWatchlist.ifBlank { "continue_watching" }
            }
            // Enforce cold-start SHOW default (and clean Continue Watching on Exit-dialog restart)
            // before observing activeMediaTypeFlow so a prior session's Movies toggle never races
            // and overwrites cold-start defaults.
            runCatching { prefs.setActiveMediaType(com.example.model.MediaType.SHOW) }
            if (isExitReset) {
                runCatching { prefs.setLastViewedHomeRailId("continue_watching") }
            }
            _uiState.update { state ->
                state.copy(
                    currentScreen = EmberScreen.Home,
                    activeMediaType = com.example.model.MediaType.SHOW,
                    defaultStartupWatchlistId = savedDefaultWatchlist,
                    startupForceContinueWatching = isExitReset,
                    lastViewedHomeRailId = startupRailId,
                    query = "",
                    discoverQuery = "",
                    liveQuery = "",
                    defaultFilters = savedDefault?.copy(type = "show"),
                    filters = startupFilters,
                    discoverFilters = startupFilters,
                    globalStreamingServices = startupFilters.services,
                    pendingDrillDownReturn = null,
                    expandHomeWatchlistsOnSettingsOpen = false
                )
            }
            prefs.activeMediaTypeFlow.collectLatest { savedMediaType ->
                applyGlobalMediaTypeState(savedMediaType, reloadActive = false)
            }
        }
        viewModelScope.launch {
            combine(
                prefs.traktSyncEnabledFlow,
                prefs.isTraktConnected,
                prefs.isTraktActiveFlow
            ) { syncEnabled, connected, active ->
                Triple(syncEnabled, connected, active)
            }.collectLatest { (syncEnabled, connected, active) ->
                _uiState.update {
                    it.copy(
                        traktSyncEnabled = syncEnabled,
                        isTraktConnected = connected
                    )
                }
                if (active) {
                    refreshTraktAll()
                } else {
                    traktHub.setVipActive(false)
                    watchedMovieTmdbIds = emptySet()
                    watchlistTmdbKeys = emptySet()
                    traktUpNextFlow.value = emptyList()
                    traktPlaybackFlow.value = emptyList()
                    traktListsFlow.value = emptyList<TraktResolvedCard>() to emptyList()
                    _uiState.update {
                        it.copy(
                            traktUsername = if (connected) it.traktUsername else null,
                            traktDisplayName = if (connected) it.traktDisplayName else null,
                            traktIsVip = if (connected) it.traktIsVip else false,
                            traktUpNext = emptyList(),
                            // Keep TMDB/Room fallback Calendar populated when Trakt is inactive
                            traktWatchlist = emptyList(),
                            traktCustomLists = emptyList(),
                            traktWatchedMovieKeys = emptySet(),
                            traktWatchedShowKeys = emptySet()
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            prefs.linkedEmailsFlow.collectLatest { emails ->
                _uiState.update { state ->
                    if (state.linkedEmails == emails) state
                    else state.copy(linkedEmails = emails)
                }
            }
        }
        viewModelScope.launch {
            prefs.activeAccountEmailFlow.collectLatest { activeEmail ->
                _uiState.update { state ->
                    if (state.activeAccountEmail == activeEmail) state
                    else state.copy(activeAccountEmail = activeEmail)
                }
            }
        }
        viewModelScope.launch {
            prefs.preferredVoiceAppPackageFlow.collectLatest { pkg ->
                _uiState.update { state ->
                    if (state.preferredVoiceAppPackage == pkg) state
                    else state.copy(preferredVoiceAppPackage = pkg)
                }
            }
        }
        viewModelScope.launch {
            prefs.profileAvatarUrlsFlow.collectLatest { avatars ->
                _uiState.update { state ->
                    if (state.profileAvatarUrls == avatars) state
                    else state.copy(profileAvatarUrls = avatars)
                }
            }
        }
        viewModelScope.launch {
            prefs.traktUsernameFlow.collectLatest { savedUsername ->
                _uiState.update { state ->
                    val normalized = savedUsername.trim().takeIf { it.isNotBlank() }
                    if (state.traktUsername == normalized) state
                    else state.copy(traktUsername = normalized)
                }
            }
        }
        viewModelScope.launch {
            prefs.linkedTraktAccountFlow.collectLatest { linkedTrakt ->
                _uiState.update { state ->
                    if (state.linkedTraktAccount == linkedTrakt) state
                    else state.copy(linkedTraktAccount = linkedTrakt)
                }
            }
        }
        viewModelScope.launch {
            prefs.starredLiveChannelsFlow.collectLatest { slugs ->
                _uiState.update { it.copy(starredLiveSlugs = slugs) }
            }
        }
        viewModelScope.launch {
            prefs.hideCamFlow.collectLatest { hideCam ->
                _uiState.update { state ->
                    val nextFilters = if (state.filters.hideCam != hideCam) {
                        state.filters.copy(hideCam = hideCam)
                    } else state.filters
                    val nextDiscoverFilters = if (state.discoverFilters.hideCam != hideCam) {
                        state.discoverFilters.copy(hideCam = hideCam)
                    } else state.discoverFilters
                    state.copy(filters = nextFilters, discoverFilters = nextDiscoverFilters)
                }
            }
        }
        viewModelScope.launch {
            prefs.globalStreamingServicesFlow.collectLatest { savedServices ->
                _uiState.update { state ->
                    val nextFilters = if (state.filters.services != savedServices) {
                        state.filters.copy(services = savedServices)
                    } else state.filters
                    val nextDiscover = if (state.discoverFilters.services != savedServices) {
                        state.discoverFilters.copy(services = savedServices)
                    } else state.discoverFilters
                    state.copy(
                        globalStreamingServices = savedServices,
                        filters = nextFilters,
                        discoverFilters = nextDiscover
                    )
                }
                if (savedServices.isNotEmpty()) {
                    hydrateMissingStreamingServicesForActiveLists()
                }
            }
        }
        viewModelScope.launch {
            prefs.favoriteStreamingServicesFlow.collectLatest { favorites ->
                _uiState.update { state ->
                    if (state.favoriteStreamingServices == favorites) state
                    else state.copy(favoriteStreamingServices = favorites)
                }
            }
        }
        viewModelScope.launch {
            prefs.defaultStartupWatchlistIdFlow.collectLatest { savedDefaultId ->
                val clean = savedDefaultId.takeIf { HomeRailConfigItem.isHomeEligibleRailId(it) }.orEmpty()
                _uiState.update { state ->
                    if (state.defaultStartupWatchlistId == clean) state
                    else state.copy(defaultStartupWatchlistId = clean)
                }
            }
        }
        viewModelScope.launch {
            prefs.personalRatingsMapFlow.collectLatest { ratingsMap ->
                _uiState.update { state ->
                    if (state.personalRatings == ratingsMap) state
                    else state.copy(personalRatings = ratingsMap)
                }
            }
        }
        viewModelScope.launch {
            prefs.posterScaleFlow.collectLatest { scale ->
                _uiState.update { it.copy(posterScale = scale) }
            }
        }
        viewModelScope.launch {
            prefs.fontScaleFlow.collectLatest { scale ->
                _uiState.update { it.copy(fontScale = scale) }
            }
        }
        // Mirror AppUpdateManager state so Settings / root UI stay synchronized.
        viewModelScope.launch {
            appUpdateManager.state.collectLatest { updateState ->
                _uiState.update {
                    it.copy(
                        availableAppUpdate = updateState.availableRelease,
                        showAppUpdateDialog = updateState.showDialog,
                        isCheckingAppUpdate = updateState.isChecking,
                        isDownloadingAppUpdate = updateState.isDownloading,
                        isInstallingAppUpdate = updateState.isInstalling,
                        appUpdateStatusMessage = updateState.statusMessage,
                        appUpdateDownloadProgress = updateState.downloadProgress,
                        appUpdateDownloadedBytes = updateState.downloadedBytes,
                        appUpdateTotalBytes = updateState.totalBytes,
                        appUpdateError = updateState.errorMessage,
                        downloadedApkPath = updateState.downloadedApkPath
                    )
                }
            }
        }
        viewModelScope.launch {
            AutopilotController.fallbackGuidance.collectLatest { guidance ->
                _uiState.update { it.copy(autopilotFallbackGuidance = guidance) }
            }
        }
        viewModelScope.launch {
            prefs.showTraktHubFlow.collectLatest { show ->
                _uiState.update { state ->
                    val leavingHiddenTrakt = !show && (
                        state.currentScreen == EmberScreen.Trakt ||
                            (state.currentScreen == EmberScreen.Lists && state.selectedListsSection == "trakt")
                        )
                    state.copy(
                        showTraktHub = show,
                        currentScreen = if (leavingHiddenTrakt) EmberScreen.Lists else state.currentScreen,
                        selectedListsSection = if (leavingHiddenTrakt) "calendar" else state.selectedListsSection
                    )
                }
            }
        }
        // activeMediaTypeFlow is collected inside the startup coroutine above after cold-start defaults apply.
        viewModelScope.launch {
            var appliedInitialDefault = false
            prefs.defaultFilterFlow.collectLatest { savedDefault ->
                _uiState.update { state ->
                    if (!appliedInitialDefault && savedDefault != null) {
                        appliedInitialDefault = true
                        val scopedDefault = savedDefault.copy(type = state.activeMediaTypeKey)
                        state.copy(
                            defaultFilters = scopedDefault,
                            filters = scopedDefault,
                            discoverFilters = scopedDefault.copy(type = state.activeMediaTypeKey)
                        )
                    } else {
                        state.copy(defaultFilters = savedDefault?.copy(type = state.activeMediaTypeKey))
                    }
                }
            }
        }
        viewModelScope.launch {
            prefs.smartListsFlow.collectLatest { savedSmartLists ->
                _uiState.update { state ->
                    val selected = state.selectedSmartListId?.takeIf { id ->
                        savedSmartLists.any { it.id == id }
                    } ?: savedSmartLists.firstOrNull()?.id
                    state.copy(
                        smartLists = savedSmartLists,
                        selectedSmartListId = selected
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.traktFilterDrawerModeFlow.collectLatest { mode ->
                _uiState.update { it.copy(traktFiltersDrawerMode = mode) }
            }
        }
        viewModelScope.launch {
            prefs.theatreRemindersFlow.collectLatest { reminders ->
                _uiState.update {
                    it.copy(
                        theatreReminders = reminders,
                        theatreReminderTmdbIds = reminders.map { r -> r.tmdbId }.toSet()
                    )
                }
            }
        }
        // Household Profiles: ensure default Primary profile exists & observe active profile / startup picker
        viewModelScope.launch {
            runCatching {
                if (db.userProfileDao().countProfiles() == 0) {
                    db.userProfileDao().upsertProfile(UserProfileEntity.defaultPrimaryProfile())
                }
            }
            var startupPickerEvaluated = false
            combine(
                db.userProfileDao().observeAllProfiles(),
                prefs.activeProfileIdFlow,
                prefs.showProfilePickerOnLaunchFlow
            ) { profileList, activeId, showOnLaunch ->
                Triple(profileList, activeId, showOnLaunch)
            }.collectLatest { (rawProfiles, activeId, showOnLaunch) ->
                val ensuredProfiles = rawProfiles.ifEmpty { listOf(UserProfileEntity.defaultPrimaryProfile()) }
                val resolvedActiveId = if (ensuredProfiles.any { it.id == activeId }) {
                    activeId
                } else {
                    ensuredProfiles.first().id
                }
                val activeProf = ensuredProfiles.firstOrNull { it.id == resolvedActiveId }
                    ?: ensuredProfiles.first()
                val traktMap = buildMap {
                    ensuredProfiles.forEach { p ->
                        put(p.id, runCatching { prefs.isTraktConnectedForProfile(p.id) }.getOrDefault(false))
                    }
                }
                val shouldOpenPickerNow = !startupPickerEvaluated && (showOnLaunch || activeProf.askOnStartup)
                startupPickerEvaluated = true
                _uiState.update { state ->
                    state.copy(
                        profiles = ensuredProfiles,
                        activeProfileId = resolvedActiveId,
                        showProfilePickerOnLaunch = showOnLaunch,
                        showProfilePickerOverlay = if (shouldOpenPickerNow) true else state.showProfilePickerOverlay,
                        profileTraktConnectedMap = traktMap
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.activeProfileIdFlow.flatMapLatest { pid ->
                db.syncedWatchlistDao().observeWatchlistItemsForProfile(pid)
            }.collectLatest { allItems ->
                val keys = buildSet {
                    allItems.forEach { item ->
                        addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(item.mediaKey))
                        if (item.tmdbId > 0) {
                            val norm = if (item.mediaType.equals("show", true) || item.mediaType.equals("tv", true)) "tv" else "movie"
                            addAll(WatchProgressRepository.expandWatchedMediaKeyAliases("${norm}_${item.tmdbId}"))
                        }
                    }
                }
                _uiState.update { it.copy(watchlistMediaKeys = keys) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.activeProfileIdFlow,
                db.watchProgressDao().observeAllEpisodes()
            ) { activePid, rawEps ->
                activePid to rawEps.filter { it.profileId == activePid }
            }.collectLatest { (activePid, allEps) ->
                val milestones = allEps
                    .filter {
                        it.isSeriesPremiere || it.isSeasonPremiere || it.isSeasonFinale || it.isSeriesFinale
                    }
                    .groupBy { UserProfileEntity.unscopeKey(activePid, it.showMediaKey) }
                    .mapValues { (_, eps) ->
                        val preferred = eps.firstOrNull { !it.isWatched }
                            ?: eps.maxByOrNull { it.seasonNumber * 10_000 + it.episodeNumber }
                        if (preferred != null) {
                            EpisodeMilestoneFlags(
                                isSeasonPremiere = preferred.isSeasonPremiere,
                                isSeriesPremiere = preferred.isSeriesPremiere,
                                isSeasonFinale = preferred.isSeasonFinale,
                                isSeriesFinale = preferred.isSeriesFinale
                            )
                        } else {
                            EpisodeMilestoneFlags()
                        }
                    }
                val watchedEpKeys = allEps
                    .asSequence()
                    .filter { it.isWatched }
                    .flatMap { ep ->
                        val base = UserProfileEntity.unscopeKey(activePid, ep.showMediaKey)
                        val alt = when {
                            base.startsWith("show_") -> "tv_${base.removePrefix("show_")}"
                            base.startsWith("tv_") -> "show_${base.removePrefix("tv_")}"
                            else -> base
                        }
                        sequenceOf(
                            "${base}_s${ep.seasonNumber}_e${ep.episodeNumber}",
                            "${alt}_s${ep.seasonNumber}_e${ep.episodeNumber}"
                        )
                    }
                    .toSet()
                val evaluatedShowWatchedMap = WatchProgressRepository.evaluateWatchedShowMap(allEps)
                    .mapKeys { (key, _) -> UserProfileEntity.unscopeKey(activePid, key) }
                val evaluatedUnwatchedCounts = buildMap<String, Int> {
                    WatchProgressRepository.evaluateUnwatchedAiredCounts(allEps).forEach { (rawKey, count) ->
                        val base = UserProfileEntity.unscopeKey(activePid, rawKey)
                        WatchProgressRepository.expandWatchedMediaKeyAliases(base).forEach { alias ->
                            put(alias, count)
                        }
                    }
                }
                val episodeAirDates = buildMap<String, List<String>> {
                    allEps
                        .asSequence()
                        .filter { !it.airDate.isNullOrBlank() }
                        .groupBy { UserProfileEntity.unscopeKey(activePid, it.showMediaKey) }
                        .forEach { (baseKey, eps) ->
                            val dates = eps.mapNotNull { it.airDate?.trim()?.takeIf(String::isNotBlank) }.distinct()
                            if (dates.isNotEmpty()) {
                                put(baseKey, dates)
                                WatchProgressRepository.expandWatchedMediaKeyAliases(baseKey).forEach { alias ->
                                    put(alias, dates)
                                }
                            }
                        }
                }
                _uiState.update { state ->
                    state.copy(
                        episodeMilestonesByShowKey = milestones,
                        episodeAirDatesByShowKey = episodeAirDates,
                        watchedEpisodeKeys = watchedEpKeys,
                        showWatchedMap = evaluatedShowWatchedMap,
                        unwatchedEpisodeCounts = evaluatedUnwatchedCounts,
                        traktCalendar = state.traktCalendar.map { entry ->
                            if (entry.mediaType == MediaType.SHOW && entry.seasonNumber != null && entry.episodeNumber != null) {
                                val epKey = "${entry.mediaKey}_s${entry.seasonNumber}_e${entry.episodeNumber}"
                                val tmdbKey = if (entry.tmdbId > 0) "tv_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}" else ""
                                val isW = entry.isWatched || epKey in watchedEpKeys || (tmdbKey.isNotEmpty() && tmdbKey in watchedEpKeys)
                                if (isW != entry.isWatched) entry.copy(isWatched = isW) else entry
                            } else entry
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            AutopilotController.serviceConnected.collectLatest { connected ->
                val enabled = connected || AutopilotController.isServiceEnabled(appContext)
                _uiState.update {
                    it.copy(
                        isAutopilotEnabled = enabled,
                        isAutopilotRestricted = !enabled && AutopilotController.isRestrictedSettings(appContext)
                    )
                }
            }
        }
        viewModelScope.launch {
            session.signedIn.collectLatest { signedIn ->
                _uiState.update { it.copy(vseeEmail = if (signedIn) session.email else null) }
                if (signedIn) {
                    refreshVseeAccountAndLists()
                } else {
                    vseeListsFlow.value = emptyList()
                    vseeListCardsByIdFlow.value = emptyMap()
                    _uiState.update {
                        it.copy(vseeLists = emptyList(), selectedVseeListId = null, vseeListCards = emptyList())
                    }
                }
            }
        }
    }

    fun refreshBoxStatus() {
        val installedLive = LiveLauncher.installed(appContext).isNotEmpty()
        val installedLiveUltra = LiveLauncher.ULTRA.values.any { HeatVodLauncher.isInstalled(appContext, it.pkg) }
        val autopilotOn = AutopilotController.isServiceEnabled(appContext)
        _uiState.update {
            it.copy(
                isAutopilotEnabled = autopilotOn,
                isAutopilotRestricted = !autopilotOn && AutopilotController.isRestrictedSettings(appContext),
                autopilotAdbCommand = AutopilotController.adbUnlockCommand(appContext),
                isHeatVodInstalled = HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.HEAT_VOD),
                isVodUltraInstalled = HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.VOD_ULTRA),
                isHeatLiveInstalled = installedLive,
                isLiveUltraInstalled = installedLiveUltra
            )
        }
    }

    private fun clearTransientStateOnScreenSwitch(
        targetScreen: EmberScreen,
        preserveExpandHomeWatchlists: Boolean = false
    ) {
        val current = _uiState.value
        val screenChanged = current.currentScreen != targetScreen
        if (!screenChanged) return
        val hadHomeQuery = current.query.isNotBlank()
        val filterResetScreens = setOf(
            EmberScreen.Home,
            EmberScreen.Discover,
            EmberScreen.Calendar,
            EmberScreen.Lists,
            EmberScreen.Watchlists
        )
        val shouldResetFilters = current.currentScreen in filterResetScreens || targetScreen in filterResetScreens
        val currentTypeKey = current.activeMediaTypeKey
        val defaultResetFilters = (current.defaultFilters ?: EmberFilters(type = currentTypeKey))
            .copy(type = currentTypeKey, services = emptyList())
        val hadActiveFilters = current.filters.advancedFilterCount > 0 ||
            current.discoverFilters.advancedFilterCount > 0 ||
            current.globalStreamingServices.isNotEmpty()
        searchJob?.cancel()
        searchJob = null
        streamingNowController.cancelActiveFill()
        activeDrillDownOrigin = null
        _uiState.update { state ->
            state.copy(
                query = "",
                listsQuery = "",
                discoverQuery = "",
                liveQuery = "",
                filters = if (shouldResetFilters) defaultResetFilters else state.filters,
                discoverFilters = if (shouldResetFilters) defaultResetFilters else state.discoverFilters,
                globalStreamingServices = if (shouldResetFilters) emptyList() else state.globalStreamingServices,
                calendarWatchedFilter = if (shouldResetFilters) WatchedFilterMode.SHOW_WATCHED else state.calendarWatchedFilter,
                calendarShowWatched = if (shouldResetFilters) true else state.calendarShowWatched,
                calendarPremieresFinalesOnly = if (shouldResetFilters) false else state.calendarPremieresFinalesOnly,
                calendarWatchlistFilterEnabled = if (shouldResetFilters) false else state.calendarWatchlistFilterEnabled,
                fullCatalogStreamingNowOnly = false,
                pendingDrillDownReturn = null,
                showTraktFiltersDrawer = false,
                expandHomeWatchlistsOnSettingsOpen = if (preserveExpandHomeWatchlists) {
                    state.expandHomeWatchlistsOnSettingsOpen
                } else {
                    false
                },
                startupForceContinueWatching = if (targetScreen != EmberScreen.Home) {
                    false
                } else {
                    state.startupForceContinueWatching
                }
            )
        }
        if ((hadHomeQuery || (shouldResetFilters && hadActiveFilters)) && targetScreen == EmberScreen.Home) {
            loadCatalog(reset = true)
        }
    }

    fun navigateTo(screen: EmberScreen) {
        if (screen == EmberScreen.Live && !_uiState.value.isLiveTvEnabled) {
            clearTransientStateOnScreenSwitch(EmberScreen.Home)
            _uiState.update { it.copy(currentScreen = EmberScreen.Home) }
            return
        }
        val effectiveTargetScreen = when (screen) {
            EmberScreen.Trakt -> if (_uiState.value.showTraktHub) EmberScreen.Lists else EmberScreen.Calendar
            else -> screen
        }
        clearTransientStateOnScreenSwitch(effectiveTargetScreen)
        when (screen) {
            EmberScreen.Lists -> {
                val safeSection = if (_uiState.value.selectedListsSection in setOf("calendar", "home_rails")) {
                    "watchlists"
                } else {
                    _uiState.value.selectedListsSection
                }
                _uiState.update { it.copy(currentScreen = EmberScreen.Lists, selectedListsSection = safeSection) }
                refreshActiveListsSection(safeSection)
            }
            EmberScreen.Calendar -> {
                _uiState.update { it.copy(currentScreen = EmberScreen.Calendar) }
                refreshActiveListsSection("calendar")
            }
            EmberScreen.Discover -> {
                _uiState.update { it.copy(currentScreen = EmberScreen.Discover) }
                autoRefreshListsOnAppear(surface = "discover")
            }
            EmberScreen.Trakt -> {
                if (_uiState.value.showTraktHub) {
                    _uiState.update {
                        it.copy(
                            currentScreen = EmberScreen.Lists,
                            selectedListsSection = "trakt"
                        )
                    }
                    refreshActiveListsSection("trakt")
                } else {
                    _uiState.update { it.copy(currentScreen = EmberScreen.Calendar) }
                    refreshActiveListsSection("calendar")
                }
            }
            EmberScreen.Watchlists -> {
                _uiState.update {
                    it.copy(
                        currentScreen = EmberScreen.Watchlists,
                        selectedListsSection = "watchlists"
                    )
                }
                refreshActiveListsSection("watchlists")
            }
            EmberScreen.Live -> {
                _uiState.update { it.copy(currentScreen = EmberScreen.Live) }
                if (_uiState.value.isLiveTvEnabled && _uiState.value.liveSlots.isEmpty() && !_uiState.value.isLiveLoading) {
                    loadLiveTv()
                }
            }
            EmberScreen.Settings -> {
                _uiState.update { it.copy(currentScreen = EmberScreen.Settings) }
                refreshBoxStatus()
            }
            EmberScreen.Home -> {
                _uiState.update { it.copy(currentScreen = EmberScreen.Home) }
                autoRefreshListsOnAppear(surface = "home")
            }
        }
        if (hasActiveStreamingServiceFilter()) {
            hydrateMissingStreamingServicesForActiveLists()
        }
    }

    fun openConfigureHomeWatchlists() {
        clearTransientStateOnScreenSwitch(EmberScreen.Settings, preserveExpandHomeWatchlists = true)
        _uiState.update {
            it.copy(
                currentScreen = EmberScreen.Settings,
                expandHomeWatchlistsOnSettingsOpen = true
            )
        }
        refreshBoxStatus()
    }

    fun consumeExpandHomeWatchlistsOnSettingsOpen() {
        _uiState.update {
            if (it.expandHomeWatchlistsOnSettingsOpen) {
                it.copy(expandHomeWatchlistsOnSettingsOpen = false)
            } else {
                it
            }
        }
    }

    fun selectListsSection(section: String) {
        when (section) {
            "calendar" -> {
                navigateTo(EmberScreen.Calendar)
                return
            }
            "home_rails" -> {
                openConfigureHomeWatchlists()
                return
            }
        }
        clearTransientStateOnScreenSwitch(EmberScreen.Lists)
        val resolved = if (section == "trakt" && !_uiState.value.showTraktHub) "watchlists" else section
        _uiState.update {
            it.copy(
                currentScreen = EmberScreen.Lists,
                selectedListsSection = resolved
            )
        }
        refreshActiveListsSection(resolved)
    }

    fun setShowTraktHub(show: Boolean) {
        viewModelScope.launch {
            prefs.setShowTraktHub(show)
            showMessage(
                if (show) "Full Trakt.tv Hub enabled in navigation."
                else "Full Trakt.tv Hub hidden (Calendar remains in the main navigation)."
            )
        }
    }

    private fun refreshActiveListsSection(section: String) {
        when (section) {
            "trakt" -> autoRefreshListsOnAppear(surface = "trakt")
            "calendar" -> autoRefreshCalendarOnAppear(activeCalendarWeekMondayIso())
            "watchlists", "smart_lists" -> autoRefreshListsOnAppear(surface = "watchlists")
        }
    }

    /**
     * Automatically syncs lists/watchlists/catalog when a list surface appears, using debouncing
     * and a per-surface cache TTL so D-pad scrolling and tab switching stay completely responsive.
     */
    fun autoRefreshListsOnAppear(surface: String = "lists", force: Boolean = false) {
        val cacheKey = "lists_$surface"
        val surfaceTtlMs = autoRefreshThrottle.ttlForSurface(cacheKey)
        if (autoRefreshThrottle.isInFlight(cacheKey)) return
        if (!force && listsAutoRefreshJobs[surface]?.isActive == true) return
        if (!force && !autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = surfaceTtlMs)) return
        if (force) {
            listsAutoRefreshJobs[surface]?.cancel()
        }
        listsAutoRefreshJobs[surface] = viewModelScope.launch {
            if (!force) {
                delay(AutoRefreshThrottle.DEBOUNCE_MS)
            }
            val current = _uiState.value
            if (surface == "discover") {
                if (current.isDiscoverLoading) return@launch
                val needsInitial = current.discoverItems.isEmpty()
                if (!autoRefreshThrottle.tryBegin(cacheKey, ttlMs = surfaceTtlMs, force = force || needsInitial)) {
                    return@launch
                }
                try {
                    loadDiscoverItems()
                    autoRefreshThrottle.markCompleted(cacheKey, success = true)
                } catch (_: Throwable) {
                    autoRefreshThrottle.markCompleted(cacheKey, success = false)
                }
                return@launch
            }

            if (current.isCloudSyncing || current.isTraktSyncing) return@launch
            val isStale = autoRefreshThrottle.tryBegin(cacheKey, ttlMs = surfaceTtlMs, force = force)
            if (!isStale) return@launch
            var succeeded = false
            try {
                val traktActive = current.isTraktActive &&
                    runCatching { prefs.isTraktActive() }.getOrDefault(false)
                if (traktActive) {
                    // refreshTraktAll() is single-flight guarded and already mirrors lists via TraktListSyncRepository
                    refreshTraktAll(force = force)
                }
                if (session.token != null) {
                    refreshVseeAccountAndLists()
                }
                if (surface == "home" && _uiState.value.cards.isEmpty() && !_uiState.value.isCatalogLoading) {
                    loadCatalog(reset = true)
                }
                if (surface == "home" || surface == "watchlists" || surface == "lists") {
                    ensureBuiltinRailLoaded(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS, forceRefresh = force)
                }
                succeeded = true
            } finally {
                autoRefreshThrottle.markCompleted(cacheKey, success = succeeded)
            }
        }
    }

    /**
     * Automatically refreshes the active Calendar week on appearance/navigation using per-week
     * caching and debouncing so D-pad navigation stays smooth and never flashes blank states.
     */
    fun autoRefreshCalendarOnAppear(
        weekStartIso: String = activeCalendarWeekMondayIso(),
        force: Boolean = false
    ) {
        val normalizedMonday = runCatching {
            java.time.LocalDate.parse(weekStartIso.take(10))
                .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                .toString()
        }.getOrElse { currentWeekMondayIso() }
        val cacheKey = "calendar_$normalizedMonday"
        val weekTtlMs = autoRefreshThrottle.ttlForSurface(cacheKey)

        if (!force && calendarLoadJob?.isActive == true && activeCalendarLoadMonday == normalizedMonday) {
            return
        }
        calendarAutoRefreshJob?.cancel()
        calendarAutoRefreshJob = viewModelScope.launch {
            if (!force) {
                delay(AutoRefreshThrottle.DEBOUNCE_MS)
            }
            val cachedForWeek = calendarWeekCache[normalizedMonday]
            val hasCached = !cachedForWeek.isNullOrEmpty()
            if (!force && hasCached && !autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = weekTtlMs)) {
                if (_uiState.value.traktCalendar.isEmpty()) {
                    _uiState.update { it.copy(calendarWeekStartIso = normalizedMonday, traktCalendar = cachedForWeek.orEmpty()) }
                }
                return@launch
            }
            if (calendarLoadJob?.isActive == true && activeCalendarLoadMonday == normalizedMonday) return@launch
            loadCalendarWeek(
                weekStartIso = normalizedMonday,
                forceRefresh = force || !hasCached || autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = weekTtlMs),
                silent = hasCached
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---- Home Catalog (watchonvseebox.com) ----

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(320L)
            loadCatalog(reset = true)
        }
    }

    /**
     * Immediate search submission used by both Voice Search results (after punctuation normalization)
     * and keyboard IME Search so both follow the exact same deterministic search pipeline.
     */
    fun submitSearch(rawQuery: String) {
        val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(rawQuery)
        _uiState.update { it.copy(query = normalized) }
        searchJob?.cancel()
        loadCatalog(reset = true)
    }

    /**
     * Isolated in-place search for the Lists screen. Updates only [EmberUiState.listsQuery]
     * without triggering Home catalog loads, rail resets, or navigation to Home.
     */
    fun updateListsQuery(newQuery: String) {
        _uiState.update { it.copy(listsQuery = newQuery) }
    }

    /**
     * Immediate search submission for the Lists screen (IME Search/Done or Voice Search).
     * Never navigates away from Lists or mutates Home/Continue Watching search state.
     */
    fun submitListsSearch(rawQuery: String) {
        val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(rawQuery)
        _uiState.update { it.copy(listsQuery = normalized) }
    }

    private fun normalizeMediaType(raw: String?, fallback: MediaType = _uiState.value.activeMediaType): MediaType =
        when (raw?.trim()?.lowercase(Locale.US)) {
            "movie", "movies" -> MediaType.MOVIE
            "show", "shows", "tv" -> MediaType.SHOW
            else -> fallback
        }

    private fun applyGlobalMediaTypeState(
        mediaType: MediaType,
        reloadActive: Boolean
    ): Boolean {
        val typeKey = if (mediaType == MediaType.MOVIE) "movie" else "show"
        val calendarKey = if (mediaType == MediaType.MOVIE) "movies" else "shows"
        val prev = _uiState.value
        val changed = prev.activeMediaType != mediaType ||
            prev.filters.type != typeKey ||
            prev.discoverMediaType != typeKey ||
            prev.discoverFilters.type != typeKey ||
            prev.calendarMediaType != calendarKey
        if (!changed) return false
        val adjustedCategory = if (mediaType == MediaType.SHOW && prev.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
            DiscoverCategory.RECOMMENDED_FOR_YOU
        } else {
            prev.discoverCategory
        }
        _uiState.update { state ->
            state.copy(
                activeMediaType = mediaType,
                filters = state.filters.copy(type = typeKey),
                discoverMediaType = typeKey,
                discoverFilters = state.discoverFilters.copy(type = typeKey),
                discoverCategory = adjustedCategory,
                calendarMediaType = calendarKey,
                pendingDrillDownReturn = if (state.activeMediaType != mediaType) null else state.pendingDrillDownReturn
            )
        }
        if (reloadActive) {
            streamingNowController.cancelActiveFill()
            loadCatalog(reset = true)
            builtinRailAttemptedIds.remove(HomeRailConfigItem.BUILTIN_FULL_CATALOG)
            ensureBuiltinRailLoaded(HomeRailConfigItem.BUILTIN_FULL_CATALOG, forceRefresh = true)
            if (_uiState.value.currentScreen == EmberScreen.Discover) {
                loadDiscoverItems()
            }
        }
        return true
    }

    fun setGlobalMediaType(mediaType: MediaType) {
        val changed = applyGlobalMediaTypeState(mediaType, reloadActive = true)
        viewModelScope.launch { prefs.setActiveMediaType(mediaType) }
        if (!changed && _uiState.value.cards.isEmpty()) {
            loadCatalog(reset = true)
        }
    }

    fun setGlobalMediaType(raw: String?) {
        setGlobalMediaType(normalizeMediaType(raw, fallback = MediaType.SHOW))
    }

    fun updateFilters(transform: (EmberFilters) -> EmberFilters) {
        val currentState = _uiState.value
        val previous = currentState.filters
        val rawUpdated = transform(previous)
        val resolvedMediaType = normalizeMediaType(rawUpdated.type, fallback = currentState.activeMediaType)
        val resolvedTypeKey = if (resolvedMediaType == MediaType.MOVIE) "movie" else "show"
        val resolvedCalendarKey = if (resolvedMediaType == MediaType.MOVIE) "movies" else "shows"
        val updated = rawUpdated.copy(type = resolvedTypeKey)
        val typeChanged = resolvedMediaType != currentState.activeMediaType || updated.type != previous.type
        val servicesChanged = updated.services != previous.services
        val adjustedDiscoverCategory = if (
            resolvedMediaType == MediaType.SHOW &&
            currentState.discoverCategory == DiscoverCategory.IN_THEATRES_NOW
        ) {
            DiscoverCategory.RECOMMENDED_FOR_YOU
        } else {
            currentState.discoverCategory
        }
        _uiState.update { state ->
            val nextDiscoverFilters = state.discoverFilters.copy(
                type = resolvedTypeKey,
                services = if (servicesChanged) updated.services else state.discoverFilters.services,
                hideCam = if (updated.hideCam != previous.hideCam) updated.hideCam else state.discoverFilters.hideCam
            )
            state.copy(
                activeMediaType = resolvedMediaType,
                filters = updated,
                discoverMediaType = resolvedTypeKey,
                discoverFilters = nextDiscoverFilters,
                discoverCategory = adjustedDiscoverCategory,
                calendarMediaType = resolvedCalendarKey,
                globalStreamingServices = if (servicesChanged) updated.services else state.globalStreamingServices,
                pendingDrillDownReturn = if (typeChanged) null else state.pendingDrillDownReturn
            )
        }
        if (typeChanged) {
            viewModelScope.launch { prefs.setActiveMediaType(resolvedMediaType) }
        }
        if (updated.hideCam != previous.hideCam) {
            viewModelScope.launch { prefs.setHideCam(updated.hideCam) }
        }
        if (servicesChanged) {
            viewModelScope.launch { prefs.setGlobalStreamingServices(updated.services) }
            if (updated.services.isNotEmpty()) {
                hydrateMissingStreamingServicesForActiveLists()
            }
        }
        val needsCatalogReload = currentState.cards.isEmpty() ||
            currentState.query.isNotBlank() ||
            typeChanged ||
            updated.genres != previous.genres ||
            updated.yearMin != previous.yearMin ||
            updated.yearMax != previous.yearMax ||
            updated.imdbMin != previous.imdbMin ||
            updated.effectiveTmdbRatingMin != previous.effectiveTmdbRatingMin ||
            updated.effectiveTmdbRatingMax != previous.effectiveTmdbRatingMax ||
            updated.fourK != previous.fourK ||
            updated.networks != previous.networks ||
            updated.networkGroups != previous.networkGroups
        if (typeChanged) {
            streamingNowController.cancelActiveFill()
            builtinRailAttemptedIds.remove(HomeRailConfigItem.BUILTIN_FULL_CATALOG)
            ensureBuiltinRailLoaded(HomeRailConfigItem.BUILTIN_FULL_CATALOG, forceRefresh = true)
        }
        if (needsCatalogReload) {
            loadCatalog(reset = true)
        }
        if (typeChanged && _uiState.value.currentScreen == EmberScreen.Discover) {
            loadDiscoverItems()
        }
    }

    fun setHideCam(hide: Boolean) {
        updateFilters {
            it.withCamFilter(if (hide) CamFilterMode.HIDE_CAM else CamFilterMode.SHOW_ALL)
        }
    }

    fun resetFilters() {
        val currentTypeKey = _uiState.value.activeMediaTypeKey
        val fallback = (_uiState.value.defaultFilters ?: EmberFilters(type = currentTypeKey)).copy(
            type = currentTypeKey,
            services = _uiState.value.globalStreamingServices
        )
        _uiState.update { it.copy(query = "", filters = fallback) }
        viewModelScope.launch { prefs.setHideCam(fallback.hideCam) }
        loadCatalog(reset = true)
    }

    // ---- Trakt Filters Right-Hand Drawer, Default Filter & Smart Lists ----

    fun openTraktFiltersDrawer(context: String = "home") {
        _uiState.update {
            it.copy(
                showTraktFiltersDrawer = true,
                traktFiltersDrawerContext = context
            )
        }
    }

    fun closeTraktFiltersDrawer() {
        _uiState.update { it.copy(showTraktFiltersDrawer = false) }
    }

    fun setTraktFiltersDrawerMode(mode: String) {
        val clean = if (mode == "advanced") "advanced" else "simple"
        _uiState.update { it.copy(traktFiltersDrawerMode = clean) }
        viewModelScope.launch { prefs.setTraktFilterDrawerMode(clean) }
    }

    fun updateActiveDrawerFilters(transform: (EmberFilters) -> EmberFilters) {
        if (_uiState.value.traktFiltersDrawerContext == "discover") {
            updateDiscoverFilters(transform)
        } else {
            updateFilters(transform)
        }
    }

    fun clearAllTraktFilters() {
        // Restore canonical defaults while preserving the active global Shows/Movies mode
        val currentTypeKey = _uiState.value.activeMediaTypeKey
        val cleared = EmberFilters(type = currentTypeKey, services = emptyList())
        if (_uiState.value.traktFiltersDrawerContext == "discover") {
            _uiState.update { state ->
                state.copy(
                    discoverQuery = "",
                    discoverFilters = cleared,
                    filters = state.filters.copy(type = currentTypeKey, services = emptyList()).withCamFilter(CamFilterMode.HIDE_CAM),
                    globalStreamingServices = emptyList()
                )
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    query = "",
                    filters = cleared,
                    discoverFilters = state.discoverFilters.copy(type = currentTypeKey, services = emptyList()).withCamFilter(CamFilterMode.HIDE_CAM),
                    globalStreamingServices = emptyList()
                )
            }
            loadCatalog(reset = true)
        }
        viewModelScope.launch {
            prefs.setHideCam(true)
            prefs.setGlobalStreamingServices(emptyList())
        }
        showMessage("Filters reset to defaults.")
    }

    fun saveCurrentFiltersAsDefault() {
        val active = _uiState.value.activeDrawerFilters()
        viewModelScope.launch {
            prefs.saveDefaultFilter(active)
            prefs.setHideCam(active.hideCam)
            _uiState.update { it.copy(defaultFilters = active) }
            showMessage("Saved as Default Filter.")
        }
    }

    fun saveCurrentFiltersAsSmartList(name: String) {
        val cleanName = name.trim().ifBlank { "My Smart List" }
        val active = _uiState.value.activeDrawerFilters()
        val now = System.currentTimeMillis()
        val newList = SmartFilterList(
            id = "smart_${now}_${cleanName.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").take(20)}",
            name = cleanName,
            filters = active,
            createdAtMs = now,
            updatedAtMs = now
        )
        viewModelScope.launch {
            val updated = prefs.saveSmartList(newList)
            _uiState.update {
                it.copy(
                    smartLists = updated,
                    selectedSmartListId = newList.id
                )
            }
            showMessage("Saved Smart List \"$cleanName\" under Lists.")
        }
    }

    fun selectSmartList(smartListId: String) {
        _uiState.update { it.copy(selectedSmartListId = smartListId) }
    }

    fun openSmartList(smartListId: String) {
        _uiState.update {
            it.copy(
                currentScreen = EmberScreen.Lists,
                selectedListsSection = "smart_lists",
                selectedSmartListId = smartListId
            )
        }
    }

    fun applySmartListToHome(smartList: SmartFilterList) {
        val resolvedMediaType = normalizeMediaType(smartList.filters.type, fallback = _uiState.value.activeMediaType)
        val resolvedTypeKey = if (resolvedMediaType == MediaType.MOVIE) "movie" else "show"
        val resolvedCalendarKey = if (resolvedMediaType == MediaType.MOVIE) "movies" else "shows"
        val scopedFilters = smartList.filters.copy(type = resolvedTypeKey)
        _uiState.update { state ->
            state.copy(
                currentScreen = EmberScreen.Home,
                activeMediaType = resolvedMediaType,
                filters = scopedFilters,
                discoverMediaType = resolvedTypeKey,
                discoverFilters = state.discoverFilters.copy(type = resolvedTypeKey),
                calendarMediaType = resolvedCalendarKey
            )
        }
        viewModelScope.launch {
            prefs.setActiveMediaType(resolvedMediaType)
            prefs.setHideCam(scopedFilters.hideCam)
        }
        loadCatalog(reset = true)
        showMessage("Applied Smart List \"${smartList.name}\" to Home.")
    }

    fun editSmartListInDrawer(smartList: SmartFilterList) {
        val resolvedMediaType = normalizeMediaType(smartList.filters.type, fallback = _uiState.value.activeMediaType)
        val resolvedTypeKey = if (resolvedMediaType == MediaType.MOVIE) "movie" else "show"
        val resolvedCalendarKey = if (resolvedMediaType == MediaType.MOVIE) "movies" else "shows"
        val scopedFilters = smartList.filters.copy(type = resolvedTypeKey)
        _uiState.update { state ->
            state.copy(
                activeMediaType = resolvedMediaType,
                filters = scopedFilters,
                discoverMediaType = resolvedTypeKey,
                discoverFilters = state.discoverFilters.copy(type = resolvedTypeKey),
                calendarMediaType = resolvedCalendarKey,
                showTraktFiltersDrawer = true,
                traktFiltersDrawerContext = "lists"
            )
        }
    }

    fun toggleSmartListOnHome(smartListId: String, showOnHome: Boolean) {
        val target = _uiState.value.smartLists.firstOrNull { it.id == smartListId } ?: return
        val updatedEntry = target.copy(
            showOnHome = showOnHome,
            updatedAtMs = System.currentTimeMillis()
        )
        viewModelScope.launch {
            val updatedList = prefs.saveSmartList(updatedEntry)
            _uiState.update { it.copy(smartLists = updatedList) }
            showMessage(
                if (showOnHome) "Added \"${target.name}\" to Home Screen."
                else "Removed \"${target.name}\" from Home Screen."
            )
        }
    }

    fun removeFromContinueWatching(card: EmberCard) {
        val mediaKey = card.toProgressMediaKey()
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            prefs.dismissContinueWatchingItem(mediaKey, now)
            // Clear local partial resume percentage in Room while preserving completed watched history
            runCatching {
                if (card.isShow) {
                    val eps = db.watchProgressDao().getShowEpisodes(mediaKey)
                    eps.filter { !it.isWatched && it.progress > 0f }.forEach { ep ->
                        db.watchProgressDao().upsertEpisode(
                            ep.copy(progress = 0f, updatedAtMs = now)
                        )
                    }
                } else {
                    val movie = db.watchProgressDao().getMovieProgress(mediaKey)
                    if (movie != null && !movie.isWatched && movie.progress > 0f) {
                        db.watchProgressDao().upsertMovieProgress(
                            movie.copy(progress = 0f, updatedAtMs = now)
                        )
                    }
                }
            }
            _uiState.update { state ->
                val remaining = state.continueWatchingItems.filterNot {
                    it.card.toProgressMediaKey() == mediaKey || it.card.key == card.key
                }
                val clearedHero = if (state.focusedHomeHero?.cardKey == card.key) null else state.focusedHomeHero
                state.copy(
                    continueWatchingItems = remaining,
                    focusedHomeHero = clearedHero,
                    dismissedContinueWatchingCount = (state.dismissedContinueWatchingCount + 1).coerceAtLeast(1)
                )
            }
            showMessage("Removed \"${card.title}\" from Continue Watching.")
        }
    }

    fun restoreDismissedContinueWatching() {
        viewModelScope.launch {
            prefs.restoreAllDismissedContinueWatching()
            _uiState.update { it.copy(dismissedContinueWatchingCount = 0) }
            showMessage("Restored hidden Continue Watching items.")
        }
    }

    fun deleteSmartList(smartListId: String) {
        val targetName = _uiState.value.smartLists.firstOrNull { it.id == smartListId }?.name
        viewModelScope.launch {
            val updated = prefs.deleteSmartList(smartListId)
            _uiState.update { state ->
                state.copy(
                    smartLists = updated,
                    selectedSmartListId = if (state.selectedSmartListId == smartListId) {
                        updated.firstOrNull()?.id
                    } else state.selectedSmartListId
                )
            }
            if (!targetName.isNullOrBlank()) {
                showMessage("Deleted Smart List \"$targetName\".")
            }
        }
    }

    fun loadCatalog(reset: Boolean = true) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val state = _uiState.value
            val targetPage = if (reset) 1 else state.currentPage + 1
            val showBlockingSpinner = !reset || state.cards.isEmpty()
            if (showBlockingSpinner || state.catalogError != null) {
                _uiState.update {
                    it.copy(
                        isCatalogLoading = showBlockingSpinner,
                        catalogError = if (reset) null else it.catalogError
                    )
                }
            }
            runCatching {
                val roomAvailability = roomAvailabilityByCompositeKeyFlow.value
                val desiredCount = if (reset) {
                    com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE
                } else {
                    com.example.data.repository.CatalogPaginationManager.DEFAULT_CHUNK_SIZE
                }
                val existingKeys = if (reset) emptySet() else state.cards.map { it.key }.toHashSet()
                val collectedNew = LinkedHashMap<String, EmberCard>()
                var pageCursor = targetPage
                var lastResp: EmberSearchResponse? = null
                val maxPages = if (reset) 4 else 3
                var pagesFetched = 0
                while (pagesFetched < maxPages && collectedNew.size < desiredCount) {
                    val resp = api.search(query = state.query, filters = state.filters, page = pageCursor)
                    lastResp = resp
                    pagesFetched += 1
                    if (resp.results.isEmpty()) break
                    val normalizedPage = resp.results.map { rawCard ->
                        val resolved = resolvedPosterCache[rawCard.key]
                            ?: EmberCard.resolvePosterUrl(rawCard.poster, width = 342)
                        val detectedCam = CamVideoDetector.isCam(
                            quality = rawCard.quality,
                            title = rawCard.title,
                            explicitCamFlag = rawCard.isCam
                        )
                        val compositeKey = rawCard.tmdbId.takeIf { it > 0 }?.let { it to rawCard.isShow }
                        val roomRecord = compositeKey?.let { roomAvailability[it] }
                        val verifiedAvailable = roomRecord?.isStreamingNow == true || rawCard.availableOnVseeBox
                        rawCard.copy(
                            poster = resolved ?: rawCard.poster,
                            isCam = detectedCam,
                            availableOnVseeBox = verifiedAvailable,
                            catalogStatus = if (verifiedAvailable) {
                                VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW
                            } else {
                                ""
                            }
                        )
                    }.filter { card ->
                        state.filters.matchesCamPolicy(card) &&
                            (!state.isKidsModeActive || KidsContentFilter.isAllowedForKids(
                                certification = null,
                                genres = card.genres
                            ))
                    }
                    normalizedPage.forEach { card ->
                        if (card.key !in existingKeys) {
                            collectedNew.putIfAbsent(card.key, card)
                        }
                    }
                    val totalSoFar = (if (reset) 0 else state.cards.size) + collectedNew.size
                    if (resp.total > 0 && totalSoFar >= resp.total) break
                    pageCursor = resp.page + 1
                }
                val finalResp = lastResp ?: EmberSearchResponse()
                val normalizedResults = collectedNew.values.toList()
                Triple(finalResp, normalizedResults, finalResp.results.isNotEmpty())
            }.onSuccess { (resp, normalizedResults, lastPageNonEmpty) ->
                val merged = if (reset) normalizedResults else (state.cards + normalizedResults).distinctBy { it.key }
                val verifiedCards = normalizedResults.filter { it.availableOnVseeBox }
                if (verifiedCards.isNotEmpty()) {
                    vseeCatalogCardsFlow.update { existing ->
                        (existing + verifiedCards).distinctBy { it.key }
                    }
                }
                _uiState.update {
                    it.copy(
                        cards = merged,
                        facets = resp.facets,
                        totalResults = resp.total,
                        currentPage = resp.page,
                        hasMore = merged.size < resp.total && lastPageNonEmpty,
                        isCatalogLoading = false,
                        catalogError = null
                    )
                }
                val currentFocused = _uiState.value.focusedHomeCard
                if (merged.isNotEmpty() && (currentFocused == null || (reset && merged.none { it.key == currentFocused.key }))) {
                    val st = _uiState.value
                    val showMandatoryRails = st.query.isBlank() && st.filters.advancedFilterCount == 0
                    val firstCw = if (showMandatoryRails && currentFocused == null) {
                        st.continueWatchingItems.firstOrNull { item ->
                            when (st.filters.type) {
                                "show" -> item.card.isShow
                                "movie" -> !item.card.isShow
                                else -> true
                            }
                        }
                    } else null
                    if (firstCw != null) {
                        onHomeContinueWatchingFocused(firstCw)
                    } else {
                        onHomeCardFocused(merged.first())
                    }
                }
                backfillMissingPosters(normalizedResults)
                if (hasActiveStreamingServiceFilter()) {
                    hydrateMissingStreamingServicesForActiveLists(extraCards = merged)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCatalogLoading = false,
                        catalogError = err.message ?: "Unable to reach watchonvseebox.com"
                    )
                }
            }
        }
    }

    // ---- Full-Screen Title Page ----

    fun openTitleFromList(
        card: EmberCard,
        listKey: String? = null,
        selectionMode: String? = null,
        initialSeason: Int? = null,
        knownTraktId: Int = 0,
        itemIndex: Int = -1
    ) {
        val current = _uiState.value
        activeDrillDownOrigin = DrillDownReturnTarget(
            screen = current.currentScreen,
            listKey = listKey,
            cardKey = card.key,
            mediaType = current.filters.type,
            selectionMode = selectionMode,
            itemIndex = itemIndex
        )
        openTitle(card = card, initialSeason = initialSeason, knownTraktId = knownTraktId)
    }

    fun recordLongPressOrigin(
        card: EmberCard,
        screen: EmberScreen = _uiState.value.currentScreen,
        listKey: String? = null,
        selectionMode: String? = null,
        itemIndex: Int = -1
    ) {
        val current = _uiState.value
        val resolvedListKey = listKey ?: when (screen) {
            EmberScreen.Home -> current.lastViewedHomeRailId.takeIf { it.isNotBlank() }
            EmberScreen.Discover -> current.discoverCategory.key
            EmberScreen.Lists, EmberScreen.Watchlists -> current.selectedUnifiedWatchlistId
            else -> null
        }
        activeLongPressOrigin = DrillDownReturnTarget(
            screen = screen,
            listKey = resolvedListKey,
            cardKey = card.key,
            mediaType = current.filters.type,
            selectionMode = selectionMode,
            itemIndex = itemIndex,
            preferNextOnRemoval = true
        )
    }

    fun restoreFocusAfterLongPress(clearOnly: Boolean = false) {
        val origin = activeLongPressOrigin
        activeLongPressOrigin = null
        if (!clearOnly && origin != null) {
            _uiState.update {
                it.copy(pendingDrillDownReturn = origin.copy(token = System.nanoTime()))
            }
        }
    }

    fun consumeDrillDownReturn() {
        if (_uiState.value.pendingDrillDownReturn != null) {
            _uiState.update { it.copy(pendingDrillDownReturn = null) }
        }
    }

    fun openTitle(card: EmberCard, initialSeason: Int? = null, knownTraktId: Int = 0) {
        activeWatchSummaryJob?.cancel()
        activeEpisodesObserveJob?.cancel()
        activeMetadataJob?.cancel()
        val currentBeforeOpen = _uiState.value
        val preserveExistingOrigin = activeDrillDownOrigin != null && (
            activeDrillDownOrigin?.screen == EmberScreen.Calendar ||
                activeDrillDownOrigin?.cardKey == card.key ||
                currentBeforeOpen.activeCard != null
            )
        if (!preserveExistingOrigin) {
            activeDrillDownOrigin = DrillDownReturnTarget(
                screen = currentBeforeOpen.currentScreen,
                listKey = when (currentBeforeOpen.currentScreen) {
                    EmberScreen.Home -> currentBeforeOpen.lastViewedHomeRailId.takeIf { it.isNotBlank() }
                    EmberScreen.Discover -> currentBeforeOpen.discoverCategory.key
                    EmberScreen.Lists, EmberScreen.Watchlists -> currentBeforeOpen.selectedUnifiedWatchlistId
                    else -> null
                },
                cardKey = card.key,
                mediaType = currentBeforeOpen.filters.type
            )
        }
        val mediaKey = card.toProgressMediaKey()
        val isLocalMovieWatched = !card.isShow && (currentBeforeOpen.movieWatchedMap[mediaKey] == true)
        _uiState.update {
            it.copy(
                activeCard = card,
                pendingDrillDownReturn = null,
                activeDetail = null,
                activeSeasons = emptyList(),
                selectedSeasonNumber = initialSeason,
                isDetailLoading = true,
                detailError = null,
                watchedEpisodes = EmberWatchedStore.loadLocal(appContext, card.key).keys,
                isMovieWatchedOnTrakt = isLocalMovieWatched || (!card.isShow && card.tmdbId > 0 && card.tmdbId in watchedMovieTmdbIds),
                isOnTraktWatchlist = card.tmdbId > 0 && "${card.kind}_${card.tmdbId}" in watchlistTmdbKeys,
                activeTraktId = knownTraktId,
                activeImdbHeaderBar = buildFallbackImdbHeader(card, null),
                activeWatchSummary = null,
                activeEpisodeProgressMap = emptyMap(),
                selectedEpisodeDetail = null,
                isEpisodeDetailLoading = false,
                selectedPersonProfile = null,
                isPersonProfileLoading = false
            )
        }

        // Observe live Nabo-style Watch Info metrics & per-episode metadata from Room
        if (card.isShow) {
            activeEpisodesObserveJob = viewModelScope.launch {
                watchProgressRepo.observeShowEpisodes(mediaKey).collectLatest { rows ->
                    val map = rows.associateBy { it.seasonNumber to it.episodeNumber }
                    val roomWatched = rows.filter { it.isWatched }.map { it.seasonNumber to it.episodeNumber }.toSet()
                    _uiState.update { state ->
                        if (state.activeCard?.key != card.key) state
                        else state.copy(
                            activeEpisodeProgressMap = map,
                            watchedEpisodes = if (roomWatched.isNotEmpty()) state.watchedEpisodes + roomWatched else state.watchedEpisodes
                        )
                    }
                }
            }
        }
        activeWatchSummaryJob = viewModelScope.launch {
            if (card.isShow) {
                watchProgressRepo.observeShowWatchSummary(
                    showMediaKey = mediaKey,
                    fallbackFirstAirDate = card.year?.let { "$it-01-01" }
                ).collectLatest { summary ->
                    _uiState.update { state ->
                        if (state.activeCard?.key != card.key) state
                        else state.copy(activeWatchSummary = summary)
                    }
                }
            } else {
                watchProgressRepo.observeMovieWatchSummary(
                    mediaKey = mediaKey,
                    fallbackReleaseDate = card.year?.let { "$it-01-01" }
                ).collectLatest { summary ->
                    _uiState.update { state ->
                        if (state.activeCard?.key != card.key) state
                        else state.copy(
                            activeWatchSummary = summary,
                            isMovieWatchedOnTrakt = summary.isWatched || state.isMovieWatchedOnTrakt
                        )
                    }
                }
            }
        }

        openTitleJob?.cancel()
        openTitleJob = viewModelScope.launch {
            val detailDeferred = async(Dispatchers.IO) { runCatching { api.detail(card) } }
            val episodesDeferred = async(Dispatchers.IO) {
                if (card.isShow) runCatching { api.episodes(card) }.getOrDefault(emptyList()) else emptyList()
            }
            val roomWatchedDeferred = async(Dispatchers.IO) {
                if (card.isShow) {
                    runCatching {
                        db.watchProgressDao().getShowEpisodes(mediaKey)
                            .filter { it.isWatched }
                            .map { it.seasonNumber to it.episodeNumber }
                            .toSet()
                    }.getOrDefault(emptySet())
                } else emptySet()
            }
            val shouldFetchTraktWatched = _uiState.value.isTraktActive && card.isShow
            val traktWatchedDeferred = if (shouldFetchTraktWatched) {
                async(Dispatchers.IO) {
                    runCatching { traktHub.fetchWatchedShowEpisodes(knownTraktId, card.tmdbId) }.getOrDefault(emptySet())
                }
            } else null
            val shouldFetchEmberWatched = session.token != null && card.isShow
            val emberWatchedDeferred = if (shouldFetchEmberWatched) {
                async(Dispatchers.IO) {
                    runCatching { api.watched(card).map { it.season to it.episode }.toSet() }.getOrDefault(emptySet())
                }
            } else null

            val detailResult = detailDeferred.await()
            val detail = detailResult.getOrNull()
            val detailFailure = detailResult.exceptionOrNull()?.message
            val rawSeasons = episodesDeferred.await().sortedBy { it.number }
            val lastMainSeasonNum = rawSeasons.filter { it.number > 0 }.maxOfOrNull { it.number } ?: 0
            val seasons = rawSeasons.map { season ->
                val totalEps = season.episodes.maxOfOrNull { it.episode } ?: season.episodes.size
                season.copy(
                    episodes = season.episodes.map { ep ->
                        val flags = EpisodeMilestoneTagger.computeFlags(
                            seasonNumber = season.number,
                            episodeNumber = ep.episode,
                            totalEpisodesInSeason = totalEps,
                            showStatus = null,
                            lastMainSeasonNumber = lastMainSeasonNum
                        )
                        ep.copy(
                            isSeasonPremiere = ep.isSeasonPremiere || flags.isSeasonPremiere,
                            isSeriesPremiere = ep.isSeriesPremiere || flags.isSeriesPremiere,
                            isSeasonFinale = ep.isSeasonFinale || flags.isSeasonFinale,
                            isSeriesFinale = ep.isSeriesFinale || flags.isSeriesFinale
                        )
                    }
                )
            }
            val roomWatched = roomWatchedDeferred.await()
            val localWatched = EmberWatchedStore.loadLocal(appContext, card.key).keys
            val immediateWatched = localWatched + roomWatched

            val chosenSeason = when {
                initialSeason != null && seasons.any { it.number == initialSeason } -> initialSeason
                seasons.any { it.number > 0 } -> seasons.first { it.number > 0 }.number
                else -> seasons.firstOrNull()?.number
            }

            val resolvedCard = detail?.card ?: card
            _uiState.update {
                if (it.activeCard?.key != card.key) it
                else it.copy(
                    activeCard = resolvedCard,
                    activeDetail = detail,
                    activeSeasons = seasons,
                    selectedSeasonNumber = chosenSeason,
                    isDetailLoading = false,
                    detailError = if (detail == null) {
                        detailFailure ?: "Could not verify Heat / Ultra availability for this title."
                    } else null,
                    watchedEpisodes = it.watchedEpisodes + immediateWatched,
                    activeImdbHeaderBar = it.activeImdbHeaderBar ?: buildFallbackImdbHeader(resolvedCard, detail)
                )
            }

            // Merge remote Trakt / Ember watched sets after detail+episodes are already rendered
            val remoteWatched = buildSet {
                traktWatchedDeferred?.let { addAll(it.await()) }
                emberWatchedDeferred?.let { addAll(it.await()) }
            }
            val mergedWatched = immediateWatched + remoteWatched
            if (remoteWatched.isNotEmpty()) {
                _uiState.update { state ->
                    if (state.activeCard?.key != card.key) state
                    else state.copy(watchedEpisodes = state.watchedEpisodes + remoteWatched)
                }
            }

            // Persist Ember episode catalog into Room with strict aired + platform availability & premiere/finale flags
            if (resolvedCard.isShow && seasons.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    val todayIso = WatchProgressRepository.todayIsoDate()
                    val seeds = seasons.flatMap { s ->
                        val seasonHasVodUltra = EmberAvailability.episodeAvailableOnVodUltra(detail, s)
                        s.episodes.map { ep ->
                            val cleanAirDate = ep.airDate.takeIf { it.isNotBlank() }
                            val availableOnPlatform = ep.heatId.isNotBlank() || seasonHasVodUltra
                            EpisodeMetadataSeed(
                                seasonNumber = s.number,
                                episodeNumber = ep.episode,
                                title = ep.title,
                                airDate = cleanAirDate,
                                isAvailable = WatchProgressRepository.isAiredAndAvailable(
                                    airDate = cleanAirDate,
                                    isAvailable = availableOnPlatform,
                                    todayIso = todayIso
                                ),
                                runtimeMinutes = ep.minutes ?: 0,
                                stillUrl = ep.image.takeIf { it.isNotBlank() },
                                isSeasonPremiere = ep.isSeasonPremiere,
                                isSeriesPremiere = ep.isSeriesPremiere,
                                isSeasonFinale = ep.isSeasonFinale,
                                isSeriesFinale = ep.isSeriesFinale
                            )
                        }
                    }
                    runCatching {
                        watchProgressRepo.syncShowEpisodesMetadata(
                            showMediaKey = mediaKey,
                            showTmdbId = resolvedCard.tmdbId,
                            showImdbId = resolvedCard.imdbId.orEmpty(),
                            episodes = seeds,
                            preWatchedKeys = mergedWatched
                        )
                    }
                }
            }

            // Enrich Top IMDb Header Bar (TMDB external_ids + 7-day cached OMDb) & defer full TMDB season sync
            activeMetadataJob = viewModelScope.launch {
                val header = runCatching {
                    metadataRepo.fetchImdbHeaderBar(
                        tmdbId = resolvedCard.tmdbId,
                        isShow = resolvedCard.isShow,
                        fallbackImdbId = resolvedCard.imdbId.orEmpty(),
                        fallbackYear = resolvedCard.year?.toString().orEmpty(),
                        fallbackContentRating = detail?.rated.orEmpty(),
                        fallbackRuntimeMinutes = resolvedCard.runtime ?: 0,
                        fallbackTmdbRating = resolvedCard.imdb ?: 0.0
                    )
                }.getOrNull()
                if (header != null) {
                    val mergedHeader = mergeHeaderWithCardFallback(header, resolvedCard, detail)
                    recordServiceEnrichment(
                        cardKey = resolvedCard.key,
                        mediaKey = mediaKey,
                        tmdbId = resolvedCard.tmdbId,
                        isShow = resolvedCard.isShow,
                        originatingService = mergedHeader.originatingService,
                        usStreamingServices = mergedHeader.usStreamingServices
                    )
                    _uiState.update { state ->
                        if (state.activeCard?.key != card.key) state
                        else state.copy(activeImdbHeaderBar = mergedHeader)
                    }
                }
                if (resolvedCard.isShow && resolvedCard.tmdbId > 0) {
                    delay(450L)
                    if (_uiState.value.activeCard?.key != card.key) return@launch
                    val activeSeason = _uiState.value.selectedSeasonNumber ?: chosenSeason
                    runCatching {
                        metadataRepo.syncAllShowSeasons(
                            showMediaKey = mediaKey,
                            tmdbId = resolvedCard.tmdbId,
                            watchProgressRepo = watchProgressRepo,
                            preWatchedKeys = mergedWatched,
                            maxSeasonsToFetch = MetadataRepository.INITIAL_ACTIVE_SEASON_HYDRATION_LIMIT,
                            prioritySeasonNumber = activeSeason
                        )
                    }
                    if (activeSeason != null) {
                        hydratedShowSeasonKeys.add("${mediaKey}_s$activeSeason")
                    }
                }
            }
        }
    }

    fun retryActiveTitle() {
        val current = _uiState.value
        val card = current.activeCard ?: return
        openTitle(card, initialSeason = current.selectedSeasonNumber, knownTraktId = current.activeTraktId)
    }

    fun selectSeason(seasonNumber: Int) {
        _uiState.update { it.copy(selectedSeasonNumber = seasonNumber) }
        val state = _uiState.value
        val activeCard = state.activeCard ?: return
        if (!activeCard.isShow || activeCard.tmdbId <= 0) return
        val mediaKey = activeCard.toProgressMediaKey()
        val seasonKey = "${mediaKey}_s$seasonNumber"
        if (!hydratedShowSeasonKeys.add(seasonKey)) return
        seasonHydrationJob?.cancel()
        seasonHydrationJob = viewModelScope.launch {
            runCatching {
                metadataRepo.syncSingleShowSeason(
                    showMediaKey = mediaKey,
                    tmdbId = activeCard.tmdbId,
                    seasonNumber = seasonNumber,
                    watchProgressRepo = watchProgressRepo,
                    preWatchedKeys = state.watchedEpisodes
                )
            }
        }
    }

    fun closeTitle() {
        openTitleJob?.cancel()
        openTitleJob = null
        activeWatchSummaryJob?.cancel()
        activeWatchSummaryJob = null
        activeEpisodesObserveJob?.cancel()
        activeEpisodesObserveJob = null
        activeMetadataJob?.cancel()
        activeMetadataJob = null
        detailEpisodeHydrationJob?.cancel()
        detailEpisodeHydrationJob = null
        seasonHydrationJob?.cancel()
        seasonHydrationJob = null
        personProfileJob?.cancel()
        personProfileJob = null
        val returnTarget = (activeDrillDownOrigin ?: _uiState.value.pendingDrillDownReturn)
            ?.copy(token = System.nanoTime())
        activeDrillDownOrigin = null
        _uiState.update {
            it.copy(
                activeCard = null,
                pendingDrillDownReturn = returnTarget,
                activeDetail = null,
                activeSeasons = emptyList(),
                selectedSeasonNumber = null,
                isDetailLoading = false,
                detailError = null,
                activeImdbHeaderBar = null,
                activeWatchSummary = null,
                activeEpisodeProgressMap = emptyMap(),
                selectedEpisodeDetail = null,
                isEpisodeDetailLoading = false,
                selectedPersonProfile = null,
                isPersonProfileLoading = false
            )
        }
    }

    // ---- Strict Heat VOD & VOD Ultra Launching ----

    fun dismissAutopilotFallbackGuidance() {
        AutopilotController.clearFallbackGuidance()
        _uiState.update { it.copy(autopilotFallbackGuidance = null) }
    }

    fun launchOnHeatVod(card: EmberCard, season: EmberSeason? = null, episode: EmberEpisode? = null) {
        val currentState = _uiState.value
        val matchedDetail = currentState.activeDetail?.takeIf {
            currentState.activeCard?.key == card.key || currentState.activeCard?.tmdbId == card.tmdbId
        }
        val matchedSeasons = if (matchedDetail != null) currentState.activeSeasons else emptyList()
        val matchedWatched = if (matchedDetail != null) currentState.watchedEpisodes else emptySet()
        launchOnHeatVodInternal(
            card = card,
            season = season,
            episode = episode,
            detail = matchedDetail,
            seasons = matchedSeasons,
            watchedEpisodes = matchedWatched
        )
    }

    private fun launchOnHeatVodInternal(
        card: EmberCard,
        season: EmberSeason?,
        episode: EmberEpisode?,
        detail: EmberTitleDetail?,
        seasons: List<EmberSeason>,
        watchedEpisodes: Set<Pair<Int, Int>>,
        allowUnverifiedDetailFallback: Boolean = false
    ) {
        if (!EmberAvailability.hasHeatVod(detail) && !(allowUnverifiedDetailFallback && detail == null)) {
            showMessage("${card.title} is not available on Heat.")
            return
        }
        // When launching a TV show from the top "Watch Next on Heat" chip or Quick Launch (season == null && episode == null),
        // automatically resolve the next unwatched available episode for zero-input Autopilot launch.
        val lastCompleted = WatchSessionTracker.getLastCompletedEpisode(card.key)
        val mergedWatched = if (lastCompleted != null) watchedEpisodes + lastCompleted else watchedEpisodes
        val targetPair: Pair<EmberSeason, EmberEpisode>? = when {
            season != null && episode != null -> season to episode
            card.isShow && seasons.isNotEmpty() -> {
                EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                    detail = detail,
                    seasons = seasons,
                    watchedEpisodes = mergedWatched,
                    targetApp = EmberWatchApp.HeatVod,
                    afterEpisode = lastCompleted
                ) ?: run {
                    showMessage("No unwatched available episodes left on Heat.")
                    return
                }
            }
            else -> null
        }
        val targetSeason = targetPair?.first ?: season
        val targetEpisode = targetPair?.second ?: episode

        if (targetEpisode != null && targetEpisode.heatId.isNotBlank() &&
            !EmberAvailability.episodeAvailableOnHeatVod(detail, targetEpisode)
        ) {
            val code = com.example.ember.ui.EpisodeCodeFormatter.format(targetSeason?.number ?: 1, targetEpisode.episode)
            showMessage("$code is not available on Heat.")
            return
        }
        if (!HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.HEAT_VOD)) {
            showMessage("Heat is not installed on this device.")
            return
        }

        val epPayload = if (targetSeason != null && targetEpisode != null) {
            EmberAvailability.buildHeatVodEpisodePayload(
                seasons = if (seasons.isNotEmpty()) seasons else listOf(targetSeason),
                targetSeasonNumber = targetSeason.number,
                targetEpisodeNumber = targetEpisode.episode
            )
        } else null

        val autopilotOn = AutopilotController.isServiceEnabled(appContext)
        val epSuffix = if (targetSeason != null && targetEpisode != null) {
            " ${com.example.ember.ui.EpisodeCodeFormatter.format(targetSeason.number, targetEpisode.episode)}"
        } else ""

        // If Heat VOD contentId is missing, engage Heat VOD Autopilot (Search -> Select -> Season/Episode -> Play)
        // so movies and TV shows still open cleanly with zero extra input.
        if (card.contentId.isBlank()) {
            if (autopilotOn) {
                val vodTitle = VodTitle(
                    mediaKey = card.key,
                    title = card.title,
                    mediaType = if (card.isShow) MediaType.SHOW else MediaType.MOVIE,
                    releaseYear = card.year ?: 0,
                    tmdbId = card.tmdbId,
                    vodApps = listOf("Heat VOD"),
                    isCam = card.isCamRelease
                )
                if (targetSeason != null && targetEpisode != null) {
                    AutopilotController.startShowEpisodeAutopilot(
                        target = VodAppTarget.HEAT_VOD,
                        item = vodTitle,
                        season = targetSeason.number,
                        episode = targetEpisode.episode,
                        episodeTitle = targetEpisode.title,
                        autoPlay = session.autoPlayOnLaunch
                    )
                } else {
                    AutopilotController.startMovieAutopilot(
                        target = VodAppTarget.HEAT_VOD,
                        item = vodTitle,
                        autoPlay = session.autoPlayOnLaunch
                    )
                }
            } else {
                val steps = AutopilotController.buildKeyPressSteps(
                    targetPackage = HeatVodLauncher.HEAT_VOD,
                    title = card.title,
                    stage = AutopilotStage.OPENING_SEARCH,
                    seasonNumber = targetSeason?.number,
                    episodeNumber = targetEpisode?.episode
                )
                AutopilotController.publishFallbackGuidance(
                    com.example.autopilot.AutopilotFallbackGuidance(
                        targetPackage = HeatVodLauncher.HEAT_VOD,
                        targetAppName = "Heat",
                        title = card.title,
                        seasonNumber = targetSeason?.number,
                        episodeNumber = targetEpisode?.episode,
                        reason = if (AutopilotController.isRestrictedSettings(appContext)) {
                            "Android 14 Restricted Settings blocked Autopilot — follow remote steps in Heat."
                        } else {
                            "Autopilot is OFF — follow remote steps in Heat."
                        },
                        keyPressSteps = steps,
                        restrictedSettingsBlocked = AutopilotController.isRestrictedSettings(appContext)
                    )
                )
                AutopilotController.copyAndShowManualGuidance(
                    context = appContext,
                    clipboardText = card.title,
                    remoteInstructions = steps.joinToString(" ")
                )
            }
            val opened = HeatVodLauncher.searchInHeatVod(appContext, card.title) ||
                runCatching { appContext.startActivity(HeatVodLauncher.heatVodSplash()) }.isSuccess
            if (!opened) {
                if (autopilotOn) AutopilotController.cancelJob("Could not open Heat")
                showMessage("Could not open Heat.")
                return
            }
            schedulePlaybackTracking(
                card = card,
                season = targetSeason?.number,
                episode = targetEpisode?.episode,
                episodeMinutes = targetEpisode?.minutes,
                targetPackage = HeatVodLauncher.HEAT_VOD,
                episodeTitle = targetEpisode?.title.orEmpty()
            )
            showMessage(
                if (autopilotOn) "Opening ${card.title}$epSuffix in Heat (Autopilot active)…"
                else "Opening Heat — search for \"${card.title}\"$epSuffix."
            )
            return
        }

        // Direct watchonvseebox trampoline launch: SplashActivity -> MainActivity -> PlayActivity (movie or
        // direct episode payload) or DetailActivity + Heat VOD episode autopilot when epPayload is absent.
        val launched = HeatVodLauncher.openInHeatVod(
            context = appContext,
            contentId = card.contentId,
            title = card.title,
            isShow = card.isShow,
            year = card.year ?: 0,
            autoPlay = session.autoPlayOnLaunch,
            episode = epPayload,
            tmdbId = card.tmdbId,
            imdbId = card.imdbId.orEmpty(),
            seasonNumber = targetSeason?.number,
            episodeNumber = targetEpisode?.episode
        )
        if (!launched) {
            showMessage("Could not open Heat.")
            return
        }

        // Never mark watched at 0% on launch: send scrobble/start, start live 15s foreground tracker & threshold worker.
        schedulePlaybackTracking(
            card = card,
            season = targetSeason?.number,
            episode = targetEpisode?.episode,
            episodeMinutes = targetEpisode?.minutes,
            targetPackage = HeatVodLauncher.HEAT_VOD,
            episodeTitle = targetEpisode?.title.orEmpty()
        )
        if (!autopilotOn && epPayload == null && card.isShow && targetSeason != null && targetEpisode != null) {
            val steps = AutopilotController.buildKeyPressSteps(
                targetPackage = HeatVodLauncher.HEAT_VOD,
                title = card.title,
                stage = AutopilotStage.SELECTING_SEASON_EPISODE,
                seasonNumber = targetSeason.number,
                episodeNumber = targetEpisode.episode
            )
            val guidance = "Autopilot is OFF — \"${card.title}\" opened in Heat. ${steps.joinToString(" ")}"
            AutopilotController.copyAndShowManualGuidance(
                context = appContext,
                clipboardText = card.title,
                remoteInstructions = guidance
            )
            showMessage(guidance)
        } else {
            showMessage("Opening ${card.title}$epSuffix in Heat…")
        }
    }

    fun searchTitleInHeatVod(card: EmberCard) {
        if (!HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.HEAT_VOD)) {
            showMessage("Heat is not installed on this device.")
            return
        }
        val opened = HeatVodLauncher.searchInHeatVod(appContext, card.title)
        showMessage(
            if (opened) "Searching \"${card.title}\" in Heat…"
            else "Could not open Heat search."
        )
    }

    fun requestLaunchOnVodUltra(card: EmberCard, season: EmberSeason? = null, episode: EmberEpisode? = null) {
        val currentState = _uiState.value
        val matchedDetail = currentState.activeDetail?.takeIf {
            currentState.activeCard?.key == card.key || currentState.activeCard?.tmdbId == card.tmdbId
        }
        val matchedSeasons = if (matchedDetail != null) currentState.activeSeasons else emptyList()
        val matchedWatched = if (matchedDetail != null) currentState.watchedEpisodes else emptySet()
        requestLaunchOnVodUltraInternal(
            card = card,
            season = season,
            episode = episode,
            detail = matchedDetail,
            seasons = matchedSeasons,
            watchedEpisodes = matchedWatched
        )
    }

    private fun requestLaunchOnVodUltraInternal(
        card: EmberCard,
        season: EmberSeason?,
        episode: EmberEpisode?,
        detail: EmberTitleDetail?,
        seasons: List<EmberSeason>,
        watchedEpisodes: Set<Pair<Int, Int>>
    ) {
        if (!EmberAvailability.hasVodUltra(detail)) {
            showMessage("${card.title} is not available on Ultra.")
            return
        }
        val lastCompleted = WatchSessionTracker.getLastCompletedEpisode(card.key)
        val mergedWatched = if (lastCompleted != null) watchedEpisodes + lastCompleted else watchedEpisodes
        val targetPair: Pair<EmberSeason, EmberEpisode>? = when {
            season != null && episode != null -> season to episode
            card.isShow && seasons.isNotEmpty() -> {
                EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                    detail = detail,
                    seasons = seasons,
                    watchedEpisodes = mergedWatched,
                    targetApp = EmberWatchApp.VodUltra,
                    afterEpisode = lastCompleted
                ) ?: run {
                    showMessage("No unwatched available episodes left on Ultra.")
                    return
                }
            }
            else -> null
        }
        val targetSeason = targetPair?.first ?: season
        val targetEpisode = targetPair?.second ?: episode

        if (targetSeason != null && targetSeason.sources.isNotEmpty() &&
            !EmberAvailability.episodeAvailableOnVodUltra(detail, targetSeason)
        ) {
            showMessage("Season ${targetSeason.number} is not available on Ultra.")
            return
        }
        if (!HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.VOD_ULTRA)) {
            showMessage("Ultra is not installed on this device.")
            return
        }

        val autopilotOn = AutopilotController.isServiceEnabled(appContext)
        _uiState.update {
            it.copy(
                isAutopilotEnabled = autopilotOn,
                isAutopilotRestricted = !autopilotOn && AutopilotController.isRestrictedSettings(appContext)
            )
        }
        val pending = PendingVodUltraLaunch(
            card = card,
            season = targetSeason?.number,
            episode = targetEpisode?.episode,
            episodeTitle = targetEpisode?.title,
            episodeMinutes = targetEpisode?.minutes
        )
        if (!autopilotOn) {
            _uiState.update { it.copy(pendingVodUltraLaunch = pending) }
            return
        }
        executeVodUltraLaunch(pending, withAutopilot = true)
    }

    fun dismissAutopilotPrompt() {
        _uiState.update { it.copy(pendingVodUltraLaunch = null) }
    }

    fun openAccessibilitySettingsForAutopilot() {
        AutopilotController.openAccessibilitySettings(appContext)
        _uiState.update { it.copy(pendingVodUltraLaunch = null) }
    }

    fun openAppInfoForAutopilot() {
        if (!AutopilotController.openAppInfo(appContext)) {
            showMessage("Could not open Android App Info on this device.")
        }
    }

    fun launchPendingVodUltraWithoutAutopilot() {
        val pending = _uiState.value.pendingVodUltraLaunch ?: return
        _uiState.update { it.copy(pendingVodUltraLaunch = null) }
        executeVodUltraLaunch(pending, withAutopilot = false)
    }

    private fun executeVodUltraLaunch(pending: PendingVodUltraLaunch, withAutopilot: Boolean) {
        val card = pending.card
        val epSuffix = if (pending.season != null && pending.episode != null) {
            " ${com.example.ember.ui.EpisodeCodeFormatter.format(pending.season, pending.episode)}"
        } else ""
        if (withAutopilot) {
            val vodTitle = VodTitle(
                mediaKey = card.key,
                title = card.title,
                mediaType = if (card.isShow) MediaType.SHOW else MediaType.MOVIE,
                releaseYear = card.year ?: 0,
                tmdbId = card.tmdbId,
                vodApps = listOf("VOD Ultra")
            )
            AutopilotController.startJob(
                target = VodAppTarget.VOD_ULTRA,
                item = vodTitle,
                season = pending.season,
                episode = pending.episode,
                episodeTitle = pending.episodeTitle,
                autoPlay = session.autoPlayOnLaunch
            )
        } else {
            val steps = AutopilotController.buildKeyPressSteps(
                targetPackage = HeatVodLauncher.VOD_ULTRA,
                title = card.title,
                stage = AutopilotStage.LAUNCHING_APP,
                seasonNumber = pending.season,
                episodeNumber = pending.episode
            )
            val restricted = AutopilotController.isRestrictedSettings(appContext)
            AutopilotController.publishFallbackGuidance(
                com.example.autopilot.AutopilotFallbackGuidance(
                    targetPackage = HeatVodLauncher.VOD_ULTRA,
                    targetAppName = "Ultra",
                    title = card.title,
                    seasonNumber = pending.season,
                    episodeNumber = pending.episode,
                    reason = if (restricted) {
                        "Android 14 Restricted Settings blocked Autopilot — use your remote in Ultra."
                    } else {
                        "Autopilot is OFF — follow remote steps in Ultra."
                    },
                    keyPressSteps = steps,
                    restrictedSettingsBlocked = restricted
                )
            )
            val epHint = if (epSuffix.isNotBlank()) " →$epSuffix" else ""
            val guidance = "Autopilot is OFF — \"${card.title}\" copied. Press Up → Left → OK (Search) → Paste → OK$epHint in Ultra."
            AutopilotController.copyAndShowManualGuidance(
                context = appContext,
                clipboardText = card.title,
                remoteInstructions = guidance
            )
            showMessage(guidance)
        }
        val opened = HeatVodLauncher.openVodUltra(appContext, fresh = withAutopilot)
        if (!opened) {
            if (withAutopilot) AutopilotController.cancelJob("Could not open Ultra")
            showMessage("Could not open Ultra.")
            return
        }
        // Never mark watched at 0% on launch: send scrobble/start, start live 15s foreground tracker & threshold worker.
        schedulePlaybackTracking(
            card = card,
            season = pending.season,
            episode = pending.episode,
            episodeMinutes = pending.episodeMinutes,
            targetPackage = HeatVodLauncher.VOD_ULTRA
        )
        showMessage(
            if (withAutopilot) "Opening ${card.title}$epSuffix in Ultra (Autopilot active)…"
            else "Opening Ultra — search for \"${card.title}\"$epSuffix."
        )
    }

    fun recordLastViewedHomeRail(railId: String) {
        val clean = railId.trim()
        if (clean.isEmpty() || clean == "catalog_search") return
        if (_uiState.value.lastViewedHomeRailId == clean && !_uiState.value.startupForceContinueWatching) return
        _uiState.update {
            it.copy(
                lastViewedHomeRailId = clean,
                startupForceContinueWatching = false
            )
        }
        viewModelScope.launch {
            prefs.setLastViewedHomeRailId(clean)
        }
    }

    fun setDefaultStartupWatchlist(railId: String?) {
        val clean = railId?.trim().orEmpty()
        val normalized = if (clean.isEmpty() || clean == "continue_watching" || !HomeRailConfigItem.isHomeEligibleRailId(clean)) {
            ""
        } else {
            clean
        }
        _uiState.update { it.copy(defaultStartupWatchlistId = normalized) }
        viewModelScope.launch {
            prefs.setDefaultStartupWatchlistId(normalized)
        }
        val label = if (normalized.isEmpty()) {
            "Continue Watching"
        } else {
            _uiState.value.homeRailConfigs.firstOrNull { it.railId == normalized }?.name ?: "Selected Watchlist"
        }
        showMessage("Default startup watchlist set to $label")
    }

    fun onAppResumedFromExternalPlayer() {
        WatchSessionTracker.finalizeIfReturnedToApp(appContext.packageName)
        val activeCard = _uiState.value.activeCard ?: return
        viewModelScope.launch {
            val mediaKey = activeCard.toProgressMediaKey()
            if (!activeCard.isShow) {
                val movieRow = runCatching { db.watchProgressDao().getMovieProgress(mediaKey) }.getOrNull()
                if (movieRow != null) {
                    _uiState.update { state ->
                        if (state.activeCard?.key == activeCard.key) {
                            state.copy(
                                isMovieWatchedOnTrakt = state.isMovieWatchedOnTrakt || movieRow.isWatched,
                                movieProgressMap = state.movieProgressMap + (mediaKey to movieRow.progress.coerceIn(0f, 1f))
                            )
                        } else state
                    }
                }
                return@launch
            }
            val localWatched = EmberWatchedStore.loadLocal(appContext, activeCard.key).keys
            val roomWatched = runCatching {
                db.watchProgressDao()
                    .getShowEpisodes(mediaKey)
                    .filter { it.isWatched }
                    .map { it.seasonNumber to it.episodeNumber }
                    .toSet()
            }.getOrDefault(emptySet())
            val lastCompleted = WatchSessionTracker.getLastCompletedEpisode(activeCard.key)
            val refreshed = localWatched + roomWatched + listOfNotNull(lastCompleted)
            if (refreshed.isNotEmpty()) {
                _uiState.update { state ->
                    if (state.activeCard?.key == activeCard.key) {
                        state.copy(watchedEpisodes = state.watchedEpisodes + refreshed)
                    } else state
                }
            }
        }
    }

    /**
     * Manual Resume override for any Continue Watching movie or show (launches preferred VOD player
     * directly so users can always recover from partial or missed playback detections).
     */
    fun resumeContinueWatchingCard(card: EmberCard) {
        val state = _uiState.value
        val preferUltra = state.isVodUltraInstalled && !state.isHeatVodInstalled
        if (preferUltra) {
            quickLaunchOnVodUltra(card)
        } else {
            quickLaunchOnHeatVod(card)
        }
    }

    private fun isCardUnreleased(
        card: EmberCard,
        header: com.example.data.repository.ImdbHeaderBarUiModel? = null,
        summary: com.example.data.repository.WatchProgressSummary? = null
    ): Boolean {
        val candidateDate = card.releaseDate?.takeIf { it.isNotBlank() }
            ?: header?.releaseDateFormatted?.takeIf { it.isNotBlank() }
            ?: summary?.originalAirDate?.takeIf { it.isNotBlank() }
        return WatchProgressRepository.isFutureReleaseDate(
            rawDate = candidateDate,
            fallbackYear = card.year
        )
    }

    fun toggleCardWatchedFromQuickMenu(card: EmberCard) {
        if (!card.isShow) {
            toggleMovieWatchedOnTrakt(card)
            return
        }
        viewModelScope.launch {
            val mediaKey = card.toProgressMediaKey()
            val alreadyWatched = mediaKey in _uiState.value.watchedMediaKeys() || card.key in _uiState.value.watchedMediaKeys()
            if (alreadyWatched) {
                runCatching {
                    val eps = db.watchProgressDao().getShowEpisodes(mediaKey)
                    eps.filter { it.isWatched }.forEach { ep ->
                        watchProgressRepo.toggleEpisodeWatched(
                            showMediaKey = mediaKey,
                            seasonNumber = ep.seasonNumber,
                            episodeNumber = ep.episodeNumber,
                            watched = false,
                            showTmdbId = card.tmdbId,
                            traktId = 0,
                            emberCardKey = card.key
                        )
                    }
                    if (_uiState.value.isTraktActive && card.tmdbId > 0) {
                        val traktId = traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = card.tmdbId)
                        if (traktId > 0) traktHub.removeFromHistory(isTvShow = true, traktId = traktId, tmdbId = card.tmdbId)
                    }
                }
                _uiState.update { cur ->
                    cur.copy(showWatchedMap = cur.showWatchedMap + (mediaKey to false))
                }
                showMessage("Marked \"${card.title}\" unwatched")
            } else {
                val eps = runCatching { db.watchProgressDao().getShowEpisodes(mediaKey) }.getOrDefault(emptyList())
                val todayIso = WatchProgressRepository.currentIsoDate()
                // Only block explicitly future-dated titles/episodes; never lock TV shows solely because airDate is null/omitted
                val releasedEps = eps.filter { !WatchProgressRepository.isFutureReleaseDate(it.airDate) }
                if (isCardUnreleased(card) || (eps.isNotEmpty() && releasedEps.isEmpty())) {
                    showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
                    return@launch
                }
                runCatching {
                    if (releasedEps.isNotEmpty()) {
                        releasedEps.forEach { ep ->
                            watchProgressRepo.toggleEpisodeWatched(
                                showMediaKey = mediaKey,
                                seasonNumber = ep.seasonNumber,
                                episodeNumber = ep.episodeNumber,
                                watched = true,
                                showTmdbId = card.tmdbId,
                                traktId = 0,
                                emberCardKey = card.key
                            )
                        }
                    } else {
                        watchProgressRepo.toggleEpisodeWatched(
                            showMediaKey = mediaKey,
                            seasonNumber = 1,
                            episodeNumber = 1,
                            watched = true,
                            showTmdbId = card.tmdbId,
                            airDate = todayIso,
                            traktId = 0,
                            emberCardKey = card.key
                        )
                    }
                    if (_uiState.value.isTraktActive && card.tmdbId > 0) {
                        val traktId = traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = card.tmdbId)
                        if (traktId > 0) traktHub.markAsWatched(isTvShow = true, traktId = traktId, tmdbId = card.tmdbId)
                    }
                }
                _uiState.update { cur ->
                    cur.copy(showWatchedMap = cur.showWatchedMap + (mediaKey to true))
                }
                showMessage("Marked \"${card.title}\" watched")
            }
        }
    }

    fun toggleCardWatchlistFromQuickMenu(card: EmberCard) {
        quickToggleWatchlist(card)
    }

    fun quickLaunchOnHeatVod(card: EmberCard) {
        quickLaunchResolved(card = card, targetApp = EmberWatchApp.HeatVod)
    }

    fun quickLaunchOnVodUltra(card: EmberCard) {
        quickLaunchResolved(card = card, targetApp = EmberWatchApp.VodUltra)
    }

    /**
     * Resolves title detail, available seasons/episodes, and watched history (Room + local + Trakt)
     * when launching a Movie or TV Show directly from Home, Discover, or Watchlists so selecting
     * any card opens the movie or the exact next unwatched available episode on Heat or Ultra
     * with zero extra user input.
     */
    private fun quickLaunchResolved(card: EmberCard, targetApp: EmberWatchApp) {
        val currentState = _uiState.value
        val activeMatches = currentState.activeDetail != null &&
            (currentState.activeCard?.key == card.key ||
                (card.tmdbId > 0 && currentState.activeCard?.tmdbId == card.tmdbId))
        if (activeMatches && (!card.isShow || currentState.activeSeasons.isNotEmpty())) {
            if (targetApp == EmberWatchApp.HeatVod) {
                launchOnHeatVodInternal(
                    card = card,
                    season = null,
                    episode = null,
                    detail = currentState.activeDetail,
                    seasons = currentState.activeSeasons,
                    watchedEpisodes = currentState.watchedEpisodes
                )
            } else {
                requestLaunchOnVodUltraInternal(
                    card = card,
                    season = null,
                    episode = null,
                    detail = currentState.activeDetail,
                    seasons = currentState.activeSeasons,
                    watchedEpisodes = currentState.watchedEpisodes
                )
            }
            return
        }

        val appLabel = if (targetApp == EmberWatchApp.HeatVod) "Heat" else "Ultra"
        showMessage("Preparing ${card.title} for $appLabel…")
        viewModelScope.launch {
            val mediaKey = card.toProgressMediaKey()
            val detailDeferred = async { runCatching { api.detail(card) }.getOrNull() }
            val seasonsDeferred = async {
                if (card.isShow) runCatching { api.episodes(card) }.getOrDefault(emptyList()) else emptyList()
            }
            val roomWatchedDeferred = async {
                if (card.isShow) {
                    runCatching {
                        db.watchProgressDao().getShowEpisodes(mediaKey)
                            .filter { it.isWatched }
                            .map { it.seasonNumber to it.episodeNumber }
                            .toSet()
                    }.getOrDefault(emptySet())
                } else emptySet()
            }
            val traktWatchedDeferred = async {
                if (_uiState.value.isTraktActive && card.isShow && card.tmdbId > 0) {
                    runCatching { traktHub.fetchWatchedShowEpisodes(0, card.tmdbId) }.getOrDefault(emptySet())
                } else emptySet()
            }
            val emberWatchedDeferred = async {
                if (session.token != null && card.isShow) {
                    runCatching { api.watched(card).map { it.season to it.episode }.toSet() }.getOrDefault(emptySet())
                } else emptySet()
            }

            val detail = detailDeferred.await()
            val seasons = seasonsDeferred.await().sortedBy { it.number }
            val localWatched = if (card.isShow) EmberWatchedStore.loadLocal(appContext, card.key).keys else emptySet()
            val watchedSet = localWatched + roomWatchedDeferred.await() + traktWatchedDeferred.await() + emberWatchedDeferred.await()

            // Fallback hint from Continue Watching only when episodes API returned no rows
            val cwItem = _uiState.value.continueWatchingItems.firstOrNull {
                it.card.key == card.key || it.card.toProgressMediaKey() == mediaKey
            }
            val fallbackSeason = if (seasons.isEmpty()) {
                cwItem?.seasonNumber?.let { EmberSeason(number = it, episodes = emptyList()) }
            } else null
            val fallbackEpisode = if (seasons.isEmpty() && cwItem?.seasonNumber != null && cwItem.episodeNumber != null) {
                EmberEpisode(
                    episode = cwItem.episodeNumber,
                    title = cwItem.episodeTitle.ifBlank { "Episode ${cwItem.episodeNumber}" },
                    minutes = cwItem.episodeRuntimeMinutes.takeIf { it > 0 }
                )
            } else null

            if (targetApp == EmberWatchApp.HeatVod) {
                launchOnHeatVodInternal(
                    card = card,
                    season = fallbackSeason,
                    episode = fallbackEpisode,
                    detail = detail,
                    seasons = seasons,
                    watchedEpisodes = watchedSet
                )
            } else {
                requestLaunchOnVodUltraInternal(
                    card = card,
                    season = fallbackSeason,
                    episode = fallbackEpisode,
                    detail = detail,
                    seasons = seasons,
                    watchedEpisodes = watchedSet
                )
            }
        }
    }

    fun playTrailer(youtubeId: String) {
        val url = Uri.parse("https://www.youtube.com/watch?v=$youtubeId")
        val base = Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        for (pkg in listOf("com.google.android.youtube.tv", "com.google.android.youtube", null)) {
            try {
                appContext.startActivity(Intent(base).apply { if (pkg != null) setPackage(pkg) })
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
        showMessage("No YouTube app is installed to play trailers.")
    }

    /**
     * Tracks playback without marking anything watched at 0%:
     * 1. Sends Trakt `scrobble/start` (progress = 5.0%, "watching now" only) if connected & auto-scrobble is ON.
     * 2. Starts [WatchSessionTracker] for live foreground tracking in Heat VOD / VOD Ultra with 15s Room persistence,
     *    Trakt `POST /scrobble/pause` on exit (5%..<threshold), and `POST /scrobble/stop` at >=threshold.
     * 3. Schedules [WatchCompletionWorker] fallback timer for threshold completion.
     */
    private fun schedulePlaybackTracking(
        card: EmberCard,
        season: Int?,
        episode: Int?,
        episodeMinutes: Int?,
        targetPackage: String = HeatVodLauncher.HEAT_VOD,
        episodeTitle: String = "",
        episodeOverview: String = "",
        episodeAirDate: String? = null,
        episodeStillUrl: String? = null
    ) {
        val isPlayableUnit = !card.isShow || (season != null && episode != null)
        if (!isPlayableUnit) return

        val traktId = _uiState.value.activeTraktId
        val shouldScrobble = _uiState.value.isTraktActive && _uiState.value.autoScrobbleTrakt
        val watchedThreshold = _uiState.value.watchedThreshold

        viewModelScope.launch {
            val runtimeMinutes = resolveRuntimeMinutes(
                card = card,
                traktId = traktId,
                season = season,
                episode = episode,
                episodeMinutes = episodeMinutes
            )
            if (shouldScrobble) {
                runCatching {
                    traktHub.sendScrobble(
                        action = "start",
                        isTvShow = card.isShow,
                        traktId = traktId,
                        tmdbId = card.tmdbId,
                        season = season,
                        episode = episode,
                        progress = 5.0
                    )
                }
            }
            WatchSessionTracker.startSession(
                context = appContext,
                progressRepo = watchProgressRepo,
                traktHub = traktHub,
                mediaKey = card.toProgressMediaKey(),
                cardKey = card.key,
                title = card.title,
                isShow = card.isShow,
                tmdbId = card.tmdbId,
                traktId = traktId,
                imdbId = card.imdbId.orEmpty(),
                seasonNumber = season,
                episodeNumber = episode,
                episodeTitle = episodeTitle,
                episodeOverview = episodeOverview,
                episodeAirDate = episodeAirDate,
                episodeStillUrl = episodeStillUrl,
                runtimeMinutes = runtimeMinutes,
                targetPackage = targetPackage,
                watchedThreshold = watchedThreshold,
                shouldScrobbleTrakt = shouldScrobble
            )
            WatchCompletionWorker.scheduleAt90PercentForEmber(
                context = appContext,
                card = card,
                runtimeMinutes = runtimeMinutes,
                traktId = traktId,
                season = season,
                episode = episode,
                thresholdFraction = watchedThreshold.toDouble()
            )
        }
    }

    private suspend fun resolveRuntimeMinutes(
        card: EmberCard,
        traktId: Int,
        season: Int?,
        episode: Int?,
        episodeMinutes: Int?
    ): Int {
        episodeMinutes?.takeIf { it > 0 }?.let { return it }
        if (!card.isShow) {
            card.runtime?.takeIf { it > 0 }?.let { return it }
        }
        if (_uiState.value.isTraktActive && traktAuth.isClientConfigured()) {
            val vod = VodTitle(
                mediaKey = if (card.isShow) "tv_${card.tmdbId}" else "movie_${card.tmdbId}",
                title = card.title,
                mediaType = if (card.isShow) MediaType.SHOW else MediaType.MOVIE,
                releaseYear = card.year ?: 0,
                tmdbId = card.tmdbId,
                traktId = traktId.coerceAtLeast(0)
            )
            val traktRuntime = runCatching {
                traktHub.fetchRuntimeMinutes(
                    item = vod,
                    season = season,
                    episode = episode
                )
            }.getOrNull()
            if (traktRuntime != null && traktRuntime > 0) return traktRuntime
        }
        return card.runtime?.takeIf { it > 0 } ?: if (card.isShow) 45 else 110
    }

    // ---- Trakt.tv Integration (Customization #1) ----

    fun selectTraktTab(tabKey: String) {
        _uiState.update { it.copy(selectedTraktTab = tabKey) }
    }

    fun startTraktPairing() {
        traktPollJob?.cancel()
        _uiState.update {
            it.copy(
                isTraktPairingLoading = true,
                traktPairingError = null,
                traktDeviceCode = null
            )
        }
        traktPollJob = viewModelScope.launch {
            if (!traktAuth.isClientConfigured()) {
                val msg = traktAuth.verifyOAuthConfig().missingSummary()
                    ?: "TRAKT_CLIENT_ID is missing. Add it in the AI Studio Secrets panel and click Apply changes."
                _uiState.update {
                    it.copy(
                        isTraktPairingLoading = false,
                        traktPairingError = msg
                    )
                }
                showMessage(msg)
                return@launch
            }
            when (val codeResult = traktAuth.requestDeviceCodeResult()) {
                is TraktDeviceCodeResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isTraktPairingLoading = false,
                            traktPairingError = codeResult.message
                        )
                    }
                    return@launch
                }
                is TraktDeviceCodeResult.Success -> {
                    val code = codeResult.code
                    _uiState.update { it.copy(isTraktPairingLoading = false, traktDeviceCode = code) }
                    when (val result = traktAuth.pollForAccessToken(code)) {
                        is TraktPollResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    traktDeviceCode = null,
                                    traktPairingError = null,
                                    traktUsername = result.verifiedUsername ?: it.traktUsername
                                )
                            }
                            val suffix = result.verifiedUsername?.let { " as @$it" }.orEmpty()
                            showMessage("Connected to Trakt.tv$suffix!")
                            refreshTraktAll()
                        }
                        is TraktPollResult.Error -> {
                            _uiState.update { it.copy(traktPairingError = result.message) }
                        }
                    }
                }
            }
        }
    }

    fun cancelTraktPairing() {
        traktPollJob?.cancel()
        _uiState.update {
            it.copy(
                traktDeviceCode = null,
                traktPairingError = null,
                isTraktPairingLoading = false
            )
        }
    }

    fun setTraktSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setTraktSyncEnabled(enabled)
            _uiState.update { it.copy(traktSyncEnabled = enabled) }
            if (_uiState.value.isTraktActive) {
                refreshTraktAll(force = true)
                showMessage("Optional Trakt sync enabled")
            } else if (!enabled) {
                traktPollJob?.cancel()
                showMessage("Trakt sync turned off — using Room + Cloud Firestore")
            } else {
                showMessage("Optional Trakt sync enabled — connect Trakt.tv when ready")
            }
        }
    }

    /**
     * Switches ONLY the Trakt account without ever signing out of Google / Firebase Cloud Sync.
     */
    fun switchTraktAccount() {
        traktPollJob?.cancel()
        viewModelScope.launch {
            traktAuth.disconnect()
            prefs.setTraktSyncEnabled(true)
            startTraktPairing()
        }
    }

    fun disconnectTrakt() {
        traktPollJob?.cancel()
        viewModelScope.launch {
            // Strictly clears Trakt tokens/bridge metadata only — never touches Google/Firebase auth or linked emails.
            traktAuth.disconnect()
            _uiState.update {
                it.copy(
                    isTraktConnected = false,
                    traktUsername = null,
                    traktDisplayName = null,
                    linkedTraktAccount = "",
                    traktIsVip = false
                )
            }
            showMessage("Disconnected from Trakt.tv (Google Cloud Sync unaffected)")
        }
    }

    fun setAutoScrobbleTrakt(enabled: Boolean) {
        session.autoScrobbleTrakt = enabled
        _uiState.update { it.copy(autoScrobbleTrakt = enabled) }
    }

    fun setAutoPlayOnLaunch(enabled: Boolean) {
        session.autoPlayOnLaunch = enabled
        _uiState.update { it.copy(autoPlayOnLaunch = enabled) }
    }

    fun setLiveTvEnabled(enabled: Boolean) {
        session.liveTvEnabled = enabled
        if (!enabled) {
            liveJob?.cancel()
        }
        _uiState.update { state ->
            state.copy(
                isLiveTvEnabled = enabled,
                currentScreen = if (!enabled && state.currentScreen == EmberScreen.Live) {
                    EmberScreen.Home
                } else {
                    state.currentScreen
                }
            )
        }
    }

    fun refreshTraktAll(force: Boolean = false) {
        if (!_uiState.value.isTraktActive) return
        val cacheKey = "trakt_all"
        if (traktRefreshJob?.isActive == true || autoRefreshThrottle.isInFlight(cacheKey)) return
        val ttlMs = autoRefreshThrottle.ttlForSurface(cacheKey)
        if (!force && !autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = ttlMs)) return
        traktRefreshJob = viewModelScope.launch {
            val traktActive = runCatching { prefs.isTraktActive() }.getOrDefault(_uiState.value.isTraktActive)
            if (!traktActive) return@launch
            if (!autoRefreshThrottle.tryBegin(cacheKey, ttlMs = ttlMs, force = force)) return@launch
            var succeeded = false
            try {
                val activeMonday = activeCalendarWeekMondayIso()
                val existingCalendar = calendarWeekCache[activeMonday].orEmpty()
                    .ifEmpty { _uiState.value.traktCalendar }
                _uiState.update {
                    it.copy(
                        isTraktSyncing = true,
                        // Never block or flash loading UI when cached calendar entries are already rendered
                        isCalendarLoading = existingCalendar.isEmpty(),
                        calendarWeekStartIso = activeMonday
                    )
                }
                val profileDef = async { traktHub.fetchUserProfile() }
                val upNextDef = async { traktHub.fetchUpNextEpisodes(limit = 16) }
                val playbackDef = async { traktHub.fetchPlaybackProgress() }
                val calendarDef = async {
                    traktHub.fetchCalendarWeek(weekStartIso = activeMonday, includeMovies = true)
                }
                val watchlistDef = async { traktHub.fetchWatchlistMedia() }
                val listsDef = async { traktHub.fetchCustomListsWithItems() }
                val watchedMoviesDef = async { traktHub.fetchWatchedMovieTmdbIds() }
                val watchedShowsDef = async { traktHub.fetchFullyWatchedShowTmdbIds() }

                val profile = profileDef.await()
                val upNextRaw = upNextDef.await()
                val playbackRaw = playbackDef.await()
                val calendarRaw = calendarDef.await()
                val watchlistRaw = watchlistDef.await()
                val customListsRaw = listsDef.await()
                val fetchedWatchedMovies = watchedMoviesDef.await()
                if (fetchedWatchedMovies.isNotEmpty()) {
                    watchedMovieTmdbIds = watchedMovieTmdbIds + fetchedWatchedMovies
                }
                val watchedShowTmdbIds = watchedShowsDef.await()
                if (playbackRaw.isNotEmpty()) traktPlaybackFlow.value = playbackRaw
                val traktMovieKeys = watchedMovieTmdbIds.flatMap { id ->
                    listOf("movie_$id", "movie/$id")
                }.toSet()
                val traktShowKeys = watchedShowTmdbIds.flatMap { id ->
                    listOf("tv_$id", "show/$id")
                }.toSet()
                if (watchlistRaw.isNotEmpty()) {
                    watchlistTmdbKeys = watchlistRaw.mapNotNull { item ->
                        if (item.tmdbId > 0) "${if (item.isShow) "show" else "movie"}_${item.tmdbId}" else null
                    }.toSet()
                }

                // Hydrate calendar entries additively & bounded to visible items first — NEVER wipe existing cache
                val hydratedCalendar = if (calendarRaw.isNotEmpty()) {
                    val traktHydrated = hydrateCalendarEntries(
                        raw = calendarRaw.take(CALENDAR_VISIBLE_HYDRATION_LIMIT)
                    )
                    val mergedById = LinkedHashMap<String, CalendarEntry>()
                    traktHydrated.forEach { mergedById[it.id] = it }
                    calendarRaw.drop(CALENDAR_VISIBLE_HYDRATION_LIMIT).forEach { mergedById.putIfAbsent(it.id, it) }
                    existingCalendar.forEach { entry -> mergedById.putIfAbsent(entry.id, entry) }
                    mergedById.values.sortedWith(
                        compareBy<CalendarEntry> { it.airDate }
                            .thenBy { it.firstAiredIso.ifBlank { "9999" } }
                            .thenBy { it.title.lowercase(Locale.US) }
                    )
                } else {
                    existingCalendar
                }
                if (hydratedCalendar.isNotEmpty()) {
                    calendarWeekCache[activeMonday] = hydratedCalendar
                }

                // Resolve visible Up Next items with bounded concurrency (Semaphore)
                val resolvedUpNext = coroutineScope {
                    upNextRaw.take(TRAKT_VISIBLE_HYDRATION_LIMIT).map { item ->
                        async {
                            traktHydrationSemaphore.withPermit {
                                val detail = api.resolveTraktTitle(item.title, isShow = true, tmdbId = item.tmdbId, year = null)
                                val vseePoster = detail?.card?.posterAt(342)
                                val poster = if (!vseePoster.isNullOrBlank()) {
                                    if (item.tmdbId > 0) {
                                        metadataRepo.cachePoster(item.tmdbId, "show", item.imdbId, vseePoster)
                                    }
                                    vseePoster
                                } else {
                                    metadataRepo.resolveAndCachePoster(
                                        tmdbId = item.tmdbId,
                                        isShow = true,
                                        imdbId = item.imdbId,
                                        title = item.title
                                    )?.posterUrl ?: api.fetchTmdbPoster(true, item.tmdbId)?.also { url ->
                                        if (item.tmdbId > 0) metadataRepo.cachePoster(item.tmdbId, "show", item.imdbId, url)
                                    }
                                }
                                val cardWithPoster = detail?.card?.let { c ->
                                    if (c.posterAt(342) == null && !poster.isNullOrBlank()) c.copy(poster = poster) else c
                                }
                                TraktUpNextCard(
                                    upNext = item,
                                    emberCard = cardWithPoster,
                                    posterUrl = poster,
                                    hasHeatVod = EmberAvailability.hasHeatVod(detail),
                                    hasVodUltra = EmberAvailability.hasVodUltra(detail)
                                )
                            }
                        }
                    }.awaitAll()
                }

                // Resolve Trakt Watchlist & Custom Lists (bounded visible-first resolution)
                val resolvedWatchlist = if (watchlistRaw.isNotEmpty()) {
                    resolveTraktMediaList(watchlistRaw.take(36))
                } else emptyList()

                val resolvedLists = if (customListsRaw.isNotEmpty()) {
                    customListsRaw.map { list ->
                        TraktResolvedList(
                            id = list.id,
                            name = list.name,
                            items = resolveTraktMediaList(list.items.take(24))
                        )
                    }
                } else emptyList()

                // Non-destructive reconciliation: never wipe cached/local lists or watched keys on empty/failed pulls
                val nextUpNext = if (resolvedUpNext.isNotEmpty()) resolvedUpNext else traktUpNextFlow.value
                val prevListsPair = traktListsFlow.value
                val nextWatchlist = if (resolvedWatchlist.isNotEmpty()) resolvedWatchlist else prevListsPair.first
                val nextCustomLists = if (resolvedLists.isNotEmpty()) resolvedLists else prevListsPair.second

                traktUpNextFlow.value = nextUpNext
                traktListsFlow.value = nextWatchlist to nextCustomLists
                _uiState.update { state ->
                    val active = state.activeCard
                    val mergedMovieKeys = if (traktMovieKeys.isNotEmpty()) {
                        state.traktWatchedMovieKeys + traktMovieKeys
                    } else state.traktWatchedMovieKeys
                    val mergedShowKeys = if (traktShowKeys.isNotEmpty()) {
                        state.traktWatchedShowKeys + traktShowKeys
                    } else state.traktWatchedShowKeys
                    state.copy(
                        isTraktSyncing = false,
                        isCalendarLoading = false,
                        calendarWeekStartIso = activeMonday,
                        traktUsername = profile?.username?.takeIf { it.isNotBlank() } ?: state.traktUsername,
                        traktDisplayName = profile?.name?.takeIf { it.isNotBlank() } ?: state.traktDisplayName,
                        traktIsVip = profile?.isVip ?: state.traktIsVip,
                        traktUpNext = if (nextUpNext.isNotEmpty()) nextUpNext else state.traktUpNext,
                        traktCalendar = hydratedCalendar,
                        traktWatchlist = if (nextWatchlist.isNotEmpty()) nextWatchlist else state.traktWatchlist,
                        traktCustomLists = if (nextCustomLists.isNotEmpty()) nextCustomLists else state.traktCustomLists,
                        traktWatchedMovieKeys = mergedMovieKeys,
                        traktWatchedShowKeys = mergedShowKeys,
                        isMovieWatchedOnTrakt = active != null && !active.isShow && (active.tmdbId in watchedMovieTmdbIds || state.movieWatchedMap[active.toProgressMediaKey()] == true),
                        isOnTraktWatchlist = active != null && "${active.kind}_${active.tmdbId}" in watchlistTmdbKeys
                    )
                }
                // Single-flight mirror of Trakt watchlist + personal/VIP lists into Room & Cloud Firestore
                val activeProfileId = _uiState.value.activeProfileId
                val activeOwnerEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                    _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                )
                runCatching {
                    traktListSyncRepo.pullTraktListsIntoLocalAndCloud(
                        force = force,
                        profileId = activeProfileId,
                        ownerEmail = activeOwnerEmail
                    )
                }.onFailure { e ->
                    DebugLogBuffer.add("TRAKT_SYNC", "pull_failed profileId=$activeProfileId err=${e.message}")
                }
                succeeded = profile != null || upNextRaw.isNotEmpty() || calendarRaw.isNotEmpty() ||
                    watchlistRaw.isNotEmpty() || customListsRaw.isNotEmpty()
            } finally {
                autoRefreshThrottle.markCompleted(cacheKey, success = succeeded)
                _uiState.update { it.copy(isTraktSyncing = false, isCalendarLoading = false) }
            }
        }
    }

    private fun currentWeekMondayIso(): String =
        java.time.LocalDate.now()
            .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            .toString()

    private fun activeCalendarWeekMondayIso(): String {
        val current = _uiState.value.calendarWeekStartIso.trim()
        return if (current.isNotBlank()) current else currentWeekMondayIso()
    }

    fun previousCalendarWeek() {
        val monday = runCatching { java.time.LocalDate.parse(activeCalendarWeekMondayIso()) }
            .getOrElse {
                java.time.LocalDate.now()
                    .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            }
        loadCalendarWeek(monday.minusWeeks(1).toString())
    }

    fun nextCalendarWeek() {
        val monday = runCatching { java.time.LocalDate.parse(activeCalendarWeekMondayIso()) }
            .getOrElse {
                java.time.LocalDate.now()
                    .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            }
        loadCalendarWeek(monday.plusWeeks(1).toString())
    }

    fun jumpCalendarToToday() {
        loadCalendarWeek(currentWeekMondayIso())
    }

    fun refreshCalendarWeek() {
        loadCalendarWeek(activeCalendarWeekMondayIso(), forceRefresh = true)
    }

    fun setCalendarViewMode(mode: String) {
        val normalized = if (mode == "agenda") "agenda" else "grid"
        _uiState.update { it.copy(calendarViewMode = normalized) }
    }

    fun setCalendarMediaType(mediaType: String) {
        setGlobalMediaType(normalizeMediaType(mediaType, fallback = MediaType.SHOW))
    }

    fun setCalendarShowWatched(showWatched: Boolean) {
        val mode = if (showWatched) WatchedFilterMode.SHOW_WATCHED else WatchedFilterMode.HIDE_WATCHED
        _uiState.update { it.copy(calendarShowWatched = showWatched, calendarWatchedFilter = mode) }
    }

    fun setCalendarWatchedFilter(mode: WatchedFilterMode) {
        _uiState.update {
            it.copy(
                calendarWatchedFilter = mode,
                calendarShowWatched = mode != WatchedFilterMode.HIDE_WATCHED
            )
        }
    }

    fun cycleCalendarWatchedFilter() {
        val next = when (_uiState.value.calendarWatchedFilter) {
            WatchedFilterMode.DIM_WATCHED -> WatchedFilterMode.HIDE_WATCHED
            WatchedFilterMode.HIDE_WATCHED -> WatchedFilterMode.SHOW_WATCHED
            WatchedFilterMode.SHOW_WATCHED,
            WatchedFilterMode.SHOW_ONLY_WATCHED -> WatchedFilterMode.DIM_WATCHED
        }
        setCalendarWatchedFilter(next)
    }

    fun addFavoriteStreamingService(service: String) {
        val canonical = StreamingServiceCatalog.canonicalize(service)
        if (canonical.isBlank() || !StreamingServiceCatalog.isEnglishPrimaryService(canonical)) return
        viewModelScope.launch {
            prefs.addFavoriteStreamingService(canonical)
        }
    }

    fun removeFavoriteStreamingService(service: String) {
        val canonical = StreamingServiceCatalog.canonicalize(service)
        if (canonical.isBlank()) return
        viewModelScope.launch {
            prefs.removeFavoriteStreamingService(canonical)
        }
    }

    fun toggleCalendarWatchlistFilter() {
        _uiState.update { state ->
            state.copy(calendarWatchlistFilterEnabled = !state.calendarWatchlistFilterEnabled)
        }
    }

    fun applyCalendarWatchlistFilterSelection(selectedIds: Set<String>) {
        _uiState.update { state ->
            if (selectedIds.isEmpty()) {
                state.copy(
                    calendarWatchlistFilterEnabled = false,
                    calendarSelectedWatchlistIds = null
                )
            } else {
                state.copy(
                    calendarWatchlistFilterEnabled = true,
                    calendarSelectedWatchlistIds = selectedIds
                )
            }
        }
    }

    fun setCalendarPremieresFinalesOnly(only: Boolean) {
        _uiState.update { it.copy(calendarPremieresFinalesOnly = only) }
    }

    /**
     * Cached on-demand TMDB Main Cast & episode synopsis hydration for Calendar focused preview.
     * Debounced slightly so rapid D-pad navigation does not trigger unnecessary API requests.
     */
    fun hydrateCalendarEntryPreview(entry: CalendarEntry) {
        val isShow = entry.mediaType == MediaType.SHOW
        val tmdbId = entry.tmdbId
        if (tmdbId <= 0) return
        val mediaKey = if (isShow) "tv_$tmdbId" else "movie_$tmdbId"
        val epKey = if (isShow && entry.seasonNumber != null && entry.episodeNumber != null) {
            "tv_${tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}"
        } else null

        val state = _uiState.value
        val needsCast = mediaKey !in state.previewCastCache && mediaKey !in attemptedPreviewCastKeys
        val needsEp = epKey != null && epKey !in state.episodePreviewCache && epKey !in attemptedEpisodePreviewKeys
        if (!needsCast && !needsEp) return

        calendarPreviewHydrationJob?.cancel()
        calendarPreviewHydrationJob = viewModelScope.launch {
            delay(180L)
            if (needsCast) {
                attemptedPreviewCastKeys.add(mediaKey)
                val snap = runCatching {
                    metadataRepo.fetchPreviewCastAndSynopsis(tmdbId = tmdbId, isShow = isShow)
                }.getOrNull()
                if (snap != null) {
                    recordServiceEnrichment(
                        mediaKey = if (isShow) "show/$tmdbId" else "movie/$tmdbId",
                        tmdbId = tmdbId,
                        isShow = isShow,
                        originatingService = snap.originatingService,
                        usStreamingServices = snap.usStreamingServices,
                        publishToState = false
                    )
                    _uiState.update { s ->
                        s.copy(
                            previewCastCache = s.previewCastCache + (mediaKey to snap),
                            serviceEnrichmentByKey = serviceEnrichmentCache.toMap()
                        )
                    }
                }
            }
            if (needsEp && epKey != null && entry.seasonNumber != null && entry.episodeNumber != null) {
                attemptedEpisodePreviewKeys.add(epKey)
                val epSnap = runCatching {
                    metadataRepo.fetchEpisodePreviewSnapshot(
                        showTmdbId = tmdbId,
                        seasonNumber = entry.seasonNumber,
                        episodeNumber = entry.episodeNumber
                    )
                }.getOrNull()
                if (epSnap != null) {
                    _uiState.update { s ->
                        s.copy(episodePreviewCache = s.episodePreviewCache + (epKey to epSnap))
                    }
                }
            }
        }
    }

    /**
     * Cached on-demand TMDB episode synopsis, rating, runtime & cast hydration for Detail-Shows
     * whenever D-pad focus lands on an individual episode row.
     */
    fun hydrateDetailShowEpisodePreview(showTmdbId: Int, seasonNumber: Int, episodeNumber: Int) {
        if (showTmdbId <= 0 || seasonNumber < 0 || episodeNumber <= 0) return
        val epKey = "tv_${showTmdbId}_s${seasonNumber}_e${episodeNumber}"
        if (epKey in _uiState.value.episodePreviewCache || epKey in attemptedEpisodePreviewKeys) return

        detailEpisodeHydrationJob?.cancel()
        detailEpisodeHydrationJob = viewModelScope.launch {
            delay(160L)
            attemptedEpisodePreviewKeys.add(epKey)
            val snap = runCatching {
                metadataRepo.fetchEpisodePreviewSnapshot(
                    showTmdbId = showTmdbId,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber
                )
            }.getOrNull() ?: return@launch
            _uiState.update { s ->
                s.copy(episodePreviewCache = s.episodePreviewCache + (epKey to snap))
            }
        }
    }

    /**
     * Toggles watched status directly from the Calendar preview panel for the focused episode or movie,
     * syncing with Trakt, Room, and Firestore and updating the calendar schedule & counts immediately.
     */
    fun toggleCalendarEntryWatched(entry: CalendarEntry) {
        val isShow = entry.mediaType == MediaType.SHOW
        val kind = if (isShow) "show" else "movie"
        val year = entry.airDate.take(4).toIntOrNull()
        val card = EmberCard(
            key = "$kind/${if (entry.tmdbId > 0) entry.tmdbId else entry.traktId}",
            type = kind,
            title = entry.title,
            year = year,
            poster = entry.posterUrl ?: entry.backdropUrl,
            imdb = entry.imdbRating.takeIf { it > 0.0 } ?: entry.tmdbRating.takeIf { it > 0.0 },
            imdbId = entry.imdbId.takeIf { it.isNotBlank() },
            isCam = entry.isCam
        )
        val currentlyWatched = com.example.ember.ui.CalendarWeekEngine.isEntryWatched(
            entry = entry,
            watchedEpisodeKeys = _uiState.value.watchedEpisodeKeys,
            movieWatchedMap = _uiState.value.movieWatchedMap
        )
        val nextWatched = !currentlyWatched
        if (nextWatched && WatchProgressRepository.isFutureReleaseDate(entry.airDate, fallbackYear = year)) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        val mediaKey = card.toProgressMediaKey()

        viewModelScope.launch {
            if (isShow && entry.seasonNumber != null && entry.episodeNumber != null) {
                val season = entry.seasonNumber
                val episode = entry.episodeNumber
                val resolvedTraktId = when {
                    entry.traktId > 0 -> entry.traktId
                    _uiState.value.isTraktActive && entry.tmdbId > 0 ->
                        runCatching { traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = entry.tmdbId) }
                            .getOrDefault(0)
                    else -> 0
                }
                val traktSyncedDirectly = if (_uiState.value.isTraktActive) {
                    runCatching {
                        if (nextWatched) {
                            traktHub.markAsWatched(true, resolvedTraktId, entry.tmdbId, season, episode)
                        } else {
                            traktHub.removeFromHistory(true, resolvedTraktId, entry.tmdbId, season, episode)
                        }
                    }.getOrDefault(false)
                } else false

                runCatching {
                    watchProgressRepo.toggleEpisodeWatched(
                        showMediaKey = mediaKey,
                        seasonNumber = season,
                        episodeNumber = episode,
                        watched = nextWatched,
                        showTmdbId = entry.tmdbId,
                        showImdbId = entry.imdbId,
                        title = entry.episodeTitle,
                        airDate = entry.airDate.takeIf { it.isNotBlank() },
                        traktId = resolvedTraktId,
                        emberCardKey = card.key,
                        enqueueSync = !traktSyncedDirectly
                    )
                }
                if (nextWatched) {
                    EmberWatchedStore.markLocal(appContext, card.key, season, episode)
                    if (session.token != null) runCatching { api.markWatched(card, season, episode) }
                } else {
                    EmberWatchedStore.unmarkLocal(appContext, card.key, season, episode)
                }
                val epKeys = buildSet {
                    add("${entry.mediaKey}_s${season}_e${episode}")
                    if (entry.tmdbId > 0) {
                        add("tv_${entry.tmdbId}_s${season}_e${episode}")
                        add("show_${entry.tmdbId}_s${season}_e${episode}")
                    }
                }
                _uiState.update { state ->
                    val updatedKeys = if (nextWatched) state.watchedEpisodeKeys + epKeys else state.watchedEpisodeKeys - epKeys
                    val updatedCalendar = state.traktCalendar.map { item ->
                        if (item.id == entry.id) item.copy(isWatched = nextWatched) else item
                    }
                    calendarWeekCache[state.calendarWeekStartIso] = updatedCalendar
                    state.copy(
                        watchedEpisodeKeys = updatedKeys,
                        traktCalendar = updatedCalendar
                    )
                }
                showMessage(if (nextWatched) "Marked ${entry.codeLabel ?: entry.title} watched" else "Marked ${entry.codeLabel ?: entry.title} unwatched")
            } else {
                val resolvedTraktId = when {
                    entry.traktId > 0 -> entry.traktId
                    _uiState.value.isTraktActive && entry.tmdbId > 0 ->
                        runCatching { traktHub.resolveTraktIdFromTmdb(isTvShow = false, tmdbId = entry.tmdbId) }
                            .getOrDefault(0)
                    else -> 0
                }
                val traktSyncedDirectly = if (_uiState.value.isTraktActive) {
                    runCatching {
                        if (nextWatched) {
                            traktHub.markAsWatched(false, resolvedTraktId, entry.tmdbId, null, null)
                        } else {
                            traktHub.removeFromHistory(false, resolvedTraktId, entry.tmdbId, null, null)
                        }
                    }.getOrDefault(false)
                } else false

                runCatching {
                    watchProgressRepo.setMovieWatched(
                        mediaKey = mediaKey,
                        watched = nextWatched,
                        tmdbId = entry.tmdbId,
                        traktId = resolvedTraktId,
                        imdbId = entry.imdbId,
                        title = entry.title,
                        runtimeMinutes = entry.runtimeMinutes,
                        emberCardKey = card.key
                    )
                }
                if (entry.tmdbId > 0) {
                    watchedMovieTmdbIds = if (nextWatched) watchedMovieTmdbIds + entry.tmdbId else watchedMovieTmdbIds - entry.tmdbId
                }
                _uiState.update { state ->
                    val updatedMap = state.movieWatchedMap.toMutableMap().apply {
                        put(mediaKey, nextWatched)
                        put(entry.mediaKey, nextWatched)
                    }
                    val updatedCalendar = state.traktCalendar.map { item ->
                        if (item.id == entry.id) item.copy(isWatched = nextWatched) else item
                    }
                    calendarWeekCache[state.calendarWeekStartIso] = updatedCalendar
                    state.copy(
                        movieWatchedMap = updatedMap,
                        traktCalendar = updatedCalendar
                    )
                }
                showMessage(if (nextWatched) "Marked ${entry.title} watched" else "Marked ${entry.title} unwatched")
            }
        }
    }

    private data class ResolvedCalendarVodLaunch(
        val card: EmberCard,
        val detail: EmberTitleDetail?,
        val seasons: List<EmberSeason>,
        val targetSeason: EmberSeason?,
        val targetEpisode: EmberEpisode?
    )

    /**
     * Resolves a Calendar grid/agenda entry into the exact same [EmberCard], [EmberTitleDetail],
     * [EmberSeason], and [EmberEpisode] payload used by Home, Discover, Lists, and Title Detail
     * VOD/Autopilot launches.
     */
    private suspend fun resolveCalendarEntryForVodLaunch(entry: CalendarEntry): ResolvedCalendarVodLaunch {
        val isShow = entry.mediaType == MediaType.SHOW
        val year = entry.airDate.take(4).toIntOrNull()
        val fallbackId = when {
            entry.tmdbId > 0 -> entry.tmdbId.toString()
            else -> ""
        }
        val fallbackCard = EmberCard(
            key = "${if (isShow) "show" else "movie"}/$fallbackId",
            type = if (isShow) "show" else "movie",
            title = entry.title,
            year = year,
            poster = entry.posterUrl ?: entry.backdropUrl,
            isCam = entry.isCam
        )
        val detail = runCatching {
            api.resolveTraktTitle(entry.title, isShow = isShow, tmdbId = entry.tmdbId, year = year)
        }.getOrNull() ?: if (entry.tmdbId > 0) {
            runCatching { api.detail(fallbackCard) }.getOrNull()
        } else {
            null
        }
        val card = detail?.card ?: fallbackCard
        val seasons = if (isShow && card.contentId.isNotBlank()) {
            runCatching { api.episodes(card) }.getOrDefault(emptyList()).sortedBy { it.number }
        } else {
            emptyList()
        }
        val targetSeasonNum = if (isShow) entry.seasonNumber?.takeIf { it > 0 } else null
        val targetEpisodeNum = if (isShow) entry.episodeNumber?.takeIf { it > 0 } else null
        val matchedSeason = if (targetSeasonNum != null) {
            seasons.firstOrNull { it.number == targetSeasonNum }
                ?: EmberSeason(number = targetSeasonNum, episodes = emptyList())
        } else {
            null
        }
        val matchedEpisode = if (targetSeasonNum != null && targetEpisodeNum != null) {
            matchedSeason?.episodes?.firstOrNull { it.episode == targetEpisodeNum }
                ?: EmberEpisode(
                    episode = targetEpisodeNum,
                    title = entry.episodeTitle.ifBlank { "Episode $targetEpisodeNum" },
                    minutes = entry.runtimeMinutes.takeIf { it > 0 }
                )
        } else {
            null
        }
        return ResolvedCalendarVodLaunch(
            card = card,
            detail = detail,
            seasons = seasons,
            targetSeason = matchedSeason,
            targetEpisode = matchedEpisode
        )
    }

    /**
     * Launches the focused Calendar grid/agenda episode or movie through the unified Heat VOD /
     * Autopilot launch path ([launchOnHeatVodInternal] -> [HeatVodLauncher.openInHeatVod]),
     * matching Home, Discover, Lists, and Title Detail rather than jumping directly to search.
     */
    fun launchCalendarEntryOnHeatVod(entry: CalendarEntry) {
        if (!HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.HEAT_VOD)) {
            showMessage("Heat is not installed on this device.")
            return
        }
        showMessage("Preparing ${entry.title} for Heat…")
        viewModelScope.launch {
            val resolved = resolveCalendarEntryForVodLaunch(entry)
            launchOnHeatVodInternal(
                card = resolved.card,
                season = resolved.targetSeason,
                episode = resolved.targetEpisode,
                detail = resolved.detail,
                seasons = resolved.seasons,
                watchedEpisodes = emptySet(),
                allowUnverifiedDetailFallback = true
            )
        }
    }

    /**
     * Launches the focused Calendar episode/movie directly on Ultra via the unified VOD/Autopilot
     * launch flow ([executeVodUltraLaunch]), matching Home, Discover, Lists, and Title Detail.
     */
    fun launchCalendarEntryOnVodUltra(entry: CalendarEntry) {
        if (!HeatVodLauncher.isInstalled(appContext, HeatVodLauncher.VOD_ULTRA)) {
            showMessage("Ultra is not installed on this device.")
            return
        }
        showMessage("Preparing ${entry.title} for Ultra…")
        viewModelScope.launch {
            val resolved = resolveCalendarEntryForVodLaunch(entry)
            val pending = PendingVodUltraLaunch(
                card = resolved.card,
                season = resolved.targetSeason?.number,
                episode = resolved.targetEpisode?.episode,
                episodeTitle = resolved.targetEpisode?.title?.takeIf { it.isNotBlank() }
                    ?: entry.episodeTitle.takeIf { it.isNotBlank() },
                episodeMinutes = resolved.targetEpisode?.minutes
                    ?: entry.runtimeMinutes.takeIf { it > 0 }
            )
            val autopilotOn = AutopilotController.isServiceEnabled(appContext)
            _uiState.update {
                it.copy(
                    isAutopilotEnabled = autopilotOn,
                    isAutopilotRestricted = !autopilotOn && AutopilotController.isRestrictedSettings(appContext)
                )
            }
            executeVodUltraLaunch(pending, withAutopilot = autopilotOn)
        }
    }

    fun loadCalendarWeek(
        weekStartIso: String,
        forceRefresh: Boolean = false,
        silent: Boolean = false
    ) {
        val normalizedMonday = runCatching {
            java.time.LocalDate.parse(weekStartIso.take(10))
                .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
                .toString()
        }.getOrElse { currentWeekMondayIso() }

        val cacheKey = "calendar_$normalizedMonday"
        val weekTtlMs = autoRefreshThrottle.ttlForSurface(cacheKey)
        val cached = calendarWeekCache[normalizedMonday]
        val hasCached = !cached.isNullOrEmpty()
        val useCacheWithoutFetch = !forceRefresh && hasCached && !autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = weekTtlMs)
        _uiState.update {
            it.copy(
                calendarWeekStartIso = normalizedMonday,
                // Cache-first: never block cached Calendar UI with a loading spinner
                isCalendarLoading = !silent && !hasCached && !useCacheWithoutFetch,
                traktCalendar = cached ?: it.traktCalendar
            )
        }
        if (useCacheWithoutFetch) return
        // Single-flight deduplication: never restart an already active fetch for the exact same week
        if (calendarLoadJob?.isActive == true && activeCalendarLoadMonday == normalizedMonday) {
            return
        }

        calendarLoadJob?.cancel()
        calendarTailHydrationJob?.cancel()
        activeCalendarLoadMonday = normalizedMonday
        calendarLoadJob = viewModelScope.launch {
            if (!autoRefreshThrottle.tryBegin(cacheKey, ttlMs = weekTtlMs, force = forceRefresh || !hasCached)) {
                return@launch
            }
            if (!silent && !hasCached) {
                _uiState.update { it.copy(isCalendarLoading = true, calendarWeekStartIso = normalizedMonday) }
            }
            var succeeded = false
            try {
                val snap = _uiState.value
                val trackedTvIds = buildSet {
                    snap.selectedUnifiedWatchlistCards.filter { it.isShow && it.tmdbId > 0 }.forEach { add(it.tmdbId) }
                    snap.homeWatchlistRails.forEach { rail ->
                        rail.items.filter { it.isShow && it.tmdbId > 0 }.forEach { add(it.tmdbId) }
                    }
                    snap.continueWatchingItems.filter { it.card.isShow && it.card.tmdbId > 0 }.forEach { add(it.card.tmdbId) }
                    snap.vseeLists.forEach { list ->
                        list.items.forEach { key ->
                            if (key.startsWith("show/", true) || key.startsWith("tv_", true) || key.startsWith("show_", true)) {
                                key.substringAfter("/").substringAfter("_").toIntOrNull()?.takeIf { it > 0 }?.let { add(it) }
                            }
                        }
                    }
                    snap.showWatchedMap.keys.forEach { key ->
                        key.removePrefix("tv_").removePrefix("show/").removePrefix("show_").toIntOrNull()?.takeIf { it > 0 }?.let { add(it) }
                    }
                }

                // 1. Primary TMDB-backed Calendar (no Trakt account required)
                val tmdbResult = runCatching {
                    withContext(Dispatchers.IO) {
                        metadataRepo.fetchTmdbCalendarWeek(
                            weekStartIso = normalizedMonday,
                            includeMovies = true,
                            trackedShowTmdbIds = trackedTvIds
                        )
                    }
                }.onFailure { err ->
                    com.example.data.remote.TmdbDebugLogger.logError(
                        "EmberViewModel.loadCalendarWeek[$normalizedMonday] TMDB fetch failed",
                        err
                    )
                }.getOrNull()

                if (tmdbResult != null && tmdbResult.serviceInfoByKey.isNotEmpty()) {
                    var changed = false
                    tmdbResult.serviceInfoByKey.forEach { (k, incoming) ->
                        val prev = serviceEnrichmentCache[k]
                        val merged = if (prev == null) incoming else prev.mergedWith(incoming)
                        if (merged != prev) {
                            serviceEnrichmentCache[k] = merged
                            changed = true
                        }
                    }
                    if (changed) {
                        val svcSnap = serviceEnrichmentCache.toMap()
                        _uiState.update { cur ->
                            if (cur.serviceEnrichmentByKey == svcSnap) cur
                            else cur.copy(serviceEnrichmentByKey = svcSnap)
                        }
                    }
                }

                // 2. Optional Trakt Calendar merge strictly gated behind canonical isTraktActive
                val traktActive = snap.isTraktActive && runCatching { prefs.isTraktActive() }.getOrDefault(false)
                val traktRaw = if (traktActive) {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            traktHub.fetchCalendarWeek(weekStartIso = normalizedMonday, includeMovies = true)
                        }
                    }.getOrNull().orEmpty()
                } else {
                    emptyList()
                }

                val mergedRaw = LinkedHashMap<String, CalendarEntry>()
                // Prefer TMDB-backed entries first, then overlay any additional Trakt entries (deduped by canonical key + S/E + airDate)
                fun canonicalCalendarKey(e: CalendarEntry): String {
                    val base = if (e.tmdbId > 0) "${e.mediaType.name}_${e.tmdbId}" else e.mediaKey
                    return if (e.mediaType == MediaType.SHOW && e.seasonNumber != null && e.episodeNumber != null) {
                        "${base}_s${e.seasonNumber}_e${e.episodeNumber}"
                    } else {
                        "${base}_${e.airDate.take(10)}"
                    }
                }
                tmdbResult?.entries.orEmpty().forEach { entry ->
                    mergedRaw.putIfAbsent(canonicalCalendarKey(entry), entry)
                }
                traktRaw.forEach { entry ->
                    val k = canonicalCalendarKey(entry)
                    val existing = mergedRaw[k]
                    if (existing == null) {
                        mergedRaw[k] = entry
                    } else {
                        mergedRaw[k] = existing.copy(
                            traktId = if (existing.traktId > 0) existing.traktId else entry.traktId,
                            airTimeLabel = existing.airTimeLabel.ifBlank { entry.airTimeLabel },
                            isTracked = existing.isTracked || entry.isTracked,
                            isWatched = existing.isWatched || entry.isWatched
                        )
                    }
                }

                val combinedRaw = mergedRaw.values.filter { entry ->
                    !(entry.isCam ||
                        CamVideoDetector.isCam(title = entry.title) ||
                        CamVideoDetector.isCam(title = entry.episodeTitle) ||
                        CamVideoDetector.isCam(title = entry.overview) ||
                        CamVideoDetector.isCamQuality(entry.network) ||
                        CamVideoDetector.isCamQuality(entry.airTimeLabel))
                }
                val combinedList = if (combinedRaw.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        metadataRepo.filterEnglishAudioCalendarEntries(
                            entries = combinedRaw,
                            caller = "EmberViewModel.loadCalendarWeek[$normalizedMonday]"
                        )
                    }
                } else {
                    combinedRaw
                }
                val effectiveList = when {
                    combinedList.isNotEmpty() -> combinedList
                    !calendarWeekCache[normalizedMonday].isNullOrEmpty() -> calendarWeekCache[normalizedMonday].orEmpty()
                    else -> com.example.data.repository.ResilientCuratedFallbackCatalog.calendarWeekFallback(
                        weekStartIso = normalizedMonday,
                        includeMovies = true,
                        todayIso = WatchProgressRepository.todayIsoDate(),
                        fallbackReason = "viewmodel_calendar_live_and_cache_empty"
                    )
                }
                if (effectiveList.isNotEmpty()) {
                    // Bounded visible-first hydration: hydrate initial visible wave immediately,
                    // publish to UI right away, and lazily enrich any tail entries in the background.
                    val primaryWave = effectiveList.take(CALENDAR_VISIBLE_HYDRATION_LIMIT)
                    val tailWave = effectiveList.drop(CALENDAR_VISIBLE_HYDRATION_LIMIT)
                    val hydratedPrimary = withContext(Dispatchers.IO) { hydrateCalendarEntries(primaryWave) }
                    val immediateList = hydratedPrimary + tailWave
                    if (immediateList.isNotEmpty()) {
                        calendarWeekCache[normalizedMonday] = immediateList
                    }
                    succeeded = combinedList.isNotEmpty()
                    _uiState.update { state ->
                        if (state.calendarWeekStartIso == normalizedMonday) {
                            state.copy(
                                traktCalendar = immediateList,
                                isCalendarLoading = false
                            )
                        } else {
                            state.copy(isCalendarLoading = false)
                        }
                    }
                    if (tailWave.isNotEmpty()) {
                        calendarTailHydrationJob = viewModelScope.launch(Dispatchers.IO) {
                            val hydratedTail = hydrateCalendarEntries(tailWave)
                            val fullHydrated = hydratedPrimary + hydratedTail
                            calendarWeekCache[normalizedMonday] = fullHydrated
                            _uiState.update { state ->
                                if (state.calendarWeekStartIso == normalizedMonday) {
                                    state.copy(traktCalendar = fullHydrated)
                                } else state
                            }
                        }
                    }
                    if (hasActiveStreamingServiceFilter()) {
                        hydrateMissingStreamingServicesForActiveLists(extraCalendarEntries = immediateList)
                    }
                } else {
                    _uiState.update { it.copy(isCalendarLoading = false) }
                }
            } finally {
                autoRefreshThrottle.markCompleted(cacheKey, success = succeeded)
            }
        }
    }

    private suspend fun hydrateCalendarEntries(raw: List<CalendarEntry>): List<CalendarEntry> = coroutineScope {
        val state = _uiState.value
        val watchedEps = state.watchedEpisodeKeys
        val watchedMoviesMap = state.movieWatchedMap
        val allWatchlistKeys = state.allWatchlistMediaKeys()
        val roomAvailability = roomAvailabilityByCompositeKeyFlow.value
        val vseeCatalogIndex = vseeCatalogCardsFlow.value
            .takeIf { it.isNotEmpty() }
            ?.let { VSeeBoxCatalogCrossReferencer.buildIndex(it) }
        raw.map { entry ->
            async {
                calendarHydrationSemaphore.withPermit {
                    val isShow = entry.mediaType == MediaType.SHOW
                    val year = entry.airDate.take(4).toIntOrNull()
                    val detail = runCatching {
                        api.resolveTraktTitle(entry.title, isShow = isShow, tmdbId = entry.tmdbId, year = year)
                    }.getOrNull()
                    val roomAvail = if (entry.tmdbId > 0) roomAvailability[entry.tmdbId to isShow] else null
                    val catalogMatched = if (vseeCatalogIndex != null) {
                        VSeeBoxCatalogCrossReferencer.isPresentInCatalog(
                            card = EmberCard(
                                key = entry.mediaKey.ifBlank { "${if (isShow) "show" else "movie"}/${entry.tmdbId}" },
                                type = if (isShow) "show" else "movie",
                                title = entry.title,
                                year = year,
                                imdbId = entry.imdbId.takeIf { it.isNotBlank() }
                            ),
                            index = vseeCatalogIndex
                        )
                    } else false
                    val hasHeat = EmberAvailability.hasHeatVod(detail) ||
                        (roomAvail?.hasHeatVod == true) ||
                        catalogMatched
                    val hasUltra = EmberAvailability.hasVodUltra(detail) ||
                        (roomAvail?.hasVodUltra == true)
                    val apps = buildList {
                        if (hasHeat) add("Heat VOD")
                        if (hasUltra) add("VOD Ultra")
                    }
                    val (tmdbPoster, tmdbBackdrop) = if (entry.posterUrl.isNullOrBlank() || entry.backdropUrl.isNullOrBlank()) {
                        runCatching {
                            api.fetchTmdbArtwork(isShow = isShow, tmdbId = entry.tmdbId)
                        }.getOrDefault(null to null)
                    } else {
                        entry.posterUrl to entry.backdropUrl
                    }
                    val cachedPoster = detail?.card?.posterAt(342)
                        ?: entry.posterUrl
                        ?: tmdbPoster
                        ?: runCatching {
                            metadataRepo.resolveAndCachePoster(
                                tmdbId = entry.tmdbId,
                                isShow = isShow,
                                imdbId = entry.imdbId,
                                title = entry.title,
                                year = year
                            )?.posterUrl
                        }.getOrNull()
                    val isWatched = if (isShow && entry.seasonNumber != null && entry.episodeNumber != null) {
                        val k1 = "${entry.mediaKey}_s${entry.seasonNumber}_e${entry.episodeNumber}"
                        val k2 = if (entry.tmdbId > 0) "tv_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}" else ""
                        val k3 = if (entry.tmdbId > 0) "show_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}" else ""
                        entry.isWatched || k1 in watchedEps || (k2.isNotEmpty() && k2 in watchedEps) || (k3.isNotEmpty() && k3 in watchedEps)
                    } else {
                        val movieKey = if (entry.tmdbId > 0) "movie_${entry.tmdbId}" else entry.mediaKey
                        val altKey = if (entry.tmdbId > 0) "movie/${entry.tmdbId}" else entry.mediaKey
                        entry.isWatched ||
                            (entry.tmdbId > 0 && entry.tmdbId in watchedMovieTmdbIds) ||
                            watchedMoviesMap[movieKey] == true ||
                            watchedMoviesMap[altKey] == true
                    }
                    val isInLocalWatchlist = entry.isTracked ||
                        com.example.ember.ui.CalendarWeekEngine.isEntryOnAnyWatchlist(
                            entry = entry,
                            watchlistMediaKeys = allWatchlistKeys,
                            watchlistMembershipByKey = state.watchlistMembershipByKey,
                            vseeLists = state.vseeLists
                        )
                    val isCam = entry.isCam || detail?.isCamRelease == true
                    val detailServices = detail?.services.orEmpty() + detail?.card?.services.orEmpty()
                    if (entry.tmdbId > 0 && (detailServices.isNotEmpty() || entry.network.isNotBlank())) {
                        recordServiceEnrichment(
                            mediaKey = entry.mediaKey,
                            tmdbId = entry.tmdbId,
                            isShow = isShow,
                            originatingService = entry.network,
                            usStreamingServices = detailServices,
                            publishToState = false
                        )
                    }
                    entry.copy(
                        posterUrl = cachedPoster,
                        backdropUrl = entry.backdropUrl ?: tmdbBackdrop,
                        vodApps = if (apps.isNotEmpty()) apps else entry.vodApps,
                        hasHeatVod = hasHeat || entry.resolvedHasHeatVod,
                        hasVodUltra = hasUltra || entry.resolvedHasVodUltra,
                        imdbRating = detail?.card?.imdb ?: entry.imdbRating,
                        isTracked = isInLocalWatchlist,
                        isWatched = isWatched,
                        isCam = isCam
                    )
                }
            }
        }.awaitAll().let { hydrated ->
            // Enforce hardcoded global English audio filter before emitting Calendar entries
            // while never silently dropping items already in user-owned Watchlists or History.
            val englishEligible = metadataRepo.filterEnglishAudio(
                items = hydrated,
                caller = "hydrateCalendarEntries",
                isShowSelector = { it.mediaType == MediaType.SHOW },
                tmdbIdSelector = { it.tmdbId }
            )
            val englishIds = englishEligible.map { it.id }.toSet()
            val cwAliasKeys = buildSet {
                state.continueWatchingItems.forEach { item ->
                    if (item.card.key.isNotBlank()) add(item.card.key)
                    if (item.card.tmdbId > 0) {
                        if (item.card.isShow) {
                            add("show/${item.card.tmdbId}")
                            add("tv_${item.card.tmdbId}")
                            add("show_${item.card.tmdbId}")
                        } else {
                            add("movie/${item.card.tmdbId}")
                            add("movie_${item.card.tmdbId}")
                        }
                    }
                }
            }
            val roomAvailKeys = roomAvailability.keys
            val calendarVodIndex = com.example.data.repository.VSeeBoxCatalogCrossReferencer.buildIndex(vseeCatalogCardsFlow.value)
            hydrated.filter { entry ->
                val isPersonal = entry.isTracked ||
                    com.example.ember.ui.CalendarWeekEngine.isEntryInContinueWatchingOrHistory(
                        entry = entry,
                        continueWatchingKeys = cwAliasKeys,
                        watchedEpisodeKeys = watchedEps,
                        movieWatchedMap = watchedMoviesMap,
                        showWatchedKeys = state.showWatchedMap.keys
                    )
                val passesEnglish = entry.id in englishIds || isPersonal
                val passesVod = com.example.ember.ui.CalendarWeekEngine.passesVodAvailabilityGate(
                    entry = entry,
                    roomVodAvailabilityKeys = roomAvailKeys,
                    vodCatalogIndex = calendarVodIndex,
                    watchlistMediaKeys = allWatchlistKeys,
                    watchlistMembershipByKey = state.watchlistMembershipByKey,
                    vseeLists = state.vseeLists,
                    continueWatchingKeys = cwAliasKeys,
                    watchedEpisodeKeys = watchedEps,
                    movieWatchedMap = watchedMoviesMap,
                    showWatchedKeys = state.showWatchedMap.keys
                )
                passesEnglish && passesVod
            }
        }
    }

    fun openCalendarEntry(entry: CalendarEntry, itemIndex: Int = -1) {
        val current = _uiState.value
        activeDrillDownOrigin = DrillDownReturnTarget(
            screen = EmberScreen.Calendar,
            listKey = current.calendarWeekStartIso,
            cardKey = entry.id,
            mediaType = current.calendarMediaType,
            itemIndex = itemIndex
        )
        viewModelScope.launch {
            val isShow = entry.mediaType == MediaType.SHOW
            val kind = if (isShow) "show" else "movie"
            val year = entry.airDate.take(4).toIntOrNull()
            val resolved = runCatching {
                api.resolveTraktTitle(entry.title, isShow = isShow, tmdbId = entry.tmdbId, year = year)
            }.getOrNull()
            val fallbackCard = EmberCard(
                key = "$kind/${if (entry.tmdbId > 0) entry.tmdbId else entry.traktId}",
                type = kind,
                title = entry.title,
                year = year,
                poster = entry.posterUrl ?: entry.backdropUrl,
                imdb = entry.imdbRating.takeIf { it > 0.0 } ?: entry.tmdbRating.takeIf { it > 0.0 },
                imdbId = entry.imdbId.takeIf { it.isNotBlank() },
                isCam = entry.isCam
            )
            openTitle(
                card = resolved?.card ?: fallbackCard,
                initialSeason = if (isShow) entry.seasonNumber else null,
                knownTraktId = entry.traktId
            )
        }
    }

    private suspend fun resolveTraktMediaList(
        items: List<TraktMediaItem>,
        hydrateLimit: Int = TRAKT_VISIBLE_HYDRATION_LIMIT
    ): List<TraktResolvedCard> = coroutineScope {
        val visibleItems = items.take(hydrateLimit)
        val tailItems = items.drop(hydrateLimit)
        val roomPosterSnapshot = roomPosterMapFlow.value
        val resolvedVisible = visibleItems.map { item ->
            async {
                traktHydrationSemaphore.withPermit {
                    val detail = api.resolveTraktTitle(item.title, item.isShow, item.tmdbId, item.year)
                    val vseePoster = detail?.card?.posterAt(342)
                    val kind = if (item.isShow) "show" else "movie"
                    val poster = if (!vseePoster.isNullOrBlank()) {
                        if (item.tmdbId > 0) {
                            metadataRepo.cachePoster(item.tmdbId, kind, item.imdbId.orEmpty(), vseePoster)
                        }
                        vseePoster
                    } else {
                        metadataRepo.resolveAndCachePoster(
                            tmdbId = item.tmdbId,
                            isShow = item.isShow,
                            imdbId = item.imdbId.orEmpty(),
                            title = item.title,
                            year = item.year
                        )?.posterUrl ?: api.fetchTmdbPoster(item.isShow, item.tmdbId)?.also { url ->
                            if (item.tmdbId > 0) metadataRepo.cachePoster(item.tmdbId, kind, item.imdbId.orEmpty(), url)
                        }
                    }
                    val baseCard = detail?.card ?: EmberCard(
                        key = "$kind/${if (item.tmdbId > 0) item.tmdbId else item.traktId}",
                        type = kind,
                        title = item.title,
                        year = item.year,
                        poster = poster,
                        imdbId = item.imdbId
                    )
                    val card = if (baseCard.posterAt(342) == null && !poster.isNullOrBlank()) {
                        baseCard.copy(poster = poster)
                    } else {
                        baseCard
                    }
                    TraktResolvedCard(
                        media = item,
                        emberCard = card,
                        posterUrl = poster ?: card.posterAt(342),
                        hasHeatVod = EmberAvailability.hasHeatVod(detail),
                        hasVodUltra = EmberAvailability.hasVodUltra(detail)
                    )
                }
            }
        }.awaitAll()

        val cachedTail = tailItems.map { item ->
            val kind = if (item.isShow) "show" else "movie"
            val cardKey = "$kind/${if (item.tmdbId > 0) item.tmdbId else item.traktId}"
            val tmdbKey = if (item.tmdbId > 0) TmdbPosterCacheEntity.buildKey(item.tmdbId, kind) else null
            val cachedPoster = resolvedPosterCache[cardKey]
                ?: tmdbKey?.let { roomPosterSnapshot[it] }
                ?: roomPosterSnapshot[cardKey]
            val card = EmberCard(
                key = cardKey,
                type = kind,
                title = item.title,
                year = item.year,
                poster = cachedPoster,
                imdbId = item.imdbId
            )
            TraktResolvedCard(
                media = item,
                emberCard = card,
                posterUrl = cachedPoster,
                hasHeatVod = false,
                hasVodUltra = false
            )
        }
        resolvedVisible + cachedTail
    }

    fun openUpNextShow(row: TraktUpNextCard) {
        val fallbackCard = EmberCard(
            key = "show/${if (row.upNext.tmdbId > 0) row.upNext.tmdbId else row.upNext.traktId}",
            type = "show",
            title = row.upNext.title,
            poster = row.posterUrl,
            imdbId = row.upNext.imdbId.takeIf { it.isNotBlank() }
        )
        openTitle(
            card = row.emberCard ?: fallbackCard,
            initialSeason = row.upNext.seasonNumber,
            knownTraktId = row.upNext.traktId
        )
    }

    fun markUpNextWatched(row: TraktUpNextCard) {
        if (WatchProgressRepository.isFutureReleaseDate(row.upNext.airDate)) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        viewModelScope.launch {
            val mediaKey = row.emberCard?.toProgressMediaKey()
                ?: row.upNext.showMediaKey.ifBlank { "tv_${row.upNext.tmdbId}" }
            runCatching {
                watchProgressRepo.toggleEpisodeWatched(
                    showMediaKey = mediaKey,
                    seasonNumber = row.upNext.seasonNumber,
                    episodeNumber = row.upNext.episodeNumber,
                    watched = true,
                    showTmdbId = row.upNext.tmdbId,
                    showImdbId = row.upNext.imdbId,
                    title = row.upNext.episodeTitle,
                    airDate = row.upNext.airDate.takeIf { it.isNotBlank() },
                    traktId = row.upNext.traktId,
                    emberCardKey = row.emberCard?.key.orEmpty(),
                    enqueueSync = true
                )
            }
            row.emberCard?.let {
                EmberWatchedStore.markLocal(appContext, it.key, row.upNext.seasonNumber, row.upNext.episodeNumber)
            }
            val epLabel = com.example.ember.ui.EpisodeCodeFormatter.format(row.upNext.seasonNumber, row.upNext.episodeNumber)
            if (_uiState.value.isTraktActive) {
                val ok = runCatching {
                    traktHub.markAsWatched(
                        isTvShow = true,
                        traktId = row.upNext.traktId,
                        tmdbId = row.upNext.tmdbId,
                        season = row.upNext.seasonNumber,
                        episode = row.upNext.episodeNumber
                    )
                }.getOrDefault(false)
                if (ok) {
                    showMessage("Marked ${row.upNext.title} $epLabel watched on Trakt")
                    refreshTraktAll()
                } else {
                    showMessage("Marked ${row.upNext.title} $epLabel watched locally")
                }
            } else {
                showMessage("Marked ${row.upNext.title} $epLabel watched")
            }
        }
    }

    fun toggleEpisodeWatchedOnTrakt(card: EmberCard, season: Int, episode: Int) {
        val stateSnapshot = _uiState.value
        val currentlyWatched = (season to episode) in stateSnapshot.watchedEpisodes
        val nextWatched = !currentlyWatched
        val existingTraktId = stateSnapshot.activeTraktId
        val mediaKey = card.toProgressMediaKey()
        val matchedEp = stateSnapshot.activeSeasons
            .firstOrNull { it.number == season }
            ?.episodes?.firstOrNull { it.episode == episode }
        val effectiveAirDate = matchedEp?.airDate?.takeIf { it.isNotBlank() }
            ?: stateSnapshot.activeEpisodeProgressMap[season to episode]?.airDate?.takeIf { it.isNotBlank() }
            ?: stateSnapshot.selectedEpisodeDetail
                ?.takeIf { it.showMediaKey == mediaKey && it.seasonNumber == season && it.episodeNumber == episode }
                ?.originalAirDate?.takeIf { it.isNotBlank() }
        if (nextWatched && WatchProgressRepository.isFutureReleaseDate(effectiveAirDate)) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        if (nextWatched) {
            activeDrillDownOrigin = activeDrillDownOrigin?.copy(preferNextOnRemoval = true)
        }
        viewModelScope.launch {
            val resolvedTraktId = when {
                existingTraktId > 0 -> existingTraktId
                _uiState.value.isTraktActive && card.tmdbId > 0 ->
                    runCatching { traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = card.tmdbId) }
                        .getOrDefault(0)
                else -> 0
            }
            if (resolvedTraktId > 0 && _uiState.value.activeTraktId == 0) {
                _uiState.update { it.copy(activeTraktId = resolvedTraktId) }
            }

            // Immediate Trakt sync only when isTraktActive; local Room + Firestore always persist
            val traktSyncedDirectly = if (_uiState.value.isTraktActive) {
                runCatching {
                    if (nextWatched) {
                        traktHub.markAsWatched(true, resolvedTraktId, card.tmdbId, season, episode)
                    } else {
                        traktHub.removeFromHistory(true, resolvedTraktId, card.tmdbId, season, episode)
                    }
                }.getOrDefault(false)
            } else {
                false
            }

            runCatching {
                watchProgressRepo.toggleEpisodeWatched(
                    showMediaKey = mediaKey,
                    seasonNumber = season,
                    episodeNumber = episode,
                    watched = nextWatched,
                    showTmdbId = card.tmdbId,
                    showImdbId = card.imdbId.orEmpty(),
                    title = matchedEp?.title.orEmpty(),
                    airDate = matchedEp?.airDate?.takeIf { it.isNotBlank() },
                    traktId = resolvedTraktId,
                    emberCardKey = card.key,
                    enqueueSync = !traktSyncedDirectly
                )
            }

            if (nextWatched) {
                EmberWatchedStore.markLocal(appContext, card.key, season, episode)
                if (session.token != null) {
                    runCatching { api.markWatched(card, season, episode) }
                }
            } else {
                EmberWatchedStore.unmarkLocal(appContext, card.key, season, episode)
            }

            val updatedSummary = runCatching {
                watchProgressRepo.getShowWatchSummary(
                    showMediaKey = mediaKey,
                    fallbackFirstAirDate = card.year?.let { "$it-01-01" }
                )
            }.getOrNull()
            val nowLabel = if (nextWatched) WatchProgressRepository.formatEpochDate(System.currentTimeMillis()) else ""

            _uiState.update { state ->
                val nextWatchedSet = if (nextWatched) {
                    state.watchedEpisodes + (season to episode)
                } else {
                    state.watchedEpisodes - (season to episode)
                }
                state.copy(
                    watchedEpisodes = nextWatchedSet,
                    activeWatchSummary = if (state.activeCard?.toProgressMediaKey() == mediaKey && updatedSummary != null) {
                        updatedSummary
                    } else state.activeWatchSummary,
                    selectedEpisodeDetail = state.selectedEpisodeDetail?.let { detail ->
                        if (detail.showMediaKey == mediaKey && detail.seasonNumber == season && detail.episodeNumber == episode) {
                            detail.copy(
                                isWatched = nextWatched,
                                percentComplete = if (nextWatched) 100 else 0,
                                progressFraction = if (nextWatched) 1f else 0f,
                                lastWatchedDate = nowLabel
                            )
                        } else detail
                    }
                )
            }

            val code = WatchProgressRepository.formatEpisodeCode(season, episode)
            if (_uiState.value.isTraktActive) {
                if (traktSyncedDirectly) {
                    showMessage(if (nextWatched) "Marked $code watched on Trakt" else "Removed $code from Trakt history")
                    refreshTraktAll()
                } else {
                    showMessage(if (nextWatched) "Marked $code watched locally (sync queued)" else "Marked $code unwatched locally (sync queued)")
                }
            } else {
                showMessage(if (nextWatched) "Marked $code watched" else "Marked $code unwatched")
            }
        }
    }

    fun toggleSeasonWatched(seasonNumber: Int, watched: Boolean) {
        val state = _uiState.value
        val card = state.activeCard ?: return
        if (!card.isShow) return
        val season = state.activeSeasons.firstOrNull { it.number == seasonNumber }
        val detail = state.activeDetail
        val mediaKey = card.toProgressMediaKey()
        val existingTraktId = state.activeTraktId
        val todayIso = WatchProgressRepository.todayIsoDate()
        val seasonHasVodUltra = season != null && EmberAvailability.episodeAvailableOnVodUltra(detail, season)
        val totalInSeason = season?.episodes?.maxOfOrNull { it.episode } ?: season?.episodes?.size ?: 0
        val lastMainSeason = state.activeSeasons.filter { it.number > 0 }.maxOfOrNull { it.number } ?: 0
        val seeds = season?.episodes?.map { ep ->
            val cleanAirDate = ep.airDate.takeIf { it.isNotBlank() }
            val availableOnPlatform = if (detail != null) {
                ep.heatId.isNotBlank() || seasonHasVodUltra
            } else {
                true
            }
            val flags = EpisodeMilestoneTagger.computeFlags(
                seasonNumber = seasonNumber,
                episodeNumber = ep.episode,
                totalEpisodesInSeason = totalInSeason,
                lastMainSeasonNumber = lastMainSeason
            )
            EpisodeMetadataSeed(
                seasonNumber = seasonNumber,
                episodeNumber = ep.episode,
                title = ep.title,
                airDate = cleanAirDate,
                isAvailable = WatchProgressRepository.isAiredAndAvailable(
                    airDate = cleanAirDate,
                    isAvailable = availableOnPlatform,
                    todayIso = todayIso
                ),
                runtimeMinutes = ep.minutes ?: 0,
                stillUrl = ep.image.takeIf { it.isNotBlank() },
                isSeasonPremiere = flags.isSeasonPremiere,
                isSeriesPremiere = flags.isSeriesPremiere,
                isSeasonFinale = flags.isSeasonFinale,
                isSeriesFinale = flags.isSeriesFinale
            )
        }.orEmpty()

        val hasAnyAiredInSeason = seeds.any { seed ->
            WatchProgressRepository.isAiredAndAvailable(seed.airDate, seed.isAvailable, todayIso)
        }
        if (watched && !hasAnyAiredInSeason) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }

        viewModelScope.launch {
            val resolvedTraktId = when {
                existingTraktId > 0 -> existingTraktId
                _uiState.value.isTraktActive && card.tmdbId > 0 ->
                    runCatching { traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = card.tmdbId) }
                        .getOrDefault(0)
                else -> 0
            }
            if (resolvedTraktId > 0 && _uiState.value.activeTraktId == 0) {
                _uiState.update { it.copy(activeTraktId = resolvedTraktId) }
            }

            val traktSyncedDirectly = if (_uiState.value.isTraktActive) {
                runCatching {
                    if (watched) {
                        traktHub.markAsWatched(true, resolvedTraktId, card.tmdbId, fullSeasonNumber = seasonNumber)
                    } else {
                        traktHub.removeFromHistory(true, resolvedTraktId, card.tmdbId, fullSeasonNumber = seasonNumber)
                    }
                }.getOrDefault(false)
            } else {
                false
            }

            val updatedRows = runCatching {
                watchProgressRepo.setSeasonWatched(
                    showMediaKey = mediaKey,
                    seasonNumber = seasonNumber,
                    watched = watched,
                    showTmdbId = card.tmdbId,
                    showImdbId = card.imdbId.orEmpty(),
                    showTitle = card.title,
                    traktId = resolvedTraktId,
                    emberCardKey = card.key,
                    seedEpisodes = seeds,
                    enqueueSync = !traktSyncedDirectly
                )
            }.getOrDefault(emptyList())

            val affectedPairs = if (watched) {
                updatedRows.filter { it.isWatched }.map { it.seasonNumber to it.episodeNumber }.toSet()
            } else {
                (seeds.map { it.seasonNumber to it.episodeNumber } +
                    updatedRows.map { it.seasonNumber to it.episodeNumber }).toSet()
            }

            affectedPairs.forEach { (s, e) ->
                if (watched) EmberWatchedStore.markLocal(appContext, card.key, s, e)
                else EmberWatchedStore.unmarkLocal(appContext, card.key, s, e)
            }

            val updatedSummary = runCatching {
                watchProgressRepo.getShowWatchSummary(
                    showMediaKey = mediaKey,
                    fallbackFirstAirDate = card.year?.let { "$it-01-01" }
                )
            }.getOrNull()
            val nowLabel = if (watched) WatchProgressRepository.formatEpochDate(System.currentTimeMillis()) else ""

            _uiState.update { current ->
                val nextWatched = if (watched) current.watchedEpisodes + affectedPairs
                else current.watchedEpisodes - affectedPairs
                val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(mediaKey).toSet()
                val nextTraktShows = when {
                    updatedSummary?.isWatched == true -> current.traktWatchedShowKeys + aliases
                    !watched -> current.traktWatchedShowKeys - aliases
                    else -> current.traktWatchedShowKeys
                }
                current.copy(
                    watchedEpisodes = nextWatched,
                    traktWatchedShowKeys = nextTraktShows,
                    activeWatchSummary = if (current.activeCard?.toProgressMediaKey() == mediaKey && updatedSummary != null) {
                        updatedSummary
                    } else current.activeWatchSummary,
                    selectedEpisodeDetail = current.selectedEpisodeDetail?.let { epDetail ->
                        if (epDetail.showMediaKey == mediaKey && (epDetail.seasonNumber to epDetail.episodeNumber) in affectedPairs) {
                            epDetail.copy(
                                isWatched = watched,
                                percentComplete = if (watched) 100 else 0,
                                progressFraction = if (watched) 1f else 0f,
                                lastWatchedDate = nowLabel
                            )
                        } else epDetail
                    }
                )
            }

            val label = if (seasonNumber == 0) "Specials" else "Season $seasonNumber"
            if (_uiState.value.isTraktActive) {
                if (traktSyncedDirectly) {
                    showMessage(if (watched) "Marked $label watched on Trakt" else "Removed $label from Trakt history")
                    refreshTraktAll()
                } else {
                    showMessage(if (watched) "Marked $label watched locally (sync queued)" else "Marked $label unwatched locally (sync queued)")
                }
            } else {
                showMessage(if (watched) "Marked $label watched" else "Marked $label unwatched")
            }
        }
    }

    fun toggleAllSeasonsWatched(watched: Boolean) {
        val state = _uiState.value
        val card = state.activeCard ?: return
        if (!card.isShow || state.activeSeasons.isEmpty()) return
        val mediaKey = card.toProgressMediaKey()
        val existingTraktId = state.activeTraktId
        val detail = state.activeDetail
        val todayIso = WatchProgressRepository.todayIsoDate()
        val lastMainSeason = state.activeSeasons.filter { it.number > 0 }.maxOfOrNull { it.number } ?: 0
        val allSeeds = state.activeSeasons.flatMap { season ->
            val seasonHasVodUltra = EmberAvailability.episodeAvailableOnVodUltra(detail, season)
            val totalInSeason = season.episodes.maxOfOrNull { it.episode } ?: season.episodes.size
            season.episodes.map { ep ->
                val cleanAirDate = ep.airDate.takeIf { it.isNotBlank() }
                val availableOnPlatform = if (detail != null) {
                    ep.heatId.isNotBlank() || seasonHasVodUltra
                } else {
                    true
                }
                val flags = EpisodeMilestoneTagger.computeFlags(
                    seasonNumber = season.number,
                    episodeNumber = ep.episode,
                    totalEpisodesInSeason = totalInSeason,
                    lastMainSeasonNumber = lastMainSeason
                )
                EpisodeMetadataSeed(
                    seasonNumber = season.number,
                    episodeNumber = ep.episode,
                    title = ep.title,
                    airDate = cleanAirDate,
                    isAvailable = WatchProgressRepository.isAiredAndAvailable(
                        airDate = cleanAirDate,
                        isAvailable = availableOnPlatform,
                        todayIso = todayIso
                    ),
                    runtimeMinutes = ep.minutes ?: 0,
                    stillUrl = ep.image.takeIf { it.isNotBlank() },
                    isSeasonPremiere = flags.isSeasonPremiere,
                    isSeriesPremiere = flags.isSeriesPremiere,
                    isSeasonFinale = flags.isSeasonFinale,
                    isSeriesFinale = flags.isSeriesFinale
                )
            }
        }
        val airedSeasonNums = allSeeds
            .filter { WatchProgressRepository.isAiredAndAvailable(it.airDate, it.isAvailable, todayIso) }
            .map { it.seasonNumber }
            .distinct()
            .sorted()
        val seasonNums = state.activeSeasons.map { it.number }.distinct().sorted()
        if (watched && airedSeasonNums.isEmpty()) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        val traktTargetSeasons = if (watched) airedSeasonNums else seasonNums

        viewModelScope.launch {
            val resolvedTraktId = when {
                existingTraktId > 0 -> existingTraktId
                _uiState.value.isTraktActive && card.tmdbId > 0 ->
                    runCatching { traktHub.resolveTraktIdFromTmdb(isTvShow = true, tmdbId = card.tmdbId) }
                        .getOrDefault(0)
                else -> 0
            }
            if (resolvedTraktId > 0 && _uiState.value.activeTraktId == 0) {
                _uiState.update { it.copy(activeTraktId = resolvedTraktId) }
            }

            var allSeasonsSyncedOnTrakt = _uiState.value.isTraktActive && traktTargetSeasons.isNotEmpty()
            if (_uiState.value.isTraktActive) {
                for (sNum in traktTargetSeasons) {
                    val ok = runCatching {
                        if (watched) {
                            traktHub.markAsWatched(true, resolvedTraktId, card.tmdbId, fullSeasonNumber = sNum)
                        } else {
                            traktHub.removeFromHistory(true, resolvedTraktId, card.tmdbId, fullSeasonNumber = sNum)
                        }
                    }.getOrDefault(false)
                    if (!ok) allSeasonsSyncedOnTrakt = false
                }
            }

            val updatedRows = runCatching {
                watchProgressRepo.setAllSeasonsWatched(
                    showMediaKey = mediaKey,
                    seasonNumbers = seasonNums,
                    watched = watched,
                    showTmdbId = card.tmdbId,
                    showImdbId = card.imdbId.orEmpty(),
                    showTitle = card.title,
                    traktId = resolvedTraktId,
                    emberCardKey = card.key,
                    seedEpisodes = allSeeds,
                    enqueueSync = !allSeasonsSyncedOnTrakt
                )
            }.getOrDefault(emptyList())

            val affectedPairs = if (watched) {
                updatedRows.filter { it.isWatched }.map { it.seasonNumber to it.episodeNumber }.toSet()
            } else {
                (allSeeds.map { it.seasonNumber to it.episodeNumber } +
                    updatedRows.map { it.seasonNumber to it.episodeNumber }).toSet()
            }

            affectedPairs.forEach { (s, e) ->
                if (watched) EmberWatchedStore.markLocal(appContext, card.key, s, e)
                else EmberWatchedStore.unmarkLocal(appContext, card.key, s, e)
            }

            val updatedSummary = runCatching {
                watchProgressRepo.getShowWatchSummary(
                    showMediaKey = mediaKey,
                    fallbackFirstAirDate = card.year?.let { "$it-01-01" }
                )
            }.getOrNull()
            val nowLabel = if (watched) WatchProgressRepository.formatEpochDate(System.currentTimeMillis()) else ""

            _uiState.update { current ->
                val nextWatched = if (watched) current.watchedEpisodes + affectedPairs
                else current.watchedEpisodes - affectedPairs
                val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(mediaKey).toSet()
                val nextTraktShows = if (watched) current.traktWatchedShowKeys + aliases
                else current.traktWatchedShowKeys - aliases
                current.copy(
                    watchedEpisodes = nextWatched,
                    traktWatchedShowKeys = nextTraktShows,
                    activeWatchSummary = if (current.activeCard?.toProgressMediaKey() == mediaKey && updatedSummary != null) {
                        updatedSummary
                    } else current.activeWatchSummary,
                    selectedEpisodeDetail = current.selectedEpisodeDetail?.let { epDetail ->
                        if (epDetail.showMediaKey == mediaKey && (epDetail.seasonNumber to epDetail.episodeNumber) in affectedPairs) {
                            epDetail.copy(
                                isWatched = watched,
                                percentComplete = if (watched) 100 else 0,
                                progressFraction = if (watched) 1f else 0f,
                                lastWatchedDate = nowLabel
                            )
                        } else epDetail
                    }
                )
            }

            if (_uiState.value.isTraktActive) {
                if (allSeasonsSyncedOnTrakt) {
                    showMessage(if (watched) "Marked all aired seasons watched on Trakt" else "Removed all seasons from Trakt history")
                    refreshTraktAll()
                } else {
                    showMessage(if (watched) "Marked all aired seasons watched locally (sync queued)" else "Marked all seasons unwatched locally (sync queued)")
                }
            } else {
                showMessage(if (watched) "Marked all aired seasons watched" else "Marked all seasons unwatched")
            }
        }
    }

    fun toggleMovieWatchedOnTrakt(card: EmberCard) {
        val stateSnapshot = _uiState.value
        val mediaKey = card.toProgressMediaKey()
        val currentlyWatched = stateSnapshot.isMovieWatchedOnTrakt || stateSnapshot.movieWatchedMap[mediaKey] == true
        val nextWatched = !currentlyWatched
        val activeHeader = stateSnapshot.activeImdbHeaderBar.takeIf { stateSnapshot.activeCard?.key == card.key }
        val activeSummary = stateSnapshot.activeWatchSummary.takeIf { stateSnapshot.activeCard?.key == card.key }
        if (nextWatched && isCardUnreleased(card, header = activeHeader, summary = activeSummary)) {
            showMessage(WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE)
            return
        }
        if (nextWatched) {
            activeDrillDownOrigin = activeDrillDownOrigin?.copy(preferNextOnRemoval = true)
        }
        val traktId = stateSnapshot.activeTraktId
        val resolvedReleaseDate = card.releaseDate?.takeIf { it.isNotBlank() }
            ?: activeHeader?.releaseDateFormatted?.takeIf { it.isNotBlank() }
            ?: card.year?.let { "$it-01-01" }
        viewModelScope.launch {
            runCatching {
                watchProgressRepo.setMovieWatched(
                    mediaKey = mediaKey,
                    watched = nextWatched,
                    tmdbId = card.tmdbId,
                    traktId = traktId,
                    imdbId = card.imdbId.orEmpty(),
                    title = card.title,
                    releaseDate = resolvedReleaseDate,
                    runtimeMinutes = card.runtime ?: 0,
                    emberCardKey = card.key
                )
            }
            if (_uiState.value.isTraktActive) {
                val ok = if (currentlyWatched) {
                    traktHub.removeFromHistory(false, traktId, card.tmdbId)
                } else {
                    traktHub.markAsWatched(false, traktId, card.tmdbId)
                }
                if (ok && card.tmdbId > 0) {
                    watchedMovieTmdbIds = if (currentlyWatched) watchedMovieTmdbIds - card.tmdbId else watchedMovieTmdbIds + card.tmdbId
                }
                val movieAliases = WatchProgressRepository.expandWatchedMediaKeyAliases(mediaKey).toSet()
                _uiState.update { state ->
                    state.copy(
                        isMovieWatchedOnTrakt = nextWatched,
                        traktWatchedMovieKeys = if (nextWatched) state.traktWatchedMovieKeys + movieAliases
                        else state.traktWatchedMovieKeys - movieAliases
                    )
                }
                showMessage(
                    if (ok) {
                        if (currentlyWatched) "Removed ${card.title} from Trakt history" else "Marked ${card.title} watched on Trakt"
                    } else {
                        if (nextWatched) "Marked ${card.title} watched locally" else "Marked ${card.title} unwatched locally"
                    }
                )
            } else {
                _uiState.update { it.copy(isMovieWatchedOnTrakt = nextWatched) }
                showMessage(if (nextWatched) "Marked ${card.title} watched" else "Marked ${card.title} unwatched")
            }
        }
    }

    fun toggleTraktWatchlist(card: EmberCard) {
        if (!_uiState.value.isTraktActive) {
            showMessage("Enable and connect Optional Trakt Sync in Settings to sync your Trakt Watchlist.")
            return
        }
        val inList = _uiState.value.isOnTraktWatchlist
        val traktId = _uiState.value.activeTraktId
        viewModelScope.launch {
            val ok = if (inList) {
                traktHub.removeFromWatchlist(card.isShow, traktId, card.tmdbId)
            } else {
                traktHub.addToWatchlist(card.isShow, traktId, card.tmdbId)
            }
            if (ok) {
                val key = "${card.kind}_${card.tmdbId}"
                watchlistTmdbKeys = if (inList) watchlistTmdbKeys - key else watchlistTmdbKeys + key
                _uiState.update { it.copy(isOnTraktWatchlist = !inList) }
                showMessage(if (inList) "Removed ${card.title} from Trakt Watchlist" else "Added ${card.title} to Trakt Watchlist")
                refreshTraktAll()
            } else {
                showMessage("Could not update Trakt Watchlist")
            }
        }
    }

    // ---- Optional Watch on vSeeBox Account & Watchlists ----

    fun openVseeSignInDialog() {
        _uiState.update { it.copy(showVseeSignInDialog = true, vseeSignInError = null, vseePairing = null) }
        startVseePairing()
    }

    fun closeVseeSignInDialog() {
        vseePairJob?.cancel()
        _uiState.update {
            it.copy(
                showVseeSignInDialog = false,
                vseePairing = null,
                vseeSignInError = null,
                isVseeSigningIn = false
            )
        }
    }

    private fun startVseePairing() {
        vseePairJob?.cancel()
        vseePairJob = viewModelScope.launch {
            val pairing = runCatching { api.startPairing() }.getOrNull()
            if (pairing == null) {
                _uiState.update { it.copy(vseeSignInError = "Phone QR pairing unavailable right now. You can sign in with email & password.") }
                return@launch
            }
            _uiState.update { it.copy(vseePairing = pairing) }
            val deadline = System.currentTimeMillis() + pairing.expiresIn * 1000L
            while (System.currentTimeMillis() < deadline) {
                delay(pairing.interval.coerceAtLeast(3) * 1000L)
                val status = runCatching { api.checkPairing(pairing) }.getOrNull()
                when (status) {
                    is EmberPairStatus.SignedIn -> {
                        _uiState.update {
                            it.copy(
                                showVseeSignInDialog = false,
                                vseePairing = null,
                                vseeEmail = status.email
                            )
                        }
                        showMessage("Signed in as ${status.email}")
                        refreshVseeAccountAndLists()
                        return@launch
                    }
                    EmberPairStatus.Expired -> {
                        _uiState.update { it.copy(vseePairing = null, vseeSignInError = "Pairing code expired. Reopen to try again.") }
                        return@launch
                    }
                    else -> Unit
                }
            }
        }
    }

    fun signInVseeEmail(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(vseeSignInError = "Enter both email and password.") }
            return
        }
        vseePairJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isVseeSigningIn = true, vseeSignInError = null) }
            runCatching { api.signIn(email.trim(), password) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isVseeSigningIn = false,
                            showVseeSignInDialog = false,
                            vseePairing = null,
                            vseeEmail = email.trim()
                        )
                    }
                    showMessage("Signed in to Watch on vSeeBox")
                    refreshVseeAccountAndLists()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isVseeSigningIn = false,
                            vseeSignInError = err.message ?: "Sign-in failed."
                        )
                    }
                }
        }
    }

    fun signOutVsee() {
        session.clearAccount()
        showMessage("Signed out of Watch on vSeeBox")
    }

    fun refreshVseeAccountAndLists() {
        if (session.token == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(isVseeListLoading = true) }
            runCatching { api.me() }.getOrNull()?.let { me ->
                if (me.defaultFilters.isNotBlank()) {
                    session.defaultFilters = me.defaultFilters
                }
            }
            val lists = runCatching { api.lists() }.getOrDefault(emptyList())
            val selectedId = _uiState.value.selectedVseeListId
                ?.takeIf { id -> lists.any { it.id == id } }
                ?: lists.firstOrNull()?.id
            val cards = selectedId?.let { runCatching { api.listTitles(it) }.getOrDefault(emptyList()) } ?: emptyList()
            vseeListsFlow.value = lists
            if (selectedId != null) {
                vseeListCardsByIdFlow.update { it + (selectedId to cards) }
            }
            _uiState.update {
                it.copy(
                    vseeLists = lists,
                    selectedVseeListId = selectedId,
                    vseeListCards = cards,
                    isVseeListLoading = false
                )
            }
            // Eagerly populate any Watch on vSeeBox lists that the user pinned as Home Screen Rails
            val enabledIds = runCatching { prefs.getEnabledHomeRailIds() }.getOrDefault(emptySet())
            lists.forEach { wl ->
                val railId = vseeRailId(wl.id)
                if (railId in enabledIds && wl.id != selectedId) {
                    ensureVseeListCardsLoaded(wl.id)
                }
            }
        }
    }

    private fun ensureVseeListCardsLoaded(listId: Int) {
        if (session.token == null) return
        if (vseeListCardsByIdFlow.value.containsKey(listId)) return
        synchronized(vseeFetchingListIds) {
            if (!vseeFetchingListIds.add(listId)) return
        }
        viewModelScope.launch {
            try {
                val rawCards = runCatching { api.listTitles(listId) }.getOrDefault(emptyList())
                val posterMap = roomPosterMapFlow.value
                val normalized = rawCards.map { applyCachedPoster(it, posterMap) }
                vseeListCardsByIdFlow.update { it + (listId to normalized) }
                backfillMissingPosters(normalized)
            } finally {
                synchronized(vseeFetchingListIds) {
                    vseeFetchingListIds.remove(listId)
                }
            }
        }
    }

    fun selectVseeList(listId: Int) {
        _uiState.update { it.copy(selectedVseeListId = listId, isVseeListLoading = true) }
        viewModelScope.launch {
            val rawCards = runCatching { api.listTitles(listId) }.getOrDefault(emptyList())
            val posterMap = roomPosterMapFlow.value
            val normalized = rawCards.map { applyCachedPoster(it, posterMap) }
            vseeListCardsByIdFlow.update { it + (listId to normalized) }
            _uiState.update { it.copy(vseeListCards = normalized, isVseeListLoading = false) }
            backfillMissingPosters(normalized)
        }
    }

    fun createVseeList(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            runCatching { api.createList(trimmed) }
                .onSuccess { created ->
                    showMessage("Created list \"$trimmed\"")
                    _uiState.update { it.copy(selectedVseeListId = created.id) }
                    refreshVseeAccountAndLists()
                }
                .onFailure { showMessage(it.message ?: "Could not create list") }
        }
    }

    fun toggleCardInVseeList(listId: Int, card: EmberCard) {
        val list = _uiState.value.vseeLists.firstOrNull { it.id == listId } ?: return
        val inList = card.key in list.items
        viewModelScope.launch {
            runCatching {
                if (inList) api.removeFromList(listId, card) else api.addToList(listId, card)
            }.onSuccess { updatedLists ->
                vseeListsFlow.value = updatedLists
                _uiState.update { it.copy(vseeLists = updatedLists) }
                showMessage(if (inList) "Removed from ${list.name}" else "Added to ${list.name}")
                if (_uiState.value.selectedVseeListId == listId) {
                    selectVseeList(listId)
                } else if (vseeListCardsByIdFlow.value.containsKey(listId)) {
                    val refreshed = runCatching { api.listTitles(listId) }.getOrDefault(emptyList())
                    vseeListCardsByIdFlow.update { it + (listId to refreshed) }
                }
            }.onFailure {
                showMessage(it.message ?: "Could not update watchlist")
            }
        }
    }

    // ---- Live TV (watchonvseebox.com /api/v1/live/now) ----

    fun selectLiveCategory(category: String) {
        _uiState.update { it.copy(liveCategory = category) }
        loadLiveTv()
    }

    fun updateLiveQuery(query: String) {
        _uiState.update { it.copy(liveQuery = query) }
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            delay(300L)
            loadLiveTv()
        }
    }

    fun loadLiveTv() {
        if (!_uiState.value.isLiveTvEnabled) return
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            val state = _uiState.value
            val starred = prefs.starredLiveChannelsFlow.first()
            _uiState.update { it.copy(isLiveLoading = true, liveError = null, starredLiveSlugs = starred) }
            if (state.liveCategory == "starred" && starred.isEmpty()) {
                _uiState.update { it.copy(liveSlots = emptyList(), isLiveLoading = false) }
                return@launch
            }
            runCatching {
                api.liveNow(
                    category = state.liveCategory.takeIf { it != "all" && it != "starred" },
                    channels = if (state.liveCategory == "starred") starred.toList() else null,
                    query = state.liveQuery.takeIf { it.isNotBlank() }
                )
            }.onSuccess { resp ->
                _uiState.update {
                    it.copy(
                        liveSlots = resp.results.map { slot -> slot.toLiveSlot() },
                        isLiveLoading = false,
                        liveError = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLiveLoading = false,
                        liveError = err.message ?: "Could not load Live TV guide."
                    )
                }
            }
        }
    }

    fun toggleStarChannel(slug: String, name: String) {
        viewModelScope.launch {
            val current = prefs.starredLiveChannelsFlow.first()
            val add = slug !in current
            val updated = if (add) current + slug else current - slug
            prefs.setStarredLiveChannels(updated)
            if (session.token != null) {
                runCatching { api.starChannel(slug, add) }
            }
            showMessage(if (add) "Starred $name" else "Unstarred $name")
            if (_uiState.value.liveCategory == "starred") {
                loadLiveTv()
            }
        }
    }

    fun tuneLiveChannel(slot: LiveSlot) {
        val ch = slot.channel
        val apps = LiveLauncher.appsFor(appContext, ch.app)
        val app = apps.firstOrNull()
        if (app == null) {
            showMessage("${LiveLauncher.needed(ch.app)} is not installed on this device.")
            return
        }
        val opened = LiveLauncher.open(appContext, app, ch.number, ch.name)
        if (opened) {
            showMessage("Tuning ${ch.name}${ch.number?.let { " (CH $it)" }.orEmpty()}…")
        } else {
            showMessage("Could not open ${app.fallbackName}.")
        }
    }

    // ---- Pillar 1, 2, 3, 4 & 5: Watch Progress, Episode Details, Google TV Auth, Home Rails & 5-Source Importer ----

    private fun vseeRailId(listId: Int): String = "vsee_list_$listId"

    private fun formatRailSourceLabel(source: String, isVipList: Boolean, railId: String): String = when {
        railId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS ||
            source.equals(SyncedWatchlistEntity.SOURCE_SEASONAL, ignoreCase = true) -> "CURATED • SEASONAL"
        HomeRailConfigItem.isBuiltinRailId(railId) -> "CURATED"
        railId == "trakt_watchlist" -> "TRAKT WATCHLIST"
        isVipList || source.equals(SyncedWatchlistEntity.SOURCE_TRAKT_VIP, ignoreCase = true) -> "TRAKT VIP"
        source.equals(SyncedWatchlistEntity.SOURCE_TRAKT, ignoreCase = true) -> "TRAKT LIST"
        source.equals(SyncedWatchlistEntity.SOURCE_VSEEBOX, ignoreCase = true) || railId.startsWith("vsee_list_") -> "VSEEBOX"
        source.equals(SyncedWatchlistEntity.SOURCE_IMDB, ignoreCase = true) -> "IMDB IMPORT"
        source.equals(SyncedWatchlistEntity.SOURCE_LETTERBOXD, ignoreCase = true) -> "LETTERBOXD"
        source.equals(SyncedWatchlistEntity.SOURCE_CUSTOM, ignoreCase = true) -> "IMPORTED"
        else -> "LOCAL LIST"
    }

    private data class UnifiedListsSnapshot(
        val roomLists: List<SyncedWatchlistEntity>,
        val roomItems: List<SyncedWatchlistItemEntity>,
        val traktWatchlist: List<TraktResolvedCard>,
        val traktCustomLists: List<TraktResolvedList>,
        val vseeLists: List<EmberWatchList>,
        val vseeCardsMap: Map<Int, List<EmberCard>>,
        val builtinRailCards: Map<String, List<EmberCard>> = emptyMap(),
        val combinedWatchlists: List<CombinedWatchlistDefinition> = emptyList()
    )

    private data class RailCandidate(
        val railId: String,
        val name: String,
        val source: String,
        val sourceLabel: String,
        val isVipList: Boolean,
        val roomShowOnHome: Boolean,
        val roomHomeOrder: Int,
        val updatedAtMs: Long,
        val itemCount: Int,
        val cards: List<EmberCard>,
        val vseeListId: Int? = null,
        val isBuiltinCurated: Boolean = false
    )

    private data class HomeRailsComputedState(
        val sortedRoomLists: List<SyncedWatchlistEntity>,
        val combinedWatchlists: List<CombinedWatchlistDefinition>,
        val itemsByList: Map<String, List<SyncedWatchlistItemEntity>>,
        val unifiedWatchlists: List<UnifiedWatchlistSummary>,
        val unifiedCardsById: Map<String, List<EmberCard>>,
        val membershipByKey: Map<String, Set<String>>,
        val configs: List<HomeRailConfigItem>,
        val rails: List<EmberHomeWatchlistRail>,
        val vseeIdsToLoad: List<Int>,
        val builtinIdsToLoad: List<String>
    )

    private fun observeWatchProgressAndSyncedLists() {
        viewModelScope.launch {
            prefs.watchedThresholdFlow.collectLatest { threshold ->
                _uiState.update { it.copy(watchedThreshold = threshold) }
            }
        }
        viewModelScope.launch {
            prefs.activeProfileIdFlow.flatMapLatest { pid ->
                db.watchProgressDao().observeAllMovieProgressForProfile(pid)
            }.collectLatest { rows ->
                val activePid = _uiState.value.activeProfileId
                val progressMap = rows.associate { e ->
                    UserProfileEntity.unscopeKey(activePid, e.mediaKey) to (if (e.isWatched) 1f else e.progress.coerceIn(0f, 1f))
                }
                val watchedMap = rows.associate { e ->
                    UserProfileEntity.unscopeKey(activePid, e.mediaKey) to e.isWatched
                }
                _uiState.update {
                    it.copy(movieProgressMap = progressMap, movieWatchedMap = watchedMap)
                }
            }
        }
        viewModelScope.launch {
            db.tmdbPosterCacheDao().observeAll().collectLatest { entries ->
                val map = LinkedHashMap<String, String>(entries.size * 3)
                entries.forEach { e ->
                    val fullUrl = EmberCard.resolvePosterUrl(e.posterUrl, width = 342) ?: return@forEach
                    val normType = TmdbPosterCacheEntity.normalizeMediaType(e.mediaType)
                    map[TmdbPosterCacheEntity.buildKey(e.tmdbId, normType)] = fullUrl
                    map["$normType/${e.tmdbId}"] = fullUrl
                    if (e.imdbId.isNotBlank()) {
                        map[e.imdbId.trim().lowercase(Locale.US)] = fullUrl
                    }
                    resolvedPosterCache["$normType/${e.tmdbId}"] = fullUrl
                    resolvedPosterCache["${if (normType == "show") "tv" else "movie"}_${e.tmdbId}"] = fullUrl
                }
                roomPosterMapFlow.value = map
            }
        }
        // Single shared upstream Room observer for cached_media (deduplicates SQLite reads
        // and availability index construction across availability updates & unified lists).
        @OptIn(FlowPreview::class)
        val sharedCachedMediaFlow = db.dao().observeAllCachedMedia()
            .debounce(300L)
            .map { cachedRows ->
                cachedRows to VSeeBoxCatalogCrossReferencer.buildRoomAvailabilityIndex(cachedRows)
            }
            .flowOn(Dispatchers.Default)
            .shareIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                replay = 1
            )

        viewModelScope.launch {
            sharedCachedMediaFlow.collectLatest { (_, availabilityIndex) ->
                roomAvailabilityByCompositeKeyFlow.value = availabilityIndex
                val existingFullCatalog = builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_FULL_CATALOG].orEmpty()
                if (existingFullCatalog.isNotEmpty() && availabilityIndex.isNotEmpty()) {
                    val joined = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(
                        cards = existingFullCatalog,
                        availabilityIndex = availabilityIndex
                    )
                    if (joined != existingFullCatalog) {
                        builtinRailCardsFlow.update { it + (HomeRailConfigItem.BUILTIN_FULL_CATALOG to joined) }
                    }
                }
                _uiState.update { state ->
                    val updatedDiscover = if (state.discoverCategory == DiscoverCategory.FULL_CATALOG && state.discoverItems.isNotEmpty()) {
                        state.discoverItems.map { item ->
                            val joinedCard = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(
                                cards = listOf(item.card),
                                availabilityIndex = availabilityIndex
                            ).first()
                            if (joinedCard == item.card) item else item.copy(card = joinedCard)
                        }
                    } else {
                        state.discoverItems
                    }
                    state.copy(
                        roomVodAvailabilityKeys = availabilityIndex.keys,
                        discoverItems = updatedDiscover
                    )
                }
            }
        }

        // Reactive Continue Watching rail builder (Trakt Up Next + Room in-progress movies & TV shows)
        viewModelScope.launch {
            combine(
                traktUpNextFlow,
                prefs.activeProfileIdFlow.flatMapLatest { pid ->
                    db.watchProgressDao().observeAllMovieProgressForProfile(pid)
                },
                db.watchProgressDao().observeAllEpisodes(),
                prefs.activeProfileIdFlow.flatMapLatest { pid ->
                    db.syncedWatchlistDao().observeWatchlistItemsForProfile(pid)
                },
                vseeListCardsByIdFlow
            ) { upNextCards, movieRows, episodeRows, watchlistItems, vseeCardsMap ->
                ContinueWatchingInputs(
                    upNextCards = upNextCards,
                    movieRows = movieRows,
                    episodeRows = episodeRows,
                    watchlistItems = watchlistItems,
                    vseeCardsMap = vseeCardsMap
                )
            }.combine(traktPlaybackFlow) { inputs, playbackItems ->
                inputs.copy(traktPlaybackItems = playbackItems)
            }.combine(prefs.watchedThresholdFlow) { inputs, watchedThreshold ->
                val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                val knownCardsByMediaKey = LinkedHashMap<String, EmberCard>()
                fun registerKnownCard(card: EmberCard) {
                    val key = card.toProgressMediaKey()
                    val existing = knownCardsByMediaKey[key]
                    if (existing == null) {
                        knownCardsByMediaKey[key] = card
                    } else if (EmberCard.isPlaceholderTitle(existing.title) && !EmberCard.isPlaceholderTitle(card.title)) {
                        knownCardsByMediaKey[key] = existing.copy(
                            title = card.title,
                            poster = existing.poster?.takeIf { it.isNotBlank() } ?: card.poster,
                            year = existing.year ?: card.year,
                            genres = existing.genres.ifEmpty { card.genres }
                        )
                    } else if (existing.poster.isNullOrBlank() && !card.poster.isNullOrBlank()) {
                        knownCardsByMediaKey[key] = existing.copy(poster = card.poster)
                    }
                }
                _uiState.value.cards.forEach(::registerKnownCard)
                _uiState.value.discoverItems.forEach { registerKnownCard(it.card) }
                _uiState.value.homeWatchlistRails.forEach { rail -> rail.items.forEach(::registerKnownCard) }
                inputs.upNextCards.forEach { up -> up.emberCard?.let(::registerKnownCard) }
                inputs.vseeCardsMap.values.flatten().forEach(::registerKnownCard)
                inputs.watchlistItems.forEach { item ->
                    registerKnownCard(item.toEmberCard())
                }

                val roomEpisodesByShow = inputs.episodeRows.groupBy { it.showMediaKey }
                val collected = LinkedHashMap<String, ContinueWatchingRailItem>()

                // 1. PRIMARY: Room + Firestore in-progress Movies (partially watched > 0% and < 96% complete)
                inputs.movieRows
                    .filter { ContinueWatchingSorter.isMovieEligible(it.progress, it.isWatched) }
                    .forEach { movie ->
                        val existing = knownCardsByMediaKey[movie.mediaKey]
                        val movieCard = existing ?: EmberCard(
                            key = "movie/${if (movie.tmdbId > 0) movie.tmdbId else movie.mediaKey.removePrefix("movie_")}",
                            type = "movie",
                            title = movie.title.ifBlank { "In Progress Movie" },
                            year = movie.releaseDate?.take(4)?.toIntOrNull(),
                            runtime = movie.runtimeMinutes.takeIf { it > 0 },
                            poster = resolvedPosterCache[movie.mediaKey],
                            imdbId = movie.imdbId.takeIf { it.isNotBlank() }
                        )
                        val pct = kotlin.math.round(movie.progress.coerceIn(0f, 1f) * 100f).toInt().coerceIn(1, 95)
                        val mediaKey = movieCard.toProgressMediaKey()
                        if (!collected.containsKey(mediaKey)) {
                            collected[mediaKey] = ContinueWatchingRailItem(
                                card = movieCard,
                                badgeText = "$pct%",
                                subtitle = "Resume Movie",
                                progressFraction = movie.progress.coerceIn(0f, 1f),
                                unwatchedCount = 0,
                                lastActivityMs = movie.lastWatchedAtMs ?: movie.updatedAtMs,
                                traktId = movie.traktId
                            )
                        }
                    }

                // 2. PRIMARY: Room + Firestore in-progress TV Shows (deterministic forward Play Next resolution)
                roomEpisodesByShow
                    .forEach { (showKey, eps) ->
                        if (collected.containsKey(showKey)) return@forEach
                        val hasActivity = eps.any {
                            it.isWatched || it.progress >= ContinueWatchingSorter.MIN_PARTIAL_PROGRESS_FRACTION
                        }
                        if (!hasActivity) return@forEach
                        val airedUnwatched = eps
                            .filter { ep ->
                                !ep.isWatched &&
                                    WatchProgressRepository.isAiredAndAvailable(
                                        airDate = ep.airDate,
                                        isAvailable = ep.isAvailable,
                                        todayIso = todayIso
                                    )
                            }
                            .sortedWith(
                                compareBy<com.example.data.local.EpisodeWatchProgressEntity> { it.seasonNumber }
                                    .thenBy { it.episodeNumber }
                            )
                        val inProgressEp = eps
                            .filter { ep ->
                                !ep.isWatched &&
                                    ContinueWatchingSorter.isShowPartiallyWatched(ep.progress, watchedThreshold)
                            }
                            .maxByOrNull { it.lastWatchedAtMs ?: it.updatedAtMs }
                        val latestWatchedEp = eps
                            .filter { it.isWatched }
                            .sortedWith(
                                compareByDescending<com.example.data.local.EpisodeWatchProgressEntity> { it.seasonNumber }
                                    .thenByDescending { it.episodeNumber }
                            )
                            .firstOrNull()
                        val nextEp = inProgressEp
                            ?: watchProgressRepo.resolveNextEpisode(
                                episodes = eps,
                                currentSeason = latestWatchedEp?.seasonNumber ?: 0,
                                currentEpisode = latestWatchedEp?.episodeNumber ?: 0,
                                todayIso = todayIso
                            )
                            ?: return@forEach
                        val epProgress = if (inProgressEp != null) {
                            inProgressEp.progress.coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        if (!ContinueWatchingSorter.isShowEligible(epProgress, airedUnwatched.size, watchedThreshold)) {
                            return@forEach
                        }
                        val latestActivityMs = eps.maxOfOrNull { it.lastWatchedAtMs ?: it.updatedAtMs } ?: 0L
                        val existingCard = knownCardsByMediaKey[showKey]
                        val cachedMedia = if (existingCard == null || EmberCard.isPlaceholderTitle(existingCard.title)) {
                            runCatching { db.dao().getCachedMedia(showKey) }.getOrNull()
                        } else null
                        val resolvedShowTitle = EmberCard.resolveTvShowTitle(
                            name = existingCard?.title,
                            title = cachedMedia?.title,
                            fallback = "TV Show"
                        )
                        val showCard = existingCard?.copy(
                            title = resolvedShowTitle,
                            poster = existingCard.poster?.takeIf { it.isNotBlank() }
                                ?: cachedMedia?.posterUrl?.takeIf { it.isNotBlank() }
                                ?: resolvedPosterCache[showKey]
                        ) ?: EmberCard(
                            key = "show/${if (nextEp.showTmdbId > 0) nextEp.showTmdbId else showKey.removePrefix("tv_")}",
                            type = "show",
                            title = resolvedShowTitle,
                            year = cachedMedia?.releaseYear?.takeIf { it > 0 },
                            poster = cachedMedia?.posterUrl?.takeIf { it.isNotBlank() } ?: resolvedPosterCache[showKey],
                            imdbId = nextEp.showImdbId.takeIf { it.isNotBlank() }
                        )
                        collected[showKey] = ContinueWatchingRailItem(
                            card = showCard,
                            badgeText = com.example.ember.ui.EpisodeCodeFormatter.format(nextEp.seasonNumber, nextEp.episodeNumber),
                            subtitle = nextEp.title.trim().ifBlank { "Continue Watching" },
                            progressFraction = epProgress,
                            unwatchedCount = airedUnwatched.size,
                            lastActivityMs = latestActivityMs,
                            traktId = 0,
                            seasonNumber = nextEp.seasonNumber,
                            episodeNumber = nextEp.episodeNumber,
                            episodeTitle = nextEp.title.trim(),
                            episodeOverview = nextEp.overview.trim(),
                            episodeAirDate = nextEp.airDate.orEmpty().trim(),
                            episodeRuntimeMinutes = nextEp.runtimeMinutes.coerceAtLeast(0),
                            episodeStillUrl = nextEp.stillUrl.orEmpty()
                        )
                    }

                // 3. OPTIONAL ADDITIVE OVERLAY: Trakt Up Next & /sync/playback (ONLY when isTraktActive == true)
                if (_uiState.value.isTraktActive) {
                    inputs.upNextCards.forEachIndexed { idx, up ->
                        val u = up.upNext
                        val normalizedPoster = EmberCard.resolvePosterUrl(
                            up.posterUrl ?: up.emberCard?.poster ?: u.posterUrl,
                            width = 342
                        )
                        val baseCard = up.emberCard ?: EmberCard(
                            key = "show/${if (u.tmdbId > 0) u.tmdbId else u.traktId}",
                            type = "show",
                            title = u.title,
                            runtime = u.runtimeMinutes.takeIf { it > 0 },
                            poster = normalizedPoster,
                            imdb = u.tmdbRating.takeIf { it > 0.0 },
                            imdbId = u.imdbId.takeIf { it.isNotBlank() }
                        )
                        val card = baseCard.copy(
                            type = "show",
                            poster = normalizedPoster ?: baseCard.poster
                        )
                        val mediaKey = card.toProgressMediaKey()
                        val roomEps = roomEpisodesByShow[mediaKey].orEmpty()
                        val roomInProgress = roomEps
                            .filter { ep ->
                                !ep.isWatched &&
                                    ContinueWatchingSorter.isShowPartiallyWatched(ep.progress, watchedThreshold)
                            }
                            .maxByOrNull { it.lastWatchedAtMs ?: it.updatedAtMs }
                        val roomUnwatchedCount = roomEps.count { ep ->
                            !ep.isWatched &&
                                WatchProgressRepository.isAiredAndAvailable(
                                    airDate = ep.airDate,
                                    isAvailable = ep.isAvailable,
                                    todayIso = todayIso
                                )
                        }
                        val resolvedUnwatched = maxOf(u.unwatchedReleasedCount.coerceAtLeast(0), roomUnwatchedCount)
                        val resolvedProgress = roomInProgress?.progress?.coerceIn(0f, 1f) ?: 0f
                        val resolvedSeason = roomInProgress?.seasonNumber ?: u.seasonNumber
                        val resolvedEpisode = roomInProgress?.episodeNumber ?: u.episodeNumber
                        val resolvedEpTitle = roomInProgress?.title?.trim()?.takeIf { it.isNotBlank() }
                            ?: u.episodeTitle.trim().ifBlank { "Up Next" }
                        val latestRoomActivity = roomEps.maxOfOrNull { it.lastWatchedAtMs ?: it.updatedAtMs } ?: 0L
                        val activityMs = maxOf(latestRoomActivity, System.currentTimeMillis() - idx.toLong() * 1000L)
                        val prior = collected[mediaKey]
                        if (prior == null && ContinueWatchingSorter.isShowEligible(resolvedProgress, resolvedUnwatched, watchedThreshold)) {
                            collected[mediaKey] = ContinueWatchingRailItem(
                                card = card,
                                badgeText = "S$resolvedSeason E$resolvedEpisode",
                                subtitle = resolvedEpTitle,
                                progressFraction = resolvedProgress,
                                unwatchedCount = resolvedUnwatched,
                                lastActivityMs = activityMs,
                                traktId = u.traktId,
                                seasonNumber = resolvedSeason,
                                episodeNumber = resolvedEpisode,
                                episodeTitle = resolvedEpTitle,
                                episodeOverview = roomInProgress?.overview?.trim()?.takeIf { it.isNotBlank() }
                                    ?: u.episodeOverview.trim(),
                                episodeAirDate = roomInProgress?.airDate?.trim()?.takeIf { it.isNotBlank() }
                                    ?: u.airDate.trim(),
                                episodeRuntimeMinutes = (roomInProgress?.runtimeMinutes ?: u.runtimeMinutes).coerceAtLeast(0),
                                episodeStillUrl = roomInProgress?.stillUrl.orEmpty()
                            )
                        }
                    }

                    inputs.traktPlaybackItems.forEach { pb ->
                        val mediaKey = if (pb.isShow) {
                            if (pb.tmdbId > 0) "tv_${pb.tmdbId}" else "trakt_tv_${pb.traktId}"
                        } else {
                            if (pb.tmdbId > 0) "movie_${pb.tmdbId}" else "trakt_movie_${pb.traktId}"
                        }
                        val existingCard = knownCardsByMediaKey[mediaKey]
                        if (!pb.isShow) {
                            val isRoomWatched = inputs.movieRows.any { it.mediaKey == mediaKey && it.isWatched }
                            if (!ContinueWatchingSorter.isMovieEligible(pb.progress, isRoomWatched)) return@forEach
                            val movieCard = existingCard ?: EmberCard(
                                key = "movie/${if (pb.tmdbId > 0) pb.tmdbId else pb.traktId}",
                                type = "movie",
                                title = pb.title,
                                year = pb.year,
                                runtime = pb.runtimeMinutes.takeIf { it > 0 },
                                poster = resolvedPosterCache[mediaKey],
                                imdbId = pb.imdbId
                            )
                            val pct = kotlin.math.round(pb.progress.coerceIn(0f, 1f) * 100f).toInt().coerceIn(1, 95)
                            val prior = collected[mediaKey]
                            if (prior == null || pb.progress > prior.progressFraction || pb.pausedAtMs > prior.lastActivityMs) {
                                collected[mediaKey] = ContinueWatchingRailItem(
                                    card = movieCard,
                                    badgeText = "$pct%",
                                    subtitle = "Resume Movie • $pct%",
                                    progressFraction = maxOf(pb.progress, prior?.progressFraction ?: 0f).coerceIn(0f, 0.95f),
                                    unwatchedCount = 0,
                                    lastActivityMs = maxOf(pb.pausedAtMs, prior?.lastActivityMs ?: 0L),
                                    traktId = pb.traktId
                                )
                            }
                        } else {
                            if (!ContinueWatchingSorter.isShowPartiallyWatched(pb.progress, watchedThreshold)) return@forEach
                            val sNum = pb.seasonNumber ?: 1
                            val eNum = pb.episodeNumber ?: 1
                            val roomEps = roomEpisodesByShow[mediaKey].orEmpty()
                            val roomUnwatched = roomEps.count { ep ->
                                !ep.isWatched && WatchProgressRepository.isAiredAndAvailable(ep.airDate, ep.isAvailable, todayIso)
                            }
                            val roomMatchedEp = roomEps.firstOrNull { it.seasonNumber == sNum && it.episodeNumber == eNum }
                            val showCard = existingCard ?: collected[mediaKey]?.card ?: EmberCard(
                                key = "show/${if (pb.tmdbId > 0) pb.tmdbId else pb.traktId}",
                                type = "show",
                                title = pb.title,
                                year = pb.year,
                                runtime = pb.runtimeMinutes.takeIf { it > 0 },
                                poster = resolvedPosterCache[mediaKey],
                                imdbId = pb.imdbId
                            )
                            val prior = collected[mediaKey]
                            val pct = kotlin.math.round(pb.progress.coerceIn(0f, 1f) * 100f).toInt().coerceIn(1, 99)
                            val epTitle = pb.episodeTitle?.takeIf { it.isNotBlank() }
                                ?: roomMatchedEp?.title?.takeIf { it.isNotBlank() }
                                ?: "Episode $eNum"
                            if (prior == null || pb.pausedAtMs > prior.lastActivityMs || pb.progress > prior.progressFraction) {
                                collected[mediaKey] = ContinueWatchingRailItem(
                                    card = showCard,
                                    badgeText = "S$sNum E$eNum • $pct%",
                                    subtitle = epTitle,
                                    progressFraction = maxOf(pb.progress, prior?.progressFraction ?: 0f),
                                    unwatchedCount = maxOf(roomUnwatched, prior?.unwatchedCount ?: 0),
                                    lastActivityMs = maxOf(pb.pausedAtMs, prior?.lastActivityMs ?: 0L),
                                    traktId = pb.traktId.takeIf { it > 0 } ?: prior?.traktId ?: 0,
                                    seasonNumber = sNum,
                                    episodeNumber = eNum,
                                    episodeTitle = epTitle,
                                    episodeOverview = pb.episodeOverview?.takeIf { it.isNotBlank() }
                                        ?: roomMatchedEp?.overview.orEmpty(),
                                    episodeAirDate = pb.episodeAirDate?.takeIf { it.isNotBlank() }
                                        ?: roomMatchedEp?.airDate.orEmpty(),
                                    episodeRuntimeMinutes = pb.runtimeMinutes.coerceAtLeast(roomMatchedEp?.runtimeMinutes ?: 0),
                                    episodeStillUrl = roomMatchedEp?.stillUrl.orEmpty()
                                )
                            }
                        }
                    }
                }

                ContinueWatchingSorter.filterAndSort(
                    items = collected.values.toList(),
                    watchedThreshold = watchedThreshold
                )
            }.combine(prefs.dismissedContinueWatchingMapFlow) { items, dismissedMap ->
                val filtered = if (dismissedMap.isEmpty()) {
                    items
                } else {
                    items.filterNot { item ->
                        val mk = item.card.toProgressMediaKey()
                        val dismissedAt = dismissedMap[mk] ?: dismissedMap[item.card.key] ?: 0L
                        dismissedAt > 0L && item.lastActivityMs <= dismissedAt
                    }
                }
                filtered to dismissedMap.size
            }.combine(roomPosterMapFlow) { (items, dismissedCount), posterMap ->
                val withPosters = items.map { item ->
                    val updatedCard = applyCachedPoster(item.card, posterMap)
                    if (updatedCard != item.card) item.copy(card = updatedCard) else item
                }
                withPosters to dismissedCount
            }.collectLatest { (items, dismissedCount) ->
                _uiState.update {
                    it.copy(
                        continueWatchingItems = items,
                        dismissedContinueWatchingCount = dismissedCount
                    )
                }
                backfillMissingPosters(items.map { it.card })
            }
        }

        // Unified Customizable Home Screen Rails & Unified Watchlists pipeline
        // (Room + Trakt Watchlist/VIP + Watch on vSeeBox + Imported + Built-in Seasonal Picks & Hallmark)
        viewModelScope.launch {
            val activeScopeFlow = combine(
                prefs.activeProfileIdFlow,
                prefs.activeAccountEmailFlow
            ) { pid, email -> pid to com.example.data.repository.CanonicalSyncEngine.normalizeEmail(email) }
            val userListsFlow = combine(
                activeScopeFlow.flatMapLatest { (pid, email) ->
                    db.syncedWatchlistDao().observeWatchlistsForProfileAndEmail(pid, email)
                },
                activeScopeFlow.flatMapLatest { (pid, email) ->
                    db.syncedWatchlistDao().observeWatchlistItemsForProfileAndEmail(pid, email)
                },
                traktListsFlow,
                vseeListsFlow,
                vseeListCardsByIdFlow
            ) { roomLists, roomItems, traktPair, vseeLists, vseeCardsMap ->
                UnifiedListsSnapshot(
                    roomLists = roomLists,
                    roomItems = roomItems,
                    traktWatchlist = traktPair.first,
                    traktCustomLists = traktPair.second,
                    vseeLists = vseeLists,
                    vseeCardsMap = vseeCardsMap
                )
            }
            val localDataFlow = combine(
                userListsFlow,
                builtinRailCardsFlow,
                vseeCatalogCardsFlow,
                sharedCachedMediaFlow,
                prefs.combinedWatchlistsFlow
            ) { snap, builtinMap, catalogCards, cachedMediaAndIndex, combinedDefs ->
                Triple(
                    snap.copy(builtinRailCards = builtinMap, combinedWatchlists = combinedDefs),
                    catalogCards,
                    cachedMediaAndIndex
                )
            }
            combine(
                localDataFlow,
                prefs.enabledHomeRailIdsFlow,
                prefs.hasCustomHomeRailSelectionFlow,
                prefs.homeWatchlistOrderFlow,
                roomPosterMapFlow
            ) { localTriple, enabledRailIds, hasCustomSelection, customOrder, posterMap ->
                val snapshot = localTriple.first
                val catalogCards = localTriple.second
                val (cachedMedia, sharedAvailabilityIndex) = localTriple.third
                val allVseeCatalogCards = buildList {
                    addAll(catalogCards)
                    snapshot.vseeCardsMap.values.forEach { addAll(it) }
                }
                val vseeCatalogIndex = com.example.data.repository.VSeeBoxCatalogCrossReferencer.buildLocalVodCatalogIndex(
                    catalogCards = allVseeCatalogCards,
                    cachedMedia = cachedMedia
                )
                val todayIso = WatchProgressRepository.todayIsoDate()
                val itemsByList = snapshot.roomItems.groupBy { it.watchlistId }
                val canonicalEnabledRailIds = enabledRailIds
                    .map { HomeRailConfigItem.canonicalizeRailId(it) }
                    .toSet()
                val canonicalCustomOrder = customOrder
                    .map { HomeRailConfigItem.canonicalizeRailId(it) }
                    .distinct()
                val orderMap = canonicalCustomOrder.withIndex().associate { it.value to it.index }
                val roomAvailKeys = sharedAvailabilityIndex.keys

                val candidates = LinkedHashMap<String, RailCandidate>()
                val unifiedSummaries = LinkedHashMap<String, UnifiedWatchlistSummary>()
                val unifiedCardsById = LinkedHashMap<String, List<EmberCard>>()
                val coveredTraktIds = mutableSetOf<String>()

                // 1. All Room synced watchlists (Local, Imported, and synced Trakt Watchlist/Personal/VIP)
                snapshot.roomLists.forEach { wl ->
                    val isSeasonalList = wl.watchlistId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS ||
                        wl.source.equals(SyncedWatchlistEntity.SOURCE_SEASONAL, ignoreCase = true)
                    val cards = itemsByList[wl.watchlistId].orEmpty().map { entity ->
                        val baseCard = if (isSeasonalList) {
                            com.example.data.repository.SeasonalWatchlistMerger.toNormalizedEmberCard(entity)
                        } else {
                            entity.toEmberCard()
                        }
                        applyCachedPoster(baseCard, posterMap)
                    }
                    val traktFallbackCards = when {
                        cards.isNotEmpty() -> cards
                        wl.watchlistId == "trakt_watchlist" -> snapshot.traktWatchlist.map { applyCachedPoster(it.emberCard, posterMap) }
                        wl.traktListId.isNotBlank() -> snapshot.traktCustomLists
                            .firstOrNull { it.id == wl.traktListId }
                            ?.items?.map { applyCachedPoster(it.emberCard, posterMap) }.orEmpty()
                        else -> emptyList()
                    }
                    val cleanName = WatchlistNameSanitizer.clean(wl.name, fallback = "Watchlist")
                    if (wl.traktListId.isNotBlank()) coveredTraktIds.add(wl.traktListId)
                    candidates[wl.watchlistId] = RailCandidate(
                        railId = wl.watchlistId,
                        name = cleanName,
                        source = wl.source,
                        sourceLabel = formatRailSourceLabel(wl.source, wl.isVipList, wl.watchlistId),
                        isVipList = wl.isVipList,
                        roomShowOnHome = wl.showOnHome,
                        roomHomeOrder = wl.homeOrder,
                        updatedAtMs = wl.updatedAtMs,
                        itemCount = maxOf(wl.itemCount, traktFallbackCards.size),
                        cards = traktFallbackCards,
                        isBuiltinCurated = isSeasonalList
                    )
                    unifiedSummaries[wl.watchlistId] = UnifiedWatchlistSummary(
                        id = wl.watchlistId,
                        cleanName = cleanName,
                        rawName = wl.name,
                        itemCount = maxOf(wl.itemCount, traktFallbackCards.size),
                        source = wl.source,
                        isVseeBoxList = false,
                        traktSlug = wl.traktSlug,
                        isDeletable = wl.watchlistId != "trakt_watchlist" && !isSeasonalList
                    )
                    unifiedCardsById[wl.watchlistId] = traktFallbackCards
                }

                // 2. Live Trakt Watchlist (only when isTraktActive and not yet mirrored to Room)
                if ((_uiState.value.isTraktActive || snapshot.traktWatchlist.isNotEmpty()) &&
                    !candidates.containsKey("trakt_watchlist")
                ) {
                    val cards = snapshot.traktWatchlist.map { applyCachedPoster(it.emberCard, posterMap) }
                    val cleanName = WatchlistNameSanitizer.clean("Trakt Watchlist", fallback = "Watchlist")
                    candidates["trakt_watchlist"] = RailCandidate(
                        railId = "trakt_watchlist",
                        name = cleanName,
                        source = SyncedWatchlistEntity.SOURCE_TRAKT,
                        sourceLabel = "TRAKT WATCHLIST",
                        isVipList = false,
                        roomShowOnHome = false,
                        roomHomeOrder = 100,
                        updatedAtMs = 0L,
                        itemCount = cards.size,
                        cards = cards
                    )
                    unifiedSummaries["trakt_watchlist"] = UnifiedWatchlistSummary(
                        id = "trakt_watchlist",
                        cleanName = cleanName,
                        rawName = "Trakt Watchlist",
                        itemCount = cards.size,
                        source = SyncedWatchlistEntity.SOURCE_TRAKT,
                        isVseeBoxList = false,
                        isDeletable = false
                    )
                    unifiedCardsById["trakt_watchlist"] = cards
                }

                // 3. Live Trakt Personal / VIP Custom Lists (if not yet mirrored to Room)
                snapshot.traktCustomLists.forEachIndexed { idx, list ->
                    val railId = "trakt_list_${list.id}"
                    if (!candidates.containsKey(railId) && list.id !in coveredTraktIds) {
                        val isVip = _uiState.value.traktIsVip
                        val cards = list.items.map { applyCachedPoster(it.emberCard, posterMap) }
                        val cleanName = WatchlistNameSanitizer.clean(list.name, fallback = "List")
                        candidates[railId] = RailCandidate(
                            railId = railId,
                            name = cleanName,
                            source = if (isVip) SyncedWatchlistEntity.SOURCE_TRAKT_VIP else SyncedWatchlistEntity.SOURCE_TRAKT,
                            sourceLabel = if (isVip) "TRAKT VIP" else "TRAKT LIST",
                            isVipList = isVip,
                            roomShowOnHome = false,
                            roomHomeOrder = 110 + idx,
                            updatedAtMs = 0L,
                            itemCount = cards.size,
                            cards = cards
                        )
                        unifiedSummaries[railId] = UnifiedWatchlistSummary(
                            id = railId,
                            cleanName = cleanName,
                            rawName = list.name,
                            itemCount = cards.size,
                            source = if (isVip) SyncedWatchlistEntity.SOURCE_TRAKT_VIP else SyncedWatchlistEntity.SOURCE_TRAKT,
                            isVseeBoxList = false,
                            traktSlug = list.id,
                            isDeletable = true
                        )
                        unifiedCardsById[railId] = cards
                    }
                }

                // 4. Live Watch on vSeeBox Lists (merged seamlessly into Unified Watchlists with clean names)
                snapshot.vseeLists.forEachIndexed { idx, wl ->
                    val railId = vseeRailId(wl.id)
                    val cards = snapshot.vseeCardsMap[wl.id].orEmpty().map { applyCachedPoster(it, posterMap) }
                    val rawName = wl.name.ifBlank { "List #${wl.id}" }
                    val cleanName = WatchlistNameSanitizer.clean(rawName, fallback = "List #${wl.id}")
                    candidates[railId] = RailCandidate(
                        railId = railId,
                        name = cleanName,
                        source = SyncedWatchlistEntity.SOURCE_VSEEBOX,
                        sourceLabel = "VSEEBOX",
                        isVipList = false,
                        roomShowOnHome = false,
                        roomHomeOrder = 200 + idx,
                        updatedAtMs = 0L,
                        itemCount = maxOf(wl.items.size, cards.size),
                        cards = cards,
                        vseeListId = wl.id
                    )
                    unifiedSummaries[railId] = UnifiedWatchlistSummary(
                        id = railId,
                        cleanName = cleanName,
                        rawName = rawName,
                        itemCount = maxOf(wl.items.size, cards.size),
                        source = SyncedWatchlistEntity.SOURCE_VSEEBOX,
                        isVseeBoxList = true,
                        vseeListId = wl.id,
                        isDeletable = true
                    )
                    unifiedCardsById[railId] = cards
                }

                // 5. All 11 Nabo-style Built-in Curated Home Rails (plus optional Hallmark)
                // Cross-referenced live against vSeeBox Heat VOD / VOD Ultra catalog state
                val isKidsActive = _uiState.value.isKidsModeActive
                val hideCamActive = _uiState.value.filters.hideCam
                HomeRailConfigItem.ALL_BUILTIN_SPECS.forEach { spec ->
                    val isSeasonalRail = spec.railId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS
                    val existingRoomSeasonal = if (isSeasonalRail) {
                        candidates[spec.railId]
                    } else {
                        null
                    }
                    val liveBuiltinCards = snapshot.builtinRailCards[spec.railId].orEmpty()
                    val rawCards = if (existingRoomSeasonal != null && existingRoomSeasonal.cards.isNotEmpty()) {
                        if (liveBuiltinCards.size > existingRoomSeasonal.cards.size) {
                            // Keep manual/Room items first while surfacing the richer live seasonal pool
                            (existingRoomSeasonal.cards + liveBuiltinCards).distinctBy { it.key }
                        } else {
                            existingRoomSeasonal.cards
                        }
                    } else {
                        liveBuiltinCards
                    }
                    // Cross-reference against local Heat VOD / VOD Ultra catalog to attach badges
                    // without ever dropping seasonal titles that have no local VOD match.
                    val crossReferenced = com.example.data.repository.VSeeBoxCatalogCrossReferencer
                        .crossReferenceRail(
                            cards = rawCards.map { applyCachedPoster(it, posterMap) },
                            index = vseeCatalogIndex,
                            railId = spec.railId,
                            todayIso = todayIso
                        )
                    val isExemptWindow = com.example.data.repository.VSeeBoxCatalogCrossReferencer.isVodGateExemptRail(spec.railId)
                    val comingSoonFiltered = if (
                        spec.railId == HomeRailConfigItem.BUILTIN_COMING_SOON ||
                        spec.railId == HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES ||
                        spec.railId == HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS
                    ) {
                        val filtered = com.example.data.repository.VSeeBoxCatalogCrossReferencer.filterComingSoonCards(
                            cards = crossReferenced,
                            index = null,
                            todayIso = todayIso
                        )
                        com.example.data.remote.TmdbDebugLogger.logComingSoonFilter(
                            caller = "HomeRailPipeline(${spec.railId})",
                            rawCount = crossReferenced.size,
                            filteredCount = filtered.size,
                            keptUnfiltered = false
                        )
                        filtered
                    } else {
                        com.example.data.repository.VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailability(
                            cards = crossReferenced,
                            roomAvailabilityIndex = roomAvailabilityByCompositeKeyFlow.value,
                            index = vseeCatalogIndex,
                            isExemptWindow = isExemptWindow,
                            preserveUnmatchedWhenSparse = true,
                            minMatchedThreshold = MetadataRepository.DEFAULT_DISCOVER_LIMIT
                        ).also { gated ->
                            if (crossReferenced.isNotEmpty()) {
                                com.example.diagnostics.DebugLogBuffer.add(
                                    "CURATED_AUDIT",
                                    "HomeRail[${spec.railId}]: raw=${crossReferenced.size}, gated=${gated.size}, vodIndex=${vseeCatalogIndex.byKey.size}, tmdb=${_uiState.value.isTmdbConfigured}"
                                )
                            }
                        }
                    }
                    val camFiltered = if (isSeasonalRail && hideCamActive) {
                        comingSoonFiltered.filter { card ->
                            com.example.data.repository.CamVideoDetector.shouldInclude(
                                isCam = card.isCamRelease,
                                hideCamVideos = true
                            )
                        }
                    } else {
                        comingSoonFiltered
                    }
                    val enrichedCards = if (isKidsActive) {
                        camFiltered.filter { card ->
                            KidsContentFilter.isAllowedForKids(
                                certification = null,
                                genres = card.genres
                            )
                        }
                    } else {
                        camFiltered
                    }
                    if (isSeasonalRail && rawCards.isNotEmpty()) {
                        runCatching {
                            android.util.Log.d(
                                "SeasonalPicks",
                                "Home/Watchlist pipeline: raw=${rawCards.size}, crossRef=${crossReferenced.size}, " +
                                    "vodMatched=${crossReferenced.count { it.availableOnVseeBox }}, " +
                                    "postFilter=${enrichedCards.size} (hideCam=$hideCamActive, kidsMode=$isKidsActive)"
                            )
                        }
                    }
                    candidates[spec.railId] = RailCandidate(
                        railId = spec.railId,
                        name = spec.title,
                        source = if (isSeasonalRail) SyncedWatchlistEntity.SOURCE_SEASONAL else "curated",
                        sourceLabel = spec.sourceLabel,
                        isVipList = false,
                        roomShowOnHome = existingRoomSeasonal?.roomShowOnHome ?: spec.isDefaultEnabled,
                        roomHomeOrder = existingRoomSeasonal?.roomHomeOrder ?: spec.defaultOrder,
                        updatedAtMs = existingRoomSeasonal?.updatedAtMs ?: 0L,
                        itemCount = enrichedCards.size,
                        cards = enrichedCards,
                        isBuiltinCurated = true
                    )
                    // Surface Seasonal Picks as a first-class auto-refreshing watchlist in Lists/Watchlists as well as Home Rails
                    if (isSeasonalRail) {
                        unifiedSummaries[spec.railId] = UnifiedWatchlistSummary(
                            id = spec.railId,
                            cleanName = spec.title,
                            rawName = spec.title,
                            itemCount = enrichedCards.size,
                            source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                            isVseeBoxList = false,
                            isDeletable = false
                        )
                        unifiedCardsById[spec.railId] = enrichedCards
                    }
                }

                // 6. Persistent Combined Watchlists: dynamically merge & deduplicate member lists live
                val combinedVseeIdsToLoad = mutableListOf<Int>()
                snapshot.combinedWatchlists.forEachIndexed { idx, def ->
                    val cleanMembers = def.memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (cleanMembers.size < 2) return@forEachIndexed
                    val memberListsCards = cleanMembers.map { memberId ->
                        if (memberId.startsWith("vsee_list_")) {
                            val vId = memberId.removePrefix("vsee_list_").toIntOrNull()
                            if (vId != null && unifiedCardsById[memberId].isNullOrEmpty()) {
                                combinedVseeIdsToLoad.add(vId)
                            }
                        }
                        unifiedCardsById[memberId].orEmpty()
                    }
                    val mergedCards = CombinedWatchlistEngine.mergeAndDeduplicate(memberListsCards)
                    val cleanName = WatchlistNameSanitizer.clean(def.name, fallback = "Combined Watchlist")
                    val resolvedDefault = CombinedWatchlistEngine.resolveTargetSourceListId(
                        definition = def,
                        availableListIds = unifiedSummaries.keys
                    ) ?: cleanMembers.first()

                    val namesById = unifiedSummaries.mapValues { it.value.cleanName }
                    val provenanceLabel = CombinedWatchlistEngine.formatProvenanceLabel(
                        memberListIds = cleanMembers,
                        namesById = namesById,
                        defaultSourceListId = resolvedDefault
                    )

                    candidates[def.id] = RailCandidate(
                        railId = def.id,
                        name = cleanName,
                        source = CombinedWatchlistDefinition.SOURCE_COMBINED,
                        sourceLabel = provenanceLabel,
                        isVipList = false,
                        roomShowOnHome = def.showOnHome,
                        roomHomeOrder = 40 + idx,
                        updatedAtMs = def.updatedAtMs,
                        itemCount = mergedCards.size,
                        cards = mergedCards,
                        isBuiltinCurated = false
                    )
                    unifiedSummaries[def.id] = UnifiedWatchlistSummary(
                        id = def.id,
                        cleanName = cleanName,
                        rawName = def.name,
                        itemCount = mergedCards.size,
                        source = CombinedWatchlistDefinition.SOURCE_COMBINED,
                        isVseeBoxList = false,
                        isDeletable = true,
                        isCombined = true,
                        memberListIds = cleanMembers,
                        defaultSourceListId = resolvedDefault
                    )
                    unifiedCardsById[def.id] = mergedCards
                }

                val homeEligibleCandidates = candidates.values
                    .filter { HomeRailConfigItem.isHomeEligibleRailId(it.railId) }

                val enabledCandidates = homeEligibleCandidates
                    .filter { c ->
                        if (hasCustomSelection) c.railId in canonicalEnabledRailIds
                        else c.roomShowOnHome || c.railId in canonicalEnabledRailIds
                    }
                    .sortedWith(
                        compareBy<RailCandidate> { orderMap[it.railId] ?: Int.MAX_VALUE }
                            .thenBy { it.roomHomeOrder }
                            .thenByDescending { it.updatedAtMs }
                            .thenBy { it.name.lowercase(Locale.US) }
                    )

                val disabledCandidates = homeEligibleCandidates
                    .filter { c -> enabledCandidates.none { it.railId == c.railId } }
                    .sortedWith(
                        compareBy<RailCandidate> { orderMap[it.railId] ?: Int.MAX_VALUE }
                            .thenBy { it.roomHomeOrder }
                            .thenBy { it.name.lowercase(Locale.US) }
                    )

                val configs = buildList {
                    enabledCandidates.forEachIndexed { idx, c ->
                        add(
                            HomeRailConfigItem(
                                railId = c.railId,
                                name = c.name,
                                source = c.source,
                                sourceLabel = c.sourceLabel,
                                itemCount = c.itemCount,
                                isVipList = c.isVipList,
                                isEnabled = true,
                                sortOrder = idx,
                                isBuiltinCurated = c.isBuiltinCurated
                            )
                        )
                    }
                    disabledCandidates.forEachIndexed { idx, c ->
                        add(
                            HomeRailConfigItem(
                                railId = c.railId,
                                name = c.name,
                                source = c.source,
                                sourceLabel = c.sourceLabel,
                                itemCount = c.itemCount,
                                isVipList = c.isVipList,
                                isEnabled = false,
                                sortOrder = enabledCandidates.size + idx,
                                isBuiltinCurated = c.isBuiltinCurated
                            )
                        )
                    }
                }

                val vseeIdsToLoad = (
                    enabledCandidates.mapNotNull { c ->
                        if (c.vseeListId != null && c.cards.isEmpty()) c.vseeListId else null
                    } + combinedVseeIdsToLoad
                ).distinct()
                val builtinIdsToLoad = enabledCandidates.mapNotNull { c ->
                    if (c.isBuiltinCurated && c.cards.isEmpty()) c.railId else null
                }

                val rails = enabledCandidates.mapIndexedNotNull { idx, c ->
                    if (c.cards.isEmpty() && !c.isBuiltinCurated) null
                    else EmberHomeWatchlistRail(
                        watchlistId = c.railId,
                        name = c.name,
                        source = c.source,
                        isVipList = c.isVipList,
                        showOnHome = true,
                        homeOrder = idx,
                        items = c.cards,
                        isBuiltinCurated = c.isBuiltinCurated
                    )
                }

                val sortedRoomLists = snapshot.roomLists.sortedWith(
                    compareBy<SyncedWatchlistEntity> { orderMap[it.watchlistId] ?: Int.MAX_VALUE }
                        .thenBy { it.homeOrder }
                        .thenByDescending { it.updatedAtMs }
                )

                val sortedUnified = unifiedSummaries.values.sortedWith(
                    compareBy<UnifiedWatchlistSummary> { orderMap[it.id] ?: Int.MAX_VALUE }
                        .thenBy { it.cleanName.lowercase(Locale.US) }
                )

                val membership = LinkedHashMap<String, MutableSet<String>>()
                unifiedCardsById.forEach { (wlId, cards) ->
                    cards.forEach { c ->
                        membership.getOrPut(c.toProgressMediaKey()) { LinkedHashSet() }.add(wlId)
                        membership.getOrPut(c.key) { LinkedHashSet() }.add(wlId)
                    }
                }
                snapshot.vseeLists.forEach { wl ->
                    val wlId = vseeRailId(wl.id)
                    wl.items.forEach { rawKey ->
                        membership.getOrPut(rawKey) { LinkedHashSet() }.add(wlId)
                        val normalized = when {
                            rawKey.startsWith("show/") -> "tv_${rawKey.removePrefix("show/")}"
                            rawKey.startsWith("movie/") -> "movie_${rawKey.removePrefix("movie/")}"
                            else -> rawKey
                        }
                        membership.getOrPut(normalized) { LinkedHashSet() }.add(wlId)
                    }
                }

                HomeRailsComputedState(
                    sortedRoomLists = sortedRoomLists,
                    combinedWatchlists = snapshot.combinedWatchlists,
                    itemsByList = itemsByList,
                    unifiedWatchlists = sortedUnified,
                    unifiedCardsById = unifiedCardsById,
                    membershipByKey = membership.mapValues { it.value.toSet() },
                    configs = configs,
                    rails = rails,
                    vseeIdsToLoad = vseeIdsToLoad,
                    builtinIdsToLoad = builtinIdsToLoad
                )
            }.collectLatest { computed ->
                computed.vseeIdsToLoad.forEach { ensureVseeListCardsLoaded(it) }
                computed.builtinIdsToLoad.forEach { ensureBuiltinRailLoaded(it) }
                val posterMap = roomPosterMapFlow.value
                var selectedCardsForBackfill: List<EmberCard> = emptyList()
                var selectedVseeIdToEnsure: Int? = null
                _uiState.update { state ->
                    val currentSel = state.selectedSyncedWatchlistId
                        ?.takeIf { id -> computed.sortedRoomLists.any { it.watchlistId == id } }
                        ?: computed.sortedRoomLists.firstOrNull()?.watchlistId
                    val selectedCards = currentSel?.let {
                        computed.itemsByList[it].orEmpty().map { item -> applyCachedPoster(item.toEmberCard(), posterMap) }
                    } ?: emptyList()

                    val currentUnifiedSel = state.selectedUnifiedWatchlistId
                        ?.takeIf { id -> computed.unifiedWatchlists.any { it.id == id } }
                        ?: computed.unifiedWatchlists.firstOrNull()?.id
                    val selectedUnifiedEntry = computed.unifiedWatchlists.firstOrNull { it.id == currentUnifiedSel }
                    val selectedUnifiedCards = currentUnifiedSel?.let {
                        computed.unifiedCardsById[it].orEmpty()
                    } ?: emptyList()
                    if (selectedUnifiedEntry?.vseeListId != null && selectedUnifiedCards.isEmpty()) {
                        selectedVseeIdToEnsure = selectedUnifiedEntry.vseeListId
                    }
                    selectedCardsForBackfill = (selectedCards + selectedUnifiedCards).distinctBy { it.key }

                    state.copy(
                        syncedWatchlists = computed.sortedRoomLists,
                        combinedWatchlists = computed.combinedWatchlists,
                        unifiedWatchlists = computed.unifiedWatchlists,
                        selectedUnifiedWatchlistId = currentUnifiedSel,
                        selectedUnifiedWatchlistCards = selectedUnifiedCards,
                        homeRailConfigs = computed.configs,
                        homeWatchlistRails = computed.rails,
                        selectedSyncedWatchlistId = currentSel,
                        selectedSyncedWatchlistCards = selectedCards,
                        watchlistMembershipByKey = computed.membershipByKey
                    )
                }
                selectedVseeIdToEnsure?.let { ensureVseeListCardsLoaded(it) }
                // Trigger reactive background TMDB poster lookup for ALL watchlist & rail items missing artwork
                val railCards = computed.rails.flatMap { it.items }
                val combinedWatchlistCards = (railCards + selectedCardsForBackfill).distinctBy { it.key }
                if (combinedWatchlistCards.isNotEmpty()) {
                    backfillMissingPosters(combinedWatchlistCards)
                    if (hasActiveStreamingServiceFilter()) {
                        hydrateMissingStreamingServicesForActiveLists(extraCards = combinedWatchlistCards)
                    }
                }
            }
        }
    }

    private fun ensureBuiltinRailLoaded(rawRailId: String, forceRefresh: Boolean = false) {
        val railId = HomeRailConfigItem.canonicalizeRailId(rawRailId)
        if (!HomeRailConfigItem.isBuiltinRailId(railId)) return
        if (railId == HomeRailConfigItem.BUILTIN_FULL_CATALOG) {
            if (!forceRefresh && railId in builtinRailAttemptedIds && fullCatalogLoadJob?.isActive == true) return
            fullCatalogLoadJob?.cancel()
            builtinRailAttemptedIds.add(railId)
            val requestedMediaType = _uiState.value.activeMediaTypeKey
            val hideCam = _uiState.value.filters.hideCam
            fullCatalogLoadJob = viewModelScope.launch {
                val rawFullCatalogCards = fetchFullCatalogCards(
                    mediaType = requestedMediaType,
                    hideCam = hideCam,
                    forceRefresh = forceRefresh
                )
                if (_uiState.value.activeMediaTypeKey != requestedMediaType) return@launch
                val fullCatalogCards = metadataRepo.filterEnglishAudioCards(
                    cards = rawFullCatalogCards,
                    caller = "ensureBuiltinRailLoaded($railId,$requestedMediaType)"
                )
                if (fullCatalogCards.isNotEmpty()) {
                    builtinRailCardsFlow.update { it + (railId to fullCatalogCards) }
                    backfillMissingPosters(fullCatalogCards)
                } else {
                    builtinRailAttemptedIds.remove(railId)
                }
            }
            return
        }
        if (!forceRefresh && railId in builtinRailAttemptedIds) return
        if (!builtinRailLoadingIds.add(railId)) return
        builtinRailAttemptedIds.add(railId)
        viewModelScope.launch {
            try {
                val hideCam = _uiState.value.filters.hideCam
                val watchedKeys = _uiState.value.watchedMediaKeys()

                val recommendationSeeds = if (railId == HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU) {
                    buildRecommendationSeeds()
                } else emptyList()

                val traktActive = _uiState.value.isTraktActive
                val traktRecCards = if (railId == HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU && traktActive) {
                    runCatching { traktHub.fetchPersonalRecommendations(limit = 30) }
                        .getOrDefault(emptyList())
                        .map { traktItemToEmberCard(it) }
                        .filterNot { it.toProgressMediaKey() in watchedKeys || it.key in watchedKeys }
                } else emptyList()

                val traktPopMovies = if (
                    (railId == HomeRailConfigItem.BUILTIN_POPULAR_NOW || railId == HomeRailConfigItem.BUILTIN_POPULAR_MOVIES) && traktActive
                ) {
                    runCatching { traktHub.fetchPopularMovies(limit = 20) }
                        .getOrDefault(emptyList())
                        .map { traktItemToEmberCard(it) }
                } else emptyList()

                val traktPopShows = if (
                    (railId == HomeRailConfigItem.BUILTIN_POPULAR_NOW || railId == HomeRailConfigItem.BUILTIN_POPULAR_TV) && traktActive
                ) {
                    runCatching { traktHub.fetchPopularShows(limit = 20) }
                        .getOrDefault(emptyList())
                        .map { traktItemToEmberCard(it) }
                } else emptyList()

                val catalogPool = buildList {
                    addAll(vseeCatalogCardsFlow.value)
                    addAll(_uiState.value.cards)
                }.distinctBy { it.key }
                val catalogNewCards = if (railId == HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE) {
                    catalogPool.take(40)
                } else emptyList()

                val localVodIndex = buildLocalVodCatalogIndex(catalogPool)
                val todayIso = WatchProgressRepository.todayIsoDate()
                if (railId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS) {
                    val activeProfile = _uiState.value.activeProfileId
                        .ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                    val refreshResult = withContext(Dispatchers.IO) {
                        seasonalWatchlistRepo.refreshSeasonalWatchlist(
                            todayIso = todayIso,
                            hideCam = hideCam,
                            profileId = activeProfile,
                            limit = MetadataRepository.DEFAULT_SEASONAL_LIMIT
                        )
                    }
                    _uiState.update { it.copy(activeSeasonalHoliday = refreshResult.holiday) }
                    // Attach Heat VOD / VOD Ultra availability badges without dropping unmatched seasonal items
                    val crossReferenced = refreshResult.cards.map { base ->
                        com.example.data.repository.VSeeBoxCatalogCrossReferencer.crossReferenceCard(
                            card = base,
                            index = localVodIndex,
                            railId = railId,
                            todayIso = todayIso
                        )
                    }
                    val kidsActive = _uiState.value.isKidsModeActive
                    val preAudioSeasonalCards = crossReferenced.filter { card ->
                        (!hideCam || !card.isCamRelease) &&
                            (!kidsActive || KidsContentFilter.isAllowedForKids(certification = null, genres = card.genres))
                    }
                    val seasonalCards = metadataRepo.filterEnglishAudioCards(
                        cards = preAudioSeasonalCards,
                        caller = "ensureBuiltinRailLoaded($railId)"
                    )
                    runCatching {
                        android.util.Log.d(
                            "SeasonalPicks",
                            "ensureBuiltinRailLoaded[${refreshResult.seasonKey}]: raw=${refreshResult.cards.size}, " +
                                "vodMatched=${crossReferenced.count { it.availableOnVseeBox }}, " +
                                "postFilter=${seasonalCards.size} (hideCam=$hideCam, kidsMode=$kidsActive)"
                        )
                    }
                    if (seasonalCards.isNotEmpty()) {
                        builtinRailCardsFlow.update { it + (railId to seasonalCards) }
                        backfillMissingPosters(seasonalCards)
                    } else {
                        builtinRailAttemptedIds.remove(railId)
                    }
                    return@launch
                }

                val curated = metadataRepo.fetchCuratedHomeRail(
                    railId = railId,
                    hideCam = hideCam,
                    watchHistory = recommendationSeeds,
                    geminiProvider = geminiRecommendationEngine,
                    traktRecommendations = traktRecCards,
                    traktPopularMovies = traktPopMovies,
                    traktPopularShows = traktPopShows,
                    catalogNewCards = catalogNewCards,
                    catalogFallbackCards = catalogPool,
                    excludedCatalogIndex = localVodIndex,
                    excludedWatchedKeys = watchedKeys,
                    todayIso = todayIso,
                    limit = if (railId == HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU) {
                        MetadataRepository.RECOMMENDED_DISCOVER_LIMIT
                    } else {
                        MetadataRepository.DEFAULT_DISCOVER_LIMIT
                    }
                )

                val mappedCards = curated.map { item ->
                    val base = item.card.copy(
                        releaseDate = item.releaseDate.takeIf { it.isNotBlank() } ?: item.card.releaseDate,
                        trailerKey = item.youtubeTrailerKey ?: item.card.trailerKey,
                        imdbId = item.imdbId.takeIf { it.isNotBlank() } ?: item.card.imdbId,
                        isCam = item.isCam || item.card.isCamRelease,
                        showStatus = item.showStatus.takeIf { it.isNotBlank() } ?: item.card.showStatus
                    )
                    com.example.data.repository.VSeeBoxCatalogCrossReferencer.crossReferenceCard(
                        card = base,
                        index = localVodIndex,
                        railId = railId,
                        todayIso = todayIso
                    )
                }
                val resolvedCards = if (
                    railId == HomeRailConfigItem.BUILTIN_COMING_SOON ||
                    railId == HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES ||
                    railId == HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS
                ) {
                    val filtered = com.example.data.repository.VSeeBoxCatalogCrossReferencer.filterComingSoonCards(
                        cards = mappedCards,
                        index = localVodIndex,
                        todayIso = todayIso
                    )
                    com.example.data.remote.TmdbDebugLogger.logComingSoonFilter(
                        caller = "ensureBuiltinRailLoaded($railId)",
                        rawCount = mappedCards.size,
                        filteredCount = filtered.size,
                        keptUnfiltered = false,
                        retainedCacheCount = 0
                    )
                    filtered
                } else {
                    mappedCards
                }

                if (resolvedCards.isNotEmpty()) {
                    builtinRailCardsFlow.update { it + (railId to resolvedCards) }
                    backfillMissingPosters(resolvedCards)
                } else {
                    // Allow retry once TMDB/catalog initializes
                    builtinRailAttemptedIds.remove(railId)
                }
            } finally {
                builtinRailLoadingIds.remove(railId)
            }
        }
    }

    private suspend fun buildLocalVodCatalogIndex(
        extraCatalogCards: List<EmberCard> = emptyList()
    ): com.example.data.repository.VSeeBoxCatalogCrossReferencer.CatalogIndex {
        val combinedCards = buildList {
            addAll(vseeCatalogCardsFlow.value)
            addAll(_uiState.value.cards)
            addAll(extraCatalogCards)
        }.distinctBy { it.key }
        val cachedMedia = runCatching {
            withContext(Dispatchers.IO) { db.dao().searchCachedMedia("") }
        }.getOrDefault(emptyList())
        return com.example.data.repository.VSeeBoxCatalogCrossReferencer.buildLocalVodCatalogIndex(
            catalogCards = combinedCards,
            cachedMedia = cachedMedia
        )
    }

    private fun traktItemToEmberCard(item: TraktMediaItem): EmberCard {
        val kind = if (item.isShow) "show" else "movie"
        val idPart = if (item.tmdbId > 0) item.tmdbId.toString() else "trakt_${item.traktId}"
        val cachedPoster = if (item.tmdbId > 0) {
            roomPosterMapFlow.value[TmdbPosterCacheEntity.buildKey(item.tmdbId, kind)]
        } else null
        return EmberCard(
            key = "$kind/$idPart",
            type = kind,
            title = item.title,
            year = item.year?.takeIf { it > 1900 },
            poster = cachedPoster,
            imdb = item.rating?.takeIf { it > 0.0 },
            genres = item.genres,
            imdbId = item.imdbId?.takeIf { it.isNotBlank() },
            isCam = item.isCam
        )
    }

    fun resetHomeRailsToDefaults() {
        viewModelScope.launch {
            val defaultEnabled = HomeRailConfigItem.DEFAULT_ENABLED_CURATED_RAIL_IDS
            val allOtherIds = _uiState.value.homeRailConfigs
                .map { it.railId }
                .filter { it !in defaultEnabled }
            val fullOrder = (defaultEnabled + allOtherIds).distinct()
            prefs.setEnabledHomeRailIds(defaultEnabled)
            prefs.setHomeWatchlistOrder(fullOrder)
            defaultEnabled.forEach { ensureBuiltinRailLoaded(it, forceRefresh = false) }
            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.updateHomePreferences(
                        homeWatchlistIdsJson = UserPreferencesDataStore.encodeIdListJson(defaultEnabled),
                        homeWatchlistOrderJson = UserPreferencesDataStore.encodeIdListJson(fullOrder),
                        watchedThreshold = _uiState.value.watchedThreshold
                    )
                }
            }
            showMessage("Restored all 11 curated Home screen rails")
        }
    }

    fun setWatchedThreshold(threshold: Float) {
        viewModelScope.launch {
            prefs.setWatchedThreshold(threshold)
            val clamped = threshold.coerceIn(
                UserPreferencesDataStore.MIN_WATCHED_THRESHOLD,
                UserPreferencesDataStore.MAX_WATCHED_THRESHOLD
            )
            _uiState.update { it.copy(watchedThreshold = clamped) }
            if (isFirebaseSignedIn()) {
                runCatching {
                    val enabled = prefs.getEnabledHomeRailIds()
                    val order = prefs.getHomeWatchlistOrder()
                    firestoreRepo?.updateHomePreferences(
                        homeWatchlistIdsJson = UserPreferencesDataStore.encodeIdListJson(enabled),
                        homeWatchlistOrderJson = UserPreferencesDataStore.encodeIdListJson(order),
                        watchedThreshold = clamped
                    )
                }
            }
            showMessage("Auto-watched threshold set to ${(clamped * 100).toInt()}%")
        }
    }

    private fun applyCachedPoster(card: EmberCard, posterMap: Map<String, String>): EmberCard {
        val direct = EmberCard.resolvePosterUrl(card.poster, width = 342)
        if (!direct.isNullOrBlank()) {
            return if (direct == card.poster) card else card.copy(poster = direct)
        }
        val tmdbCacheKey = if (card.tmdbId > 0) {
            TmdbPosterCacheEntity.buildKey(card.tmdbId, card.kind)
        } else null
        val imdbKey = card.imdbId?.trim()?.lowercase(Locale.US)?.takeIf { it.startsWith("tt") }
        val cached = posterMap[card.key]
            ?: tmdbCacheKey?.let { posterMap[it] }
            ?: imdbKey?.let { posterMap[it] }
            ?: resolvedPosterCache[card.key]
            ?: resolvedPosterCache[card.toProgressMediaKey()]
        return if (!cached.isNullOrBlank()) card.copy(poster = cached) else card
    }

    private fun backfillMissingPosters(cards: List<EmberCard>) {
        if (_uiState.value.activeCard != null) return
        val toFetch = mutableListOf<EmberCard>()
        val roomPosterSnapshot = roomPosterMapFlow.value
        synchronized(inFlightPosterKeys) {
            cards.forEach { card ->
                if (toFetch.size >= 12) return@forEach
                val progressKey = card.toProgressMediaKey()
                val tmdbKey = if (card.tmdbId > 0) {
                    TmdbPosterCacheEntity.buildKey(card.tmdbId, card.kind)
                } else null
                val alreadyHasPoster = EmberCard.resolvePosterUrl(card.poster, width = 342) != null ||
                    !resolvedPosterCache[card.key].isNullOrBlank() ||
                    !resolvedPosterCache[progressKey].isNullOrBlank() ||
                    !roomPosterSnapshot[card.key].isNullOrBlank() ||
                    (tmdbKey != null && !roomPosterSnapshot[tmdbKey].isNullOrBlank())
                if (alreadyHasPoster) return@forEach
                val canLookup = card.tmdbId > 0 || !card.imdbId.isNullOrBlank() || card.title.isNotBlank()
                if (!canLookup) return@forEach
                if (card.key !in inFlightPosterKeys && card.key !in attemptedNoArtworkKeys) {
                    inFlightPosterKeys.add(card.key)
                    toFetch.add(card)
                }
            }
        }
        if (toFetch.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val resolvedByCardKey = java.util.concurrent.ConcurrentHashMap<String, String>()
                coroutineScope {
                    toFetch.map { card ->
                        async {
                            posterBackfillSemaphore.withPermit {
                                val resolved = runCatching {
                                    metadataRepo.resolveAndCachePoster(
                                        tmdbId = card.tmdbId,
                                        isShow = card.isShow,
                                        imdbId = card.imdbId.orEmpty(),
                                        title = card.title,
                                        year = card.year
                                    )
                                }.getOrNull()

                                val fallbackUrl = if (resolved == null && card.tmdbId > 0) {
                                    api.fetchTmdbPoster(card.isShow, card.tmdbId)?.also { url ->
                                        metadataRepo.cachePoster(
                                            tmdbId = card.tmdbId,
                                            mediaType = card.kind,
                                            imdbId = card.imdbId.orEmpty(),
                                            posterUrl = url
                                        )
                                    }
                                } else null

                                val finalUrl = resolved?.posterUrl ?: fallbackUrl
                                val finalTmdbId = resolved?.tmdbId?.takeIf { it > 0 } ?: card.tmdbId
                                if (!finalUrl.isNullOrBlank()) {
                                    resolvedByCardKey[card.key] = finalUrl
                                    resolvedPosterCache[card.key] = finalUrl
                                    resolvedPosterCache[card.toProgressMediaKey()] = finalUrl
                                    runCatching {
                                        db.syncedWatchlistDao().updatePosterForMediaKey(
                                            mediaKey = card.toProgressMediaKey(),
                                            posterUrl = finalUrl,
                                            tmdbId = finalTmdbId
                                        )
                                        if (finalTmdbId > 0) {
                                            db.syncedWatchlistDao().updatePosterForTmdb(
                                                tmdbId = finalTmdbId,
                                                mediaType = card.kind,
                                                posterUrl = finalUrl
                                            )
                                        }
                                    }
                                } else {
                                    synchronized(inFlightPosterKeys) {
                                        attemptedNoArtworkKeys.add(card.key)
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }

                if (resolvedByCardKey.isEmpty()) return@launch
                val map = resolvedByCardKey.toMap()

                // Reactively patch vSeeBox list cache so pinned vSeeBox rails update immediately
                vseeListCardsByIdFlow.update { currentMap ->
                    currentMap.mapValues { (_, listCards) ->
                        listCards.map { c -> map[c.key]?.let { c.copy(poster = it) } ?: c }
                    }
                }

                // Reactively patch all UI state collections so posters pop in automatically everywhere
                _uiState.update { state ->
                    val updatedCards = state.cards.map { c -> map[c.key]?.let { c.copy(poster = it) } ?: c }
                    val updatedRails = state.homeWatchlistRails.map { rail ->
                        rail.copy(items = rail.items.map { c -> map[c.key]?.let { c.copy(poster = it) } ?: c })
                    }
                    val updatedSelected = state.selectedSyncedWatchlistCards.map { c ->
                        map[c.key]?.let { c.copy(poster = it) } ?: c
                    }
                    val updatedCw = state.continueWatchingItems.map { cw ->
                        map[cw.card.key]?.let { cw.copy(card = cw.card.copy(poster = it)) } ?: cw
                    }
                    val updatedVseeCards = state.vseeListCards.map { c ->
                        map[c.key]?.let { c.copy(poster = it) } ?: c
                    }
                    val updatedTraktWl = state.traktWatchlist.map { tc ->
                        val url = map[tc.emberCard.key]
                        if (url != null) tc.copy(emberCard = tc.emberCard.copy(poster = url), posterUrl = url) else tc
                    }
                    val updatedTraktLists = state.traktCustomLists.map { list ->
                        list.copy(
                            items = list.items.map { tc ->
                                val url = map[tc.emberCard.key]
                                if (url != null) tc.copy(emberCard = tc.emberCard.copy(poster = url), posterUrl = url) else tc
                            }
                        )
                    }
                    val updatedDiscoverItems = state.discoverItems.map { item ->
                        map[item.card.key]?.let { url ->
                            item.copy(card = item.card.copy(poster = url))
                        } ?: item
                    }
                    val updatedCuratedSupplement = state.curatedSupplementItems.map { item ->
                        map[item.card.key]?.let { url ->
                            item.copy(card = item.card.copy(poster = url))
                        } ?: item
                    }
                    val updatedFocusedDiscover = state.focusedDiscoverItem?.let { item ->
                        map[item.card.key]?.let { url ->
                            item.copy(card = item.card.copy(poster = url))
                        } ?: item
                    }
                    val updatedDiscoverHero = state.focusedDiscoverHero?.let { hero ->
                        val url = map[hero.cardKey]
                        if (url != null && hero.posterUrl.isNullOrBlank()) hero.copy(posterUrl = url) else hero
                    }
                    val updatedFocused = state.focusedHomeCard?.let { fc ->
                        map[fc.key]?.let { fc.copy(poster = it) } ?: fc
                    }
                    val updatedHero = state.focusedHomeHero?.let { hero ->
                        val url = map[hero.cardKey]
                        if (url != null && hero.posterUrl.isNullOrBlank()) hero.copy(posterUrl = url) else hero
                    }
                    state.copy(
                        cards = updatedCards,
                        homeWatchlistRails = updatedRails,
                        selectedSyncedWatchlistCards = updatedSelected,
                        continueWatchingItems = updatedCw,
                        vseeListCards = updatedVseeCards,
                        traktWatchlist = updatedTraktWl,
                        traktCustomLists = updatedTraktLists,
                        discoverItems = updatedDiscoverItems,
                        curatedSupplementItems = updatedCuratedSupplement,
                        focusedDiscoverItem = updatedFocusedDiscover,
                        focusedDiscoverHero = updatedDiscoverHero,
                        focusedHomeCard = updatedFocused,
                        focusedHomeHero = updatedHero
                    )
                }
                discoverCategoryCache.keys.toList().forEach { cacheKey ->
                    discoverCategoryCache[cacheKey]?.let { cachedList ->
                        val patched = cachedList.map { item ->
                            map[item.card.key]?.let { url -> item.copy(card = item.card.copy(poster = url)) } ?: item
                        }
                        discoverCategoryCache[cacheKey] = patched
                    }
                }
            } finally {
                synchronized(inFlightPosterKeys) {
                    toFetch.forEach { inFlightPosterKeys.remove(it.key) }
                }
            }
        }
    }

    fun onHomeCardFocused(card: EmberCard) {
        onHomeCardFocusedInternal(card = card, focusedEpisode = null)
    }

    fun onHomeContinueWatchingFocused(item: ContinueWatchingRailItem) {
        val epCtx = if (item.card.isShow && (item.episodeNumber ?: 0) > 0) {
            FocusedEpisodeContext(
                seasonNumber = item.seasonNumber ?: 1,
                episodeNumber = item.episodeNumber ?: 1,
                episodeName = item.episodeTitle.ifBlank { item.subtitle.orEmpty() },
                episodeOverview = item.episodeOverview,
                airDateIso = item.episodeAirDate,
                runtimeMinutes = item.episodeRuntimeMinutes
            )
        } else {
            null
        }
        onHomeCardFocusedInternal(card = item.card, focusedEpisode = epCtx)
    }

    private fun onHomeCardFocusedInternal(
        card: EmberCard,
        focusedEpisode: FocusedEpisodeContext?
    ) {
        val isEpisodeFocus = card.isShow && focusedEpisode != null && focusedEpisode.episodeNumber > 0
        val focusKey = if (isEpisodeFocus) {
            "${card.key}#s${focusedEpisode.seasonNumber}e${focusedEpisode.episodeNumber}"
        } else {
            "${card.key}#top"
        }

        if (_uiState.value.focusedHomeCard?.key == card.key &&
            _uiState.value.focusedHomeHero?.focusKey == focusKey
        ) {
            return
        }

        val mediaKey = card.toProgressMediaKey()
        val episodeCacheKey = if (isEpisodeFocus) {
            "${card.key}_s${focusedEpisode.seasonNumber}_e${focusedEpisode.episodeNumber}"
        } else {
            null
        }
        val cachedEnrichment = if (episodeCacheKey != null) {
            heroMetadataCache[episodeCacheKey] ?: heroMetadataCache[card.key]
        } else {
            heroMetadataCache[card.key]
        }
        val hasImmediateDescription = if (isEpisodeFocus) {
            focusedEpisode.episodeOverview.isNotBlank() ||
                (cachedEnrichment != null &&
                    cachedEnrichment.episodeSeasonNumber == focusedEpisode.seasonNumber &&
                    cachedEnrichment.episodeNumber == focusedEpisode.episodeNumber &&
                    (cachedEnrichment.episodeOverview.isNotBlank() || cachedEnrichment.overview.isNotBlank()))
        } else {
            cachedEnrichment?.overview?.isNotBlank() == true
        }
        val optimisticMovieFraction = if (!card.isShow) {
            if (_uiState.value.movieWatchedMap[mediaKey] == true) 1f
            else (_uiState.value.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
        } else 0f

        val initialHero = buildFocusedHeroModel(
            card = card,
            focusKey = focusKey,
            focusedEpisode = focusedEpisode,
            summary = null,
            episodeEntity = null,
            enrichment = cachedEnrichment,
            fallbackDetail = null,
            fallbackMovieFraction = optimisticMovieFraction,
            isLoadingDetails = !hasImmediateDescription
        )

        _uiState.update {
            it.copy(
                focusedHomeCard = card,
                focusedHomeHero = initialHero
            )
        }

        focusedHomeSummaryJob?.cancel()
        focusedHomeSummaryJob = viewModelScope.launch {
            // Debounce rapid D-pad navigation across poster grids before running Room queries or network calls.
            delay(120L)
            if (_uiState.value.focusedHomeHero?.focusKey != focusKey) return@launch

            // 1. Room watch summary (+ specific episode record ONLY when focusing a specific episode)
            val summary = runCatching {
                if (card.isShow) {
                    watchProgressRepo.getShowWatchSummary(
                        showMediaKey = mediaKey,
                        fallbackFirstAirDate = card.year?.let { "$it-01-01" }
                    )
                } else {
                    watchProgressRepo.getMovieWatchSummary(
                        mediaKey = mediaKey,
                        fallbackReleaseDate = card.year?.let { "$it-01-01" }
                    )
                }
            }.getOrNull()

            val effectiveEpisode = focusedEpisode ?: if (
                card.isShow &&
                summary != null &&
                !summary.isCaughtUp &&
                summary.currentSeasonNumber > 0 &&
                summary.currentEpisodeNumber > 0
            ) {
                FocusedEpisodeContext(
                    seasonNumber = summary.currentSeasonNumber,
                    episodeNumber = summary.currentEpisodeNumber,
                    episodeName = "",
                    episodeOverview = "",
                    airDateIso = "",
                    runtimeMinutes = 0
                )
            } else {
                null
            }
            val effectiveIsEpisodeFocus = card.isShow && effectiveEpisode != null && effectiveEpisode.episodeNumber > 0
            val effectiveEpisodeCacheKey = if (effectiveIsEpisodeFocus) {
                "${card.key}_s${effectiveEpisode.seasonNumber}_e${effectiveEpisode.episodeNumber}"
            } else {
                null
            }

            val roomEpisode = if (effectiveIsEpisodeFocus) {
                runCatching {
                    watchProgressRepo.getEpisode(
                        showMediaKey = mediaKey,
                        seasonNumber = effectiveEpisode.seasonNumber,
                        episodeNumber = effectiveEpisode.episodeNumber
                    )
                }.getOrNull()
            } else null

            val exactCached = if (effectiveEpisodeCacheKey != null) {
                heroMetadataCache[effectiveEpisodeCacheKey]
            } else {
                heroMetadataCache[card.key]
            }
            val cacheSatisfied = if (effectiveIsEpisodeFocus) {
                val ep = effectiveEpisode
                exactCached != null &&
                    exactCached.episodeSeasonNumber == ep.seasonNumber &&
                    exactCached.episodeNumber == ep.episodeNumber &&
                    (exactCached.episodeOverview.isNotBlank() ||
                        ep.episodeOverview.isNotBlank() ||
                        roomEpisode?.overview?.isNotBlank() == true ||
                        exactCached.overview.isNotBlank())
            } else {
                exactCached != null && exactCached.overview.isNotBlank()
            }

            val roomHero = buildFocusedHeroModel(
                card = card,
                focusKey = focusKey,
                focusedEpisode = effectiveEpisode,
                summary = summary,
                episodeEntity = roomEpisode,
                enrichment = exactCached ?: cachedEnrichment,
                fallbackDetail = null,
                fallbackMovieFraction = optimisticMovieFraction,
                isLoadingDetails = !cacheSatisfied
            )
            _uiState.update { state ->
                if (state.focusedHomeHero?.focusKey != focusKey) state
                else state.copy(
                    focusedHomeWatchSummary = summary,
                    focusedHomeHero = roomHero
                )
            }

            if (cacheSatisfied) {
                return@launch
            }

            // 2. TMDB + cached OMDb + watchonvseebox detail fetch so focused cards never show blank descriptions
            if (_uiState.value.focusedHomeHero?.focusKey != focusKey) return@launch

            val tmdbEnrichment = runCatching {
                metadataRepo.fetchHeroMetadataEnrichment(
                    tmdbId = card.tmdbId,
                    isShow = card.isShow,
                    fallbackImdbId = card.imdbId.orEmpty(),
                    targetSeasonNumber = if (effectiveIsEpisodeFocus) effectiveEpisode.seasonNumber else 0,
                    targetEpisodeNumber = if (effectiveIsEpisodeFocus) effectiveEpisode.episodeNumber else 0
                )
            }.getOrNull()

            val needsVseeFallback = if (effectiveIsEpisodeFocus) {
                tmdbEnrichment == null ||
                    (tmdbEnrichment.episodeOverview.isBlank() && tmdbEnrichment.overview.isBlank()) ||
                    tmdbEnrichment.contentRating.isBlank()
            } else {
                tmdbEnrichment == null ||
                    tmdbEnrichment.overview.isBlank() ||
                    tmdbEnrichment.contentRating.isBlank()
            }
            val vseeDetail = if (needsVseeFallback) {
                runCatching { api.detail(card) }.getOrNull()
            } else null

            val mergedEnrichment = mergeHeroEnrichment(tmdbEnrichment, vseeDetail)
            if (mergedEnrichment != null) {
                // Always cache the top-level show/movie overview under card.key without episode fields
                val baseEnrichment = mergedEnrichment.copy(
                    episodeSeasonNumber = 0,
                    episodeNumber = 0,
                    episodeName = "",
                    episodeOverview = "",
                    episodeRuntimeMinutes = 0,
                    episodeAirDateIso = ""
                )
                heroMetadataCache[card.key] = baseEnrichment
                if (effectiveEpisodeCacheKey != null) {
                    heroMetadataCache[effectiveEpisodeCacheKey] = mergedEnrichment
                }
                mergedEnrichment.posterUrl?.let { resolvedPosterCache[card.key] = it }
                recordServiceEnrichment(
                    cardKey = card.key,
                    mediaKey = mediaKey,
                    tmdbId = card.tmdbId,
                    isShow = card.isShow,
                    originatingService = mergedEnrichment.originatingService,
                    usStreamingServices = mergedEnrichment.usStreamingServices
                )
            }

            val finalHero = buildFocusedHeroModel(
                card = card,
                focusKey = focusKey,
                focusedEpisode = effectiveEpisode,
                summary = summary,
                episodeEntity = roomEpisode,
                enrichment = mergedEnrichment,
                fallbackDetail = vseeDetail,
                fallbackMovieFraction = optimisticMovieFraction,
                isLoadingDetails = false
            )
            _uiState.update { state ->
                if (state.focusedHomeHero?.focusKey != focusKey) state
                else state.copy(
                    focusedHomeWatchSummary = summary,
                    focusedHomeHero = finalHero
                )
            }
        }
    }

    private fun mergeHeroEnrichment(
        tmdb: HeroMetadataEnrichment?,
        vsee: EmberTitleDetail?
    ): HeroMetadataEnrichment? {
        if (tmdb == null && vsee == null) return null
        val base = tmdb ?: HeroMetadataEnrichment()
        val vseeOverview = vsee?.overview?.trim()?.ifBlank { vsee.blurb?.trim().orEmpty() }.orEmpty()
        val vseeRuntime = vsee?.card?.runtime ?: 0
        val vseeImdb = vsee?.card?.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
        val vseePoster = EmberCard.resolvePosterUrl(vsee?.card?.poster, width = 342)
        return base.copy(
            yearDisplay = base.yearDisplay.ifBlank { vsee?.card?.year?.toString().orEmpty() },
            contentRating = base.contentRating.ifBlank { vsee?.rated?.trim().orEmpty() },
            imdbRating = base.imdbRating.ifBlank { vseeImdb },
            overview = base.overview.ifBlank { vseeOverview },
            runtimeMinutes = if (base.runtimeMinutes > 0) base.runtimeMinutes else vseeRuntime,
            runtimeText = base.runtimeText.ifBlank { MetadataRepository.formatRuntimeCompact(vseeRuntime) },
            posterUrl = base.posterUrl ?: vseePoster
        )
    }

    private fun buildFocusedHeroModel(
        card: EmberCard,
        focusKey: String,
        focusedEpisode: FocusedEpisodeContext?,
        summary: WatchProgressSummary?,
        episodeEntity: com.example.data.local.EpisodeWatchProgressEntity?,
        enrichment: HeroMetadataEnrichment?,
        fallbackDetail: EmberTitleDetail?,
        fallbackMovieFraction: Float,
        isLoadingDetails: Boolean
    ): FocusedMediaHeroUiModel {
        val imdbStr = enrichment?.imdbRating?.takeIf { it.isNotBlank() }
            ?: card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
            ?: ""
        val rtStr = enrichment?.rottenTomatoes?.trim()?.takeIf { it.isNotBlank() }
            ?: card.rt?.takeIf { it > 0.0 }?.let { "${it.roundToInt()}%" }
            ?: ""
        val metaStr = enrichment?.metascore?.trim()?.takeIf { it.isNotBlank() }
            ?: card.mc?.takeIf { it > 0.0 }?.let { it.roundToInt().toString() }
            ?: ""
        val yearStr = enrichment?.yearDisplay?.takeIf { it.isNotBlank() }
            ?: card.year?.toString().orEmpty()
        val contentRatingStr = enrichment?.contentRating?.takeIf { it.isNotBlank() }
            ?: fallbackDetail?.rated?.trim().orEmpty()
        val posterUrl = EmberCard.resolvePosterUrl(enrichment?.posterUrl ?: card.poster, width = 342)
        val originatingService = enrichment?.originatingService?.takeIf { it.isNotBlank() }
            ?: StreamingServiceCatalog.resolveOriginatingService(
                services = buildList {
                    addAll(enrichment?.usStreamingServices.orEmpty())
                    addAll(fallbackDetail?.services.orEmpty())
                    addAll(card.services)
                },
                networks = buildList {
                    addAll(fallbackDetail?.networks.orEmpty())
                    addAll(card.networks)
                }
            )

        val mediaKeyForMeta = card.toProgressMediaKey()
        val currentState = _uiState.value
        val personalRating = currentState.personalRatings[mediaKeyForMeta]
            ?: currentState.personalRatings[card.key]

        if (card.isShow) {
            val watchedCount = summary?.watchedCount ?: 0
            val totalAired = when {
                (summary?.totalAiredCount ?: 0) > 0 -> summary!!.totalAiredCount
                (enrichment?.totalEpisodesHint ?: 0) > 0 -> enrichment!!.totalEpisodesHint
                else -> 0
            }
            val fraction = if (totalAired > 0) {
                (watchedCount.toFloat() / totalAired.toFloat()).coerceIn(0f, 1f)
            } else {
                summary?.progressFraction ?: 0f
            }
            val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
            val mediaKey = mediaKeyForMeta
            val unwatchedAvailable = when {
                summary != null && summary.totalAiredCount > 0 -> summary.unwatchedAiredCount.coerceAtLeast(0)
                else -> (currentState.unwatchedEpisodeCounts[mediaKey] ?: (totalAired - watchedCount).coerceAtLeast(0))
                    .coerceAtLeast(0)
            }
            val airedSeasons = enrichment?.airedSeasonsCount?.coerceAtLeast(0) ?: 0
            val showWatchedFlag = currentState.showWatchedMap[mediaKey] == true ||
                mediaKey in currentState.traktWatchedShowKeys ||
                (totalAired > 0 && watchedCount >= totalAired)

            val isEpisodeFocus = focusedEpisode != null && focusedEpisode.episodeNumber > 0
            if (isEpisodeFocus) {
                val ep = focusedEpisode
                val epCode = com.example.ember.ui.EpisodeCodeFormatter.format(ep.seasonNumber, ep.episodeNumber)
                val cleanContextName = ep.episodeName.trim()
                    .takeIf {
                        it.isNotBlank() &&
                            !it.equals("Up Next", true) &&
                            !it.equals("Continue Watching", true) &&
                            !it.startsWith("Episode ")
                    }
                val epName = cleanContextName
                    ?: episodeEntity?.title?.takeIf { it.isNotBlank() && !it.startsWith("Episode ") }
                    ?: enrichment?.episodeName?.takeIf { it.isNotBlank() }
                    ?: ep.episodeName.trim().takeIf {
                        it.isNotBlank() && !it.equals("Up Next", true) && !it.equals("Continue Watching", true)
                    }
                    ?: episodeEntity?.title?.takeIf { it.isNotBlank() }
                    ?: ""
                val description = ep.episodeOverview.trim().takeIf { it.isNotBlank() }
                    ?: episodeEntity?.overview?.takeIf { it.isNotBlank() }
                    ?: enrichment?.episodeOverview?.takeIf { it.isNotBlank() }
                    ?: enrichment?.overview?.takeIf { it.isNotBlank() }
                    ?: fallbackDetail?.overview?.takeIf { it.isNotBlank() }
                    ?: fallbackDetail?.blurb?.takeIf { it.isNotBlank() }
                    ?: ""
                val runtimeMin = ep.runtimeMinutes.takeIf { it > 0 }
                    ?: episodeEntity?.runtimeMinutes?.takeIf { it > 0 }
                    ?: enrichment?.episodeRuntimeMinutes?.takeIf { it > 0 }
                    ?: enrichment?.runtimeMinutes?.takeIf { it > 0 }
                    ?: (card.runtime ?: 0)
                val runtimeStr = MetadataRepository.formatRuntimeCompact(runtimeMin, enrichment?.runtimeText.orEmpty())
                val runtimeRangeStr = enrichment?.runtimeText?.trim()?.takeIf { it.isNotBlank() }
                    ?: MetadataRepository.formatRuntimeCompact(runtimeMin)
                val origAirIso = ep.airDateIso.takeIf { it.isNotBlank() }
                    ?: episodeEntity?.airDate?.takeIf { it.isNotBlank() }
                    ?: enrichment?.episodeAirDateIso?.takeIf { it.isNotBlank() }
                    ?: enrichment?.originalAirDateIso?.takeIf { it.isNotBlank() }
                val origAirDisplay = WatchProgressRepository.formatIsoAirDate(origAirIso)
                    .ifBlank { summary?.originalAirDate.orEmpty() }

                return FocusedMediaHeroUiModel(
                    cardKey = card.key,
                    title = card.title,
                    isShow = true,
                    yearDisplay = yearStr,
                    contentRating = contentRatingStr,
                    imdbRating = imdbStr,
                    episodeCode = epCode,
                    episodeName = epName,
                    description = description,
                    runtimeDisplay = runtimeStr,
                    originalAirDate = origAirDisplay,
                    lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                    watchedEpisodes = watchedCount,
                    totalAiredEpisodes = totalAired,
                    progressPercent = pct,
                    progressFraction = fraction,
                    posterUrl = posterUrl,
                    backdropUrl = enrichment?.backdropUrl,
                    isLoadingDetails = isLoadingDetails,
                    focusMode = FocusedMediaFocusMode.SPECIFIC_EPISODE,
                    focusKey = focusKey,
                    originatingService = originatingService,
                    showStatus = enrichment?.showStatus.orEmpty(),
                    expectedReturnDateIso = enrichment?.expectedReturnDateIso.orEmpty(),
                    genres = enrichment?.genres?.takeIf { it.isNotEmpty() } ?: card.genres,
                    airedSeasonsCount = airedSeasons,
                    nextEpisodeCode = epCode,
                    unwatchedAvailableCount = unwatchedAvailable,
                    movieStatus = "",
                    runtimeMinutes = runtimeMin,
                    rottenTomatoes = rtStr,
                    metascore = metaStr,
                    personalRating = personalRating,
                    isWatched = showWatchedFlag,
                    runtimeRangeDisplay = runtimeRangeStr
                )
            } else {
                // Top-Level TV Show in focus (no specific episode shown):
                // Display overall TV series overview from TMDB /tv/{tv_id}
                val seriesDescription = enrichment?.overview?.takeIf { it.isNotBlank() }
                    ?: fallbackDetail?.overview?.takeIf { it.isNotBlank() }
                    ?: fallbackDetail?.blurb?.takeIf { it.isNotBlank() }
                    ?: ""
                val runtimeMin = enrichment?.runtimeMinutes?.takeIf { it > 0 } ?: (card.runtime ?: 0)
                val runtimeStr = MetadataRepository.formatRuntimeCompact(runtimeMin, enrichment?.runtimeText.orEmpty())
                val runtimeRangeStr = enrichment?.runtimeText?.trim()?.takeIf { it.isNotBlank() }
                    ?: MetadataRepository.formatRuntimeCompact(runtimeMin)
                val origAirDisplay = WatchProgressRepository.formatIsoAirDate(enrichment?.originalAirDateIso)
                    .ifBlank { summary?.originalAirDate.orEmpty() }
                val nextEpCode = if (
                    summary != null &&
                    !summary.isCaughtUp &&
                    summary.currentSeasonNumber > 0 &&
                    summary.currentEpisodeNumber > 0
                ) {
                    WatchProgressRepository.formatEpisodeCode(summary.currentSeasonNumber, summary.currentEpisodeNumber)
                } else {
                    ""
                }

                return FocusedMediaHeroUiModel(
                    cardKey = card.key,
                    title = card.title,
                    isShow = true,
                    yearDisplay = yearStr,
                    contentRating = contentRatingStr,
                    imdbRating = imdbStr,
                    episodeCode = "",
                    episodeName = "",
                    description = seriesDescription,
                    runtimeDisplay = runtimeStr,
                    originalAirDate = origAirDisplay,
                    lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                    watchedEpisodes = watchedCount,
                    totalAiredEpisodes = totalAired,
                    progressPercent = pct,
                    progressFraction = fraction,
                    posterUrl = posterUrl,
                    backdropUrl = enrichment?.backdropUrl,
                    isLoadingDetails = isLoadingDetails,
                    focusMode = FocusedMediaFocusMode.TOP_LEVEL_SHOW,
                    focusKey = focusKey,
                    originatingService = originatingService,
                    showStatus = enrichment?.showStatus.orEmpty(),
                    expectedReturnDateIso = enrichment?.expectedReturnDateIso.orEmpty(),
                    genres = enrichment?.genres?.takeIf { it.isNotEmpty() } ?: card.genres,
                    airedSeasonsCount = airedSeasons,
                    nextEpisodeCode = nextEpCode,
                    unwatchedAvailableCount = unwatchedAvailable,
                    movieStatus = "",
                    runtimeMinutes = runtimeMin,
                    rottenTomatoes = rtStr,
                    metascore = metaStr,
                    personalRating = personalRating,
                    isWatched = showWatchedFlag,
                    runtimeRangeDisplay = runtimeRangeStr
                )
            }
        } else {
            // Movie in focus: strict movie-only hero metadata with zero episode/season elements
            val description = enrichment?.overview?.takeIf { it.isNotBlank() }
                ?: fallbackDetail?.overview?.takeIf { it.isNotBlank() }
                ?: fallbackDetail?.blurb?.takeIf { it.isNotBlank() }
                ?: ""
            val runtimeMin = enrichment?.runtimeMinutes?.takeIf { it > 0 } ?: (card.runtime ?: 0)
            val runtimeStr = MetadataRepository.formatMovieRuntimeStrict(runtimeMin, enrichment?.runtimeText.orEmpty())
            val origReleaseDisplay = WatchProgressRepository.formatIsoAirDate(enrichment?.originalAirDateIso)
                .ifBlank { summary?.originalAirDate.orEmpty() }
            val fraction = (summary?.progressFraction ?: fallbackMovieFraction).coerceIn(0f, 1f)
            val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
            val resolvedMovieStatus = com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                movieStatus = enrichment?.releaseStatus,
                releaseDateIso = enrichment?.originalAirDateIso?.takeIf { it.isNotBlank() }
                    ?: card.year?.let { "$it-01-01" }
            )
            val isMovieWatched = currentState.movieWatchedMap[mediaKeyForMeta] == true ||
                mediaKeyForMeta in currentState.traktWatchedMovieKeys ||
                fraction >= 0.96f
            val isTheatrical = com.example.ui.theme.isTheatricalOnlyMovie(
                isShow = false,
                availableOnVseeBox = card.availableOnVseeBox,
                catalogStatus = card.catalogStatus
            )

            return FocusedMediaHeroUiModel(
                cardKey = card.key,
                title = card.title,
                isShow = false,
                yearDisplay = yearStr,
                contentRating = contentRatingStr,
                imdbRating = imdbStr,
                episodeCode = "",
                episodeName = "",
                description = description,
                runtimeDisplay = runtimeStr,
                originalAirDate = origReleaseDisplay,
                lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                watchedEpisodes = 0,
                totalAiredEpisodes = 0,
                progressPercent = pct,
                progressFraction = fraction,
                posterUrl = posterUrl,
                backdropUrl = enrichment?.backdropUrl,
                isLoadingDetails = isLoadingDetails,
                focusMode = FocusedMediaFocusMode.MOVIE,
                focusKey = focusKey,
                originatingService = originatingService,
                showStatus = "",
                expectedReturnDateIso = "",
                genres = enrichment?.genres?.takeIf { it.isNotEmpty() } ?: card.genres,
                airedSeasonsCount = 0,
                nextEpisodeCode = "",
                unwatchedAvailableCount = 0,
                movieStatus = resolvedMovieStatus,
                runtimeMinutes = runtimeMin,
                rottenTomatoes = rtStr,
                metascore = metaStr,
                isTheatricalRelease = isTheatrical,
                personalRating = personalRating,
                isWatched = isMovieWatched,
                runtimeRangeDisplay = ""
            )
        }
    }

    /**
     * Resolves the ordered list of (season, episode) pairs across loaded seasons so
     * Previous Episode / Next Episode drill-down controls can cross season boundaries seamlessly.
     */
    private fun resolveAdjacentEpisodes(
        seasons: List<EmberSeason>,
        currentSeason: Int,
        currentEpisode: Int
    ): Pair<Pair<EmberSeason, EmberEpisode>?, Pair<EmberSeason, EmberEpisode>?> {
        val orderedSeasons = seasons
            .filter { if (currentSeason == 0) true else it.number > 0 }
            .sortedBy { it.number }
        val flattened = orderedSeasons.flatMap { s ->
            s.episodes.sortedBy { it.episode }.map { ep -> s to ep }
        }
        val idx = flattened.indexOfFirst { (s, ep) ->
            s.number == currentSeason && ep.episode == currentEpisode
        }
        if (idx < 0) return null to null
        val prev = flattened.getOrNull(idx - 1)
        val next = flattened.getOrNull(idx + 1)
        return prev to next
    }

    fun openEpisodeDetail(card: EmberCard, season: EmberSeason, episode: EmberEpisode) {
        val mediaKey = card.toProgressMediaKey()
        val currentState = _uiState.value
        val isWatched = (season.number to episode.episode) in currentState.watchedEpisodes
        val (prevPair, nextPair) = resolveAdjacentEpisodes(
            seasons = currentState.activeSeasons,
            currentSeason = season.number,
            currentEpisode = episode.episode
        )
        val showHeader = currentState.activeImdbHeaderBar
        val contentRating = showHeader?.contentRating?.takeIf { it.isNotBlank() }
            ?: currentState.activeDetail?.rated.orEmpty()
        val descriptors = showHeader?.tvContentDescriptors.orEmpty().ifEmpty {
            com.example.ember.ui.TvContentDescriptor.parseDescriptors(
                advisoryText = showHeader?.mpaaReason.orEmpty(),
                ratingString = contentRating
            ).map { it.code }
        }
        val showTrailerKey = currentState.activeDetail?.trailer?.takeIf { it.isNotBlank() }
            ?: showHeader?.trailerKey?.takeIf { it.isNotBlank() }
            ?: card.trailerKey.orEmpty()
        val prevCode = prevPair?.let { WatchProgressRepository.formatEpisodeCode(it.first.number, it.second.episode) }.orEmpty()
        val nextCode = nextPair?.let { WatchProgressRepository.formatEpisodeCode(it.first.number, it.second.episode) }.orEmpty()

        val initialModel = EpisodeDetailUiModel(
            showMediaKey = mediaKey,
            showTmdbId = card.tmdbId,
            showTitle = card.title,
            seasonNumber = season.number,
            episodeNumber = episode.episode,
            episodeCode = WatchProgressRepository.formatEpisodeCode(season.number, episode.episode),
            title = episode.title.ifBlank { "Episode ${episode.episode}" },
            overview = currentState.activeEpisodeProgressMap[season.number to episode.episode]?.overview.orEmpty(),
            stillUrl = episode.image.takeIf { it.isNotBlank() },
            originalAirDate = WatchProgressRepository.formatIsoAirDate(episode.airDate),
            rawAirDate = episode.airDate.takeIf { it.isNotBlank() },
            runtimeMinutes = episode.minutes ?: 0,
            tmdbRating = "",
            imdbRating = "",
            imdbVotes = "",
            metascore = "",
            rottenTomatoes = "",
            episodeImdbId = "",
            cast = showHeader?.mainCast.orEmpty(),
            guestStars = emptyList(),
            reviews = emptyList(),
            lastWatchedDate = "",
            percentComplete = if (isWatched) 100 else 0,
            progressFraction = if (isWatched) 1f else 0f,
            isWatched = isWatched,
            isLoading = true,
            contentRating = contentRating,
            tvContentDescriptors = descriptors,
            trailerKey = showTrailerKey,
            hasPreviousEpisode = prevPair != null,
            hasNextEpisode = nextPair != null,
            previousEpisodeCode = prevCode,
            nextEpisodeCode = nextCode
        )
        _uiState.update {
            it.copy(
                selectedSeasonNumber = season.number,
                selectedEpisodeDetail = initialModel,
                isEpisodeDetailLoading = true
            )
        }

        viewModelScope.launch {
            val showImdb = _uiState.value.activeImdbHeaderBar?.imdbId?.takeIf { it.startsWith("tt", true) }
                ?: card.imdbId.orEmpty()
            val fullDetail = runCatching {
                metadataRepo.fetchEpisodeDetail(
                    showMediaKey = mediaKey,
                    showTmdbId = card.tmdbId,
                    showTitle = card.title,
                    showImdbId = showImdb,
                    seasonNumber = season.number,
                    episodeNumber = episode.episode,
                    watchProgressRepo = watchProgressRepo,
                    fallbackTitle = episode.title,
                    fallbackAirDate = episode.airDate.takeIf { it.isNotBlank() },
                    fallbackStillUrl = episode.image.takeIf { it.isNotBlank() },
                    fallbackRuntime = episode.minutes ?: 0
                )
            }.getOrDefault(initialModel.copy(isLoading = false))

            _uiState.update { state ->
                val cur = state.selectedEpisodeDetail
                if (cur == null || cur.seasonNumber != season.number || cur.episodeNumber != episode.episode) {
                    state
                } else {
                    val (updatedPrev, updatedNext) = resolveAdjacentEpisodes(
                        seasons = state.activeSeasons,
                        currentSeason = season.number,
                        currentEpisode = episode.episode
                    )
                    val resolvedCast = fullDetail.cast.ifEmpty { state.activeImdbHeaderBar?.mainCast.orEmpty() }
                    state.copy(
                        selectedEpisodeDetail = fullDetail.copy(
                            isLoading = false,
                            cast = resolvedCast,
                            contentRating = fullDetail.contentRating.ifBlank { contentRating },
                            tvContentDescriptors = fullDetail.tvContentDescriptors.ifEmpty { descriptors },
                            trailerKey = fullDetail.trailerKey.ifBlank { showTrailerKey },
                            hasPreviousEpisode = updatedPrev != null,
                            hasNextEpisode = updatedNext != null,
                            previousEpisodeCode = updatedPrev?.let {
                                WatchProgressRepository.formatEpisodeCode(it.first.number, it.second.episode)
                            }.orEmpty(),
                            nextEpisodeCode = updatedNext?.let {
                                WatchProgressRepository.formatEpisodeCode(it.first.number, it.second.episode)
                            }.orEmpty()
                        ),
                        isEpisodeDetailLoading = false
                    )
                }
            }
        }
    }

    fun navigateToPreviousEpisode() {
        val state = _uiState.value
        val card = state.activeCard ?: return
        val ep = state.selectedEpisodeDetail ?: return
        val (prevPair, _) = resolveAdjacentEpisodes(state.activeSeasons, ep.seasonNumber, ep.episodeNumber)
        if (prevPair != null) {
            openEpisodeDetail(card, prevPair.first, prevPair.second)
        }
    }

    fun navigateToNextEpisode() {
        val state = _uiState.value
        val card = state.activeCard ?: return
        val ep = state.selectedEpisodeDetail ?: return
        val (_, nextPair) = resolveAdjacentEpisodes(state.activeSeasons, ep.seasonNumber, ep.episodeNumber)
        if (nextPair != null) {
            openEpisodeDetail(card, nextPair.first, nextPair.second)
        }
    }

    fun closeEpisodeDetail() {
        _uiState.update { it.copy(selectedEpisodeDetail = null, isEpisodeDetailLoading = false) }
    }

    // ---- Cast & Crew IMDb Profile & Filmography ----

    fun openPersonProfile(personId: Int, name: String, profileUrl: String? = null) {
        val cleanName = name.trim().ifBlank { "Cast / Crew Member" }
        personProfileJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPersonProfile = CastCrewProfileUiModel(
                    personId = personId,
                    name = cleanName,
                    profileUrl = profileUrl,
                    isLoading = true
                ),
                isPersonProfileLoading = true
            )
        }
        personProfileJob = viewModelScope.launch {
            val loaded = runCatching {
                metadataRepo.fetchPersonProfile(
                    personId = personId,
                    personName = cleanName,
                    fallbackProfileUrl = profileUrl
                )
            }.getOrElse { err ->
                CastCrewProfileUiModel(
                    personId = personId,
                    name = cleanName,
                    profileUrl = profileUrl,
                    biography = err.message ?: "Unable to load profile details.",
                    isLoading = false,
                    error = err.message
                )
            }
            _uiState.update { state ->
                val cur = state.selectedPersonProfile
                if (cur == null || !cur.name.equals(cleanName, ignoreCase = true)) state
                else state.copy(selectedPersonProfile = loaded, isPersonProfileLoading = false)
            }
        }
    }

    fun closePersonProfile() {
        personProfileJob?.cancel()
        _uiState.update { it.copy(selectedPersonProfile = null, isPersonProfileLoading = false) }
    }

    fun openTitleFromFilmography(card: EmberCard) {
        closePersonProfile()
        closeEpisodeDetail()
        openTitle(card)
    }

    /**
     * Toggles [card] in ANY unified watchlist (Room synced list, Trakt Watchlist, vSeeBox list,
     * or Combined Watchlist) directly from the consolidated Watchlists Selector Modal on Title or Filmography screens.
     *
     * For a Combined Watchlist, add/remove mutations propagate to its designated [CombinedWatchlistDefinition.defaultSourceListId]
     * (and its Room / Firestore / Trakt / vSeeBox sync targets) rather than detaching from source lists.
     */
    fun toggleCardInUnifiedWatchlist(watchlistId: String, card: EmberCard) {
        val state = _uiState.value
        val combinedDef = state.combinedWatchlists.firstOrNull { it.id == watchlistId }
        if (combinedDef != null) {
            val availableListsById = state.unifiedWatchlists
                .filterNot { it.isCombined }
                .associateBy { it.id }
            val defaultSourceId = CombinedWatchlistEngine.resolveTargetSourceListId(
                definition = combinedDef,
                availableListIds = availableListsById.keys
            )
            if (defaultSourceId.isNullOrBlank()) {
                showMessage("No available default source watchlist for \"${combinedDef.name}\"")
                return
            }
            val defaultSummary = availableListsById[defaultSourceId]
            if (CombinedWatchlistEngine.isGuardedReadOnlySource(
                    watchlistId = defaultSourceId,
                    summary = defaultSummary,
                    isTraktActive = state.isTraktActive
                )
            ) {
                showMessage(
                    "\"${defaultSummary?.cleanName ?: "Default source"}\" is read-only. Choose a writable default source list for \"${combinedDef.name}\"."
                )
                return
            }
            val mediaKey = card.toProgressMediaKey()
            val membership = state.watchlistMembershipByKey[mediaKey].orEmpty() +
                state.watchlistMembershipByKey[card.key].orEmpty()
            val inDefaultSource = defaultSourceId in membership
            val inOtherMemberOnly = !inDefaultSource && combinedDef.memberListIds.any { it != defaultSourceId && it in membership }
            when {
                inDefaultSource -> {
                    // One-way default-target sync: remove ONLY from the designated default source list
                    toggleCardInUnifiedWatchlist(defaultSourceId, card)
                }
                inOtherMemberOnly -> {
                    // Never write to or delete from non-default member lists (guards read-only/Trakt sources)
                    showMessage(
                        "Included from another source list; edit that source list directly or change the default target."
                    )
                }
                else -> {
                    // One-way default-target sync: add ONLY into the designated default source list
                    toggleCardInUnifiedWatchlist(defaultSourceId, card)
                }
            }
            return
        }

        val summary = state.unifiedWatchlists.firstOrNull { it.id == watchlistId }
        when {
            summary?.isVseeBoxList == true && summary.vseeListId != null -> {
                toggleCardInVseeList(summary.vseeListId, card)
            }
            watchlistId.startsWith("vsee_list_") -> {
                val idInt = watchlistId.removePrefix("vsee_list_").toIntOrNull()
                if (idInt != null) toggleCardInVseeList(idInt, card)
            }
            watchlistId == "trakt_watchlist" -> {
                viewModelScope.launch {
                    val roomList = db.syncedWatchlistDao().getWatchlist("trakt_watchlist")
                    if (roomList != null) {
                        toggleCardInSyncedWatchlist("trakt_watchlist", card)
                    } else if (_uiState.value.isTraktActive) {
                        toggleTraktWatchlist(card)
                    }
                }
            }
            else -> toggleCardInSyncedWatchlist(watchlistId, card)
        }
    }

    // ---- Pillar 3: Google Sign-In (Credential Manager + Android TV OAuth 2.0 Device QR Fallback) ----

    fun signInWithGoogle(activityContext: Context) {
        val manager = googleAuthManager ?: run {
            showMessage("Firebase Auth is not initialized on this device.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGoogleSigningIn = true, googleSignInError = null) }
            when (val res = manager.signInWithCredentialManager(activityContext)) {
                is GoogleSignInResult.Success -> {
                    onGoogleSignedIn(res.user)
                }
                is GoogleSignInResult.FallbackToDeviceQr -> {
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            showGoogleSignInDialog = true,
                            googleFallbackReason = res.reason,
                            googleSignInError = null
                        )
                    }
                    startGoogleDeviceQrSignIn()
                }
                is GoogleSignInResult.FallbackToAlternativeAuth -> {
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            showGoogleSignInDialog = true,
                            googleDeviceCode = null,
                            googleFallbackReason = res.reason,
                            googleSignInError = null
                        )
                    }
                }
                GoogleSignInResult.Cancelled -> {
                    _uiState.update { it.copy(isGoogleSigningIn = false) }
                }
                is GoogleSignInResult.Error -> {
                    com.example.diagnostics.ErrorLogStore.recordError(
                        category = "GOOGLE_AUTH",
                        message = res.message,
                        context = "EmberViewModel.signInWithGoogle"
                    )
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            showGoogleSignInDialog = true,
                            googleSignInError = res.message
                        )
                    }
                    showMessage(res.message)
                }
            }
        }
    }

    fun openGoogleSignInFallback(reason: String? = null) {
        googleDevicePollJob?.cancel()
        val limited = GoogleAuthManager.isPlayServicesLimited(appContext)
        val defaultReason = if (limited) {
            "Google Play Services is limited on this box. Enter your Google email to sign in via TV Browser, or add an account in TV Settings."
        } else {
            "Enter your Google email (optional) to sign in via TV Browser, use TV QR, or add a Google account in Android TV Settings."
        }
        _uiState.update {
            it.copy(
                showGoogleSignInDialog = true,
                isGoogleSigningIn = false,
                googleDeviceCode = null,
                googleSignInError = null,
                googleFallbackReason = reason?.takeIf { r -> r.isNotBlank() } ?: defaultReason
            )
        }
    }

    fun signInWithGoogleWebOAuth(activityContext: Context, emailHint: String? = null) {
        val manager = googleAuthManager ?: run {
            _uiState.update { it.copy(googleSignInError = "Firebase Auth is not initialized on this device.") }
            return
        }
        googleDevicePollJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showGoogleSignInDialog = true,
                    isGoogleSigningIn = true,
                    googleSignInError = null
                )
            }
            when (val res = manager.signInWithWebOAuth(activityContext, emailHint = emailHint)) {
                is GoogleSignInResult.Success -> {
                    onGoogleSignedIn(res.user)
                }
                GoogleSignInResult.Cancelled -> {
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            googleSignInError = "Browser sign-in was cancelled. You can retry or add a Google account in TV Settings."
                        )
                    }
                }
                is GoogleSignInResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            googleSignInError = res.message
                        )
                    }
                    showMessage(res.message)
                }
                is GoogleSignInResult.FallbackToDeviceQr -> {
                    _uiState.update { it.copy(isGoogleSigningIn = false, googleFallbackReason = res.reason) }
                    startGoogleDeviceQrSignIn()
                }
                is GoogleSignInResult.FallbackToAlternativeAuth -> {
                    _uiState.update {
                        it.copy(
                            isGoogleSigningIn = false,
                            googleFallbackReason = res.reason
                        )
                    }
                }
            }
        }
    }

    fun openAddGoogleAccountSettings(context: Context = appContext) {
        val opened = GoogleAuthManager.openAddGoogleAccountSettings(context)
        showMessage(
            if (opened) "Opening Android TV Accounts — add your Google account, then return and tap Retry."
            else "Could not open Android TV Account Settings on this device."
        )
    }

    fun startGoogleDeviceQrSignIn() {
        val manager = googleAuthManager ?: return
        googleDevicePollJob?.cancel()
        _uiState.update {
            it.copy(
                showGoogleSignInDialog = true,
                isGoogleSigningIn = true,
                googleSignInError = null,
                googleDeviceCode = null
            )
        }
        googleDevicePollJob = viewModelScope.launch {
            when (val codeRes = manager.requestDeviceAuthorizationCode()) {
                is GoogleDeviceCodeResult.MissingConfig -> {
                    _uiState.update {
                        it.copy(isGoogleSigningIn = false, googleSignInError = codeRes.message)
                    }
                }
                is GoogleDeviceCodeResult.Error -> {
                    _uiState.update {
                        it.copy(isGoogleSigningIn = false, googleSignInError = codeRes.message)
                    }
                }
                is GoogleDeviceCodeResult.Ready -> {
                    val code = codeRes.code
                    _uiState.update { it.copy(isGoogleSigningIn = false, googleDeviceCode = code) }
                    var pollIntervalMs = code.intervalSec.coerceAtLeast(5) * 1000L
                    val deadline = System.currentTimeMillis() + code.expiresInSec * 1000L
                    while (System.currentTimeMillis() < deadline) {
                        delay(pollIntervalMs)
                        when (val poll = manager.pollDeviceAuthorization(code.deviceCode)) {
                            GoogleDevicePollResult.Pending -> Unit
                            GoogleDevicePollResult.SlowDown -> pollIntervalMs += 5000L
                            GoogleDevicePollResult.Expired -> {
                                _uiState.update {
                                    it.copy(googleDeviceCode = null, googleSignInError = "Code expired. Select Retry for a new QR code.")
                                }
                                return@launch
                            }
                            GoogleDevicePollResult.Denied -> {
                                _uiState.update {
                                    it.copy(googleDeviceCode = null, googleSignInError = "Sign-in was declined on your phone.")
                                }
                                return@launch
                            }
                            is GoogleDevicePollResult.Error -> {
                                _uiState.update { it.copy(googleSignInError = poll.message) }
                                return@launch
                            }
                            is GoogleDevicePollResult.Authorized -> {
                                onGoogleSignedIn(poll.user)
                                return@launch
                            }
                        }
                    }
                }
            }
        }
    }

    fun cancelGoogleSignIn() {
        googleDevicePollJob?.cancel()
        _uiState.update {
            it.copy(
                showGoogleSignInDialog = false,
                isGoogleSigningIn = false,
                googleDeviceCode = null,
                googleSignInError = null,
                googleFallbackReason = null
            )
        }
    }

    /**
     * Switches ONLY the Google / Firebase Cloud Sync account without ever clearing Trakt tokens.
     */
    fun switchGoogleAccount(activityContext: Context) {
        googleDevicePollJob?.cancel()
        stopCloudSyncListeners()
        viewModelScope.launch {
            googleAuthManager?.signOut(activityContext)
            _uiState.update {
                it.copy(
                    googleUser = null,
                    googleDeviceCode = null,
                    googleSignInError = null,
                    googleFallbackReason = null
                )
            }
            signInWithGoogle(activityContext)
        }
    }

    /**
     * Adds a second email linked under the current account so custom watchlists can be separated
     * cleanly by email without disturbing Google/Firebase Auth or Trakt.tv tokens.
     */
    fun addLinkedEmail(rawEmail: String) {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(rawEmail)
        if (!normalized.contains("@") || !normalized.contains(".")) {
            showMessage("Enter a valid email address.")
            return
        }
        viewModelScope.launch {
            val updated = prefs.addLinkedEmail(normalized, makeActive = true)
            _uiState.update { it.copy(linkedEmails = updated, activeAccountEmail = normalized) }
            val primaryEmail = _uiState.value.googleUser?.email.orEmpty()
            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.upsertUserLinkedEmails(
                        primaryEmail = primaryEmail,
                        linkedEmails = updated
                    )
                    firestoreRepo?.upsertProfileMetadata(
                        profileId = _uiState.value.activeProfileId,
                        name = _uiState.value.activeProfile.name,
                        accountEmail = normalized,
                        linkedTraktAccount = _uiState.value.linkedTraktAccount
                    )
                }
            }
            showMessage("Linked $normalized — watchlists switched to this email")
        }
    }

    /**
     * Switches the active watchlist email scope cleanly without signing out of Google or Trakt.
     */
    fun switchActiveAccountEmail(rawEmail: String) {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(rawEmail)
        if (normalized.isBlank()) return
        viewModelScope.launch {
            prefs.setActiveAccountEmail(normalized)
            _uiState.update { it.copy(activeAccountEmail = normalized) }
            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.upsertProfileMetadata(
                        profileId = _uiState.value.activeProfileId,
                        name = _uiState.value.activeProfile.name,
                        accountEmail = normalized,
                        linkedTraktAccount = _uiState.value.linkedTraktAccount
                    )
                }
            }
            showMessage("Active watchlist email: $normalized")
        }
    }

    /**
     * Unlinks a secondary email without disconnecting the primary Google session or Trakt.
     */
    fun unlinkAccountEmail(rawEmail: String) {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(rawEmail)
        val primary = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(_uiState.value.googleUser?.email)
        if (normalized.isBlank() || normalized == primary) return
        viewModelScope.launch {
            val updated = prefs.unlinkEmail(normalized, fallbackPrimaryEmail = primary)
            val nextActive = runCatching { prefs.activeAccountEmailFlow.first() }.getOrDefault(primary)
            _uiState.update { it.copy(linkedEmails = updated, activeAccountEmail = nextActive) }
            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.upsertUserLinkedEmails(
                        primaryEmail = primary,
                        linkedEmails = updated
                    )
                }
            }
            showMessage("Unlinked $normalized")
        }
    }

    fun signOutGoogle(context: Context) {
        googleDevicePollJob?.cancel()
        stopCloudSyncListeners()
        viewModelScope.launch {
            // Strictly clears Google/Firebase session only — NEVER touches Trakt OAuth tokens.
            googleAuthManager?.signOut(context)
            _uiState.update {
                it.copy(
                    googleUser = null,
                    showGoogleSignInDialog = false,
                    googleDeviceCode = null,
                    googleSignInError = null,
                    googleFallbackReason = null
                )
            }
            showMessage("Signed out of Google Cloud Sync (Trakt unaffected)")
        }
    }

    private fun onGoogleSignedIn(user: GoogleUserSummary) {
        val normalizedPrimary = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(user.email)
        _uiState.update {
            it.copy(
                googleUser = user,
                activeAccountEmail = it.activeAccountEmail.ifBlank { normalizedPrimary },
                isGoogleSigningIn = false,
                showGoogleSignInDialog = false,
                googleDeviceCode = null,
                googleSignInError = null,
                googleFallbackReason = null
            )
        }
        viewModelScope.launch {
            if (normalizedPrimary.isNotBlank()) {
                val shouldMakeActive = _uiState.value.activeAccountEmail.isBlank()
                val localEmails = prefs.addLinkedEmail(normalizedPrimary, makeActive = shouldMakeActive)
                val remoteEmails = runCatching { firestoreRepo?.fetchUserLinkedEmails()?.second.orEmpty() }
                    .getOrDefault(emptyList())
                val mergedEmails = (listOf(normalizedPrimary) + localEmails + remoteEmails)
                    .map { emailItem -> com.example.data.repository.CanonicalSyncEngine.normalizeEmail(emailItem) }
                    .filter { emailItem -> emailItem.isNotBlank() }
                    .distinct()
                prefs.setLinkedEmails(mergedEmails)
                runCatching {
                    firestoreRepo?.upsertUserLinkedEmails(
                        primaryEmail = normalizedPrimary,
                        linkedEmails = mergedEmails
                    )
                }
            }
        }
        startCloudSyncListeners(user.uid)
        entitlementManager.syncNow(
            emailOverride = user.email,
            displayNameOverride = user.displayName
        )
        syncAllCloudAndTraktNow()
        showMessage("Signed in as ${user.displayName} — Cloud Sync active")
    }

    private suspend fun applyRemoteAccountPreferences(account: com.example.model.UserAccount) {
        val remoteEnabledRaw = account.homeWatchlistIdsJson.trim()
        if (remoteEnabledRaw.startsWith("[")) {
            val remoteEnabled = UserPreferencesDataStore.decodeIdListJson(remoteEnabledRaw).toSet()
            val localEnabled = runCatching { prefs.getEnabledHomeRailIds() }.getOrDefault(emptySet())
            val hasLocal = runCatching { prefs.hasCustomHomeRailSelectionFlow.first() }.getOrDefault(false)
            if (!hasLocal || remoteEnabled != localEnabled) {
                prefs.setEnabledHomeRailIds(remoteEnabled)
            }
        }
        val remoteOrderRaw = account.homeWatchlistOrderJson.trim()
        if (remoteOrderRaw.startsWith("[")) {
            val remoteOrder = UserPreferencesDataStore.decodeIdListJson(remoteOrderRaw)
            if (remoteOrder.isNotEmpty()) {
                val localOrder = runCatching { prefs.getHomeWatchlistOrder() }.getOrDefault(emptyList())
                if (remoteOrder != localOrder) {
                    prefs.setHomeWatchlistOrder(remoteOrder)
                }
            }
        }
        val remoteThreshold = account.watchedThreshold.toFloat()
        if (remoteThreshold in 0.50f..0.99f) {
            val localThreshold = runCatching { prefs.watchedThresholdFlow.first() }.getOrDefault(0.85f)
            if (kotlin.math.abs(remoteThreshold - localThreshold) > 0.005f) {
                runCatching { prefs.setWatchedThreshold(remoteThreshold) }
            }
        }
    }

    private fun startCloudSyncListeners(uid: String) {
        stopCloudSyncListeners()
        val repo = firestoreRepo
        val verifiedUid = currentFirebaseUid()
        if (repo == null || verifiedUid.isNullOrBlank() || verifiedUid != uid) {
            DebugLogBuffer.add(
                "FIRESTORE_SYNC",
                "startCloudSyncListeners_gated requestedUid=$uid verifiedUid=${verifiedUid ?: "null"} repoNull=${repo == null}"
            )
            return
        }
        val activeProfileId = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val isKidsProfile = _uiState.value.activeProfile.isKidsProfile
        activeCloudListenersUid = uid
        activeCloudListenersProfileId = activeProfileId
        DebugLogBuffer.add(
            "FIRESTORE_SYNC",
            "startCloudSyncListeners_attach uid=$uid profileId=$activeProfileId kids=$isKidsProfile"
        )

        cloudAccountJob = viewModelScope.launch {
            repo.observeUserAccount(uid)
                .catch { e ->
                    android.util.Log.e("EmberViewModel", "cloudAccountJob error uid=$uid: ${e.message}", e)
                    DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudAccount uid=$uid err=${e.message}")
                }
                .collectLatest { account ->
                    if (account == null) return@collectLatest
                    runCatching { applyRemoteAccountPreferences(account) }
                        .onFailure { e ->
                            DebugLogBuffer.add("FIRESTORE_SYNC", "account_prefs_error uid=$uid err=${e.message}")
                        }
                }
        }

        cloudWatchlistsJob = viewModelScope.launch {
            repo.observeCloudWatchlists(uid)
                .catch { e ->
                    android.util.Log.e("EmberViewModel", "cloudWatchlistsJob error uid=$uid: ${e.message}", e)
                    DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudWatchlists uid=$uid err=${e.message}")
                }
                .collectLatest { docs ->
                    val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    val currentProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                    val currentEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                        _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                    )
                    var applied = 0
                    var errors = 0
                    docs.forEach { doc ->
                        try {
                            if (doc.source.equals(CombinedWatchlistDefinition.SOURCE_COMBINED, ignoreCase = true)) {
                                if (doc.isDeleted) {
                                    prefs.deleteCombinedWatchlist(doc.watchlistId)
                                    applied++
                                } else {
                                    val combinedDef = CombinedWatchlistEngine.decodeFromCloudMetadata(
                                        watchlistId = doc.watchlistId,
                                        name = doc.name,
                                        showOnHome = doc.showOnHome,
                                        itemsJson = doc.itemsJson,
                                        updatedAtMs = doc.updatedAtMs
                                    )
                                    if (combinedDef != null) {
                                        prefs.mergeRemoteCombinedWatchlist(combinedDef)
                                        applied++
                                    }
                                }
                            } else {
                                if (traktListSyncRepo.reconcileCloudWatchlist(
                                        doc = doc,
                                        defaultProfileId = currentProfile,
                                        defaultOwnerEmail = currentEmail
                                    )
                                ) {
                                    applied++
                                }
                            }
                        } catch (e: Exception) {
                            errors++
                            android.util.Log.e("EmberViewModel", "reconcileCloudWatchlist error id=${doc.watchlistId}: ${e.message}", e)
                            DebugLogBuffer.add(
                                "FIRESTORE_SYNC",
                                "reconcile_error job=cloudWatchlists uid=$uid id=${doc.watchlistId} err=${e.message}"
                            )
                        }
                    }
                    DebugLogBuffer.add(
                        "FIRESTORE_SYNC",
                        "collector=cloudWatchlists uid=$uid docs=${docs.size} maxUpdatedAtMs=$maxUpdatedAtMs applied=$applied errors=$errors"
                    )
                }
        }

        cloudProgressJob = viewModelScope.launch {
            repo.observeCloudProgress(uid)
                .catch { e ->
                    android.util.Log.e("EmberViewModel", "cloudProgressJob error uid=$uid: ${e.message}", e)
                    DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudProgress uid=$uid err=${e.message}")
                }
                .collectLatest { docs ->
                    val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    val currentProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                    var applied = 0
                    var errors = 0
                    docs.forEach { doc ->
                        try {
                            if (traktListSyncRepo.reconcileCloudProgress(doc = doc, defaultProfileId = currentProfile)) {
                                applied++
                            }
                        } catch (e: Exception) {
                            errors++
                            android.util.Log.e("EmberViewModel", "reconcileCloudProgress error key=${doc.mediaKey}: ${e.message}", e)
                            DebugLogBuffer.add(
                                "FIRESTORE_SYNC",
                                "reconcile_error job=cloudProgress uid=$uid key=${doc.mediaKey} err=${e.message}"
                            )
                        }
                    }
                    DebugLogBuffer.add(
                        "FIRESTORE_SYNC",
                        "collector=cloudProgress uid=$uid docs=${docs.size} maxUpdatedAtMs=$maxUpdatedAtMs applied=$applied errors=$errors"
                    )
                }
        }

        cloudPersonalRatingsJob = viewModelScope.launch {
            repo.observePersonalRatings(uid)
                .catch { e ->
                    android.util.Log.e("EmberViewModel", "cloudPersonalRatingsJob error uid=$uid: ${e.message}", e)
                    DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudPersonalRatings uid=$uid err=${e.message}")
                }
                .collectLatest { docs ->
                    val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                    try {
                        val forProfile = docs
                            .filter {
                                it.profileId == activeProfile ||
                                    (activeProfile == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID && it.profileId.isBlank())
                            }
                            .sortedBy { it.updatedAtMs }
                            .associate { it.mediaKey to it.rating }
                        if (forProfile.isNotEmpty()) {
                            prefs.mergeRemotePersonalRatings(forProfile)
                            _uiState.update { state ->
                                state.copy(personalRatings = state.personalRatings + forProfile)
                            }
                        }
                        DebugLogBuffer.add(
                            "FIRESTORE_SYNC",
                            "collector=cloudPersonalRatings uid=$uid profileId=$activeProfile docs=${docs.size} matched=${forProfile.size} maxUpdatedAtMs=$maxUpdatedAtMs"
                        )
                    } catch (e: Exception) {
                        android.util.Log.e("EmberViewModel", "cloudPersonalRatings merge error uid=$uid: ${e.message}", e)
                        DebugLogBuffer.add(
                            "FIRESTORE_SYNC",
                            "reconcile_error job=cloudPersonalRatings uid=$uid err=${e.message}"
                        )
                    }
                }
        }

        if (!isKidsProfile) {
            cloudProfileWatchlistsJob = viewModelScope.launch {
                repo.observeProfileWatchlists(uid, activeProfileId)
                    .catch { e ->
                        android.util.Log.e("EmberViewModel", "cloudProfileWatchlistsJob error uid=$uid profileId=$activeProfileId: ${e.message}", e)
                        DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudProfileWatchlists uid=$uid profileId=$activeProfileId err=${e.message}")
                    }
                    .collectLatest { docs ->
                        val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                        val currentEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                            _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                        )
                        var applied = 0
                        var errors = 0
                        docs.forEach { doc ->
                            try {
                                val local = withContext(Dispatchers.IO) { db.syncedWatchlistDao().getWatchlist(doc.listId) }
                                val shouldFetchItems = !doc.isDeleted &&
                                    doc.itemsJson.isBlank() &&
                                    (local == null || doc.updatedAtMs > local.updatedAtMs)
                                val fetchedItems = if (shouldFetchItems) {
                                    repo.fetchProfileWatchlistItems(activeProfileId, doc.listId)
                                } else {
                                    null
                                }
                                if (traktListSyncRepo.reconcileStructuredWatchlist(
                                        doc = doc,
                                        items = fetchedItems,
                                        profileId = activeProfileId,
                                        defaultOwnerEmail = currentEmail
                                    )
                                ) {
                                    applied++
                                }
                            } catch (e: Exception) {
                                errors++
                                DebugLogBuffer.add(
                                    "FIRESTORE_SYNC",
                                    "reconcile_error job=cloudProfileWatchlists uid=$uid profileId=$activeProfileId id=${doc.listId} err=${e.message}"
                                )
                            }
                        }
                        DebugLogBuffer.add(
                            "FIRESTORE_SYNC",
                            "collector=cloudProfileWatchlists uid=$uid profileId=$activeProfileId docs=${docs.size} maxUpdatedAtMs=$maxUpdatedAtMs applied=$applied errors=$errors"
                        )
                    }
            }

            cloudProfileProgressJob = viewModelScope.launch {
                repo.observeProfileProgress(uid, activeProfileId)
                    .catch { e ->
                        android.util.Log.e("EmberViewModel", "cloudProfileProgressJob error uid=$uid profileId=$activeProfileId: ${e.message}", e)
                        DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudProfileProgress uid=$uid profileId=$activeProfileId err=${e.message}")
                    }
                    .collectLatest { docs ->
                        val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                        var applied = 0
                        var errors = 0
                        docs.forEach { doc ->
                            try {
                                if (traktListSyncRepo.reconcileStructuredProgress(doc = doc, profileId = activeProfileId)) {
                                    applied++
                                }
                            } catch (e: Exception) {
                                errors++
                                DebugLogBuffer.add(
                                    "FIRESTORE_SYNC",
                                    "reconcile_error job=cloudProfileProgress uid=$uid profileId=$activeProfileId key=${doc.canonicalKey} err=${e.message}"
                                )
                            }
                        }
                        DebugLogBuffer.add(
                            "FIRESTORE_SYNC",
                            "collector=cloudProfileProgress uid=$uid profileId=$activeProfileId docs=${docs.size} maxUpdatedAtMs=$maxUpdatedAtMs applied=$applied errors=$errors"
                        )
                    }
            }

            cloudProfileRatingsJob = viewModelScope.launch {
                repo.observeProfileRatings(uid, activeProfileId)
                    .catch { e ->
                        android.util.Log.e("EmberViewModel", "cloudProfileRatingsJob error uid=$uid profileId=$activeProfileId: ${e.message}", e)
                        DebugLogBuffer.add("FIRESTORE_SYNC", "collector_error job=cloudProfileRatings uid=$uid profileId=$activeProfileId err=${e.message}")
                    }
                    .collectLatest { docs ->
                        val maxUpdatedAtMs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                        try {
                            val merged = docs
                                .sortedBy { it.updatedAtMs }
                                .associate { it.canonicalKey to it.personalRating }
                            if (merged.isNotEmpty()) {
                                prefs.mergeRemotePersonalRatings(merged)
                                _uiState.update { state ->
                                    state.copy(personalRatings = state.personalRatings + merged)
                                }
                            }
                            DebugLogBuffer.add(
                                "FIRESTORE_SYNC",
                                "collector=cloudProfileRatings uid=$uid profileId=$activeProfileId docs=${docs.size} maxUpdatedAtMs=$maxUpdatedAtMs"
                            )
                        } catch (e: Exception) {
                            DebugLogBuffer.add(
                                "FIRESTORE_SYNC",
                                "reconcile_error job=cloudProfileRatings uid=$uid profileId=$activeProfileId err=${e.message}"
                            )
                        }
                    }
            }
        }
    }

    fun setPersonalRating(card: EmberCard, rating: Int?) {
        val mediaKey = card.toProgressMediaKey()
        val clamped = rating?.coerceIn(0, 4)
        _uiState.update { state ->
            val updated = state.personalRatings.toMutableMap()
            if (clamped == null) {
                updated.remove(mediaKey)
                updated.remove(card.key)
            } else {
                updated[mediaKey] = clamped
            }
            state.copy(
                personalRatings = updated,
                focusedHomeHero = state.focusedHomeHero?.let { hero ->
                    if (hero.cardKey == card.key) hero.copy(personalRating = clamped) else hero
                },
                focusedDiscoverHero = state.focusedDiscoverHero?.let { hero ->
                    if (hero.cardKey == card.key) hero.copy(personalRating = clamped) else hero
                }
            )
        }
        viewModelScope.launch {
            prefs.setPersonalRating(mediaKey, clamped)
            val repo = firestoreRepo
            val profileId = _uiState.value.activeProfileId
            val mediaType = if (card.isShow) "SHOW" else "MOVIE"
            val now = System.currentTimeMillis()
            if (repo != null && isFirebaseSignedIn()) {
                if (clamped == null) {
                    repo.deletePersonalRating(profileId = profileId, mediaKey = mediaKey)
                } else {
                    repo.upsertPersonalRating(
                        profileId = profileId,
                        mediaKey = mediaKey,
                        mediaType = mediaType,
                        tmdbId = card.tmdbId,
                        title = card.title,
                        rating = clamped
                    )
                    repo.upsertProfileRating(
                        profileId = profileId,
                        canonicalKey = mediaKey,
                        mediaType = mediaType,
                        personalRating = clamped,
                        updatedAtMs = now
                    )
                }
            } else if (clamped != null) {
                // Offline-first outbox queue: replay to Firestore when signed in & online
                val payload = org.json.JSONObject().apply {
                    put("profileId", profileId)
                    put("mediaType", mediaType)
                    put("personalRating", clamped)
                    put("updatedAtMs", now)
                }.toString()
                runCatching {
                    db.pendingScrobbleDao().enqueueIfEligible(
                        op = com.example.data.local.PendingScrobbleEntity(
                            profileId = profileId,
                            ownerEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                                _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                            ),
                            target = com.example.data.local.PendingScrobbleEntity.TARGET_FIRESTORE,
                            opType = com.example.data.local.PendingScrobbleEntity.OP_RATING,
                            canonicalKey = mediaKey,
                            payloadJson = payload,
                            createdAtMs = now
                        ),
                        isTraktActive = _uiState.value.isTraktActive
                    )
                    com.example.worker.OfflineSyncWorker.enqueueNow(appContext)
                }
            }
        }
        val level = PersonalRatingLevel.fromScore(clamped)
        if (level != null) {
            showMessage("Rated \"${card.title}\": ${level.score} — ${level.label}")
        } else {
            showMessage("Cleared personal rating for \"${card.title}\"")
        }
    }

    private fun stopCloudSyncListeners() {
        cloudAccountJob?.cancel()
        cloudAccountJob = null
        cloudWatchlistsJob?.cancel()
        cloudWatchlistsJob = null
        cloudProgressJob?.cancel()
        cloudProgressJob = null
        cloudPersonalRatingsJob?.cancel()
        cloudPersonalRatingsJob = null
        cloudProfileWatchlistsJob?.cancel()
        cloudProfileWatchlistsJob = null
        cloudProfileProgressJob?.cancel()
        cloudProfileProgressJob = null
        cloudProfileRatingsJob?.cancel()
        cloudProfileRatingsJob = null
        activeCloudListenersUid = null
        activeCloudListenersProfileId = null
    }

    /**
     * Pulls and reconciles remote Firestore account prefs, watchlists (both legacy root and
     * profile-scoped), watch progress, and personal ratings into Room/DataStore/UI before any
     * local-to-cloud push occurs. Does not require Trakt.
     */
    private suspend fun pullAndReconcileCloudData(reason: String) {
        val repo = firestoreRepo ?: return
        val uid = currentFirebaseUid()
        if (uid.isNullOrBlank()) {
            DebugLogBuffer.add("FIRESTORE_SYNC", "pull_skipped reason=$reason uid=null")
            return
        }
        val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val isKids = _uiState.value.activeProfile.isKidsProfile
        val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
            _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
        )
        withContext(Dispatchers.IO) {
            var wlPulled = 0
            var wlApplied = 0
            var progPulled = 0
            var progApplied = 0
            var ratingsApplied = 0

            // 1. Account preferences & linked emails
            repo.fetchUserAccount(uid).getOrNull()?.let { account ->
                runCatching { applyRemoteAccountPreferences(account) }
            }
            runCatching { repo.fetchUserLinkedEmails() }.getOrNull()?.let { (remotePrimary, remoteLinked) ->
                val merged = (listOf(remotePrimary) + remoteLinked + _uiState.value.linkedEmails)
                    .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                if (merged.isNotEmpty()) {
                    runCatching { prefs.setLinkedEmails(merged) }
                }
            }

            // 2. Watchlists — root collection + profile-scoped subcollection
            val rootWatchlists = repo.fetchCloudWatchlists(uid).getOrDefault(emptyList())
            wlPulled += rootWatchlists.size
            rootWatchlists.forEach { doc ->
                runCatching {
                    if (doc.source.equals(CombinedWatchlistDefinition.SOURCE_COMBINED, ignoreCase = true)) {
                        if (doc.isDeleted) {
                            prefs.deleteCombinedWatchlist(doc.watchlistId)
                            wlApplied++
                        } else {
                            CombinedWatchlistEngine.decodeFromCloudMetadata(
                                watchlistId = doc.watchlistId,
                                name = doc.name,
                                showOnHome = doc.showOnHome,
                                itemsJson = doc.itemsJson,
                                updatedAtMs = doc.updatedAtMs
                            )?.let { combinedDef ->
                                prefs.mergeRemoteCombinedWatchlist(combinedDef)
                                wlApplied++
                            }
                        }
                    } else if (traktListSyncRepo.reconcileCloudWatchlist(
                            doc = doc,
                            defaultProfileId = activeProfile,
                            defaultOwnerEmail = activeEmail
                        )
                    ) {
                        wlApplied++
                    }
                }.onFailure { e ->
                    DebugLogBuffer.add("FIRESTORE_SYNC", "pull_wl_error reason=$reason id=${doc.watchlistId} err=${e.message}")
                }
            }

            if (!isKids) {
                val profileWatchlists = repo.fetchProfileWatchlists(
                    profileId = activeProfile,
                    ownerEmailFilter = activeEmail.takeIf { it.isNotBlank() }
                )
                wlPulled += profileWatchlists.size
                profileWatchlists.forEach { doc ->
                    runCatching {
                        val local = db.syncedWatchlistDao().getWatchlist(doc.listId)
                        val shouldFetchItems = !doc.isDeleted &&
                            doc.itemsJson.isBlank() &&
                            (local == null || doc.updatedAtMs > local.updatedAtMs)
                        val items = if (shouldFetchItems) {
                            repo.fetchProfileWatchlistItems(activeProfile, doc.listId)
                        } else {
                            null
                        }
                        if (traktListSyncRepo.reconcileStructuredWatchlist(
                                doc = doc,
                                items = items,
                                profileId = activeProfile,
                                defaultOwnerEmail = activeEmail
                            )
                        ) {
                            wlApplied++
                        }
                    }.onFailure { e ->
                        DebugLogBuffer.add("FIRESTORE_SYNC", "pull_profile_wl_error reason=$reason id=${doc.listId} err=${e.message}")
                    }
                }
            }

            // 3. Watch progress — root collection + profile-scoped subcollection
            val rootProgress = repo.fetchCloudProgress(uid).getOrDefault(emptyList())
            progPulled += rootProgress.size
            rootProgress.forEach { doc ->
                runCatching {
                    if (traktListSyncRepo.reconcileCloudProgress(doc = doc, defaultProfileId = activeProfile)) {
                        progApplied++
                    }
                }.onFailure { e ->
                    DebugLogBuffer.add("FIRESTORE_SYNC", "pull_prog_error reason=$reason key=${doc.mediaKey} err=${e.message}")
                }
            }
            if (!isKids) {
                val profileProgress = repo.fetchProfileProgress(activeProfile)
                progPulled += profileProgress.size
                profileProgress.forEach { doc ->
                    runCatching {
                        if (traktListSyncRepo.reconcileStructuredProgress(doc = doc, profileId = activeProfile)) {
                            progApplied++
                        }
                    }.onFailure { e ->
                        DebugLogBuffer.add("FIRESTORE_SYNC", "pull_profile_prog_error reason=$reason key=${doc.canonicalKey} err=${e.message}")
                    }
                }
            }

            // 4. Personal ratings — merge root + profile-scoped by latest updatedAtMs
            val ratingEntriesByKey = mutableMapOf<String, Pair<Int, Long>>()
            val rootRatings = repo.fetchPersonalRatings(uid).getOrDefault(emptyList())
            rootRatings
                .filter {
                    it.profileId == activeProfile ||
                        (activeProfile == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID && it.profileId.isBlank())
                }
                .forEach { doc ->
                    val prev = ratingEntriesByKey[doc.mediaKey]
                    if (prev == null || doc.updatedAtMs >= prev.second) {
                        ratingEntriesByKey[doc.mediaKey] = doc.rating to doc.updatedAtMs
                    }
                }
            if (!isKids) {
                val profileRatings = repo.fetchProfileRatings(activeProfile)
                profileRatings.forEach { doc ->
                    val prev = ratingEntriesByKey[doc.canonicalKey]
                    if (prev == null || doc.updatedAtMs >= prev.second) {
                        ratingEntriesByKey[doc.canonicalKey] = doc.personalRating to doc.updatedAtMs
                    }
                }
            }
            if (ratingEntriesByKey.isNotEmpty()) {
                val mergedRatings = ratingEntriesByKey.mapValues { it.value.first }
                runCatching { prefs.mergeRemotePersonalRatings(mergedRatings) }
                _uiState.update { state ->
                    state.copy(personalRatings = state.personalRatings + mergedRatings)
                }
                ratingsApplied = mergedRatings.size
            }

            DebugLogBuffer.add(
                "FIRESTORE_SYNC",
                "pull_complete reason=$reason uid=$uid profileId=$activeProfile wlPulled=$wlPulled wlApplied=$wlApplied progPulled=$progPulled progApplied=$progApplied ratingsApplied=$ratingsApplied"
            )
        }
    }

    fun syncAllCloudAndTraktNow() {
        if (manualSyncJob?.isActive == true) return
        refreshBoxStatus()
        manualSyncJob = viewModelScope.launch {
            _uiState.update { it.copy(isCloudSyncing = true) }
            try {
                val traktActive = runCatching { prefs.isTraktActive() }.getOrDefault(_uiState.value.isTraktActive)
                if (traktActive) {
                    refreshTraktAll(force = true)
                }
                if (session.token != null) {
                    refreshVseeAccountAndLists()
                }
                val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                    _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                )
                val verifiedUid = currentFirebaseUid()
                if (!verifiedUid.isNullOrBlank()) {
                    if (activeCloudListenersUid != verifiedUid || activeCloudListenersProfileId != activeProfile) {
                        startCloudSyncListeners(verifiedUid)
                    }
                    // Pull & reconcile remote Firestore first so local push never clobbers newer remote edits
                    pullAndReconcileCloudData("manual_sync")
                    withContext(Dispatchers.IO) {
                        val allLists = runCatching {
                            db.syncedWatchlistDao().getWatchlistsForProfileAndEmail(activeProfile, activeEmail)
                        }.getOrDefault(emptyList())
                        allLists.forEach { wl ->
                            val items = runCatching { db.syncedWatchlistDao().getWatchlistItems(wl.watchlistId) }.getOrDefault(emptyList())
                            runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(wl, items, onlyIfNewer = true) }
                        }
                    }
                }
                syncActiveProfileToCloudIfNonKidsInternal()
                CloudTraktSyncWorker.enqueueNow(appContext)
                com.example.worker.OfflineSyncWorker.enqueueNow(appContext)
                showMessage(
                    if (traktActive) "Synced Room, Cloud & Trakt"
                    else "Synced watchlists & progress"
                )
            } finally {
                _uiState.update { it.copy(isCloudSyncing = false) }
            }
        }
    }

    /**
     * Auto Refresh on App Open / Foreground: silently pulls & reconciles Firestore cloud watchlists,
     * progress, personal ratings, and account prefs, refreshes Watch on vSeeBox lists, and runs
     * optional Trakt sync (only when isTraktActive == true).
     */
    fun syncAllSyncedDataOnAppOpen(force: Boolean = false) {
        val cacheKey = "app_open_sync"
        val ttlMs = autoRefreshThrottle.ttlForSurface(cacheKey)
        if (appOpenSyncJob?.isActive == true || manualSyncJob?.isActive == true || autoRefreshThrottle.isInFlight(cacheKey)) {
            return
        }
        val now = System.currentTimeMillis()
        if (!force && (now - lastAppOpenSyncMs) < 15_000L) return
        if (!force && !autoRefreshThrottle.shouldRefresh(cacheKey, ttlMs = ttlMs)) return
        lastAppOpenSyncMs = now
        refreshBoxStatus()
        appOpenSyncJob = viewModelScope.launch {
            if (!autoRefreshThrottle.tryBegin(cacheKey, ttlMs = ttlMs, force = force)) return@launch
            var succeeded = false
            try {
                val traktActive = runCatching { prefs.isTraktActive() }.getOrDefault(_uiState.value.isTraktActive)
                if (traktActive) {
                    // Single-flight Trakt refresh (also mirrors Trakt lists via TraktListSyncRepository)
                    refreshTraktAll(force = force)
                }
                if (session.token != null) {
                    refreshVseeAccountAndLists()
                }
                val verifiedUid = currentFirebaseUid()
                val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                    _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
                )
                if (!verifiedUid.isNullOrBlank()) {
                    if (activeCloudListenersUid != verifiedUid || activeCloudListenersProfileId != activeProfile) {
                        startCloudSyncListeners(verifiedUid)
                    }
                    // 1. Pull & reconcile remote Firestore watchlists, progress, ratings, and account prefs first
                    pullAndReconcileCloudData("app_open")
                    // 2. Push only newer local Room lists scoped to the active profile/email
                    withContext(Dispatchers.IO) {
                        val scopedLists = runCatching {
                            db.syncedWatchlistDao().getWatchlistsForProfileAndEmail(activeProfile, activeEmail)
                        }.getOrDefault(emptyList())
                        scopedLists.forEach { wl ->
                            val items = runCatching { db.syncedWatchlistDao().getWatchlistItems(wl.watchlistId) }.getOrDefault(emptyList())
                            runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(wl, items, onlyIfNewer = true) }
                        }
                    }
                }
                runCatching { CloudTraktSyncWorker.enqueueNow(appContext) }
                runCatching { com.example.worker.OfflineSyncWorker.enqueueNow(appContext) }
                succeeded = true
            } finally {
                autoRefreshThrottle.markCompleted(cacheKey, success = succeeded)
            }
        }
    }

    /**
     * Auto Refresh right before App Closes / Backgrounds: immediately enqueues a guaranteed
     * WorkManager sync and flushes Room/Firestore (and optional Trakt) synced data.
     */
    fun syncAllSyncedDataBeforeClose() {
        val now = System.currentTimeMillis()
        val prev = lastAppCloseSyncMs.get()
        if ((now - prev) < 5_000L || !lastAppCloseSyncMs.compareAndSet(prev, now)) return
        val fallbackTraktActive = _uiState.value.isTraktActive
        val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
            _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
        )
        runCatching { CloudTraktSyncWorker.enqueueNow(appContext) }
        runCatching { com.example.worker.OfflineSyncWorker.enqueueNow(appContext) }
        appCloseSyncScope.launch {
            val traktActive = runCatching { prefs.isTraktActive() }.getOrDefault(fallbackTraktActive)
            if (traktActive) {
                runCatching {
                    traktListSyncRepo.pullTraktListsIntoLocalAndCloud(
                        profileId = activeProfile,
                        ownerEmail = activeEmail
                    )
                }
            }
            val allLists = runCatching {
                db.syncedWatchlistDao().getWatchlistsForProfileAndEmail(activeProfile, activeEmail)
            }.getOrDefault(emptyList())
            allLists.forEach { wl ->
                val items = runCatching { db.syncedWatchlistDao().getWatchlistItems(wl.watchlistId) }.getOrDefault(emptyList())
                runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(wl, items, onlyIfNewer = true) }
            }
        }
    }

    /**
     * Persists clean startup defaults when exiting via the Home exit confirmation dialog so
     * the next cold start opens on Home with Shows selected, saved/default filters applied,
     * and Continue Watching as the active Home rail.
     */
    fun prepareCleanStartupResetForExit(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            runCatching {
                val savedDefault = prefs.getDefaultFilter()
                val hideCam = prefs.getHideCam()
                val resetFilters = (savedDefault ?: EmberFilters(type = "show", hideCam = hideCam))
                    .copy(type = "show", hideCam = savedDefault?.hideCam ?: hideCam)
                prefs.persistCleanStartupResetForExit()
                _uiState.update { state ->
                    state.copy(
                        currentScreen = EmberScreen.Home,
                        activeMediaType = com.example.model.MediaType.SHOW,
                        lastViewedHomeRailId = "continue_watching",
                        startupForceContinueWatching = true,
                        query = "",
                        filters = resetFilters,
                        discoverFilters = resetFilters,
                        globalStreamingServices = resetFilters.services,
                        pendingDrillDownReturn = null
                    )
                }
                syncAllSyncedDataBeforeClose()
            }
            onComplete()
        }
    }

    // ---- Pillar 3 & 5: Unified Local/Cloud Watchlists & Reorderable Home Rails ----

    fun selectSyncedWatchlist(watchlistId: String) {
        selectUnifiedWatchlist(watchlistId)
    }

    fun selectUnifiedWatchlist(watchlistId: String) {
        viewModelScope.launch {
            val posterMap = roomPosterMapFlow.value
            if (watchlistId.startsWith("vsee_list_")) {
                val listId = watchlistId.removePrefix("vsee_list_").toIntOrNull()
                if (listId != null) {
                    val cached = vseeListCardsByIdFlow.value[listId]
                        .orEmpty()
                        .map { applyCachedPoster(it, posterMap) }
                    _uiState.update {
                        it.copy(
                            selectedUnifiedWatchlistId = watchlistId,
                            selectedUnifiedWatchlistCards = cached,
                            selectedVseeListId = listId
                        )
                    }
                    if (cached.isEmpty()) {
                        ensureVseeListCardsLoaded(listId)
                    } else {
                        backfillMissingPosters(cached)
                        if (hasActiveStreamingServiceFilter()) {
                            hydrateMissingStreamingServicesForActiveLists(extraCards = cached)
                        }
                    }
                }
                return@launch
            }

            val isSeasonalSelection = watchlistId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS
            val roomCards = runCatching {
                db.syncedWatchlistDao().getWatchlistItems(watchlistId).map { entity ->
                    val base = if (isSeasonalSelection) {
                        com.example.data.repository.SeasonalWatchlistMerger.toNormalizedEmberCard(entity)
                    } else {
                        entity.toEmberCard()
                    }
                    applyCachedPoster(base, posterMap)
                }
            }.getOrDefault(emptyList())
            val resolvedCards = when {
                isSeasonalSelection -> {
                    val liveSeasonal = builtinRailCardsFlow.value[watchlistId].orEmpty()
                    val combined = if (liveSeasonal.size > roomCards.size) {
                        (roomCards + liveSeasonal).distinctBy { it.key }
                    } else {
                        roomCards.ifEmpty { liveSeasonal }
                    }
                    val localVodIndex = buildLocalVodCatalogIndex(
                        buildList {
                            addAll(vseeCatalogCardsFlow.value)
                            addAll(_uiState.value.cards)
                        }.distinctBy { it.key }
                    )
                    val hideCam = _uiState.value.filters.hideCam
                    val kidsActive = _uiState.value.isKidsModeActive
                    com.example.data.repository.VSeeBoxCatalogCrossReferencer
                        .crossReferenceRail(
                            cards = combined,
                            index = localVodIndex,
                            railId = watchlistId,
                            todayIso = WatchProgressRepository.todayIsoDate()
                        )
                        .filter { card ->
                            (!hideCam || !card.isCamRelease) &&
                                (!kidsActive || KidsContentFilter.isAllowedForKids(certification = null, genres = card.genres))
                        }
                }
                roomCards.isNotEmpty() -> roomCards
                watchlistId == "trakt_watchlist" -> traktListsFlow.value.first.map {
                    applyCachedPoster(it.emberCard, posterMap)
                }
                watchlistId.startsWith("trakt_list_") -> {
                    val traktId = watchlistId.removePrefix("trakt_list_")
                    traktListsFlow.value.second.firstOrNull { it.id == traktId }
                        ?.items.orEmpty()
                        .map { applyCachedPoster(it.emberCard, posterMap) }
                }
                else -> emptyList()
            }
            _uiState.update {
                it.copy(
                    selectedSyncedWatchlistId = watchlistId,
                    selectedSyncedWatchlistCards = resolvedCards,
                    selectedUnifiedWatchlistId = watchlistId,
                    selectedUnifiedWatchlistCards = resolvedCards
                )
            }
            if (isSeasonalSelection && resolvedCards.size < com.example.data.repository.SeasonalWatchlistMerger.DEFAULT_MIN_HEALTHY_AUTO_COUNT) {
                ensureBuiltinRailLoaded(HomeRailConfigItem.BUILTIN_SEASONAL_PICKS, forceRefresh = true)
            }
            if (resolvedCards.isNotEmpty()) {
                backfillMissingPosters(resolvedCards)
                if (hasActiveStreamingServiceFilter()) {
                    hydrateMissingStreamingServicesForActiveLists(extraCards = resolvedCards)
                }
            }
        }
    }

    fun createLocalWatchlist(name: String) {
        createUnifiedWatchlist(name)
    }

    /**
     * Creates a new watchlist in local Room, syncs to Firestore if signed in,
     * and mirrors to Trakt personal lists when connected to Trakt.tv.
     */
    fun createUnifiedWatchlist(name: String) {
        val trimmed = WatchlistNameSanitizer.clean(name, fallback = "").trim().take(25)
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val activeProfId = _uiState.value.activeProfileId
            val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                _uiState.value.activeAccountEmail.ifBlank { _uiState.value.googleUser?.email.orEmpty() }
            )
            val id = UserProfileEntity.scopeKey(activeProfId, "wl_local_$now")
            val currentCount = runCatching {
                db.syncedWatchlistDao().getWatchlistsForProfileAndEmail(activeProfId, activeEmail).size
            }.getOrDefault(0)
            var traktId = ""
            var traktSlug = ""
            var source = SyncedWatchlistEntity.SOURCE_LOCAL
            if (_uiState.value.isTraktActive && runCatching { prefs.isTraktActive() }.getOrDefault(false)) {
                val traktCreated = runCatching { traktHub.createCustomList(trimmed) }.getOrNull()
                if (traktCreated != null) {
                    traktId = traktCreated.first
                    traktSlug = traktCreated.second
                    source = SyncedWatchlistEntity.SOURCE_TRAKT
                }
            }
            val entity = SyncedWatchlistEntity(
                watchlistId = id,
                profileId = activeProfId,
                ownerEmail = activeEmail,
                name = trimmed,
                description = "Custom vSeeTrakr watchlist",
                source = source,
                traktListId = traktId,
                traktSlug = traktSlug,
                showOnHome = true,
                homeOrder = currentCount,
                itemCount = 0,
                createdAtMs = now,
                updatedAtMs = now
            )
            db.syncedWatchlistDao().upsertWatchlist(entity)
            runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(entity, emptyList()) }
            _uiState.update {
                it.copy(
                    selectedSyncedWatchlistId = id,
                    selectedUnifiedWatchlistId = id
                )
            }
            val syncSuffix = buildList {
                if (isFirebaseSignedIn()) add("Cloud")
                if (traktSlug.isNotBlank()) add("Trakt")
            }.joinToString(" & ")
            showMessage(
                if (syncSuffix.isNotBlank()) "Created \"$trimmed\" (synced to $syncSuffix)"
                else "Created watchlist \"$trimmed\""
            )
        }
    }

    fun toggleCardInSyncedWatchlist(watchlistId: String, card: EmberCard) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val list = db.syncedWatchlistDao().getWatchlist(watchlistId) ?: run {
                if (watchlistId == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS) {
                    val activeHoliday = SeasonalHoliday.currentForIsoDate()
                    val created = SyncedWatchlistEntity(
                        watchlistId = watchlistId,
                        name = "Seasonal Picks",
                        description = "${activeHoliday.displayName} (${activeHoliday.windowLabel})",
                        source = SyncedWatchlistEntity.SOURCE_SEASONAL,
                        showOnHome = true,
                        homeOrder = 1,
                        itemCount = 0,
                        createdAtMs = now,
                        updatedAtMs = now,
                        profileId = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                    )
                    db.syncedWatchlistDao().upsertWatchlist(created)
                    created
                } else {
                    return@launch
                }
            }
            val items = db.syncedWatchlistDao().getWatchlistItems(watchlistId)
            val mediaKey = card.toProgressMediaKey()
            val exists = items.any { it.mediaKey == mediaKey }
            if (exists) {
                db.syncedWatchlistDao().deleteWatchlistItem(watchlistId, mediaKey)
                val remaining = db.syncedWatchlistDao().getWatchlistItems(watchlistId)
                db.syncedWatchlistDao().upsertWatchlist(list.copy(itemCount = remaining.size, updatedAtMs = now))
                runCatching {
                    traktListSyncRepo.pushWatchlistMutation(
                        watchlistId = watchlistId,
                        mediaType = if (card.isShow) "show" else "movie",
                        tmdbId = card.tmdbId,
                        traktId = _uiState.value.activeTraktId,
                        added = false
                    )
                }
                showMessage("Removed ${card.title} from ${list.name}")
            } else {
                val newItem = SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, mediaKey),
                    watchlistId = watchlistId,
                    mediaKey = mediaKey,
                    mediaType = if (card.isShow) "show" else "movie",
                    title = card.title,
                    year = card.year ?: 0,
                    tmdbId = card.tmdbId,
                    traktId = _uiState.value.activeTraktId,
                    imdbId = card.imdbId.orEmpty(),
                    posterUrl = card.posterAt(342),
                    rating = card.imdb ?: 0.0,
                    position = items.size,
                    addedAtMs = now,
                    isCam = card.isCamRelease,
                    isAutoGenerated = false,
                    seasonKey = "",
                    genresCsv = card.genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(","),
                    releaseDate = card.releaseDate.orEmpty()
                )
                db.syncedWatchlistDao().upsertWatchlistItem(newItem)
                val updated = db.syncedWatchlistDao().getWatchlistItems(watchlistId)
                db.syncedWatchlistDao().upsertWatchlist(list.copy(itemCount = updated.size, updatedAtMs = now))
                runCatching {
                    traktListSyncRepo.pushWatchlistMutation(
                        watchlistId = watchlistId,
                        mediaType = if (card.isShow) "show" else "movie",
                        tmdbId = card.tmdbId,
                        traktId = _uiState.value.activeTraktId,
                        added = true
                    )
                }
                showMessage("Added ${card.title} to ${list.name}")
            }
        }
    }

    fun toggleWatchlistOnHome(watchlistId: String, showOnHome: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val currentConfigs = _uiState.value.homeRailConfigs
            val currentEnabledOrder = currentConfigs.filter { it.isEnabled }.map { it.railId }.toMutableList()
            val updatedEnabledOrder = if (showOnHome) {
                if (watchlistId !in currentEnabledOrder) currentEnabledOrder.add(watchlistId)
                currentEnabledOrder
            } else {
                currentEnabledOrder.filter { it != watchlistId }.toMutableList()
            }
            val disabledIds = if (!showOnHome) {
                currentConfigs
                    .filter { !it.isEnabled && it.railId != watchlistId }
                    .map { it.railId } + watchlistId
            } else {
                currentConfigs
                    .filter { !it.isEnabled && it.railId != watchlistId }
                    .map { it.railId }
            }
            val fullOrderIds = (updatedEnabledOrder + disabledIds).distinct()

            prefs.setEnabledHomeRailIds(updatedEnabledOrder)
            prefs.setHomeWatchlistOrder(fullOrderIds)
            if (!showOnHome && _uiState.value.defaultStartupWatchlistId == watchlistId) {
                prefs.setDefaultStartupWatchlistId(null)
                _uiState.update { it.copy(defaultStartupWatchlistId = "") }
            }

            // Mirror toggle & order onto Room SyncedWatchlistEntity if present
            val wl = db.syncedWatchlistDao().getWatchlist(watchlistId)
            if (wl != null) {
                db.syncedWatchlistDao().setShowOnHome(watchlistId, showOnHome, now)
                updatedEnabledOrder.forEachIndexed { idx, id ->
                    db.syncedWatchlistDao().setHomeOrder(id, idx, now)
                }
                val updatedWl = db.syncedWatchlistDao().getWatchlist(watchlistId) ?: wl.copy(showOnHome = showOnHome)
                val items = db.syncedWatchlistDao().getWatchlistItems(watchlistId)
                runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(updatedWl, items) }
            } else {
                val combinedDef = _uiState.value.combinedWatchlists.firstOrNull { it.id == watchlistId }
                if (combinedDef != null) {
                    val updatedDef = combinedDef.copy(showOnHome = showOnHome, updatedAtMs = now)
                    prefs.saveCombinedWatchlist(updatedDef)
                    if (isFirebaseSignedIn()) {
                        val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                        runCatching {
                            firestoreRepo?.upsertCombinedWatchlist(
                                profileId = activeProfile,
                                definition = updatedDef
                            )
                        }
                    }
                }
            }

            // Eagerly fetch titles if enabling a Watch on vSeeBox list or Built-in Curated Rail
            if (showOnHome && watchlistId.startsWith("vsee_list_")) {
                watchlistId.removePrefix("vsee_list_").toIntOrNull()?.let { ensureVseeListCardsLoaded(it) }
            }
            if (showOnHome && HomeRailConfigItem.isBuiltinRailId(watchlistId)) {
                ensureBuiltinRailLoaded(watchlistId)
            }

            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.updateHomePreferences(
                        homeWatchlistIdsJson = UserPreferencesDataStore.encodeIdListJson(updatedEnabledOrder),
                        homeWatchlistOrderJson = UserPreferencesDataStore.encodeIdListJson(fullOrderIds),
                        watchedThreshold = _uiState.value.watchedThreshold
                    )
                }
            }
        }
    }

    fun moveHomeWatchlistRail(watchlistId: String, moveUp: Boolean) {
        viewModelScope.launch {
            val configs = _uiState.value.homeRailConfigs
            val enabledList = configs.filter { it.isEnabled }.map { it.railId }.toMutableList()
            val idx = enabledList.indexOf(watchlistId)
            if (idx < 0) return@launch
            val targetIdx = if (moveUp) idx - 1 else idx + 1
            if (targetIdx !in enabledList.indices) return@launch
            val moved = enabledList.removeAt(idx)
            enabledList.add(targetIdx, moved)

            val disabledIds = configs.filter { !it.isEnabled }.map { it.railId }
            val newOrderIds = (enabledList + disabledIds).distinct()
            val now = System.currentTimeMillis()

            enabledList.forEachIndexed { index, id ->
                db.syncedWatchlistDao().setHomeOrder(id, index, now)
            }
            prefs.setEnabledHomeRailIds(enabledList)
            prefs.setHomeWatchlistOrder(newOrderIds)

            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.updateHomePreferences(
                        homeWatchlistIdsJson = UserPreferencesDataStore.encodeIdListJson(enabledList),
                        homeWatchlistOrderJson = UserPreferencesDataStore.encodeIdListJson(newOrderIds),
                        watchedThreshold = _uiState.value.watchedThreshold
                    )
                }
            }
        }
    }

    // ---- Pillar 4: Manage Lists (Add, 5-Source Import, Export JSON/CSV, Safe Delete) ----

    fun openManageLists(initialTab: String = "manage") {
        _uiState.update {
            it.copy(
                showManageListsOverlay = true,
                showImportOverlay = false,
                manageListsInitialTab = initialTab,
                importError = null,
                importSuccessMessage = null,
                activeExportError = null
            )
        }
        ensureLocalTransferServerStarted()
    }

    fun closeManageLists() {
        stopLocalTransferServer()
        _uiState.update {
            it.copy(
                showManageListsOverlay = false,
                showImportOverlay = false,
                importServerState = LocalImportServerState(),
                importPreview = null,
                isImportLoading = false,
                importError = null,
                importSuccessMessage = null,
                isExportingWatchlist = false,
                activeExportError = null
            )
        }
    }

    fun openImportOverlay() {
        openManageLists(initialTab = "import")
    }

    fun closeImportOverlay() {
        closeManageLists()
    }

    private fun createLocalImportServer(): LocalImportHttpServer = LocalImportHttpServer(
        requestedPort = LocalImportHttpServer.DEFAULT_PORT,
        onPayloadReceived = { payload ->
            handleUploadedPayload(payload)
        },
        onAvatarUploaded = { profileId, bytes, fileName ->
            handleUploadedProfileAvatar(profileId, bytes, fileName)
        }
    )

    private fun handleUploadedProfileAvatar(profileId: String, bytes: ByteArray, fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(appContext.filesDir, "avatars").apply { mkdirs() }
                val safeProfile = profileId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "primary" }
                val ext = fileName.substringAfterLast('.', "img")
                    .replace(Regex("[^a-zA-Z0-9]"), "")
                    .take(5)
                    .ifBlank { "img" }
                val outFile = java.io.File(dir, "avatar_${safeProfile}_${System.currentTimeMillis()}.$ext")
                outFile.writeBytes(bytes)
                prefs.setProfileAvatarUrl(profileId, outFile.absolutePath)
                showMessage("Updated profile avatar")
            }.onFailure { err ->
                showMessage("Failed to save uploaded avatar: ${err.message ?: "storage error"}")
            }
        }
    }

    fun setPreferredVoiceApp(packageName: String?) {
        viewModelScope.launch {
            prefs.setPreferredVoiceAppPackage(packageName)
            showMessage(
                if (packageName.isNullOrBlank()) "Voice Search reset to System Default"
                else "Preferred Voice Search app saved"
            )
        }
    }

    fun resetPreferredVoiceApp() {
        setPreferredVoiceApp(null)
    }

    fun setProfileAvatar(profileId: String, avatarUrlOrPath: String?) {
        viewModelScope.launch {
            prefs.setProfileAvatarUrl(profileId, avatarUrlOrPath)
            showMessage(if (avatarUrlOrPath.isNullOrBlank()) "Avatar reset to initials" else "Profile avatar updated")
        }
    }

    fun startAvatarQrUploadServer(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (localImportServer == null || !_uiState.value.importServerState.isRunning) {
                localImportServer?.stop()
                val server = createLocalImportServer()
                server.setAvatarUploadTarget(profileId)
                val serverState = server.start()
                localImportServer = server
                _uiState.update { it.copy(importServerState = serverState) }
            } else {
                localImportServer?.setAvatarUploadTarget(profileId)
            }
        }
    }

    fun importProfileAvatarFromGoogleDrive(profileId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isGoogleDriveBusy = true, googleDriveStatusMessage = null) }
            val email = _uiState.value.googleUser?.email
                ?.takeIf { it.isNotBlank() }
                ?: _uiState.value.activeAccountEmail.takeIf { it.isNotBlank() }
            when (val res = googleDriveBackupManager.importLatestAvatarImage(email, profileId)) {
                is com.example.data.remote.GoogleDriveAvatarResult.Success -> {
                    prefs.setProfileAvatarUrl(profileId, res.localFilePath)
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = "Loaded avatar ${res.fileName} from Google Drive."
                        )
                    }
                    showMessage("Updated avatar from Google Drive")
                }
                is com.example.data.remote.GoogleDriveAvatarResult.FallbackToQr -> {
                    startAvatarQrUploadServer(profileId)
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = res.reason
                        )
                    }
                    showMessage(res.reason)
                }
                is com.example.data.remote.GoogleDriveAvatarResult.Error -> {
                    startAvatarQrUploadServer(profileId)
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = "${res.message} Falling back to QR upload."
                        )
                    }
                    showMessage(res.message)
                }
            }
        }
    }

    fun exportWatchlistToGoogleDrive(watchlistId: String, format: String = "json") {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveBusy = true,
                    isExportingWatchlist = true,
                    googleDriveStatusMessage = null,
                    activeExportError = null
                )
            }
            val (cleanName, cards) = resolveWatchlistCardsForExport(watchlistId)
            val artifact = watchlistImportRepo.buildExportArtifact(
                watchlistId = watchlistId,
                watchlistName = cleanName,
                items = cards,
                format = format
            )
            val driveFileName = if (artifact.fileName.startsWith(com.example.data.remote.GoogleDriveBackupManager.BACKUP_PREFIX)) {
                artifact.fileName
            } else {
                "${com.example.data.remote.GoogleDriveBackupManager.BACKUP_PREFIX}${artifact.fileName}"
            }
            val email = _uiState.value.googleUser?.email
                ?.takeIf { it.isNotBlank() }
                ?: _uiState.value.activeAccountEmail.takeIf { it.isNotBlank() }
            when (
                val res = googleDriveBackupManager.exportTextFile(
                    accountEmail = email,
                    fileName = driveFileName,
                    mimeType = artifact.contentType,
                    content = artifact.content
                )
            ) {
                is com.example.data.remote.GoogleDriveExportResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            isExportingWatchlist = false,
                            activeExportFileName = res.fileName,
                            activeExportWatchlistName = artifact.watchlistName,
                            activeExportFormat = artifact.format,
                            googleDriveStatusMessage = "Exported ${res.fileName} to Google Drive (${res.accountEmail})."
                        )
                    }
                    showMessage("Exported \"${artifact.watchlistName}\" to Google Drive")
                }
                is com.example.data.remote.GoogleDriveExportResult.FallbackToQr -> {
                    // Automatically fall back to existing QR/HTTP companion download + local file
                    performWatchlistExport(watchlistId, format, saveToDevice = true)
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = res.reason
                        )
                    }
                    showMessage(res.reason)
                }
                is com.example.data.remote.GoogleDriveExportResult.Error -> {
                    performWatchlistExport(watchlistId, format, saveToDevice = true)
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = "${res.message} Staged local QR download instead."
                        )
                    }
                    showMessage(res.message)
                }
            }
        }
    }

    fun importWatchlistFromGoogleDrive() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGoogleDriveBusy = true,
                    googleDriveStatusMessage = null,
                    importError = null
                )
            }
            val email = _uiState.value.googleUser?.email
                ?.takeIf { it.isNotBlank() }
                ?: _uiState.value.activeAccountEmail.takeIf { it.isNotBlank() }
            when (val res = googleDriveBackupManager.importLatestWatchlistBackup(email)) {
                is com.example.data.remote.GoogleDriveImportResult.Success -> {
                    val detectedSource = when {
                        res.fileName.lowercase(Locale.US).contains("imdb") -> WatchlistImportSource.IMDB_CSV
                        res.fileName.lowercase(Locale.US).contains("letterboxd") -> WatchlistImportSource.LETTERBOXD_CSV
                        else -> WatchlistImportSource.CUSTOM_JSON_CSV
                    }
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = "Loaded ${res.fileName} from Google Drive (${res.accountEmail})."
                        )
                    }
                    previewImportFromRawText(
                        source = detectedSource,
                        rawText = res.content,
                        listName = res.fileName.substringBeforeLast('.')
                    )
                }
                is com.example.data.remote.GoogleDriveImportResult.FallbackToQr -> {
                    ensureLocalTransferServerStarted()
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = res.reason
                        )
                    }
                    showMessage(res.reason)
                }
                is com.example.data.remote.GoogleDriveImportResult.Error -> {
                    ensureLocalTransferServerStarted()
                    _uiState.update {
                        it.copy(
                            isGoogleDriveBusy = false,
                            googleDriveStatusMessage = "${res.message} Ready for QR/HTTP upload."
                        )
                    }
                    showMessage(res.message)
                }
            }
        }
    }

    private fun ensureLocalTransferServerStarted() {
        if (localImportServer != null && _uiState.value.importServerState.isRunning) return
        viewModelScope.launch(Dispatchers.IO) {
            localImportServer?.stop()
            val server = createLocalImportServer()
            val serverState = server.start()
            localImportServer = server
            _uiState.update { it.copy(importServerState = serverState) }
        }
    }

    private fun stopLocalTransferServer() {
        viewModelScope.launch(Dispatchers.IO) {
            localImportServer?.stop()
            localImportServer = null
        }
    }

    /**
     * Creates or updates a persistent Combined Watchlist backed by 2+ member watchlists
     * and a designated default source list, saving locally in DataStore and syncing to Firestore when signed in.
     */
    fun saveCombinedWatchlist(
        existingId: String?,
        name: String,
        memberListIds: List<String>,
        defaultSourceListId: String,
        showOnHome: Boolean = true
    ) {
        val cleanName = WatchlistNameSanitizer.clean(name, fallback = "")
        val cleanMembers = memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val existingCombinedIds = _uiState.value.combinedWatchlists.map { it.id }.toSet()
        val validationError = CombinedWatchlistEngine.validate(
            name = cleanName,
            memberListIds = cleanMembers,
            defaultSourceListId = defaultSourceListId,
            combinedListIds = existingCombinedIds
        )
        if (validationError != null) {
            showMessage(validationError)
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = existingId?.let { id ->
                _uiState.value.combinedWatchlists.firstOrNull { it.id == id }
            }
            val id = existing?.id ?: CombinedWatchlistEngine.generateId(cleanName, nowMs = now)
            val definition = CombinedWatchlistDefinition(
                id = id,
                name = cleanName,
                memberListIds = cleanMembers,
                defaultSourceListId = defaultSourceListId.trim(),
                showOnHome = showOnHome,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now
            )
            prefs.saveCombinedWatchlist(definition)

            val hasCustom = prefs.hasCustomHomeRailSelectionFlow.first()
            if (hasCustom) {
                val enabled = prefs.getEnabledHomeRailIds()
                if (showOnHome && id !in enabled) {
                    prefs.setEnabledHomeRailIds(enabled + id)
                } else if (!showOnHome && id in enabled) {
                    prefs.setEnabledHomeRailIds(enabled - id)
                }
            }

            if (isFirebaseSignedIn()) {
                val activeProfile = _uiState.value.activeProfileId.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
                val mergedCount = resolveCombinedWatchlistCardsForExport(definition).size
                runCatching {
                    firestoreRepo?.upsertCombinedWatchlist(
                        profileId = activeProfile,
                        definition = definition,
                        mergedItemCount = mergedCount
                    )
                }
            }

            showMessage(
                if (existing != null) "Updated combined watchlist \"$cleanName\""
                else "Saved combined watchlist \"$cleanName\""
            )
        }
    }

    private suspend fun resolveCombinedWatchlistCardsForExport(
        definition: CombinedWatchlistDefinition
    ): List<EmberCard> {
        val memberCardLists = definition.memberListIds.map { memberId ->
            resolveWatchlistCardsForExport(memberId).second
        }
        return CombinedWatchlistEngine.mergeAndDeduplicate(memberCardLists)
    }

    private suspend fun resolveWatchlistCardsForExport(watchlistId: String): Pair<String, List<EmberCard>> {
        val combinedDef = _uiState.value.combinedWatchlists.firstOrNull { it.id == watchlistId }
            ?: runCatching { prefs.getCombinedWatchlists().firstOrNull { it.id == watchlistId } }.getOrNull()
        if (combinedDef != null) {
            val merged = resolveCombinedWatchlistCardsForExport(combinedDef)
            return WatchlistNameSanitizer.clean(combinedDef.name, fallback = "Combined Watchlist") to merged
        }
        val unified = _uiState.value.unifiedWatchlists.firstOrNull { it.id == watchlistId }
        val posterMap = roomPosterMapFlow.value
        if (watchlistId.startsWith("vsee_list_")) {
            val vseeId = watchlistId.removePrefix("vsee_list_").toIntOrNull()
            val vseeName = unified?.cleanName
                ?: vseeListsFlow.value.firstOrNull { it.id == vseeId }?.name?.let { WatchlistNameSanitizer.clean(it) }
                ?: "Watchlist"
            val cards = vseeId?.let { id ->
                vseeListCardsByIdFlow.value[id].orEmpty().map { applyCachedPoster(it, posterMap) }
            }.orEmpty()
            return vseeName to cards
        }
        val roomWl = runCatching { db.syncedWatchlistDao().getWatchlist(watchlistId) }.getOrNull()
        val roomItems = runCatching { db.syncedWatchlistDao().getWatchlistItems(watchlistId) }.getOrDefault(emptyList())
        val name = WatchlistNameSanitizer.clean(
            roomWl?.name ?: unified?.cleanName ?: "Watchlist",
            fallback = "Watchlist"
        )
        val cards = when {
            roomItems.isNotEmpty() -> roomItems.map { applyCachedPoster(it.toEmberCard(), posterMap) }
            watchlistId == "trakt_watchlist" -> traktListsFlow.value.first.map { applyCachedPoster(it.emberCard, posterMap) }
            watchlistId.startsWith("trakt_list_") -> {
                val id = watchlistId.removePrefix("trakt_list_")
                traktListsFlow.value.second.firstOrNull { it.id == id }?.items.orEmpty()
                    .map { applyCachedPoster(it.emberCard, posterMap) }
            }
            else -> emptyList()
        }
        return name to cards
    }

    fun exportWatchlist(
        watchlistId: String,
        format: String = "json",
        saveToDevice: Boolean = true
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingWatchlist = true, activeExportError = null) }
            val result = performWatchlistExport(watchlistId, format, saveToDevice)
            if (result == null) {
                _uiState.update {
                    it.copy(
                        isExportingWatchlist = false,
                        activeExportError = "Could not export watchlist."
                    )
                }
            } else {
                showMessage("Exported \"${result.first}\" (${result.second.uppercase(Locale.US)})")
            }
        }
    }

    private suspend fun performWatchlistExport(
        watchlistId: String,
        format: String,
        saveToDevice: Boolean
    ): Pair<String, String>? {
        return runCatching {
            val (cleanName, cards) = resolveWatchlistCardsForExport(watchlistId)
            val artifact = watchlistImportRepo.buildExportArtifact(
                watchlistId = watchlistId,
                watchlistName = cleanName,
                items = cards,
                format = format
            )
            // Ensure local HTTP server is running so QR download works immediately
            var server = localImportServer
            var serverState = _uiState.value.importServerState
            if (server == null || !serverState.isRunning) {
                withContext(Dispatchers.IO) {
                    val created = createLocalImportServer()
                    serverState = created.start()
                    localImportServer = created
                    server = created
                }
            }
            server?.setExportPayload(
                ExportedWatchlistPayload(
                    watchlistId = watchlistId,
                    watchlistName = artifact.watchlistName,
                    fileName = artifact.fileName,
                    contentType = artifact.contentType,
                    content = artifact.content,
                    format = artifact.format
                )
            )
            val savedFile = if (saveToDevice) {
                watchlistImportRepo.saveExportToDeviceStorage(appContext, artifact).getOrNull()
            } else {
                null
            }
            val downloadUrl = serverState.buildExportUrl().takeIf { it.isNotBlank() }
            _uiState.update {
                it.copy(
                    isExportingWatchlist = false,
                    importServerState = serverState,
                    activeExportFileName = artifact.fileName,
                    activeExportWatchlistName = artifact.watchlistName,
                    activeExportFormat = artifact.format,
                    activeExportSavedPath = savedFile?.absolutePath,
                    activeExportDownloadUrl = downloadUrl,
                    activeExportError = null
                )
            }
            artifact.watchlistName to artifact.format
        }.getOrNull()
    }

    /**
     * Deletes a watchlist after the user chooses "Export & Delete" or "Delete Without Exporting".
     * Cleans up Room, Firestore, Trakt (when connected with a personal list slug), and Home Rail preferences.
     */
    fun deleteWatchlist(
        watchlistId: String,
        exportFirst: Boolean,
        exportFormat: String = "json"
    ) {
        viewModelScope.launch {
            val unified = _uiState.value.unifiedWatchlists.firstOrNull { it.id == watchlistId }
            val isCombined = unified?.isCombined == true ||
                _uiState.value.combinedWatchlists.any { it.id == watchlistId }
            val displayName = unified?.cleanName ?: "Watchlist"
            if (exportFirst) {
                performWatchlistExport(watchlistId, exportFormat, saveToDevice = true)
            }

            if (isCombined) {
                // Safe delete: remove ONLY the combined watchlist definition without deleting member source lists
                prefs.deleteCombinedWatchlist(watchlistId)
                if (isFirebaseSignedIn()) {
                    runCatching { firestoreRepo?.deleteCombinedWatchlist(watchlistId) }
                }
            } else if (watchlistId.startsWith("vsee_list_")) {
                val listId = watchlistId.removePrefix("vsee_list_").toIntOrNull()
                if (listId != null) {
                    vseeListsFlow.update { lists -> lists.filterNot { it.id == listId } }
                    vseeListCardsByIdFlow.update { map -> map - listId }
                    _uiState.update { st ->
                        st.copy(
                            vseeLists = st.vseeLists.filterNot { it.id == listId },
                            selectedVseeListId = if (st.selectedVseeListId == listId) null else st.selectedVseeListId
                        )
                    }
                }
            } else {
                val roomWl = runCatching { db.syncedWatchlistDao().getWatchlist(watchlistId) }.getOrNull()
                val now = System.currentTimeMillis()
                runCatching {
                    db.syncedWatchlistDao().clearWatchlistItems(watchlistId)
                    db.syncedWatchlistDao().softDeleteWatchlist(watchlistId, now)
                }
                if (isFirebaseSignedIn()) {
                    val tombstoneProfile = roomWl?.profileId?.ifBlank { _uiState.value.activeProfileId }
                        ?: _uiState.value.activeProfileId
                    val tombstoneOwner = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                        roomWl?.ownerEmail?.ifBlank { _uiState.value.activeAccountEmail }
                            ?: _uiState.value.activeAccountEmail
                    )
                    runCatching {
                        firestoreRepo?.upsertCloudWatchlist(
                            doc = com.example.data.repository.CloudWatchlistDoc(
                                watchlistId = watchlistId,
                                name = roomWl?.name ?: displayName,
                                description = roomWl?.description.orEmpty(),
                                source = roomWl?.source ?: SyncedWatchlistEntity.SOURCE_LOCAL,
                                traktListId = roomWl?.traktListId.orEmpty(),
                                traktSlug = roomWl?.traktSlug.orEmpty(),
                                isVipList = roomWl?.isVipList == true,
                                showOnHome = false,
                                homeOrder = roomWl?.homeOrder ?: 0,
                                itemCount = 0,
                                itemsJson = "[]",
                                updatedAtMs = now,
                                profileId = tombstoneProfile,
                                ownerEmail = tombstoneOwner,
                                isDeleted = true
                            ),
                            profileId = tombstoneProfile
                        )
                    }
                    runCatching {
                        firestoreRepo?.upsertProfileWatchlist(
                            profileId = tombstoneProfile,
                            listId = watchlistId,
                            name = roomWl?.name ?: displayName,
                            type = roomWl?.source ?: SyncedWatchlistEntity.SOURCE_LOCAL,
                            ownerEmail = tombstoneOwner,
                            isRailEnabled = false,
                            isDeleted = true,
                            updatedAtMs = now
                        )
                    }
                }
                val slugToDelete = roomWl?.traktSlug?.takeIf { it.isNotBlank() }
                    ?: unified?.traktSlug?.takeIf { it.isNotBlank() }
                if (_uiState.value.isTraktActive &&
                    runCatching { prefs.isTraktActive() }.getOrDefault(false) &&
                    !slugToDelete.isNullOrBlank()
                ) {
                    runCatching { traktHub.deleteCustomList(slugToDelete) }
                }
            }

            // Remove from Home Rails enabled list and sort order
            val currentEnabled = prefs.getEnabledHomeRailIds().filterNot { it == watchlistId }
            val currentOrder = prefs.getHomeWatchlistOrder().filterNot { it == watchlistId }
            prefs.setEnabledHomeRailIds(currentEnabled)
            prefs.setHomeWatchlistOrder(currentOrder)
            if (isFirebaseSignedIn()) {
                runCatching {
                    firestoreRepo?.updateHomePreferences(
                        homeWatchlistIdsJson = UserPreferencesDataStore.encodeIdListJson(currentEnabled),
                        homeWatchlistOrderJson = UserPreferencesDataStore.encodeIdListJson(currentOrder),
                        watchedThreshold = _uiState.value.watchedThreshold
                    )
                }
            }

            showMessage(
                when {
                    isCombined && exportFirst -> "Exported & deleted \"$displayName\" (member lists kept)"
                    isCombined -> "Deleted \"$displayName\" (member lists kept)"
                    exportFirst -> "Exported & deleted \"$displayName\""
                    else -> "Deleted \"$displayName\""
                }
            )
        }
    }

    /**
     * Moves all items from [sourceWatchlistId] into [targetWatchlistId] (preserving deduplication
     * and syncing to Room + Firestore) and then deletes [sourceWatchlistId].
     */
    fun moveWatchlistItemsAndDelete(
        sourceWatchlistId: String,
        targetWatchlistId: String,
        exportFirst: Boolean = false,
        exportFormat: String = "json"
    ) {
        if (sourceWatchlistId == targetWatchlistId || targetWatchlistId.isBlank()) {
            deleteWatchlist(sourceWatchlistId, exportFirst = exportFirst, exportFormat = exportFormat)
            return
        }
        viewModelScope.launch {
            val (_, sourceCards) = resolveWatchlistCardsForExport(sourceWatchlistId)
            val targetName = _uiState.value.unifiedWatchlists
                .firstOrNull { it.id == targetWatchlistId }?.cleanName ?: "target watchlist"
            val now = System.currentTimeMillis()
            if (sourceCards.isNotEmpty()) {
                if (targetWatchlistId.startsWith("vsee_list_")) {
                    val vseeId = targetWatchlistId.removePrefix("vsee_list_").toIntOrNull()
                    if (vseeId != null) {
                        sourceCards.forEach { card ->
                            runCatching { api.addToList(vseeId, card) }
                        }
                        vseeListCardsByIdFlow.update { current ->
                            val merged = (current[vseeId].orEmpty() + sourceCards).distinctBy { it.key }
                            current + (vseeId to merged)
                        }
                    }
                } else {
                    val existingTargetItems = runCatching {
                        db.syncedWatchlistDao().getWatchlistItems(targetWatchlistId)
                    }.getOrDefault(emptyList())
                    val existingKeys = existingTargetItems.map { it.mediaKey }.toSet()
                    val newEntities = sourceCards.mapNotNull { card ->
                        val mk = card.toProgressMediaKey()
                        if (mk in existingKeys) null
                        else SyncedWatchlistItemEntity(
                            entryKey = SyncedWatchlistItemEntity.buildKey(targetWatchlistId, mk),
                            watchlistId = targetWatchlistId,
                            mediaKey = mk,
                            mediaType = if (card.isShow) "show" else "movie",
                            title = card.title,
                            year = card.year ?: 0,
                            tmdbId = card.tmdbId,
                            imdbId = card.imdbId.orEmpty(),
                            posterUrl = card.poster.orEmpty(),
                            rating = card.imdb ?: 0.0,
                            genresCsv = card.genres.joinToString(","),
                            addedAtMs = now
                        )
                    }
                    if (newEntities.isNotEmpty()) {
                        runCatching { db.syncedWatchlistDao().upsertWatchlistItems(newEntities) }
                        val allTargetItems = runCatching {
                            db.syncedWatchlistDao().getWatchlistItems(targetWatchlistId)
                        }.getOrDefault(existingTargetItems + newEntities)
                        val targetWl = runCatching { db.syncedWatchlistDao().getWatchlist(targetWatchlistId) }.getOrNull()
                        if (targetWl != null) {
                            val updatedTarget = targetWl.copy(itemCount = allTargetItems.size, updatedAtMs = now)
                            runCatching { db.syncedWatchlistDao().upsertWatchlist(updatedTarget) }
                            runCatching { traktListSyncRepo.pushWatchlistToFirestoreIfSignedIn(updatedTarget, allTargetItems) }
                        }
                    }
                }
                showMessage("Moved ${sourceCards.size} title(s) to \"$targetName\"")
            }
            deleteWatchlist(sourceWatchlistId, exportFirst = exportFirst, exportFormat = exportFormat)
        }
    }

    fun openBuiltinRail(railId: String) {
        val activeMedia = _uiState.value.activeMediaTypeKey
        when (HomeRailConfigItem.canonicalizeRailId(railId)) {
            HomeRailConfigItem.BUILTIN_SEASONAL_PICKS ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.SEASONAL_PICKS)
            HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.RECOMMENDED_FOR_YOU)
            HomeRailConfigItem.BUILTIN_IN_THEATERS_NOW ->
                openDiscover(mediaType = "movie", category = DiscoverCategory.IN_THEATRES_NOW)
            HomeRailConfigItem.BUILTIN_NEWLY_AVAILABLE ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.NEWLY_AVAILABLE)
            HomeRailConfigItem.BUILTIN_UPCOMING_TRAILERS ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.COMING_SOON)
            HomeRailConfigItem.BUILTIN_COMING_SOON ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.COMING_SOON)
            HomeRailConfigItem.BUILTIN_POPULAR_NOW ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.POPULAR)
            HomeRailConfigItem.BUILTIN_TOP_RATED ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.POPULAR)
            HomeRailConfigItem.BUILTIN_FULL_CATALOG ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.FULL_CATALOG)
            HomeRailConfigItem.BUILTIN_HALLMARK ->
                openDiscover(mediaType = activeMedia, category = DiscoverCategory.HALLMARK)
            else -> return
        }
    }

    private fun handleUploadedPayload(payload: UploadedWatchlistPayload) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImportLoading = true, importError = null, importSuccessMessage = null) }
            val preview = runCatching {
                watchlistImportRepo.previewUploadedPayload(payload, resolveViaTmdb = true)
            }.getOrNull()
            if (preview == null || preview.uniqueItems.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importError = preview?.notes?.ifBlank { "No valid titles found in ${payload.fileName}." }
                            ?: "Could not parse uploaded file ${payload.fileName}."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importPreview = preview,
                        importError = null
                    )
                }
                showMessage("Received ${preview.uniqueItems.size} unique titles from phone!")
            }
        }
    }

    fun previewImportFromTrakt(listSlug: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImportLoading = true, importError = null, importSuccessMessage = null) }
            val preview = runCatching { watchlistImportRepo.previewTraktImport(listSlug) }.getOrNull()
            if (preview == null || preview.uniqueItems.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importError = preview?.notes?.ifBlank { "No items found in selected Trakt list." }
                            ?: "Could not fetch Trakt list."
                    )
                }
            } else {
                _uiState.update { it.copy(isImportLoading = false, importPreview = preview) }
            }
        }
    }

    fun previewImportFromVseeBox() {
        viewModelScope.launch {
            _uiState.update { it.copy(isImportLoading = true, importError = null, importSuccessMessage = null) }
            val preview = runCatching {
                watchlistImportRepo.previewWatchOnVseeBox(bearerToken = session.token)
            }.getOrNull()
            if (preview == null || preview.uniqueItems.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importError = preview?.notes?.ifBlank { "No Watch on vSeeBox lists returned." }
                            ?: "Could not fetch Watch on vSeeBox lists."
                    )
                }
            } else {
                _uiState.update { it.copy(isImportLoading = false, importPreview = preview) }
            }
        }
    }

    fun previewImportFromRawText(source: WatchlistImportSource, rawText: String, listName: String = "") {
        if (rawText.isBlank()) {
            _uiState.update { it.copy(importError = "Paste CSV/JSON or upload a file from your phone first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isImportLoading = true, importError = null, importSuccessMessage = null) }
            val preview = runCatching {
                when (source) {
                    WatchlistImportSource.IMDB_CSV ->
                        watchlistImportRepo.previewImdbCsv(rawText, resolveViaTmdb = true, suggestedName = listName.ifBlank { "IMDb Import" })
                    WatchlistImportSource.LETTERBOXD_CSV ->
                        watchlistImportRepo.previewLetterboxdCsv(rawText, resolveViaTmdb = true, suggestedName = listName.ifBlank { "Letterboxd Import" })
                    WatchlistImportSource.CUSTOM_JSON_CSV ->
                        watchlistImportRepo.previewCustomJsonOrCsv(rawText, resolveViaTmdb = true, suggestedName = listName.ifBlank { "Custom Import" })
                    WatchlistImportSource.TRAKT ->
                        watchlistImportRepo.previewTraktImport(null)
                    WatchlistImportSource.VSEEBOX ->
                        watchlistImportRepo.parseWatchOnVseeBoxJson(rawText, listName.ifBlank { "Watch on vSeeBox Import" })
                }
            }.getOrNull()
            if (preview == null || preview.uniqueItems.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importError = preview?.notes?.ifBlank { "No valid titles found in pasted data." }
                            ?: "Could not parse pasted data."
                    )
                }
            } else {
                _uiState.update { it.copy(isImportLoading = false, importPreview = preview) }
            }
        }
    }

    fun commitWatchlistImport(targetWatchlistId: String?, newListName: String?, showOnHome: Boolean = true) {
        val preview = _uiState.value.importPreview ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportLoading = true, importError = null) }
            val result = runCatching {
                watchlistImportRepo.commitImport(
                    preview = preview,
                    targetWatchlistId = targetWatchlistId,
                    newListName = newListName,
                    showOnHome = showOnHome
                )
            }.getOrNull()
            if (result != null) {
                val msg = "Imported ${result.addedCount} titles into \"${result.watchlistName}\"" +
                    if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} duplicates skipped)" else ""
                _uiState.update {
                    it.copy(
                        isImportLoading = false,
                        importPreview = null,
                        importSuccessMessage = msg,
                        selectedSyncedWatchlistId = result.watchlistId
                    )
                }
                showMessage(msg)
            } else {
                _uiState.update {
                    it.copy(isImportLoading = false, importError = "Failed to save imported watchlist.")
                }
            }
        }
    }

    fun clearImportPreview() {
        _uiState.update { it.copy(importPreview = null, importError = null, importSuccessMessage = null) }
    }

    private fun buildFallbackImdbHeader(card: EmberCard, detail: EmberTitleDetail?): ImdbHeaderBarUiModel {
        return ImdbHeaderBarUiModel(
            imdbId = card.imdbId.orEmpty(),
            imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
            imdbVotes = card.votes?.takeIf { it > 0 }?.let { formatCompactVotes(it) }.orEmpty(),
            metascore = card.mc?.takeIf { it > 0.0 }?.toInt()?.toString().orEmpty(),
            rottenTomatoes = card.rt?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }.orEmpty(),
            year = card.year?.toString().orEmpty(),
            contentRating = detail?.rated.orEmpty(),
            runtime = card.runtime?.takeIf { it > 0 }?.let { "${it} min" }.orEmpty(),
            runtimeMinutes = card.runtime?.takeIf { it > 0 } ?: 0
        )
    }

    private fun mergeHeaderWithCardFallback(
        fetched: ImdbHeaderBarUiModel,
        card: EmberCard,
        detail: EmberTitleDetail?
    ): ImdbHeaderBarUiModel {
        val fb = buildFallbackImdbHeader(card, detail)
        val resolvedContentRating = fetched.contentRating.ifBlank { fb.contentRating }
        val resolvedDescriptors = if (card.isShow) {
            fetched.tvContentDescriptors.ifEmpty {
                com.example.ember.ui.TvContentDescriptor.parseDescriptors(
                    advisoryText = fetched.mpaaReason,
                    ratingString = resolvedContentRating
                ).map { it.code }
            }
        } else {
            emptyList()
        }
        return fetched.copy(
            imdbId = fetched.imdbId.ifBlank { fb.imdbId },
            imdbRating = fetched.imdbRating.ifBlank { fb.imdbRating },
            imdbVotes = fetched.imdbVotes.ifBlank { fb.imdbVotes },
            metascore = fetched.metascore.ifBlank { fb.metascore },
            rottenTomatoes = fetched.rottenTomatoes.ifBlank { fb.rottenTomatoes },
            year = fetched.year.ifBlank { fb.year },
            contentRating = resolvedContentRating,
            runtime = fetched.runtime.ifBlank { fb.runtime },
            runtimeMinutes = if (fetched.runtimeMinutes > 0) fetched.runtimeMinutes else fb.runtimeMinutes,
            tvContentDescriptors = resolvedDescriptors,
            trailerKey = fetched.trailerKey.ifBlank { detail?.trailer.orEmpty().ifBlank { card.trailerKey.orEmpty() } }
        )
    }

    private fun formatCompactVotes(votes: Int): String = when {
        votes >= 1_000_000 -> String.format(Locale.US, "%.1fM", votes / 1_000_000.0)
        votes >= 1_000 -> String.format(Locale.US, "%.1fK", votes / 1_000.0)
        else -> votes.toString()
    }

    // ---- Curated Seasonal Picks, Hallmark & Discover Queries ----

    suspend fun fetchSeasonalPicks(
        holiday: SeasonalHoliday? = null,
        mediaType: String? = _uiState.value.filters.type,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<CuratedDiscoverItem> = metadataRepo.fetchSeasonalPicks(
        holiday = holiday,
        mediaType = mediaType,
        hideCam = _uiState.value.filters.hideCam,
        todayIso = todayIso,
        limit = MetadataRepository.DEFAULT_SEASONAL_LIMIT,
        allowNearestHolidayFallback = true
    )

    suspend fun fetchHallmarkCatalog(
        mediaType: String? = _uiState.value.filters.type
    ): List<CuratedDiscoverItem> = metadataRepo.fetchHallmarkCatalog(
        mediaType = mediaType,
        hideCam = _uiState.value.filters.hideCam
    )

    suspend fun fetchDiscoverCategory(
        category: DiscoverCategory,
        mediaType: String? = _uiState.value.filters.type,
        geminiProvider: GeminiRecommendationProvider? = null,
        todayIso: String = WatchProgressRepository.todayIsoDate()
    ): List<CuratedDiscoverItem> {
        val recommendationSeeds = if (category == DiscoverCategory.RECOMMENDED_FOR_YOU) {
            buildRecommendationSeeds()
        } else {
            emptyList()
        }
        return metadataRepo.fetchDiscoverCategory(
            category = category,
            mediaType = mediaType,
            hideCam = _uiState.value.filters.hideCam,
            watchHistory = recommendationSeeds,
            geminiProvider = geminiProvider,
            todayIso = todayIso,
            excludedWatchedKeys = _uiState.value.watchedMediaKeys()
        )
    }

    /**
     * Builds recommendation seeds for "Recommended" from:
     * 1. Titles with personal rating >= 3 ("Liked it" / "Loved it"), prioritized by rating score
     * 2. Titles on any active profile watchlist (local, synced, Trakt, or vSeeBox)
     * 3. Watched titles (unless explicitly rated <= 2), so viewing history also seeds recommendations
     *    while already-watched titles remain strictly excluded from the displayed Recommended list.
     */
    private suspend fun buildRecommendationSeeds(): List<WatchHistorySeed> = withContext(Dispatchers.IO) {
        val state = _uiState.value
        val knownCardsByAlias = LinkedHashMap<String, EmberCard>()
        fun registerCard(card: EmberCard) {
            WatchProgressRepository.expandWatchedMediaKeyAliases(card.key).forEach {
                knownCardsByAlias.putIfAbsent(it, card)
            }
            WatchProgressRepository.expandWatchedMediaKeyAliases(card.toProgressMediaKey()).forEach {
                knownCardsByAlias.putIfAbsent(it, card)
            }
        }
        state.allKnownCardsForSmartLists().forEach(::registerCard)
        vseeCatalogCardsFlow.value.forEach(::registerCard)
        state.traktWatchlist.forEach { registerCard(it.emberCard) }
        state.traktCustomLists.forEach { list -> list.items.forEach { registerCard(it.emberCard) } }

        val dislikedKeys = buildSet {
            state.personalRatings.forEach { (mediaKey, rating) ->
                if (rating in 1..2) {
                    addAll(WatchProgressRepository.expandWatchedMediaKeyAliases(mediaKey))
                }
            }
        }

        val seeds = LinkedHashMap<String, WatchHistorySeed>()
        fun addSeedFromKey(
            rawKey: String,
            priorityWeight: Long,
            sourceCategory: String,
            personalRating: Int? = null
        ) {
            val aliases = WatchProgressRepository.expandWatchedMediaKeyAliases(rawKey)
            if (aliases.any { it in dislikedKeys }) return
            val matchedCard = aliases.firstNotNullOfOrNull { knownCardsByAlias[it] } ?: knownCardsByAlias[rawKey]
            if (matchedCard != null && matchedCard.tmdbId > 0) {
                val canonicalKey = "${if (matchedCard.isShow) "show" else "movie"}/${matchedCard.tmdbId}"
                val existing = seeds[canonicalKey]
                if (existing == null || priorityWeight > existing.lastWatchedAtMs) {
                    seeds[canonicalKey] = WatchHistorySeed(
                        tmdbId = matchedCard.tmdbId,
                        isShow = matchedCard.isShow,
                        title = matchedCard.title,
                        genres = matchedCard.genres,
                        lastWatchedAtMs = priorityWeight,
                        sourceCategory = sourceCategory,
                        personalRating = personalRating ?: existing?.personalRating
                    )
                }
                return
            }
            val norm = rawKey.trim().lowercase(Locale.US)
            val isShow = norm.startsWith("show/") || norm.startsWith("tv_") || norm.startsWith("tv/")
            val isMovie = norm.startsWith("movie/") || norm.startsWith("movie_")
            if (!isShow && !isMovie) return
            val numericId = norm.substringAfter('/').substringAfter('_').toIntOrNull() ?: return
            if (numericId <= 0) return
            val canonicalKey = "${if (isShow) "show" else "movie"}/$numericId"
            val existing = seeds[canonicalKey]
            if (existing == null || priorityWeight > existing.lastWatchedAtMs) {
                seeds[canonicalKey] = WatchHistorySeed(
                    tmdbId = numericId,
                    isShow = isShow,
                    title = EmberCard.preferResolvedTitle(
                        primary = existing?.title,
                        secondary = null,
                        isShow = isShow
                    ),
                    lastWatchedAtMs = priorityWeight,
                    sourceCategory = sourceCategory,
                    personalRating = personalRating ?: existing?.personalRating
                )
            }
        }

        // 1. Favorited & positively rated items (4 = Favorite/Loved weight 5000, 3 = Liked weight 4000)
        state.personalRatings.forEach { (mediaKey, rating) ->
            when {
                rating >= 4 -> addSeedFromKey(mediaKey, priorityWeight = 5_000L, sourceCategory = "rated", personalRating = 4)
                rating == 3 -> addSeedFromKey(mediaKey, priorityWeight = 4_000L, sourceCategory = "rated", personalRating = 3)
            }
        }

        // 2. Active profile & email Room watchlists + vSeeLists + optional Trakt lists (weight 3000)
        val activeEmail = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
            state.activeAccountEmail.ifBlank { state.googleUser?.email.orEmpty() }
        )
        val roomWatchlistItems = runCatching {
            val lists = db.syncedWatchlistDao().getWatchlistsForProfileAndEmail(state.activeProfileId, activeEmail)
            lists.flatMap { wl -> db.syncedWatchlistDao().getWatchlistItems(wl.watchlistId) }
        }.getOrDefault(emptyList())
        roomWatchlistItems.forEach { item ->
            val card = item.toEmberCard()
            registerCard(card)
            addSeedFromKey(
                rawKey = card.key,
                priorityWeight = 3_000L + (item.addedAtMs / 1_000_000_000L).coerceAtMost(500L),
                sourceCategory = "watchlist"
            )
        }
        if (state.isTraktActive) {
            state.traktWatchlist.forEach { item ->
                addSeedFromKey(item.emberCard.key, priorityWeight = 2_800L, sourceCategory = "watchlist")
            }
            state.traktCustomLists.forEach { list ->
                list.items.forEach { item ->
                    addSeedFromKey(item.emberCard.key, priorityWeight = 2_600L, sourceCategory = "watchlist")
                }
            }
        }
        state.vseeLists.forEach { wl ->
            wl.items.forEach { rawKey ->
                addSeedFromKey(rawKey, priorityWeight = 2_500L, sourceCategory = "watchlist")
            }
        }
        state.watchlistMediaKeys.forEach { key ->
            addSeedFromKey(key, priorityWeight = 2_400L, sourceCategory = "watchlist")
        }
        state.watchlistMembershipByKey.keys.forEach { key ->
            addSeedFromKey(key, priorityWeight = 2_400L, sourceCategory = "watchlist")
        }

        // 3. vSeeBox-watched items & Room watch progress weighted by recency (seeds ONLY — strictly excluded from display)
        val watchedMovies = runCatching {
            db.watchProgressDao().getAllMovieProgress().filter { it.isWatched || it.progress >= 0.5f }
        }.getOrDefault(emptyList())
        watchedMovies.forEach { m ->
            val recencyBonus = ((m.lastWatchedAtMs ?: m.updatedAtMs) / 1_000_000_000L).coerceIn(0L, 400L)
            if (m.tmdbId > 0) {
                addSeedFromKey("movie/${m.tmdbId}", priorityWeight = 1_800L + recencyBonus, sourceCategory = "watched")
            } else {
                addSeedFromKey(m.mediaKey, priorityWeight = 1_800L + recencyBonus, sourceCategory = "watched")
            }
        }
        val watchedEpisodes = runCatching {
            db.watchProgressDao().getAllEpisodes().filter { it.isWatched || it.progress >= 0.5f }
        }.getOrDefault(emptyList())
        watchedEpisodes.groupBy { it.showMediaKey }.forEach { (showKey, eps) ->
            val latestTs = eps.maxOfOrNull { it.lastWatchedAtMs ?: it.updatedAtMs } ?: 0L
            val recencyBonus = (latestTs / 1_000_000_000L).coerceIn(0L, 400L)
            val tmdbId = eps.firstOrNull { it.showTmdbId > 0 }?.showTmdbId ?: 0
            addSeedFromKey(
                if (tmdbId > 0) "show/$tmdbId" else showKey,
                priorityWeight = 1_800L + recencyBonus,
                sourceCategory = "watched"
            )
        }
        state.watchedMediaKeys().forEach { key ->
            addSeedFromKey(key, priorityWeight = 1_500L, sourceCategory = "watched")
        }
        state.continueWatchingItems.forEach { cw ->
            addSeedFromKey(cw.card.key, priorityWeight = 1_600L, sourceCategory = "watched")
        }

        seeds.values.sortedByDescending { it.lastWatchedAtMs }
    }

    // ---- Discover Screen Navigation, Filtering, Hero Focus & Quick Watchlist ----

    private fun supportsMixedMediaDiscover(@Suppress("UNUSED_PARAMETER") category: DiscoverCategory): Boolean = false

    fun openDiscover(mediaType: String, category: DiscoverCategory) {
        val resolvedMediaType = normalizeMediaType(mediaType, fallback = _uiState.value.activeMediaType)
        val normalizedType = if (resolvedMediaType == MediaType.MOVIE) "movie" else "show"
        val calendarKey = if (resolvedMediaType == MediaType.MOVIE) "movies" else "shows"
        val resolvedCategory = if (normalizedType == "show" && category == DiscoverCategory.IN_THEATRES_NOW) {
            DiscoverCategory.RECOMMENDED_FOR_YOU
        } else {
            category
        }
        val mediaTypeChanged = _uiState.value.activeMediaType != resolvedMediaType
        val stateChanged = _uiState.value.discoverMediaType != normalizedType ||
            _uiState.value.discoverCategory != resolvedCategory
        val preseededItems = if (resolvedCategory == DiscoverCategory.RECOMMENDED_FOR_YOU) {
            val cachedCards = builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU].orEmpty()
            cachedCards
                .filter { card ->
                    if (normalizedType == "movie") !card.isShow else card.isShow
                }
                .map { card ->
                    CuratedDiscoverItem(
                        card = card,
                        releaseDate = card.releaseDate.orEmpty(),
                        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                        imdbId = card.imdbId.orEmpty(),
                        imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                        youtubeTrailerKey = card.trailerKey,
                        categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                        isCam = card.isCamRelease,
                        sourceReason = "Recommended",
                        runtimeMinutes = card.runtime ?: 0
                    )
                }
        } else {
            emptyList()
        }
        val switchedToDiscover = _uiState.value.currentScreen != EmberScreen.Discover
        if (switchedToDiscover) {
            clearTransientStateOnScreenSwitch(EmberScreen.Discover)
        }
        _uiState.update { state ->
            state.copy(
                currentScreen = EmberScreen.Discover,
                activeMediaType = resolvedMediaType,
                filters = state.filters.copy(type = normalizedType),
                calendarMediaType = calendarKey,
                discoverMediaType = normalizedType,
                discoverCategory = resolvedCategory,
                discoverQuery = if (stateChanged || switchedToDiscover) "" else state.discoverQuery,
                discoverItems = if (preseededItems.isNotEmpty() && (stateChanged || state.discoverItems.isEmpty())) {
                    preseededItems
                } else {
                    state.discoverItems
                },
                discoverFilters = state.discoverFilters.copy(
                    type = normalizedType,
                    hideCam = state.filters.hideCam
                ),
                discoverError = null,
                focusedDiscoverItem = if (stateChanged) preseededItems.firstOrNull() else state.focusedDiscoverItem,
                focusedDiscoverHero = if (stateChanged) null else state.focusedDiscoverHero
            )
        }
        if (mediaTypeChanged) {
            viewModelScope.launch { prefs.setActiveMediaType(resolvedMediaType) }
        }
        if (stateChanged || _uiState.value.discoverItems.isEmpty()) {
            loadDiscoverItems()
        }
    }

    fun refreshDiscover() {
        loadDiscoverItems()
    }

    fun updateDiscoverQuery(query: String) {
        _uiState.update { it.copy(discoverQuery = query) }
        triggerFullCatalogLocalSearch(query = query, debounceMs = 120L)
        triggerCuratedLocalAndTmdbSupplement(query = query, debounceMs = 160L)
    }

    /**
     * Immediate Discover search submission shared by Voice Search and keyboard IME Search.
     */
    fun submitDiscoverSearch(rawQuery: String) {
        val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(rawQuery)
        _uiState.update { it.copy(discoverQuery = normalized) }
        triggerFullCatalogLocalSearch(query = normalized, debounceMs = 0L)
        triggerCuratedLocalAndTmdbSupplement(query = normalized, debounceMs = 0L)
    }

    /**
     * Local-first search & filtering for curated lists on Discover:
     * 1. Immediately queries local/cached Room catalog (`cached_media`) & in-memory catalog pools
     *    matching the query/filters so local hits surface first with zero latency.
     * 2. Supplements remaining slots up to 50 titles from TMDB (`fetchCuratedTmdbSupplement`).
     */
    private fun triggerCuratedLocalAndTmdbSupplement(query: String, debounceMs: Long) {
        curatedSupplementJob?.cancel()
        val state = _uiState.value
        val category = state.discoverCategory
        if (category == DiscoverCategory.FULL_CATALOG) {
            if (state.curatedSupplementItems.isNotEmpty()) {
                _uiState.update { it.copy(curatedSupplementItems = emptyList()) }
            }
            return
        }
        val trimmed = query.trim()
        val filters = state.discoverFilters
        val hasSearchOrFilter = trimmed.isNotBlank() || filters.advancedFilterCount > 0
        if (!hasSearchOrFilter) {
            if (state.curatedSupplementItems.isNotEmpty()) {
                _uiState.update { it.copy(curatedSupplementItems = emptyList()) }
            }
            return
        }
        val mediaType = state.activeMediaTypeKey
        val hideCam = filters.hideCam
        val todayIso = WatchProgressRepository.todayIsoDate()

        curatedSupplementJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val current = _uiState.value
            if (current.discoverCategory != category || current.activeMediaTypeKey != mediaType) return@launch

            // Phase 1: Local/cached catalog search & filtering FIRST
            val localMatches = LinkedHashMap<String, CuratedDiscoverItem>()
            if (trimmed.isNotBlank()) {
                val normalizedQuery = com.example.data.local.CachedMediaEntity.normalizeSearchTitle(trimmed)
                val roomRows = runCatching {
                    withContext(Dispatchers.IO) {
                        db.dao().searchFullCatalogLocal(
                            normalizedQuery = normalizedQuery.ifBlank { trimmed.lowercase(Locale.US) },
                            rawQuery = trimmed,
                            mediaType = mediaType,
                            hideCam = hideCam,
                            limit = MetadataRepository.DEFAULT_DISCOVER_LIMIT
                        )
                    }
                }.getOrDefault(emptyList())
                joinFullCatalogAvailability(roomRows.map { it.toEmberCard() })
                    .forEach { card ->
                        localMatches.putIfAbsent(
                            card.key,
                            card.toFullCatalogDiscoverItem().copy(
                                categoryTag = category.label,
                                sourceReason = "Cached Catalog Match"
                            )
                        )
                    }
            }
            val inMemoryPool = buildList {
                addAll(vseeCatalogCardsFlow.value)
                addAll(current.cards)
            }
            inMemoryPool
                .asSequence()
                .filter { card -> if (mediaType == "movie") !card.isShow else card.isShow }
                .filter { card -> !hideCam || !card.isCamRelease }
                .filter { card ->
                    trimmed.isBlank() || card.title.contains(trimmed, ignoreCase = true)
                }
                .take(MetadataRepository.DEFAULT_DISCOVER_LIMIT)
                .forEach { card ->
                    localMatches.putIfAbsent(
                        card.key,
                        card.toFullCatalogDiscoverItem().copy(
                            categoryTag = category.label,
                            sourceReason = "Cached Catalog Match"
                        )
                    )
                }

            val localFiltered = EmberCardFilterEngine.filterDiscoverItems(
                items = localMatches.values.toList(),
                query = trimmed,
                filters = filters,
                watchedKeys = current.watchedMediaKeys(),
                watchlistedKeys = current.allWatchlistMediaKeys(),
                serviceCacheByKey = current.serviceEnrichmentByKey,
                episodeAirDatesByShowKey = current.episodeAirDatesByShowKey
            ).take(MetadataRepository.DEFAULT_DISCOVER_LIMIT)

            if (localFiltered.isNotEmpty()) {
                _uiState.update { st ->
                    if (st.discoverCategory != category || st.discoverQuery.trim() != trimmed) st
                    else st.copy(curatedSupplementItems = localFiltered)
                }
            }

            // Phase 2: Supplement from TMDB (up to initial 50-title cap)
            if (!current.isTmdbConfigured) return@launch
            val existingCount = current.discoverItems.size.coerceAtMost(MetadataRepository.DEFAULT_DISCOVER_LIMIT)
            val neededForCap = (MetadataRepository.DEFAULT_DISCOVER_LIMIT - localFiltered.size).coerceAtLeast(15)
            val (tmdbSupplement, tmdbHasMore) = runCatching {
                metadataRepo.fetchCuratedTmdbSupplement(
                    category = category,
                    mediaType = mediaType,
                    query = trimmed,
                    filters = filters,
                    hideCam = hideCam,
                    startPage = 1,
                    limit = neededForCap.coerceAtMost(MetadataRepository.DEFAULT_DISCOVER_LIMIT),
                    todayIso = todayIso
                )
            }.getOrDefault(emptyList<CuratedDiscoverItem>() to false)

            val englishSupplement = metadataRepo.filterEnglishAudioItems(
                items = tmdbSupplement,
                caller = "curatedSupplement(${category.name},media=$mediaType)"
            )
            val combined = LinkedHashMap<String, CuratedDiscoverItem>()
            localFiltered.forEach { combined.putIfAbsent(it.card.key, it) }
            englishSupplement.forEach { item ->
                if (combined.size < MetadataRepository.DEFAULT_DISCOVER_LIMIT) {
                    combined.putIfAbsent(item.card.key, item)
                }
            }
            val finalSupplement = mergeRoomMilestones(combined.values.toList())
            val discoverCacheKey = "${category.name}|$mediaType"
            curatedNextPageByKey[discoverCacheKey] = 3
            _uiState.update { st ->
                if (st.discoverCategory != category || st.discoverQuery.trim() != trimmed) st
                else st.copy(
                    curatedSupplementItems = finalSupplement,
                    curatedHasMore = tmdbHasMore || st.curatedHasMore || existingCount >= MetadataRepository.DEFAULT_DISCOVER_LIMIT
                )
            }
        }
    }

    /**
     * Appends the next chunk of 30 titles to the active curated Discover list from TMDB.
     */
    fun loadMoreCuratedDiscover(incrementCount: Int = MetadataRepository.CURATED_LOAD_MORE_CHUNK) {
        val state = _uiState.value
        val category = state.discoverCategory
        if (category == DiscoverCategory.FULL_CATALOG) {
            loadMoreFullCatalog(incrementCount)
            return
        }
        if (state.isCuratedLoadingMore || !state.curatedHasMore || !state.isTmdbConfigured) return
        val mediaType = state.activeMediaTypeKey
        val filters = state.discoverFilters
        val query = state.discoverQuery.trim()
        val cacheKey = "${category.name}|$mediaType"
        val startPage = curatedNextPageByKey[cacheKey] ?: 4
        val safeIncrement = incrementCount.coerceAtLeast(1)

        _uiState.update { it.copy(isCuratedLoadingMore = true) }
        viewModelScope.launch {
            try {
                val todayIso = WatchProgressRepository.todayIsoDate()
                val kidsActive = _uiState.value.isKidsModeActive
                val existingAtStart = _uiState.value.discoverItems.map { it.card.key }.toHashSet()
                val accumulated = LinkedHashMap<String, CuratedDiscoverItem>()
                var pageCursor = startPage
                var lastHasMore = true
                var pass = 0
                while (pass < 3 && accumulated.size < safeIncrement && lastHasMore) {
                    val remaining = (safeIncrement - accumulated.size).coerceAtLeast(1)
                    val pageResult = runCatching {
                        metadataRepo.fetchCuratedTmdbSupplementPaged(
                            category = category,
                            mediaType = mediaType,
                            query = query,
                            filters = filters,
                            hideCam = filters.hideCam,
                            startPage = pageCursor,
                            limit = remaining,
                            todayIso = todayIso,
                            existingKeys = existingAtStart + accumulated.keys
                        )
                    }.getOrDefault(
                        com.example.data.repository.CuratedTmdbPageResult(
                            items = emptyList(),
                            nextPage = pageCursor,
                            hasMore = false
                        )
                    )
                    val englishOnly = metadataRepo.filterEnglishAudioItems(
                        items = pageResult.items,
                        caller = "loadMoreCuratedDiscover(${category.name},media=$mediaType,p=$pageCursor)"
                    )
                    val comingSoonSafe = if (category == DiscoverCategory.COMING_SOON) {
                        VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
                            items = englishOnly,
                            index = null,
                            todayIso = todayIso
                        )
                    } else {
                        englishOnly
                    }
                    val filtered = if (kidsActive) {
                        comingSoonSafe.filter { item ->
                            KidsContentFilter.isAllowedForKids(
                                certification = item.mpaaRating,
                                genres = item.card.genres
                            )
                        }
                    } else {
                        comingSoonSafe
                    }
                    filtered.forEach { item ->
                        if (item.card.key !in existingAtStart && accumulated.size < safeIncrement) {
                            accumulated.putIfAbsent(item.card.key, item)
                        }
                    }
                    lastHasMore = pageResult.hasMore && pageResult.nextPage > pageCursor
                    pageCursor = pageResult.nextPage
                    pass += 1
                    if (pageResult.items.isEmpty()) break
                }

                val withMilestones = mergeRoomMilestones(accumulated.values.toList())
                curatedNextPageByKey[cacheKey] = pageCursor

                var appendedItems: List<CuratedDiscoverItem> = emptyList()
                _uiState.update { cur ->
                    if (cur.discoverCategory != category || cur.activeMediaTypeKey != mediaType) {
                        cur.copy(isCuratedLoadingMore = false)
                    } else {
                        val existingKeys = cur.discoverItems.map { it.card.key }.toHashSet()
                        val uniqueToAppend = withMilestones
                            .filter { it.card.key !in existingKeys }
                            .take(safeIncrement)
                        appendedItems = uniqueToAppend
                        val updatedDiscover = cur.discoverItems + uniqueToAppend
                        discoverCategoryCache[cacheKey] = updatedDiscover
                        cur.copy(
                            discoverItems = updatedDiscover,
                            curatedHasMore = lastHasMore && uniqueToAppend.isNotEmpty(),
                            isCuratedLoadingMore = false
                        )
                    }
                }
                if (appendedItems.isNotEmpty()) {
                    backfillMissingPosters(appendedItems.map { it.card })
                }
            } finally {
                _uiState.update { it.copy(isCuratedLoadingMore = false) }
            }
        }
    }

    /**
     * Executes fast off-main-thread local Room search against the normalized `cached_media`
     * Full Catalog index so large catalog queries never block UI or D-pad navigation.
     */
    private fun triggerFullCatalogLocalSearch(query: String, debounceMs: Long) {
        fullCatalogLocalSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(fullCatalogLocalSearchItems = emptyList()) }
            return
        }
        val state = _uiState.value
        if (state.discoverCategory != DiscoverCategory.FULL_CATALOG) {
            if (state.fullCatalogLocalSearchItems.isNotEmpty()) {
                _uiState.update { it.copy(fullCatalogLocalSearchItems = emptyList()) }
            }
            return
        }
        val mediaType = state.activeMediaTypeKey
        val hideCam = state.discoverFilters.hideCam
        fullCatalogLocalSearchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val normalizedQuery = com.example.data.local.CachedMediaEntity.normalizeSearchTitle(trimmed)
            val localRows = runCatching {
                withContext(Dispatchers.IO) {
                    db.dao().searchFullCatalogLocal(
                        normalizedQuery = normalizedQuery.ifBlank { trimmed.lowercase(Locale.US) },
                        rawQuery = trimmed,
                        mediaType = mediaType,
                        hideCam = hideCam,
                        limit = 80
                    )
                }
            }.onFailure { err ->
                com.example.diagnostics.ErrorLogStore.recordError(
                    category = "FullCatalogIndex",
                    message = "Local Room search failed for '$trimmed'",
                    throwable = err
                )
            }.getOrDefault(emptyList())
            val joinedCards = joinFullCatalogAvailability(localRows.map { it.toEmberCard() })
            _uiState.update { current ->
                if (current.discoverQuery.trim().equals(trimmed, ignoreCase = true) &&
                    current.discoverCategory == DiscoverCategory.FULL_CATALOG
                ) {
                    current.copy(fullCatalogLocalSearchItems = joinedCards.map { it.toFullCatalogDiscoverItem() })
                } else {
                    current
                }
            }
        }
    }

    /**
     * Asynchronously persists Full Catalog pages into the normalized Room `cached_media` index
     * on Dispatchers.IO while preserving existing VOD app availability flags and deep links.
     */
    private fun indexFullCatalogCardsToRoom(cards: List<EmberCard>) {
        if (cards.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dao = db.dao()
                val entities = cards.map { card ->
                    val base = com.example.data.local.CachedMediaEntity.fromEmberCard(card)
                    val existing = dao.getCachedMedia(base.mediaKey)
                    if (existing != null) {
                        base.copy(
                            vodAppsCsv = existing.vodAppsCsv.ifBlank { base.vodAppsCsv },
                            deepLinkUrl = existing.deepLinkUrl ?: base.deepLinkUrl,
                            pinnedForOffline = existing.pinnedForOffline,
                            traktId = if (existing.traktId > 0) existing.traktId else base.traktId,
                            overview = existing.overview.ifBlank { base.overview },
                            backdropUrl = existing.backdropUrl ?: base.backdropUrl
                        )
                    } else {
                        base
                    }
                }
                dao.upsertMedia(entities)
            }.onFailure { err ->
                com.example.diagnostics.ErrorLogStore.recordError(
                    category = "FullCatalogIndex",
                    message = "Failed to index ${cards.size} Full Catalog items into Room",
                    throwable = err
                )
            }
        }
    }

    /**
     * Primary TMDB-backed page fetcher for Full Catalog (never filters by Streaming Now inside
     * page loading; Room VOD availability is joined reactively by composite `(tmdbId, isTvShow)`).
     * Falls back to `api.search` only when TMDB is unconfigured or returns an empty page.
     */
    private suspend fun fetchFullCatalogPageSource(
        queryMediaType: String,
        hideCam: Boolean,
        pageNum: Int
    ): EmberSearchResponse {
        val roomAvailability = roomAvailabilityByCompositeKeyFlow.value
        val tmdbPage = metadataRepo.fetchTmdbCatalogPage(
            mediaType = queryMediaType,
            page = pageNum,
            hideCam = hideCam
        )
        if (tmdbPage.results.isNotEmpty()) {
            val joined = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(
                cards = tmdbPage.results,
                availabilityIndex = roomAvailability
            )
            return tmdbPage.copy(results = joined)
        }
        val vseePage = runCatching {
            api.search(
                query = "",
                filters = EmberFilters(
                    type = queryMediaType,
                    hideCam = hideCam
                ),
                page = pageNum
            )
        }.getOrNull()
        if (vseePage != null && vseePage.results.isNotEmpty()) {
            // Cross-check Room availability instead of blindly marking api.search() cards available.
            val crossChecked = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(
                cards = vseePage.results,
                availabilityIndex = roomAvailability
            )
            val verifiedCards = crossChecked.filter { it.availableOnVseeBox }
            if (verifiedCards.isNotEmpty()) {
                vseeCatalogCardsFlow.update { existing ->
                    (existing + verifiedCards).distinctBy { it.key }
                }
            }
            return vseePage.copy(
                results = crossChecked,
                per = crossChecked.size.coerceAtMost(20).coerceAtLeast(1)
            )
        }
        return tmdbPage
    }

    private fun joinFullCatalogAvailability(cards: List<EmberCard>): List<EmberCard> {
        val roomIndex = roomAvailabilityByCompositeKeyFlow.value
        val withRoom = VSeeBoxCatalogCrossReferencer.joinRoomAvailability(cards, roomIndex)
        val liveVseeCards = vseeCatalogCardsFlow.value.filter { it.availableOnVseeBox }
        if (liveVseeCards.isEmpty()) return withRoom
        val liveCompositeKeys = liveVseeCards.mapNotNull { c ->
            c.tmdbId.takeIf { it > 0 }?.let { it to c.isShow }
        }.toSet()
        if (liveCompositeKeys.isEmpty()) return withRoom
        return withRoom.map { card ->
            val key = card.tmdbId.takeIf { it > 0 }?.let { it to card.isShow }
            if (key != null && key in liveCompositeKeys && !card.availableOnVseeBox) {
                card.copy(
                    availableOnVseeBox = true,
                    catalogStatus = VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW
                )
            } else {
                card
            }
        }
    }

    /**
     * Shared paginated Full Catalog provider powering BOTH Home (`BUILTIN_FULL_CATALOG`) and
     * Discover (`DiscoverCategory.FULL_CATALOG`). Keeps TMDB paging as primary catalog source,
     * joins Room availability reactively by composite `(tmdbId, isTvShow)` key, and never
     * filters by Streaming Now inside page fetches.
     */
    private suspend fun fetchFullCatalogCards(
        mediaType: String,
        hideCam: Boolean,
        forceRefresh: Boolean = false
    ): List<EmberCard> {
        val isMovieCatalog = mediaType.equals("movie", ignoreCase = true) ||
            mediaType.equals("movies", ignoreCase = true)
        val queryMediaType = if (isMovieCatalog) "movie" else "show"
        val catalogPool = buildFullCatalogSeedPool(isMovieCatalog)

        val snapshot = fullCatalogPaginator.loadInitialChunk(
            mediaType = queryMediaType,
            hideCam = hideCam,
            cachedSeedCards = catalogPool,
            forceRefresh = forceRefresh,
            revalidateScope = viewModelScope,
            onBackgroundRevalidated = { refreshed ->
                applyFullCatalogChunkSnapshot(refreshed)
            }
        ) { pageNum ->
            fetchFullCatalogPageSource(
                queryMediaType = queryMediaType,
                hideCam = hideCam,
                pageNum = pageNum
            )
        }

        val joinedCards = joinFullCatalogAvailability(snapshot.cards)
        _uiState.update {
            it.copy(
                fullCatalogHasMore = snapshot.hasMore,
                isFullCatalogLoadingMore = false
            )
        }
        if (joinedCards.isNotEmpty()) {
            builtinRailCardsFlow.update { it + (HomeRailConfigItem.BUILTIN_FULL_CATALOG to joinedCards) }
            indexFullCatalogCardsToRoom(joinedCards)
        }
        return joinedCards
    }

    /**
     * Toggles the Full Catalog "Streaming Now" filter on Home and Discover.
     * - Turning OFF cancels any in-flight auto-fill Job and RETAINS all already-loaded items.
     * - Turning ON runs a single-flight, cancellable bounded auto-fill pass that stops on the
     *   first zero-match page or per-session budget cap.
     */
    fun setFullCatalogStreamingNowOnly(@Suppress("UNUSED_PARAMETER") enabled: Boolean) {
        streamingNowController.cancelActiveFill()
        _uiState.update {
            it.copy(
                fullCatalogStreamingNowOnly = false,
                fullCatalogStreamingAutoStopped = false
            )
        }
    }

    fun toggleFullCatalogStreamingNowOnly() {
        setFullCatalogStreamingNowOnly(false)
    }

    private fun countFullCatalogStreamingMatches(cards: List<EmberCard>): Int {
        val availKeys = roomAvailabilityByCompositeKeyFlow.value.keys
        return cards.count { card ->
            card.availableOnVseeBox || (card.tmdbId > 0 && (card.tmdbId to card.isShow) in availKeys)
        }
    }

    private fun triggerBoundedStreamingNowAutoFill() {
        val state = _uiState.value
        if (!state.fullCatalogStreamingNowOnly || !state.fullCatalogHasMore) return
        val currentLoaded = builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_FULL_CATALOG].orEmpty()
        val initialMatches = countFullCatalogStreamingMatches(currentLoaded)
        if (initialMatches >= com.example.data.repository.FullCatalogStreamingNowController.SPARSE_RESULTS_THRESHOLD) {
            return
        }
        if (streamingNowController.isBudgetExhausted) {
            _uiState.update {
                it.copy(
                    fullCatalogStreamingAutoStopped = true,
                    fullCatalogStreamingPagesUsed = streamingNowController.pagesUsedThisSession
                )
            }
            return
        }
        val queryMediaType = state.activeMediaTypeKey
        val isMovieCatalog = queryMediaType == "movie"
        val hideCam = state.filters.hideCam

        streamingNowController.launchSingleFlightFill(
            scope = viewModelScope,
            initialMatchingCount = initialMatches,
            hasMoreProvider = { _uiState.value.fullCatalogHasMore },
            fetchNextPageAndCountNewMatches = {
                val beforeKeys = builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_FULL_CATALOG]
                    .orEmpty()
                    .map { it.key }
                    .toSet()
                _uiState.update { it.copy(isFullCatalogLoadingMore = true) }
                try {
                    val catalogPool = buildFullCatalogSeedPool(isMovieCatalog)
                    val nextSnapshot = fullCatalogPaginator.loadNextChunk(
                        mediaType = queryMediaType,
                        hideCam = hideCam,
                        cachedSeedCards = catalogPool
                    ) { pageNum ->
                        fetchFullCatalogPageSource(
                            queryMediaType = queryMediaType,
                            hideCam = hideCam,
                            pageNum = pageNum
                        )
                    }
                    applyFullCatalogChunkSnapshot(nextSnapshot)
                    val afterJoined = builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_FULL_CATALOG].orEmpty()
                    val newlyAdded = afterJoined.filter { it.key !in beforeKeys }
                    val newMatches = countFullCatalogStreamingMatches(newlyAdded)
                    newMatches to nextSnapshot.hasMore
                } finally {
                    _uiState.update { it.copy(isFullCatalogLoadingMore = false) }
                }
            },
            onCompleted = { outcome ->
                _uiState.update {
                    it.copy(
                        fullCatalogStreamingAutoStopped = outcome.stoppedOnZeroMatchPage || outcome.stoppedOnSessionBudget,
                        fullCatalogStreamingPagesUsed = outcome.totalSessionPagesUsed,
                        isFullCatalogLoadingMore = false
                    )
                }
            }
        )
    }

    /**
     * Appends the next batch of items to the Full Catalog grid on Home (`BUILTIN_FULL_CATALOG`) and
     * Discover (`DiscoverCategory.FULL_CATALOG`) when the user clicks "Load More".
     */
    fun loadMoreFullCatalog() {
        loadMoreFullCatalog(com.example.data.repository.CatalogPaginationManager.DEFAULT_CHUNK_SIZE)
    }

    fun loadMoreFullCatalog(incrementCount: Int) {
        val state = _uiState.value
        if (state.isFullCatalogLoadingMore || !state.fullCatalogHasMore) return
        streamingNowController.cancelActiveFill()
        val queryMediaType = state.activeMediaTypeKey
        val isMovieCatalog = queryMediaType == "movie"
        val hideCam = state.filters.hideCam
        val safeIncrement = incrementCount.coerceAtLeast(1)
        _uiState.update { it.copy(isFullCatalogLoadingMore = true) }
        viewModelScope.launch {
            try {
                val catalogPool = buildFullCatalogSeedPool(isMovieCatalog)
                val nextSnapshot = fullCatalogPaginator.loadNextChunk(
                    mediaType = queryMediaType,
                    hideCam = hideCam,
                    cachedSeedCards = catalogPool,
                    incrementCount = safeIncrement
                ) { pageNum ->
                    fetchFullCatalogPageSource(
                        queryMediaType = queryMediaType,
                        hideCam = hideCam,
                        pageNum = pageNum
                    )
                }
                applyFullCatalogChunkSnapshot(nextSnapshot)
            } finally {
                _uiState.update { it.copy(isFullCatalogLoadingMore = false) }
            }
        }
    }

    private fun buildFullCatalogSeedPool(isMovieCatalog: Boolean): List<EmberCard> = buildList {
        addAll(vseeCatalogCardsFlow.value)
        addAll(_uiState.value.cards)
        _uiState.value.homeWatchlistRails.forEach { rail ->
            rail.items.forEach { card ->
                if (card.availableOnVseeBox) add(card)
            }
        }
        _uiState.value.selectedUnifiedWatchlistCards.forEach { card ->
            if (card.availableOnVseeBox) add(card)
        }
    }
        .filter { card -> if (isMovieCatalog) !card.isShow else card.isShow }
        .distinctBy { it.key }

    private fun applyFullCatalogChunkSnapshot(snapshot: com.example.data.repository.CatalogChunkSnapshot) {
        val activeType = _uiState.value.activeMediaTypeKey
        if (!snapshot.feedKey.startsWith("$activeType|")) return
        val joinedCards = joinFullCatalogAvailability(snapshot.cards)
        val vodGatedCards = VSeeBoxCatalogCrossReferencer.applyBrowseVodAvailabilityGate(
            cards = joinedCards,
            index = null,
            roomAvailabilityKeys = roomAvailabilityByCompositeKeyFlow.value.keys,
            isExemptWindow = false,
            preserveUnmatchedWhenSparse = true,
            minMatchedThreshold = joinedCards.size.coerceAtLeast(
                com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE
            )
        )
        if (vodGatedCards.isNotEmpty()) {
            builtinRailCardsFlow.update { it + (HomeRailConfigItem.BUILTIN_FULL_CATALOG to vodGatedCards) }
            indexFullCatalogCardsToRoom(vodGatedCards)
            backfillMissingPosters(vodGatedCards)
        }
        _uiState.update { state ->
            val updatedDiscoverItems = if (state.discoverCategory == DiscoverCategory.FULL_CATALOG && vodGatedCards.isNotEmpty()) {
                vodGatedCards.map { card -> card.toFullCatalogDiscoverItem() }
            } else {
                state.discoverItems
            }
            state.copy(
                discoverItems = updatedDiscoverItems,
                fullCatalogHasMore = snapshot.hasMore,
                isFullCatalogLoadingMore = false
            )
        }
    }

    private fun EmberCard.toFullCatalogDiscoverItem(): CuratedDiscoverItem = CuratedDiscoverItem(
        card = this,
        releaseDate = releaseDate.orEmpty(),
        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(releaseDate),
        imdbId = imdbId.orEmpty(),
        imdbRating = imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
        youtubeTrailerKey = trailerKey,
        networks = networks,
        categoryTag = DiscoverCategory.FULL_CATALOG.label,
        isCam = isCamRelease,
        sourceReason = "Heat & Ultra Full Catalog",
        runtimeMinutes = runtime ?: 0
    )

    fun updateDiscoverFilters(transform: (EmberFilters) -> EmberFilters) {
        val currentState = _uiState.value
        val prevHideCam = currentState.discoverFilters.hideCam
        val prevServices = currentState.discoverFilters.services
        val prevType = currentState.discoverMediaType
        val rawUpdated = transform(currentState.discoverFilters)
        val resolvedMediaType = normalizeMediaType(rawUpdated.type, fallback = currentState.activeMediaType)
        val newType = if (resolvedMediaType == MediaType.MOVIE) "movie" else "show"
        val calendarKey = if (resolvedMediaType == MediaType.MOVIE) "movies" else "shows"
        val updated = rawUpdated.copy(type = newType)
        val servicesChanged = updated.services != prevServices
        val typeChanged = newType != prevType || resolvedMediaType != currentState.activeMediaType
        val adjustedCategory = if (newType == "show" && currentState.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
            DiscoverCategory.RECOMMENDED_FOR_YOU
        } else {
            currentState.discoverCategory
        }
        _uiState.update { state ->
            var nextHomeFilters = state.filters.copy(type = newType)
            if (updated.hideCam != prevHideCam) nextHomeFilters = nextHomeFilters.copy(hideCam = updated.hideCam)
            if (servicesChanged) nextHomeFilters = nextHomeFilters.copy(services = updated.services)
            state.copy(
                activeMediaType = resolvedMediaType,
                calendarMediaType = calendarKey,
                discoverFilters = updated,
                discoverMediaType = newType,
                discoverCategory = adjustedCategory,
                filters = nextHomeFilters,
                globalStreamingServices = if (servicesChanged) updated.services else state.globalStreamingServices
            )
        }
        if (typeChanged) {
            viewModelScope.launch { prefs.setActiveMediaType(resolvedMediaType) }
        }
        if (updated.hideCam != prevHideCam) {
            viewModelScope.launch { prefs.setHideCam(updated.hideCam) }
        }
        if (servicesChanged) {
            viewModelScope.launch { prefs.setGlobalStreamingServices(updated.services) }
            if (updated.services.isNotEmpty()) {
                hydrateMissingStreamingServicesForActiveLists()
            }
        }
        if (typeChanged || updated.hideCam != prevHideCam) {
            loadDiscoverItems()
        } else if (adjustedCategory != DiscoverCategory.FULL_CATALOG) {
            triggerCuratedLocalAndTmdbSupplement(
                query = _uiState.value.discoverQuery,
                debounceMs = 80L
            )
        }
    }

    fun resetDiscoverFilters() {
        val currentType = _uiState.value.activeMediaTypeKey
        val prevHideCam = _uiState.value.discoverFilters.hideCam
        val hadServices = _uiState.value.discoverFilters.services.isNotEmpty()
        val cleared = EmberFilters(
            type = currentType,
            services = emptyList()
        )
        _uiState.update { state ->
            state.copy(
                discoverQuery = "",
                discoverMediaType = currentType,
                discoverFilters = cleared,
                filters = state.filters.copy(
                    type = currentType,
                    services = emptyList()
                ).withCamFilter(CamFilterMode.HIDE_CAM),
                globalStreamingServices = emptyList()
            )
        }
        if (!prevHideCam) {
            viewModelScope.launch { prefs.setHideCam(true) }
        }
        if (hadServices) {
            viewModelScope.launch { prefs.setGlobalStreamingServices(emptyList()) }
        }
        loadDiscoverItems()
    }

    fun loadDiscoverItems() {
        val state = _uiState.value
        val category = state.discoverCategory
        val mediaType = state.activeMediaTypeKey
        val queryMediaType = mediaType
        val hideCam = state.discoverFilters.hideCam

        discoverLoadJob?.cancel()
        discoverLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isDiscoverLoading = true, discoverError = null) }
            try {
                val catalogPool = buildList {
                    addAll(vseeCatalogCardsFlow.value)
                    addAll(_uiState.value.cards)
                }.distinctBy { it.key }
                val catalogNew = if (category == DiscoverCategory.NEWLY_AVAILABLE) {
                    catalogPool
                } else {
                    emptyList()
                }
                val recommendationSeeds = if (category == DiscoverCategory.RECOMMENDED_FOR_YOU) {
                    buildRecommendationSeeds()
                } else {
                    emptyList()
                }
                val watchedKeys = _uiState.value.watchedMediaKeys()
                val todayIso = WatchProgressRepository.todayIsoDate()
                val activeHoliday = SeasonalHoliday.currentForIsoDate(todayIso)
                val localVodIndex = buildLocalVodCatalogIndex(catalogPool)
                val isTheatreGuide = category == DiscoverCategory.IN_THEATRES_NOW && mediaType != "show"
                val rawFetchedItems = if (category == DiscoverCategory.FULL_CATALOG) {
                    val mergedCards = fetchFullCatalogCards(
                        mediaType = queryMediaType,
                        hideCam = hideCam
                    )
                    val merged = LinkedHashMap<String, CuratedDiscoverItem>()
                    mergedCards.forEach { card ->
                        merged.putIfAbsent(
                            card.key,
                            CuratedDiscoverItem(
                                card = card,
                                releaseDate = card.releaseDate.orEmpty(),
                                expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                                imdbId = card.imdbId.orEmpty(),
                                imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                                youtubeTrailerKey = card.trailerKey,
                                networks = card.networks,
                                categoryTag = DiscoverCategory.FULL_CATALOG.label,
                                isCam = card.isCamRelease,
                                sourceReason = "Heat & Ultra Full Catalog",
                                runtimeMinutes = card.runtime ?: 0
                            )
                        )
                    }
                    if (merged.isEmpty()) {
                        metadataRepo.fetchDiscoverCategory(
                            category = DiscoverCategory.FULL_CATALOG,
                            mediaType = queryMediaType,
                            hideCam = hideCam,
                            catalogFallbackCards = catalogPool,
                            excludedCatalogIndex = localVodIndex,
                            todayIso = todayIso,
                            limit = 200
                        )
                    } else {
                        merged.values.toList()
                    }
                } else if (isTheatreGuide) {
                    val theatrical = metadataRepo.fetchTheatreGuideMovies(
                        region = "US",
                        pages = 1..2,
                        minVoteCount = 30
                    )
                    val crossReferenced = com.example.data.repository.TheatreCatalogCrossReferencer
                        .crossReferenceAll(theatrical, catalogPool)
                    // Also check cloud vSeeBox catalog via api.resolveTraktTitle for unmatched top releases
                    crossReferenced.mapIndexed { idx, item ->
                        if (item.isStreamingNow || idx >= 12) {
                            item
                        } else {
                            val cloudDetail = runCatching {
                                api.resolveTraktTitle(
                                    title = item.card.title,
                                    isShow = false,
                                    tmdbId = item.card.tmdbId,
                                    year = item.card.year
                                )
                            }.getOrNull()
                            if (cloudDetail != null) {
                                com.example.data.repository.TheatreCatalogCrossReferencer.applyCatalogMatch(
                                    item = item,
                                    matchedCard = null,
                                    resolvedDetail = cloudDetail
                                )
                            } else {
                                item
                            }
                        }
                    }
                } else if (category == DiscoverCategory.RECOMMENDED_FOR_YOU) {
                    // Curated Recommended dataset: seeded from watchlists + personal rating >= 3,
                    // strictly excluding/hiding already watched titles.
                    val merged = LinkedHashMap<String, CuratedDiscoverItem>()
                    val includeTv = queryMediaType == null || queryMediaType.equals("show", true)
                    val includeMovies = queryMediaType == null || queryMediaType.equals("movie", true)

                    fun isAlreadyWatched(card: EmberCard): Boolean =
                        card.toProgressMediaKey() in watchedKeys || card.key in watchedKeys

                    builtinRailCardsFlow.value[HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU]
                        .orEmpty()
                        .forEach { card ->
                            val matchesType = (card.isShow && includeTv) || (!card.isShow && includeMovies)
                            if (matchesType && !isAlreadyWatched(card) && (!hideCam || !card.isCamRelease)) {
                                merged.putIfAbsent(
                                    card.key,
                                    CuratedDiscoverItem(
                                        card = card,
                                        releaseDate = card.releaseDate.orEmpty(),
                                        expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                                        imdbId = card.imdbId.orEmpty(),
                                        imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                                        youtubeTrailerKey = card.trailerKey,
                                        networks = card.networks,
                                        categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                        isCam = card.isCamRelease,
                                        sourceReason = "Recommended",
                                        runtimeMinutes = card.runtime ?: 0
                                    )
                                )
                            }
                        }

                    if (_uiState.value.isTraktActive) {
                        runCatching { traktHub.fetchPersonalRecommendations(limit = 30) }
                            .getOrDefault(emptyList())
                            .map { traktItemToEmberCard(it) }
                            .forEach { card ->
                                val matchesType = (card.isShow && includeTv) || (!card.isShow && includeMovies)
                                if (matchesType && !isAlreadyWatched(card) && (!hideCam || !card.isCamRelease)) {
                                    merged.putIfAbsent(
                                        card.key,
                                        CuratedDiscoverItem(
                                            card = card,
                                            releaseDate = card.releaseDate.orEmpty(),
                                            expectedReleaseLabel = WatchProgressRepository.formatIsoAirDate(card.releaseDate),
                                            imdbId = card.imdbId.orEmpty(),
                                            imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                                            networks = card.networks,
                                            categoryTag = DiscoverCategory.RECOMMENDED_FOR_YOU.label,
                                            isCam = card.isCamRelease,
                                            sourceReason = "Trakt Personal Recommendation",
                                            runtimeMinutes = card.runtime ?: 0
                                        )
                                    )
                                }
                            }
                    }

                    metadataRepo.fetchDiscoverCategory(
                        category = category,
                        mediaType = queryMediaType,
                        hideCam = hideCam,
                        watchHistory = recommendationSeeds,
                        geminiProvider = geminiRecommendationEngine,
                        catalogNewCards = catalogNew,
                        catalogFallbackCards = catalogPool,
                        excludedCatalogIndex = localVodIndex,
                        excludedWatchedKeys = watchedKeys,
                        todayIso = todayIso,
                        limit = MetadataRepository.RECOMMENDED_DISCOVER_LIMIT
                    ).forEach { item ->
                        if (!isAlreadyWatched(item.card)) {
                            merged.putIfAbsent(item.card.key, item)
                        }
                    }

                    val combinedList = merged.values.toList()
                    // Keep the registered Home Recommended rail synced with the unified dataset
                    if (combinedList.isNotEmpty() && queryMediaType == null) {
                        builtinRailCardsFlow.update { cur ->
                            cur + (HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU to combinedList.map { it.card })
                        }
                    }
                    combinedList
                } else {
                    metadataRepo.fetchDiscoverCategory(
                        category = category,
                        mediaType = queryMediaType,
                        hideCam = hideCam,
                        watchHistory = recommendationSeeds,
                        geminiProvider = geminiRecommendationEngine,
                        catalogNewCards = catalogNew,
                        catalogFallbackCards = catalogPool,
                        excludedCatalogIndex = localVodIndex,
                        todayIso = todayIso
                    )
                }
                val rawItems = metadataRepo.filterEnglishAudioItems(
                    items = rawFetchedItems,
                    caller = "loadDiscoverItems(${category.name},media=${queryMediaType ?: "all"})"
                )
                val discoverCacheKey = "${category.name}|$queryMediaType"
                val comingSoonEnforced = when (category) {
                    DiscoverCategory.COMING_SOON -> {
                        val rawForType = rawItems.filter { item ->
                            if (queryMediaType == "movie") !item.card.isShow else item.card.isShow
                        }
                        val filtered = com.example.data.repository.VSeeBoxCatalogCrossReferencer.filterComingSoonItems(
                            items = rawForType,
                            index = null,
                            todayIso = todayIso
                        )
                        com.example.data.remote.TmdbDebugLogger.logComingSoonFilter(
                            caller = "loadDiscoverItems($queryMediaType)",
                            rawCount = rawForType.size,
                            filteredCount = filtered.size,
                            keptUnfiltered = false,
                            retainedCacheCount = 0
                        )
                        filtered
                    }
                    DiscoverCategory.SEASONAL_PICKS -> rawItems.map { item ->
                        // Attach Heat VOD / VOD Ultra availability metadata without dropping unmatched seasonal titles
                        val enriched = com.example.data.repository.VSeeBoxCatalogCrossReferencer.crossReferenceCard(
                            card = item.card,
                            index = localVodIndex,
                            railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                            todayIso = todayIso
                        )
                        item.copy(card = enriched, isCam = item.isCam || enriched.isCamRelease)
                    }.filter { item ->
                        !hideCam || (!item.isCam && !item.card.isCamRelease)
                    }.filter { item ->
                        if (queryMediaType == "movie") !item.card.isShow else item.card.isShow
                    }
                    else -> rawItems.filter { item ->
                        if (queryMediaType == "movie") !item.card.isShow else item.card.isShow
                    }
                }
                val isVodGateExempt = VSeeBoxCatalogCrossReferencer.isVodGateExemptCategory(category)
                val vodGatedItems = VSeeBoxCatalogCrossReferencer.verifyCuratedVodAvailabilityItems(
                    items = comingSoonEnforced,
                    roomAvailabilityIndex = roomAvailabilityByCompositeKeyFlow.value,
                    index = localVodIndex,
                    category = category,
                    isExemptWindow = isVodGateExempt,
                    preserveUnmatchedWhenSparse = true,
                    minMatchedThreshold = MetadataRepository.DEFAULT_DISCOVER_LIMIT
                )
                com.example.diagnostics.DebugLogBuffer.add(
                    "CURATED_AUDIT",
                    "Discover[${category.name}|$queryMediaType]: fetched=${rawFetchedItems.size}, english=${rawItems.size}, " +
                        "preGate=${comingSoonEnforced.size}, postGate=${vodGatedItems.size}, vodIndex=${localVodIndex.byKey.size}, tmdb=${_uiState.value.isTmdbConfigured}"
                )
                val kidsActive = _uiState.value.isKidsModeActive
                val kidsFiltered = if (kidsActive) {
                    vodGatedItems.filter { item ->
                        KidsContentFilter.isAllowedForKids(
                            certification = item.mpaaRating,
                            genres = item.card.genres
                        )
                    }
                } else {
                    vodGatedItems
                }
                if (category == DiscoverCategory.SEASONAL_PICKS) {
                    runCatching {
                        android.util.Log.d(
                            "SeasonalPicks",
                            "Discover[$mediaType]: raw=${rawItems.size}, vodMatched=${comingSoonEnforced.count { it.card.availableOnVseeBox }}, " +
                                "postFilter=${kidsFiltered.size} (hideCam=$hideCam, kidsMode=$kidsActive)"
                        )
                    }
                }
                val withRoomMilestones = mergeRoomMilestones(kidsFiltered)
                val finalDiscoverItems = if (withRoomMilestones.isNotEmpty()) {
                    discoverCategoryCache[discoverCacheKey] = withRoomMilestones
                    withRoomMilestones
                } else if (category == DiscoverCategory.COMING_SOON) {
                    discoverCategoryCache[discoverCacheKey].orEmpty()
                } else {
                    withRoomMilestones
                }
                val cappedDiscoverItems = if (category == DiscoverCategory.FULL_CATALOG) {
                    finalDiscoverItems
                } else {
                    finalDiscoverItems.take(MetadataRepository.DEFAULT_DISCOVER_LIMIT)
                }
                curatedNextPageByKey[discoverCacheKey] = ((cappedDiscoverItems.size + 19) / 20).coerceAtLeast(1) + 1
                _uiState.update { cur ->
                    cur.copy(
                        discoverItems = cappedDiscoverItems,
                        curatedSupplementItems = emptyList(),
                        curatedHasMore = cur.isTmdbConfigured &&
                            category != DiscoverCategory.FULL_CATALOG &&
                            cappedDiscoverItems.isNotEmpty(),
                        isCuratedLoadingMore = false,
                        activeSeasonalHoliday = activeHoliday,
                        isDiscoverLoading = false,
                        discoverError = if (cappedDiscoverItems.isEmpty() && !cur.isTmdbConfigured) {
                            "Add TMDB_API_KEY in AI Studio Secrets to populate live Discover catalogs."
                        } else null
                    )
                }
                if (cappedDiscoverItems.isNotEmpty()) {
                    backfillMissingPosters(cappedDiscoverItems.map { it.card })
                }
                cappedDiscoverItems.firstOrNull()?.let { onDiscoverItemFocused(it) }
                if (_uiState.value.discoverQuery.isNotBlank() || _uiState.value.discoverFilters.advancedFilterCount > 0) {
                    triggerCuratedLocalAndTmdbSupplement(
                        query = _uiState.value.discoverQuery,
                        debounceMs = 60L
                    )
                }
                if (hasActiveStreamingServiceFilter() && cappedDiscoverItems.isNotEmpty()) {
                    hydrateMissingStreamingServicesForActiveLists(
                        extraCards = cappedDiscoverItems.map { it.card }
                    )
                }

                // Enrich TV Discover items in the background with TMDB premiere/finale milestone flags
                if (mediaType != "movie" && withRoomMilestones.isNotEmpty()) {
                    val enriched = runCatching {
                        metadataRepo.enrichTvDiscoverMilestones(withRoomMilestones)
                    }.getOrDefault(withRoomMilestones)
                    val merged = mergeRoomMilestones(enriched)
                    _uiState.update { cur ->
                        if (cur.discoverCategory != category || cur.discoverMediaType != mediaType) cur
                        else {
                            val updatedFocused = cur.focusedDiscoverItem?.let { f ->
                                merged.firstOrNull { it.card.key == f.card.key } ?: f
                            }
                            cur.copy(
                                discoverItems = merged,
                                focusedDiscoverItem = updatedFocused
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDiscoverLoading = false,
                        discoverError = e.message ?: "Unable to load Discover catalog."
                    )
                }
            }
        }
    }

    private fun mergeRoomMilestones(items: List<CuratedDiscoverItem>): List<CuratedDiscoverItem> {
        val roomMap = _uiState.value.episodeMilestonesByShowKey
        if (roomMap.isEmpty()) return items
        return items.map { item ->
            if (!item.card.isShow || item.milestoneBadgeLabel != null) {
                item
            } else {
                val flags = roomMap[item.card.toProgressMediaKey()]
                if (flags != null && flags.primaryLabel != null) {
                    item.copy(
                        isSeasonPremiere = flags.isSeasonPremiere,
                        isSeriesPremiere = flags.isSeriesPremiere,
                        isSeasonFinale = flags.isSeasonFinale,
                        isSeriesFinale = flags.isSeriesFinale
                    )
                } else {
                    item
                }
            }
        }
    }

    fun onDiscoverItemFocused(item: CuratedDiscoverItem) {
        val card = item.card
        val focusKey = "discover:${card.key}"
        if (_uiState.value.focusedDiscoverHero?.focusKey == focusKey) {
            return
        }
        val mediaKey = card.toProgressMediaKey()
        val cachedEnrichment = heroMetadataCache[card.key]
        val initialRuntimeMin = cachedEnrichment?.runtimeMinutes?.takeIf { it > 0 }
            ?: item.runtimeMinutes.takeIf { it > 0 }
            ?: (card.runtime ?: 0)
        val initialMovieFraction = if (!card.isShow) {
            if (_uiState.value.movieWatchedMap[mediaKey] == true) 1f
            else (_uiState.value.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
        } else 0f
        val initialHero = FocusedMediaHeroUiModel(
            cardKey = card.key,
            title = card.title,
            isShow = card.isShow,
            yearDisplay = cachedEnrichment?.yearDisplay?.takeIf { it.isNotBlank() }
                ?: card.year?.toString().orEmpty(),
            contentRating = cachedEnrichment?.contentRating?.takeIf { it.isNotBlank() }
                ?: item.mpaaRating.trim(),
            imdbRating = item.imdbRating.ifBlank {
                cachedEnrichment?.imdbRating.orEmpty().ifBlank {
                    card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                }
            },
            description = item.overview.ifBlank { cachedEnrichment?.overview.orEmpty() },
            runtimeDisplay = if (card.isShow) {
                cachedEnrichment?.runtimeText?.takeIf { it.isNotBlank() }
                    ?: MetadataRepository.formatRuntimeCompact(initialRuntimeMin)
            } else {
                MetadataRepository.formatMovieRuntimeStrict(
                    initialRuntimeMin,
                    cachedEnrichment?.runtimeText.orEmpty()
                )
            },
            originalAirDate = item.expectedReleaseLabel.ifBlank {
                WatchProgressRepository.formatIsoAirDate(item.releaseDate)
            },
            lastWatchedDate = "",
            progressPercent = if (!card.isShow) (initialMovieFraction * 100f).roundToInt().coerceIn(0, 100) else 0,
            progressFraction = initialMovieFraction,
            posterUrl = card.posterAt(342),
            backdropUrl = cachedEnrichment?.backdropUrl,
            isLoadingDetails = item.overview.isBlank() && cachedEnrichment == null,
            focusMode = if (card.isShow) FocusedMediaFocusMode.TOP_LEVEL_SHOW else FocusedMediaFocusMode.MOVIE,
            focusKey = focusKey,
            originatingService = cachedEnrichment?.originatingService?.takeIf { it.isNotBlank() }
                ?: StreamingServiceCatalog.resolveOriginatingService(
                    services = card.services,
                    networks = item.networks + card.networks
                ),
            showStatus = if (card.isShow) cachedEnrichment?.showStatus.orEmpty() else "",
            expectedReturnDateIso = if (card.isShow) cachedEnrichment?.expectedReturnDateIso.orEmpty() else "",
            genres = cachedEnrichment?.genres?.takeIf { it.isNotEmpty() } ?: card.genres,
            airedSeasonsCount = if (card.isShow) (cachedEnrichment?.airedSeasonsCount ?: 0) else 0,
            nextEpisodeCode = "",
            unwatchedAvailableCount = if (card.isShow) (_uiState.value.unwatchedEpisodeCounts[mediaKey] ?: 0) else 0,
            movieStatus = if (!card.isShow) {
                com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                    movieStatus = cachedEnrichment?.releaseStatus,
                    releaseDateIso = item.releaseDate.ifBlank { card.year?.let { "$it-01-01" } }
                )
            } else "",
            runtimeMinutes = initialRuntimeMin,
            rottenTomatoes = item.rottenTomatoes.trim().ifBlank {
                cachedEnrichment?.rottenTomatoes.orEmpty().ifBlank {
                    card.rt?.takeIf { it > 0.0 }?.let { "${it.roundToInt()}%" }.orEmpty()
                }
            },
            metascore = item.metascore.trim().ifBlank {
                cachedEnrichment?.metascore.orEmpty().ifBlank {
                    card.mc?.takeIf { it > 0.0 }?.let { it.roundToInt().toString() }.orEmpty()
                }
            }
        )

        _uiState.update {
            it.copy(
                focusedDiscoverItem = item,
                focusedDiscoverHero = initialHero
            )
        }

        focusedDiscoverJob?.cancel()
        focusedDiscoverJob = viewModelScope.launch {
            // Debounce rapid D-pad scrolling across Discover poster grid before hitting Room or TMDB.
            delay(120L)
            if (_uiState.value.focusedDiscoverHero?.focusKey != focusKey) return@launch

            val summary = runCatching {
                if (card.isShow) {
                    watchProgressRepo.getShowWatchSummary(
                        showMediaKey = mediaKey,
                        fallbackFirstAirDate = item.releaseDate.ifBlank { card.year?.let { "$it-01-01" } }
                    )
                } else {
                    watchProgressRepo.getMovieWatchSummary(
                        mediaKey = mediaKey,
                        fallbackReleaseDate = item.releaseDate.ifBlank { card.year?.let { "$it-01-01" } }
                    )
                }
            }.getOrNull()

            val effectiveEpisode = if (
                card.isShow &&
                summary != null &&
                !summary.isCaughtUp &&
                summary.currentSeasonNumber > 0 &&
                summary.currentEpisodeNumber > 0
            ) {
                FocusedEpisodeContext(
                    seasonNumber = summary.currentSeasonNumber,
                    episodeNumber = summary.currentEpisodeNumber,
                    episodeName = "",
                    episodeOverview = "",
                    airDateIso = "",
                    runtimeMinutes = 0
                )
            } else null

            val roomEpisode = if (effectiveEpisode != null) {
                runCatching {
                    watchProgressRepo.getEpisode(
                        showMediaKey = mediaKey,
                        seasonNumber = effectiveEpisode.seasonNumber,
                        episodeNumber = effectiveEpisode.episodeNumber
                    )
                }.getOrNull()
            } else null

            val epCacheKey = effectiveEpisode?.let { "${card.key}_s${it.seasonNumber}_e${it.episodeNumber}" }
            val existingCached = epCacheKey?.let { heroMetadataCache[it] } ?: cachedEnrichment
            val needsEpisodeFetch = effectiveEpisode != null &&
                roomEpisode?.overview.isNullOrBlank() &&
                (existingCached == null ||
                    existingCached.episodeSeasonNumber != effectiveEpisode.seasonNumber ||
                    existingCached.episodeNumber != effectiveEpisode.episodeNumber ||
                    existingCached.episodeOverview.isBlank())

            val enrichment = if (existingCached != null && !needsEpisodeFetch) {
                existingCached
            } else {
                val fetched = runCatching {
                    metadataRepo.fetchHeroMetadataEnrichment(
                        tmdbId = card.tmdbId,
                        isShow = card.isShow,
                        fallbackImdbId = item.imdbId.ifBlank { card.imdbId.orEmpty() },
                        targetSeasonNumber = effectiveEpisode?.seasonNumber ?: 0,
                        targetEpisodeNumber = effectiveEpisode?.episodeNumber ?: 0
                    )
                }.getOrNull()
                if (fetched != null) {
                    heroMetadataCache[card.key] = fetched.copy(
                        episodeSeasonNumber = 0,
                        episodeNumber = 0,
                        episodeName = "",
                        episodeOverview = "",
                        episodeRuntimeMinutes = 0,
                        episodeAirDateIso = ""
                    )
                    if (epCacheKey != null) {
                        heroMetadataCache[epCacheKey] = fetched
                    }
                    recordServiceEnrichment(
                        cardKey = card.key,
                        mediaKey = mediaKey,
                        tmdbId = card.tmdbId,
                        isShow = card.isShow,
                        originatingService = fetched.originatingService,
                        usStreamingServices = fetched.usStreamingServices
                    )
                }
                fetched ?: existingCached
            }

            val updatedHero = buildFocusedHeroModel(
                card = card,
                focusKey = focusKey,
                focusedEpisode = effectiveEpisode,
                summary = summary,
                episodeEntity = roomEpisode,
                enrichment = enrichment,
                fallbackDetail = null,
                fallbackMovieFraction = if (!card.isShow) (_uiState.value.movieProgressMap[mediaKey] ?: 0f) else 0f,
                isLoadingDetails = false
            ).let { built ->
                built.copy(
                    description = built.description.ifBlank { item.overview },
                    imdbRating = item.imdbRating.ifBlank { built.imdbRating },
                    originalAirDate = item.expectedReleaseLabel.ifBlank { built.originalAirDate },
                    rottenTomatoes = item.rottenTomatoes.trim().ifBlank { built.rottenTomatoes },
                    metascore = item.metascore.trim().ifBlank { built.metascore }
                )
            }

            _uiState.update { cur ->
                if (cur.focusedDiscoverHero?.focusKey != focusKey) cur
                else cur.copy(focusedDiscoverHero = updatedHero)
            }
        }
    }

    private fun hasActiveStreamingServiceFilter(state: EmberUiState = _uiState.value): Boolean =
        state.filters.services.isNotEmpty() ||
            state.discoverFilters.services.isNotEmpty() ||
            state.globalStreamingServices.isNotEmpty() ||
            state.smartLists.any { it.filters.services.isNotEmpty() }

    internal fun recordServiceEnrichment(
        cardKey: String? = null,
        mediaKey: String? = null,
        tmdbId: Int = 0,
        isShow: Boolean = false,
        originatingService: String = "",
        usStreamingServices: List<String> = emptyList(),
        publishToState: Boolean = true
    ): Boolean {
        val cleanOriginating = originatingService.trim()
        val cleanServices = usStreamingServices
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
        val incoming = CachedCardServiceInfo(
            originatingService = cleanOriginating,
            usStreamingServices = cleanServices
        )
        if (incoming.isEmpty) return false

        val keys = buildList {
            if (!cardKey.isNullOrBlank()) add(cardKey)
            if (!mediaKey.isNullOrBlank()) add(mediaKey)
            if (tmdbId > 0) {
                add(if (isShow) "tv_$tmdbId" else "movie_$tmdbId")
                add(if (isShow) "show/$tmdbId" else "movie/$tmdbId")
            }
        }.distinct()
        if (keys.isEmpty()) return false

        var changed = false
        for (k in keys) {
            val prev = serviceEnrichmentCache[k]
            val merged = if (prev == null) incoming else prev.mergedWith(incoming)
            if (merged != prev) {
                serviceEnrichmentCache[k] = merged
                changed = true
            }
        }
        if (publishToState && changed) {
            val snapshot = serviceEnrichmentCache.toMap()
            _uiState.update { cur ->
                if (cur.serviceEnrichmentByKey == snapshot) cur
                else cur.copy(serviceEnrichmentByKey = snapshot)
            }
        }
        return changed
    }

    private data class ServiceHydrationTarget(
        val tmdbId: Int,
        val isShow: Boolean,
        val cardKey: String?,
        val mediaKey: String?
    ) {
        val dedupeKey: String get() = if (isShow) "tv_$tmdbId" else "movie_$tmdbId"
    }

    /**
     * Bounded reactive TMDB metadata hydrator for cards and calendar entries that lack
     * `services`/`networks` metadata when a Streaming Services filter is active.
     * Fetches lightweight TMDB details (`credits,watch/providers` + TV `networks`) in small
     * concurrent batches and publishes resolved [CachedCardServiceInfo] entries to
     * [EmberUiState.serviceEnrichmentByKey] so matching titles appear immediately instead of 0 items.
     */
    internal fun hydrateMissingStreamingServicesForActiveLists(
        extraCards: List<EmberCard> = emptyList(),
        extraCalendarEntries: List<CalendarEntry> = emptyList(),
        maxItemsPerWave: Int = 16
    ) {
        val state = _uiState.value
        if (state.activeCard != null) return
        if (!hasActiveStreamingServiceFilter(state)) return

        val orderedCards = buildList {
            when (state.currentScreen) {
                EmberScreen.Discover -> {
                    addAll(state.discoverItems.map { it.card })
                    addAll(extraCards)
                    addAll(state.selectedUnifiedWatchlistCards)
                    addAll(state.homeWatchlistRails.flatMap { it.items })
                    addAll(state.cards)
                }
                EmberScreen.Lists, EmberScreen.Watchlists -> {
                    addAll(state.selectedUnifiedWatchlistCards)
                    addAll(state.selectedSyncedWatchlistCards)
                    addAll(extraCards)
                    addAll(state.homeWatchlistRails.flatMap { it.items })
                    addAll(state.discoverItems.map { it.card })
                    addAll(state.cards)
                }
                else -> {
                    addAll(extraCards)
                    addAll(state.homeWatchlistRails.flatMap { it.items })
                    addAll(state.continueWatchingItems.map { it.card })
                    addAll(state.cards)
                    addAll(state.selectedUnifiedWatchlistCards)
                    addAll(state.selectedSyncedWatchlistCards)
                    addAll(state.discoverItems.map { it.card })
                }
            }
        }

        val orderedCalendar = buildList {
            addAll(extraCalendarEntries)
            addAll(state.traktCalendar)
        }

        val targetsByKey = LinkedHashMap<String, ServiceHydrationTarget>()

        fun considerCalendarEntry(entry: CalendarEntry) {
            if (entry.tmdbId <= 0) return
            val isShow = entry.mediaType == MediaType.SHOW
            val dedupeKey = if (isShow) "tv_${entry.tmdbId}" else "movie_${entry.tmdbId}"
            val mediaKey = if (isShow) "show/${entry.tmdbId}" else "movie/${entry.tmdbId}"
            if (dedupeKey in attemptedServiceHydrationKeys) return
            val existing = serviceEnrichmentCache[dedupeKey] ?: serviceEnrichmentCache[mediaKey]
            if (existing != null && existing.usStreamingServices.isNotEmpty()) return
            targetsByKey.putIfAbsent(
                dedupeKey,
                ServiceHydrationTarget(
                    tmdbId = entry.tmdbId,
                    isShow = isShow,
                    cardKey = null,
                    mediaKey = mediaKey
                )
            )
        }

        fun considerCard(card: EmberCard) {
            if (card.tmdbId <= 0) return
            if (card.services.isNotEmpty() || card.networks.isNotEmpty()) return
            val dedupeKey = if (card.isShow) "tv_${card.tmdbId}" else "movie_${card.tmdbId}"
            val mediaKey = card.toProgressMediaKey()
            if (dedupeKey in attemptedServiceHydrationKeys) return
            if (serviceEnrichmentCache[card.key] != null ||
                serviceEnrichmentCache[mediaKey] != null ||
                serviceEnrichmentCache[dedupeKey] != null
            ) {
                return
            }
            targetsByKey.putIfAbsent(
                dedupeKey,
                ServiceHydrationTarget(
                    tmdbId = card.tmdbId,
                    isShow = card.isShow,
                    cardKey = card.key,
                    mediaKey = mediaKey
                )
            )
        }

        if (state.currentScreen == EmberScreen.Calendar) {
            orderedCalendar.forEach(::considerCalendarEntry)
            orderedCards.forEach(::considerCard)
        } else {
            orderedCards.forEach(::considerCard)
            orderedCalendar.forEach(::considerCalendarEntry)
        }

        val targets = targetsByKey.values.take(maxItemsPerWave)
        if (targets.isEmpty()) return

        serviceHydrationJob?.cancel()
        serviceHydrationJob = viewModelScope.launch {
            targets.chunked(6).forEach { batch ->
                if (!hasActiveStreamingServiceFilter()) return@launch
                var batchUpdated = false
                coroutineScope {
                    batch.map { target ->
                        async {
                            if (!attemptedServiceHydrationKeys.add(target.dedupeKey)) return@async false
                            serviceHydrationSemaphore.withPermit {
                                val snap = runCatching {
                                    metadataRepo.fetchPreviewCastAndSynopsis(
                                        tmdbId = target.tmdbId,
                                        isShow = target.isShow
                                    )
                                }.getOrNull() ?: return@withPermit false
                                recordServiceEnrichment(
                                    cardKey = target.cardKey,
                                    mediaKey = target.mediaKey,
                                    tmdbId = target.tmdbId,
                                    isShow = target.isShow,
                                    originatingService = snap.originatingService,
                                    usStreamingServices = snap.usStreamingServices,
                                    publishToState = false
                                )
                            }
                        }
                    }.awaitAll().forEach { changed ->
                        if (changed) batchUpdated = true
                    }
                }
                if (batchUpdated) {
                    val snapshot = serviceEnrichmentCache.toMap()
                    _uiState.update { cur ->
                        if (cur.serviceEnrichmentByKey == snapshot) cur
                        else cur.copy(serviceEnrichmentByKey = snapshot)
                    }
                }
            }
        }
    }

    fun quickToggleWatchlist(card: EmberCard) {
        val currentState = _uiState.value
        val activeCombinedId = currentState.selectedUnifiedWatchlistId?.takeIf { selId ->
            (currentState.currentScreen == EmberScreen.Watchlists ||
                (currentState.currentScreen == EmberScreen.Lists && currentState.selectedListsSection == "watchlists")) &&
                currentState.combinedWatchlists.any { it.id == selId }
        }
        if (activeCombinedId != null) {
            toggleCardInUnifiedWatchlist(activeCombinedId, card)
            return
        }
        viewModelScope.launch {
            val mediaKey = card.toProgressMediaKey()
            val activeProfId = _uiState.value.activeProfileId
            val allLists = runCatching { db.syncedWatchlistDao().getWatchlistsForProfile(activeProfId) }.getOrDefault(emptyList())
            val primaryList = allLists.firstOrNull { it.source == SyncedWatchlistEntity.SOURCE_TRAKT }
                ?: allLists.firstOrNull { it.source == SyncedWatchlistEntity.SOURCE_LOCAL }
                ?: allLists.firstOrNull()
                ?: run {
                    val now = System.currentTimeMillis()
                    val created = SyncedWatchlistEntity(
                        watchlistId = UserProfileEntity.scopeKey(activeProfId, "wl_local_default"),
                        profileId = activeProfId,
                        name = "My Watchlist",
                        description = "Default vSeeTrakr watchlist",
                        source = SyncedWatchlistEntity.SOURCE_LOCAL,
                        showOnHome = true,
                        homeOrder = 0,
                        itemCount = 0,
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                    db.syncedWatchlistDao().upsertWatchlist(created)
                    created
                }

            val existingItems = db.syncedWatchlistDao().getWatchlistItems(primaryList.watchlistId)
            val alreadyInList = existingItems.any { it.mediaKey == mediaKey }
            val now = System.currentTimeMillis()
            if (alreadyInList) {
                db.syncedWatchlistDao().deleteWatchlistItem(primaryList.watchlistId, mediaKey)
                val remaining = db.syncedWatchlistDao().getWatchlistItems(primaryList.watchlistId)
                db.syncedWatchlistDao().upsertWatchlist(primaryList.copy(itemCount = remaining.size, updatedAtMs = now))
                runCatching {
                    traktListSyncRepo.pushWatchlistMutation(
                        watchlistId = primaryList.watchlistId,
                        mediaType = if (card.isShow) "show" else "movie",
                        tmdbId = card.tmdbId,
                        traktId = 0,
                        added = false
                    )
                }
                showMessage("Removed ${card.title} from ${primaryList.name}")
            } else {
                val newItem = SyncedWatchlistItemEntity(
                    entryKey = SyncedWatchlistItemEntity.buildKey(primaryList.watchlistId, mediaKey),
                    watchlistId = primaryList.watchlistId,
                    mediaKey = mediaKey,
                    mediaType = if (card.isShow) "show" else "movie",
                    title = card.title,
                    year = card.year ?: 0,
                    tmdbId = card.tmdbId,
                    traktId = 0,
                    imdbId = card.imdbId.orEmpty(),
                    posterUrl = card.posterAt(342),
                    rating = card.imdb ?: 0.0,
                    position = existingItems.size,
                    addedAtMs = now
                )
                db.syncedWatchlistDao().upsertWatchlistItem(newItem)
                val updated = db.syncedWatchlistDao().getWatchlistItems(primaryList.watchlistId)
                db.syncedWatchlistDao().upsertWatchlist(primaryList.copy(itemCount = updated.size, updatedAtMs = now))
                runCatching {
                    traktListSyncRepo.pushWatchlistMutation(
                        watchlistId = primaryList.watchlistId,
                        mediaType = if (card.isShow) "show" else "movie",
                        tmdbId = card.tmdbId,
                        traktId = 0,
                        added = true
                    )
                }
                showMessage("Added ${card.title} to ${primaryList.name}")
            }
        }
    }

    fun setTheatreGuideFilter(filter: String) {
        val normalized = when (filter) {
            "in_theaters_only", "streaming_now" -> filter
            else -> "all"
        }
        _uiState.update { it.copy(theatreGuideFilter = normalized) }
    }

    fun toggleTheatreReleaseReminder(item: CuratedDiscoverItem) {
        val tmdbId = item.card.tmdbId
        if (tmdbId <= 0) {
            showMessage("Unable to set reminder for ${item.card.title}.")
            return
        }
        viewModelScope.launch {
            val isSet = prefs.toggleTheatreReminder(
                com.example.data.repository.TheatreReleaseReminder(
                    tmdbId = tmdbId,
                    title = item.card.title,
                    releaseDate = item.expectedReleaseLabel.ifBlank { item.releaseDate },
                    posterUrl = item.card.posterAt(342).orEmpty()
                )
            )
            if (isSet) {
                val datePart = item.expectedReleaseLabel.ifBlank { item.releaseDate }
                    .takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                showMessage("Release reminder set for ${item.card.title}$datePart")
            } else {
                showMessage("Release reminder removed for ${item.card.title}")
            }
        }
    }

    fun openInlineTrailer(item: CuratedDiscoverItem) {
        if (!item.youtubeTrailerKey.isNullOrBlank()) {
            _uiState.update { it.copy(inlineTrailerItem = item) }
        } else {
            playDiscoverTrailer(item)
        }
    }

    fun closeInlineTrailer() {
        _uiState.update { it.copy(inlineTrailerItem = null) }
    }

    fun playDiscoverTrailer(item: CuratedDiscoverItem) {
        val key = item.youtubeTrailerKey?.trim().orEmpty()
        if (key.isNotBlank()) {
            playTrailer(key)
        } else {
            val query = Uri.encode("${item.card.title} ${item.card.year ?: ""} official trailer".trim())
            val url = Uri.parse("https://www.youtube.com/results?search_query=$query")
            val base = Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            for (pkg in listOf("com.google.android.youtube.tv", "com.google.android.youtube", null)) {
                try {
                    appContext.startActivity(Intent(base).apply { if (pkg != null) setPackage(pkg) })
                    return
                } catch (_: ActivityNotFoundException) {
                }
            }
            showMessage("No trailer found or YouTube app installed for ${item.card.title}.")
        }
    }

    private fun SyncedWatchlistItemEntity.toEmberCard(): EmberCard =
        com.example.data.repository.SeasonalWatchlistMerger.toNormalizedEmberCard(this)

    // ── Household Profile Management ("Who's Watching?") ────────────────────

    fun openProfilePicker() {
        _uiState.update {
            it.copy(
                showProfilePickerOverlay = true,
                pendingPinProfile = null,
                pinErrorMessage = null
            )
        }
    }

    fun closeProfilePicker() {
        _uiState.update {
            it.copy(
                showProfilePickerOverlay = false,
                pendingPinProfile = null,
                pinErrorMessage = null
            )
        }
    }

    fun requestSelectProfile(profile: UserProfileEntity) {
        if (profile.isPinProtected && profile.id != _uiState.value.activeProfileId) {
            _uiState.update {
                it.copy(
                    pendingPinProfile = profile,
                    pinErrorMessage = null
                )
            }
        } else {
            activateProfile(profile)
        }
    }

    fun submitProfilePin(pin: String) {
        val target = _uiState.value.pendingPinProfile ?: return
        if (target.verifyPin(pin)) {
            activateProfile(target)
        } else {
            _uiState.update { it.copy(pinErrorMessage = "Incorrect 4-digit PIN. Please try again.") }
        }
    }

    fun dismissProfilePinPrompt() {
        _uiState.update { it.copy(pendingPinProfile = null, pinErrorMessage = null) }
    }

    private fun activateProfile(profile: UserProfileEntity) {
        viewModelScope.launch {
            val previousId = _uiState.value.activeProfileId
            prefs.setActiveProfileId(profile.id)

            // Reset profile-scoped in-memory Trakt & list state so switching profiles has strict isolation
            if (previousId != profile.id) {
                traktUpNextFlow.value = emptyList()
                traktPlaybackFlow.value = emptyList()
                traktListsFlow.value = emptyList<TraktResolvedCard>() to emptyList()
                _uiState.update { state ->
                    val profileFilter = runCatching { prefs.getDefaultFilterForProfile(profile.id) }.getOrNull()
                        ?: EmberFilters(type = state.filters.type, hideCam = state.filters.hideCam)
                    state.copy(
                        activeProfileId = profile.id,
                        showProfilePickerOverlay = false,
                        pendingPinProfile = null,
                        pinErrorMessage = null,
                        traktUsername = null,
                        traktUpNext = emptyList(),
                        traktCalendar = emptyList(),
                        filters = profileFilter,
                        discoverFilters = profileFilter.copy(type = state.discoverFilters.type ?: profileFilter.type)
                    )
                }
                val isProfileTraktActive = runCatching { prefs.isTraktActiveForProfile(profile.id) }.getOrDefault(false)
                if (isProfileTraktActive) {
                    refreshTraktAll()
                } else {
                    loadCalendarWeek(activeCalendarWeekMondayIso(), forceRefresh = true)
                }
                val activeAuthUid = currentFirebaseUid()
                if (!activeAuthUid.isNullOrBlank()) {
                    startCloudSyncListeners(activeAuthUid)
                    pullAndReconcileCloudData("profile_switch")
                }
                syncActiveProfileToCloudIfNonKidsInternal()
                val kidsNote = if (profile.isKidsProfile) " • Kids PG/TV-PG ceiling active" else ""
                showMessage("Switched to ${profile.name}$kidsNote")
            } else {
                _uiState.update {
                    it.copy(
                        showProfilePickerOverlay = false,
                        pendingPinProfile = null,
                        pinErrorMessage = null
                    )
                }
            }
        }
    }

    fun createOrUpdateProfile(
        existingId: String?,
        name: String,
        avatarColorHex: String,
        avatarInitials: String,
        pinCode: String?,
        isKidsProfile: Boolean,
        askOnStartup: Boolean
    ) {
        val cleanName = name.trim().take(40)
        if (cleanName.isBlank()) {
            showMessage("Please enter a profile name.")
            return
        }
        viewModelScope.launch {
            val existing = existingId?.let { runCatching { db.userProfileDao().getProfileById(it) }.getOrNull() }
            val resolvedId = existing?.id ?: "prof_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}"
            val cleanInitials = avatarInitials.trim().uppercase().take(2)
                .ifBlank { UserProfileEntity.deriveInitials(cleanName) }
            val normalizedPin = UserProfileEntity.normalizePin(pinCode)
            val entity = UserProfileEntity(
                id = resolvedId,
                name = cleanName,
                avatarColorHex = avatarColorHex.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_COLOR_HEX },
                avatarInitials = cleanInitials,
                pinCode = normalizedPin,
                isKidsProfile = if (resolvedId == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID) false else isKidsProfile,
                askOnStartup = askOnStartup,
                createdAtMs = existing?.createdAtMs ?: System.currentTimeMillis()
            )
            db.userProfileDao().upsertProfile(entity)
            if (!entity.isKidsProfile) {
                runCatching { syncProfileEntityToCloud(entity) }
            }
            showMessage(if (existing == null) "Created profile ${entity.name}" else "Updated profile ${entity.name}")
        }
    }

    fun deleteProfile(profileId: String) {
        if (profileId == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID) {
            showMessage("The Primary profile cannot be deleted.")
            return
        }
        viewModelScope.launch {
            val target = runCatching { db.userProfileDao().getProfileById(profileId) }.getOrNull()
            db.syncedWatchlistDao().deleteWatchlistItemsForProfile(profileId)
            db.syncedWatchlistDao().deleteWatchlistsForProfile(profileId)
            db.watchProgressDao().deleteMovieProgressForProfile(profileId)
            db.watchProgressDao().deleteEpisodeProgressForProfile(profileId)
            prefs.clearProfilePreferences(profileId)
            db.userProfileDao().deleteProfileById(profileId)

            if (_uiState.value.activeProfileId == profileId) {
                prefs.setActiveProfileId(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                val primary = runCatching {
                    db.userProfileDao().getProfileById(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                }.getOrNull() ?: UserProfileEntity.defaultPrimaryProfile()
                activateProfile(primary)
            }
            showMessage("Deleted profile ${target?.name ?: profileId}")
        }
    }

    fun setShowProfilePickerOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setShowProfilePickerOnLaunch(enabled)
            val current = _uiState.value.activeProfile
            db.userProfileDao().upsertProfile(current.copy(askOnStartup = enabled))
            showMessage(if (enabled) "Will ask Who's Watching on launch" else "Disabled startup profile picker")
        }
    }

    fun setProfileKidsMode(profileId: String, isKids: Boolean) {
        if (profileId == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID && isKids) {
            showMessage("Keep Primary as an adult profile; create a Kids profile for PG/TV-PG filtering.")
            return
        }
        viewModelScope.launch {
            val target = runCatching { db.userProfileDao().getProfileById(profileId) }.getOrNull() ?: return@launch
            val updated = target.copy(isKidsProfile = isKids)
            db.userProfileDao().upsertProfile(updated)
            if (!isKids) {
                runCatching { syncProfileEntityToCloud(updated) }
            }
            showMessage(
                if (isKids) "${updated.name}: Kids PG / TV-PG ceiling enabled (local-only)"
                else "${updated.name}: Kids restriction removed"
            )
        }
    }

    private suspend fun syncActiveProfileToCloudIfNonKidsInternal() {
        val active = _uiState.value.activeProfile
        if (active.isKidsProfile) return
        syncProfileEntityToCloud(active)
    }

    private suspend fun syncProfileEntityToCloud(profile: UserProfileEntity) {
        if (profile.isKidsProfile) return
        if (!isFirebaseSignedIn()) return
        val snapshot = runCatching { prefs.snapshotProfileSettings(profile.id) }.getOrNull() ?: return
        val lists = runCatching { db.syncedWatchlistDao().getWatchlistsForProfile(profile.id) }.getOrDefault(emptyList())
        val cloudLists = lists.map { wl ->
            com.example.data.repository.CloudWatchlistDoc(
                watchlistId = wl.watchlistId,
                name = wl.name,
                description = wl.description,
                source = wl.source,
                traktListId = wl.traktListId,
                traktSlug = wl.traktSlug,
                isVipList = wl.isVipList,
                showOnHome = wl.showOnHome,
                homeOrder = wl.homeOrder,
                itemCount = wl.itemCount,
                itemsJson = "[]",
                updatedAtMs = wl.updatedAtMs
            )
        }
        val movieProg = runCatching { db.watchProgressDao().getAllMovieProgressForProfile(profile.id) }.getOrDefault(emptyList())
        val cloudProg = movieProg.map { m ->
            com.example.data.repository.CloudProgressDoc(
                mediaKey = UserProfileEntity.unscopeKey(profile.id, m.mediaKey),
                mediaType = "MOVIE",
                tmdbId = m.tmdbId,
                traktId = m.traktId,
                imdbId = m.imdbId,
                title = m.title,
                progress = m.progress,
                percentComplete = (m.progress * 100f).toInt().coerceIn(0, 100),
                isWatched = m.isWatched,
                lastWatchedAtMs = m.lastWatchedAtMs ?: 0L,
                updatedAtMs = m.updatedAtMs
            )
        }
        runCatching {
            firestoreRepo?.syncNonKidsProfileToCloud(
                profile = profile,
                settingsSnapshot = snapshot,
                localWatchlists = cloudLists,
                localProgress = cloudProg
            )
        }
    }

    // ── Global Poster & Font Scaling Controls ───────────────────────────────

    fun setPosterScale(scale: Float) {
        val snapped = com.example.ember.ui.UiScalingConfig.snapPosterScale(scale)
        _uiState.update { it.copy(posterScale = snapped) }
        viewModelScope.launch {
            prefs.setPosterScale(snapped)
        }
    }

    fun setFontScale(scale: Float) {
        val snapped = com.example.ember.ui.UiScalingConfig.snapFontScale(scale)
        _uiState.update { it.copy(fontScale = snapped) }
        viewModelScope.launch {
            prefs.setFontScale(snapped)
        }
    }

    fun resetDisplayScaling() {
        _uiState.update {
            it.copy(
                posterScale = com.example.ember.ui.UiScalingConfig.POSTER_SCALE_DEFAULT,
                fontScale = com.example.ember.ui.UiScalingConfig.FONT_SCALE_DEFAULT
            )
        }
        viewModelScope.launch {
            prefs.resetDisplayScaling()
            showMessage("Display scaling reset to 100% defaults")
        }
    }

    // ── GitHub Releases Startup Auto-Updater (delegated to AppUpdateManager) ─

    fun checkForAppUpdate(silent: Boolean = false) {
        appUpdateManager.checkForUpdate(
            silent = silent,
            currentVersionCode = BuildConfig.VERSION_CODE,
            onResultMessage = { message -> showMessage(message) }
        )
    }

    fun confirmAppUpdateDownload() {
        appUpdateManager.startDownloadAndInstall(
            context = getApplication(),
            onStatusMessage = { message -> showMessage(message) }
        )
    }

    fun retryInstallDownloadedApk() {
        appUpdateManager.retryInstall(
            context = getApplication(),
            onStatusMessage = { message -> showMessage(message) }
        )
    }

    fun launchCleanReinstallAppUpdate() {
        appUpdateManager.launchCleanReinstallFlow(
            context = getApplication(),
            onStatusMessage = { message -> showMessage(message) }
        )
    }

    fun dismissAppUpdateDialog() {
        appUpdateManager.dismissDialog()
    }

    private data class ContinueWatchingInputs(
        val upNextCards: List<TraktUpNextCard>,
        val movieRows: List<com.example.data.local.MovieWatchProgressEntity>,
        val episodeRows: List<com.example.data.local.EpisodeWatchProgressEntity>,
        val watchlistItems: List<SyncedWatchlistItemEntity>,
        val vseeCardsMap: Map<Int, List<EmberCard>>,
        val traktPlaybackItems: List<TraktPlaybackItem> = emptyList()
    )

    companion object {
        const val CALENDAR_VISIBLE_HYDRATION_LIMIT = 14
        const val TRAKT_VISIBLE_HYDRATION_LIMIT = 12
    }
}
