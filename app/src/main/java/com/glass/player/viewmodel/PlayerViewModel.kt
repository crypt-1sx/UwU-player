package com.glass.player.viewmodel

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.ComponentName
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.glass.player.PlaybackService
import com.glass.player.util.ColorExtractor
import com.glass.player.util.MusicRepository
import com.glass.player.util.Playlist
import com.glass.player.util.Song
import com.glass.player.util.WallpaperLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ─────────────────────────────────────────────
//  State & Enums
// ─────────────────────────────────────────────
enum class SortMode(val label: String) {
    NAME("A-Z"), DATE_ADDED("Latest"), RECENTLY_PLAYED("Most played")
}
enum class LibraryTab { SONGS, FAVORITES, PLAYLISTS }

data class PlayerUiState(
    val allSongs         : List<Song>  = emptyList(),
    val songs            : List<Song>  = emptyList(),
    val favoriteSongs    : List<Song>  = emptyList(),
    val playlistSongs    : List<Song>  = emptyList(),
    val playbackQueue    : List<Song>  = emptyList(),
    val playlists        : List<Playlist> = emptyList(),
    val openPlaylistId   : Long?       = null,
    val deletedSongs     : List<Song>  = emptyList(),
    val currentIndex     : Int         = 0,
    val isPlaying        : Boolean     = false,
    val currentPositionMs: Long        = 0L,
    val wallpaperBitmap  : Bitmap?     = null,
    val wallpaperPalette : ColorExtractor.ExtractedPalette? = null,
    val extractedPalette : ColorExtractor.ExtractedPalette? = null,
    val isLoading        : Boolean     = true,
    val hasMediaPermission: Boolean    = false,
    val showMiniPlayer   : Boolean     = false,
    val isExpanded       : Boolean     = false,
    val isSettingsOpen   : Boolean     = false,
    val shuffleEnabled   : Boolean     = false,
    val repeatMode       : Int         = Player.REPEAT_MODE_OFF,
    val sortMode         : SortMode    = SortMode.NAME,
    val searchQuery      : String      = "",
    val activeTab        : LibraryTab  = LibraryTab.SONGS,
    val showFavoritesOnly: Boolean     = false,
    val totalListeningMs : Long        = 0L,
    val sleepTimerMinutes: Int         = 0,
    val notificationsEnabled: Boolean  = true,
)

val PlayerUiState.currentSong: Song? get() = playbackQueue.getOrNull(currentIndex)
val PlayerUiState.durationMs : Long  get() = currentSong?.duration ?: 1L
val PlayerUiState.progressFraction: Float
    get() = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
val PlayerUiState.accentColor: Color
    get() = extractedPalette?.accent ?: Color(0xFF9C88FF)

// ─────────────────────────────────────────────
//  ViewModel
// ─────────────────────────────────────────────
data class SongMetadata(
    val title: String,
    val artUri: String?
)

@OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState  = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _pendingDeleteIntent = MutableSharedFlow<IntentSender>()
    val pendingDeleteIntent: SharedFlow<IntentSender> = _pendingDeleteIntent.asSharedFlow()

    private var exoPlayer : Player? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var progressJob: Job?      = null
    private var statsJob: Job?         = null
    private var sleepTimerJob: Job?    = null
    private var paletteJob: Job?       = null
    private var filterJob: Job?        = null   // FIX #1: debounced filter job
    private var currentLoadingUri: Uri? = null

    // FIX #2: Palette cache — avoids re-extracting the same album art on every track change.
    private val paletteCache = object : LinkedHashMap<Long, ColorExtractor.ExtractedPalette>(100, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ColorExtractor.ExtractedPalette>?): Boolean {
            return size > 100
        }
    }

    private val gson = Gson()
    private val prefs = application.getSharedPreferences("uwu_player_prefs", Context.MODE_PRIVATE)
    private val palettePrefs = application.getSharedPreferences("uwu_palette_cache", Context.MODE_PRIVATE)

    private data class PersistedResult(
        val allSongs: List<Song>,
        val playlists: List<Playlist>
    )

    init {
        val sessionToken = SessionToken(application, ComponentName(application, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(application, sessionToken).buildAsync()
        controllerFuture?.addListener({
            exoPlayer = controllerFuture?.get()
            initPlayer()
            
            // Load sort mode before loading songs
            val savedSort = prefs.getString("sort_mode", SortMode.NAME.name)
            val mode = try { SortMode.valueOf(savedSort ?: SortMode.NAME.name) } catch(_: Exception) { SortMode.NAME }
            _uiState.update { it.copy(sortMode = mode) }
            
            loadSongs()
        }, MoreExecutors.directExecutor())
        
        loadWallpaper()
        startStatsTracking()
    }

    private fun initPlayer() {
        exoPlayer?.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                // Treat BUFFERING as playing if playWhenReady is true to prevent icon flickering
                val displayPlaying = isPlaying || (exoPlayer?.playbackState == Player.STATE_BUFFERING && exoPlayer?.playWhenReady == true)
                if (_uiState.value.isPlaying != displayPlaying) {
                    _uiState.update { it.copy(isPlaying = displayPlaying) }
                    if (displayPlaying) startProgressTracking() else stopProgressTracking()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val displayPlaying = exoPlayer?.isPlaying == true || (playbackState == Player.STATE_BUFFERING && exoPlayer?.playWhenReady == true)
                if (_uiState.value.isPlaying != displayPlaying) {
                    _uiState.update { it.copy(isPlaying = displayPlaying) }
                    if (displayPlaying) startProgressTracking() else stopProgressTracking()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = exoPlayer?.currentMediaItemIndex ?: 0
                _uiState.update { it.copy(currentIndex = idx, currentPositionMs = 0L) }
                val songId = mediaItem?.mediaId?.toLongOrNull()
                loadAlbumArtPalette(songId, mediaItem?.mediaMetadata?.artworkUri)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                _uiState.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _uiState.update { it.copy(repeatMode = repeatMode) }
            }
        })
    }

    fun loadSongs() {
        val hasPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                getApplication(), android.Manifest.permission.READ_MEDIA_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                getApplication(), android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

        _uiState.update { it.copy(hasMediaPermission = hasPermission) }

        // FIX #3: Explicitly run on IO dispatcher — MusicRepository already does this
        // internally, but being explicit here ensures the MediaItem construction and
        // ExoPlayer calls that follow are also off the default dispatcher.
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val rawSongs = try {
                MusicRepository.loadSongs(context)
            } catch (_: Exception) {
                emptyList()
            }

            // Correctly handle fallbacks: Only use default if the URI is null
            val packageName = context.packageName
            val defaultArt = Uri.parse("android.resource://$packageName/drawable/default_album_cover")
            val songs = rawSongs.map { song ->
                if (song.albumArtUri == null) {
                    song.copy(albumArtUri = defaultArt)
                } else song
            }

            // FIX 1: Run persisted data loading on IO too
            val persistedResult = loadPersistedDataSuspend(songs)

            // Build MediaItems here on IO thread
            val updatedMediaItems = persistedResult.allSongs.map { song ->
                MediaItem.Builder()
                    .setUri(song.uri)
                    .setMediaId(song.id.toString())
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album)
                            .setArtworkUri(song.albumArtUri)
                            .build()
                    )
                    .build()
            }

            // ExoPlayer must be accessed on the main thread
            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    state.copy(
                        allSongs = persistedResult.allSongs,
                        playbackQueue = persistedResult.allSongs,
                        playlists = persistedResult.playlists,
                        isLoading = false,
                        showMiniPlayer = persistedResult.allSongs.isNotEmpty(),
                        currentIndex = exoPlayer?.currentMediaItemIndex ?: 0,
                        currentPositionMs = exoPlayer?.currentPosition ?: 0L
                    )
                }

                exoPlayer?.apply {
                    if (updatedMediaItems.isNotEmpty()) {
                        setMediaItems(updatedMediaItems)
                        
                        val lastSongId = prefs.getLong("last_song_id", -1L)
                        val lastPosition = prefs.getLong("last_position", 0L)
                        
                        if (lastSongId != -1L) {
                            val index = persistedResult.allSongs.indexOfFirst { it.id == lastSongId }
                            if (index != -1) {
                                seekTo(index, lastPosition)
                            }
                        }
                        
                        prepare()
                    }
                }

                applyFiltersAndSorting()
                val current = _uiState.value.currentSong
                loadAlbumArtPalette(current?.id, current?.albumArtUri)
            }
        }
    }

    fun setSortMode(mode: SortMode) {
        if (_uiState.value.sortMode == mode) return
        _uiState.update { it.copy(sortMode = mode) }
        prefs.edit { putString("sort_mode", mode.name) }
        applyFiltersAndSorting()
    }

    fun setSearchQuery(query: String) {
        // FIX #4: Update query immediately for responsive UI, but debounce the
        // expensive filter+sort work by 120 ms so rapid keystrokes don't stutter.
        _uiState.update { it.copy(searchQuery = query) }
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            delay(120)
            applyFiltersAndSorting()
        }
    }

    fun toggleFavorite(song: Song) {
        _uiState.update { state ->
            val updatedAll = state.allSongs.map {
                if (it.id == song.id) it.copy(isFavorite = !it.isFavorite) else it
            }
            val updatedQueue = state.playbackQueue.map {
                if (it.id == song.id) it.copy(isFavorite = !it.isFavorite) else it
            }
            state.copy(allSongs = updatedAll, playbackQueue = updatedQueue)
        }
        saveFavorites()
        applyFiltersAndSorting()
    }

    private fun saveFavorites() {
        val favoriteIds = _uiState.value.allSongs.filter { it.isFavorite }.map { it.id }.toSet()
        prefs.edit { putStringSet("favorite_song_ids", favoriteIds.map { it.toString() }.toSet()) }
    }

    private fun savePlaylists() {
        val json = gson.toJson(_uiState.value.playlists)
        prefs.edit { putString("saved_playlists", json) }
    }

    private fun saveSongMetadata() {
        val metadataMap = _uiState.value.allSongs.associate { song ->
            song.id.toString() to SongMetadata(song.title, song.albumArtUri?.toString())
        }
        val json = gson.toJson(metadataMap)
        prefs.edit { putString("song_metadata_overrides", json) }
    }

    private suspend fun loadPersistedDataSuspend(songs: List<Song>): PersistedResult = withContext(Dispatchers.IO) {
        val favoriteIds = prefs.getStringSet("favorite_song_ids", emptySet()) ?: emptySet()
        val favoriteIdLongs = favoriteIds.mapNotNull { it.toLongOrNull() }.toSet()

        val playlistsJson = prefs.getString("saved_playlists", null)
        val type = object : TypeToken<List<Playlist>>() {}.type
        val savedPlaylists: List<Playlist> = if (playlistsJson != null) {
            try {
                gson.fromJson(playlistsJson, type)
            } catch (_: Exception) {
                emptyList()
            }
        } else emptyList()

        val metadataJson = prefs.getString("song_metadata_overrides", null)
        val metadataType = object : TypeToken<Map<String, SongMetadata>>() {}.type
        val metadataOverrides: Map<String, SongMetadata> = if (metadataJson != null) {
            try {
                gson.fromJson(metadataJson, metadataType)
            } catch (_: Exception) {
                emptyMap()
            }
        } else emptyMap()

        val packageName = getApplication<Application>().packageName
        val fallbackUri = Uri.parse("android.resource://$packageName/drawable/default_album_cover")

        val updatedAll = songs.map { song ->
            val override = metadataOverrides[song.id.toString()]
            val customArt = override?.artUri?.toUri()
            
            song.copy(
                isFavorite = song.id in favoriteIdLongs,
                title = override?.title ?: song.title,
                albumArtUri = customArt ?: song.albumArtUri ?: fallbackUri
            )
        }
        
        PersistedResult(updatedAll, savedPlaylists)
    }

    fun toggleFavoritesFilter() {
        val nextTab = if (_uiState.value.activeTab == LibraryTab.FAVORITES) LibraryTab.SONGS else LibraryTab.FAVORITES
        _uiState.update { it.copy(activeTab = nextTab, showFavoritesOnly = nextTab == LibraryTab.FAVORITES) }
        applyFiltersAndSorting()
    }

    fun setLibraryTab(tab: LibraryTab) {
        _uiState.update { it.copy(activeTab = tab) }
        applyFiltersAndSorting()
    }

    fun createPlaylist(name: String, coverUri: Uri? = null) {
        val newPlaylist = Playlist(
            id = System.currentTimeMillis(),
            name = name,
            coverUri = coverUri
        )
        _uiState.update { it.copy(playlists = it.playlists + newPlaylist) }
        savePlaylists()
    }

    fun updatePlaylist(playlistId: Long, name: String, coverUri: Uri?) {
        _uiState.update { state ->
            val updatedPlaylists = state.playlists.map { playlist ->
                if (playlist.id == playlistId) {
                    playlist.copy(name = name, coverUri = coverUri ?: playlist.coverUri)
                } else playlist
            }
            state.copy(playlists = updatedPlaylists)
        }
        savePlaylists()
    }

    fun openPlaylist(playlistId: Long?) {
        _uiState.update { it.copy(openPlaylistId = playlistId) }
        applyFiltersAndSorting()
    }

    fun addSongsToPlaylist(playlistId: Long, songsToAdd: List<Song>) {
        _uiState.update { state ->
            val updatedPlaylists = state.playlists.map { playlist ->
                if (playlist.id == playlistId) {
                    val newIds = (playlist.songIds + songsToAdd.map { it.id }).distinct()
                    playlist.copy(songIds = newIds)
                } else playlist
            }
            state.copy(playlists = updatedPlaylists)
        }
        savePlaylists()
        applyFiltersAndSorting()
    }

    fun removeSongsFromPlaylist(playlistId: Long, songIdsToRemove: List<Long>) {
        _uiState.update { state ->
            val updatedPlaylists = state.playlists.map { playlist ->
                if (playlist.id == playlistId) {
                    val newIds = playlist.songIds.filter { it !in songIdsToRemove }
                    playlist.copy(songIds = newIds)
                } else playlist
            }
            state.copy(playlists = updatedPlaylists)
        }
        savePlaylists()
        applyFiltersAndSorting()
    }

    // FIX #5: All filter/sort work runs on Dispatchers.Default (CPU-bound thread pool),
    // keeping the main thread free. Result is posted back via a single state update.
    private fun applyFiltersAndSorting() {
        val state = _uiState.value
        viewModelScope.launch(Dispatchers.Default) {
            val query = state.searchQuery.trim().lowercase()

            fun processList(list: List<Song>): List<Song> {
                if (list.isEmpty()) return emptyList()
                
                val filtered = if (query.isEmpty()) {
                    list
                } else {
                    list.filter {
                        it.title.lowercase().contains(query) || it.artist.lowercase().contains(query)
                    }
                }

                return when (state.sortMode) {
                    SortMode.NAME -> filtered.sortedWith(
                        compareBy<Song> {
                            val first = it.title.firstOrNull() ?: ' '
                            !first.isLetter()
                        }.thenBy { it.title.lowercase() }
                    )
                    SortMode.DATE_ADDED -> filtered.sortedByDescending { it.dateAdded }
                    SortMode.RECENTLY_PLAYED -> filtered
                }
            }

            // Re-process all lists whenever filters or sort mode change
            val processedSongs = processList(state.allSongs)
            val processedFavorites = processList(state.allSongs.filter { it.isFavorite })

            val processedPlaylistSongs = if (state.openPlaylistId != null) {
                val playlist = state.playlists.find { it.id == state.openPlaylistId }
                if (playlist != null) {
                    val songIdsSet = playlist.songIds.toHashSet()
                    processList(state.allSongs.filter { it.id in songIdsSet })
                } else emptyList()
            } else emptyList()

            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(
                    songs = processedSongs,
                    favoriteSongs = processedFavorites,
                    playlistSongs = processedPlaylistSongs
                ) }
            }
        }
    }

    private fun loadWallpaper() {
        viewModelScope.launch(Dispatchers.IO) {
            // FIX #6: Downsample the wallpaper bitmap before palette extraction and before
            // storing it in state. A 200×200 thumbnail is more than sufficient for the
            // blurred background effect and reduces RAM from ~8 MB to ~160 KB.
            val rawBitmap = WallpaperLoader.getWallpaperBitmap(getApplication())
            val bitmap = rawBitmap?.let { WallpaperLoader.downsample(it, 0.2f) }

            // Recycle the oversized original if we made a smaller copy.
            if (rawBitmap != null && bitmap != null && rawBitmap !== bitmap) {
                rawBitmap.recycle()
            }

            val palette = ColorExtractor.extractFromBitmapOrDefault(bitmap)
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        wallpaperBitmap = bitmap,
                        wallpaperPalette = palette,
                        extractedPalette = palette
                    )
                }
            }
        }
    }

    private fun loadAlbumArtPalette(songId: Long?, albumUri: Uri?) {
        if (albumUri == currentLoadingUri && paletteJob?.isActive == true) return

        // FIX 4 — Skip palette extraction for default cover
        if (albumUri?.toString()?.contains("default_album_cover") == true) {
            _uiState.update { it.copy(extractedPalette = it.wallpaperPalette) }
            return
        }

        paletteJob?.cancel()
        currentLoadingUri = albumUri

        if (albumUri == null) {
            _uiState.update { it.copy(extractedPalette = it.wallpaperPalette) }
            return
        }

        // FIX: Check cache by song ID first
        if (songId != null) {
            val cached = paletteCache[songId]
            if (cached != null) {
                _uiState.update { it.copy(extractedPalette = cached) }
                return
            }

            // Try loading from palettePrefs if not in memory
            val paletteStr = palettePrefs.getString("palette_$songId", null)
            if (paletteStr != null) {
                try {
                    val colors = paletteStr.split(",")
                    if (colors.size >= 5) {
                        val palette = ColorExtractor.ExtractedPalette(
                            dominant = Color(colors[0].toInt()),
                            vibrant = Color(colors[1].toInt()),
                            muted = Color(colors[2].toInt()),
                            accent = Color(colors[3].toInt()),
                            accentSurface = Color(colors[4].toInt())
                        )
                        paletteCache[songId] = palette
                        _uiState.update { it.copy(extractedPalette = palette) }
                        return
                    }
                } catch (_: Exception) {}
            }
        }

        paletteJob = viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                val palette = withContext(Dispatchers.IO) {
                    // FIX 2: use SingletonImageLoader (using Coil 2.x singleton)
                    val loader = coil.Coil.imageLoader(context)
                    val req = coil.request.ImageRequest.Builder(context)
                        .data(albumUri)
                        .allowHardware(false)
                        .size(100, 100) // Even smaller for palette extraction
                        .precision(coil.size.Precision.INEXACT)
                        .build()
                    val result = loader.execute(req)
                    val bmp = (result.drawable as? BitmapDrawable)?.bitmap
                    if (bmp != null) {
                        ColorExtractor.extractFromBitmap(bmp)
                    } else null
                }

                withContext(Dispatchers.Main) {
                    if (palette != null) {
                        if (songId != null) {
                            paletteCache[songId] = palette
                            // FIX 4: Use palettePrefs
                            val paletteStr = "${palette.dominant.toArgb()},${palette.vibrant.toArgb()},${palette.muted.toArgb()},${palette.accent.toArgb()},${palette.accentSurface.toArgb()}"
                            palettePrefs.edit { putString("palette_$songId", paletteStr) }
                        }
                        _uiState.update { it.copy(extractedPalette = palette) }
                    } else {
                        _uiState.update { it.copy(extractedPalette = it.wallpaperPalette) }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(extractedPalette = it.wallpaperPalette) }
                }
            }
        }
    }

    private fun startProgressTracking() {
        stopProgressTracking()
        progressJob = viewModelScope.launch {
            // FIX #10: SharedPreferences.edit().apply() is already async, but grouping
            // the two puts into a single edit() transaction cuts the number of disk
            // commit operations in half.
            while (isActive) {
                val pos = exoPlayer?.currentPosition ?: 0L
                _uiState.update { it.copy(currentPositionMs = pos) }

                exoPlayer?.currentMediaItem?.mediaId?.toLongOrNull()?.let { songId ->
                    prefs.edit {
                        putLong("last_song_id", songId)
                        putLong("last_position", pos)
                    }
                }
                delay(1000)
            }
        }
    }

    private fun stopProgressTracking() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun startStatsTracking() {
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            while (isActive) {
                if (_uiState.value.isPlaying) {
                    _uiState.update { it.copy(totalListeningMs = it.totalListeningMs + 5000) }
                }
                delay(5000)
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        _uiState.update { it.copy(sleepTimerMinutes = minutes) }
        sleepTimerJob?.cancel()
        if (minutes > 0) {
            sleepTimerJob = viewModelScope.launch {
                delay(minutes * 60 * 1000L)
                if (_uiState.value.isPlaying) togglePlayPause()
                _uiState.update { it.copy(sleepTimerMinutes = 0) }
            }
        }
    }

    fun toggleNotifications() {
        _uiState.update { it.copy(notificationsEnabled = !it.notificationsEnabled) }
    }

    fun restoreSong(song: Song) {
        _uiState.update { it.copy(deletedSongs = it.deletedSongs - song, allSongs = it.allSongs + song) }
        applyFiltersAndSorting()
    }

    fun togglePlayPause() {
        exoPlayer?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun skipNext() {
        exoPlayer?.seekToNext()
    }

    fun skipPrevious() {
        exoPlayer?.let {
            if (it.currentPosition > 5000) {
                it.seekTo(0)
            } else {
                it.seekToPrevious()
            }
        }
    }

    fun seekTo(fraction: Float) {
        exoPlayer?.let {
            val duration = it.duration
            if (duration > 0) {
                val pos = (fraction * duration).toLong()
                it.seekTo(pos)
                // Update UI state immediately so the progress bar moves even when paused
                _uiState.update { state -> state.copy(currentPositionMs = pos) }
            }
        }
    }

    fun toggleShuffle() {
        exoPlayer?.let {
            it.shuffleModeEnabled = !it.shuffleModeEnabled
        }
    }

    fun cycleRepeat() {
        exoPlayer?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun selectSong(index: Int, customList: List<Song>? = null) {
        val songsToPlay = customList ?: _uiState.value.songs
        if (index !in songsToPlay.indices) return

        val selectedSong = songsToPlay[index]
        val currentSong = _uiState.value.currentSong

        // If the song is already the current one, just ensure it's playing and expand
        if (selectedSong.id == currentSong?.id) {
            exoPlayer?.play()
            setExpanded(true)
            return
        }

        viewModelScope.launch {
            exoPlayer?.let { player ->
                // Ensure player will start playing as soon as it's prepared
                player.playWhenReady = true

                player.setMediaItems(songsToPlay.map { song ->
                    MediaItem.Builder()
                        .setUri(song.uri)
                        .setMediaId(song.id.toString())
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(song.title)
                                .setArtist(song.artist)
                                .setAlbumTitle(song.album)
                                .setArtworkUri(song.albumArtUri)
                                .build()
                        )
                        .build()
                }, index, 0L)

                // 2. loadAlbumArtPalette FIRST
                loadAlbumArtPalette(selectedSong.id, selectedSong.albumArtUri)
                
                // 3. delay(150) to let palette finish
                delay(150)

                // 4. Update UI state atomically
                _uiState.update { state -> 
                    state.copy(
                        playbackQueue = songsToPlay,
                        currentIndex = index,
                        isExpanded = true,
                        showMiniPlayer = true,
                        isPlaying = true 
                    ) 
                }

                // 5. Prepare and Play
                player.prepare()
                player.play()
            }
        }
    }

    fun toggleExpanded() {
        _uiState.update { it.copy(isExpanded = !it.isExpanded) }
    }

    fun setExpanded(expanded: Boolean) {
        _uiState.update { it.copy(isExpanded = expanded) }
    }

    fun toggleSettings() {
        _uiState.update { it.copy(isSettingsOpen = !it.isSettingsOpen) }
    }

    fun deleteSong(song: Song) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            try {
                // Delete from MediaStore
                context.contentResolver.delete(song.uri, null, null)
                
                withContext(Dispatchers.Main) {
                    _uiState.update { 
                        it.copy(
                            allSongs = it.allSongs - song, 
                            songs = it.songs - song,
                            playbackQueue = it.playbackQueue - song
                        ) 
                    }
                    applyFiltersAndSorting()
                }
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    // On Android 10+, we need user permission to delete the file
                    _pendingDeleteIntent.emit(e.userAction.actionIntent.intentSender)
                }
            }
        }
    }

    fun renameSong(song: Song, newTitle: String) {
        updateSongMetadata(song, newTitle, song.albumArtUri)
    }

    fun updateSongMetadata(song: Song, newTitle: String, newArtUri: Uri?) {
        // Take persistable permission for the new URI if it's a content URI
        newArtUri?.let { uri ->
            if (uri.scheme == "content") {
                try {
                    val contentResolver = getApplication<Application>().contentResolver
                    val takeFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    contentResolver.takePersistableUriPermission(uri, takeFlags)
                } catch (_: Exception) {
                    // Ignore if permission cannot be persisted
                }
            }
        }

        _uiState.update { state ->
            // 1. Update the master list (allSongs)
            val updatedAll = state.allSongs.map {
                if (it.id == song.id) it.copy(title = newTitle, albumArtUri = newArtUri) else it
            }
            
            // 2. Update the currently filtered list (songs)
            val updatedFiltered = state.songs.map {
                if (it.id == song.id) it.copy(title = newTitle, albumArtUri = newArtUri) else it
            }

            // 3. Update the active playback queue
            val updatedQueue = state.playbackQueue.map {
                if (it.id == song.id) it.copy(title = newTitle, albumArtUri = newArtUri) else it
            }

            state.copy(
                allSongs = updatedAll, 
                songs = updatedFiltered,
                playbackQueue = updatedQueue
            )
        }
        
        // 4. Update ExoPlayer's current media items so the notification/UI updates
        exoPlayer?.let { player ->
            val currentItems = _uiState.value.playbackQueue
            val mediaItems = currentItems.map { s ->
                MediaItem.Builder()
                    .setUri(s.uri)
                    .setMediaId(s.id.toString())
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(s.title)
                            .setArtist(s.artist)
                            .setAlbumTitle(s.album)
                            .setArtworkUri(s.albumArtUri)
                            .build()
                    )
                    .build()
            }
            
            val currentIdx = player.currentMediaItemIndex
            val currentPos = player.currentPosition
            player.setMediaItems(mediaItems, currentIdx, currentPos)
            player.prepare() 
        }

        // 5. Force palette update if this is the active song
        if (_uiState.value.currentSong?.id == song.id) {
            paletteCache.remove(song.id)
            loadAlbumArtPalette(song.id, newArtUri)
        }

        // 6. Save to disk
        saveSongMetadata()
    }

    override fun onCleared() {
        stopProgressTracking()
        filterJob?.cancel()
        paletteCache.clear()
        val future = controllerFuture
        if (future != null) {
            MediaController.releaseFuture(future)
        }
        exoPlayer = null
        super.onCleared()
    }
}
