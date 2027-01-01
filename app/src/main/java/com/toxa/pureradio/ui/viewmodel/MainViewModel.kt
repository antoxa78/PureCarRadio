package com.toxa.pureradio.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.ComponentName
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.C
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.gson.Gson
import com.toxa.pureradio.PlaybackService
import com.toxa.pureradio.R
import com.toxa.pureradio.VoiceQuery
import com.toxa.pureradio.data.model.AppBackup
import com.toxa.pureradio.data.model.BackupSettings
import com.toxa.pureradio.data.model.Station
import com.toxa.pureradio.data.repository.RadioRepository
import com.toxa.pureradio.network.Country
import com.toxa.pureradio.network.Tag
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.toxa.pureradio.ui.MediaUtils
import com.toxa.pureradio.PlayerAction
import com.toxa.pureradio.dlna.DlnaClient
import com.toxa.pureradio.dlna.DlnaDevice
import com.toxa.pureradio.dlna.DlnaPlayback
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Job

enum class NavigationItem(val labelRes: Int) {
    Home(R.string.nav_home),
    Popular(R.string.nav_popular),
    Recent(R.string.nav_recent),
    Search(R.string.nav_search),
    Genres(R.string.nav_genres),
    Countries(R.string.nav_countries),
    Favourites(R.string.nav_favourites),
    Settings(R.string.nav_settings),
    Exit(R.string.nav_exit)
}

enum class AppLanguage(val code: String, val displayName: String) {
    English("en", "English"),
    Russian("ru", "Русский"),
    Ukrainian("uk", "Українська"),
    Hebrew("iw", "עברית")
}

data class GenreGroup(
    val genreName: String,
    val stations: List<Station>,
    val totalStations: Int = 0,
    val filteredCount: Int = 0,
    val isCountry: Boolean = false,
    /** False while this tile's counts are still being fetched (counts may be stale/unknown). */
    val isLoaded: Boolean = true
)

/** "filtered / total" for Home tiles; unknown values (still loading) show as an ellipsis. */
fun GenreGroup.countCaption(): String {
    val filtered = if (filteredCount < 0) "…" else filteredCount.toString()
    val total = if (totalStations <= 0 && !isLoaded) "…" else totalStations.toString()
    return "$filtered / $total"
}

enum class ScreensaverMode {
    StationInfo, BlackScreen
}

enum class GenreSortMode {
    Name, Count
}

enum class SearchMode {
    Name, Tag
}

enum class AppTheme(val labelRes: Int, val descRes: Int) {
    BlueNeon(R.string.theme_blue_neon, R.string.theme_blue_neon_desc),
    Violet(R.string.theme_violet, R.string.theme_violet_desc),
    Monochrome(R.string.theme_monochrome, R.string.theme_monochrome_desc),
    Forest(R.string.theme_forest, R.string.theme_forest_desc),
    Contrast(R.string.theme_contrast, R.string.theme_contrast_desc),
    Black(R.string.theme_black, R.string.theme_black_desc)
}

enum class WaveformType {
    Classic, Mirrored, BarsDots, BarDotsLevelHold
}

/** State of the manual "Check for updates" action in Settings. */
sealed class AppUpdateState {
    object Idle : AppUpdateState()
    object Checking : AppUpdateState()
    data class UpToDate(val currentVersion: String) : AppUpdateState()
    data class Available(val info: com.toxa.pureradio.network.AppUpdateInfo, val currentVersion: String) : AppUpdateState()
    object Failed : AppUpdateState()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = RadioRepository()
    private var player: Player? = null
    private val prefs = application.getSharedPreferences("pure_radio_prefs", Context.MODE_PRIVATE)

    /** Convenience helper to access localized strings from the ViewModel. */
    private fun str(resId: Int, vararg args: Any): String =
        getApplication<Application>().getString(resId, *args)

    private val _allStations = MutableStateFlow<List<Station>>(emptyList())
    private val _stations = MutableStateFlow<List<Station>>(emptyList())
    val stations: StateFlow<List<Station>> = _stations

    private val _genreGroups = MutableStateFlow<List<GenreGroup>>(emptyList())
    val genreGroups: StateFlow<List<GenreGroup>> = _genreGroups

    private val _selectedBitrates = MutableStateFlow<Set<BitrateFilter>>(loadBitrateFilters())
    val selectedBitrates: StateFlow<Set<BitrateFilter>> = _selectedBitrates

