package com.fczcaster.feature.music

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlinx.coroutines.isActive
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.MusicBrowserUiState
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.Playlist
import com.fczcaster.core.model.Track
import com.fczcaster.feature.dashboard.components.FczAlbumArt
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczIconButton
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczPlayingBars
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczArtColor
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczDur

/**
 * LIBRARY tab — All tracks (with cover art), Playlists, playlist detail, select mode and the
 * "Add to playlist" sheet. Same callbacks as before; only the look changed (+ mini player).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryScreen(
    state: MusicLibraryState,
    isPlaying: Boolean = false,
    browser: MusicBrowserUiState,
    onBrowserChange: (MusicBrowserUiState) -> Unit,
    onScanDevice: () -> Unit,
    onSelectFolder: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onPlayTracksInOrder: (List<Track>, Int) -> Unit,
    onRemoveTrack: (Track) -> Unit,
    onRemoveAllTracks: () -> Unit,
    onCreatePlaylist: (String, List<Long>) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onPlayPlaylist: (playlistId: Long, startTrack: Track?, startIndex: Int?) -> Unit,
    onAddTracksToPlaylist: (Long, List<Long>) -> Unit,
    onAddTracksToExistingPlaylist: (Long, List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    nowPlayingTitle: String = "",
    nowPlayingFraction: Float = 0f,
    isLive: Boolean = false,
    onTogglePlayPause: () -> Unit = {},
    onReorderLibrary: (List<Long>) -> Unit = {}
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current

        fun update(block: MusicBrowserUiState.() -> MusicBrowserUiState) = onBrowserChange(browser.block())

        val openPlaylist = state.playlists.find { it.id == browser.openPlaylistId }
        LaunchedEffect(browser.openPlaylistId, openPlaylist) {
            if (browser.openPlaylistId != null && openPlaylist == null) onBrowserChange(browser.copy(openPlaylistId = null))
        }
        val filteredTracks = remember(state.tracks, browser.trackSearchQuery) { filterTracks(state.tracks, browser.trackSearchQuery) }
        val filteredPlaylists = remember(state.playlists, browser.playlistSearchQuery) {
            filterPlaylists(state.playlists, browser.playlistSearchQuery)
        }
        val currentUri = state.currentTrack?.uri

        fun selectedIds(): List<Long> = browser.selectedKeys.mapNotNull { resolveTrackId(it, state.tracks) }

        Column(modifier.fillMaxSize().background(c.bg)) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (openPlaylist != null) {
                    PlaylistDetail(
                        playlist = openPlaylist,
                        allTracks = state.tracks,
                        isPlaying = isPlaying,
                        nowPlayingQueueIndex = if (state.activePlaylistId == openPlaylist.id) state.currentQueueIndex else -1,
                        currentUri = currentUri,
                        onBack = { update { copy(openPlaylistId = null, trackSearchQuery = "") } },
                        onPlayAll = { onPlayPlaylist(openPlaylist.id, null, null) },
                        onShuffle = { tracks -> if (tracks.isNotEmpty()) onPlayTracksInOrder(tracks.shuffled(), 0) },
                        onQueueAll = { tracks -> tracks.forEach(onTrackClick) },
                        onPlayAt = { index -> onPlayPlaylist(openPlaylist.id, null, index) },
                        onQueueTrack = onTrackClick,
                        onReorder = { ids -> onAddTracksToPlaylist(openPlaylist.id, ids) },
                        onRemoveAt = { index ->
                            val updated = openPlaylist.trackIds.toMutableList().also { if (index in it.indices) it.removeAt(index) }
                            onAddTracksToPlaylist(openPlaylist.id, updated)
                        },
                        onAddTracks = {
                            update { copy(openPlaylistId = null, libraryTab = 0, selectMode = true, selectedKeys = emptySet()) }
                        },
                        onDelete = { onDeletePlaylist(openPlaylist.id) }
                    )
                } else {
                    if (browser.selectMode) {
                        SelectBar(
                            count = browser.selectedKeys.size,
                            onClose = { update { copy(selectMode = false, selectedKeys = emptySet()) } },
                            onSelectAll = {
                                val all = filteredTracks.map { trackSelectionKey(it) }.toSet()
                                update { copy(selectedKeys = if (selectedKeys.containsAll(all)) emptySet() else all) }
                            }
                        )
                    } else {
                        LibraryTitle(
                            onRescan = onScanDevice,
                            onSelect = { update { copy(selectMode = true, libraryTab = 0) } },
                            hasTracks = state.tracks.isNotEmpty()
                        )
                    }
                    SearchField(
                        value = if (browser.libraryTab == 0) browser.trackSearchQuery else browser.playlistSearchQuery,
                        placeholder = if (browser.libraryTab == 0) "Search ${state.tracks.size} tracks" else "Search playlists",
                        onValueChange = { q ->
                            if (browser.libraryTab == 0) update { copy(trackSearchQuery = q) } else update { copy(playlistSearchQuery = q) }
                        }
                    )
                    if (!browser.selectMode) {
                        FczSegmented(
                            options = listOf(0 to "All tracks  ${state.tracks.size}", 1 to "Playlists  ${state.playlists.size}"),
                            selected = browser.libraryTab,
                            onSelect = { t -> update { copy(libraryTab = t, trackSearchQuery = "", playlistSearchQuery = "") } },
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            fontSize = 13.sp
                        )
                    }
                    if (browser.libraryTab == 0) {
                        FolderRow(
                            folderUri = state.musicFolderUri,
                            scanning = state.isScanning,
                            playlistName = state.activePlaylistName,
                            onChangeFolder = onSelectFolder,
                            onClearAll = onRemoveAllTracks,
                            hasTracks = state.tracks.isNotEmpty()
                        )
                        TrackList(
                            tracks = filteredTracks,
                            query = browser.trackSearchQuery,
                            currentUri = currentUri,
                            isPlaying = isPlaying,
                            selectMode = browser.selectMode,
                            selectedKeys = browser.selectedKeys,
                            onToggleSelect = { key ->
                                update { copy(selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key) }
                            },
                            onQueue = onTrackClick,
                            onPlayFrom = { index -> onPlayTracksInOrder(filteredTracks, index) },
                            onRemove = onRemoveTrack,
                            canReorder = browser.trackSearchQuery.isBlank() && !browser.selectMode,
                            onReorder = onReorderLibrary,
                            modifier = Modifier.weight(1f)
                        )
                        if (browser.selectMode) {
                            FczButton(
                                text = if (browser.selectedKeys.isEmpty()) "Select tracks" else "Add ${browser.selectedKeys.size} to playlist",
                                onClick = { update { copy(showAddToPlaylistDialog = true) } },
                                modifier = Modifier.fillMaxWidth(),
                                style = FczButtonStyle.GREEN,
                                height = 44.dp,
                                fontSize = 14.sp,
                                enabled = browser.selectedKeys.isNotEmpty(),
                                icon = Icons.Default.PlaylistAdd
                            )
                        }
                    } else {
                        PlaylistList(
                            playlists = filteredPlaylists,
                            allTracks = state.tracks,
                            activePlaylistId = state.activePlaylistId,
                            onOpen = { id -> update { copy(openPlaylistId = id, trackSearchQuery = "") } },
                            onPlay = { id -> onPlayPlaylist(id, null, null) },
                            onNew = { update { copy(libraryTab = 0, selectMode = true, selectedKeys = emptySet()) } },
                            canCreate = state.tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(0.dp))
            }
            if (nowPlayingTitle.isNotBlank() && !browser.selectMode) {
                MiniPlayer(
                    title = nowPlayingTitle,
                    uri = currentUri.orEmpty(),
                    fraction = nowPlayingFraction,
                    isPlaying = isPlaying,
                    isLive = isLive,
                    onTogglePlayPause = onTogglePlayPause,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 8.dp)
                )
            }
        }

        if (browser.showAddToPlaylistDialog) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { update { copy(showAddToPlaylistDialog = false) } },
                sheetState = sheetState,
                containerColor = c.card,
                dragHandle = {
                    Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 40.dp, height = 5.dp)
                        .clip(RoundedCornerShape(3.dp)).background(c.keyBorder))
                }
            ) {
                val selectedTracks = browser.selectedKeys.mapNotNull { key -> state.tracks.find { trackSelectionKey(it) == key } }
                AddToPlaylistSheet(
                    selectedTitles = selectedTracks.map { it.title },
                    playlists = state.playlists,
                    allTracks = state.tracks,
                    name = browser.playlistName,
                    onNameChange = { n -> update { copy(playlistName = n) } },
                    onCreate = {
                        onCreatePlaylist(browser.playlistName.trim().ifBlank { "My Playlist" }, selectedIds())
                        onBrowserChange(
                            browser.copy(selectedKeys = emptySet(), selectMode = false, playlistName = "",
                                showAddToPlaylistDialog = false, libraryTab = 1)
                        )
                    },
                    onAddTo = { id ->
                        onAddTracksToExistingPlaylist(id, selectedIds())
                        onBrowserChange(
                            browser.copy(selectedKeys = emptySet(), selectMode = false, playlistName = "",
                                showAddToPlaylistDialog = false, libraryTab = 1)
                        )
                    }
                )
            }
        }
    }
}

// ------------------------------------------------------------------ headers

@Composable
private fun LibraryTitle(onRescan: () -> Unit, onSelect: () -> Unit, hasTracks: Boolean) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Library", style = FczType.heading(26.sp), color = c.ink, modifier = Modifier.weight(1f))
        FczIconButton(Icons.Default.Refresh, "Rescan music folder", onRescan)
        FczIconButton(Icons.Default.CheckBox, "Select tracks", onSelect, enabled = hasTracks)
    }
}

@Composable
private fun SelectBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF16171A))
            .padding(start = 4.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(44.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Exit selection" },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.Close, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Text("$count selected", style = FczType.heading(17.sp), color = Color.White, modifier = Modifier.weight(1f))
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).border(1.5.dp, Color(0xFF3A3F47), RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onSelectAll).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) { Text("SELECT ALL", style = FczType.label(13.sp, 1.sp), color = Color(0xFFE8EAED)) }
    }
}

@Composable
private fun SearchField(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(c.card)
            .border(1.dp, c.cardBorder, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Default.Search, null, tint = c.faint, modifier = Modifier.size(19.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = FczType.body(14.sp), color = c.faint, maxLines = 1)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = FczType.body(14.sp).copy(color = c.ink),
                cursorBrush = SolidColor(c.cyanText),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder }
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(32.dp).clickable { onValueChange("") }.semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, null, tint = c.faint, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun FolderRow(
    folderUri: String?,
    scanning: Boolean,
    playlistName: String?,
    onChangeFolder: () -> Unit,
    onClearAll: () -> Unit,
    hasTracks: Boolean
) {
    val c = LocalFcz.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Folder, null, tint = c.muted, modifier = Modifier.size(16.dp))
        Text(
            folderLabel(folderUri),
            style = FczType.num(11.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).clickable(onClick = onChangeFolder)
        )
        if (scanning) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = c.cyanText)
            Text("Scanning…", style = FczType.body(11.sp), color = c.muted)
        }
        Spacer(Modifier.weight(1f))
        if (playlistName != null) {
            Text("▶ $playlistName", style = FczType.label(12.sp, 0.6.sp), color = c.cyanText, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        Box {
            Box(Modifier.size(32.dp).clickable { menu = true }.semantics { contentDescription = "Library options" },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MoreVert, null, tint = c.muted, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Change music folder") }, onClick = { menu = false; onChangeFolder() })
                DropdownMenuItem(text = { Text("Clear library") }, enabled = hasTracks, onClick = { menu = false; onClearAll() })
            }
        }
    }
}

private fun folderLabel(uri: String?): String {
    if (uri.isNullOrBlank()) return "No folder picked · tap to choose"
    val decoded = try {
        java.net.URLDecoder.decode(uri, "UTF-8")
    } catch (_: Exception) {
        uri
    }
    return decoded.substringAfterLast(':').ifBlank { decoded.substringAfterLast('/') }.ifBlank { "Music folder" }
}

// ------------------------------------------------------------------ track list

// ------------------------------------------------------------------ drag to reorder

/**
 * Live drag-to-reorder for a LazyColumn of fixed-height rows: the dragged row follows the finger,
 * neighbours slide out of the way as it passes them, and the list auto-scrolls near the edges.
 */
