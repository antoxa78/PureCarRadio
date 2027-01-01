package com.toxa.pureradio.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicVideo
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Checkbox
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.NavigationDrawerItemDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import androidx.tv.material3.rememberDrawerState
import coil.compose.AsyncImage
import com.toxa.pureradio.BuildConfig
import com.toxa.pureradio.MainActivity
import com.toxa.pureradio.R
import com.toxa.pureradio.data.model.Station
import com.toxa.pureradio.network.Country
import com.toxa.pureradio.network.Tag
import com.toxa.pureradio.ui.viewmodel.AppLanguage
import com.toxa.pureradio.ui.viewmodel.AppTheme
import com.toxa.pureradio.ui.viewmodel.AppUpdateState
import com.toxa.pureradio.ui.viewmodel.BitrateFilter
import com.toxa.pureradio.ui.viewmodel.GenreGroup
import com.toxa.pureradio.ui.viewmodel.countCaption
import com.toxa.pureradio.ui.viewmodel.GenreSortMode
import com.toxa.pureradio.ui.viewmodel.MainViewModel
import com.toxa.pureradio.ui.viewmodel.NavigationItem
import com.toxa.pureradio.ui.viewmodel.ScreensaverMode
import com.toxa.pureradio.ui.viewmodel.SearchMode
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@UnstableApi
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvMainLayout(isPip: Boolean, showSplash: Boolean, viewModel: MainViewModel, onExit: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .onKeyEvent {
                viewModel.resetScreensaverTimer()
                false
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    viewModel.resetScreensaverTimer()
                }
            },
        shape = RectangleShape,
        colors = SurfaceDefaults.colors(
            containerColor = if (isPip) Color.Transparent else MaterialTheme.colorScheme.background
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isPip) {
                PipContent(viewModel)
            } else if (showSplash) {
                SplashScreen()
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    MaterialTheme.colorScheme.background
                                ),
                                center = androidx.compose.ui.geometry.Offset(x = 1000f, y = 0f),
                                radius = 2500f
                            )
                        )
                )
                TvMainScreen(viewModel, onExit)
                
                val isScreensaverShowing by viewModel.isScreensaverShowing.collectAsState()
                if (isScreensaverShowing) {
                    TvScreensaver(viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PipContent(viewModel: MainViewModel) {
    val currentStation by viewModel.currentStation.collectAsState()
    val mediaMetadata by viewModel.mediaMetadata.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)),
        contentAlignment = Alignment.Center
    ) {
        currentStation?.let { station ->
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(54.dp),
                    colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.1f))
                ) {
                    AsyncImage(
                        model = mediaMetadata?.artworkUri ?: MediaUtils.getStationArtworkUrl(station.favicon, null) ?: R.drawable.ic_radio_logo,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                        contentScale = ContentScale.Fit,
                        error = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo),
                        placeholder = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    val displayTitle = mediaMetadata?.let { 
                        if (!it.title.isNullOrEmpty()) it.title.toString()
                        else if (!it.displayTitle.isNullOrEmpty()) it.displayTitle.toString()
                        else null
                    } ?: station.name
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = station.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Icon(
                        Icons.Default.OpenInFull,
                        contentDescription = stringResource(R.string.open_desc),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.close_desc),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@UnstableApi
@Composable
fun TvMainScreen(viewModel: MainViewModel, onExit: () -> Unit) {
    val context = LocalContext.current
    val selectedNavItem by viewModel.selectedNavItem.collectAsState()
    val stations by viewModel.stations.collectAsState()
    val genreGroups by viewModel.genreGroups.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val countries by viewModel.countries.collectAsState()
    val currentStation by viewModel.currentStation.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val isInitialized by viewModel.isInitialized.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val selectedTag by viewModel.selectedTag.collectAsState()
    val selectedCountry by viewModel.selectedCountry.collectAsState()
    val selectedSearchTag by viewModel.selectedSearchTag.collectAsState()
    val selectedBitrates by viewModel.selectedBitrates.collectAsState()
    val hasMoreStations by viewModel.hasMoreStations.collectAsState()
    val settingsSubMenu by viewModel.settingsSubMenu.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val playbackTime by viewModel.playbackTime.collectAsState()
    val dlnaConnectedDevice by viewModel.dlnaConnectedDevice.collectAsState()
    val isScreensaverShowing by viewModel.isScreensaverShowing.collectAsState()
    val visibleGenres by viewModel.visibleGenres.collectAsState()
    val filteredTags by viewModel.filteredTags.collectAsState()
    val tagSearchQuery by viewModel.tagSearchQuery.collectAsState()
    val genreSortMode by viewModel.genreSortMode.collectAsState()
    val mediaMetadata by viewModel.mediaMetadata.collectAsState()
    val audioFormat by viewModel.audioFormat.collectAsState()
    val filePickerState by viewModel.filePickerState.collectAsState()
    val pendingImportStations by viewModel.pendingImportStations.collectAsState()
    val pendingBackupRestore by viewModel.pendingBackupRestore.collectAsState()
    val quitConfirmationEnabled by viewModel.quitConfirmationEnabled.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    val systemPickerUnavailable = stringResource(R.string.error_system_picker_unavailable)
    val allFilesAccessGranted = stringResource(R.string.error_all_files_access_granted)

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.importDataFromUri(it) }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportBackup(it) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportFavoritesToM3u(it) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    var stationToFavorite by remember { mutableStateOf<Station?>(null) }
    var isDialogReady by remember { mutableStateOf(false) }
    var genreToAdd by remember { mutableStateOf<Tag?>(null) }
    var genreToRemove by remember { mutableStateOf<String?>(null) }
    var isGenreDialogReady by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = androidx.tv.material3.DrawerValue.Closed)
    val drawerFocusRequesters = remember { NavigationItem.entries.associateWith { FocusRequester() } }
    val dialogFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }

    val isDrawerOpen = drawerState.currentValue == androidx.tv.material3.DrawerValue.Open
    val drawerOpenedIntentionally = remember { mutableStateOf(false) }

    BackHandler {
        if (isDrawerOpen) {
            drawerState.setValue(androidx.tv.material3.DrawerValue.Closed)
        } else {
            when {
                pendingBackupRestore != null -> viewModel.cancelBackupRestore()
                pendingImportStations != null -> viewModel.cancelRestore()
                filePickerState != null -> viewModel.closeFilePicker()
                settingsSubMenu != null -> viewModel.setSettingsSubMenu(null)
                selectedTag != null -> viewModel.selectTag(null)
                selectedCountry != null -> viewModel.selectCountry(null)
                selectedSearchTag != null -> viewModel.selectSearchTag(null)
                selectedNavItem == NavigationItem.Search && (searchQuery.isNotEmpty() || stations.isNotEmpty()) -> viewModel.clearSearch()
                isInitialized -> {
                    drawerOpenedIntentionally.value = true
                    drawerState.setValue(androidx.tv.material3.DrawerValue.Open)
                    try { drawerFocusRequesters[selectedNavItem]?.requestFocus() } catch (_: Exception) {}
                }
            }
        }
    }

    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.currentValue == androidx.tv.material3.DrawerValue.Open) {
            try { drawerFocusRequesters[selectedNavItem]?.requestFocus() } catch (_: Exception) {}
        }
    }

    LaunchedEffect(stationToFavorite) {
        if (stationToFavorite != null) {
            isDialogReady = false
            try { cancelFocusRequester.requestFocus() } catch (_: Exception) {}
            delay(800)
            isDialogReady = true
        }
    }

    LaunchedEffect(genreToAdd, genreToRemove) {
        if (genreToAdd != null || genreToRemove != null) {
            isGenreDialogReady = false
            try { cancelFocusRequester.requestFocus() } catch (_: Exception) {}
            delay(800)
            isGenreDialogReady = true
        }
    }

    LaunchedEffect(drawerOpenedIntentionally.value) {
        if (drawerOpenedIntentionally.value) {
            withFrameNanos { }
            drawerOpenedIntentionally.value = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavigationDrawer(
            drawerState = drawerState,
            drawerContent = { drawerValue ->
                val isDrawerCurrentlyOpen = drawerValue == androidx.tv.material3.DrawerValue.Open
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .onFocusChanged {
                            if (!it.hasFocus && drawerValue == androidx.tv.material3.DrawerValue.Open) {
                                drawerState.setValue(androidx.tv.material3.DrawerValue.Closed)
                            }
                        },
                    contentPadding = PaddingValues(top = 16.dp, bottom = 140.dp, start = 4.dp, end = 4.dp)
                ) {
                    items(NavigationItem.entries) { item ->
                        NavigationDrawerItem(
                            selected = selectedNavItem == item,
                            onClick = {
                                if (item == NavigationItem.Exit) {
                                    drawerState.setValue(androidx.tv.material3.DrawerValue.Closed)
                                    if (quitConfirmationEnabled) showExitDialog = true else onExit()
                                } else {
                                    viewModel.selectNavigationItem(item)
                                    drawerState.setValue(androidx.tv.material3.DrawerValue.Closed)
                                }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .focusProperties { canFocus = isDrawerCurrentlyOpen }
                                .then(if (isDrawerCurrentlyOpen) Modifier.focusRequester(drawerFocusRequesters[item]!!) else Modifier),
                            leadingContent = {
                                val icon = when (item) {
                                    NavigationItem.Home -> Icons.Default.Home
                                    NavigationItem.Popular -> Icons.Default.Mic
                                    NavigationItem.Recent -> Icons.Default.History
                                    NavigationItem.Search -> Icons.Default.Search
                                    NavigationItem.Genres -> Icons.AutoMirrored.Filled.List
                                    NavigationItem.Countries -> Icons.Default.Place
                                    NavigationItem.Favourites -> Icons.Default.Favorite
                                    NavigationItem.Settings -> Icons.Default.Settings
                                    NavigationItem.Exit -> Icons.AutoMirrored.Filled.ExitToApp
                                }
                                Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
                            }
                        ) {
                            Text(stringResource(item.labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val title = when {
                    selectedTag != null -> {
                        val name = selectedTag!!.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }
                        "$name (${stations.size} Stations)"
                    }
                    selectedCountry != null -> {
                        val name = selectedCountry!!.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }
                        "$name (${stations.size} Stations)"
                    }
                    else -> stringResource(selectedNavItem.labelRes)
                }
                val isDeepDive = selectedTag != null || selectedCountry != null

                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 32.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isDeepDive) {
                        Surface(
                            colors = SurfaceDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            shape = MaterialTheme.shapes.extraSmall,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(
                                text = if (selectedTag != null) androidx.compose.ui.res.stringResource(R.string.badge_genre) else androidx.compose.ui.res.stringResource(R.string.badge_country),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = if (isDeepDive) FontWeight.ExtraBold else FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val showBitrateFilters = (selectedNavItem == NavigationItem.Home) ||
                            (selectedNavItem == NavigationItem.Popular) ||
                            (selectedNavItem == NavigationItem.Genres) ||
                            (selectedNavItem == NavigationItem.Countries)

                    if (showBitrateFilters) {
                        TvBitrateFilters(
                            selectedBitrates = selectedBitrates,
                            onToggleFilter = { viewModel.toggleBitrateFilter(it) }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    val hasContent = stations.isNotEmpty() || genreGroups.isNotEmpty() || tags.isNotEmpty() || countries.isNotEmpty()
                    if (error != null && !hasContent) {
                        Text(text = error!!, style = MaterialTheme.typography.headlineMedium)
                    } else {
                        if (error != null) {
                            Text(
                                text = error!!,
                                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        when (selectedNavItem) {
                            NavigationItem.Home -> {
                                if (genreGroups.isNotEmpty()) {
                                    if (selectedTag == null && selectedCountry == null) {
                                        key("home_groups") {
GenreGroupGrid(
                                                groups = genreGroups,
                                                onGroupClick = { name ->
                                                    val group = genreGroups.find { it.genreName == name }
                                                    if (group?.isCountry == true) {
                                                        val country = countries.find { it.name.equals(name, ignoreCase = true) }
                                                            ?: Country(name = name, iso_3166_1 = "", stationcount = 0)
                                                        viewModel.selectCountry(country)
                                                    } else {
                                                        val tag = tags.find { it.name.equals(name, ignoreCase = true) }
                                                            ?: Tag(name = name, stationcount = group?.totalStations ?: 0)
                                                        viewModel.selectTag(tag)
                                                    }
                                                },
                        onGroupLongClick = { name ->
                            val group = genreGroups.find { it.genreName == name }
                            if (group != null) {
                                genreToRemove = name
                            }
                        }
                                            )
                                        }
                                    } else {
                                        key(selectedTag?.name ?: selectedCountry?.name ?: "home_stations") {
                                            StationGrid(
                                                stations = stations,
                                                viewModel = viewModel,
                                                onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null,
                                                onLongClick = { stationToFavorite = it }
                                            )
                                        }
                                    }
                                } else {
                                    key("home_top") {
                                        StationGrid(
                                            stations = stations,
                                            viewModel = viewModel,
                                            onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null,
                                            onLongClick = { stationToFavorite = it }
                                        )
                                    }
                                }
                            }
                            NavigationItem.Popular -> {
                                key("popular_stations") {
                                    StationGrid(
                                        stations = stations,
                                        viewModel = viewModel,
                                        onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null,
                                        onLongClick = { stationToFavorite = it }
                                    )
                                }
                            }
                            NavigationItem.Recent -> {
                                key("recent_stations") {
                                    StationGrid(stations, viewModel) { stationToFavorite = it }
                                }
                            }
                            NavigationItem.Favourites -> {
                                key("favorite_stations") {
                                    StationGrid(stations, viewModel) { stationToFavorite = it }
                                }
                            }
                            NavigationItem.Search -> {
                                TvSearchScreen(
                                    viewModel,
                                    onLongClick = { stationToFavorite = it },
                                    onTagGroupLongClick = { tagName ->
                                        if (visibleGenres.contains(tagName)) {
                                            genreToRemove = tagName
                                        } else {
                                            genreToAdd = tags.find { it.name.equals(tagName, ignoreCase = true) }
                                                ?: Tag(name = tagName, stationcount = 0)
                                        }
                                    }
                                )
                            }
                            NavigationItem.Genres -> {
                                if (selectedTag == null) {
                                    key("genres_list") {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            var localTagSearchQuery by remember { mutableStateOf(tagSearchQuery) }
                                            LaunchedEffect(tagSearchQuery) {
                                                if (tagSearchQuery != localTagSearchQuery) localTagSearchQuery = tagSearchQuery
                                            }
                                            val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 32.dp, top = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                OutlinedTextField(
                                                    value = localTagSearchQuery,
                                                    onValueChange = { localTagSearchQuery = it; viewModel.setTagSearchQuery(it) },
                                                    label = { Text(androidx.compose.ui.res.stringResource(R.string.search_hint)) },
                                                    modifier = Modifier.weight(1f),
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                    keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                                                    trailingIcon = {
                                                        if (localTagSearchQuery.isNotEmpty()) {
                                                            Button(
                                                                onClick = { viewModel.setTagSearchQuery(""); localTagSearchQuery = "" },
                                                                modifier = Modifier.size(36.dp),
                                                                colors = ButtonDefaults.colors(containerColor = Color.Transparent, contentColor = Color.White)
                                                            ) { Text("X", fontWeight = FontWeight.Bold) }
                                                        }
                                                    },
                                                    colors = TextFieldDefaults.colors(
                                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                                                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        focusedContainerColor = Color.Transparent,
                                                        unfocusedContainerColor = Color.Transparent
                                                    )
                                                )
                                                Spacer(modifier = Modifier.width(16.dp))
                                                Text(androidx.compose.ui.res.stringResource(R.string.sort_label), style = MaterialTheme.typography.labelLarge)
                                                GenreSortMode.entries.forEach { mode ->
                                                    Button(
                                                        onClick = { viewModel.setGenreSortMode(mode) },
                                                        modifier = Modifier.padding(horizontal = 4.dp),
                                                        colors = if (genreSortMode == mode) ButtonDefaults.colors(
                                                            containerColor = MaterialTheme.colorScheme.primary,
                                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                                        ) else ButtonDefaults.colors()
                                                    ) { Text(if (mode == GenreSortMode.Name) androidx.compose.ui.res.stringResource(R.string.sort_name) else androidx.compose.ui.res.stringResource(R.string.sort_count)) }
                                                }
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                TvTagGrid(
                                                    tags = filteredTags,
                                                    onTagClick = { viewModel.selectTag(it) },
                                                    onTagLongClick = { tag -> genreToAdd = tag }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    key(selectedTag!!.name) {
                                        StationGrid(
                                            stations = stations,
                                            viewModel = viewModel,
                                            onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null,
                                            onLongClick = { stationToFavorite = it }
                                        )
                                    }
                                }
                            }
                            NavigationItem.Countries -> {
                                if (selectedCountry == null) {
                                    key("countries_list") {
                                        TvCountryGrid(countries) { viewModel.selectCountry(it) }
                                    }
                                } else {
                                    key(selectedCountry!!.name) {
                                        StationGrid(
                                            stations = stations,
                                            viewModel = viewModel,
                                            onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null,
                                            onLongClick = { stationToFavorite = it }
                                        )
                                    }
                                }
                            }
                            NavigationItem.Settings -> {
                                TvSettingsScreen(
                                    viewModel,
                                    onBackupData = {
                                        val fileName = viewModel.suggestedBackupFileName()
                                        try { backupLauncher.launch(fileName) }
                                        catch (e: Exception) {
                                            viewModel.setError(systemPickerUnavailable)
                                            viewModel.openFilePicker(
                                                isExport = true,
                                                suggestedFileName = fileName,
                                                backupMode = true
                                            )
                                        }
                                    },
                                    onRestoreData = {
                                        try { restoreLauncher.launch(arrayOf("*/*")) }
                                        catch (e: Exception) {
                                            viewModel.setError(systemPickerUnavailable)
                                            viewModel.openFilePicker(isExport = false)
                                        }
                                    },
                                    onExportPlaylist = {
                                        try { exportLauncher.launch("pure_radio_favorites.m3u") }
                                        catch (e: Exception) {
                                            viewModel.setError(systemPickerUnavailable)
                                            viewModel.openFilePicker(isExport = true, suggestedFileName = "pure_radio_favorites.m3u")
                                        }
                                    },
                                    onPermissionRequest = {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                            if (!android.os.Environment.isExternalStorageManager()) {
                                                try {
                                                    val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                                                    context.startActivity(intent)
                                                } catch (e: Exception) {
                                                    try {
                                                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                                        context.startActivity(intent)
                                                    } catch (e2: Exception) {}
                                                }
                                            } else {
                                                viewModel.setError(allFilesAccessGranted)
                                            }
                                        } else {
                                            permissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                                        }
                                    }
                                )
                            }
                            NavigationItem.Exit -> {}
                        }
                    }

                    if (isLoading && selectedNavItem != NavigationItem.Search) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                LinearProgressIndicator(
                                    modifier = Modifier.width(200.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = androidx.compose.ui.res.stringResource(R.string.searching_for_waves),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                if (currentStation != null) {
                    Spacer(modifier = Modifier.height(115.dp))
                }
            }
        }

        currentStation?.let { station ->
            val playbackDuration by viewModel.playbackDuration.collectAsState()
            val bufferedPosition by viewModel.bufferedPosition.collectAsState()
            val isLive by viewModel.isLive.collectAsState()
            val waveformType by viewModel.waveformType.collectAsState()
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                TvNowPlayingBar(
                    station = station,
                    isPlaying = isPlaying,
                    isFavorite = favorites.contains(station.stationUuid),
                    playbackTime = playbackTime,
                    playbackDuration = playbackDuration,
                    bufferedPosition = bufferedPosition,
                    isLive = isLive,
                    mediaMetadata = mediaMetadata,
                    audioFormat = audioFormat,
                    waveformType = waveformType,
                    isDlnaConnected = dlnaConnectedDevice != null,
                    onTogglePlay = { viewModel.togglePlayPause() },
                    onToggleFavorite = { viewModel.toggleFavorite(station) },
                    onNext = { viewModel.playNext() },
                    onPrevious = { viewModel.playPrevious() },
                    onCastClick = { viewModel.openDlnaDialog() }
                )
            }
        }
    }


    filePickerState?.let { state ->
        TvFilePicker(
            state = state,
            onNavigate = { viewModel.navigateInFilePicker(it) },
            onNavigateUp = { viewModel.navigateUpFilePicker() },
            onSelected = { viewModel.handleFileSelection(it) },
            onDismiss = { viewModel.closeFilePicker() }
        )
    }

    stationToFavorite?.let { station ->
        val isAlreadyFavorite = favorites.contains(station.stationUuid)
        val isTv = (context as? MainActivity)?.isTv() == true
        if (isTv) {
            Dialog(onDismissRequest = { stationToFavorite = null }) {
                Surface(
                    modifier = Modifier.width(420.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = SurfaceDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = androidx.tv.material3.Border(
                        border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.extraLarge
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(if (isAlreadyFavorite) Icons.Default.FavoriteBorder else Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(if (isAlreadyFavorite) stringResource(R.string.fav_remove_title) else stringResource(R.string.fav_add_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(station.name, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(32.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(onClick = { if (isDialogReady) stationToFavorite = null }, modifier = Modifier.weight(1f).focusRequester(cancelFocusRequester),
                                colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                            ) { Text(stringResource(R.string.cancel), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                            Button(onClick = { if (isDialogReady) { viewModel.toggleFavorite(station); stationToFavorite = null } }, modifier = Modifier.weight(1f).focusRequester(dialogFocusRequester),
                                colors = ButtonDefaults.colors(containerColor = if (isAlreadyFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, contentColor = if (isAlreadyFavorite) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary)
                            ) { Text(if (isAlreadyFavorite) stringResource(R.string.fav_remove) else stringResource(R.string.fav_add), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        } else {
            LaunchedEffect(station) {
                viewModel.toggleFavorite(station)
                stationToFavorite = null
            }
        }
    }

    genreToAdd?.let { tag ->
        Dialog(onDismissRequest = { genreToAdd = null }) {
            Surface(modifier = Modifier.width(420.dp), shape = MaterialTheme.shapes.extraLarge,
                colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.extraLarge)
            ) {
                Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(stringResource(R.string.home_add_to_home), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(tag.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(32.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = { if (isGenreDialogReady) genreToAdd = null }, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(stringResource(R.string.back_desc), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Button(onClick = { if (isGenreDialogReady) { viewModel.toggleGenreVisibility(tag.name); genreToAdd = null } }, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(stringResource(R.string.fav_add), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    genreToRemove?.let { genreName ->
        val removeFocusRequester = remember { FocusRequester() }
        val backFocusRequester = remember { FocusRequester() }
        val group = genreGroups.find { it.genreName == genreName }
        val isCountry = group?.isCountry == true

        Dialog(onDismissRequest = { genreToRemove = null }) {
            Surface(modifier = Modifier.width(420.dp), shape = MaterialTheme.shapes.extraLarge,
                colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.extraLarge)
            ) {
                Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(if (isCountry) stringResource(R.string.home_remove_title_country) else stringResource(R.string.home_remove_title_genre), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(genreName.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(32.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = { if (isGenreDialogReady) genreToRemove = null }, modifier = Modifier.weight(1f).focusRequester(backFocusRequester), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(stringResource(R.string.back_desc), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Button(onClick = { if (isGenreDialogReady) { if (isCountry) viewModel.toggleCountryVisibility(genreName) else viewModel.toggleGenreVisibility(genreName); genreToRemove = null } }, modifier = Modifier.weight(1f).focusRequester(removeFocusRequester), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.fav_remove), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                    }
                    LaunchedEffect(Unit) { try { removeFocusRequester.requestFocus() } catch (_: Exception) {} }
                }
            }
        }
    }

    val appUpdate by viewModel.appUpdateDialog.collectAsState()
    // App-wide so the automatic check can prompt from any screen (never over the screensaver).
    appUpdate?.takeIf { !isScreensaverShowing }?.let { info ->
        val downloadFocusRequester = remember { FocusRequester() }
        Dialog(onDismissRequest = { viewModel.dismissAppUpdateDialog() }) {
            Surface(modifier = Modifier.width(520.dp), shape = MaterialTheme.shapes.extraLarge,
                colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.extraLarge)
            ) {
                Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(80.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(stringResource(R.string.update_available_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(stringResource(R.string.update_available_message, info.version, viewModel.currentAppVersion), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    // TVs often have no browser, so show the link as well.
                    Text(info.releasePageUrl, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(32.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = { viewModel.dismissAppUpdateDialog() }, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(stringResource(R.string.update_later), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Button(onClick = { viewModel.dismissAppUpdateDialog(skipVersion = false); openUpdateUrl(context, info.downloadUrl, viewModel) }, modifier = Modifier.weight(1f).focusRequester(downloadFocusRequester)) { Text(stringResource(R.string.update_download), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                    }
                    LaunchedEffect(Unit) { try { downloadFocusRequester.requestFocus() } catch (_: Exception) {} }
                }
            }
        }
    }

    if (showExitDialog) {
        Dialog(onDismissRequest = { showExitDialog = false }) {
            Surface(shape = MaterialTheme.shapes.medium, colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(32.dp).fillMaxWidth(0.4f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.exit_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(24.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = { showExitDialog = false }, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(stringResource(R.string.no), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Button(onClick = onExit, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.yes), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
    pendingImportStations?.let { stations ->
        var showConfirmation by remember { mutableStateOf(false) }
        val restoreFocusRequester = remember { FocusRequester() }
        if (!showConfirmation) {
            Dialog(onDismissRequest = { viewModel.cancelRestore() }) {
                Surface(modifier = Modifier.width(420.dp), shape = MaterialTheme.shapes.extraLarge,
                    colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                    border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.extraLarge)
                ) {
                    Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(stringResource(R.string.restore_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.restore_found, stations.size), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp))
                        Text(stringResource(R.string.restore_choose_action), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 16.dp))
                        Button(onClick = { viewModel.confirmRestore(replace = false) }, modifier = Modifier.fillMaxWidth().focusRequester(restoreFocusRequester)) { Text(stringResource(R.string.restore_add_current), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { showConfirmation = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.restore_replace_btn), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = { viewModel.cancelRestore() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                    }
                }
            }
        } else {
            Dialog(onDismissRequest = { showConfirmation = false }) {
                Surface(modifier = Modifier.width(420.dp), shape = MaterialTheme.shapes.extraLarge,
                    colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                    border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.extraLarge)
                ) {
                    Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(stringResource(R.string.restore_confirm_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.restore_confirm_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 16.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(onClick = { showConfirmation = false }, modifier = Modifier.weight(1f).focusRequester(restoreFocusRequester)) { Text(stringResource(R.string.no), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                            Button(onClick = { viewModel.confirmRestore(replace = true) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.restore_yes_replace), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GenreGroupGrid(groups: List<GenreGroup>, autoFocus: Boolean = true, onGroupClick: (String) -> Unit, onGroupLongClick: ((String) -> Unit)? = null) {
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val isTv = (context as? MainActivity)?.isTv() == true

    LaunchedEffect(autoFocus, groups.isNotEmpty()) {
        if (isTv && autoFocus) {
            try { focusRequester.requestFocus() } catch (e: Exception) {}
        }
    }
    if (groups.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().then(if (isTv) Modifier.focusRequester(focusRequester).focusable() else Modifier), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_genres_found), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isTv) 5 else 2),
            contentPadding = PaddingValues(start = 12.dp, end = if (isTv) 32.dp else 12.dp, top = 16.dp, bottom = 140.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(groups, key = { _, group -> group.genreName }) { index, group ->
                GenreGroupCard(
                    group = group.copy(genreName = group.genreName.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }),
                    onClick = { onGroupClick(group.genreName) },
                    onLongClick = if (onGroupLongClick != null) {{ onGroupLongClick(group.genreName) }} else null,
                    modifier = if (isTv && index == 0) Modifier.focusRequester(focusRequester) else Modifier
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvGenreGroupCard(group: GenreGroup, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.padding(8.dp).height(180.dp),
        scale = CardDefaults.scale(focusedScale = 1.1f),
        glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = MediaUtils.getGenreColor(group.genreName).copy(alpha = 0.5f), elevation = 12.dp))
    ) { GenreGroupCardContent(group) }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun StationGrid(
    stations: List<Station>,
    viewModel: MainViewModel,
    autoFocus: Boolean = true,
    onLoadMore: (() -> Unit)? = null,
    onLongClick: (Station) -> Unit = {}
) {
    val favorites by viewModel.favorites.collectAsState()
    val currentStation by viewModel.currentStation.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val loadMoreFocusRequester = remember { FocusRequester() }
    var loadMoreCount by remember { mutableIntStateOf(0) }

    val context = LocalContext.current
    val isTv = (context as? MainActivity)?.isTv() == true

    LaunchedEffect(autoFocus, stations.isNotEmpty()) {
        if (isTv && autoFocus && loadMoreCount == 0) {
            try { focusRequester.requestFocus() } catch (e: Exception) {}
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        if (stations.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (isTv) 5 else 2),
                contentPadding = PaddingValues(start = 12.dp, end = if (isTv) 32.dp else 12.dp, top = 16.dp, bottom = 140.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(stations, key = { _, station -> station.stationUuid }) { index, station ->
                    TvStationCard(
                        station = station,
                        isFavorite = favorites.contains(station.stationUuid),
                        isCurrent = currentStation?.stationUuid == station.stationUuid,
                        onClick = { viewModel.playStation(station, stations) },
                        onLongClick = { onLongClick(station) },
                        modifier = if (isTv && index == 0) Modifier.focusRequester(focusRequester) else Modifier
                    )
                }
                if (onLoadMore != null) {
                    item(key = "load_more", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(if (isTv) 5 else 2) }) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                            if (isTv) {
                                Button(onClick = { if (!isLoading) { loadMoreCount++; onLoadMore() } }, modifier = Modifier.focusRequester(loadMoreFocusRequester)) {
                                    Text(if (isLoading) androidx.compose.ui.res.stringResource(R.string.loading) else androidx.compose.ui.res.stringResource(R.string.load_more))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvStationCard(
    station: Station,
    isFavorite: Boolean,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.padding(8.dp).height(180.dp),
        scale = CardDefaults.scale(focusedScale = 1.15f),
        glow = CardDefaults.glow(
            focusedGlow = Glow(
                elevationColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                elevation = 20.dp
            )
        ),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(4.dp, MaterialTheme.colorScheme.primary),
                shape = MaterialTheme.shapes.medium
            )
        ),
        colors = CardDefaults.colors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) 
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        )
    ) { StationCardContent(station, isFavorite, isCurrent) }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvTagGrid(tags: List<Tag>, autoFocus: Boolean = true, onTagClick: (Tag) -> Unit, onTagLongClick: ((Tag) -> Unit)? = null) {
    val focusRequester = remember { FocusRequester() }
    val hasFocused = remember { mutableStateOf(false) }
    LaunchedEffect(autoFocus, tags.isNotEmpty()) {
        if (autoFocus) { try { focusRequester.requestFocus() } catch (e: Exception) {}; if (tags.isNotEmpty()) hasFocused.value = true }
    }
    if (tags.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize())
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            contentPadding = PaddingValues(start = 12.dp, end = 32.dp, top = 32.dp, bottom = 140.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(tags, key = { _, tag -> tag.name }) { index, tag ->
                Card(
                    onClick = { onTagClick(tag) },
                    onLongClick = if (onTagLongClick != null) {{ onTagLongClick(tag) }} else null,
                    modifier = Modifier.padding(8.dp).height(180.dp).then(if (index == 0) Modifier.focusRequester(focusRequester) else Modifier),
                    scale = CardDefaults.scale(focusedScale = 1.1f)
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(MediaUtils.getGenreColor(tag.name))) {
                        AsyncImage(model = MediaUtils.getGenreImageUrl(tag.name), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.4f)
                        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                        Column(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(text = tag.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(shape = MaterialTheme.shapes.extraSmall, colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.2f))) {
                                Text(androidx.compose.ui.res.stringResource(R.string.stations_count, tag.stationcount), style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvCountryGrid(countries: List<Country>, autoFocus: Boolean = true, onCountryClick: (Country) -> Unit) {
    val focusRequester = remember { FocusRequester() }
    val hasFocused = remember { mutableStateOf(false) }
    LaunchedEffect(autoFocus, countries.isNotEmpty()) {
        if (autoFocus) { try { focusRequester.requestFocus() } catch (e: Exception) {}; if (countries.isNotEmpty()) hasFocused.value = true }
    }
    if (countries.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().focusRequester(focusRequester).focusable())
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            contentPadding = PaddingValues(start = 12.dp, end = 32.dp, top = 32.dp, bottom = 140.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(countries, key = { _, country -> country.iso_3166_1 }) { index, country ->
                Card(
                    onClick = { onCountryClick(country) },
                    modifier = Modifier.padding(8.dp).height(180.dp).then(if (index == 0) Modifier.focusRequester(focusRequester) else Modifier),
                    scale = CardDefaults.scale(focusedScale = 1.1f)
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(MediaUtils.getGenreColor(country.name))) {
                        val flagCode = country.iso_3166_1.lowercase().trim()
                        AsyncImage(model = if (flagCode.isNotEmpty()) "https://flagcdn.com/w160/$flagCode.png" else "https://images.unsplash.com/photo-1526772662000-3f88f10405ff?q=80&w=600&auto=format&fit=crop", contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
                        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                        Column(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(text = country.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(shape = MaterialTheme.shapes.extraSmall, colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.2f))) {
                                Text(androidx.compose.ui.res.stringResource(R.string.stations_count, country.stationcount), style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvBitrateFilters(
    selectedBitrates: Set<BitrateFilter>,
    onToggleFilter: (BitrateFilter) -> Unit
) {
    val context = LocalContext.current
    val isTv = (context as? MainActivity)?.isTv() == true

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
        Text(androidx.compose.ui.res.stringResource(R.string.filter_label), style = MaterialTheme.typography.labelLarge)
        BitrateFilter.entries.forEach { filter ->
            val labelRes = when (filter) { BitrateFilter.Low -> R.string.filter_low; BitrateFilter.High -> R.string.filter_high; BitrateFilter.FLAC -> R.string.filter_flac }
            val isSelected = selectedBitrates.contains(filter)
            Button(
                onClick = { onToggleFilter(filter) },
                modifier = Modifier.padding(horizontal = 4.dp),
                scale = if (isSelected) ButtonDefaults.scale(focusedScale = 1.1f) else ButtonDefaults.scale(),
                colors = if (isSelected) ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) else ButtonDefaults.colors()
            ) { Text(androidx.compose.ui.res.stringResource(labelRes)) }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSettingsScreen(
    viewModel: MainViewModel,
    onBackupData: () -> Unit,
    onRestoreData: () -> Unit,
    onExportPlaylist: () -> Unit,
    onPermissionRequest: () -> Unit
) {
    val visibleGenres by viewModel.visibleGenres.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val filteredTags by viewModel.filteredTags.collectAsState()
    val tagSearchQuery by viewModel.tagSearchQuery.collectAsState()
    var localTagSearchQuery by remember { mutableStateOf(tagSearchQuery) }
    LaunchedEffect(tagSearchQuery) { if (tagSearchQuery != localTagSearchQuery) localTagSearchQuery = tagSearchQuery }
    val settingsSubMenu by viewModel.settingsSubMenu.collectAsState()
    val hideBroken by viewModel.hideBrokenStations.collectAsState()
    val serverStats by viewModel.serverStats.collectAsState()
    val lastUpdate by viewModel.lastDbUpdate.collectAsState()
    val autoUpdateInterval by viewModel.autoUpdateInterval.collectAsState()
    val screensaverEnabled by viewModel.screensaverEnabled.collectAsState()
    val screensaverTimeout by viewModel.screensaverTimeout.collectAsState()
    val screensaverMode by viewModel.screensaverMode.collectAsState()
    val audioPassthrough by viewModel.audioPassthrough.collectAsState()
    val resumeLastStation by viewModel.resumeLastStation.collectAsState()
    val genreSortMode by viewModel.genreSortMode.collectAsState()
    val minTagFilter by viewModel.minTagFilter.collectAsState()
    val appTheme by viewModel.appTheme.collectAsState()
    val quitConfirmationEnabled by viewModel.quitConfirmationEnabled.collectAsState()
    val defaultStartupCategory by viewModel.defaultStartupCategoryFlow.collectAsState()
    val appLanguage by viewModel.appLanguage.collectAsState()
    val waveformType by viewModel.waveformType.collectAsState()

    val subMenuFocusRequester = remember { FocusRequester() }
    val mainMenuFocusRequester = remember { FocusRequester() }

    LaunchedEffect(settingsSubMenu) {
        if (settingsSubMenu != null) { try { subMenuFocusRequester.requestFocus() } catch (_: Exception) {} }
        else { try { mainMenuFocusRequester.requestFocus() } catch (_: Exception) {} }
    }

    when (settingsSubMenu) {
        "HomeGenres" -> TvHomeGenresSettings(viewModel, visibleGenres, filteredTags, tagSearchQuery, genreSortMode, subMenuFocusRequester)
        "AutoUpdate" -> TvAutoUpdateSettings(viewModel, autoUpdateInterval, subMenuFocusRequester)
        "Screensaver" -> TvScreensaverSettings(viewModel, screensaverEnabled, screensaverTimeout, screensaverMode, subMenuFocusRequester)
        "AppTheme" -> TvAppThemeSettings(viewModel, appTheme, subMenuFocusRequester)
        "DefaultCategory" -> TvDefaultCategorySettings(viewModel, defaultStartupCategory, subMenuFocusRequester)
        "AppLanguage" -> TvAppLanguageSettings(viewModel, appLanguage, subMenuFocusRequester)
        "Waveform" -> TvWaveformSettings(viewModel, waveformType, subMenuFocusRequester)
        else -> TvSettingsMain(viewModel, appTheme, quitConfirmationEnabled, screensaverEnabled, screensaverTimeout, hideBroken, minTagFilter, autoUpdateInterval, audioPassthrough, resumeLastStation, defaultStartupCategory, serverStats, lastUpdate, onBackupData, onRestoreData, onExportPlaylist, onPermissionRequest, mainMenuFocusRequester)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvWaveformSettings(viewModel: MainViewModel, currentType: com.toxa.pureradio.ui.viewmodel.WaveformType, subMenuFocusRequester: FocusRequester) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }, modifier = Modifier.focusRequester(subMenuFocusRequester)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_waveform), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        com.toxa.pureradio.ui.viewmodel.WaveformType.entries.forEach { type ->
            val labelRes = when (type) {
                com.toxa.pureradio.ui.viewmodel.WaveformType.Classic -> R.string.waveform_type_classic
                com.toxa.pureradio.ui.viewmodel.WaveformType.Mirrored -> R.string.waveform_type_mirrored
                com.toxa.pureradio.ui.viewmodel.WaveformType.BarsDots -> R.string.waveform_type_dots
                com.toxa.pureradio.ui.viewmodel.WaveformType.BarDotsLevelHold -> R.string.waveform_type_dots_hold
            }
            item {
                ListItem(selected = currentType == type, onClick = { viewModel.setWaveformType(type) },
                    headlineContent = { Text(stringResource(labelRes)) },
                    trailingContent = { if (currentType == type) Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            }
        }
        item {
            Spacer(modifier = Modifier.height(48.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WaveformAnalyzer(isPlaying = true, type = currentType)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSettingsMain(viewModel: MainViewModel, appTheme: AppTheme, quitConfirmationEnabled: Boolean, screensaverEnabled: Boolean, screensaverTimeout: Int, hideBroken: Boolean, minTagFilter: Boolean, autoUpdateInterval: Int, audioPassthrough: Boolean, resumeLastStation: Boolean, defaultStartupCategory: NavigationItem, serverStats: com.toxa.pureradio.network.ServerStats?, lastUpdate: Long, onBackupData: () -> Unit, onRestoreData: () -> Unit, onExportPlaylist: () -> Unit, onPermissionRequest: () -> Unit, mainMenuFocusRequester: FocusRequester) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)
    ) {
        item {
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineLarge)
            Spacer(modifier = Modifier.height(24.dp))
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("AppTheme") }, modifier = Modifier.focusRequester(mainMenuFocusRequester),
                headlineContent = { Text(stringResource(R.string.settings_theme)) },
                supportingContent = { Text(stringResource(R.string.current_theme, stringResource(appTheme.labelRes))) },
                leadingContent = { Icon(Icons.Default.TheaterComedy, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("AppLanguage") },
                headlineContent = { Text(stringResource(R.string.settings_language)) },
                supportingContent = { Text(stringResource(R.string.settings_language_desc)) },
                leadingContent = { Icon(Icons.Default.Public, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setQuitConfirmationEnabled(!quitConfirmationEnabled) },
                headlineContent = { Text(stringResource(R.string.settings_quit_confirmation)) }, supportingContent = { Text(stringResource(R.string.settings_quit_confirmation_desc)) },
                leadingContent = { Icon(Icons.Default.Warning, contentDescription = null) },
                trailingContent = { Switch(checked = quitConfirmationEnabled, onCheckedChange = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("Screensaver") },
                headlineContent = { Text(stringResource(R.string.settings_screensaver)) }, supportingContent = { Text(if (screensaverEnabled) stringResource(R.string.screensaver_enabled_fmt, screensaverTimeout) else stringResource(R.string.screensaver_disabled)) },
                leadingContent = { Icon(Icons.Default.MusicVideo, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            val waveformType by viewModel.waveformType.collectAsState()
            val waveformName = when (waveformType) {
                com.toxa.pureradio.ui.viewmodel.WaveformType.Classic -> stringResource(R.string.waveform_type_classic)
                com.toxa.pureradio.ui.viewmodel.WaveformType.Mirrored -> stringResource(R.string.waveform_type_mirrored)
                com.toxa.pureradio.ui.viewmodel.WaveformType.BarsDots -> stringResource(R.string.waveform_type_dots)
                com.toxa.pureradio.ui.viewmodel.WaveformType.BarDotsLevelHold -> stringResource(R.string.waveform_type_dots_hold)
            }
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("Waveform") },
                headlineContent = { Text(stringResource(R.string.settings_waveform)) },
                supportingContent = { Text(stringResource(R.string.current_value, waveformName)) },
                leadingContent = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
            Spacer(modifier = Modifier.height(16.dp))
        }
        item {
            ListItem(selected = false, onClick = { viewModel.toggleAudioPassthrough() },
                headlineContent = { Text(stringResource(R.string.settings_audio_passthrough)) }, supportingContent = { Text(stringResource(R.string.settings_audio_passthrough_desc)) },
                leadingContent = { Icon(Icons.Default.MusicNote, contentDescription = null) },
                trailingContent = { Switch(checked = audioPassthrough, onCheckedChange = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setResumeLastStation(!resumeLastStation) },
                headlineContent = { Text(stringResource(R.string.settings_resume_last)) }, supportingContent = { Text(stringResource(R.string.settings_resume_last_desc)) },
                leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                trailingContent = { Switch(checked = resumeLastStation, onCheckedChange = null) })
        }
        item {
            val dlnaDevice by viewModel.dlnaConnectedDevice.collectAsState()
            val device = dlnaDevice
            ListItem(selected = false, onClick = { viewModel.openDlnaDialog() },
                headlineContent = { Text(stringResource(R.string.settings_dlna)) },
                supportingContent = {
                    Text(
                        device?.let { stringResource(R.string.dlna_connected_to, it.name) }
                            ?: stringResource(R.string.settings_dlna_desc)
                    )
                },
                leadingContent = {
                    Icon(
                        if (device != null) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = null
                    )
                },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("DefaultCategory") },
                headlineContent = { Text(stringResource(R.string.settings_startup_category)) }, supportingContent = { Text(stringResource(R.string.current_category, stringResource(defaultStartupCategory.labelRes))) },
                leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
            Spacer(modifier = Modifier.height(16.dp))
        }
        item {
            Text(stringResource(R.string.settings_database).uppercase(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.primary)
            ListItem(selected = false, onClick = { viewModel.toggleHideBroken() },
                headlineContent = { Text(stringResource(R.string.database_smart_filter)) }, supportingContent = { Text(stringResource(R.string.database_smart_filter_desc)) },
                leadingContent = { Icon(Icons.Default.Public, contentDescription = null) },
                trailingContent = { Switch(checked = hideBroken, onCheckedChange = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.toggleMinTagFilter() },
                headlineContent = { Text(stringResource(R.string.database_min_tags)) }, supportingContent = { Text(stringResource(R.string.database_min_tags_desc)) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                trailingContent = { Switch(checked = minTagFilter, onCheckedChange = null) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("AutoUpdate") },
                headlineContent = { Text(stringResource(R.string.database_sync)) }, supportingContent = { Text(if (autoUpdateInterval > 0) stringResource(R.string.update_frequency_hours, autoUpdateInterval) else stringResource(R.string.update_frequency_disabled)) },
                leadingContent = { Icon(Icons.Default.History, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            Text(stringResource(R.string.data_management).uppercase(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.primary)
            ListItem(selected = false, onClick = onBackupData,
                headlineContent = { Text(stringResource(R.string.data_backup)) }, supportingContent = { Text(stringResource(R.string.data_backup_desc)) },
                leadingContent = { Icon(Icons.Default.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            ListItem(selected = false, onClick = onRestoreData,
                headlineContent = { Text(stringResource(R.string.data_restore)) }, supportingContent = { Text(stringResource(R.string.data_restore_desc)) },
                leadingContent = { Icon(Icons.Default.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            ListItem(selected = false, onClick = onExportPlaylist,
                headlineContent = { Text(stringResource(R.string.data_export_playlist)) }, supportingContent = { Text(stringResource(R.string.data_export_playlist_desc)) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            ListItem(selected = false, onClick = onPermissionRequest,
                headlineContent = { Text(stringResource(R.string.data_permissions)) }, supportingContent = { Text(stringResource(R.string.data_permissions_desc)) },
                leadingContent = { Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
        }
        item {
            ListItem(selected = false, onClick = { viewModel.updateDatabase() },
                headlineContent = { Text(stringResource(R.string.database_refresh)) },
                supportingContent = {
                    val dateStr = if (lastUpdate > 0) {
                        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(lastUpdate))
                    } else {
                        stringResource(R.string.last_update_never)
                    }
                    val count = serverStats?.stations?.toString() ?: "…"
                    Text(stringResource(R.string.last_update_format, dateStr, count))
                },
                leadingContent = { Icon(Icons.Default.Radio, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.History, contentDescription = null) })
            Spacer(modifier = Modifier.height(16.dp))
        }
        item {
            Text(stringResource(R.string.settings_home_genres).uppercase(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.primary)
            ListItem(selected = false, onClick = { viewModel.setSettingsSubMenu("HomeGenres") },
                headlineContent = { Text(stringResource(R.string.settings_home_genres)) }, supportingContent = { Text(stringResource(R.string.settings_home_genres_desc)) },
                leadingContent = { Icon(Icons.Default.Home, contentDescription = null) },
                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) })
        }
        item {
            val updateState by viewModel.appUpdateState.collectAsState()
            Text(stringResource(R.string.settings_about).uppercase(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.primary)
            ListItem(selected = false,
                onClick = {
                    if (updateState is AppUpdateState.Available) viewModel.showAppUpdateDialog()
                    else viewModel.checkForAppUpdate()
                },
                headlineContent = { Text(stringResource(R.string.update_check)) },
                supportingContent = { Text(appUpdateSubtitle(updateState, viewModel.currentAppVersion)) },
                leadingContent = { Icon(Icons.Default.SystemUpdate, contentDescription = null) })
            val autoUpdateCheck by viewModel.autoUpdateCheckEnabled.collectAsState()
            ListItem(selected = false, onClick = { viewModel.toggleAutoUpdateCheck() },
                headlineContent = { Text(stringResource(R.string.update_auto_check)) },
                supportingContent = { Text(stringResource(R.string.update_auto_check_desc)) },
                leadingContent = { Icon(Icons.Default.History, contentDescription = null) },
                trailingContent = { Switch(checked = autoUpdateCheck, onCheckedChange = null) })
            Spacer(modifier = Modifier.height(16.dp))
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp), horizontalArrangement = Arrangement.Center) {
                Surface(colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)), shape = MaterialTheme.shapes.medium,
                    border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)), shape = MaterialTheme.shapes.medium)) {
                    Column(modifier = Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Radio, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("PURE RADIO TV", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.about_tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(stringResource(R.string.about_build_format, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(BuildConfig.BUILD_TIME)), BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvDefaultCategorySettings(viewModel: MainViewModel, currentCategory: NavigationItem, subMenuFocusRequester: FocusRequester) {
    val validCategories = listOf(
        NavigationItem.Home, NavigationItem.Popular, NavigationItem.Recent,
        NavigationItem.Genres, NavigationItem.Countries, NavigationItem.Favourites
    )
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }, modifier = Modifier.focusRequester(subMenuFocusRequester)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_startup_category), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        validCategories.forEach { category ->
            val descRes = when (category) {
                NavigationItem.Home -> R.string.category_desc_home
                NavigationItem.Popular -> R.string.category_desc_popular
                NavigationItem.Recent -> R.string.category_desc_recent
                NavigationItem.Genres -> R.string.category_desc_genres
                NavigationItem.Countries -> R.string.category_desc_countries
                NavigationItem.Favourites -> R.string.category_desc_favourites
                else -> null
            }
            item {
                ListItem(selected = currentCategory == category, onClick = { viewModel.setDefaultStartupCategory(category) },
                    headlineContent = { Text(stringResource(category.labelRes)) }, supportingContent = { descRes?.let { Text(stringResource(it)) } },
                    trailingContent = { if (currentCategory == category) Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvHomeGenresSettings(viewModel: MainViewModel, visibleGenres: Set<String>, filteredTags: List<Tag>, tagSearchQuery: String, genreSortMode: GenreSortMode, subMenuFocusRequester: FocusRequester) {
    var localTagSearchQuery by remember { mutableStateOf(tagSearchQuery) }
    LaunchedEffect(tagSearchQuery) { if (tagSearchQuery != localTagSearchQuery) localTagSearchQuery = tagSearchQuery }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }, modifier = Modifier.focusRequester(subMenuFocusRequester)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_personalize_home), style = MaterialTheme.typography.headlineMedium)
                Spacer(modifier = Modifier.weight(1f))
                Text(stringResource(R.string.sort_label), style = MaterialTheme.typography.labelLarge)
                GenreSortMode.entries.forEach { mode ->
                    Button(onClick = { viewModel.setGenreSortMode(mode) }, modifier = Modifier.padding(horizontal = 4.dp),
                        colors = if (genreSortMode == mode) ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) else ButtonDefaults.colors()
                    ) { Text(if (mode == GenreSortMode.Name) stringResource(R.string.sort_name) else stringResource(R.string.sort_count)) }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        item {
            OutlinedTextField(value = localTagSearchQuery, onValueChange = { viewModel.setTagSearchQuery(it); localTagSearchQuery = it }, label = { Text(stringResource(R.string.search_hint)) }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                colors = TextFieldDefaults.colors(focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface, focusedLabelColor = MaterialTheme.colorScheme.primary, unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
        }
        item { Text(stringResource(R.string.genres_section), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.primary) }
        items(filteredTags) { tag ->
            ListItem(selected = false, onClick = { viewModel.toggleGenreVisibility(tag.name) },
                headlineContent = { Text(tag.name.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }) },
                supportingContent = { Text(stringResource(R.string.stations_count, tag.stationcount)) },
                trailingContent = { Checkbox(checked = visibleGenres.contains(tag.name), onCheckedChange = null) })
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAutoUpdateSettings(viewModel: MainViewModel, autoUpdateInterval: Int, subMenuFocusRequester: FocusRequester) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_db_update_interval), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        listOf(
            0 to R.string.update_manual,
            12 to R.string.update_every_12h,
            24 to R.string.update_every_24h
        ).forEachIndexed { index, (hours, labelRes) ->
            item(key = hours) {
                ListItem(selected = autoUpdateInterval == hours, onClick = { viewModel.setAutoUpdateInterval(hours); viewModel.setSettingsSubMenu(null) },
                    modifier = if (index == 0) Modifier.focusRequester(subMenuFocusRequester) else Modifier,
                    headlineContent = { Text(stringResource(labelRes)) },
                    trailingContent = { if (autoUpdateInterval == hours) Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvScreensaverSettings(viewModel: MainViewModel, screensaverEnabled: Boolean, screensaverTimeout: Int, screensaverMode: ScreensaverMode, subMenuFocusRequester: FocusRequester) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_screensaver_prefs), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        item {
            ListItem(selected = false, onClick = { viewModel.toggleScreensaver(!screensaverEnabled) }, modifier = Modifier.focusRequester(subMenuFocusRequester),
                headlineContent = { Text(stringResource(R.string.screensaver_activate)) }, supportingContent = { Text(stringResource(R.string.screensaver_activate_desc)) },
                trailingContent = { Switch(checked = screensaverEnabled, onCheckedChange = null) })
        }
        item { Text(stringResource(R.string.screensaver_display_mode), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.primary) }
        listOf(
            ScreensaverMode.StationInfo to R.string.screensaver_mode_retro,
            ScreensaverMode.BlackScreen to R.string.screensaver_mode_black
        ).forEach { (mode, labelRes) ->
            item {
                ListItem(selected = screensaverMode == mode, onClick = { viewModel.setScreensaverMode(mode) },
                    headlineContent = { Text(stringResource(labelRes)) },
                    trailingContent = { if (screensaverMode == mode) Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            }
        }
        item { Text(stringResource(R.string.screensaver_idle_timeout), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.primary) }
        listOf(1, 5, 10, 20, 30).forEach { minutes ->
            item {
                ListItem(selected = screensaverTimeout == minutes, onClick = { viewModel.setScreensaverTimeout(minutes); viewModel.setSettingsSubMenu(null) },
                    headlineContent = { Text(stringResource(R.string.screensaver_minutes, minutes)) },
                    trailingContent = { if (screensaverTimeout == minutes) Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAppThemeSettings(viewModel: MainViewModel, appTheme: AppTheme, subMenuFocusRequester: FocusRequester) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }, modifier = Modifier.focusRequester(subMenuFocusRequester)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_application_theme), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        items(AppTheme.entries) { theme ->
            ListItem(selected = appTheme == theme, onClick = { viewModel.setAppTheme(theme) },
                headlineContent = { Text(stringResource(theme.labelRes)) }, supportingContent = { Text(stringResource(theme.descRes)) },
                trailingContent = { if (appTheme == theme) Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAppLanguageSettings(viewModel: MainViewModel, currentLang: AppLanguage, subMenuFocusRequester: FocusRequester) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 170.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { viewModel.setSettingsSubMenu(null) }, modifier = Modifier.focusRequester(subMenuFocusRequester)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back_desc)) }
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
        items(AppLanguage.entries) { lang ->
            ListItem(selected = currentLang == lang, onClick = { viewModel.setAppLanguage(lang) },
                headlineContent = { Text(lang.displayName) },
                trailingContent = { if (currentLang == lang) Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvSearchScreen(viewModel: MainViewModel, onLongClick: (Station) -> Unit = {}, onTagGroupLongClick: ((String) -> Unit)? = null) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val stations by viewModel.stations.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val searchMode by viewModel.searchMode.collectAsState()
    val tagSearchGroups by viewModel.tagSearchGroups.collectAsState()
    val selectedSearchTag by viewModel.selectedSearchTag.collectAsState()
    val selectedBitrates by viewModel.selectedBitrates.collectAsState()
    val hasMoreStations by viewModel.hasMoreStations.collectAsState()
    val searchFocusTrigger by viewModel.searchFocusTrigger.collectAsState()
    val searchFieldFocusRequester = remember { FocusRequester() }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val searchTriggered = remember { mutableIntStateOf(0) }
    var localSearchQuery by remember { mutableStateOf(searchQuery) }
    var isSearchFieldFocused by remember { mutableStateOf(false) }

    val prevSelectedSearchTag = remember { mutableStateOf(selectedSearchTag) }
    val isReturning = selectedSearchTag == null && prevSelectedSearchTag.value != null
    LaunchedEffect(selectedSearchTag) { prevSelectedSearchTag.value = selectedSearchTag }

    LaunchedEffect(searchQuery) { if (searchQuery != localSearchQuery) localSearchQuery = searchQuery }

    Column(modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = localSearchQuery, onValueChange = { viewModel.onSearchQueryChange(it); localSearchQuery = it }, label = { Text(stringResource(R.string.search_hint)) },
                modifier = Modifier.weight(1f).padding(bottom = 16.dp).focusRequester(searchFieldFocusRequester).onFocusChanged { isSearchFieldFocused = it.isFocused },
                singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searchTriggered.intValue++; viewModel.addToRecentSearches(localSearchQuery); keyboardController?.hide() }),
                colors = TextFieldDefaults.colors(focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface, focusedLabelColor = MaterialTheme.colorScheme.primary, unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent))
            Button(onClick = { viewModel.toggleSearchMode() }, modifier = Modifier.padding(bottom = 16.dp),
                colors = if (searchMode == SearchMode.Tag) ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) else ButtonDefaults.colors()
            ) { Text(if (searchMode == SearchMode.Tag) stringResource(R.string.search_mode_tag) else stringResource(R.string.search_mode_name)) }
        }
        if (isLoading) Text(stringResource(R.string.searching_for_waves), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
        TvBitrateFilters(selectedBitrates = selectedBitrates, onToggleFilter = { viewModel.toggleBitrateFilter(it) })
        Spacer(modifier = Modifier.height(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (stations.isEmpty() && localSearchQuery.isEmpty() && tagSearchGroups.isEmpty()) {
                if (recentSearches.isNotEmpty()) {
                    Column { Text(stringResource(R.string.recent_searches), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        LazyRow { items(recentSearches) { query ->
                            Button(onClick = { searchTriggered.intValue++; viewModel.onSearchQueryChange(query); keyboardController?.hide() }, modifier = Modifier.padding(end = 8.dp)) { Text(query) }
                        } }
                    }
                } else Text(stringResource(R.string.enter_search_query), modifier = Modifier.padding(top = 16.dp))
            } else if (searchMode == SearchMode.Tag && tagSearchGroups.isNotEmpty() && selectedSearchTag == null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(text = stringResource(R.string.found_stations_select_tag, stations.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(modifier = Modifier.weight(1f)) {
                        GenreGroupGrid(groups = tagSearchGroups, autoFocus = isReturning, onGroupClick = { viewModel.selectSearchTag(it) }, onGroupLongClick = onTagGroupLongClick)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (selectedSearchTag != null) {
                        Row(modifier = Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text = selectedSearchTag!!.lowercase().split(" ").joinToString(" ") { it.replaceFirstChar { char -> char.uppercase() } }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "(${stations.size} stations)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        StationGrid(stations = stations, viewModel = viewModel, autoFocus = selectedSearchTag != null, onLongClick = onLongClick, onLoadMore = if (hasMoreStations) {{ viewModel.loadMoreStations() }} else null)
                    }
                }
            }
        }
    }
}

@UnstableApi
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvScreensaver(viewModel: MainViewModel) {
    val currentStation by viewModel.currentStation.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val playbackTime by viewModel.playbackTime.collectAsState()
    val screensaverMode by viewModel.screensaverMode.collectAsState()
    val audioFormat by viewModel.audioFormat.collectAsState()
    val mediaMetadata by viewModel.mediaMetadata.collectAsState()
    val waveformType by viewModel.waveformType.collectAsState()
    val focusRequester = remember { FocusRequester() }

    val infiniteTransition = rememberInfiniteTransition(label = "Bouncing")
    val xOffset by infiniteTransition.animateFloat(initialValue = -0.2f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(15000, easing = LinearEasing), RepeatMode.Reverse), label = "x")
    val yOffset by infiniteTransition.animateFloat(initialValue = -0.2f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Reverse), label = "y")

    LaunchedEffect(Unit) { try { focusRequester.requestFocus() } catch (_: Exception) {} }

    Surface(modifier = Modifier.fillMaxSize().focusRequester(focusRequester).focusable().onKeyEvent { viewModel.resetScreensaverTimer(); true },
        colors = SurfaceDefaults.colors(containerColor = Color.Black)
    ) {
        if (screensaverMode == ScreensaverMode.StationInfo) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(modifier = Modifier.fillMaxWidth(0.8f).align(Alignment.Center).offset {
                    IntOffset(
                        x = (xOffset * 400).dp.roundToPx(),
                        y = (yOffset * 200).dp.roundToPx()
                    )
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    currentStation?.let { station ->
                        Box(contentAlignment = Alignment.Center) {
                            AsyncImage(
                                model = mediaMetadata?.artworkUri ?: MediaUtils.getStationArtworkUrl(station.favicon, null) ?: R.drawable.ic_radio_logo, 
                                contentDescription = null, 
                                modifier = Modifier.size(260.dp), 
                                contentScale = ContentScale.Fit,
                                error = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo),
                                placeholder = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo)
                            )
                            val code = station.countryCode?.trim()?.lowercase()
                            if (!code.isNullOrEmpty() && code.length == 2) {
                                AsyncImage(model = "https://flagcdn.com/w80/$code.png", contentDescription = null, modifier = Modifier.size(48.dp).align(Alignment.TopStart).offset(x = (-20).dp, y = (-10).dp), contentScale = ContentScale.Fit)
                            }
                        }
                        Spacer(modifier = Modifier.height(32.dp))
                        val technicalInfo = audioFormat?.let { format ->
                            listOfNotNull(
                                format.sampleMimeType?.removePrefix("audio/")?.uppercase()?.replace("MPEG", "MP3")?.replace("MP4A-LATM", "AAC") ?: station.codec.orEmpty().uppercase(),
                                if (format.bitrate > 0) "${format.bitrate / 1000}k" else "${station.bitrate}k",
                                if (format.sampleRate > 0) "${format.sampleRate / 1000}kHz" else "",
                                when (format.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; in 3..8 -> "${format.channelCount}ch"; else -> "" }
                            ).joinToString(" ")
                        } ?: "${station.bitrate}k"
                        Surface(shape = MaterialTheme.shapes.extraSmall, colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)), modifier = Modifier.padding(bottom = 8.dp)) {
                            Text(text = technicalInfo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                        val displayTitle = mediaMetadata?.let { 
                            if (!it.title.isNullOrEmpty()) it.title.toString()
                            else if (!it.displayTitle.isNullOrEmpty()) it.displayTitle.toString()
                            else null
                        } ?: station.name
                        Text(text = displayTitle, style = MaterialTheme.typography.displayMedium, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        if (!mediaMetadata?.artist.isNullOrEmpty()) {
                            Text(text = mediaMetadata?.artist.toString(), style = MaterialTheme.typography.headlineMedium, color = Color.Gray, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                        }
                        val timeStr = String.format(Locale.getDefault(), "%02d:%02d", (playbackTime / 1000) / 60, (playbackTime / 1000) % 60)
                        Text(text = stringResource(if (isPlaying) R.string.playing_state_format else R.string.paused_state_format, timeStr), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), modifier = Modifier.padding(top = 8.dp))
                        Spacer(modifier = Modifier.height(24.dp))
                        WaveformAnalyzer(isPlaying = isPlaying, type = waveformType)
                    }
                }
                Text(text = androidx.compose.ui.res.stringResource(R.string.press_any_key_to_return), style = MaterialTheme.typography.labelMedium, color = Color.Gray.copy(alpha = 0.5f), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp))
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvFilePicker(
    state: MainViewModel.FilePickerState,
    onNavigate: (File) -> Unit,
    onNavigateUp: () -> Unit,
    onSelected: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val folderIconColor = Color(0xFFFFCA28)
    Dialog(onDismissRequest = onDismiss) {
        Surface(modifier = Modifier.fillMaxWidth(0.85f).fillMaxHeight(0.85f), shape = MaterialTheme.shapes.large,
            colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
            border = androidx.tv.material3.Border(border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), shape = MaterialTheme.shapes.large)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
                    Icon(if (state.isExport) Icons.Default.CreateNewFolder else Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(if (state.isExport) stringResource(R.string.file_picker_backup) else stringResource(R.string.file_picker_restore), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(onClick = onDismiss) { Text(stringResource(R.string.file_picker_close)) }
                }
                Surface(colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)), shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(14.dp), tint = folderIconColor)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(state.currentPath, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    item {
                        ListItem(selected = false, onClick = onNavigateUp, headlineContent = { Text("..", fontWeight = FontWeight.Bold) }, supportingContent = { Text(stringResource(R.string.file_picker_parent_dir)) }, leadingContent = { Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = folderIconColor) })
                    }
                    items(state.files) { file ->
                        val isPlaylist = file.name.lowercase().let { it.endsWith(".m3u") || it.endsWith(".m3u8") || it.endsWith(".pls") || it.endsWith(".txt") }
                        ListItem(selected = false, onClick = { if (file.isDirectory) onNavigate(file) else onSelected(file) }, enabled = true,
                            headlineContent = { Text(file.name, fontWeight = if (file.isDirectory) FontWeight.Bold else FontWeight.Normal) },
                            leadingContent = { Icon(if (file.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = if (file.isDirectory) folderIconColor else if (isPlaylist) MaterialTheme.colorScheme.primary else Color.Gray) },
                            supportingContent = { if (file.isDirectory) Text(stringResource(R.string.folder_label)) else { val size = file.length(); Text(if (size > 1024 * 1024) "${size / (1024 * 1024)} MB" else "${size / 1024} KB") } }
                        )
                    }
                }
                if (state.isExport) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) { Text(stringResource(R.string.file_picker_file_label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary); Text(state.suggestedFileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) }
                            Button(onClick = { onSelected(File(state.currentPath, state.suggestedFileName)) }, colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(stringResource(R.string.file_picker_save_here)) }
                        }
                    }
                }
            }
        }
    }
}

@UnstableApi
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvNowPlayingBar(
    station: Station,
    isPlaying: Boolean,
    isFavorite: Boolean,
    playbackTime: Long,
    playbackDuration: Long,
    bufferedPosition: Long,
    isLive: Boolean,
    mediaMetadata: androidx.media3.common.MediaMetadata?,
    audioFormat: androidx.media3.common.Format?,
    waveformType: com.toxa.pureradio.ui.viewmodel.WaveformType,
    isDlnaConnected: Boolean,
    onTogglePlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCastClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(115.dp),
        colors = SurfaceDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.98f)
        ),
        shape = RectangleShape,
        border = androidx.tv.material3.Border(
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            shape = RectangleShape
        )
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.weight(1.5f), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.size(68.dp),
                    colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.15f))
                ) {
                    // No country flag fallback on the car display: stations without
                    // a logo must show the default app icon.
                    AsyncImage(
                        model = mediaMetadata?.artworkUri ?: MediaUtils.getStationArtworkUrl(station.favicon, null) ?: R.drawable.ic_radio_logo,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                        contentScale = ContentScale.Fit,
                        error = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo),
                        placeholder = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo)
                    )
                }
                Spacer(modifier = Modifier.width(20.dp))
                Column {
                    val technicalInfo = audioFormat?.let { format ->
                        listOfNotNull(
                            format.sampleMimeType?.removePrefix("audio/")?.uppercase()?.replace("MPEG", "MP3")?.replace("MP4A-LATM", "AAC") ?: station.codec.orEmpty().uppercase(),
                            if (format.bitrate > 0) "${format.bitrate / 1000}k" else "${station.bitrate}k",
                            if (format.sampleRate > 0) "${format.sampleRate / 1000}kHz" else ""
                        ).joinToString(" ")
                    } ?: "${station.bitrate}k"
                    
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = technicalInfo,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    val displayTitle = if (!mediaMetadata?.title.isNullOrEmpty()) mediaMetadata?.title.toString() else station.name
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = station.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val timeStr = String.format(Locale.getDefault(), "%02d:%02d", (playbackTime / 1000) / 60, (playbackTime / 1000) % 60)
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(end = 24.dp)
                )
                
                TvPlayerButton(icon = Icons.Default.SkipPrevious, onClick = onPrevious)
                TvPlayerButton(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    onClick = onTogglePlay,
                    isPrimary = true
                )
                TvPlayerButton(icon = Icons.Default.SkipNext, onClick = onNext)
                
                Spacer(modifier = Modifier.width(16.dp))
                
                TvPlayerButton(
                    icon = if (isDlnaConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                    onClick = onCastClick,
                    tint = if (isDlnaConnected) MaterialTheme.colorScheme.primary else null
                )
                TvPlayerButton(
                    icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    onClick = onToggleFavorite,
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else null
                )
            }
            
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                WaveformAnalyzer(isPlaying = isPlaying, type = waveformType)
            }
        }
        if (isLive && !isDlnaConnected) {
            val progress = (bufferedPosition.toFloat() / com.toxa.pureradio.ui.viewmodel.MainViewModel.MAX_BUFFER_MS).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                trackColor = Color.Transparent
            )
        } else if (playbackDuration > 0) {
            LinearProgressIndicator(
                progress = { playbackTime.toFloat() / playbackDuration.toFloat() },
                modifier = Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPlayerButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    isPrimary: Boolean = false,
    tint: Color? = null
) {
    Card(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 6.dp),
        scale = CardDefaults.scale(focusedScale = 1.2f),
        colors = CardDefaults.colors(
            containerColor = if (isPrimary) MaterialTheme.colorScheme.primary 
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            contentColor = if (isPrimary) MaterialTheme.colorScheme.onPrimary 
                          else MaterialTheme.colorScheme.onSurface
        ),
        glow = CardDefaults.glow(focusedGlow = Glow(
            elevationColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
            elevation = 10.dp
        ))
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.padding(if (isPrimary) 12.dp else 10.dp).size(if (isPrimary) 32.dp else 26.dp),
            tint = tint ?: androidx.compose.ui.graphics.Color.Unspecified
        )
    }
}

@Composable
fun SplashScreen() {
    val isPreview = LocalInspectionMode.current
    val iconAlpha = remember { androidx.compose.animation.core.Animatable(if (isPreview) 1f else 0f) }
    val iconScale = remember { androidx.compose.animation.core.Animatable(if (isPreview) 1f else 0.4f) }
    val glowAlpha = remember { androidx.compose.animation.core.Animatable(if (isPreview) 1f else 0f) }
    val titleAlpha = remember { androidx.compose.animation.core.Animatable(if (isPreview) 1f else 0f) }
    val titleScale = remember { androidx.compose.animation.core.Animatable(if (isPreview) 1f else 0.8f) }
    
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2000), RepeatMode.Reverse),
        label = "pulse"
    )

    LaunchedEffect(Unit) {
        launch {
            iconAlpha.animateTo(1f, animationSpec = tween(800, easing = LinearEasing))
        }
        launch {
            iconScale.animateTo(1f, animationSpec = tween(1000, easing = FastOutLinearInEasing))
        }
        launch {
            delay(400)
            glowAlpha.animateTo(1f, animationSpec = tween(1200))
        }
        launch {
            delay(600)
            titleAlpha.animateTo(1f, animationSpec = tween(800))
            titleScale.animateTo(1f, animationSpec = tween(800, easing = FastOutLinearInEasing))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0D1120),
                        Color(0xFF040714)
                    ),
                    center = androidx.compose.ui.geometry.Offset.Infinite,
                    radius = 1500f
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Retro Grain/Noise Overlay
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.03f }) {
            val random = java.util.Random()
            for (i in 0..1000) {
                drawCircle(
                    color = Color.White,
                    radius = 1.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(
                        random.nextFloat() * size.width,
                        random.nextFloat() * size.height
                    )
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                // Pulsating Background Glow
                Box(
                    modifier = Modifier
                        .size(300.dp)
                        .graphicsLayer { 
                            alpha = glowAlpha.value * pulseGlow * 0.4f
                            scaleX = iconScale.value * 1.2f
                            scaleY = iconScale.value * 1.2f
                        }
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Icon(
                    painter = androidx.compose.ui.res.painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = "Pure Radio",
                    modifier = Modifier
                        .size(260.dp)
                        .graphicsLayer { 
                            alpha = iconAlpha.value
                            scaleX = iconScale.value
                            scaleY = iconScale.value
                        },
                    tint = Color.Unspecified
                )
            }
            
            Spacer(modifier = Modifier.height(40.dp))
            
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer { 
                    alpha = titleAlpha.value
                    scaleX = titleScale.value
                    scaleY = titleScale.value
                }
            ) {
                Text(
                    text = "PURE RADIO",
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    letterSpacing = 8.sp,
                    modifier = Modifier.graphicsLayer {
                        shadowElevation = 10f
                    }
                )
                
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp)
                        )
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(R.string.splash_tagline).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p", showBackground = true)
@Composable
fun SplashScreenPreview() {
    MaterialTheme {
        SplashScreen()
    }
}

@Composable
fun GenreGroupCard(group: GenreGroup, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val isTv = (context as? MainActivity)?.isTv() == true
    if (isTv) TvGenreGroupCard(group, onClick, modifier, onLongClick)
    else PhoneGenreGroupCard(group, onClick, onLongClick)
}

@Composable
fun GenreGroupCardContent(group: GenreGroup) {
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(model = MediaUtils.getGenreImageUrl(group.genreName), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.4f)
        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
        Column(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(text = group.genreName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(4.dp))
            Surface(shape = MaterialTheme.shapes.extraSmall, colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.2f))) {
                Text(text = group.countCaption(), style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
fun StationCard(station: Station, isFavorite: Boolean, isCurrent: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit, onLongClick: () -> Unit = {}) {
    val context = LocalContext.current
    val isTv = (context as? MainActivity)?.isTv() == true
    if (isTv) TvStationCard(station, isFavorite, isCurrent, modifier, onClick, onLongClick)
    else PhoneStationCard(station, isFavorite, isCurrent, onClick, onLongClick)
}

@Composable
fun StationCardContent(station: Station, isFavorite: Boolean, isCurrent: Boolean) {
    Column(modifier = Modifier.padding(12.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Box(contentAlignment = Alignment.Center) {
            Surface(shape = MaterialTheme.shapes.small, modifier = Modifier.size(80.dp), colors = SurfaceDefaults.colors(containerColor = Color.White.copy(alpha = 0.05f))) {
                AsyncImage(model = MediaUtils.getStationArtworkUrl(station.favicon, null) ?: R.drawable.ic_radio_logo, contentDescription = null, modifier = Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit, error = coil.compose.rememberAsyncImagePainter(R.drawable.ic_radio_logo))
            }
            val code = station.countryCode?.trim()?.lowercase()
            if (!code.isNullOrEmpty() && code.length == 2) {
                AsyncImage(model = "https://flagcdn.com/w40/$code.png", contentDescription = null, modifier = Modifier.size(24.dp).align(Alignment.TopStart).padding(4.dp), contentScale = ContentScale.Fit)
            }
            if (isFavorite) Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(20.dp).align(Alignment.TopEnd).padding(4.dp), tint = MaterialTheme.colorScheme.primary)
            if (isCurrent) Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(24.dp).align(Alignment.BottomEnd).padding(4.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(text = station.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = station.votes.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

fun getGenreColor(genre: String): Color = MediaUtils.getGenreColor(genre)

fun getGenreImageUrl(genre: String): String = MediaUtils.getGenreImageUrl(genre)