    /** Number of loaded stations before the bitrate filter (for "34 of 100 stations"). */
    val loadedStationCount: StateFlow<Int> = _allStations
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** How many loaded stations each bitrate chip would match on its own. */
    val bitrateCounts: StateFlow<Map<BitrateFilter, Int>> = _allStations
        .map { list ->
            BitrateFilter.entries.associateWith { f -> list.count { matchesBitrateFilter(it, setOf(f)) } }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _currentStation = MutableStateFlow<Station?>(null)
    val currentStation: StateFlow<Station?> = _currentStation

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _playbackTime = MutableStateFlow(0L)
    val playbackTime: StateFlow<Long> = _playbackTime

    private val _playbackDuration = MutableStateFlow(0L)
    val playbackDuration: StateFlow<Long> = _playbackDuration

    private val _bufferedPosition = MutableStateFlow(0L)
    val bufferedPosition: StateFlow<Long> = _bufferedPosition

    private val _isLive = MutableStateFlow(true)
    val isLive: StateFlow<Boolean> = _isLive

    companion object {
        const val MAX_BUFFER_MS = 60_000L
    }

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val defaultStartupCategory = NavigationItem.entries.firstOrNull {
        it.name == prefs.getString("default_startup_category", NavigationItem.Home.name)
    } ?: NavigationItem.Home
    private val _selectedNavItem = MutableStateFlow(defaultStartupCategory)
    val selectedNavItem: StateFlow<NavigationItem> = _selectedNavItem
    private val _defaultStartupCategory = MutableStateFlow(defaultStartupCategory)
    val defaultStartupCategoryFlow: StateFlow<NavigationItem> = _defaultStartupCategory

    private val _genreSortMode = MutableStateFlow(GenreSortMode.Count)
    val genreSortMode: StateFlow<GenreSortMode> = _genreSortMode

    private val _minTagFilter = MutableStateFlow(prefs.getBoolean("min_tag_filter", true))
    val minTagFilter: StateFlow<Boolean> = _minTagFilter

    private val _tags = MutableStateFlow<List<Tag>>(emptyList())
    val tags: StateFlow<List<Tag>> = combine(_tags, _genreSortMode) { tags, mode ->
        when (mode) {
            GenreSortMode.Name -> tags.sortedBy { it.name.lowercase() }
            GenreSortMode.Count -> tags.sortedByDescending { it.stationcount }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _countries = MutableStateFlow<List<Country>>(emptyList())
    val countries: StateFlow<List<Country>> = _countries

    private val _selectedTag = MutableStateFlow<Tag?>(null)
    val selectedTag: StateFlow<Tag?> = _selectedTag

    private val _selectedCountry = MutableStateFlow<Country?>(null)
    val selectedCountry: StateFlow<Country?> = _selectedCountry

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _searchMode = MutableStateFlow(SearchMode.Name)
    val searchMode: StateFlow<SearchMode> = _searchMode

    private val _tagSearchGroups = MutableStateFlow<List<GenreGroup>>(emptyList())
    val tagSearchGroups: StateFlow<List<GenreGroup>> = _tagSearchGroups

    private val _selectedSearchTag = MutableStateFlow<String?>(null)
    val selectedSearchTag: StateFlow<String?> = _selectedSearchTag

    private val _recentSearches = MutableStateFlow<List<String>>(loadRecentSearches())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    private val _tagSearchQuery = MutableStateFlow("")
    val tagSearchQuery: StateFlow<String> = _tagSearchQuery

    val filteredTags: StateFlow<List<Tag>> = combine(_tags, _tagSearchQuery, _genreSortMode, _selectedBitrates, _minTagFilter) { tags, query, mode, bitrates, minFilter ->
        val sorted = when (mode) {
            GenreSortMode.Name -> tags.sortedBy { it.name.lowercase() }
            GenreSortMode.Count -> tags.sortedByDescending { it.stationcount }
        }
        val filteredByQuery = if (query.isBlank()) sorted
        else sorted.filter { it.name.contains(query, ignoreCase = true) }
        
        val filteredByMin = if (minFilter) filteredByQuery.filter { it.stationcount >= 101 }
        else filteredByQuery

        filteredByMin
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _favorites = MutableStateFlow<Set<String>>(loadFavoritesFromPrefs())
    val favorites: StateFlow<Set<String>> = _favorites

    private val _favoriteStations = MutableStateFlow<List<Station>>(loadFavoriteStationsFromPrefs())

    private val _recentStations = MutableStateFlow<List<Station>>(loadRecentsFromPrefs())
    val recentStations: StateFlow<List<Station>> = _recentStations

    private val _visibleGenres = MutableStateFlow<Set<String>>(loadVisibleGenres())
    val visibleGenres: StateFlow<Set<String>> = _visibleGenres

    private val _visibleCountries = MutableStateFlow<Set<String>>(loadVisibleCountries())
    val visibleCountries: StateFlow<Set<String>> = _visibleCountries

    private val _hideBrokenStations = MutableStateFlow(loadHideBroken())
    val hideBrokenStations: StateFlow<Boolean> = _hideBrokenStations

    private val _stationOffset = MutableStateFlow(0)
    private val _hasMoreStations = MutableStateFlow(true)
    val hasMoreStations: StateFlow<Boolean> = _hasMoreStations

    private val _settingsSubMenu = MutableStateFlow<String?>(null)
    val settingsSubMenu: StateFlow<String?> = _settingsSubMenu

    private val _serverStats = MutableStateFlow<com.toxa.pureradio.network.ServerStats?>(null)
    val serverStats: StateFlow<com.toxa.pureradio.network.ServerStats?> = _serverStats

    private val _lastDbUpdate = MutableStateFlow<Long>(prefs.getLong("last_db_update", 0))
    val lastDbUpdate: StateFlow<Long> = _lastDbUpdate

    private val _autoUpdateInterval = MutableStateFlow(prefs.getInt("auto_update_interval", 24))
    val autoUpdateInterval: StateFlow<Int> = _autoUpdateInterval

    private val _screensaverEnabled = MutableStateFlow(prefs.getBoolean("screensaver_enabled", true))
    val screensaverEnabled: StateFlow<Boolean> = _screensaverEnabled

    private val _screensaverTimeout = MutableStateFlow(prefs.getInt("screensaver_timeout", 1))
    val screensaverTimeout: StateFlow<Int> = _screensaverTimeout

    private val _screensaverMode = MutableStateFlow(prefs.getString("screensaver_mode", ScreensaverMode.StationInfo.name)?.let {
        try { ScreensaverMode.valueOf(it) } catch (e: Exception) { ScreensaverMode.StationInfo }
    } ?: ScreensaverMode.StationInfo)
    val screensaverMode: StateFlow<ScreensaverMode> = _screensaverMode

    private val _showGenreDialog = MutableStateFlow<String?>(null)
    val showGenreDialog: StateFlow<String?> = _showGenreDialog

    private val _isScreensaverShowing = MutableStateFlow(false)
    val isScreensaverShowing: StateFlow<Boolean> = _isScreensaverShowing

    private val _pendingImportStations = MutableStateFlow<List<Station>?>(null)
    val pendingImportStations: StateFlow<List<Station>?> = _pendingImportStations

    /** Parsed app-data backup waiting for the user's confirmation. */
    private val _pendingBackupRestore = MutableStateFlow<AppBackup?>(null)
    val pendingBackupRestore: StateFlow<AppBackup?> = _pendingBackupRestore

    private val _filePickerState = MutableStateFlow<FilePickerState?>(null)
    val filePickerState: StateFlow<FilePickerState?> = _filePickerState

    private val _mediaMetadata = MutableStateFlow<androidx.media3.common.MediaMetadata?>(null)
    val mediaMetadata: StateFlow<androidx.media3.common.MediaMetadata?> = _mediaMetadata

    private val _audioFormat = MutableStateFlow<androidx.media3.common.Format?>(null)
    val audioFormat: StateFlow<androidx.media3.common.Format?> = _audioFormat

    private val _audioPassthrough = MutableStateFlow(prefs.getBoolean("audio_passthrough", false))
    val audioPassthrough: StateFlow<Boolean> = _audioPassthrough

    // ---- DLNA / UPnP output ----
    private val dlnaClient = DlnaClient(application.getSystemService(android.net.wifi.WifiManager::class.java))
    private val dlna = DlnaPlayback(viewModelScope, dlnaClient, android.os.SystemClock::elapsedRealtime)
    private var dlnaDiscoveryJob: Job? = null
    private var dlnaScanGeneration = 0

    private val _dlnaDevices = MutableStateFlow<List<DlnaDevice>>(emptyList())
    val dlnaDevices: StateFlow<List<DlnaDevice>> = _dlnaDevices

    private val _isDlnaScanning = MutableStateFlow(false)
    val isDlnaScanning: StateFlow<Boolean> = _isDlnaScanning

    val dlnaConnectingDevice = dlna.connecting
    val dlnaConnectedDevice = dlna.connected

    private val _dlnaDialogVisible = MutableStateFlow(false)
    val dlnaDialogVisible: StateFlow<Boolean> = _dlnaDialogVisible

    private val _dlnaError = MutableStateFlow<String?>(null)
    val dlnaError: StateFlow<String?> = _dlnaError

    /** Playlist the current station was started from, kept for DLNA next/previous. */
    private var lastPlaylist: List<Station> = emptyList()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized

    private val _appTheme = MutableStateFlow(loadAppTheme())
    val appTheme: StateFlow<AppTheme> = _appTheme

    private val _appLanguage = MutableStateFlow(loadAppLanguage())
    val appLanguage: StateFlow<AppLanguage> = _appLanguage
    private val _languageChangeEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val languageChangeEvent: SharedFlow<Unit> = _languageChangeEvent

    private val _quitConfirmationEnabled = MutableStateFlow(prefs.getBoolean("quit_confirmation", true))
    val quitConfirmationEnabled: StateFlow<Boolean> = _quitConfirmationEnabled

    private val _resumeLastStation = MutableStateFlow(prefs.getBoolean("resume_last_station", false))
    val resumeLastStation: StateFlow<Boolean> = _resumeLastStation

    private val _waveformType = MutableStateFlow(prefs.getString("waveform_type", WaveformType.Classic.name)?.let {
        try { WaveformType.valueOf(it) } catch (e: Exception) { WaveformType.Classic }
    } ?: WaveformType.Classic)
    val waveformType: StateFlow<WaveformType> = _waveformType

    private var lastInteractionTime = System.currentTimeMillis()
    private var consecutiveErrors = 0
    private val requests = StationRequests()

    /** Cancels pending and in-flight searches so stale results can't land on another screen. */
    private fun cancelSearchLoads() {
        // Cancelled requests skip their own cleanup, so release the spinner here.
        if (requests.cancelSearch()) _isLoading.value = false
        _stationOffset.value = 0
        _hasMoreStations.value = false
    }

    /** Current station-list load (popular / genre / country); a newer load cancels it. */
    private var stationsJob: kotlinx.coroutines.Job? = null
    /** Waits for the user to stop tapping filter chips before reloading. */
    private var filterRefreshJob: kotlinx.coroutines.Job? = null
    private val filterRefreshDelayMs = 300L

    /** Cancels any in-flight list load so an older, slower response can't replace newer results. */
    private fun startStationsLoad(block: suspend CoroutineScope.() -> Unit) {
        stationsJob?.cancel()
        requests.page?.cancel()
        stationsJob = viewModelScope.launch(block = block)
    }

    /** Stops list loads when leaving a list, so late results can't land on another screen. */
    private fun cancelStationLoads() {
        filterRefreshJob?.cancel()
        val wasRunning = stationsJob?.isActive == true || requests.page?.isActive == true
        stationsJob?.cancel()
        requests.page?.cancel()
        // Cancelled loads skip their own cleanup, so release the spinner here.
        if (wasRunning) _isLoading.value = false
    }

    /**
     * Stops the Home load when leaving the Home tab, so Home's top stations can't land
     * in another tab's list. Not used for Back from an opened tile: the tiles must keep loading.
     */
    private fun cancelHomeLoad() {
        val job = homeJob ?: return
        if (job.isActive) {
            job.cancel()
            _isLoading.value = false
        }
        homeJob = null
    }

    private val _searchFocusTrigger = MutableStateFlow(0)
    val searchFocusTrigger: StateFlow<Int> = _searchFocusTrigger

    /** Incremented only when Search is opened from the navigation, not on clear. */
    private val _voiceSearchTrigger = MutableStateFlow(0)
    val voiceSearchTrigger: StateFlow<Int> = _voiceSearchTrigger

    private var homeJob: kotlinx.coroutines.Job? = null

    /** In-memory cache of loaded Home tiles so returning to Home doesn't re-download. */
    private data class CachedGroup(val group: GenreGroup, val time: Long)
    private val homeGroupCache = java.util.concurrent.ConcurrentHashMap<String, CachedGroup>()
    private val homeGroupCacheTtlMs = 15 * 60 * 1000L

    /** Last known counts, persisted so a cold start can show complete tiles instantly. */
    private data class SavedCounts(val filtered: Int, val total: Int)
    private val savedHomeCounts: MutableMap<String, SavedCounts> = loadSavedHomeCounts()


    // ---- App update check state (declared before init, which schedules the auto check)
    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState

    /** Shown as a dialog when a newer release is found; null when nothing to show. */
    private val _appUpdateDialog = MutableStateFlow<com.toxa.pureradio.network.AppUpdateInfo?>(null)
    val appUpdateDialog: StateFlow<com.toxa.pureradio.network.AppUpdateInfo?> = _appUpdateDialog

    val currentAppVersion: String =
        com.toxa.pureradio.network.UpdateChecker.normalizeVersion(com.toxa.pureradio.BuildConfig.VERSION_NAME)

    private val _autoUpdateCheckEnabled = MutableStateFlow(prefs.getBoolean("auto_update_check", true))
    val autoUpdateCheckEnabled: StateFlow<Boolean> = _autoUpdateCheckEnabled

    init {
        viewModelScope.launch {
            // Let startup network requests (genres, stations) go first.
            delay(5_000)
            autoCheckForAppUpdate()
        }
        initializePlayer()
        loadTags()
        loadStats()
        selectNavigationItem(defaultStartupCategory, force = true)
        startPlaybackTimer()
        startScreensaverTimer()
        refreshFavoriteStations()
        refreshRecentStations()
        
        viewModelScope.launch {
            val isFirstRun = _lastDbUpdate.value == 0L
            checkAutoUpdate()
            if (isFirstRun && _selectedNavItem.value == NavigationItem.Home) {
                loadTopStations()
            }
        }
        viewModelScope.launch {
            delay(500)
            _isInitialized.value = true
        }
        viewModelScope.launch {
            // Wait for player to be initialized before attempting resume
            while (player == null) {
                delay(100)
            }
            if (_resumeLastStation.value && _currentStation.value == null) {
                val uuid = prefs.getString("last_station_uuid", null)
                val lastJson = prefs.getString("last_station_json", null)
                if (uuid != null && lastJson != null) {
                    try {
                        val station = com.google.gson.Gson().fromJson(lastJson, Station::class.java)
                        playStation(station)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun isMediaForCurrentStation(controller: MediaController): Boolean {
        val currentId = controller.currentMediaItem?.mediaId ?: return false
        val uuid = if (currentId.contains("|station:")) currentId.split("|")[1].removePrefix("station:") else currentId
        return uuid == _currentStation.value?.stationUuid
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer(retryCount: Int = 0) {
        val context = getApplication<Application>()
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))

        val controllerListener = object : MediaController.Listener {
            override fun onCustomCommand(
                controller: MediaController,
                command: androidx.media3.session.SessionCommand,
                args: android.os.Bundle
            ): com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> {
                if (command.customAction == PlaybackService.CMD_ICY_TITLE && dlnaConnectedDevice.value == null) {
                    val title = args.getString(PlaybackService.EXTRA_ICY_TITLE)
                    val stationUuid = args.getString(PlaybackService.EXTRA_STATION_UUID)
                    if (!title.isNullOrEmpty() &&
                        (stationUuid == null || stationUuid == _currentStation.value?.stationUuid)
                    ) {
                        val current = _mediaMetadata.value
                            ?: androidx.media3.common.MediaMetadata.Builder().build()
                        _mediaMetadata.value = current.buildUpon()
                            .setTitle(title)
                            .build()
                    }
                }
                return com.google.common.util.concurrent.Futures.immediateFuture(
                    androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS)
                )
            }
        }

        val future = MediaController.Builder(context, sessionToken)
            .setListener(controllerListener)
            .buildAsync()

        future.addListener({
            try {
                val controller = future.get()
                if (controllerFuture !== future) {
                    controller.release()
                    return@addListener
                }
                player = controller
                controllerFuture = null
                controller.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        // Service handles auto-skip now, we just update UI if needed
                        _error.value = str(R.string.error_playback_failed, error.message ?: "unknown")
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (dlnaConnectedDevice.value != null) {
                            if (isPlaying) {
                                // The media session/notification started local audio while
                                // casting. Keep the phone silent and restart the DLNA stream.
                                controller.stop()
                                _currentStation.value?.let { playOnDlna(it, true) }
                            }
                            return
                        }
                        if (isPlaying && dlna.restoringLocal) dlna.cancelTransfer()
                        _isPlaying.value = isPlaying
                        if (isPlaying) lastInteractionTime = System.currentTimeMillis()
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (dlnaConnectingDevice.value != null) dlna.cancelTransfer()
                    }

                    override fun onMediaMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                        if (dlnaConnectedDevice.value == null && isMediaForCurrentStation(controller)) {
                            _mediaMetadata.value = metadata
                        }
                    }

                    override fun onPlaylistMetadataChanged(metadata: androidx.media3.common.MediaMetadata) {
                        if (dlnaConnectedDevice.value == null && isMediaForCurrentStation(controller) &&
                            (_mediaMetadata.value == null || _mediaMetadata.value?.title.isNullOrEmpty())
                        ) {
                            _mediaMetadata.value = metadata
                        }
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        val stationJson = mediaItem?.mediaMetadata?.extras?.getString("station_full_json")
                        val newStation: Station? = if (stationJson != null) {
                            try {
                                com.google.gson.Gson().fromJson(stationJson, Station::class.java)
                            } catch (_: Exception) { null }
                        } else if (mediaItem != null) {
                            val rawId = mediaItem.mediaId
                            val uuid = if (rawId.contains("|station:")) rawId.split("|")[1].removePrefix("station:") else rawId

                            _allStations.value.find { it.stationUuid == uuid }
                                ?: _favoriteStations.value.find { it.stationUuid == uuid }
                                ?: _recentStations.value.find { it.stationUuid == uuid }
                        } else null

                        if (newStation != null) {
                            val isDifferentStation = newStation.stationUuid != _currentStation.value?.stationUuid
                            if (isDifferentStation) dlna.cancelTransfer()
                            _currentStation.value = newStation
                            addToRecent(newStation)
                            if (isDifferentStation) {
                                _audioFormat.value = null
                            }
                        }
                        _mediaMetadata.value = mediaItem?.mediaMetadata
                    }

                    override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                        if (dlnaConnectedDevice.value != null || !isMediaForCurrentStation(controller)) return
                        for (group in tracks.groups) {
                            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                                for (i in 0 until group.length) {
                                    if (group.isTrackSelected(i)) {
                                        _audioFormat.value = group.getTrackFormat(i)
                                        break
                                    }
                                }
                            }
                        }
                    }
                })

                // Sync initial state
                if (dlnaConnectedDevice.value != null) {
                    controller.stop()
                    return@addListener
                }
                _isPlaying.value = controller.isPlaying
                _mediaMetadata.value = controller.mediaMetadata
                
                controller.currentTracks.let { tracks ->
                    for (group in tracks.groups) {
                        if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                            for (i in 0 until group.length) {
                                if (group.isTrackSelected(i)) {
                                    _audioFormat.value = group.getTrackFormat(i)
                                    break
                                }
                            }
                        }
                    }
                }
                val currentId = controller.currentMediaItem?.mediaId
                val currentUuid = if (currentId?.contains("|station:") == true) currentId.split("|")[1].removePrefix("station:") else currentId
                
                _currentStation.value = _allStations.value.find { it.stationUuid == currentUuid }
                    ?: _favoriteStations.value.find { it.stationUuid == currentUuid }
                    ?: _recentStations.value.find { it.stationUuid == currentUuid }
                
                // If still null, try to resolve from the media item metadata
                if (_currentStation.value == null && controller.currentMediaItem != null) {
                    val stationJson = controller.currentMediaItem?.mediaMetadata?.extras?.getString("station_full_json")
                    if (stationJson != null) {
                        try {
                            val station = com.google.gson.Gson().fromJson(stationJson, Station::class.java)
                            _currentStation.value = station
                        } catch (_: Exception) {}
                    }
                }
            } catch (e: Exception) {
                if (retryCount < 3) {
                    controllerFuture = null
                    viewModelScope.launch {
                        delay(2000L * (retryCount + 1))
                        initializePlayer(retryCount + 1)
                    }
                } else {
                    controllerFuture = null
                    _error.value = str(R.string.error_playback_service)
                }
            }
        }, com.google.common.util.concurrent.MoreExecutors.directExecutor())
        controllerFuture = future
    }

    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<*>? = null

    private fun reinitializePlayer() {
        dlna.cancelTransfer()
        val stationToRestore = _currentStation.value.takeIf { dlnaConnectedDevice.value == null }
        val resumePlayback = _isPlaying.value || player?.isPlaying == true || player?.playWhenReady == true
        player?.release()
        player = null
        controllerFuture?.cancel(true)
        controllerFuture = null

        val context = getApplication<Application>()
        val intent = android.content.Intent(context, PlaybackService::class.java)
        context.stopService(intent)
        viewModelScope.launch {
            delay(300)
            initializePlayer()
            if (stationToRestore != null) {
                var waited = 0
                while (player == null && waited < 100) {
                    delay(100)
                    waited++
                }
                if (player != null) {
                    playStation(stationToRestore, autoPlay = resumePlayback)
                }
            }
        }
    }

    fun toggleAudioPassthrough() {
        val newValue = !_audioPassthrough.value
        _audioPassthrough.value = newValue
        prefs.edit().putBoolean("audio_passthrough", newValue).apply()
        reinitializePlayer()
    }

    // ---- DLNA / UPnP casting -------------------------------------------------------------

    fun openDlnaDialog() {
        _dlnaDialogVisible.value = true
        _dlnaError.value = null
        startDlnaDiscovery()
    }