private class ReorderController<T>(initial: List<T>, private val keyOf: (T) -> Any) {
    var items by mutableStateOf(initial)
    var draggingKey by mutableStateOf<Any?>(null)
    var offset by mutableFloatStateOf(0f)

    fun start(key: Any) {
        draggingKey = key
        offset = 0f
    }

    fun drag(dy: Float, rowPx: Float) {
        offset += dy
        settle(rowPx)
    }

    fun settle(rowPx: Float) {
        val key = draggingKey ?: return
        var idx = items.indexOfFirst { keyOf(it) == key }
        if (idx < 0) return
        var list = items
        while (offset > rowPx / 2f && idx < list.lastIndex) {
            list = list.toMutableList().apply { add(idx + 1, removeAt(idx)) }
            idx++
            offset -= rowPx
        }
        while (offset < -rowPx / 2f && idx > 0) {
            list = list.toMutableList().apply { add(idx - 1, removeAt(idx)) }
            idx--
            offset += rowPx
        }
        if (list !== items) items = list
    }

    fun stop() {
        draggingKey = null
        offset = 0f
    }
}

@Composable
private fun <T> AutoScrollWhileDragging(ctrl: ReorderController<T>, listState: LazyListState, rowPx: Float) {
    val key = ctrl.draggingKey
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        while (isActive) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key }
            if (item != null) {
                val top = item.offset + ctrl.offset
                val bottom = top + item.size
                val edge = rowPx
                val speed = when {
                    bottom > info.viewportEndOffset - edge -> 12f
                    top < info.viewportStartOffset + edge -> -12f
                    else -> 0f
                }
                if (speed != 0f) {
                    val used = listState.scrollBy(speed)
                    if (used != 0f) {
                        ctrl.offset += used
                        ctrl.settle(rowPx)
                    }
                }
            }
            withFrameNanos { }
        }
    }
}

