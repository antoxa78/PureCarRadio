package com.toxa.pureradio

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import com.google.common.collect.ImmutableList
import com.toxa.pureradio.data.repository.RadioRepository
import com.toxa.pureradio.data.model.Station
import com.toxa.pureradio.ui.MediaUtils
import com.toxa.pureradio.ui.viewmodel.BitrateFilter
import com.toxa.pureradio.ui.viewmodel.bitrateFilterKey
import com.toxa.pureradio.ui.viewmodel.matchesBitrateFilter
import com.toxa.pureradio.ui.viewmodel.readBitrateFilters
import androidx.media3.extractor.metadata.icy.IcyInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

enum class PlayerAction { Next, Previous }

class PlaybackService : MediaLibraryService() {

    companion object {
        const val CMD_PLAY_STATION = "play_station"
        const val CMD_ICY_TITLE = "com.toxa.pureradio.ICY_TITLE"
        const val EXTRA_ICY_TITLE = "icy_title"
        const val EXTRA_STATION_UUID = "station_uuid"
    }

    /**
     * Loads station artwork, falling back to the local app icon when a favicon URL
     * is dead or returns non-image data. Without this the media notification and
     * legacy media controllers logged "Could not decode image data" and showed
     * no artwork at all.
     */
    @UnstableApi
    private class FallbackBitmapLoader(
        private val delegate: BitmapLoader,
        private val fallback: Bitmap?
    ) : BitmapLoader {
        override fun supportsMimeType(mimeType: String): Boolean = delegate.supportsMimeType(mimeType)

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            delegate.decodeBitmap(data).withFallback()

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
            delegate.loadBitmap(uri).withFallback()

        override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
            val future = delegate.loadBitmapFromMetadata(metadata)
            return when {
                future != null -> future.withFallback()
                fallback != null -> Futures.immediateFuture(fallback)
                else -> null
            }
        }

