package com.glass.player.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.glass.player.util.Song
import com.glass.player.ui.components.*
import com.glass.player.ui.theme.*
import com.glass.player.viewmodel.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.HazeMaterials
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.rememberLiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import android.widget.Toast

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onRequestPermission: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val liquidState = rememberLiquidState()
    val hazeState = remember { HazeState() }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    
    var screenHeightPx by remember { mutableFloatStateOf(1f) }
    val peekHeightPx = remember(density) { with(density) { 96.dp.toPx() } }

    val titleColor by animateColorAsState(
        targetValue = state.extractedPalette?.accent ?: Color.White,
        animationSpec = tween(300),
        label = "title_color"
    )

    // Multi-select state
    var selectedSongIds by remember { mutableStateOf(emptySet<Long>()) }
    val isSelectionMode = selectedSongIds.isNotEmpty()
    
    val tabs = remember { listOf(LibraryTab.SONGS, LibraryTab.FAVORITES, LibraryTab.PLAYLISTS) }
    val pagerState = rememberPagerState(initialPage = tabs.indexOf(state.activeTab)) { tabs.size }

    // Song adding mode (when in a playlist)
    var isAddingToPlaylist by remember { mutableStateOf(false) }

    var showPlaylistPickerDialog by remember { mutableStateOf(false) }

    val scaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.Hidden,
            skipHiddenState = false
        )
    )

    // Sync sheet state with ViewModel state - Robust Sync
    LaunchedEffect(state.isExpanded, state.currentSong == null) {
        if (state.isExpanded) {
            scaffoldState.bottomSheetState.expand()
        } else if (state.currentSong != null) {
            scaffoldState.bottomSheetState.partialExpand()
        } else {
            scaffoldState.bottomSheetState.hide()
        }
    }

    // Monitor internal sheet state and sync BACK to ViewModel
    LaunchedEffect(scaffoldState.bottomSheetState.currentValue) {
        val isSheetExpanded = scaffoldState.bottomSheetState.currentValue == SheetValue.Expanded
        if (state.isExpanded != isSheetExpanded) {
            viewModel.setExpanded(isSheetExpanded)
        }
    }

    // ── Back Button Handling ───────────────────────────────────────────
    BackHandler {
        when {
            isAddingToPlaylist -> {
                isAddingToPlaylist = false
                selectedSongIds = emptySet()
            }
            isSelectionMode -> selectedSongIds = emptySet()
            state.isSettingsOpen -> viewModel.toggleSettings()
            state.isExpanded -> viewModel.setExpanded(false)
            state.openPlaylistId != null -> viewModel.openPlaylist(null)
            state.activeTab != LibraryTab.SONGS -> {
                scope.launch { pagerState.animateScrollToPage(0) }
            }
            else -> {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastBackPressTime < 2000) {
                    (context as? android.app.Activity)?.finish()
                } else {
                    lastBackPressTime = currentTime
                    Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Calculate real-time drag progress for blur sync
    val dragProgress by remember {
        derivedStateOf {
            val offset = try { scaffoldState.bottomSheetState.requireOffset() } catch (_: Exception) { screenHeightPx }
            val maxOffset = screenHeightPx - peekHeightPx
            if (maxOffset > 0) (1f - (offset / maxOffset)).coerceIn(0f, 1f) else 0f
        }
    }

    // Dynamic atmospheric tint based on the current song's accent color
    val atmosphericTintColor = remember(titleColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(titleColor.toArgb(), hsv)
        hsv[2] *= 0.55f // Reduce brightness by ~45%
        Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = 0.45f)
    }

    val darkPaletteBackground = remember(titleColor) {
        titleColor.copy(alpha = 1f).let {
            Color(
                red = it.red * 0.15f,
                green = it.green * 0.15f,
                blue = it.blue * 0.15f,
                alpha = 1f
            )
        }
    }

    Box(modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { screenHeightPx = it.size.height.toFloat() }
    ) {
        // Group Layer 1 (Blur) and Layer 2 (Tint) inside a Haze source container
        // This allows the Glass Card (Layer 3) to sample BOTH through hazeEffect
        Box(modifier = Modifier.fillMaxSize().haze(hazeState)) {
            BlurredWallpaperBackground(
                wallpaperBitmap = state.wallpaperBitmap,
                colorTint       = state.extractedPalette?.accentSurface ?: Color.Transparent,
                modifier        = Modifier
                    .fillMaxSize()
                    .blur(
                        radius = (dragProgress * 25f).dp,
                        edgeTreatment = BlurredEdgeTreatment.Unbounded
                    )
                    .liquefiable(liquidState),
            )

            // Layer 2: Colored atmospheric tint overlay (fades in as sheet expands)
            if (dragProgress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(dragProgress)
                        .background(atmosphericTintColor)
                )
            }
        }

        // Dim overlay as the sheet expands to make the player card stand out
        if (dragProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(dragProgress * 0.3f)
                    .background(Color.Black)
            )
        }

        AnimatedContent(
            targetState = state.isSettingsOpen,
            transitionSpec = {
                if (targetState) {
                    (fadeIn(tween(400)) + slideInHorizontally { it }).togetherWith(
                        fadeOut(tween(400)) + slideOutHorizontally { -it / 2 }
                    )
                } else {
                    (fadeIn(tween(400)) + slideInHorizontally { -it / 2 }).togetherWith(
                        fadeOut(tween(400)) + slideOutHorizontally { it }
                    )
                }
            },
            label = "settings_transition"
        ) { isSettingsOpen ->
            if (isSettingsOpen) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = viewModel::toggleSettings,
                    accentColor = state.accentColor,
                    liquidState = liquidState
                )
            } else {
                BottomSheetScaffold(
                    scaffoldState = scaffoldState,
                    sheetPeekHeight = if (isAddingToPlaylist) 0.dp else if (isSelectionMode || state.currentSong != null) 96.dp else 0.dp,
                    sheetContainerColor = Color.Transparent,
                    sheetContentColor = Color.White,
                    sheetShadowElevation = 0.dp,
                    sheetDragHandle = null,
                    sheetSwipeEnabled = !isSelectionMode,
                    containerColor = Color.Transparent,
                    modifier = Modifier,
                    sheetContent = {
                        Box(modifier = Modifier.fillMaxSize()) {
                            // The MiniPlayer or Selection Bar (fades out as we expand)
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .alpha(1f - (dragProgress * 4f).coerceIn(0f, 1f))
                            ) {
                                AnimatedContent(
                                    targetState = if (isSelectionMode && !isAddingToPlaylist) 1 else if (state.currentSong != null && !isAddingToPlaylist) 0 else -1,
                                    transitionSpec = {
                                        (fadeIn(tween(400)) + slideInVertically { it / 2 }).togetherWith(
                                            fadeOut(tween(400)) + slideOutVertically { it / 2 }
                                        )
                                    },
                                    label = "bottom_bar_switch"
                                ) { mode ->
                                    when (mode) {
                                        1 -> {
                                            val isPlaylistView = state.activeTab == LibraryTab.PLAYLISTS && state.openPlaylistId != null
                                            SelectionActionBar(
                                                accentColor = state.accentColor,
                                                liquidState = liquidState,
                                                onAddToPlaylist = { showPlaylistPickerDialog = true },
                                                onShare = { /* TODO */ },
                                                onDelete = {
                                                    val songsToDelete = state.allSongs.filter { it.id in selectedSongIds }
                                                    songsToDelete.forEach { viewModel.deleteSong(it) }
                                                    selectedSongIds = emptySet()
                                                },
                                                showDelete = !isPlaylistView,
                                                onRemoveFromPlaylist = if (isPlaylistView) {
                                                    state.openPlaylistId?.let { playlistId ->
                                                        {
                                                            viewModel.removeSongsFromPlaylist(playlistId, selectedSongIds.toList())
                                                            selectedSongIds = emptySet()
                                                        }
                                                    }
                                                } else null
                                            )
                                        }
                                        0 -> {
                                            MiniPlayerBar(
                                                state = state,
                                                liquidState = liquidState,
                                                hazeState = hazeState,
                                                titleColor = titleColor,
                                                onPlay = viewModel::togglePlayPause,
                                                onExpand = { scope.launch { scaffoldState.bottomSheetState.expand() } },
                                            )
                                        }
                                        else -> Spacer(Modifier.height(96.dp))
                                    }
                                }
                            }

                            // The Full Player Content (fades in)
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .alpha((dragProgress * 2f - 0.5f).coerceIn(0f, 1f))
                            ) {
                                FullPlayerContent(
                                    state = state,
                                    liquidState = liquidState,
                                    hazeState = hazeState,
                                    titleColor = titleColor,
                                    atmosphericTintColor = atmosphericTintColor,
                                    onPlay = viewModel::togglePlayPause,
                                    onNext = viewModel::skipNext,
                                    onPrev = viewModel::skipPrevious,
                                    onSeek = viewModel::seekTo,
                                    onShuffle = viewModel::toggleShuffle,
                                    onRepeat = viewModel::cycleRepeat,
                                    onFavorite = { song: Song -> viewModel.toggleFavorite(song) },
                                    onCollapse = { viewModel.setExpanded(false) },
                                    onUpdateSong = viewModel::updateSongMetadata,
                                    onDeleteSong = { song: Song ->
                                        viewModel.deleteSong(song)
                                        viewModel.setExpanded(false)
                                    },
                                    onAddToPlaylist = { song: Song ->
                                        selectedSongIds = setOf(song.id)
                                        showPlaylistPickerDialog = true
                                    }
                                )
                            }
                        }
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(darkPaletteBackground.copy(alpha = 1f - dragProgress))
                            .statusBarsPadding()
                    ) {
                        var isSearchActive by remember { mutableStateOf(false) }
                        var isHeaderVisible by remember { mutableStateOf(true) }

                        // 1. Header Area (Fixed at top, but content within collapses)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 0.dp),
                            color = darkPaletteBackground,
                            shape = RoundedCornerShape(20.dp),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                LibraryHeader(
                                    isVisible = isHeaderVisible,
                                    isSearchActive = isSearchActive,
                                    onSearchToggle = { isSearchActive = !isSearchActive; if (!isSearchActive) viewModel.setSearchQuery("") },
                                    searchQuery = state.searchQuery,
                                    onSearchQueryChange = viewModel::setSearchQuery,
                                    onSettings = viewModel::toggleSettings,
                                    onSort = viewModel::setSortMode,
                                    sortMode = state.sortMode,
                                    accentColor = state.accentColor,
                                    containerColor = darkPaletteBackground,
                                    isAddingToPlaylist = isAddingToPlaylist,
                                    liquidState = liquidState
                                )

                                if (!isAddingToPlaylist) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 0.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LibraryTabItem(
                                            label = "Songs",
                                            icon = Icons.Rounded.MusicNote,
                                            isSelected = state.activeTab == LibraryTab.SONGS,
                                            accentColor = state.accentColor,
                                            onClick = { scope.launch { pagerState.animateScrollToPage(0) } }
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        LibraryTabItem(
                                            label = "Favorites",
                                            icon = Icons.Rounded.Favorite,
                                            isSelected = state.activeTab == LibraryTab.FAVORITES,
                                            accentColor = state.accentColor,
                                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } }
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        LibraryTabItem(
                                            label = if (state.openPlaylistId != null) {
                                                remember(state.openPlaylistId, state.playlists) {
                                                    state.playlists.find { it.id == state.openPlaylistId }?.name ?: "Playlist"
                                                }
                                            } else "Playlists",
                                            icon = if (state.openPlaylistId != null) Icons.AutoMirrored.Rounded.ArrowBack else Icons.AutoMirrored.Rounded.PlaylistPlay,
                                            isSelected = state.activeTab == LibraryTab.PLAYLISTS,
                                            accentColor = state.accentColor,
                                            onClick = {
                                                if (state.openPlaylistId != null) {
                                                    viewModel.openPlaylist(null)
                                                } else {
                                                    scope.launch { pagerState.animateScrollToPage(2) }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Content Area (Below Header)
                        SongListScreen(
                            state = state,
                            modifier = Modifier.weight(1f),
                            selectedSongIds = selectedSongIds,
                            isAddingToPlaylist = isAddingToPlaylist,
                            tabs = tabs,
                            pagerState = pagerState,
                            onSelectionToggle = { song: Song ->
                                selectedSongIds = if (selectedSongIds.contains(song.id)) {
                                    selectedSongIds - song.id
                                } else {
                                    selectedSongIds + song.id
                                }
                            },
                            onSelect = { index: Int, list: List<Song> ->
                                if (isSelectionMode || isAddingToPlaylist) {
                                    val song = list[index]
                                    selectedSongIds = if (selectedSongIds.contains(song.id)) {
                                        selectedSongIds - song.id
                                    } else {
                                        selectedSongIds + song.id
                                    }
                                } else {
                                    viewModel.selectSong(index, list)
                                    scope.launch { scaffoldState.bottomSheetState.expand() }
                                }
                            },
                            onDelete = viewModel::deleteSong,
                            onRename = viewModel::renameSong,
                            onRequestPermission = onRequestPermission,
                            onAddSongsClick = { isAddingToPlaylist = true; selectedSongIds = emptySet() },
                            viewModel = viewModel,
                            onClearSelection = { selectedSongIds = emptySet() },
                            liquidState = liquidState,
                            bottomPadding = padding.calculateBottomPadding(),
                            onHeaderVisibleChange = { isHeaderVisible = it }
                        )

                        if (isAddingToPlaylist) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(bottom = 32.dp)
                                    .navigationBarsPadding()
                            ) {
                                GlassIconButton(
                                    onClick = {
                                        val songsToAdd = state.allSongs.filter { it.id in selectedSongIds }
                                        state.openPlaylistId?.let { viewModel.addSongsToPlaylist(it, songsToAdd) }
                                        isAddingToPlaylist = false
                                        selectedSongIds = emptySet()
                                    },
                                    size = 64.dp,
                                    shape = CircleShape,
                                    prominent = false,
                                    accentColor = state.accentColor,
                                    liquidState = liquidState
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Confirm", tint = state.accentColor, modifier = Modifier.size(32.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistPickerDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showPlaylistPickerDialog = false }) {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .heightIn(max = 400.dp),
                isOpaque = true,
                containerColor = state.extractedPalette?.dominant ?: state.accentColor,
                accentTint = Color.White.copy(alpha = 0.15f),
                liquidState = liquidState
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text("Add to Playlist", style = GlassTypography.titleLarge, color = Color.White)
                    Spacer(Modifier.height(16.dp))
                    
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(state.playlists) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val songsToAdd = state.allSongs.filter { it.id in selectedSongIds }
                                        viewModel.addSongsToPlaylist(playlist.id, songsToAdd)
                                        selectedSongIds = emptySet()
                                        showPlaylistPickerDialog = false
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.1f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (playlist.coverUri != null) {
                                        AsyncImage(model = playlist.coverUri, contentDescription = null, contentScale = ContentScale.Crop)
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
                                    }
                                }
                                Spacer(Modifier.width(16.dp))
                                Text(playlist.name, color = Color.White, style = GlassTypography.bodyLarge)
                            }
                            GlassDivider(accentColor = Color.White.copy(alpha = 0.1f))
                        }
                    }
                    
                    TextButton(onClick = { showPlaylistPickerDialog = false }, modifier = Modifier.align(Alignment.End)) {
                        Text("Close", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun FullPlayerContent(
    state: PlayerUiState,
    liquidState: LiquidState,
    hazeState: HazeState,
    titleColor: Color,
    atmosphericTintColor: Color,
    onPlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Float) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onFavorite: (Song) -> Unit,
    onCollapse: () -> Unit,
    onUpdateSong: (Song, String, Uri?) -> Unit,
    onDeleteSong: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
) {
    val accent = state.accentColor
    val song   = state.currentSong
    val dominant = state.extractedPalette?.dominant ?: accent

    var isEditMode by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var editedTitle by remember { mutableStateOf(song?.title ?: "") }
    var editedArtUri by remember { mutableStateOf(song?.albumArtUri) }

    LaunchedEffect(song?.id) {
        isEditMode = false
        showMoreMenu = false
        editedTitle = song?.title ?: ""
        editedArtUri = song?.albumArtUri
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? -> if (uri != null) editedArtUri = uri }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(onClick = {
                isEditMode = false
                showMoreMenu = false
                onCollapse()
            }, size = 40.dp, shape = CircleShape) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Collapse", tint = GlassColors.textPrimary, modifier = Modifier.size(22.dp))
            }
            
            Box(contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !showMoreMenu,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    Text(text = "NOW PLAYING", style = GlassTypography.labelSmall, letterSpacing = 2.sp)
                }
                
                androidx.compose.animation.AnimatedVisibility(
                    visible = showMoreMenu,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassIconButton(
                            onClick = { 
                                isEditMode = true
                                showMoreMenu = false
                            }, 
                            size = 40.dp, shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = GlassColors.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        GlassIconButton(
                            onClick = { 
                                song?.let { onAddToPlaylist(it) }
                                showMoreMenu = false
                            }, 
                            size = 40.dp, shape = CircleShape
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to Playlist", tint = GlassColors.textPrimary, modifier = Modifier.size(20.dp))
                        }
                        GlassIconButton(
                            onClick = { 
                                song?.let { onDeleteSong(it) }
                                showMoreMenu = false
                            }, 
                            size = 40.dp, shape = CircleShape, containerTint = Color.Red.copy(alpha = 0.2f)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color.Red, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            GlassIconButton(
                onClick = {
                    if (isEditMode) {
                        song?.let { onUpdateSong(it, editedTitle, editedArtUri) }
                        isEditMode = false
                    } else {
                        showMoreMenu = !showMoreMenu
                    }
                }, 
                size = 40.dp, shape = CircleShape
            ) {
                Icon(
                    imageVector = if (isEditMode) Icons.Rounded.Check else if (showMoreMenu) Icons.Rounded.Close else Icons.Rounded.MoreVert, 
                    contentDescription = "More", 
                    tint = GlassColors.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth().weight(1f),
            elevation = 0.dp,
            accentTint = Color.White.copy(alpha = 0.08f),
            liquidState = liquidState,
            hazeState = hazeState
        ) {
            Box(Modifier.fillMaxSize()) {
                // Layer 1: Tint layer inside the card
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(28.dp))
                        .background(atmosphericTintColor.copy(alpha = 0.30f))
                )

                Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                    AnimatedContent(
                        targetState = song?.id,
                        transitionSpec = {
                            (fadeIn(tween(500)) + scaleIn(initialScale = 0.96f, animationSpec = tween(500)))
                                .togetherWith(fadeOut(tween(500)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "song_transition"
                    ) { songId ->
                        val currentDisplaySong = remember(songId, state.playbackQueue) { state.playbackQueue.find { it.id == songId } }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(contentAlignment = Alignment.Center) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(LocalContext.current)
                                        .data(if (isEditMode) editedArtUri else currentDisplaySong?.albumArtUri)
                                        .crossfade(true)
                                        .error(com.glass.player.R.drawable.default_album_cover)
                                        .build(),
                                    contentDescription = currentDisplaySong?.album,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(300.dp).clip(RoundedCornerShape(28.dp)).shadow(elevation = 20.dp, shape = RoundedCornerShape(28.dp), clip = false),
                                )
                                if (isEditMode) {
                                    GlassIconButton(onClick = { launcher.launch("image/*") }, size = 56.dp, prominent = true, accentColor = accent, containerTint = dominant, modifier = Modifier.align(Alignment.Center), hazeState = hazeState) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Image", tint = Color.White, modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(32.dp))
                            if (isEditMode) {
                                BasicTextField(
                                    value = editedTitle, onValueChange = { editedTitle = it },
                                    textStyle = GlassTypography.titleLarge.copy(fontSize = 24.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = titleColor),
                                    cursorBrush = SolidColor(titleColor), singleLine = true,
                                    modifier = Modifier.fillMaxWidth().drawBehind {
                                        val strokeWidth = 1.dp.toPx(); val y = size.height - strokeWidth / 2
                                        drawLine(color = titleColor.copy(alpha = 0.3f), start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = strokeWidth)
                                    }
                                )
                            } else {
                                Text(text = currentDisplaySong?.title ?: "Select a song", style = GlassTypography.titleLarge.copy(fontSize = 24.sp, color = titleColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(text = currentDisplaySong?.artist ?: "—", style = GlassTypography.bodyMedium.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            val isFav = song?.isFavorite == true
                            val heartScale by animateFloatAsState(targetValue = if (isFav) 1.2f else 1.0f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "heart_scale")
                            IconButton(onClick = { song?.let { onFavorite(it) } }, modifier = Modifier.size(40.dp)) {
                                Icon(imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = "Favorite", tint = if (isFav) accent else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp).graphicsLayer { scaleX = heartScale; scaleY = heartScale })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        GlassProgressSlider(progress = state.progressFraction, accentColor = accent, onSeek = onSeek)
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(text = state.currentPositionMs.toTimeString(), style = GlassTypography.timeCode)
                            Text(text = state.durationMs.toTimeString(), style = GlassTypography.timeCode)
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        PlayerControlIconButton(onClick = onShuffle, size = 46.dp, accentColor = titleColor, prominent = state.shuffleEnabled) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = if (state.shuffleEnabled) Color.White else GlassColors.textSecondary, modifier = Modifier.size(20.dp))
                        }
                        PlayerControlIconButton(onClick = onPrev, size = 56.dp, accentColor = titleColor) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = GlassColors.textPrimary, modifier = Modifier.size(28.dp))
                        }
                        PlayPauseButton(isPlaying = state.isPlaying, accentColor = titleColor, onClick = onPlay)
                        PlayerControlIconButton(onClick = onNext, size = 56.dp, accentColor = titleColor) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = GlassColors.textPrimary, modifier = Modifier.size(28.dp))
                        }
                        PlayerControlIconButton(onClick = onRepeat, size = 46.dp, accentColor = titleColor, prominent = state.repeatMode != Player.REPEAT_MODE_OFF) {
                            Icon(imageVector = when (state.repeatMode) { Player.REPEAT_MODE_ONE -> Icons.Rounded.RepeatOne; else -> Icons.Rounded.Repeat }, contentDescription = "Repeat", tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) Color.White else GlassColors.textSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, accentColor: Color, onClick: () -> Unit, liquidState: LiquidState? = null) {
    PlayerControlIconButton(onClick = onClick, size = 68.dp, prominent = true, accentColor = accentColor, liquidState = liquidState) {
        AnimatedContent(targetState = isPlaying, transitionSpec = { (scaleIn(spring(Spring.DampingRatioMediumBouncy)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) }, label = "play_pause_icon") { playing ->
            Icon(imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = Color.White, modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
private fun PlayerControlIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    prominent: Boolean = false,
    accentColor: Color = GlassColors.accentDefault,
    shape: Shape = CircleShape,
    liquidState: LiquidState? = null,
    hazeState: HazeState? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "button_scale"
    )

    val containerModifier = if (liquidState != null) {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .liquid(liquidState) {
                this.shape = shape
                // Exact matching with GlassCard logic for seamless integration
                this.tint = if (prominent) accentColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.005f)
                this.refraction = 0f
                this.curve = 0f
                this.dispersion = 0f
                this.edge = 0f
                this.frost = 25.dp // Matching card's frost depth exactly
            }
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    } else if (hazeState != null) {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(if (prominent) accentColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    } else {
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (prominent) accentColor.copy(alpha = 0.7f) else Color.Transparent, shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    }

    Box(
        modifier = containerModifier
            .combinedClickable(
                onClick = onClick,
                interactionSource = interactionSource,
                indication = ripple(color = Color.White)
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun SelectionActionBar(accentColor: Color, liquidState: LiquidState, onAddToPlaylist: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit, showDelete: Boolean = true, onRemoveFromPlaylist: (() -> Unit)? = null) {
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .liquid(liquidState) {
                    shape = RoundedCornerShape(GlassShapes.miniPlayerRadius)
                    tint = Color.White.copy(alpha = 0.04f)
                    frost = 10.dp
                }
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(GlassShapes.miniPlayerRadius)
                )
        )
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(onClick = onAddToPlaylist, size = 40.dp, accentColor = accentColor, liquidState = liquidState) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to playlist", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (onRemoveFromPlaylist != null) {
                GlassIconButton(onClick = onRemoveFromPlaylist, size = 40.dp, accentColor = accentColor, liquidState = liquidState) {
                    Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Remove from playlist", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            GlassIconButton(onClick = onShare, size = 40.dp, accentColor = accentColor, liquidState = liquidState) {
                Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (showDelete) {
                GlassIconButton(onClick = onDelete, size = 40.dp, accentColor = Color.Red, prominent = true, liquidState = liquidState) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
fun MiniPlayerBar(state: PlayerUiState, liquidState: LiquidState, hazeState: HazeState, titleColor: Color, onPlay: () -> Unit, onExpand: () -> Unit) {
    val accent = state.accentColor
    val song   = state.currentSong ?: return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .clickable(onClick = onExpand)
            .liquid(liquidState) {
                this.shape = RoundedCornerShape(GlassShapes.miniPlayerRadius)
                this.tint = Color.White.copy(alpha = 0.05f)
                this.frost = 14.dp
                this.edge = 0f
            }
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.1f),
                shape = RoundedCornerShape(GlassShapes.miniPlayerRadius)
            )
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            AsyncImage(
                model = song.albumArtUri,
                contentDescription = null,
                error = painterResource(com.glass.player.R.drawable.default_album_cover),
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(GlassColors.surfaceMid)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = song.title, style = GlassTypography.titleMedium.copy(color = titleColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text = song.artist, style = GlassTypography.bodyMedium, maxLines = 1)
            }
            GlassEqualizer(isPlaying = state.isPlaying, accentColor = accent, modifier = Modifier.padding(horizontal = 8.dp))
            PlayerControlIconButton(
                onClick = onPlay,
                size = 42.dp,
                prominent = true,
                accentColor = accent,
                shape = CircleShape,
                liquidState = liquidState
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth(state.progressFraction).height(2.dp).background(accent.copy(alpha = 0.5f)).align(Alignment.BottomStart))
    }
}

@Composable
private fun SongListScreen(
    state: PlayerUiState,
    modifier: Modifier = Modifier,
    selectedSongIds: Set<Long>,
    isAddingToPlaylist: Boolean = false,
    tabs: List<LibraryTab>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    onSelectionToggle: (Song) -> Unit,
    onSelect: (Int, List<Song>) -> Unit,
    onDelete: (Song) -> Unit,
    onRename: (Song, String) -> Unit,
    onRequestPermission: () -> Unit,
    onAddSongsClick: () -> Unit = {},
    viewModel: PlayerViewModel,
    onClearSelection: () -> Unit,
    liquidState: LiquidState,
    bottomPadding: Dp = 0.dp,
    onHeaderVisibleChange: (Boolean) -> Unit
) {
    val accent = state.accentColor
    
    var showDeleteDialog by remember { mutableStateOf(false) }; var songToDelete by remember { mutableStateOf<Song?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }; var songToEdit by remember { mutableStateOf<Song?>(null) }; var editTitle by remember { mutableStateOf("") }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }; var newPlaylistName by remember { mutableStateOf("") }; var newPlaylistCoverUri by remember { mutableStateOf<Uri?>(null) }
    var editingPlaylistId by remember { mutableStateOf<Long?>(null) }
    val playlistCoverLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.GetContent()) { uri: Uri? -> if (uri != null) newPlaylistCoverUri = uri }
    
    // Sync Pager -> VM
    LaunchedEffect(pagerState.currentPage) {
        if (!isAddingToPlaylist) {
            viewModel.setLibraryTab(tabs[pagerState.currentPage])
            // Auto-quit selection mode on tab change
            onClearSelection()
        }
    }

    // Sync VM -> Pager
    LaunchedEffect(state.activeTab) {
        val targetPage = tabs.indexOf(state.activeTab)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val nestedScrollConnection = remember { object : NestedScrollConnection { override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < -10) onHeaderVisibleChange(false) else if (available.y > 10) onHeaderVisibleChange(true); return Offset.Zero } } }

    Box(modifier = modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !isAddingToPlaylist,
            beyondViewportPageCount = 1
        ) { pageIndex ->
            val currentTab = tabs[pageIndex]
            val listState = rememberLazyListState()
            
            val pageSongs = when (currentTab) {
                LibraryTab.SONGS -> state.songs
                LibraryTab.FAVORITES -> state.favoriteSongs
                LibraryTab.PLAYLISTS -> state.playlistSongs
            }
            val displaySongs = if (isAddingToPlaylist) state.songs else pageSongs

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState, 
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 0.dp,
                        bottom = 80.dp
                    )
                ) {
                    item(key = "spacer_top") {
                        Spacer(Modifier.height(8.dp))
                    }

                    if (!state.hasMediaPermission) {
                        item(key = "permission_card") {
                            Spacer(Modifier.height(8.dp))
                            GlassCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), accentTint = accent, liquidState = liquidState) {
                                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Grant permission to see your music", style = GlassTypography.bodyMedium, color = GlassColors.textSecondary, modifier = Modifier.weight(1f))
                                    GlassIconButton(onClick = onRequestPermission, size = 40.dp, prominent = true, accentColor = accent, liquidState = liquidState) {
                                        Icon(Icons.Rounded.LockOpen, contentDescription = "Grant", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                    
                    if (currentTab == LibraryTab.PLAYLISTS && state.openPlaylistId == null && !isAddingToPlaylist) {
                        item { 
                            PlaylistGrid(
                                playlists = state.playlists,
                                accentColor = accent,
                                onCreateClick = { 
                                    editingPlaylistId = null
                                    newPlaylistName = ""
                                    newPlaylistCoverUri = null
                                    showCreatePlaylistDialog = true 
                                },
                                onPlaylistClick = { viewModel.openPlaylist(it.id) },
                                onPlaylistLongClick = { playlist ->
                                    editingPlaylistId = playlist.id
                                    newPlaylistName = playlist.name
                                    newPlaylistCoverUri = playlist.coverUri
                                    showCreatePlaylistDialog = true
                                }
                            )
                        }
                    } else {
                        item { 
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (isAddingToPlaylist) "Select songs to add" else "${displaySongs.size} songs", style = GlassTypography.bodyMedium)
                                if (state.openPlaylistId != null && !isAddingToPlaylist && currentTab == LibraryTab.PLAYLISTS) {
                                    GlassIconButton(onClick = onAddSongsClick, size = 40.dp, accentColor = accent, liquidState = liquidState) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Add Songs", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                        
                        val songCount = displaySongs.size
                        items(
                            count = songCount,
                            key = { i -> displaySongs[i].id },
                            contentType = { "song_item" }
                        ) { index ->
                            val song = displaySongs[index]
                            val isActive = song.id == state.currentSong?.id
                            val isSelected = song.id in selectedSongIds
                            SongItemRow(
                                modifier = Modifier.fillParentMaxWidth(),
                                song = song,
                                isActive = isActive,
                                isPlaying = state.isPlaying,
                                isSelected = isSelected,
                                isSelectionMode = selectedSongIds.isNotEmpty() || isAddingToPlaylist,
                                accentColor = accent,
                                onSelect = { onSelect(index, displaySongs) },
                                onLongClick = { onSelectionToggle(song) }
                            )
                        }
                    }
                    item(key = "footer_spacer") { Spacer(Modifier.height(80.dp + bottomPadding)) }
                }

                val showScrollbar = if (currentTab == LibraryTab.PLAYLISTS && state.openPlaylistId == null) {
                    state.playlists.size > 4 // Show if more than 2 rows
                } else {
                    displaySongs.isNotEmpty()
                }

                if (showScrollbar) {
                    LibraryScrollbar(
                        listState = listState,
                        accentColor = accent,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 0.dp, bottom = 80.dp)
                            .width(20.dp)
                    )
                }
            }
        }
        if (showDeleteDialog && songToDelete != null) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showDeleteDialog = false }) {
                GlassCard(modifier = Modifier.fillMaxWidth(0.9f).wrapContentHeight(), isOpaque = true, containerColor = state.extractedPalette?.dominant ?: accent, accentTint = Color.White.copy(alpha = 0.15f), liquidState = liquidState) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text("Delete Song?", style = GlassTypography.titleLarge, color = Color.White); Spacer(Modifier.height(16.dp))
                        Text("Are you sure you want to delete '${songToDelete?.title}'?\nThis will remove the file from your device forever.", style = GlassTypography.bodyMedium, color = Color.White.copy(alpha = 0.8f)); Spacer(Modifier.height(32.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel", color = Color.White.copy(alpha = 0.7f)) }; Spacer(Modifier.width(16.dp))
                            Box(modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.Red.copy(alpha = 0.8f)).clickable { onDelete(songToDelete!!); showDeleteDialog = false; songToDelete = null }.padding(horizontal = 20.dp, vertical = 10.dp)) { Text("Delete", color = Color.White, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        if (showEditDialog && songToEdit != null) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showEditDialog = false }) {
                GlassCard(modifier = Modifier.fillMaxWidth(0.9f).wrapContentHeight(), isOpaque = true, containerColor = state.extractedPalette?.dominant ?: accent, accentTint = Color.White.copy(alpha = 0.15f), liquidState = liquidState) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text("Edit Song", style = GlassTypography.titleLarge, color = Color.White); Spacer(Modifier.height(24.dp))
                        OutlinedTextField(value = editTitle, onValueChange = { editTitle = it }, label = { Text("Song Title", color = Color.White.copy(alpha = 0.7f)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = 0.4f), cursorColor = Color.White))
                        Spacer(Modifier.height(32.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showEditDialog = false }) { Text("Cancel", color = Color.White.copy(alpha = 0.7f)) }; Spacer(Modifier.width(16.dp))
                            Box(modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.2f)).clickable { onRename(songToEdit!!, editTitle); showEditDialog = false; songToEdit = null }.padding(horizontal = 20.dp, vertical = 10.dp)) { Text("Save", color = Color.White, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        if (showCreatePlaylistDialog) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showCreatePlaylistDialog = false; newPlaylistName = ""; newPlaylistCoverUri = null; editingPlaylistId = null }) {
                GlassCard(modifier = Modifier.fillMaxWidth(0.9f).wrapContentHeight(), isOpaque = true, containerColor = state.extractedPalette?.dominant ?: accent, accentTint = Color.White.copy(alpha = 0.15f), liquidState = liquidState) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (editingPlaylistId != null) "Edit Playlist" else "Create Playlist", style = GlassTypography.titleLarge, color = Color.White); Spacer(Modifier.height(24.dp))
                        Box(modifier = Modifier.size(120.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.1f)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp)).clickable { playlistCoverLauncher.launch("image/*") }, contentAlignment = Alignment.Center) {
                            if (newPlaylistCoverUri != null) AsyncImage(model = newPlaylistCoverUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) else Icon(Icons.Rounded.AddAPhoto, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
                        }
                        Spacer(Modifier.height(24.dp))
                        OutlinedTextField(value = newPlaylistName, onValueChange = { newPlaylistName = it }, label = { Text("Playlist Name", color = Color.White.copy(alpha = 0.7f)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = 0.4f), cursorColor = Color.White))
                        Spacer(Modifier.height(32.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { showCreatePlaylistDialog = false; newPlaylistName = ""; newPlaylistCoverUri = null; editingPlaylistId = null }) { Text("Cancel", color = Color.White.copy(alpha = 0.7f)) }; Spacer(Modifier.width(16.dp))
                                Box(modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.2f)).clickable { 
                                    if (newPlaylistName.isNotBlank()) { 
                                        val id = editingPlaylistId
                                        if (id != null) {
                                            viewModel.updatePlaylist(id, newPlaylistName, newPlaylistCoverUri)
                                        } else {
                                            viewModel.createPlaylist(newPlaylistName, newPlaylistCoverUri)
                                        }
                                        newPlaylistName = ""; newPlaylistCoverUri = null; editingPlaylistId = null; showCreatePlaylistDialog = false 
                                    } 
                                }.padding(horizontal = 20.dp, vertical = 10.dp)) { Text(if (editingPlaylistId != null) "Save" else "Create", color = Color.White, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tabAlpha by animateFloatAsState(if (isSelected) 1f else 0.6f, label = "tab_alpha")
    val containerColor by animateColorAsState(
        if (isSelected) accentColor.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.08f),
        label = "tab_bg"
    )
    val borderColor by animateColorAsState(
        if (isSelected) accentColor.copy(alpha = 0.5f) else Color.Transparent,
        label = "tab_border"
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentColor.copy(alpha = if (isSelected) 1f else 0.7f),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { alpha = tabAlpha }
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = GlassTypography.labelSmall.copy(
                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.7f)
            ),
            modifier = Modifier.graphicsLayer { alpha = tabAlpha }
        )
    }
}

@Composable
private fun PlaylistGrid(
    playlists: List<com.glass.player.util.Playlist>,
    accentColor: Color,
    onCreateClick: () -> Unit,
    onPlaylistClick: (com.glass.player.util.Playlist) -> Unit,
    onPlaylistLongClick: (com.glass.player.util.Playlist) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 2000.dp), // HeightIn to allow it inside LazyColumn
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 80.dp, top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        userScrollEnabled = false // Let the parent LazyColumn handle scrolling
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCreateClick),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Create Playlist",
                        tint = accentColor,
                        modifier = Modifier.size(48.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "New Playlist",
                    style = GlassTypography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        items(playlists) { playlist ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .combinedClickable(
                        onClick = { onPlaylistClick(playlist) },
                        onLongClick = { onPlaylistLongClick(playlist) }
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (playlist.coverUri != null) {
                        AsyncImage(
                            model = playlist.coverUri,
                            contentDescription = playlist.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = accentColor.copy(alpha = 0.5f),
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    playlist.name,
                    style = GlassTypography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${playlist.songIds.size} songs",
                    style = GlassTypography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongItemRow(
    song        : Song,
    isActive    : Boolean,
    isPlaying   : Boolean,
    isSelected  : Boolean,
    isSelectionMode: Boolean,
    accentColor : Color,
    onSelect    : () -> Unit,
    onLongClick : () -> Unit,
    modifier    : Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue   = if (isPressed) 0.98f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label         = "song_item_scale"
    )

    val rowShape    = remember { RoundedCornerShape(18.dp) }
    
    // Highlight if selected, OR if active (but only when NOT in selection mode)
    val isHighlighted = isSelected || (isActive && !isSelectionMode)

    val bgColor     = remember(isSelected, isActive, isSelectionMode, accentColor, isHighlighted) {
        if (isHighlighted) accentColor.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f)
    }
    val borderColor = remember(isSelected, isActive, isSelectionMode, accentColor, isHighlighted) {
        if (isHighlighted) accentColor.copy(alpha = 0.3f) else Color.Transparent
    }

    val context    = LocalContext.current
    val artRequest = remember(song.albumArtUri) {
        coil.request.ImageRequest.Builder(context)
            .data(song.albumArtUri)
            .size(100, 100)
            .crossfade(300)
            .build()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = 14.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(rowShape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = rowShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication        = ripple(),
                onClick           = onSelect,
                onLongClick       = onLongClick
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model              = artRequest,
                contentDescription = null,
                error              = painterResource(com.glass.player.R.drawable.default_album_cover),
                contentScale       = ContentScale.Crop,
                modifier           = Modifier
                    .fillMaxSize()
                    .alpha(if (isActive || isSelected) 1f else 0.6f)
            )
            when {
                isSelected -> Box(
                    modifier = Modifier.fillMaxSize().background(accentColor.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(24.dp)) }
                isActive -> Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center,
                ) { GlassEqualizer(isPlaying = isPlaying, accentColor = Color.White) }
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text     = song.title,
                style    = GlassTypography.titleMedium.copy(
                    color    = if (isActive || isSelected) accentColor else GlassColors.textPrimary,
                    fontSize = 16.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(text = song.artist, style = GlassTypography.bodyMedium.copy(fontSize = 13.sp), maxLines = 1)
        }
        Text(text = song.duration.toTimeString(), style = GlassTypography.labelSmall.copy(fontSize = 12.sp), modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun LibraryScrollbar(
    listState: LazyListState,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var scrollbarHeightPx by remember { mutableFloatStateOf(0f) }
    
    // Auto-hide logic
    var isUserInteracting by remember { mutableStateOf(false) }
    var showScrollbar by remember { mutableStateOf(false) }
    
    LaunchedEffect(listState.isScrollInProgress, isUserInteracting) {
        if (listState.isScrollInProgress || isUserInteracting) {
            showScrollbar = true
        } else {
            kotlinx.coroutines.delay(2000)
            showScrollbar = false
        }
    }
    
    val alpha by animateFloatAsState(
        targetValue = if (showScrollbar) 1f else 0f,
        animationSpec = tween(durationMillis = if (showScrollbar) 200 else 800),
        label = "scrollbar_alpha"
    )

    // Use derivedStateOf for high-performance position calculation
    val thumbParams by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty() || scrollbarHeightPx == 0f) {
                return@derivedStateOf Pair(0f, 0f)
            }

            val totalItemsCount = layoutInfo.totalItemsCount
            if (totalItemsCount <= 1) return@derivedStateOf Pair(0f, 0f)

            val firstItem = visibleItems.first()
            
            // Adjust progress to start from the first actual content item (ignoring the top spacer)
            // We assume 1-2 items of header/spacers at the top.
            val contentStartOffset = 2f
            val estimatedTotalHeight = (totalItemsCount - contentStartOffset).coerceAtLeast(1f)
            val firstItemIndex = (firstItem.index.toFloat() - contentStartOffset).coerceAtLeast(0f)
            
            val firstItemOffset = if (firstItem.size > 0) -firstItem.offset.toFloat() / firstItem.size else 0f
            val currentScrollProgress = ((firstItemIndex + firstItemOffset) / estimatedTotalHeight).coerceIn(0f, 1f)

            val thumbHeight = with(density) { 48.dp.toPx() }
            val thumbOffset = currentScrollProgress * (scrollbarHeightPx - thumbHeight)
            
            Pair(thumbOffset, thumbHeight)
        }
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { scrollbarHeightPx = it.height.toFloat() }
            .graphicsLayer { this.alpha = alpha }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { isUserInteracting = true },
                    onDragEnd = { isUserInteracting = false },
                    onDragCancel = { isUserInteracting = false },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        if (scrollbarHeightPx > 0) {
                            val totalItemsCount = listState.layoutInfo.totalItemsCount
                            if (totalItemsCount > 0) {
                                val scrollPercent = (change.position.y / scrollbarHeightPx).coerceIn(0f, 1f)
                                val targetIndex = (scrollPercent * totalItemsCount).toInt().coerceIn(0, totalItemsCount - 1)
                                scope.launch { listState.scrollToItem(targetIndex) }
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { 
                        isUserInteracting = true
                        try { awaitRelease() } finally { isUserInteracting = false }
                    },
                    onTap = { offset ->
                        if (scrollbarHeightPx > 0) {
                            val totalItemsCount = listState.layoutInfo.totalItemsCount
                            if (totalItemsCount > 0) {
                                val scrollPercent = (offset.y / scrollbarHeightPx).coerceIn(0f, 1f)
                                val targetIndex = (scrollPercent * totalItemsCount).toInt().coerceIn(0, totalItemsCount - 1)
                                scope.launch { listState.scrollToItem(targetIndex) }
                            }
                        }
                    }
                )
            }
    ) {
        val (offset, height) = thumbParams
        if (height > 0) {
            val thumbWidth = 4.dp.toPx()
            val drawX = (size.width - thumbWidth) / 2
            
            drawRoundRect(
                color = accentColor.copy(alpha = 0.6f),
                topLeft = Offset(drawX, offset),
                size = Size(thumbWidth, height),
                cornerRadius = CornerRadius(thumbWidth / 2, thumbWidth / 2)
            )
        }
    }
}

@Composable
private fun LibraryHeader(isVisible: Boolean, isSearchActive: Boolean, onSearchToggle: () -> Unit, searchQuery: String, onSearchQueryChange: (String) -> Unit, onSettings: () -> Unit, onSort: (SortMode) -> Unit, sortMode: SortMode, accentColor: Color, containerColor: Color = Color(0xFF2D2D44), isAddingToPlaylist: Boolean = false, liquidState: LiquidState) {
    val focusRequester = remember { FocusRequester() }; LaunchedEffect(isSearchActive) { if (isSearchActive) focusRequester.requestFocus() }
    var showSortMenu by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = isVisible, 
        enter = fadeIn(tween(100)) + expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy)), 
        exit = fadeOut(tween(100)) + shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy))
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(48.dp), contentAlignment = Alignment.CenterStart) {
            AnimatedContent(targetState = isSearchActive, transitionSpec = { if (targetState) (slideInHorizontally { it } + fadeIn(tween(300))).togetherWith(slideOutHorizontally { -it } + fadeOut(tween(300))) else (slideInHorizontally { -it } + fadeIn(tween(300))).togetherWith(slideOutHorizontally { it } + fadeOut(tween(300))).using(SizeTransform(clip = false)) }, label = "search_transition") { active ->
                if (active) Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(onClick = onSearchToggle, size = 40.dp, accentColor = accentColor, prominent = false, liquidState = liquidState) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = accentColor, modifier = Modifier.size(20.dp)) }
                    BasicTextField(value = searchQuery, onValueChange = onSearchQueryChange, textStyle = GlassTypography.bodyMedium.copy(color = Color.White), cursorBrush = SolidColor(accentColor), modifier = Modifier.weight(1f).padding(start = 12.dp).focusRequester(focusRequester).background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp), decorationBox = { innerTextField -> if (searchQuery.isEmpty()) Text("Search songs or artists...", style = GlassTypography.bodyMedium, color = GlassColors.textSecondary); innerTextField() })
                } else Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isAddingToPlaylist) {
                            Text("ADD SONGS", style = GlassTypography.titleLarge, color = accentColor, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.width(16.dp))
                        } else {
                            GlassIconButton(onClick = onSettings, size = 40.dp, accentColor = accentColor, liquidState = liquidState) { Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(20.dp)) }
                            Spacer(Modifier.width(8.dp))
                        }
                        
                        // Sort Button (Always visible)
                        Box {
                            GlassIconButton(onClick = { showSortMenu = true }, size = 40.dp, accentColor = accentColor, liquidState = liquidState) { Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort", tint = Color.White, modifier = Modifier.size(20.dp)) }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                shape = RoundedCornerShape(20.dp),
                                containerColor = containerColor.copy(alpha = 0.95f),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp
                            ) {
                                SortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label, color = if (sortMode == mode) accentColor else Color.White, style = GlassTypography.bodyMedium) },
                                        onClick = {
                                            onSort(mode)
                                            showSortMenu = false
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = when(mode) {
                                                    SortMode.NAME -> Icons.Rounded.SortByAlpha
                                                    SortMode.DATE_ADDED -> Icons.Rounded.History
                                                    SortMode.RECENTLY_PLAYED -> Icons.AutoMirrored.Rounded.TrendingUp
                                                },
                                                contentDescription = null,
                                                tint = if (sortMode == mode) accentColor else Color.White.copy(alpha = 0.6f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        // Search Button (Always visible)
                        GlassIconButton(onClick = onSearchToggle, size = 40.dp, accentColor = accentColor, liquidState = liquidState) { Icon(Icons.Rounded.Search, contentDescription = "Search", tint = Color.White, modifier = Modifier.size(20.dp)) }
                    }
                    if (!isAddingToPlaylist) {
                        Image(painter = painterResource(id = com.glass.player.R.drawable.player_banner), contentDescription = null, modifier = Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillHeight)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: PlayerViewModel, onBack: () -> Unit, accentColor: Color, liquidState: LiquidState) {
    val state by viewModel.uiState.collectAsStateWithLifecycle(); var expandedItem by remember { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(onClick = onBack, size = 40.dp, liquidState = liquidState) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(22.dp)) }; Spacer(Modifier.width(16.dp))
            Text(text = "Settings", style = GlassTypography.titleLarge, color = Color.White, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(32.dp))
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.05f)).border(1.dp, accentColor.copy(alpha = 0.1f), RoundedCornerShape(18.dp)).padding(8.dp)) {
            SettingsOptionItem(title = "Playing time record", icon = Icons.Rounded.History, isExpanded = expandedItem == "record", onClick = { expandedItem = if (expandedItem == "record") null else "record" }) {
                val hours = TimeUnit.MILLISECONDS.toHours(state.totalListeningMs); val minutes = TimeUnit.MILLISECONDS.toMinutes(state.totalListeningMs) % 60
                Text("You have listened to $hours hours and $minutes minutes of music!", style = GlassTypography.bodyMedium, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(vertical = 8.dp))
            }
            GlassDivider(accentColor = accentColor.copy(alpha = 0.2f))
            SettingsOptionItem(title = "Sleep timer", icon = Icons.Rounded.Timer, isExpanded = expandedItem == "timer", onClick = { expandedItem = if (expandedItem == "timer") null else "timer" }) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(0, 15, 30, 60).forEach { mins ->
                        val isSelected = state.sleepTimerMinutes == mins; val label = if (mins == 0) "Off" else "${mins}m"
                        Box(modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (isSelected) accentColor else Color.White.copy(alpha = 0.15f)).clickable { viewModel.setSleepTimer(mins) }.padding(horizontal = 14.dp, vertical = 8.dp)) { Text(label, style = GlassTypography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (isSelected) Color.Black else Color.White) }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.05f)).border(1.dp, accentColor.copy(alpha = 0.1f), RoundedCornerShape(18.dp)).padding(8.dp)) {
            SettingsOptionItem(title = "Recently deleted songs", icon = Icons.Rounded.DeleteOutline, isExpanded = expandedItem == "deleted", onClick = { expandedItem = if (expandedItem == "deleted") null else "deleted" }) {
                if (state.deletedSongs.isEmpty()) Text("No recently deleted songs found.", style = GlassTypography.bodyMedium, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(vertical = 8.dp)) else Column(modifier = Modifier.padding(vertical = 8.dp)) { state.deletedSongs.forEach { song -> Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text(song.title, style = GlassTypography.bodySmall, maxLines = 1, modifier = Modifier.weight(1f), color = Color.White); Text("Restore", style = GlassTypography.labelSmall, color = accentColor, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { viewModel.restoreSong(song) }) } } }
            }
            GlassDivider(accentColor = accentColor.copy(alpha = 0.2f))
            SettingsOptionItem(title = "Notifications", icon = Icons.Rounded.NotificationsNone, isExpanded = expandedItem == "notifs", onClick = { expandedItem = if (expandedItem == "notifs") null else "notifs" }) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Show playback controls on lock screen", style = GlassTypography.bodyMedium, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.weight(1f))
                    Switch(checked = state.notificationsEnabled, onCheckedChange = { viewModel.toggleNotifications() }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accentColor, uncheckedThumbColor = Color.LightGray, uncheckedTrackColor = Color.DarkGray))
                }
            }
        }
        Spacer(Modifier.height(32.dp)); Text("UwU Player v1.0.1", style = GlassTypography.bodySmall, color = Color.White.copy(alpha = 0.4f), modifier = Modifier.padding(bottom = 24.dp))
    }
}

@Composable
private fun SettingsOptionItem(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, isExpanded: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp)); Text(title, style = GlassTypography.bodyLarge, color = Color.White)
            }
            Icon(if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        }
        AnimatedVisibility(visible = isExpanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { Column(modifier = Modifier.padding(start = 40.dp)) { content() } }
    }
}

private fun Long.toTimeString(): String { val totalSec = this / 1000; val min = totalSec / 60; val sec = totalSec % 60; return "%d:%02d".format(min, sec) }