private fun Modifier.rowDivider(color: Color, show: Boolean): Modifier =
    if (!show) this else drawBehind {
        drawRect(color, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
    }

/** Drag handle: starts dragging immediately (no long press needed). */
private fun Modifier.dragHandle(key: Any, enabled: Boolean, rowPx: Float, ctrl: ReorderController<*>, onDone: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(key) {
        detectDragGestures(
            onDragStart = { ctrl.start(key) },
            onDragEnd = { ctrl.stop(); onDone() },
            onDragCancel = { ctrl.stop(); onDone() },
            onDrag = { change, amount -> change.consume(); ctrl.drag(amount.y, rowPx) }
        )
    }

// ------------------------------------------------------------------ track list

private val TRACK_ROW = 54.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackList(
    tracks: List<Track>,
    query: String,
    currentUri: String?,
    isPlaying: Boolean,
    selectMode: Boolean,
    selectedKeys: Set<String>,
    onToggleSelect: (String) -> Unit,
    onQueue: (Track) -> Unit,
    onPlayFrom: (Int) -> Unit,
    onRemove: (Track) -> Unit,
    canReorder: Boolean,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    val rowPx = with(LocalDensity.current) { TRACK_ROW.toPx() }
    val ctrl = remember { ReorderController(tracks) { t: Track -> trackSelectionKey(t) } }
    LaunchedEffect(tracks) { if (ctrl.draggingKey == null) ctrl.items = tracks }
    val listState = rememberLazyListState()
    AutoScrollWhileDragging(ctrl, listState, rowPx)
    val shown = ctrl.items
    val reorderDone = {
        val ids = ctrl.items.map { it.id }.filter { it != 0L }
        if (ids != tracks.map { it.id }.filter { it != 0L }) onReorder(ids)
    }

    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).border(1.dp, c.cardBorder, RoundedCornerShape(14.dp))
    ) {
        if (shown.isEmpty()) {
            Text(
                if (query.isBlank()) "No tracks yet. Tap the folder line above to pick your music folder, then rescan."
                else "No songs match “$query”.",
                style = FczType.body(13.sp), color = c.muted, modifier = Modifier.padding(16.dp)
            )
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 10.dp)) {
            itemsIndexed(shown, key = { _, t -> trackSelectionKey(t) }) { index, track ->
                val key = trackSelectionKey(track)
                val playingThis = currentUri != null && track.uri == currentUri
                val dragging = ctrl.draggingKey == key
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                        .fillMaxWidth()
                        .height(TRACK_ROW)
                        .graphicsLayer {
                            if (dragging) {
                                translationY = ctrl.offset
                                shadowElevation = 12f
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                        }
                        .background(
                            when {
                                dragging -> c.card
                                playingThis -> c.cyan.copy(alpha = 0.08f)
                                else -> Color.Transparent
                            }
                        )
                        .rowDivider(c.hairline, !dragging && index < shown.lastIndex)
                        .combinedClickable(
                            onClick = { if (selectMode) onToggleSelect(key) else onQueue(track) },
                            onDoubleClick = { if (!selectMode) onPlayFrom(index) },
                            onLongClick = { if (!selectMode) onToggleSelect(key) }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectMode) CheckBoxBox(key in selectedKeys)
                    val bars: (@Composable () -> Unit)? = if (playingThis) {
                        { FczPlayingBars(color = Color.White, animate = isPlaying) }
                    } else {
                        null
                    }
                    FczAlbumArt(track.uri, track.title, albumArtUri = track.albumArtUri, size = 38.dp, radius = 8.dp, overlay = bars)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(track.title, style = FczType.body(13.sp, FontWeight.SemiBold),
                            color = if (playingThis) c.cyanText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (playingThis) {
                                Text(if (isPlaying) "NOW PLAYING" else "PAUSED", style = FczType.label(10.sp, 0.8.sp), color = c.cyanText)
                            }
                            Text(track.artist.ifBlank { "Unknown artist" }, style = FczType.body(11.sp), color = c.muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(fczDur(track.durationMs), style = FczType.num(10.sp), color = c.muted)
                    if (!selectMode) {
                        Box {
                            Box(Modifier.size(width = 26.dp, height = 40.dp).clickable { menu = true }
                                .semantics { contentDescription = "Options for ${track.title}" },
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MoreVert, null, tint = c.faint, modifier = Modifier.size(17.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Play from here") }, onClick = { menu = false; onPlayFrom(index) })
                                DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; onQueue(track) })
                                DropdownMenuItem(text = { Text("Add to playlist…") }, onClick = { menu = false; onToggleSelect(key) })
                                DropdownMenuItem(text = { Text("Remove from library") }, onClick = { menu = false; onRemove(track) })
                            }
                        }
                        if (canReorder) {
                            Box(
                                Modifier.size(width = 30.dp, height = TRACK_ROW)
                                    .dragHandle(key, true, rowPx, ctrl, reorderDone)
                                    .semantics { contentDescription = "Drag to reorder ${track.title}" },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.DragIndicator, null, tint = c.knobBorder, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckBoxBox(checked: Boolean) {
    val c = LocalFcz.current
    Box(
        Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (checked) c.cyanText else Color.Transparent)
            .border(2.dp, if (checked) c.cyanText else c.knobBorder, RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
    }
}

// ------------------------------------------------------------------ playlists

@Composable
private fun PlaylistCover(trackIds: List<Long>, allTracks: List<Track>, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    val covers = remember(trackIds, allTracks) { trackIds.mapNotNull { id -> allTracks.find { it.id == id } }.take(4) }
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(Color(0xFF2E3238))) {
        if (covers.isEmpty()) return@Box
        if (covers.size < 4) {
            FczAlbumArt(covers[0].uri, covers[0].title, albumArtUri = covers[0].albumArtUri, size = size, radius = 0.dp)
        } else {
            Column {
                Row {
                    FczAlbumArt(covers[0].uri, covers[0].title, albumArtUri = covers[0].albumArtUri, size = size / 2, radius = 0.dp)
                    FczAlbumArt(covers[1].uri, covers[1].title, albumArtUri = covers[1].albumArtUri, size = size / 2, radius = 0.dp)
                }
                Row {
                    FczAlbumArt(covers[2].uri, covers[2].title, albumArtUri = covers[2].albumArtUri, size = size / 2, radius = 0.dp)
                    FczAlbumArt(covers[3].uri, covers[3].title, albumArtUri = covers[3].albumArtUri, size = size / 2, radius = 0.dp)
                }
            }
        }
    }
}

@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    allTracks: List<Track>,
    activePlaylistId: Long?,
    onOpen: (Long) -> Unit,
    onPlay: (Long) -> Unit,
    onNew: () -> Unit,
    canCreate: Boolean,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp))
                    .border(1.5.dp, c.keyBorder, RoundedCornerShape(14.dp))
                    .clickable(enabled = canCreate, role = Role.Button, onClick = onNew).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Add, null, tint = c.ink, modifier = Modifier.size(22.dp))
                Text("NEW PLAYLIST", style = FczType.label(15.sp, 1.sp), color = c.ink)
                Spacer(Modifier.weight(1f))
                Text(if (canCreate) "Pick tracks" else "Scan music first", style = FczType.body(12.sp), color = c.muted)
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text("No playlists yet.", style = FczType.body(14.sp), color = c.muted, modifier = Modifier.padding(8.dp))
            }
        }
        items(playlists, key = { it.id }) { p ->
            val active = p.id == activePlaylistId
            val duration = remember(p.trackIds, allTracks) {
                p.trackIds.sumOf { id -> (allTracks.find { it.id == id }?.durationMs ?: 0L).coerceAtLeast(0L) }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card)
                    .border(1.dp, if (active) c.cyan else c.cardBorder, RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { onOpen(p.id) }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PlaylistCover(p.trackIds, allTracks, 46.dp, 10.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(p.name, style = FczType.heading(17.sp), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.trackIds.size} tracks · ${durationLabel(duration)}", style = FczType.num(11.sp), color = c.muted)
                }
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(c.green)
                        .clickable(role = Role.Button) { onPlay(p.id) }.semantics { contentDescription = "Play ${p.name}" },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.PlayArrow, null, tint = c.greenInk, modifier = Modifier.size(22.dp)) }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }
}