    fun closeDlnaDialog() {
        if (dlnaConnectingDevice.value != null) dlna.cancelTransfer()
        _dlnaDialogVisible.value = false
        stopDlnaDiscovery()
    }

    private fun stopDlnaDiscovery() {
        dlnaScanGeneration++
        dlnaDiscoveryJob?.cancel()
        dlnaDiscoveryJob = null
        _isDlnaScanning.value = false
    }

    fun startDlnaDiscovery() {
        val generation = ++dlnaScanGeneration
        dlnaDiscoveryJob?.cancel()
        _dlnaDevices.value = emptyList()
        _dlnaError.value = null
        _isDlnaScanning.value = true
        dlnaDiscoveryJob = viewModelScope.launch {
            try {
                dlnaClient.discover(timeoutMs = 5000L) { device ->
                    if (generation == dlnaScanGeneration) {
                        _dlnaDevices.update { current ->
                            if (current.any { it.id == device.id }) current else current + device
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == dlnaScanGeneration) {
                    _dlnaError.value = str(R.string.dlna_discovery_error)
                }
            } finally {
                if (generation == dlnaScanGeneration) {
                    _isDlnaScanning.value = false
                }
            }
        }
    }

    fun connectToDlnaDevice(device: DlnaDevice) {
        val station = _currentStation.value
        val shouldPlay = station != null && (_isPlaying.value ||
            (dlnaConnectedDevice.value == null && player?.playWhenReady == true &&
                player?.playbackState == Player.STATE_BUFFERING))
        _dlnaError.value = null
        dlna.connect(device, station, shouldPlay) { result ->
            if (result.isSuccess) {
                player?.pause()
                player?.stop()
                _mediaMetadata.value = null
                _audioFormat.value = null
                _isPlaying.value = shouldPlay
                resetProgress()
                closeDlnaDialog()
            } else {
                _dlnaError.value = str(
                    R.string.dlna_connect_failed,
                    device.name,
                    result.exceptionOrNull()?.message ?: "unknown"
                )
            }
        }
    }

    fun disconnectDlna() {
        if (dlnaConnectedDevice.value == null) return
        val station = _currentStation.value
        val wasPlaying = _isPlaying.value
        _isPlaying.value = false
        _dlnaError.value = null
        resetProgress()
        dlna.disconnect {
            if (station != null) {
                val playlist = lastPlaylist.takeIf { list ->
                    list.size > 1 && list.any { it.stationUuid == station.stationUuid }
                }
                playStation(station, playlist = playlist, autoPlay = wasPlaying)
            }
        }
    }

    private fun playOnDlna(station: Station, autoPlay: Boolean) {
        resetProgress()
        _isPlaying.value = autoPlay
        dlna.load(station, autoPlay) { error ->
            _isPlaying.value = false
            _error.value = str(R.string.dlna_play_failed, error.message ?: "unknown")
        }
    }

    private fun startScreensaverTimer() {
        viewModelScope.launch {
            while (true) {
                if (_screensaverEnabled.value && _isPlaying.value && !_isScreensaverShowing.value) {
                    val idleTime = System.currentTimeMillis() - lastInteractionTime
                    if (idleTime > _screensaverTimeout.value * 60 * 1000L) {
                        _isScreensaverShowing.value = true
                    }
                }
                kotlinx.coroutines.delay(5000)
            }
        }
    }

    fun resetScreensaverTimer() {
        lastInteractionTime = System.currentTimeMillis()
        if (_isScreensaverShowing.value) {
            _isScreensaverShowing.value = false
        }
    }

    private suspend fun checkAutoUpdate() {
        val intervalHours = _autoUpdateInterval.value
        if (intervalHours > 0) {
            val lastUpdate = _lastDbUpdate.value
            val now = System.currentTimeMillis()
            val intervalMillis = intervalHours * 60 * 60 * 1000L
            if (now - lastUpdate > intervalMillis) {
                performUpdate()
            }
        }
    }

    fun setAutoUpdateInterval(hours: Int) {
        _autoUpdateInterval.value = hours
        prefs.edit().putInt("auto_update_interval", hours).apply()
        if (hours > 0) viewModelScope.launch { checkAutoUpdate() }
    }

    fun toggleScreensaver(enabled: Boolean) {
        _screensaverEnabled.value = enabled
        prefs.edit().putBoolean("screensaver_enabled", enabled).apply()
    }

    fun setScreensaverTimeout(minutes: Int) {
        _screensaverTimeout.value = minutes
        prefs.edit().putInt("screensaver_timeout", minutes).apply()
    }

    fun setScreensaverMode(mode: ScreensaverMode) {
        _screensaverMode.value = mode
        prefs.edit().putString("screensaver_mode", mode.name).apply()
    }

    data class FilePickerState(
        val currentPath: String,
        val files: List<File>,
        val isExport: Boolean,
        val suggestedFileName: String = "",
        val backupMode: Boolean = false
    )

    fun openFilePicker(
        isExport: Boolean,
        suggestedFileName: String = "",
        backupMode: Boolean = false
    ) {
        val root = Environment.getExternalStorageDirectory() ?: File("/")
        // If we are in the root, also try to find 'Download' folder which is most common on TV
        val initialDir = if (!isExport) {
            val downloadDir = File(root, "Download")
            if (downloadDir.exists() && downloadDir.isDirectory) downloadDir else root
        } else {
            root
        }
        
        _filePickerState.value = FilePickerState(
            currentPath = initialDir.absolutePath,
            files = listFiles(initialDir),
            isExport = isExport,
            suggestedFileName = suggestedFileName,
            backupMode = backupMode
        )
    }

    fun closeFilePicker() {
        _filePickerState.value = null
    }

    fun navigateInFilePicker(directory: File) {
        val currentState = _filePickerState.value ?: return
        _filePickerState.value = currentState.copy(
            currentPath = directory.absolutePath,
            files = listFiles(directory)
        )
    }

    fun navigateUpFilePicker() {
        val currentState = _filePickerState.value ?: return
        val currentFile = File(currentState.currentPath)
        val parent = currentFile.parentFile ?: return
        _filePickerState.value = currentState.copy(
            currentPath = parent.absolutePath,
            files = listFiles(parent)
        )
    }

    private fun listFiles(directory: File): List<File> {
        val files = directory.listFiles()
        if (files == null) {
            _error.value = str(R.string.error_permission_denied, directory.name)
            return emptyList()
        }
        return files.toList().sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun handleFileSelection(file: File) {
        val currentState = _filePickerState.value ?: return
        if (currentState.isExport) {
            val targetFile = if (file.isDirectory) {
                File(file, currentState.suggestedFileName)
            } else {
                file
            }
            if (currentState.backupMode) {
                saveBackupToFile(targetFile)
            } else {
                saveFavoritesToFile(targetFile)
            }
            closeFilePicker()
        } else {
            if (!file.isDirectory) {
                prepareImportFromFile(file)
            }
        }
    }

    private fun prepareImportFromFile(file: File) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val text = withContext(Dispatchers.IO) { file.readText() }
                processImportText(text)
                closeFilePicker()
            } catch (e: Exception) {
                _error.value = str(R.string.error_import_failed, e.message ?: "unknown")
                closeFilePicker()
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Processes either a JSON app-data backup or a legacy M3U/PLS favourites playlist. */
    private fun processImportText(text: String) {
        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.startsWith("{")) {
            val backup = try {
                Gson().fromJson(trimmed, AppBackup::class.java)
            } catch (_: Exception) {
                null
            }
            if (backup == null || backup.format != AppBackup.FORMAT ||
                backup.version < 1 ||
                (backup.favorites == null && backup.favoriteUuids == null)
            ) {
                _error.value = str(R.string.error_invalid_backup)
                return
            }
            if (backup.version > AppBackup.CURRENT_VERSION) {
                _error.value = str(R.string.error_backup_newer_version)
                return
            }
            android.util.Log.d(
                "PureRadioBackup",
                "Parsed backup: ${backup.favorites?.size ?: 0} stations, " +
                    "${backup.favoriteUuids?.size ?: 0} favourite IDs"
            )
            _pendingBackupRestore.value = sanitizeBackup(backup)
            return
        }

        val importedStations = parsePlaylistLines(text.lines())
        if (importedStations.isNotEmpty()) {
            _pendingImportStations.value = importedStations
        } else {
            _error.value = str(R.string.error_no_stations_in_file)
        }
    }

    /**
     * Drops invalid entries from an untrusted JSON file and de-duplicates
     * favourites, so later screens can trust the backup's contents.
     */
    private fun sanitizeBackup(backup: AppBackup): AppBackup {
        val stations = backup.favorites.orEmpty()
            .mapNotNull { sanitizeStation(it) }
            .distinctBy { it.stationUuid }
        val uuids = backup.favoriteUuids.orEmpty()
            .filter { it.isNotBlank() }
            .distinct()
        return backup.copy(favorites = stations, favoriteUuids = uuids)
    }

    private fun sanitizeStation(station: Station): Station? = try {
        val url = station.url.orEmpty()
        val uuid = station.stationUuid.orEmpty()
            .ifBlank { java.util.UUID.randomUUID().toString() }
        station.copy(
            stationUuid = uuid,
            name = station.name.orEmpty().ifBlank { url.ifBlank { "Unknown station" } },
            favicon = station.favicon.orEmpty(),
            tags = station.tags.orEmpty(),
            country = station.country.orEmpty(),
            language = station.language.orEmpty(),
            codec = station.codec.orEmpty()
        )
    } catch (_: Exception) {
        null
    }

    fun confirmRestore(replace: Boolean) {
        val stations = _pendingImportStations.value ?: return
        if (replace) {
            _favorites.value = emptySet()
            _favoriteStations.value = emptyList()
        }
        mergeImportedStations(stations)
        _pendingImportStations.value = null
    }

    fun cancelRestore() {
        _pendingImportStations.value = null
    }

    fun confirmBackupRestore() {
        val backup = _pendingBackupRestore.value ?: return
        _pendingBackupRestore.value = null
        applyBackup(backup)
        _error.value = str(R.string.status_backup_restored)
    }

    fun cancelBackupRestore() {
        _pendingBackupRestore.value = null
    }

    fun suggestedBackupFileName(): String =
        "pure_radio_backup_${SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())}.json"

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val context = getApplication() as Context
                val content = createBackupJson()
                writeUriBytes(context, uri, content.toByteArray(Charsets.UTF_8))
                android.util.Log.d("PureRadioBackup", "Exported backup: ${content.length} characters")
                _error.value = str(R.string.status_backup_exported)
            } catch (e: Exception) {
                _error.value = str(R.string.error_export_failed, e.message ?: "unknown")
            }
        }
    }

    /**
     * Writes to a document URI, preferring truncating mode. Some document
     * providers reject "wt" or do not truncate with plain "w".
     */
    private suspend fun writeUriBytes(context: Context, uri: Uri, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            var lastFailure: Exception? = null
            for (mode in listOf("wt", "w")) {
                try {
                    val stream = context.contentResolver.openOutputStream(uri, mode) ?: continue
                    stream.use { it.write(bytes) }
                    return@withContext
                } catch (e: Exception) {
                    lastFailure = e
                }
            }
            throw lastFailure ?: error("Could not open the selected file")
        }
    }

    private fun createBackupJson(): String {
        val backup = AppBackup(
            createdAt = System.currentTimeMillis(),
            appVersion = com.toxa.pureradio.BuildConfig.VERSION_NAME,
            favorites = _favoriteStations.value,
            favoriteUuids = _favorites.value.sorted(),
            settings = BackupSettings(
                appTheme = _appTheme.value.name,
                appLanguage = _appLanguage.value.code,
                defaultStartupCategory = _defaultStartupCategory.value.name,
                quitConfirmation = _quitConfirmationEnabled.value,
                resumeLastStation = _resumeLastStation.value,
                waveformType = _waveformType.value.name,
                screensaverEnabled = _screensaverEnabled.value,
                screensaverTimeoutMinutes = _screensaverTimeout.value,
                screensaverMode = _screensaverMode.value.name,
                audioPassthrough = _audioPassthrough.value,
                autoUpdateIntervalHours = _autoUpdateInterval.value,
                autoUpdateCheck = _autoUpdateCheckEnabled.value,
                minTagFilter = _minTagFilter.value,
                hideBrokenStations = _hideBrokenStations.value,
                bitrateFilters = _selectedBitrates.value.map { it.name }.sorted(),
                visibleGenres = _visibleGenres.value.sorted(),
                visibleCountries = _visibleCountries.value.sorted()
            )
        )
        return Gson().newBuilder().setPrettyPrinting().create().toJson(backup)
    }

    private fun applyBackup(backup: AppBackup) {
        val settings = backup.settings ?: BackupSettings()

        val stations = backup.favorites.orEmpty()
        val stationIds = stations.map { it.stationUuid }.toSet()
        val favoriteIds = (stationIds + backup.favoriteUuids.orEmpty())
            .filter { it.isNotBlank() }
            .toSet()
        _favoriteStations.value = stations
        _favorites.value = favoriteIds
        saveFavoritesToPrefs(favoriteIds, stations)
        android.util.Log.d(
            "PureRadioBackup",
            "Restored ${stations.size} favourite stations and ${favoriteIds.size} favourite IDs"
        )
        // Keep the visible lists in sync even if the backup was restored from
        // Settings; otherwise a stale list can survive until the next reload.
        _allStations.value = stations
        _stations.value = stations
        if (favoriteIds.size > stationIds.size) {
            // The backup had favourite IDs without full station objects.
            refreshFavoriteStations()
        }

        val editor = prefs.edit()
        var languageChanged = false
        var audioPassthroughChanged = false

        settings.appTheme?.let { name ->
            AppTheme.entries.firstOrNull { it.name == name }?.let { theme ->
                _appTheme.value = theme
                editor.putString("app_theme", theme.name)
            }
        }

        settings.appLanguage?.let { code ->
            AppLanguage.entries.firstOrNull { it.code == code }?.let { language ->
                languageChanged = _appLanguage.value != language
                _appLanguage.value = language
                editor.putString("app_language", language.code)
            }
        }

        settings.defaultStartupCategory?.let { name ->
            val allowed = setOf(
                NavigationItem.Home, NavigationItem.Popular, NavigationItem.Recent,
                NavigationItem.Genres, NavigationItem.Countries, NavigationItem.Favourites
            )
            NavigationItem.entries.firstOrNull { it.name == name && it in allowed }?.let { category ->
                _defaultStartupCategory.value = category
                editor.putString("default_startup_category", category.name)
            }
        }

        settings.quitConfirmation?.let {
            _quitConfirmationEnabled.value = it
            editor.putBoolean("quit_confirmation", it)
        }

        settings.resumeLastStation?.let {
            _resumeLastStation.value = it
            editor.putBoolean("resume_last_station", it)
        }

        settings.waveformType?.let { name ->
            WaveformType.entries.firstOrNull { it.name == name }?.let { type ->
                _waveformType.value = type
                editor.putString("waveform_type", type.name)
            }
        }

        settings.screensaverEnabled?.let {
            _screensaverEnabled.value = it
            editor.putBoolean("screensaver_enabled", it)
        }

        settings.screensaverTimeoutMinutes?.takeIf { it in setOf(1, 5, 10, 20, 30) }?.let {
            _screensaverTimeout.value = it
            editor.putInt("screensaver_timeout", it)
        }

        settings.screensaverMode?.let { name ->
            ScreensaverMode.entries.firstOrNull { it.name == name }?.let { mode ->
                _screensaverMode.value = mode
                editor.putString("screensaver_mode", mode.name)
            }
        }

        settings.audioPassthrough?.let {
            audioPassthroughChanged = _audioPassthrough.value != it
            _audioPassthrough.value = it
            editor.putBoolean("audio_passthrough", it)
        }

        settings.autoUpdateIntervalHours?.takeIf { it in setOf(0, 12, 24) }?.let {
            _autoUpdateInterval.value = it
            editor.putInt("auto_update_interval", it)
        }

        settings.autoUpdateCheck?.let {
            _autoUpdateCheckEnabled.value = it
            editor.putBoolean("auto_update_check", it)
        }

        settings.minTagFilter?.let {
            _minTagFilter.value = it
            editor.putBoolean("min_tag_filter", it)
        }

        settings.hideBrokenStations?.let {
            _hideBrokenStations.value = it
            editor.putBoolean("hide_broken", it)
        }

        settings.bitrateFilters?.let { names ->
            val filters = names.mapNotNull { name ->
                BitrateFilter.entries.firstOrNull { it.name == name }
            }.toSet()
            _selectedBitrates.value = filters
            editor.putStringSet("bitrate_filters", filters.map { it.name }.toSet())
        }

        settings.visibleGenres?.let { genres ->
            val genresSet = genres.toSet()
            _visibleGenres.value = genresSet
            editor.putStringSet("visible_genres", genresSet)
            editor.putBoolean("home_genres_initialized", true)
        }

        settings.visibleCountries?.let { countries ->
            val countriesSet = countries.toSet()
            _visibleCountries.value = countriesSet
            editor.putStringSet("visible_countries", countriesSet)
        }

        editor.apply()

        if (audioPassthroughChanged) reinitializePlayer()
        if (languageChanged) _languageChangeEvent.tryEmit(Unit)
    }

    private fun saveBackupToFile(file: File) {
        viewModelScope.launch {
            try {
                val content = createBackupJson()
                withContext(Dispatchers.IO) { file.writeText(content) }
                _error.value = str(R.string.status_backup_exported)
            } catch (e: Exception) {
                _error.value = str(R.string.error_export_failed, e.message ?: "unknown")
            }
        }
    }

    private fun saveFavoritesToFile(file: File) {
        viewModelScope.launch {
            try {
                val content = generateM3uContent()
                withContext(Dispatchers.IO) { file.writeText(content) }
                _error.value = str(R.string.status_favorites_exported_to, file.name)
            } catch (e: Exception) {
                _error.value = str(R.string.error_export_failed, e.message ?: "unknown")
            }
        }
    }

    private fun generateM3uContent(): String {
        val stations = _favoriteStations.value
        val content = StringBuilder("#EXTM3U\n")
        stations.forEach { station ->
            content.append("#EXTINF:-1 tvg-id=\"${station.stationUuid}\" tvg-logo=\"${station.favicon}\" group-title=\"${station.tags}\" tvg-country=\"${station.countryCode ?: ""}\",${station.name}\n")
            // Custom tag for full station metadata recovery (values are escaped)
            content.append("#EXT-X-PURE-RADIO-DATA:uuid=${escapeM3uValue(station.stationUuid)};name=${escapeM3uValue(station.name)};favicon=${escapeM3uValue(station.favicon)};tags=${escapeM3uValue(station.tags)};country=${escapeM3uValue(station.country)};countrycode=${escapeM3uValue(station.countryCode ?: "")};lang=${escapeM3uValue(station.language)};votes=${station.votes};codec=${escapeM3uValue(station.codec ?: "")};bitrate=${station.bitrate}\n")
            content.append("${station.streamUrl}\n")
        }
        return content.toString()
    }

    private fun escapeM3uValue(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace("=", "\\=")
    }

    private fun splitM3uData(data: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < data.length) {
            val c = data[i]
            if (c == '\\' && i + 1 < data.length) {
                current.append(c)
                current.append(data[i + 1])
                i += 2
            } else if (c == delimiter) {
                result.add(current.toString())
                current.clear()
                i += 1
            } else {
                current.append(c)
                i += 1
            }
        }
        result.add(current.toString())
        return result
    }

    private fun unescapeM3uValue(value: String): String {
        return value
            .replace("\\;", ";")
            .replace("\\=", "=")
            .replace("\\\\", "\\")
    }

    private fun parsePlaylistLines(lines: List<String>): List<Station> {
        if (lines.isEmpty()) return emptyList()
        
        val firstLine = lines.firstOrNull { it.isNotBlank() }?.trim()?.removePrefix("\uFEFF") ?: return emptyList()
        
        return when {
            firstLine.startsWith("#EXTM3U", ignoreCase = true) -> parseM3uLines(lines)
            firstLine.startsWith("[playlist]", ignoreCase = true) -> parsePlsLines(lines)
            else -> parseM3uLines(lines)
        }
    }

    private fun parsePlsLines(lines: List<String>): List<Station> {
        val importedStations = mutableListOf<Station>()
        val entries = mutableMapOf<Int, MutableMap<String, String>>()
        
        for (line in lines) {
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty() || trimmedLine.startsWith("[") || trimmedLine.startsWith("#")) continue
            
            val parts = trimmedLine.split("=", limit = 2)
            if (parts.size < 2) continue
            
            val key = parts[0].trim()
            val value = parts[1].trim()
            
            val keyName = key.filter { it.isLetter() }.lowercase()
            val index = key.filter { it.isDigit() }.toIntOrNull() ?: continue
            
            val entry = entries.getOrPut(index) { mutableMapOf() }
            entry[keyName] = value
        }
        
        entries.keys.sorted().forEach { index ->
            val entry = entries[index] ?: return@forEach
            val url = entry["file"] ?: entry["url"] ?: return@forEach
            val name = entry["title"] ?: url.substringAfterLast("/").substringBefore("?")
            
            importedStations.add(Station(
                stationUuid = java.util.UUID.randomUUID().toString(),
                name = name,
                url = url,
                favicon = "",
                tags = "",
                country = "",
                countryCode = null,
                language = "",
                votes = 0,
                codec = "",
                bitrate = 0
            ))
        }
        
        return importedStations
    }

    private fun parseM3uLines(lines: List<String>): List<Station> {
        val importedStations = mutableListOf<Station>()
        var currentName = ""
        var currentUuid = ""
        var currentFavicon = ""
        var currentTags = ""
        var currentCountry = ""
        var currentCountryCode = ""
        var currentLanguage = ""
        var currentVotes = 0
        var currentCodec = ""
        var currentBitrate = 0
        
        for (line in lines) {
            val trimmedLine = line.trim()
            if (trimmedLine.isEmpty()) continue
            
            when {
                trimmedLine.startsWith("#EXT-X-PURE-RADIO-DATA:") -> {
                    val rawData = trimmedLine.removePrefix("#EXT-X-PURE-RADIO-DATA:")
                    val pairs = splitM3uData(rawData, ';')
                    val map = mutableMapOf<String, String>()
                    for (pair in pairs) {
                        val parts = splitM3uData(pair, '=')
                        if (parts.size == 2) {
                            map[parts[0]] = unescapeM3uValue(parts[1])
                        }
                    }
                    if (map.containsKey("uuid")) currentUuid = map["uuid"] ?: ""
                    if (map.containsKey("name")) currentName = map["name"] ?: ""
                    if (map.containsKey("favicon")) currentFavicon = map["favicon"] ?: ""
                    if (map.containsKey("tags")) currentTags = map["tags"] ?: ""
                    if (map.containsKey("country")) currentCountry = map["country"] ?: ""
                    if (map.containsKey("countrycode")) currentCountryCode = map["countrycode"] ?: ""
                    if (map.containsKey("lang")) currentLanguage = map["lang"] ?: ""
                    if (map.containsKey("votes")) currentVotes = map["votes"]?.toIntOrNull() ?: 0
                    if (map.containsKey("codec")) currentCodec = map["codec"] ?: ""
                    if (map.containsKey("bitrate")) currentBitrate = map["bitrate"]?.toIntOrNull() ?: 0
                }
                trimmedLine.startsWith("#EXTINF:") -> {
                    val logoRegex = "tvg-logo=\"([^\"]*)\"".toRegex()
                    val idRegex = "tvg-id=\"([^\"]*)\"".toRegex()
                    val groupRegex = "group-title=\"([^\"]*)\"".toRegex()
                    
                    logoRegex.find(trimmedLine)?.let { currentFavicon = it.groupValues[1] }
                    idRegex.find(trimmedLine)?.let { currentUuid = it.groupValues[1] }
                    groupRegex.find(trimmedLine)?.let { currentTags = it.groupValues[1] }
                    
                    val namePart = trimmedLine.split(",", limit = 2).lastOrNull() ?: ""
                    if (namePart.isNotBlank()) currentName = namePart.trim()
                }
                !trimmedLine.startsWith("#") -> {
                    val url = trimmedLine
                    val name = if (currentName.isNotEmpty()) currentName else url.substringAfterLast("/").substringBefore("?")
                    
                    importedStations.add(Station(
                        stationUuid = if (currentUuid.isNotEmpty()) currentUuid else java.util.UUID.randomUUID().toString(),
                        name = name,
                        url = url,
                        favicon = currentFavicon,
                        tags = currentTags,
                        country = currentCountry,
                        countryCode = if (currentCountryCode.isNotEmpty()) currentCountryCode else null,
                        language = currentLanguage,
                        votes = currentVotes,
                        codec = currentCodec,
                        bitrate = currentBitrate
                    ))
                    
                    currentName = ""; currentUuid = ""; currentFavicon = ""; currentTags = ""
                    currentCountry = ""; currentCountryCode = ""; currentLanguage = ""
                    currentVotes = 0; currentCodec = ""; currentBitrate = 0
                }
            }
        }
        return importedStations
    }

    private fun mergeImportedStations(importedStations: List<Station>) {
        val currentFavorites = _favorites.value.toMutableSet()
        val currentStationList = _favoriteStations.value.toMutableList()
        
        importedStations.forEach { station ->
            if (!currentFavorites.contains(station.stationUuid)) {
                currentFavorites.add(station.stationUuid)
                currentStationList.add(station)
            }
        }
        
        _favorites.value = currentFavorites
        _favoriteStations.value = currentStationList
        saveFavoritesToPrefs(currentFavorites, currentStationList)
        if (_selectedNavItem.value == NavigationItem.Favourites) {
            _stations.value = currentStationList
        }
        refreshFavoriteStations()
    }

    private fun resetProgress() {
        _playbackTime.value = 0L
        _bufferedPosition.value = 0L
        _playbackDuration.value = 0L
        _isLive.value = true
    }

    private fun startPlaybackTimer() {
        viewModelScope.launch {
            while (true) {
                if (dlnaConnectedDevice.value != null) {
                    _playbackTime.value = dlna.elapsedMs
                } else if (_isPlaying.value) {
                    player?.let { p ->
                        _playbackTime.value = p.currentPosition
                        val duration = p.duration
                        val isLive = p.isCurrentMediaItemLive
                        _isLive.value = isLive
                        _playbackDuration.value = if (duration > 0 && !isLive) duration else 0L
                        
                        if (isLive) {
                            // Calculate buffer relative to current position
                            _bufferedPosition.value = (p.bufferedPosition - p.currentPosition).coerceAtLeast(0L)
                        } else {
                            _bufferedPosition.value = p.bufferedPosition
                        }
                    }
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    private fun loadStats() {
        viewModelScope.launch {
            _serverStats.value = repository.getStats()
        }
    }

    suspend fun performUpdate() {
        _isLoading.value = true
        try {
            val stats = repository.getStats()
            val tags = repository.getTagsOrNull(limit = 500)
            val countries = repository.getCountriesOrNull()

            if (stats != null) _serverStats.value = stats
            // Keep the cached lists when a mirror fails instead of wiping the
            // Genres/Countries screens with an empty result.
            if (!tags.isNullOrEmpty()) _tags.value = tags
            if (!countries.isNullOrEmpty()) _countries.value = countries
            refreshHomeTotals()

            if (stats != null && !tags.isNullOrEmpty() && !countries.isNullOrEmpty()) {
                _lastDbUpdate.value = System.currentTimeMillis()
                prefs.edit().putLong("last_db_update", _lastDbUpdate.value).apply()
            } else {
                _error.value = str(R.string.error_database_update)
            }
        } catch (e: Exception) {
            _error.value = str(R.string.error_database_update)
        } finally {
            _isLoading.value = false
        }
    }

    fun updateDatabase() {
        viewModelScope.launch {
            if (_isLoading.value) return@launch
            performUpdate()
        }
    }

    private fun loadFavoritesFromPrefs(): Set<String> {
        return prefs.getStringSet("favorites", emptySet()) ?: emptySet()
    }

    private fun loadRecentSearches(): List<String> {
        val json = prefs.getString("recent_searches_json", null) ?: return emptyList()
        return try {
            com.google.gson.Gson().fromJson(json, object : com.google.gson.reflect.TypeToken<List<String>>() {}.type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveRecentSearches(searches: List<String>) {
        val json = com.google.gson.Gson().toJson(searches)
        prefs.edit().putString("recent_searches_json", json).apply()
    }

    fun addToRecentSearches(query: String) {
        if (query.length < 3) return
        val current = _recentSearches.value.toMutableList()
        
        current.removeAll { it.equals(query, ignoreCase = true) }
        current.add(0, query)
        
        if (current.size > 12) current.removeAt(current.size - 1)
        _recentSearches.value = current
        saveRecentSearches(current)
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        saveRecentSearches(emptyList())
    }

    private fun loadFavoriteStationsFromPrefs(): List<Station> {
        val json = prefs.getString("favorite_stations_json", null) ?: return emptyList()
        return try {
            com.google.gson.Gson().fromJson(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveFavoritesToPrefs(favorites: Set<String>, stations: List<Station>) {
        val json = com.google.gson.Gson().toJson(stations)
        prefs.edit()
            .putStringSet("favorites", favorites)
            .putString("favorite_stations_json", json)
            .apply()
    }

    private fun loadVisibleGenres(): Set<String> {
        val initialized = prefs.getBoolean("home_genres_initialized", false)
        val hasSavedGenres = prefs.contains("visible_genres")
        val genres = prefs.getStringSet("visible_genres", emptySet()) ?: emptySet()
        if (initialized) return genres
        if (hasSavedGenres) {
            // The key exists even when the user emptied the selection deliberately.
            prefs.edit().putBoolean("home_genres_initialized", true).apply()
            return genres
        }
        return if (prefs.getLong("last_db_update", 0) == 0L) {
            // First launch: store the starter set so it survives the first database
            // update instead of silently disappearing on the next app start.
            val defaults = setOf("rock", "pop", "jazz", "electronic", "news", "classical")
            prefs.edit()
                .putStringSet("visible_genres", defaults)
                .putBoolean("home_genres_initialized", true)
                .apply()
            defaults
        } else {
            // Existing install with no saved selection: keep the top-stations Home.
            prefs.edit().putBoolean("home_genres_initialized", true).apply()
            emptySet()
        }
    }

    private fun saveVisibleGenres(genres: Set<String>) {
        prefs.edit()
            .putStringSet("visible_genres", genres)
            .putBoolean("home_genres_initialized", true)
            .apply()
    }

    private fun loadVisibleCountries(): Set<String> {
        return prefs.getStringSet("visible_countries", emptySet()) ?: emptySet()
    }

    private fun saveVisibleCountries(countries: Set<String>) {
        prefs.edit().putStringSet("visible_countries", countries).apply()
    }

    private fun loadHideBroken(): Boolean {
        return prefs.getBoolean("hide_broken", true)
    }

    private fun saveHideBroken(hide: Boolean) {
        prefs.edit().putBoolean("hide_broken", hide).apply()
    }

    private fun loadAppTheme(): AppTheme {
        val name = prefs.getString("app_theme", AppTheme.BlueNeon.name) ?: AppTheme.BlueNeon.name
        return try { AppTheme.valueOf(name) } catch (e: Exception) { AppTheme.BlueNeon }
    }

    fun setAppTheme(theme: AppTheme) {
        _appTheme.value = theme
        prefs.edit().putString("app_theme", theme.name).apply()
    }

    private fun loadAppLanguage(): AppLanguage {
        val code = prefs.getString("app_language", AppLanguage.English.code) ?: AppLanguage.English.code
        return AppLanguage.entries.firstOrNull { it.code == code } ?: AppLanguage.English
    }

    fun setAppLanguage(language: AppLanguage) {
        _appLanguage.value = language
        prefs.edit().putString("app_language", language.code).apply()
        _languageChangeEvent.tryEmit(Unit)
    }

    fun setQuitConfirmationEnabled(enabled: Boolean) {
        _quitConfirmationEnabled.value = enabled
        prefs.edit().putBoolean("quit_confirmation", enabled).apply()
    }

    fun setResumeLastStation(enabled: Boolean) {
        _resumeLastStation.value = enabled
        prefs.edit().putBoolean("resume_last_station", enabled).apply()
    }

    fun setWaveformType(type: WaveformType) {
        _waveformType.value = type
        prefs.edit().putString("waveform_type", type.name).apply()
    }

    fun setDefaultStartupCategory(category: NavigationItem) {
        _defaultStartupCategory.value = category
        prefs.edit().putString("default_startup_category", category.name).apply()
    }

    private fun loadRecentsFromPrefs(): List<Station> {
        val json = prefs.getString("recent_stations_json", null) ?: return emptyList()
        return try {
            com.google.gson.Gson().fromJson(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveRecentsToPrefs(stations: List<Station>) {
        val json = com.google.gson.Gson().toJson(stations)
        prefs.edit().putString("recent_stations_json", json).apply()
    }

    private fun addToRecent(station: Station) {
        val current = _recentStations.value.toMutableList()
        current.removeAll { it.stationUuid == station.stationUuid }
        current.add(0, station)
        if (current.size > 50) {
            current.removeAt(current.size - 1)
        }
        _recentStations.value = current
        saveRecentsToPrefs(current)
    }

    fun toggleHideBroken() {
        val newValue = !_hideBrokenStations.value
        _hideBrokenStations.value = newValue
        saveHideBroken(newValue)
        refreshCurrentContent()
    }

    fun toggleMinTagFilter() {
        val newValue = !_minTagFilter.value
        _minTagFilter.value = newValue
        prefs.edit().putBoolean("min_tag_filter", newValue).apply()
    }

    fun setSettingsSubMenu(menu: String?) {
        _settingsSubMenu.value = menu
    }

    // ---- App update check ----------------------------------------------------------------

    fun checkForAppUpdate() {
        if (_appUpdateState.value is AppUpdateState.Checking) return
        _appUpdateState.value = AppUpdateState.Checking
        viewModelScope.launch {
            _appUpdateState.value = try {
                val latest = com.toxa.pureradio.network.UpdateChecker.fetchLatestRelease()
                if (com.toxa.pureradio.network.UpdateChecker.isNewer(latest.version, currentAppVersion)) {
                    _appUpdateDialog.value = latest
                    AppUpdateState.Available(latest, currentAppVersion)
                } else {
                    AppUpdateState.UpToDate(currentAppVersion)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppUpdateState.Failed
            }
        }
    }

    fun showAppUpdateDialog() {
        (_appUpdateState.value as? AppUpdateState.Available)?.let { _appUpdateDialog.value = it.info }
    }

    /**
     * Closes the update dialog. With [skipVersion] (the "Later" button, back, tap outside)
     * the automatic check won't prompt for this version again; it will prompt again only
     * when an even newer release appears. "Download" passes false so that if the user
     * doesn't finish installing, they are reminded on the next daily check.
     */
    fun dismissAppUpdateDialog(skipVersion: Boolean = true) {
        val info = _appUpdateDialog.value
        if (skipVersion && info != null) {
            prefs.edit().putString("update_skipped_version", info.version).apply()
        }
        _appUpdateDialog.value = null
    }

    fun toggleAutoUpdateCheck() {
        val newValue = !_autoUpdateCheckEnabled.value
        _autoUpdateCheckEnabled.value = newValue
        prefs.edit().putBoolean("auto_update_check", newValue).apply()
    }

    /**
     * Background check on app start: at most once every 24 hours, silent on failure,
     * and only prompts for a version the user hasn't already dismissed with "Later".
     */
    private suspend fun autoCheckForAppUpdate() {
        if (!_autoUpdateCheckEnabled.value) return
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong("last_app_update_check", 0L)
        if (now - lastCheck < 24 * 60 * 60 * 1000L && now >= lastCheck) return
        if (_appUpdateState.value is AppUpdateState.Checking) return

        val latest = try {
            com.toxa.pureradio.network.UpdateChecker.fetchLatestRelease()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return // offline / GitHub unreachable: stay quiet, try again next launch
        }
        prefs.edit().putLong("last_app_update_check", now).apply()

        if (!com.toxa.pureradio.network.UpdateChecker.isNewer(latest.version, currentAppVersion)) {
            if (_appUpdateState.value is AppUpdateState.Idle) {
                _appUpdateState.value = AppUpdateState.UpToDate(currentAppVersion)
            }
            return
        }
        // Settings row shows "Version X is available" even if the dialog is skipped.
        _appUpdateState.value = AppUpdateState.Available(latest, currentAppVersion)

        val skipped = prefs.getString("update_skipped_version", null)
        if (skipped != null && !com.toxa.pureradio.network.UpdateChecker.isNewer(latest.version, skipped)) return

        // Never pop up over the screensaver: wait until it is dismissed.
        _isScreensaverShowing.first { !it }
        if (_appUpdateDialog.value == null) _appUpdateDialog.value = latest
    }


    fun setError(message: String) {
        _error.value = message
    }

    fun clearError() {
        _error.value = null
    }

    fun setGenreSortMode(mode: GenreSortMode) {
        _genreSortMode.value = mode
    }

    fun showGenreDialog(genreName: String) {
        _showGenreDialog.value = genreName
    }

    fun hideGenreDialog() {
        _showGenreDialog.value = null
    }

    fun addToHome(genreName: String) {
        val current = _visibleGenres.value.toMutableSet()
        current.add(genreName)
        _visibleGenres.value = current
        saveVisibleGenres(current)
        _showGenreDialog.value = null
        if (_selectedNavItem.value == NavigationItem.Home) {
            loadTopStations()
        }
    }

    fun removeFromHome(genreName: String) {
        val current = _visibleGenres.value.toMutableSet()
        current.remove(genreName)
        _visibleGenres.value = current
        saveVisibleGenres(current)
        _showGenreDialog.value = null
        if (_selectedNavItem.value == NavigationItem.Home) {
            loadTopStations()
        }
    }

    fun isGenreOnHome(genreName: String): Boolean {
        return _visibleGenres.value.contains(genreName)
    }

    fun toggleGenreVisibility(tagName: String) {
        val current = _visibleGenres.value.toMutableSet()
        if (current.contains(tagName)) {
            current.remove(tagName)
        } else {
            current.add(tagName)
        }
        _visibleGenres.value = current
        saveVisibleGenres(current)
        if (_selectedNavItem.value == NavigationItem.Home) {
            loadTopStations()
        }
    }

    fun toggleCountryVisibility(countryName: String) {
        val current = _visibleCountries.value.toMutableSet()
        if (current.contains(countryName)) {
            current.remove(countryName)
        } else {
            current.add(countryName)
        }
        _visibleCountries.value = current
        saveVisibleCountries(current)
        if (_selectedNavItem.value == NavigationItem.Home) {
            loadTopStations()
        }
    }

    fun setTagSearchQuery(query: String) {
        _tagSearchQuery.value = query
    }

    private fun refreshCurrentContent() {
        when (_selectedNavItem.value) {
            NavigationItem.Home -> {
                // A tile opened from Home shows its own station list: reload that list,
                // not just the tiles (otherwise the open list keeps the old filter).
                // Refetch rather than only re-filter: the FLAC filter adds extra results.
                val tag = _selectedTag.value
                val country = _selectedCountry.value
                when {
                    tag != null -> selectTag(tag)
                    country != null -> selectCountry(country)
                    else -> loadTopStations()
                }
            }
            NavigationItem.Popular -> loadPopularStations()
            NavigationItem.Genres -> {
                _selectedTag.value?.let { selectTag(it) }
            }
            NavigationItem.Countries -> {
                _selectedCountry.value?.let { selectCountry(it) }
            }
            NavigationItem.Search -> {
                if (_selectedSearchTag.value != null) {
                    selectSearchTag(_selectedSearchTag.value)
                } else if (_searchQuery.value.length > 2) {
                    onSearchQueryChange(_searchQuery.value)
                }
            }
            else -> {}
        }
    }

    fun selectNavigationItem(item: NavigationItem, force: Boolean = false) {
        val isNewItem = _selectedNavItem.value != item
        val hasSubState = _selectedTag.value != null || _selectedCountry.value != null ||
            _selectedSearchTag.value != null || _settingsSubMenu.value != null
        if (!isNewItem && !force && item != NavigationItem.Search && !hasSubState) return
        
        cancelStationLoads()
        cancelHomeLoad()
        cancelSearchLoads()
        _selectedNavItem.value = item
        _error.value = null
        _selectedTag.value = null
        _selectedCountry.value = null
        _selectedSearchTag.value = null
        _settingsSubMenu.value = null
        
        if (isNewItem) {
            _allStations.value = emptyList()
            _stations.value = emptyList()
            _genreGroups.value = emptyList()
        }

        when (item) {
            NavigationItem.Home -> loadTopStations()
            NavigationItem.Popular -> loadPopularStations()
            NavigationItem.Recent -> {
                _allStations.value = _recentStations.value
                _stations.value = _recentStations.value
                refreshRecentStations()
            }
            NavigationItem.Genres -> loadTags()
            NavigationItem.Countries -> loadCountries()
            NavigationItem.Favourites -> loadFavorites()
            NavigationItem.Search -> {
                _genreGroups.value = emptyList()
                _tagSearchGroups.value = emptyList()
                if (_searchQuery.value.length > 2) {
                    if (_searchMode.value == SearchMode.Tag) {
                        searchStationsByTag(_searchQuery.value)
                    } else {
                        searchStations(_searchQuery.value)
                    }
                } else {
                    _allStations.value = emptyList()
                    _stations.value = emptyList()
                }
                _searchFocusTrigger.value++
                _voiceSearchTrigger.value++
            }
            else -> {
                _allStations.value = emptyList()
                _stations.value = emptyList()
                _genreGroups.value = emptyList()
            }
        }
    }

    private fun updateStations(newStations: List<Station>) {
        _allStations.value = newStations
        applyFilters()
    }

    private fun loadBitrateFilters(): Set<BitrateFilter> = readBitrateFilters(prefs)

    private fun saveBitrateFilters(filters: Set<BitrateFilter>) {
        prefs.edit().putStringSet("bitrate_filters", filters.map { it.name }.toSet()).apply()
    }

    fun toggleBitrateFilter(filter: BitrateFilter) {
        val current = _selectedBitrates.value.toMutableSet()
        if (current.contains(filter)) {
            current.remove(filter)
        } else {
            current.add(filter)
        }
        setBitrateFilters(current)
    }

    fun clearBitrateFilters() {
        if (_selectedBitrates.value.isNotEmpty()) setBitrateFilters(emptySet())
    }

    private fun setBitrateFilters(filters: Set<BitrateFilter>) {
        _selectedBitrates.value = filters
        saveBitrateFilters(filters)

        // Instant feedback from what is already loaded, then one reload once the user
        // stops tapping (each tap used to start its own network request).
        if (_selectedNavItem.value in filterableNavItems) applyFiltersLocally()
        filterRefreshJob?.cancel()
        filterRefreshJob = viewModelScope.launch {
            delay(filterRefreshDelayMs)
            refreshCurrentContent()
        }
    }

    /** Screens whose station lists the bitrate filter applies to (Favourites/Recent show everything). */
    private val filterableNavItems = setOf(
        NavigationItem.Home, NavigationItem.Popular, NavigationItem.Genres,
        NavigationItem.Countries, NavigationItem.Search
    )

    private fun applyFilters() {
        applyFiltersLocally()

        if (!_isLoading.value && _stations.value.size < 100 && _hasMoreStations.value) {
            loadMoreStations(5)
        }
    }

    /** Re-filters the loaded stations and tile counts without loading anything. */
    private fun applyFiltersLocally() {
        val bitrates = _selectedBitrates.value
        val selectedSearchTag = _selectedSearchTag.value
        val baseStations = if (_selectedNavItem.value == NavigationItem.Search && selectedSearchTag != null) {
            _allStations.value.filter { station ->
                station.tags.split(",").any { it.trim().equals(selectedSearchTag, ignoreCase = true) }
            }
        } else {
            _allStations.value
        }
        _stations.value = baseStations.filter { matchesBitrateFilter(it, bitrates) }

        _genreGroups.value = _genreGroups.value.map { group ->
            if (!group.isLoaded) group
            else group.copy(filteredCount = group.stations.count { matchesBitrateFilter(it, bitrates) })
        }

        _tagSearchGroups.value = _tagSearchGroups.value.map { group ->
            group.copy(filteredCount = group.stations.count { matchesBitrateFilter(it, bitrates) })
        }
    }

    /**
     * Fetches one station page with the same FLAC merge used by every screen.
     * Radio Browser's regular queries can miss stations whose lossless nature is
     * only visible through the "flac" tag, so the Lossless chip needs both lists.
     */
    private suspend fun searchStationsWithFlac(
        query: String? = null,
        tag: String? = null,
        country: String? = null,
        offset: Int = 0,
        hideBroken: Boolean
    ): List<Station> {
        val main = repository.searchStations(
            query = query,
            tag = tag,
            country = country,
            limit = 100,
            offset = offset,
            hideBroken = hideBroken
        )
        if (!_selectedBitrates.value.contains(BitrateFilter.FLAC)) return main
        val flac = repository.searchStations(
            query = query ?: tag,
            tag = "flac",
            country = country,
            limit = 100,
            offset = offset,
            hideBroken = hideBroken
        )
        return (main + flac).distinctBy { it.stationUuid }
    }

    private fun loadPopularStations() {
        startStationsLoad {
            _isLoading.value = true
            _stationOffset.value = 0
            _hasMoreStations.value = true
            try {
                val stations = searchStationsWithFlac(hideBroken = _hideBrokenStations.value)
                _hasMoreStations.value = stations.size >= 100
                updateStations(stations)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = str(R.string.error_load_popular)
            } finally {
                // A cancelled load must not clear the newer load's spinner or touch its list.
                if (isActive) {
                    _isLoading.value = false
                    applyFilters()
                }
            }
        }
    }

    fun loadMoreStations(remainingRetries: Int = 0) {
        // A duplicate scroll event must not overwrite the active job with a no-op.
        if (!_hasMoreStations.value || _isLoading.value) return
        requests.loadPage(viewModelScope) {
            _isLoading.value = true
            try {
                var retries = remainingRetries
                do {
                    val newOffset = _stationOffset.value + 100
                    val newStations = fetchStationPage(newOffset)
                    ensureActive()
                    _hasMoreStations.value = newStations.size >= 100
                    _stationOffset.value = newOffset
                    _allStations.value = (_allStations.value + newStations).distinctBy { it.stationUuid }
                    applyFiltersLocally()
                } while (retries-- > 0 && _stations.value.size < 100 && _hasMoreStations.value)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _error.value = str(R.string.error_load_more)
            } finally {
                if (isActive) _isLoading.value = false
            }
        }
    }

    private suspend fun fetchStationPage(newOffset: Int): List<Station> {
        val hideBroken = _hideBrokenStations.value
        return when (_selectedNavItem.value) {
            NavigationItem.Popular -> searchStationsWithFlac(offset = newOffset, hideBroken = hideBroken)
            NavigationItem.Home, NavigationItem.Genres -> {
                val tag = _selectedTag.value
                val country = _selectedCountry.value
                when {
                    tag != null -> searchStationsWithFlac(tag = tag.name, offset = newOffset, hideBroken = hideBroken)
                    country != null -> searchStationsWithFlac(country = country.name, offset = newOffset, hideBroken = hideBroken)
                    else -> searchStationsWithFlac(offset = newOffset, hideBroken = hideBroken)
                }
            }
            NavigationItem.Countries -> {
                val country = _selectedCountry.value ?: return emptyList()
                searchStationsWithFlac(country = country.name, offset = newOffset, hideBroken = hideBroken)
            }
            NavigationItem.Search -> {
                val query = _searchQuery.value
                if (query.length <= 2 || _searchMode.value != SearchMode.Name) return emptyList()
                searchStationsWithFlac(query = query, offset = newOffset, hideBroken = hideBroken)
            }
            else -> emptyList()
        }
    }

    // ---- Home genre/country tiles -------------------------------------------------------

    /** Filters the Home tiles were last built with; null until tiles are built. */
    private var homeTilesFilterKey: String? = null

    private fun homeFilterKey(hideBroken: Boolean, bitrates: Set<BitrateFilter>): String =
        "$hideBroken|${bitrates.map { it.name }.sorted().joinToString(",")}"

    /**
     * Filters can change while a tile's station list is open. When the user goes back
     * to the Home tiles, rebuild them so the counts match the current filters
     * (cheap when the in-memory cache already has them).
     */
    private fun refreshHomeTilesIfStale() {
        if (_selectedNavItem.value != NavigationItem.Home) return
        if (_genreGroups.value.isEmpty()) return
        val key = homeFilterKey(_hideBrokenStations.value, _selectedBitrates.value)
        if (homeTilesFilterKey != null && homeTilesFilterKey != key) loadTopStations()
    }

    private fun homeCacheKey(name: String, isCountry: Boolean, hideBroken: Boolean, bitrates: Set<BitrateFilter>): String =
        "${if (isCountry) "c" else "g"}|${name.lowercase()}|$hideBroken|${bitrates.map { it.name }.sorted().joinToString(",")}"

    // Stored as "filtered|total|key" strings (no reflection, so it is safe under R8/minify).
    private fun loadSavedHomeCounts(): MutableMap<String, SavedCounts> {
        val map = java.util.concurrent.ConcurrentHashMap<String, SavedCounts>()
        try {
            prefs.getStringSet("home_group_counts", emptySet())?.forEach { entry ->
                val parts = entry.split("|", limit = 3)
                if (parts.size == 3) {
                    val filtered = parts[0].toIntOrNull()
                    val total = parts[1].toIntOrNull()
                    if (filtered != null && total != null) map[parts[2]] = SavedCounts(filtered, total)
                }
            }
        } catch (_: Exception) {}
        return map
    }

    private fun persistHomeCounts() {
        try {
            val set = savedHomeCounts.entries.map { (key, c) -> "${c.filtered}|${c.total}|$key" }.toSet()
            prefs.edit().putStringSet("home_group_counts", set).apply()
        } catch (_: Exception) {}
    }

    private fun knownTotal(name: String, isCountry: Boolean): Int? =
        if (isCountry) _countries.value.find { it.name.equals(name, ignoreCase = true) }?.stationcount
        else _tags.value.find { it.name.equals(name, ignoreCase = true) }?.stationcount

    /** Re-applies station totals to Home tiles once the tag/country lists arrive. */
    private fun refreshHomeTotals() {
        if (_genreGroups.value.isEmpty()) return
        _genreGroups.update { groups ->
            groups.map { g -> knownTotal(g.genreName, g.isCountry)?.let { g.copy(totalStations = it) } ?: g }
        }
    }

    private suspend fun fetchHomeGroup(
        name: String,
        isCountry: Boolean,
        hideBroken: Boolean,
        bitrates: Set<BitrateFilter>
    ): GenreGroup {
        // Single request per page (tag or country only). The Home tile shows only counts,
        // so the extra name-search done by searchStations() would double the download.
        suspend fun page(offset: Int) =
            if (isCountry) repository.searchStationsSimple(country = name, limit = 100, offset = offset, hideBroken = hideBroken)
            else repository.searchStationsSimple(tag = name, limit = 100, offset = offset, hideBroken = hideBroken)

        var offset = 0
        var allStations = page(offset)
        var filteredCount = allStations.count { matchesBitrateFilter(it, bitrates) }
        var retries = 0
        while (retries < 5 && allStations.size >= 100 && filteredCount < 100) {
            offset += 100
            val moreStations = page(offset)
            if (moreStations.isEmpty()) break
            allStations = (allStations + moreStations).distinctBy { it.stationUuid }
            filteredCount = allStations.count { matchesBitrateFilter(it, bitrates) }
            retries++
        }
        val total = knownTotal(name, isCountry) ?: allStations.size
        return GenreGroup(name, allStations, total, filteredCount, isCountry = isCountry, isLoaded = true)
    }

    private fun loadTopStations() {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            val selectedGenres = _visibleGenres.value
            val selectedCountries = _visibleCountries.value
            val hideBroken = _hideBrokenStations.value

            if (selectedGenres.isEmpty() && selectedCountries.isEmpty()) {
                // This list replaces _allStations, so stop a "load more" for the old list.
                requests.page?.cancel()
                _isLoading.value = true
                if (_genreGroups.value.isNotEmpty()) {
                    applyFilters()
                }
                try {
                    _genreGroups.value = emptyList()
                    _stationOffset.value = 0
                    val topStations = repository.getTopStations(hideBroken = hideBroken)
                    _hasMoreStations.value = topStations.size >= 100
                    if (_selectedBitrates.value.contains(BitrateFilter.FLAC)) {
                        val flacStations = repository.searchStations(tag = "flac", limit = 100, hideBroken = hideBroken)
                        updateStations((topStations + flacStations).distinctBy { it.stationUuid })
                    } else {
                        updateStations(topStations)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _error.value = str(R.string.error_load_stations)
                } finally {
                    // A cancelled load (newer Home load or tab switch) must not clear the
                    // next screen's spinner or re-filter its list.
                    if (isActive) {
                        _isLoading.value = false
                        if (_genreGroups.value.isEmpty()) {
                            applyFilters()
                        }
                    }
                }
                return@launch
            }

            val bitrates = _selectedBitrates.value
            homeTilesFilterKey = homeFilterKey(hideBroken, bitrates)
            val now = System.currentTimeMillis()
            val entries = selectedGenres.map { it to false } + selectedCountries.map { it to true }

            // 1. Show every tile immediately: fresh in-memory cache first, then the last
            //    counts saved on disk, otherwise a "loading" placeholder.
            val toFetch = mutableListOf<Pair<String, Boolean>>()
            _genreGroups.value = entries.map { (name, isCountry) ->
                val key = homeCacheKey(name, isCountry, hideBroken, bitrates)
                val cached = homeGroupCache[key]
                if (cached != null && now - cached.time < homeGroupCacheTtlMs) {
                    cached.group
                } else {
                    toFetch += name to isCountry
                    val saved = savedHomeCounts[key]
                    GenreGroup(
                        genreName = name,
                        stations = emptyList(),
                        totalStations = knownTotal(name, isCountry) ?: saved?.total ?: 0,
                        filteredCount = saved?.filtered ?: -1,
                        isCountry = isCountry,
                        isLoaded = false
                    )
                }
            }
            _isLoading.value = false
            if (toFetch.isEmpty()) return@launch

            // 2. Fetch the rest in parallel and update each tile as soon as it arrives,
            //    instead of waiting for the slowest genre before showing anything.
            toFetch.map { (name, isCountry) ->
                launch(Dispatchers.IO) {
                    val key = homeCacheKey(name, isCountry, hideBroken, bitrates)
                    val loaded = try {
                        fetchHomeGroup(name, isCountry, hideBroken, bitrates)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    val saved = savedHomeCounts[key]
                    val result = when {
                        // All mirrors failed / nothing came back: keep last known counts rather than "0".
                        (loaded == null || loaded.stations.isEmpty()) && saved != null ->
                            GenreGroup(name, emptyList(), knownTotal(name, isCountry) ?: saved.total, saved.filtered, isCountry, isLoaded = true)
                        loaded == null ->
                            GenreGroup(name, emptyList(), knownTotal(name, isCountry) ?: 0, 0, isCountry, isLoaded = true)
                        else -> {
                            // Tags/countries may have finished loading after this tile's
                            // page was fetched. Prefer the known total now instead of the
                            // number of stations this fetch happened to return (often 100).
                            val resolved = loaded.copy(
                                totalStations = knownTotal(name, isCountry) ?: loaded.totalStations
                            )
                            homeGroupCache[key] = CachedGroup(resolved, System.currentTimeMillis())
                            savedHomeCounts[key] = SavedCounts(resolved.filteredCount, resolved.totalStations)
                            resolved
                        }
                    }
                    _genreGroups.update { groups ->
                        groups.map { if (it.genreName == name && it.isCountry == isCountry) result else it }
                    }
                }
            }.joinAll()

            // The tag/country list can arrive while the tiles are still loading. Refresh
            // once more at the end so every tile gets its real total, then persist it.
            refreshHomeTotals()
            _genreGroups.value.forEach { group ->
                val key = homeCacheKey(group.genreName, group.isCountry, hideBroken, bitrates)
                savedHomeCounts[key] = SavedCounts(group.filteredCount, group.totalStations)
                homeGroupCache[key]?.let { homeGroupCache[key] = it.copy(group = group) }
            }
            persistHomeCounts()
        }
    }

    private fun loadTags() {
        viewModelScope.launch {
            if (_tags.value.isEmpty()) {
                _isLoading.value = true
                try {
                    _tags.value = repository.getTags()
                    refreshHomeTotals()
                } catch (e: Exception) {
                    _error.value = str(R.string.error_load_genres)
                } finally {
                    _isLoading.value = false
                }
            }
        }
    }

    private fun loadCountries() {
        viewModelScope.launch {
            if (_countries.value.isEmpty()) {
                _isLoading.value = true
                try {
                    _countries.value = repository.getCountries()
                    refreshHomeTotals()
                } catch (e: Exception) {
                    _error.value = str(R.string.error_load_countries)
                } finally {
                    _isLoading.value = false
                }
            }
        }
    }

    private fun refreshFavoriteStations() {
        val uuids = _favorites.value.joinToString(",")
        if (uuids.isEmpty()) return
        viewModelScope.launch {
            try {
                val updatedStations = repository.getStationsByUuid(uuids)
                val merged = _favoriteStations.value.toMutableList()
                updatedStations.forEach { updated ->
                    val idx = merged.indexOfFirst { it.stationUuid == updated.stationUuid }
                    if (idx != -1) {
                        merged[idx] = updated
                    } else if (_favorites.value.contains(updated.stationUuid)) {
                        // Only add stations that are still favourites; the user may have
                        // removed one while this refresh was in flight.
                        merged.add(updated)
                    }
                }
                val enriched = enrichStationsWithVotes(merged)
                // Re-merge after the enrichment suspension points: favourites added or
                // removed while it was running must be reflected in the final list.
                val enrichedByUuid = enriched.associateBy { it.stationUuid }
                val latest = _favoriteStations.value
                val finalList = buildList {
                    val seen = mutableSetOf<String>()
                    latest.forEach { station ->
                        if (_favorites.value.contains(station.stationUuid) &&
                            seen.add(station.stationUuid)
                        ) {
                            add(enrichedByUuid[station.stationUuid] ?: station)
                        }
                    }
                    enriched.forEach { station ->
                        if (_favorites.value.contains(station.stationUuid) &&
                            seen.add(station.stationUuid)
                        ) {
                            add(station)
                        }
                    }
                }
                _favoriteStations.value = finalList
                saveFavoritesToPrefs(_favorites.value, finalList)
                if (_selectedNavItem.value == NavigationItem.Favourites) {
                    _allStations.value = finalList
                    _stations.value = finalList
                }
                _currentStation.value?.let { current ->
                    finalList.find { it.stationUuid == current.stationUuid }?.let {
                        if (it.countryCode != current.countryCode) {
                            _currentStation.value = it
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    /** UUIDs of imported favourites whose enrichment was already attempted this session. */
    private val enrichmentAttempted = mutableSetOf<String>()

    /**
     * Imported playlist stations carry no vote counts. Try to resolve them in the
     * Radio Browser database by stream URL first (exact match), then by exact name,
     * and fill in the missing metadata.
     */
    private suspend fun CoroutineScope.enrichStationsWithVotes(stations: List<Station>): List<Station> {
        val toEnrich = stations.filter { it.votes == 0 && it.stationUuid !in enrichmentAttempted }
        if (toEnrich.isEmpty()) return stations
        val resolved = mutableMapOf<String, Station>()
        toEnrich.chunked(10).forEach { chunk ->
            val results = chunk.map { station ->
                async(Dispatchers.IO) { station to resolveStationMetadata(station) }
            }.awaitAll()
            results.forEach { (station, result) ->
                if (result.first) enrichmentAttempted.add(station.stationUuid)
                result.second?.let { match -> resolved[station.stationUuid] = match }
            }
        }
        return stations.map { resolved[it.stationUuid] ?: it }
    }

    /**
     * Returns (attemptFinished, enrichedStation). attemptFinished is false only when
     * the network failed, so the station can be retried on the next refresh.
     */
    private suspend fun resolveStationMetadata(station: Station): Pair<Boolean, Station?> {
        return try {
            val byUrl = repository.getStationsByUrl(station.url)
            val byName = if (byUrl.isEmpty()) repository.getStationsByName(station.name) else emptyList()
            val match = byUrl.firstOrNull() ?: byName.maxByOrNull { it.votes }
            if (match != null) {
                true to station.copy(
                    votes = if (match.votes > 0) match.votes else station.votes,
                    bitrate = if (station.bitrate <= 0) match.bitrate else station.bitrate,
                    codec = if (station.codec.isNullOrEmpty()) match.codec else station.codec,
                    favicon = if (station.favicon.isBlank()) match.favicon else station.favicon,
                    tags = if (station.tags.isBlank()) match.tags else station.tags,
                    country = if (station.country.isBlank()) match.country else station.country,
                    countryCode = station.countryCode ?: match.countryCode,
                    language = if (station.language.isBlank()) match.language else station.language,
                    urlResolved = station.urlResolved ?: match.urlResolved
                )
            } else {
                true to null
            }
        } catch (_: Exception) {
            false to null
        }
    }

    private fun refreshRecentStations() {
        val uuids = _recentStations.value.map { it.stationUuid }.joinToString(",")
        if (uuids.isEmpty()) return
        viewModelScope.launch {
            try {
                val updatedStations = repository.getStationsByUuid(uuids)
                // Merge into the latest list: stations that Radio Browser doesn't know
                // (imported playlists, custom URLs) and entries added while the request
                // was running must not be dropped.
                val updatedByUuid = updatedStations.associateBy { it.stationUuid }
                val current = _recentStations.value
                val updatedList = current.map { station ->
                    updatedByUuid[station.stationUuid] ?: station
                }
                if (updatedList != current) {
                    _recentStations.value = updatedList
                    saveRecentsToPrefs(updatedList)
                    if (_selectedNavItem.value == NavigationItem.Recent) {
                        _allStations.value = updatedList
                        applyFilters()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun loadFavorites() {
        _stations.value = _favoriteStations.value
        _allStations.value = _favoriteStations.value 
        refreshFavoriteStations()
    }

    fun toggleFavorite(station: Station) {
        val currentFavorites = _favorites.value.toMutableSet()
        val currentStationList = _favoriteStations.value.toMutableList()

        if (currentFavorites.contains(station.stationUuid)) {
            currentFavorites.remove(station.stationUuid)
            currentStationList.removeAll { it.stationUuid == station.stationUuid }
        } else {
            currentFavorites.add(station.stationUuid)
            if (!currentStationList.any { it.stationUuid == station.stationUuid }) {
                currentStationList.add(station)
            }
        }
        _favorites.value = currentFavorites
        _favoriteStations.value = currentStationList
        saveFavoritesToPrefs(currentFavorites, currentStationList)
        
        if (_selectedNavItem.value == NavigationItem.Favourites) {
            _allStations.value = currentStationList
            _stations.value = currentStationList
        }
    }

    fun exportFavoritesToM3u(uri: Uri) {
        viewModelScope.launch {
            try {
                val context = getApplication() as Context
                val content = generateM3uContent()
                
                withContext(Dispatchers.IO) {
                    val outputStream = context.contentResolver.openOutputStream(uri)
                        ?: error("Could not open the selected file")
                    outputStream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                }
                _error.value = str(R.string.status_favorites_exported)
            } catch (e: Exception) {
                _error.value = str(R.string.error_export_failed, e.message ?: "unknown")
            }
        }
    }

    fun importDataFromUri(uri: Uri) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val context = getApplication() as Context
                val text = readUriText(context, uri)
                android.util.Log.d(
                    "PureRadioBackup",
                    "Read ${text.length} characters from selected backup"
                )
                processImportText(text)
            } catch (e: Exception) {
                _error.value = str(R.string.error_import_failed, e.message ?: "unknown")
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * Reads a document URI using the normal stream first and the file-descriptor
     * path as a fallback. Some cloud providers only materialise the file (or
     * return non-empty data) through one of the two APIs.
     */
    private suspend fun readUriText(context: Context, uri: Uri): String =
        withContext(Dispatchers.IO) {
            val fromStream = runCatching {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    inputStream.bufferedReader().readText()
                }
            }.getOrNull()
            if (!fromStream.isNullOrEmpty()) return@withContext fromStream

            val fromDescriptor = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                    java.io.FileInputStream(descriptor.fileDescriptor)
                        .bufferedReader()
                        .use { it.readText() }
                }
            }.getOrNull()
            fromDescriptor ?: fromStream ?: error("Could not open the selected file")
        }

    fun selectTag(tag: Tag?) {
        val isNewTag = _selectedTag.value != tag
        _selectedTag.value = tag
        if (tag == null) {
            cancelStationLoads()
            refreshHomeTilesIfStale()
            return
        }
        if (isNewTag) {
            _allStations.value = emptyList()
            _stations.value = emptyList()
        }
        _stationOffset.value = 0
        _hasMoreStations.value = true
        startStationsLoad {
            _isLoading.value = true
            try {
                val stations = searchStationsWithFlac(tag = tag.name, hideBroken = _hideBrokenStations.value)
                _hasMoreStations.value = stations.size >= 100
                updateStations(stations)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = str(R.string.error_load_genre_stations)
            } finally {
                if (isActive) {
                    _isLoading.value = false
                    applyFilters()
                }
            }
        }
    }

    fun selectCountry(country: Country?) {
        val isNewCountry = _selectedCountry.value != country
        _selectedCountry.value = country
        if (country == null) {
            cancelStationLoads()
            refreshHomeTilesIfStale()
            return
        }
        if (isNewCountry) {
            _allStations.value = emptyList()
            _stations.value = emptyList()
        }
        _stationOffset.value = 0
        _hasMoreStations.value = true
        startStationsLoad {
            _isLoading.value = true
            try {
                val stations = searchStationsWithFlac(country = country.name, hideBroken = _hideBrokenStations.value)
                _hasMoreStations.value = stations.size >= 100
                updateStations(stations)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = str(R.string.error_load_country_stations)
            } finally {
                if (isActive) {
                    _isLoading.value = false
                    applyFilters()
                }
            }
        }
    }

    fun toggleSearchMode() {
        _searchMode.value = when (_searchMode.value) {
            SearchMode.Name -> SearchMode.Tag
            SearchMode.Tag -> SearchMode.Name
        }
        onSearchQueryChange(_searchQuery.value)
    }

    fun onSearchQueryChange(query: String) {
        cancelSearchLoads()
        _searchQuery.value = query
        _selectedSearchTag.value = null
        _allStations.value = emptyList()
        _stations.value = emptyList()
        _tagSearchGroups.value = emptyList()
        if (query.length > 2) {
            requests.debounce = viewModelScope.launch {
                delay(400)
                when (_searchMode.value) {
                    SearchMode.Name -> searchStations(query)
                    SearchMode.Tag -> searchStationsByTag(query)
                }
            }
        } else if (query.isEmpty()) {
            _searchFocusTrigger.value++
        }
    }

    fun selectSearchTag(tagName: String?) {
        cancelSearchLoads()
        _selectedSearchTag.value = tagName
        if (tagName == null) {
            applyFilters()
        } else {
            val hideBroken = _hideBrokenStations.value
            val bitrates = _selectedBitrates.value
            val matchesTag: (Station) -> Boolean = { station ->
                station.tags.split(",").any { it.trim().equals(tagName, ignoreCase = true) }
            }
            _stations.value = _allStations.value
                .filter { matchesTag(it) && matchesBitrateFilter(it, bitrates) }

            requests.search = viewModelScope.launch {
                _isLoading.value = true
                try {
                    val remoteStations = repository.searchStations(tag = tagName, limit = 100, hideBroken = hideBroken)
                    ensureActive()
                    _hasMoreStations.value = false
                    val combined = (_allStations.value + remoteStations).distinctBy { it.stationUuid }
                    _allStations.value = combined
                    _stations.value = combined.filter {
                        matchesTag(it) && matchesBitrateFilter(it, bitrates)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                } finally {
                    if (isActive) _isLoading.value = false
                }
            }
        }
    }

    fun clearSearch() = onSearchQueryChange("")

    private fun searchStationsByTag(tagQuery: String) {
        requests.search?.cancel()
        _isLoading.value = true
        _error.value = null
        _selectedSearchTag.value = null
        _stationOffset.value = 0
        _hasMoreStations.value = false

        requests.search = viewModelScope.launch {
            try {
                val hideBroken = _hideBrokenStations.value
                var offset = 0
                var allResults = repository.searchStations(tag = tagQuery, limit = 100, offset = offset, hideBroken = hideBroken)
                var retries = 0
                while (retries < 5 && allResults.size >= 100) {
                    offset += 100
                    val more = repository.searchStations(tag = tagQuery, limit = 100, offset = offset, hideBroken = hideBroken)
                    if (more.isEmpty()) break
                    allResults = (allResults + more).distinctBy { it.stationUuid }
                    retries++
                }
                
                ensureActive()
                val tagMap = mutableMapOf<String, MutableList<Station>>()
                allResults.forEach { station ->
                    station.tags.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { tag ->
                        tagMap.getOrPut(tag) { mutableListOf() }.add(station)
                    }
                }
                
                _tagSearchGroups.value = tagMap.entries
                    .filter { it.key.contains(tagQuery, ignoreCase = true) }
                    .sortedByDescending { it.value.size }
                    .map { (tag, stations) ->
                        GenreGroup(tag, stations, stations.size, stations.size)
                    }
                
                _hasMoreStations.value = false
                updateStations(allResults)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _error.value = str(R.string.error_tag_search)
            } finally {
                if (isActive) _isLoading.value = false
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun playStation(station: Station, playlist: List<Station>? = null, autoPlay: Boolean = true) {
        dlna.cancelTransfer()
        consecutiveErrors = 0
        var finalStation = station
        
        // Contextual parent detection for playlist resolution
        val parentId = when (selectedNavItem.value) {
            NavigationItem.Popular -> "popular"
            NavigationItem.Favourites -> "favourites"
            NavigationItem.Genres -> selectedTag.value?.let { "genre_${MediaUtils.encodeBrowseName(it.name)}" }
            NavigationItem.Countries -> selectedCountry.value?.let { "country_${MediaUtils.encodeBrowseName(it.name)}" }
            else -> null
        }

        if (finalStation.countryCode.isNullOrEmpty()) {
            _allStations.value.find { it.stationUuid == station.stationUuid && !it.countryCode.isNullOrEmpty() }?.let {
                finalStation = it
            }
        }
        
        if (_selectedNavItem.value == NavigationItem.Search && _searchQuery.value.length > 2) {
            addToRecentSearches(_searchQuery.value)
        }

        addToRecent(finalStation)
        prefs.edit().putString("last_station_uuid", finalStation.stationUuid).apply()
        prefs.edit().putString("last_station_json", com.google.gson.Gson().toJson(finalStation)).apply()
        _currentStation.value = finalStation
        _error.value = null
        _mediaMetadata.value = null
        _audioFormat.value = null
        lastPlaylist = playlist?.takeIf { it.isNotEmpty() } ?: emptyList()

        if (dlnaConnectedDevice.value != null) {
            playOnDlna(finalStation, autoPlay)
            return
        }

        // The media session's bitmap loader supplies the app-icon fallback for the
        // current item; do not embed a full-size icon in every playlist item.
        val appIconBytes = MediaUtils.getAppIconArtworkBytes(getApplication())
        fun getResolvedArtworkUri(s: Station): android.net.Uri? {
            return MediaUtils.getStationArtworkUrl(s.favicon, null)?.let { android.net.Uri.parse(it) }
        }

        val artworkUri = getResolvedArtworkUri(finalStation)
        player?.let {
            it.stop()
            if (playlist != null && playlist.isNotEmpty()) {
                val mediaItems = playlist.map { s -> 
                    val artUri = getResolvedArtworkUri(s)
                    val sJson = com.google.gson.Gson().toJson(s)
                    val sExtras = android.os.Bundle().apply {
                        putString("station_full_json", sJson)
                        if (artUri != null) {
                            putString("android.media.metadata.DISPLAY_ICON_URI", artUri.toString())
                            putString("android.media.metadata.ALBUM_ART_URI", artUri.toString())
                        }
                    }

                    val sId = if (parentId != null) "$parentId|station:${s.stationUuid}" else s.stationUuid

                    val metaBuilder = androidx.media3.common.MediaMetadata.Builder()
                        .setArtist(s.tags)
                        .setExtras(sExtras)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                    if (artUri != null) {
                        metaBuilder.setArtworkUri(artUri)
                    }

                    val builder = MediaItem.Builder()
                        .setUri(s.streamUrl)
                        .setMediaId(sId)
                        .setMediaMetadata(metaBuilder.build())
                    
                    val isHls = s.streamUrl.lowercase().let { url ->
                        url.endsWith(".m3u8") || url.endsWith(".m3u")
                    } || (s.codec?.contains("hls", ignoreCase = true) == true)
                    if (isHls) {
                        builder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                    }
                    builder.build()
                }.toMutableList()
                val startIndex = playlist.indexOfFirst { it.stationUuid == finalStation.stationUuid }.coerceAtLeast(0)
                if (appIconBytes != null &&
                    mediaItems[startIndex].mediaMetadata.artworkUri == null &&
                    mediaItems[startIndex].mediaMetadata.artworkData == null
                ) {
                    mediaItems[startIndex] = mediaItems[startIndex].buildUpon()
                        .setMediaMetadata(
                            mediaItems[startIndex].mediaMetadata.buildUpon()
                                .setArtworkData(appIconBytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_OTHER)
                                .build()
                        )
                        .build()
                }
                it.setMediaItems(mediaItems, startIndex, 0L)
            } else {
                val sJson = com.google.gson.Gson().toJson(finalStation)
                val sExtras = android.os.Bundle().apply {
                    putString("station_full_json", sJson)
                    if (artworkUri != null) {
                        putString("android.media.metadata.DISPLAY_ICON_URI", artworkUri.toString())
                        putString("android.media.metadata.ALBUM_ART_URI", artworkUri.toString())
                    }
                }

                val metaBuilder = androidx.media3.common.MediaMetadata.Builder()
                    .setArtist(finalStation.tags)
                    .setExtras(sExtras)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                if (artworkUri != null) {
                    metaBuilder.setArtworkUri(artworkUri)
                } else if (appIconBytes != null) {
                    metaBuilder.setArtworkData(appIconBytes, androidx.media3.common.MediaMetadata.PICTURE_TYPE_OTHER)
                }

                val sId = if (parentId != null) "$parentId|station:${finalStation.stationUuid}" else finalStation.stationUuid
                
                val mediaItemBuilder = MediaItem.Builder()
                    .setUri(finalStation.streamUrl)
                    .setMediaId(sId)
                    .setMediaMetadata(metaBuilder.build())
                
                val isHls = finalStation.streamUrl.lowercase().let { url ->
                    url.endsWith(".m3u8") || url.endsWith(".m3u")
                } || (finalStation.codec?.contains("hls", ignoreCase = true) == true)
                if (isHls) {
                    mediaItemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                }
                
                it.setMediaItem(mediaItemBuilder.build())
            }

            if (!autoPlay) it.pause()
            it.prepare()
            if (autoPlay) {
                it.play()
                _isPlaying.value = true
            } else {
                _isPlaying.value = false
            }
        }
    }

    private fun retryCurrentStation() {
        val station = _currentStation.value ?: return
        player?.let { player ->
            player.stop()
            player.clearMediaItems()
            val builder = MediaItem.Builder()
                .setUri(station.streamUrl)
                .setMediaId(station.stationUuid)
            if (station.streamUrl.lowercase().let { it.endsWith(".m3u8") || it.endsWith(".m3u") }
                || (station.codec?.contains("hls", ignoreCase = true) == true)
            ) {
                builder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
            }
            player.setMediaItem(builder.build())
            player.prepare()
            player.play()
        }
    }

    fun playNext(isAuto: Boolean = false) = skipStation(+1)

    fun playPrevious() = skipStation(-1)

    /**
     * Moves to the next/previous station, wrapping around at the ends.
     * When the player holds only one station (it was resumed at startup, or started from the
     * notification / car UI), seeking did nothing but restart it. In that case step through the
     * list on screen, then favourites, then recents — whichever contains the current station.
     */
    private fun skipStation(step: Int) {
        val current = _currentStation.value ?: return
        if (dlnaConnectingDevice.value != null) dlna.cancelTransfer()
        if (dlnaConnectedDevice.value != null || dlna.restoringLocal) {
            val list = lastPlaylist.takeIf { l ->
                l.size > 1 && l.any { it.stationUuid == current.stationUuid }
            } ?: listOf(_stations.value, _favoriteStations.value, _recentStations.value)
                .firstOrNull { l -> l.size > 1 && l.any { it.stationUuid == current.stationUuid } }
                ?: return
            val index = list.indexOfFirst { it.stationUuid == current.stationUuid }
            if (index < 0) return
            val target = list[Math.floorMod(index + step, list.size)]
            playStation(target, list)
            return
        }
        val p = player ?: return
        if (p.mediaItemCount > 1) {
            if (step > 0) {
                if (p.hasNextMediaItem()) p.seekToNextMediaItem() else p.seekToDefaultPosition(0)
            } else {
                if (p.hasPreviousMediaItem()) p.seekToPreviousMediaItem() else p.seekToDefaultPosition(p.mediaItemCount - 1)
            }
            return
        }
        val list = listOf(_stations.value, _favoriteStations.value, _recentStations.value)
            .firstOrNull { l -> l.size > 1 && l.any { it.stationUuid == current.stationUuid } }
            ?: return
        val index = list.indexOfFirst { it.stationUuid == current.stationUuid }
        val target = list[Math.floorMod(index + step, list.size)]
        // Load the whole list so further taps use the normal playlist path above.
        playStation(target, list)
    }

    fun togglePlayPause() {
        if (dlna.restoringLocal) {
            _currentStation.value?.let { playStation(it, lastPlaylist) }
            return
        }
        dlna.cancelTransfer()
        if (dlnaConnectedDevice.value != null) {
            val station = _currentStation.value
            val targetPlaying = !_isPlaying.value
            if (targetPlaying && station == null) {
                _error.value = str(R.string.dlna_no_station)
                return
            }
            _isPlaying.value = targetPlaying
            dlna.setPlaying(targetPlaying, station) { error ->
                _isPlaying.value = !targetPlaying
                _error.value = str(R.string.dlna_play_failed, error.message ?: "unknown")
            }
            return
        }
        player?.let {
            if (it.isPlaying) it.pause() else it.play()
            _isPlaying.value = it.isPlaying
        }
    }

    fun stopPlayback() {
        dlna.disconnect()
        _dlnaError.value = null
        player?.pause()
        player?.stop()
        player?.clearMediaItems()
        resetProgress()
        _isPlaying.value = false
        _currentStation.value = null
        _mediaMetadata.value = null
        _audioFormat.value = null
        lastPlaylist = emptyList()
    }

    private fun searchStations(query: String) {
        if (query.isEmpty()) return
        requests.search?.cancel()
        _isLoading.value = true
        _error.value = null
        _stationOffset.value = 0
        _hasMoreStations.value = false

        requests.search = viewModelScope.launch {
            try {
                val results = searchStationsWithFlac(query = query, hideBroken = _hideBrokenStations.value)
                ensureActive()
                val rankedResults = VoiceQuery.rank(results, query)
                _hasMoreStations.value = rankedResults.size >= 100
                updateStations(rankedResults)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _error.value = str(R.string.error_search_failed)
            } finally {
                if (isActive) _isLoading.value = false
            }
        }
    }

    override fun onCleared() {
        stopDlnaDiscovery()
        dlna.disconnect()
        controllerFuture?.cancel(true)
        controllerFuture = null
        super.onCleared()
        player?.release()
        player = null
    }
}