        private fun ListenableFuture<Bitmap>.withFallback(): ListenableFuture<Bitmap> {
            val icon = fallback ?: return this
            val result = SettableFuture.create<Bitmap>()
            addListener({
                try {
                    result.set(get())
                } catch (_: Exception) {
                    result.set(icon)
                }
            }, MoreExecutors.directExecutor())
            return result
        }
    }

    private var mediaLibrarySession: MediaLibrarySession? = null
    private val repository = RadioRepository()
    private val stationCache = ConcurrentHashMap<String, Station>()
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    /**
     * Car displays cache the children of subscribed library folders, so pushing a
     * library update is required for changes made on the phone to appear without
     * reconnecting. The service follows favourites/recents persisted by the UI.
     */
    private val prefsChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "favorite_stations_json" -> {
                mediaLibrarySession?.notifyChildrenChanged("favourites", Integer.MAX_VALUE, null)
            }
            "recent_stations_json" -> {
                mediaLibrarySession?.notifyChildrenChanged("recent", Integer.MAX_VALUE, null)
            }
        }
    }

    private class BrowseCache {
        private val cache = ConcurrentHashMap<String, Pair<Long, List<MediaItem>>>()
        private val CACHE_TIMEOUT_MS = 60_000L // 1 minute

        fun get(parentId: String): List<MediaItem>? {
            val entry = cache[parentId] ?: return null
            if (System.currentTimeMillis() - entry.first > CACHE_TIMEOUT_MS) {
                cache.remove(parentId)
                return null
            }
            return entry.second
        }

        fun put(parentId: String, items: List<MediaItem>) {
            cache[parentId] = System.currentTimeMillis() to items
        }

        /** Finds an already-browsed item by its exact media ID, including its parent context. */
        fun find(mediaId: String): MediaItem? {
            val now = System.currentTimeMillis()
            for ((parentId, entry) in cache) {
                if (now - entry.first > CACHE_TIMEOUT_MS) {
                    cache.remove(parentId)
                    continue
                }
                entry.second.firstOrNull { it.mediaId == mediaId }?.let { return it }
            }
            return null
        }
    }

    private val browseCache = BrowseCache()

    // When a bitrate filter is active, load a larger pool in one request so the
    // filtered car list still has enough stations to fill a screen.
    private val filteredBrowseLimit = 300

    private fun currentBitrateFilters(): Set<BitrateFilter> =
        readBitrateFilters(getSharedPreferences("pure_radio_prefs", MODE_PRIVATE))

    /** Cache key that changes with the phone's bitrate and hide-broken selection. */
    private fun browseCacheKey(parentId: String, filters: Set<BitrateFilter>): String {
        val hideBroken = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
            .getBoolean("hide_broken", true)
        return "$parentId|bitrates:${bitrateFilterKey(filters)}|hideBroken:$hideBroken"
    }

    private fun isFilterableParent(parentId: String): Boolean =
        parentId == "popular" ||
            parentId == "home_screen" ||
            parentId.startsWith("genre_") ||
            parentId.startsWith("country_") ||
            parentId.startsWith("search_")

    private fun filterStations(
        stations: List<Station>,
        filters: Set<BitrateFilter>
    ): List<Station> = if (filters.isEmpty()) stations else stations.filter {
        matchesBitrateFilter(it, filters)
    }

    private data class SearchPage(val filtered: List<Station>, val rawCount: Int)

    /** Search one database page, applying the phone's bitrate selection. */
    private suspend fun fetchSearchPage(
        query: String,
        limit: Int,
        offset: Int,
        hideBroken: Boolean,
        filters: Set<BitrateFilter>
    ): SearchPage = coroutineScope {
        val main = async {
            repository.searchStations(query = query, limit = limit, offset = offset, hideBroken = hideBroken)
        }
        val flac = if (filters.contains(BitrateFilter.FLAC)) async {
            repository.searchStations(
                query = query,
                tag = "flac",
                limit = limit,
                offset = offset,
                hideBroken = hideBroken
            )
        } else null
        val stations = (main.await() + (flac?.await() ?: emptyList()))
            .distinctBy { it.stationUuid }
        SearchPage(filterStations(stations, filters), stations.size)
    }

    /** Search the station database, applying the phone's bitrate selection. */
    private suspend fun fetchSearchResults(
        query: String,
        limit: Int,
        offset: Int,
        hideBroken: Boolean,
        filters: Set<BitrateFilter>
    ): List<Station> = fetchSearchPage(query, limit, offset, hideBroken, filters).filtered

    private data class VoiceSearchResult(
        val query: String,
        val stations: List<Station>
    )

    /**
     * Resolves a spoken/Assistant query to a ranked station list. Assistant may
     * include command words ("play ...") or the app name; both the cleaned and
     * the raw query are searched so a station actually called "Play Radio" is
     * still found.
     */
    private suspend fun resolveVoiceSearch(
        rawQuery: String,
        limit: Int,
        hideBroken: Boolean,
        filters: Set<BitrateFilter>
    ): VoiceSearchResult {
        val cleanQuery = VoiceQuery.clean(rawQuery)
        val queries = LinkedHashSet<String>().apply {
            add(cleanQuery)
            val trimmedRaw = rawQuery.trim()
            if (trimmedRaw.isNotEmpty()) add(trimmedRaw)
        }
        val candidateLimit = (limit * 3).coerceAtLeast(30)
        val candidates = coroutineScope {
            queries.map { query ->
                async {
                    fetchSearchResults(
                        query = query,
                        limit = candidateLimit,
                        offset = 0,
                        hideBroken = hideBroken,
                        filters = filters
                    )
                }
            }.awaitAll()
        }.flatten().distinctBy { it.stationUuid }

        val ranked = VoiceQuery.rank(candidates, rawQuery, cleanQuery)
        return VoiceSearchResult(cleanQuery, ranked.take(limit))
    }

    private var retryCount = 0
    private var lastErrorMediaId: String? = null
    private var retryJob: Job? = null

    private fun cancelRetryJob() {
        retryJob?.cancel()
        retryJob = null
    }
    private var currentAudioFormat: Format? = null

    @UnstableApi
    private class InterceptingPlayer(player: Player, private val service: PlaybackService) : ForwardingPlayer(player) {
        override fun isCommandAvailable(command: Int): Boolean {
            if (command == Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) return false
            if (command == Player.COMMAND_SEEK_TO_NEXT || 
                command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) return true
            return super.isCommandAvailable(command)
        }
        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .remove(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }

        override fun stop() {
            service.cancelRetryJob()
            super.stop()
        }

        override fun pause() {
            // A pending error retry must not resume playback after the user paused.
            service.cancelRetryJob()
            super.pause()
        }

        override fun getMediaMetadata(): MediaMetadata {
            val metadata = super.getMediaMetadata()
            var builder = metadata.buildUpon()

            if (metadata.title.isNullOrEmpty() && metadata.displayTitle.isNullOrEmpty()) {
                val stationJson = super.getCurrentMediaItem()?.mediaMetadata?.extras
                    ?.getString("station_full_json")
                if (stationJson != null) {
                    try {
                        val station = com.google.gson.Gson().fromJson(stationJson, Station::class.java)
                        if (!station.name.isNullOrEmpty()) {
                            builder = builder.setTitle(station.name)
                        }
                    } catch (_: Exception) {}
                }
            }

            val format = service.currentAudioFormat
            
            val techInfo = format?.let { f ->
                buildString {
                    if (f.bitrate > 0) append("${f.bitrate / 1000}k")
                    val codec = f.sampleMimeType?.removePrefix("audio/")?.uppercase()
                        ?.replace("MPEG", "MP3")?.replace("MP4A-LATM", "AAC")
                    if (codec != null) {
                        if (isNotEmpty()) append(" ")
                        append(codec)
                    }
                }
            } ?: ""

            if (techInfo.isEmpty()) return builder.build()

            val currentArtist = metadata.artist
            val displayArtist = if (currentArtist.isNullOrEmpty()) {
                techInfo
            } else {
                "$currentArtist \u2022 $techInfo"
            }

            return builder
                .setArtist(displayArtist)
                .setSubtitle(displayArtist)
                .build()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsChangeListener)
        
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(30000)
            .setDefaultRequestProperties(mapOf("Icy-MetaData" to "1"))
        
        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        
        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(dataSourceFactory)

        val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
        val audioPassthrough = prefs.getBoolean("audio_passthrough", false)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs */ 30_000,
                /* maxBufferMs */ 60_000,
                /* bufferForPlaybackMs */ 5_000,
                /* bufferForPlaybackAfterRebufferMs */ 10_000
            )
            .build()

        val playerBuilder = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(loadControl)

        if (audioPassthrough) {
            val renderersFactory = DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableAudioFloatOutput(true)
            playerBuilder.setRenderersFactory(renderersFactory)
        }

        val player = InterceptingPlayer(playerBuilder.build(), this)
        player.repeatMode = Player.REPEAT_MODE_ALL
        
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                retryJob?.cancel()
                retryJob = null
                if (mediaItem?.mediaId != lastErrorMediaId) {
                    retryCount = 0
                    lastErrorMediaId = null
                }
                currentAudioFormat = null

                val metadata = mediaItem?.mediaMetadata ?: return
                val stationJson = metadata.extras?.getString("station_full_json") ?: return
                val uuid = mediaItem.mediaId.let {
                    if (it.contains("|station:")) it.split("|")[1].removePrefix("station:") else it
                }
                
                val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                prefs.edit()
                    .putString("last_station_json", stationJson)
                    .putString("last_station_uuid", uuid)
                    .apply()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    retryCount = 0
                    lastErrorMediaId = null
                }
            }

            override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                // Primary metadata updates (including ICY) are handled by Media3 session automatically.
                // This listener is here for potential future enhancements.
            }

            override fun onMetadata(metadata: androidx.media3.common.Metadata) {
                // ICY metadata may be masked by static MediaItem metadata in the merged
                // mediaMetadata, so broadcast the raw ICY title directly to controllers.
                for (i in 0 until metadata.length()) {
                    val entry = metadata[i]
                    if (entry is IcyInfo && !entry.title.isNullOrEmpty()) {
                        val currentItem = player.currentMediaItem
                        val uuid = currentItem?.mediaId?.let {
                            if (it.contains("|station:")) it.split("|")[1].removePrefix("station:") else it
                        }
                        val args = Bundle().apply {
                            putString(EXTRA_ICY_TITLE, entry.title.toString())
                            putString(EXTRA_STATION_UUID, uuid)
                        }
                        try {
                            mediaLibrarySession?.broadcastCustomCommand(
                                SessionCommand(CMD_ICY_TITLE, Bundle.EMPTY),
                                args
                            )
                        } catch (_: Exception) {}
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                currentAudioFormat = group.getTrackFormat(i)
                                break
                            }
                        }
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val currentMediaItem = player.currentMediaItem ?: return
                val mediaId = currentMediaItem.mediaId
                
                if (mediaId != lastErrorMediaId) {
                    lastErrorMediaId = mediaId
                    retryCount = 0
                }

                val isNetworkError = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                                     error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                                     error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                
                val maxRetries = if (isNetworkError) Int.MAX_VALUE else 3
                
                if (retryCount < maxRetries) {
                    // Exponential backoff: 2s, 4s, 8s, 16s... cap at 30s
                    val backoffMs = (Math.pow(2.0, retryCount.toDouble() + 1) * 1000).toLong().coerceAtMost(30000)
                    retryCount++
                    
                    retryJob?.cancel()
                    retryJob = serviceScope.launch {
                        delay(backoffMs)
                        if (player.currentMediaItem?.mediaId != mediaId) return@launch
                        if (!player.playWhenReady) return@launch
                        player.prepare()
                        player.play()
                    }
                } else if (player.hasNextMediaItem()) {
                    // Exhausted retries for a specific stream error, move to next
                    retryCount = 0
                    lastErrorMediaId = null
                    retryJob?.cancel()
                    retryJob = serviceScope.launch {
                        delay(2000)
                        if (player.currentMediaItem?.mediaId != mediaId) return@launch
                        if (!player.playWhenReady) return@launch
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
                }
            }
        })

        val bitmapLoader = FallbackBitmapLoader(
            DataSourceBitmapLoader(this),
            MediaUtils.getAppIconBitmap(this)
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, object : MediaLibrarySession.Callback {

            override fun onPostConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ) {
                val pkg = controller.packageName
                val isAutomotive = pkg == "com.android.car.media" || pkg == "com.android.car.carlauncher"
                    || controller.connectionHints.getBoolean("android.media.extra.IS_CAR_UI", false)
                if (isAutomotive && player.mediaItemCount == 0) {
                    serviceScope.launch {
                        delay(500)
                        val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                        val autoResume = prefs.getBoolean("resume_last_station", false)

                        // Try to load favorites first to provide a playlist
                        val favoritesJson = prefs.getString("favorite_stations_json", null)
                        val lastUuid = prefs.getString("last_station_uuid", null)

                        if (favoritesJson != null) {
                            try {
                                val stations = com.google.gson.Gson().fromJson<List<Station>>(
                                    favoritesJson,
                                    object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type
                                )
                                if (stations.isNotEmpty()) {
                                    val startIndex = stations.indexOfFirst { it.stationUuid == lastUuid }
                                    // With resume enabled, don't start a different station just
                                    // because favourites exist; fall through to the last-station
                                    // fallback below when it isn't in the favourites list.
                                    if (!autoResume || startIndex >= 0) {
                                        val mediaItems = stations.map { createPlayableItem(it, forPlayback = true) }
                                        player.setMediaItems(mediaItems, startIndex.coerceAtLeast(0), 0L)
                                        player.prepare()
                                        if (autoResume) player.play()
                                        return@launch
                                    }
                                }
                            } catch (_: Exception) {}
                        }

                        // Fallback to single last station if favorites not available
                        val lastJson = prefs.getString("last_station_json", null)
                        if (lastJson != null) {
                            try {
                                val station = com.google.gson.Gson().fromJson(lastJson, Station::class.java)
                                val mediaItem = createPlayableItem(station, forPlayback = true)
                                player.setMediaItem(mediaItem)
                                player.prepare()
                                if (autoResume) player.play()
                            } catch (_: Exception) {}
                        }
                    }
                }
            }

            override fun onPlaybackResumption(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                if (!prefs.getBoolean("resume_last_station", false)) {
                    return Futures.immediateFailedFuture(IllegalStateException("Resume last station is disabled"))
                }
                val lastJson = prefs.getString("last_station_json", null)
                    ?: return Futures.immediateFailedFuture(IllegalStateException("No last station to resume"))
                return try {
                    val station = com.google.gson.Gson().fromJson(lastJson, Station::class.java)
                    // Provide the favourites as the playlist so the car's next/previous
                    // controls keep working after resumption. If the resumed station
                    // isn't a favourite, keep it at the front.
                    val favorites = try {
                        prefs.getString("favorite_stations_json", null)?.let { json ->
                            com.google.gson.Gson().fromJson<List<Station>>(
                                json,
                                object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type
                            )
                        } ?: emptyList()
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val favoriteIndex = favorites.indexOfFirst { it.stationUuid == station.stationUuid }
                    val playlist = if (favoriteIndex >= 0) favorites else listOf(station) + favorites
                    val startIndex = if (favoriteIndex >= 0) favoriteIndex else 0
                    val mediaItems = playlist.map { createPlayableItem(it, forPlayback = true) }
                    Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(
                            ImmutableList.copyOf(mediaItems),
                            /* startIndex= */ startIndex,
                            /* startPositionMs= */ 0L
                        )
                    )
                } catch (e: Exception) {
                    Futures.immediateFailedFuture(e)
                }
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == CMD_PLAY_STATION) {
                    val extras = args
                    val station = Station(
                        stationUuid = extras.getString("station_uuid", ""),
                        name = extras.getString("station_name", ""),
                        url = extras.getString("station_url", ""),
                        favicon = extras.getString("station_favicon", ""),
                        tags = extras.getString("station_tags", ""),
                        codec = extras.getString("station_codec", ""),
                        country = extras.getString("station_country", ""),
                        countryCode = extras.getString("station_country_code", null),
                        language = extras.getString("station_language", ""),
                        votes = extras.getInt("station_votes", 0),
                        bitrate = extras.getInt("station_bitrate", 0)
                    )
                    val isHls = extras.getBoolean("is_hls", false)
                    val mediaItem = createPlayableItem(station, isHls, forPlayback = true)
                    player.stop()
                    player.clearMediaItems()
                    player.setMediaItem(mediaItem)
                    player.prepare()
                    player.play()
                    val lastStationJson = com.google.gson.Gson().toJson(station)
                    getSharedPreferences("pure_radio_prefs", MODE_PRIVATE).edit()
                        .putString("last_station_json", lastStationJson)
                        .putString("last_station_uuid", station.stationUuid)
                        .apply()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val rootItem = MediaItem.Builder()
                    .setMediaId("root")
                    .setMediaMetadata(MediaMetadata.Builder()
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .setTitle(getString(R.string.app_name))
                        .build())
                    .build()
                
                val rootParams = LibraryParams.Builder()
                    .setExtras(Bundle().apply {
                        putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                        putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                    })
                    .build()

                return Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                return when (parentId) {
                    "root" -> {
                        val items = listOf(
                            createBrowsableItem("home_screen", getString(R.string.nav_home), Uri.parse(MediaUtils.getCategoryImageUrl("home_screen"))),
                            createBrowsableItem("popular", getString(R.string.nav_popular), Uri.parse(MediaUtils.getCategoryImageUrl("popular"))),
                            createBrowsableItem("favourites", getString(R.string.nav_favourites), Uri.parse(MediaUtils.getCategoryImageUrl("favourites"))),
                            createBrowsableItem("recent", getString(R.string.nav_recent), Uri.parse(MediaUtils.getCategoryImageUrl("recent"))),
                            createBrowsableItem("genres", getString(R.string.nav_genres), Uri.parse(MediaUtils.getCategoryImageUrl("genres"))),
                            createBrowsableItem("countries", getString(R.string.nav_countries), Uri.parse(MediaUtils.getCategoryImageUrl("countries")))
                        )
                        Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                    }
                    "home_screen" -> {
                        var visibleGenres = prefs.getStringSet("visible_genres", emptySet()) ?: emptySet()
                        if (!prefs.getBoolean("home_genres_initialized", false)) {
                            if (prefs.contains("visible_genres")) {
                                // The key exists even when the user emptied the selection.
                                prefs.edit().putBoolean("home_genres_initialized", true).apply()
                            } else if (prefs.getLong("last_db_update", 0) == 0L) {
                                // First launch: persist the starter genres so they don't
                                // disappear after the first database update.
                                visibleGenres = setOf("rock", "pop", "jazz", "electronic", "news", "classical")
                                prefs.edit()
                                    .putStringSet("visible_genres", visibleGenres)
                                    .putBoolean("home_genres_initialized", true)
                                    .apply()
                            } else {
                                // Existing install with a deliberately emptied Home selection.
                                prefs.edit().putBoolean("home_genres_initialized", true).apply()
                            }
                        }
                        val visibleCountries = prefs.getStringSet("visible_countries", emptySet()) ?: emptySet()
                        if (visibleGenres.isEmpty() && visibleCountries.isEmpty()) {
                            // Phone Home shows the top stations when nothing is pinned to it.
                            // Mirror that here instead of returning an empty folder.
                            serviceScope.future {
                                try {
                                    val filters = currentBitrateFilters()
                                    val cacheKey = browseCacheKey("home_screen", filters)
                                    val cached = browseCache.get(cacheKey)
                                    val items = cached ?: withTimeoutOrNull(10_000L) {
                                        val hideBroken = prefs.getBoolean("hide_broken", true)
                                        coroutineScope {
                                            val main = async {
                                                repository.getTopStations(
                                                    limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                                    hideBroken = hideBroken
                                                )
                                            }
                                            val flac = if (filters.contains(BitrateFilter.FLAC)) async {
                                                repository.searchStations(tag = "flac", limit = 100, hideBroken = hideBroken)
                                            } else null
                                            val stations = (main.await() + (flac?.await() ?: emptyList()))
                                                .distinctBy { it.stationUuid }
                                            val newItems = filterStations(stations, filters)
                                                .map { createPlayableItem(it, parentId = "home_screen") }
                                            browseCache.put(cacheKey, newItems)
                                            newItems
                                        }
                                    } ?: emptyList()

                                    val pagedItems = if (page >= 0 && pageSize >= 1) {
                                        val start = (page * pageSize).coerceAtMost(items.size)
                                        val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                        items.subList(start, end)
                                    } else items
                                    LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                                } catch (e: Exception) {
                                    LibraryResult.ofItemList(ImmutableList.of(), params)
                                }
                            }
                        } else {
                            val items = mutableListOf<MediaItem>()
                            visibleGenres.forEach { genre ->
                                val encodedGenre = MediaUtils.encodeBrowseName(genre)
                                items.add(createBrowsableItem("genre_$encodedGenre", formatBrowseTitle(genre), Uri.parse(MediaUtils.getGenreImageUrl(genre))))
                            }
                            visibleCountries.forEach { countryName ->
                                val encodedCountry = MediaUtils.encodeBrowseName(countryName)
                                items.add(createBrowsableItem("country_$encodedCountry", formatBrowseTitle(countryName), Uri.parse(MediaUtils.getCategoryImageUrl("countries"))))
                            }
                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params))
                        }
                    }
                    "popular" -> serviceScope.future {
                        try {
                            val filters = currentBitrateFilters()
                            val cacheKey = browseCacheKey("popular", filters)
                            val cached = browseCache.get(cacheKey)
                            val items = cached ?: withTimeoutOrNull(10_000L) {
                                val hideBroken = prefs.getBoolean("hide_broken", true)
                                coroutineScope {
                                    val main = async {
                                        repository.getTopStations(
                                            limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                            hideBroken = hideBroken
                                        )
                                    }
                                    val flac = if (filters.contains(BitrateFilter.FLAC)) async {
                                        repository.searchStations(tag = "flac", limit = 100, hideBroken = hideBroken)
                                    } else null
                                    val stations = (main.await() + (flac?.await() ?: emptyList()))
                                        .distinctBy { it.stationUuid }
                                    val newItems = filterStations(stations, filters)
                                        .map { createPlayableItem(it, parentId = "popular") }
                                    browseCache.put(cacheKey, newItems)
                                    newItems
                                }
                            } ?: emptyList()

                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    }
                    "genres" -> serviceScope.future {
                        try {
                            val minTagFilter = prefs.getBoolean("min_tag_filter", true)
                            val cacheKey = "genres|min:$minTagFilter"
                            val cached = browseCache.get(cacheKey)
                            val items = cached ?: withTimeoutOrNull(10_000L) {
                                val tags = repository.getTags(limit = 500)
                                    .filter { !minTagFilter || it.stationcount >= 101 }
                                val newItems = tags.map { tag ->
                                    val encodedTag = MediaUtils.encodeBrowseName(tag.name)
                                    createBrowsableItem("genre_${encodedTag}", formatBrowseTitle(tag.name), Uri.parse(MediaUtils.getGenreImageUrl(tag.name)))
                                }
                                browseCache.put(cacheKey, newItems)
                                newItems
                            } ?: emptyList()
                            
                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    }
                    "countries" -> serviceScope.future {
                        try {
                            val cached = browseCache.get("countries")
                            val items = cached ?: withTimeoutOrNull(10_000L) {
                                val countries = repository.getCountries()
                                val newItems = countries.map { country ->
                                    val encodedCountry = MediaUtils.encodeBrowseName(country.name)
                                    val flagUrl = MediaUtils.getCountryFlagUrl(country.iso_3166_1)
                                    createBrowsableItem("country_${encodedCountry}", formatBrowseTitle(country.name), flagUrl?.let { Uri.parse(it) })
                                }
                                browseCache.put("countries", newItems)
                                newItems
                            } ?: emptyList()
                            
                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    }
                    "favourites" -> serviceScope.future {
                        try {
                            val json = prefs.getString("favorite_stations_json", null)
                            val items = if (json != null) {
                                val stations = try {
                                    com.google.gson.Gson().fromJson<List<Station>>(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
                                } catch (e: Exception) { emptyList() }
                                stations.map { createPlayableItem(it, parentId = "favourites") }
                            } else emptyList()
                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    }
                    "recent" -> serviceScope.future {
                        try {
                            val json = prefs.getString("recent_stations_json", null)
                            val items = if (json != null) {
                                val stations = try {
                                    com.google.gson.Gson().fromJson<List<Station>>(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
                                } catch (e: Exception) { emptyList() }
                                stations.map { createPlayableItem(it, parentId = "recent") }
                            } else emptyList()
                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    }
                    else -> if (parentId.startsWith("genre_")) serviceScope.future {
                        try {
                            val genre = MediaUtils.decodeBrowseName(parentId.removePrefix("genre_"))
                            val filters = currentBitrateFilters()
                            val cacheKey = browseCacheKey(parentId, filters)
                            val cached = browseCache.get(cacheKey)
                            val items = cached ?: withTimeoutOrNull(10_000L) {
                                val hideBroken = prefs.getBoolean("hide_broken", true)
                                coroutineScope {
                                    val main = async {
                                        repository.searchStations(
                                            tag = genre,
                                            limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                            hideBroken = hideBroken
                                        )
                                    }
                                    val flac = if (filters.contains(BitrateFilter.FLAC)) async {
                                        repository.searchStations(
                                            query = genre,
                                            tag = "flac",
                                            limit = 100,
                                            hideBroken = hideBroken
                                        )
                                    } else null
                                    val stations = (main.await() + (flac?.await() ?: emptyList()))
                                        .distinctBy { it.stationUuid }
                                    val newItems = filterStations(stations, filters)
                                        .map { createPlayableItem(it, parentId = parentId) }
                                    browseCache.put(cacheKey, newItems)
                                    newItems
                                }
                            } ?: emptyList()

                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    } else if (parentId.startsWith("country_")) serviceScope.future {
                        try {
                            val country = MediaUtils.decodeBrowseName(parentId.removePrefix("country_"))
                            val filters = currentBitrateFilters()
                            val cacheKey = browseCacheKey(parentId, filters)
                            val cached = browseCache.get(cacheKey)
                            val items = cached ?: withTimeoutOrNull(10_000L) {
                                val hideBroken = prefs.getBoolean("hide_broken", true)
                                coroutineScope {
                                    val main = async {
                                        repository.searchStations(
                                            country = country,
                                            limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                            hideBroken = hideBroken
                                        )
                                    }
                                    val flac = if (filters.contains(BitrateFilter.FLAC)) async {
                                        repository.searchStations(
                                            country = country,
                                            tag = "flac",
                                            limit = 100,
                                            hideBroken = hideBroken
                                        )
                                    } else null
                                    val stations = (main.await() + (flac?.await() ?: emptyList()))
                                        .distinctBy { it.stationUuid }
                                    val newItems = filterStations(stations, filters)
                                        .map { createPlayableItem(it, parentId = parentId) }
                                    browseCache.put(cacheKey, newItems)
                                    newItems
                                }
                            } ?: emptyList()

                            val pagedItems = if (page >= 0 && pageSize >= 1) {
                                val start = (page * pageSize).coerceAtMost(items.size)
                                val end = ((page + 1) * pageSize).coerceAtMost(items.size)
                                items.subList(start, end)
                            } else items
                            LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params)
                        } catch (e: Exception) {
                            LibraryResult.ofItemList(ImmutableList.of(), params)
                        }
                    } else {
                        // Every browsable parent is handled above. Any other ID is a
                        // station (which has no children) or stale, so answer locally
                        // instead of querying Radio Browser: a slow mirror here makes
                        // the car display show a "Source error".
                        Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
                    }
                }
            }

            override fun onSubscribe(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                // The default implementation calls onGetItem(parentId). Resolve browsable
                // folders locally so subscribing to a car display folder can never wait
                // for (or fail on) a Radio Browser mirror.
                val item = findItemInPlayer(parentId)
                    ?: browseCache.find(parentId)
                    ?: createLocalBrowseItem(parentId)
                return if (item?.mediaMetadata?.isBrowsable == true) {
                    Futures.immediateFuture(LibraryResult.ofVoid())
                } else {
                    super.onSubscribe(session, browser, parentId, params)
                }
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val hasStationSuffix = mediaId.contains("|station:")
                val realId = if (hasStationSuffix) mediaId.substringAfter("|station:") else mediaId
                val parentId = if (hasStationSuffix) mediaId.substringBefore("|station:") else null

                // Resolve locally first to avoid network calls while the car displays items.
                findItemInPlayer(mediaId)?.let { item ->
                    return Futures.immediateFuture(LibraryResult.ofItem(item, null))
                }
                browseCache.find(mediaId)?.let { item ->
                    return Futures.immediateFuture(LibraryResult.ofItem(item, null))
                }
                // Browsable folders (root, categories, genres, countries, search) are
                // built entirely from local data. Never look them up as station UUIDs.
                createLocalBrowseItem(mediaId)?.let { item ->
                    return Futures.immediateFuture(LibraryResult.ofItem(item, null))
                }
                val cachedStation = stationCache[realId]
                if (cachedStation != null) {
                    return Futures.immediateFuture(
                        LibraryResult.ofItem(createPlayableItem(cachedStation, parentId = parentId), null)
                    )
                }
                findStationInPrefs(realId)?.let { station ->
                    cacheStation(station)
                    return Futures.immediateFuture(
                        LibraryResult.ofItem(createPlayableItem(station, parentId = parentId), null)
                    )
                }

                return serviceScope.future {
                    try {
                        val station = if (realId.isNotBlank()) {
                            withTimeoutOrNull(10_000L) { repository.getStation(realId) }
                        } else null
                        if (station != null) {
                            cacheStation(station)
                            // Preserve the requested context ID so tapping the item on the
                            // car display still resolves its sibling playlist.
                            LibraryResult.ofItem(createPlayableItem(station, parentId = parentId), null)
                        } else {
                            // Returning an error here surfaces as "Source error" on some car
                            // head units. Resolve to a harmless local placeholder instead.
                            LibraryResult.ofItem(createUnavailableItem(mediaId), null)
                        }
                    } catch (e: Exception) {
                        LibraryResult.ofItem(createUnavailableItem(mediaId), null)
                    }
                }
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                serviceScope.launch {
                    try {
                        val hideBroken = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE).getBoolean("hide_broken", true)
                        val filters = currentBitrateFilters()
                        val stations = withTimeoutOrNull(10_000L) {
                            fetchSearchResults(
                                query = query,
                                limit = if (filters.isEmpty()) 50 else 200,
                                offset = 0,
                                hideBroken = hideBroken,
                                filters = filters
                            )
                        } ?: emptyList()
                        session.notifySearchResultChanged(browser, query, stations.size, params)
                    } catch (_: Exception) {}
                }
                return Futures.immediateFuture(LibraryResult.ofVoid())
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                val safePage = page.coerceAtLeast(0)
                val safePageSize = pageSize.coerceIn(1, 200)
                return serviceScope.future {
                    try {
                        val hideBroken = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE).getBoolean("hide_broken", true)
                        val filters = currentBitrateFilters()
                        val stations = withTimeoutOrNull(10_000L) {
                            if (filters.isEmpty()) {
                                repository.searchStations(
                                    query = query,
                                    limit = safePageSize,
                                    offset = safePage * safePageSize,
                                    hideBroken = hideBroken
                                )
                            } else {
                                // Page over the filtered result set, not over raw database
                                // pages, so a filter that hides most stations can't make a
                                // page look empty before the real results are exhausted.
                                val needed = ((safePage.toLong() + 1L) * safePageSize)
                                    .coerceAtMost(2000L)
                                    .toInt()
                                val collected = mutableListOf<Station>()
                                val seen = mutableSetOf<String>()
                                var rawOffset = 0
                                var rawFetched = 0
                                while (collected.size < needed && rawFetched < 2000) {
                                    val result = fetchSearchPage(
                                        query = query,
                                        limit = 300,
                                        offset = rawOffset,
                                        hideBroken = hideBroken,
                                        filters = filters
                                    )
                                    if (result.rawCount == 0) break
                                    result.filtered.forEach { station ->
                                        if (seen.add(station.stationUuid)) collected.add(station)
                                    }
                                    rawFetched += result.rawCount
                                    rawOffset += 300
                                }
                                val from = (safePage.toLong() * safePageSize)
                                    .coerceAtMost(Int.MAX_VALUE.toLong())
                                    .toInt()
                                collected.drop(from).take(safePageSize)
                            }
                        } ?: emptyList()
                        val items = stations.map { createPlayableItem(it, parentId = "search_$query") }
                        LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                    } catch (e: Exception) {
                        LibraryResult.ofItemList(ImmutableList.of(), params)
                    }
                }
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>
            ): ListenableFuture<List<MediaItem>> {
                return serviceScope.future {
                    // Voice search / Assistant: Media3 passes a MediaItem with no URI
                    // and the search query in requestMetadata.
                    val searchQuery = mediaItems
                        .asSequence()
                        .mapNotNull { item ->
                            item.requestMetadata.searchQuery
                                ?.toString()
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                        }
                        .firstOrNull()
                    if (!searchQuery.isNullOrEmpty()) {
                        val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                        val voiceResult = withTimeoutOrNull(12_000L) {
                            resolveVoiceSearch(
                                rawQuery = searchQuery,
                                limit = 20,
                                hideBroken = prefs.getBoolean("hide_broken", true),
                                filters = currentBitrateFilters()
                            )
                        }
                        if (voiceResult != null && voiceResult.stations.isNotEmpty()) {
                            val parentQuery = voiceResult.query.ifBlank { searchQuery }
                            return@future voiceResult.stations.map {
                                createPlayableItem(
                                    it,
                                    parentId = "search_$parentQuery",
                                    forPlayback = true
                                )
                            }
                        }
                    }

                    if (mediaItems.size == 1) {
                        val item = mediaItems[0]
                        if (item.mediaId.contains("|station:")) {
                            val parts = item.mediaId.split("|")
                            val parentId = parts[0]
                            val stationUuid = parts[1].removePrefix("station:")
                            val filters = currentBitrateFilters()

                            // Resolve siblings for playlist support on car display
                            val cacheKey = if (isFilterableParent(parentId)) {
                                browseCacheKey(parentId, filters)
                            } else parentId
                            val cachedItems = browseCache.get(cacheKey)
                            if (cachedItems != null) {
                                val index = cachedItems.indexOfFirst { 
                                    it.mediaId.split("|").lastOrNull()?.removePrefix("station:") == stationUuid 
                                }
                                if (index != -1) {
                                    serviceScope.launch(Dispatchers.Main) {
                                        mediaSession.player.stop()
                                        mediaSession.player.clearMediaItems()
                                        mediaSession.player.setMediaItems(
                                            cachedItems.mapIndexed { itemIndex, item ->
                                                createPlaybackItemFromBrowseItem(item, keepArtwork = itemIndex == index)
                                            },
                                            index,
                                            0L
                                        )
                                        mediaSession.player.prepare()
                                        mediaSession.player.play()
                                    }
                                    return@future emptyList()
                                }
                            }

                            val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
                            val hideBroken = prefs.getBoolean("hide_broken", true)
                            val siblings = when {
                                parentId == "popular" || parentId == "home_screen" -> repository.getTopStations(
                                    limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                    hideBroken = hideBroken
                                )
                                parentId == "favourites" -> {
                                    val json = prefs.getString("favorite_stations_json", null)
                                    if (json != null) {
                                        try {
                                            com.google.gson.Gson().fromJson<List<Station>>(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
                                        } catch (e: Exception) { emptyList() }
                                    } else emptyList()
                                }
                                parentId == "recent" -> {
                                    val json = prefs.getString("recent_stations_json", null)
                                    if (json != null) {
                                        try {
                                            com.google.gson.Gson().fromJson<List<Station>>(json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type)
                                        } catch (e: Exception) { emptyList() }
                                    } else emptyList()
                                }
                                parentId.startsWith("genre_") -> {
                                    val genre = MediaUtils.decodeBrowseName(parentId.removePrefix("genre_"))
                                    repository.searchStations(
                                        tag = genre,
                                        limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                        hideBroken = hideBroken
                                    )
                                }
                                parentId.startsWith("country_") -> {
                                    val country = MediaUtils.decodeBrowseName(parentId.removePrefix("country_"))
                                    repository.searchStations(
                                        country = country,
                                        limit = if (filters.isEmpty()) 100 else filteredBrowseLimit,
                                        hideBroken = hideBroken
                                    )
                                }
                                parentId.startsWith("search_") -> {
                                    val query = parentId.removePrefix("search_")
                                    repository.searchStations(
                                        query = query,
                                        limit = if (filters.isEmpty()) 50 else 200,
                                        hideBroken = hideBroken
                                    )
                                }
                                else -> emptyList()
                            }

                            // The FLAC chip also pulls in stations tagged "flac" that the
                            // regular query may not return.
                            val flacSiblings = if (filters.contains(BitrateFilter.FLAC)) {
                                when {
                                    parentId == "popular" || parentId == "home_screen" -> repository.searchStations(
                                        tag = "flac", limit = 100, hideBroken = hideBroken
                                    )
                                    parentId.startsWith("genre_") -> {
                                        val genre = MediaUtils.decodeBrowseName(parentId.removePrefix("genre_"))
                                        repository.searchStations(
                                            query = genre, tag = "flac", limit = 100, hideBroken = hideBroken
                                        )
                                    }
                                    parentId.startsWith("country_") -> {
                                        val country = MediaUtils.decodeBrowseName(parentId.removePrefix("country_"))
                                        repository.searchStations(
                                            country = country, tag = "flac", limit = 100, hideBroken = hideBroken
                                        )
                                    }
                                    parentId.startsWith("search_") -> {
                                        val query = parentId.removePrefix("search_")
                                        repository.searchStations(
                                            query = query, tag = "flac", limit = 100, hideBroken = hideBroken
                                        )
                                    }
                                    else -> emptyList()
                                }
                            } else emptyList()

                            val allSiblings = (siblings + flacSiblings).distinctBy { it.stationUuid }
                            val playableSiblings = if (isFilterableParent(parentId)) {
                                filterStations(allSiblings, filters)
                            } else allSiblings

                            if (playableSiblings.isNotEmpty()) {
                                // Create items for siblings, preserving the contextual ID
                                val items = playableSiblings.map { createPlayableItem(it, parentId = parentId, forPlayback = true) }.toMutableList()

                                // Find the index of the requested item
                                val index = playableSiblings.indexOfFirst { it.stationUuid == stationUuid }
                                if (index != -1) {
                                    // Only the current item gets the embedded fallback icon;
                                    // duplicating it across a long playlist is unnecessarily
                                    // large for the session binder transaction.
                                    items[index] = withFallbackArtwork(items[index])
                                    // Set the index in the player session
                                    serviceScope.launch(Dispatchers.Main) {
                                        mediaSession.player.stop()
                                        mediaSession.player.clearMediaItems()
                                        mediaSession.player.setMediaItems(items, index, 0L)
                                        mediaSession.player.prepare()
                                        mediaSession.player.play()
                                    }
                                    // Return empty list to prevent Media3 from adding the item again
                                    return@future emptyList()
                                }
                                // The requested station is not in the filtered sibling list
                                // (e.g. the filter changed after the list was loaded). Fall
                                // through and resolve the tapped item on its own.
                            }
                        }
                    }

                    mediaItems.map { item ->
                        if (item.requestMetadata.mediaUri != null || item.localConfiguration?.uri != null) {
                            val playbackItem = createPlaybackItemFromBrowseItem(item)
                            if (mediaItems.size == 1) withFallbackArtwork(playbackItem) else playbackItem
                        } else {
                            val realId = if (item.mediaId.contains("|station:")) 
                                item.mediaId.split("|")[1].removePrefix("station:") 
                                else item.mediaId
                            val station = stationCache[realId] ?: repository.getStation(realId)
                            if (station != null) createPlayableItem(station, forPlayback = true) else item
                        }
                    }
                }
            }
        })
            // Tapping the notification / system media controls opens the app. Without this
            // the session had no activity and Android fell back to another media app (e.g. YouTube).
            .setBitmapLoader(bitmapLoader)
            .setSessionActivity(createSessionActivityIntent())
            .setPeriodicPositionUpdateEnabled(false)
            .build()
    }

    private fun createSessionActivityIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            // Bring the running app to the front instead of starting a new copy.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun formatBrowseTitle(name: String): String {
        return name.lowercase().split(" ").joinToString(" ") {
            it.replaceFirstChar { c -> c.uppercase() }
        }
    }

    private fun createBrowsableItem(id: String, title: String, artworkUri: Uri? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            .setTitle(title)
        
        if (artworkUri != null) {
            metadata.setArtworkUri(artworkUri)
        }
        
        val extras = Bundle()
        extras.putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 2) // Grid
        extras.putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2)  // Grid
        if (artworkUri != null) {
            extras.putString("android.media.metadata.DISPLAY_ICON_URI", artworkUri.toString())
            extras.putString("android.media.metadata.ALBUM_ART_URI", artworkUri.toString())
        }
        metadata.setExtras(extras)

        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(metadata.build())
            .build()
    }

    /**
     * Builds the media item for a browsable node (root, category, genre, country or
     * search parent) without touching the network. Car head units resolve these IDs
     * when subscribing to a folder, so they must always answer immediately.
     */
    private fun createLocalBrowseItem(mediaId: String): MediaItem? {
        return when (mediaId) {
            "root" -> MediaItem.Builder()
                .setMediaId("root")
                .setMediaMetadata(MediaMetadata.Builder()
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setTitle(getString(R.string.app_name))
                    .build())
                .build()
            "home_screen" -> createBrowsableItem("home_screen", getString(R.string.nav_home), Uri.parse(MediaUtils.getCategoryImageUrl("home_screen")))
            "popular" -> createBrowsableItem("popular", getString(R.string.nav_popular), Uri.parse(MediaUtils.getCategoryImageUrl("popular")))
            "favourites" -> createBrowsableItem("favourites", getString(R.string.nav_favourites), Uri.parse(MediaUtils.getCategoryImageUrl("favourites")))
            "recent" -> createBrowsableItem("recent", getString(R.string.nav_recent), Uri.parse(MediaUtils.getCategoryImageUrl("recent")))
            "genres" -> createBrowsableItem("genres", getString(R.string.nav_genres), Uri.parse(MediaUtils.getCategoryImageUrl("genres")))
            "countries" -> createBrowsableItem("countries", getString(R.string.nav_countries), Uri.parse(MediaUtils.getCategoryImageUrl("countries")))
            else -> when {
                mediaId.startsWith("genre_") -> {
                    val genre = runCatching {
                        MediaUtils.decodeBrowseName(mediaId.removePrefix("genre_"))
                    }.getOrNull()
                    genre?.let {
                        createBrowsableItem(mediaId, formatBrowseTitle(it), Uri.parse(MediaUtils.getGenreImageUrl(it)))
                    }
                }
                mediaId.startsWith("country_") -> {
                    val country = runCatching {
                        MediaUtils.decodeBrowseName(mediaId.removePrefix("country_"))
                    }.getOrNull()
                    country?.let {
                        createBrowsableItem(mediaId, formatBrowseTitle(it), Uri.parse(MediaUtils.getCategoryImageUrl("countries")))
                    }
                }
                mediaId.startsWith("search_") -> {
                    val query = mediaId.removePrefix("search_")
                    createBrowsableItem(
                        mediaId,
                        query.ifBlank { getString(R.string.nav_search) },
                        Uri.parse(MediaUtils.getCategoryImageUrl("popular"))
                    )
                }
                else -> null
            }
        }
    }

    /**
     * Last-resort item for an unknown or stale media ID. Returning an error result
     * from [onGetItem] can be rendered as a "Source error" by car head units.
     */
    private fun createUnavailableItem(mediaId: String): MediaItem {
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(getString(R.string.app_name))
                    .setIsBrowsable(false)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()
    }

    private fun getAppIconArtworkBytes(): ByteArray? {
        return MediaUtils.getAppIconArtworkBytes(this)
    }

    private fun cacheStation(station: Station) {
        // Station objects are tiny. Keep enough of them that browsing several
        // 100-station car lists doesn't evict items the head unit still displays
        // (an evicted station forces a network lookup in onGetItem).
        if (stationCache.size >= 2000) {
            stationCache.keys.take(500).forEach { stationCache.remove(it) }
        }
        stationCache[station.stationUuid] = station
    }

    private fun findItemInPlayer(mediaId: String): MediaItem? {
        val p = mediaLibrarySession?.player ?: return null
        val current = p.currentMediaItem
        if (current != null && current.mediaId == mediaId) return current
        for (i in 0 until p.mediaItemCount) {
            val item = p.getMediaItemAt(i)
            if (item.mediaId == mediaId) return item
        }
        return null
    }

    private fun findStationInPrefs(mediaId: String): Station? {
        val prefs = getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
        val jsonKeys = listOf("favorite_stations_json", "recent_stations_json")
        for (key in jsonKeys) {
            val json = prefs.getString(key, null) ?: continue
            try {
                val stations = com.google.gson.Gson().fromJson<List<Station>>(
                    json, object : com.google.gson.reflect.TypeToken<List<Station>>() {}.type
                )
                stations.find { it.stationUuid == mediaId }?.let { return it }
            } catch (_: Exception) {}
        }
        val lastJson = prefs.getString("last_station_json", null) ?: return null
        return try {
            val station = com.google.gson.Gson().fromJson(lastJson, Station::class.java)
            if (station.stationUuid == mediaId) station else null
        } catch (_: Exception) { null }
    }

    private fun createPlayableItem(
        station: Station,
        isHls: Boolean = false,
        parentId: String? = null,
        forPlayback: Boolean = false
    ): MediaItem {
        cacheStation(station)
        
        // Car displays require local artwork URIs for browse items. Do not use a
        // remote country flag as a station icon fallback here. When no favicon is
        // available, embed the app icon as artwork data because car displays
        // cannot resolve android.resource URIs.
        val stationArtworkUrl = MediaUtils.getStationArtworkUrl(station.favicon, null)
        val artworkUri = stationArtworkUrl?.let { Uri.parse(it) }
        // Browse items need embedded artwork because car UIs can't resolve
        // android.resource URIs. Playback items don't: the session's bitmap loader
        // supplies the app icon for the current item, avoiding large per-item
        // artwork blobs in the playlist metadata.
        val appIconBytes = if (artworkUri == null && !forPlayback) getAppIconArtworkBytes() else null

        val isHlsStream = isHls
                || station.streamUrl.lowercase().let { it.endsWith(".m3u8") || it.endsWith(".m3u") }
                || (station.codec?.contains("hls", ignoreCase = true) == true)
        
        val stationJson = com.google.gson.Gson().toJson(station)
        val extras = Bundle().apply {
            putString("station_full_json", stationJson)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2) // Grid
            if (artworkUri != null) {
                putString("android.media.metadata.DISPLAY_ICON_URI", artworkUri.toString())
                putString("android.media.metadata.ALBUM_ART_URI", artworkUri.toString())
            }
        }

        val mediaId = if (parentId != null) "$parentId|station:${station.stationUuid}" else station.stationUuid

        val metadataBuilder = MediaMetadata.Builder()
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .setExtras(extras)
        if (artworkUri != null) {
            metadataBuilder.setArtworkUri(artworkUri)
        } else if (appIconBytes != null) {
            metadataBuilder.setArtworkData(appIconBytes, MediaMetadata.PICTURE_TYPE_OTHER)
        }
        if (!forPlayback) {
            metadataBuilder.setTitle(station.name)
        }
        metadataBuilder.setArtist(station.tags)

        val builder = MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(station.streamUrl)
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder()
                .setMaxPlaybackSpeed(1.02f)
                .setMinPlaybackSpeed(0.98f)
                .build())
            .setMediaMetadata(metadataBuilder.build())
        if (isHlsStream) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private fun withFallbackArtwork(item: MediaItem): MediaItem {
        val metadata = item.mediaMetadata
        if (metadata.artworkData != null || metadata.artworkUri != null) return item
        val appIconBytes = getAppIconArtworkBytes() ?: return item
        return item.buildUpon()
            .setMediaMetadata(
                metadata.buildUpon()
                    .setArtworkData(appIconBytes, MediaMetadata.PICTURE_TYPE_OTHER)
                    .build()
            )
            .build()
    }

    private fun createPlaybackItemFromBrowseItem(item: MediaItem, keepArtwork: Boolean = false): MediaItem {
        val metadataBuilder = item.mediaMetadata.buildUpon().setTitle(null)
        if (!keepArtwork) {
            // Drop the embedded icon; the session bitmap loader provides the
            // fallback artwork for the current item.
            metadataBuilder.setArtworkData(null, null)
        }
        return item.buildUpon()
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val p = mediaLibrarySession?.player
        if (p != null && p.playWhenReady && p.mediaItemCount > 0) {
            return
        }
        stopSelf()
    }

    override fun onDestroy() {
        getSharedPreferences("pure_radio_prefs", MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsChangeListener)
        retryJob?.cancel()
        retryJob = null
        mediaLibrarySession?.run {
            // MediaSession.release() only detaches controllers and listeners; the app
            // still owns the underlying player and must release it.
            val playerToRelease = player
            release()
            playerToRelease.release()
            mediaLibrarySession = null
        }
        serviceJob.cancel()
        super.onDestroy()
    }
}