private data class PlaylistEntry(val key: String, val playlistIndex: Int, val queueIndex: Int, val track: Track)

private val PL_ROW = 52.dp

@Composable
private fun PlaylistDetail(
    playlist: Playlist,
    allTracks: List<Track>,
    isPlaying: Boolean,
    nowPlayingQueueIndex: Int,
    currentUri: String?,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onQueueAll: (List<Track>) -> Unit,
    onPlayAt: (Int) -> Unit,
    onQueueTrack: (Track) -> Unit,
    onReorder: (List<Long>) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onAddTracks: () -> Unit,
    onDelete: () -> Unit
) {
    val c = LocalFcz.current
    val entries = remember(playlist.trackIds, allTracks) {
        buildList {
            var q = 0
            val seen = HashMap<Long, Int>()
            playlist.trackIds.forEachIndexed { index, id ->
                val t = allTracks.find { it.id == id && id != 0L } ?: return@forEachIndexed
                val n = (seen[id] ?: 0) + 1
                seen[id] = n
                add(PlaylistEntry("$id#$n", index, q, t))
                q++
            }
        }
    }
    val totalMs = entries.sumOf { it.track.durationMs.coerceAtLeast(0L) }
    val rowPx = with(LocalDensity.current) { PL_ROW.toPx() }
    val ctrl = remember(playlist.id) { ReorderController(entries) { e: PlaylistEntry -> e.key } }
    LaunchedEffect(entries) { if (ctrl.draggingKey == null) ctrl.items = entries }
    val listState = rememberLazyListState()
    AutoScrollWhileDragging(ctrl, listState, rowPx)
    var menu by remember { mutableStateOf(false) }
    val reorderDone = {
        val ids = ctrl.items.map { it.track.id }
        if (ids != entries.map { it.track.id }) onReorder(ids)
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FczIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to playlists", onBack)
        Text("PLAYLISTS", style = FczType.label(12.sp, 1.4.sp), color = c.muted, modifier = Modifier.weight(1f))
        Box {
            FczIconButton(Icons.Default.MoreVert, "Playlist options", { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Add tracks") }, onClick = { menu = false; onAddTracks() })
                DropdownMenuItem(text = { Text("Delete playlist") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }

    FczDisplay(Modifier.fillMaxWidth(), radius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PlaylistCover(playlist.trackIds, allTracks, 64.dp, 12.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("PLAYLIST", style = FczType.label(10.sp, 1.6.sp), color = c.displayCyan)
                Text(playlist.name, style = FczType.heading(22.sp), color = c.displayInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${entries.size} tracks · ${durationLabel(totalMs)}", style = FczType.num(10.sp), color = c.displayDim)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FczButton("Play all", onPlayAll, Modifier.weight(1f), style = FczButtonStyle.GREEN, height = 40.dp,
                icon = Icons.Default.PlayArrow, enabled = entries.isNotEmpty())
            DarkSquare(Icons.Default.Shuffle, "Shuffle play") { onShuffle(entries.map { it.track }) }
            DarkSquare(Icons.Default.PlaylistAdd, "Add all to queue") { onQueueAll(entries.map { it.track }) }
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FczLabel("Tracks · drag ≡ to reorder", Modifier.weight(1f))
        Text(
            "+ ADD TRACKS", style = FczType.label(12.sp, 1.sp), color = c.cyanText,
            modifier = Modifier.clickable(role = Role.Button, onClick = onAddTracks).padding(vertical = 6.dp)
        )
    }

    Box(
        Modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(c.card)
            .border(1.dp, c.cardBorder, RoundedCornerShape(14.dp))
    ) {
        if (entries.isEmpty()) {
            Text("This playlist is empty. Tap + Add tracks.", style = FczType.body(13.sp), color = c.muted,
                modifier = Modifier.padding(16.dp))
        }
        val shown = ctrl.items
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 10.dp)) {
            itemsIndexed(shown, key = { _, e -> e.key }) { i, entry ->
                val dragging = ctrl.draggingKey == entry.key
                val current = if (nowPlayingQueueIndex >= 0) nowPlayingQueueIndex == entry.queueIndex
                else currentUri != null && entry.track.uri == currentUri && shown.indexOfFirst { it.track.uri == currentUri } == i
                Row(
                    Modifier
                        .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                        .fillMaxWidth()
                        .height(PL_ROW)
                        .graphicsLayer {
                            if (dragging) {
                                translationY = ctrl.offset
                                shadowElevation = 12f
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                        }
                        .background(
                            when {
                                dragging -> c.card
                                current -> c.cyan.copy(alpha = 0.08f)
                                else -> Color.Transparent
                            }
                        )
                        .rowDivider(c.hairline, !dragging && i < shown.lastIndex)
                        .pointerInput(entry.key) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { ctrl.start(entry.key) },
                                onDragCancel = { ctrl.stop(); reorderDone() },
                                onDragEnd = { ctrl.stop(); reorderDone() },
                                onDrag = { change, amount -> change.consume(); ctrl.drag(amount.y, rowPx) }
                            )
                        }
                        .combinedClickableCompat(onClick = { onQueueTrack(entry.track) }, onDoubleClick = { onPlayAt(entry.queueIndex) }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterStart) {
                        if (current) {
                            FczPlayingBars(color = c.cyanText, animate = isPlaying)
                        } else {
                            Text("%02d".format(i + 1), style = FczType.num(11.sp), color = c.faint)
                        }
                    }
                    FczAlbumArt(entry.track.uri, entry.track.title, albumArtUri = entry.track.albumArtUri, size = 34.dp, radius = 7.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.track.title, style = FczType.body(13.sp, FontWeight.SemiBold),
                            color = if (current) c.cyanText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.track.artist, style = FczType.body(11.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(fczDur(entry.track.durationMs), style = FczType.num(10.sp), color = c.muted)
                    Box(Modifier.size(width = 26.dp, height = 40.dp).clickable { onRemoveAt(entry.playlistIndex) }
                        .semantics { contentDescription = "Remove ${entry.track.title} from playlist" },
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, null, tint = c.faint, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        Modifier.size(width = 30.dp, height = PL_ROW)
                            .dragHandle(entry.key, true, rowPx, ctrl, reorderDone)
                            .semantics { contentDescription = "Drag to reorder ${entry.track.title}" },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.DragIndicator, null, tint = c.knobBorder, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onDoubleClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onDoubleClick = onDoubleClick)

@Composable
private fun DarkSquare(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 46.dp, height = 40.dp).clip(RoundedCornerShape(11.dp))
            .border(1.5.dp, Color(0xFF3A3F47), RoundedCornerShape(11.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color(0xFFE8EAED), modifier = Modifier.size(20.dp)) }
}

// ------------------------------------------------------------------ add-to-playlist sheet

@Composable
private fun AddToPlaylistSheet(
    selectedTitles: List<String>,
    playlists: List<Playlist>,
    allTracks: List<Track>,
    name: String,
    onNameChange: (String) -> Unit,
    onCreate: () -> Unit,
    onAddTo: (Long) -> Unit
) {
    val c = LocalFcz.current
    var picked by remember { mutableStateOf(playlists.firstOrNull()?.id) }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Add ${selectedTitles.size} track${if (selectedTitles.size == 1) "" else "s"} to…", style = FczType.heading(22.sp), color = c.ink)
            Text(selectedTitles.take(3).joinToString(", ") + if (selectedTitles.size > 3) " +${selectedTitles.size - 3}" else "",
                style = FczType.body(13.sp), color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(13.dp)).border(1.5.dp, c.keyBorder, RoundedCornerShape(13.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Add, null, tint = c.faint, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (name.isEmpty()) Text("New playlist name", style = FczType.body(15.sp), color = c.faint)
                    BasicTextField(
                        value = name, onValueChange = onNameChange, singleLine = true,
                        textStyle = FczType.body(15.sp).copy(color = c.ink), cursorBrush = SolidColor(c.cyanText),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "New playlist name" }
                    )
                }
            }
            FczButton("Create", onCreate, height = 48.dp)
        }
        if (playlists.isNotEmpty()) {
            FczLabel("Or add to existing")
            Column {
                playlists.forEach { p ->
                    val on = picked == p.id
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                    Row(
                        Modifier.fillMaxWidth().height(58.dp).clickable(role = Role.RadioButton) { picked = p.id },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlaylistCover(p.trackIds, allTracks, 40.dp, 10.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(p.name, style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink, maxLines = 1)
                            Text("${p.trackIds.size} tracks", style = FczType.num(11.sp), color = c.muted)
                        }
                        Box(
                            Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) c.cyanText else c.knobBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(c.cyanText)) }
                    }
                }
            }
            val target = playlists.find { it.id == picked }
            FczButton(
                text = if (target != null) "Add to ${target.name}" else "Pick a playlist",
                onClick = { target?.let { onAddTo(it.id) } },
                modifier = Modifier.fillMaxWidth(),
                style = FczButtonStyle.GREEN,
                height = 52.dp,
                fontSize = 16.sp,
                enabled = target != null
            )
        }
    }
}

// ------------------------------------------------------------------ mini player

@Composable
private fun MiniPlayer(
    title: String,
    uri: String,
    fraction: Float,
    isPlaying: Boolean,
    isLive: Boolean,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(c.display).padding(start = 7.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FczAlbumArt(uri, title, size = 36.dp, radius = 8.dp,
            overlay = { FczPlayingBars(color = Color.White, animate = isPlaying) })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = FczType.body(13.sp, FontWeight.SemiBold), color = c.displayInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(c.displayLine)) {
                Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(c.green))
            }
        }
        if (isLive) {
            Text("ON AIR", style = FczType.label(11.sp, 1.2.sp), color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.red).padding(horizontal = 7.dp, vertical = 4.dp))
        }
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(c.displayInk)
                .clickable(role = Role.Button, onClick = onTogglePlayPause)
                .semantics { contentDescription = if (isPlaying) "Pause" else "Play" },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = c.display, modifier = Modifier.size(20.dp))
        }
    }
}

// ------------------------------------------------------------------ helpers

private fun trackSelectionKey(track: Track): String = if (track.id != 0L) "id:${track.id}" else "uri:${track.uri}"

private fun resolveTrackId(key: String, tracks: List<Track>): Long? = when {
    key.startsWith("id:") -> key.removePrefix("id:").toLongOrNull()
    key.startsWith("uri:") -> tracks.find { it.uri == key.removePrefix("uri:") }?.id?.takeIf { it != 0L }
    else -> null
}

private fun durationLabel(ms: Long): String {
    val totalMin = ms / 60_000
    return if (totalMin >= 60) "${totalMin / 60} h ${totalMin % 60} m" else "$totalMin m"
}

private fun filterTracks(tracks: List<Track>, query: String): List<Track> {
    val q = query.trim()
    if (q.isEmpty()) return tracks
    return tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
}

private fun filterPlaylists(playlists: List<Playlist>, query: String): List<Playlist> {
    val q = query.trim()
    if (q.isEmpty()) return playlists
    return playlists.filter { it.name.contains(q, ignoreCase = true) }
}

@Suppress("unused")
private fun colorFor(track: Track) = fczArtColor(track.title)
