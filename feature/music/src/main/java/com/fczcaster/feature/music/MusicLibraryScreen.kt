package com.fczcaster.feature.music

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.fczcaster.core.model.MusicBrowserUiState
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.Playlist
import com.fczcaster.core.model.Track
import com.fczcaster.feature.dashboard.FczSheetHandle
import com.fczcaster.feature.dashboard.components.FczAlbumArt
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczColors
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczEntranceScope
import com.fczcaster.feature.dashboard.components.FczIconButton
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczKey
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczPlayingBars
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczArtColor
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczDisplaySurface
import com.fczcaster.feature.dashboard.components.fczDur
import com.fczcaster.feature.dashboard.components.fczEdge
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczPress
import com.fczcaster.feature.dashboard.components.fczSpringTo
import com.fczcaster.feature.dashboard.components.fczSurface
import kotlinx.coroutines.isActive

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
    onReorderLibrary: (List<Long>) -> Unit = {},
    /** Opens the system picker for one or many songs. */
    onAddSongs: () -> Unit = {}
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

        val navSpace = LocalFczNavSpace.current
        // Lists run on behind the glass footer; this is the room their last row needs.
        val listEnd = navSpace + 4.dp
        Box(modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (openPlaylist != null) FczEntranceScope("playlist ${openPlaylist.id}") {
                    PlaylistDetail(
                        listEnd = listEnd,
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
                            onSelect = { update { copy(selectMode = true, libraryTab = 0) } },
                            hasTracks = state.tracks.isNotEmpty(),
                            onAddSongs = onAddSongs,
                            onClearAll = onRemoveAllTracks
                        )
                    }
                    if (!browser.selectMode) {
                        FczSegmented(
                            options = listOf(0 to "All songs", 1 to "Playlists"),
                            selected = browser.libraryTab,
                            onSelect = { t -> update { copy(libraryTab = t, trackSearchQuery = "", playlistSearchQuery = "") } },
                            modifier = Modifier.fillMaxWidth(),
                            height = 44.dp,
                            fontSize = 13.sp
                        )
                    }
                    SearchField(
                        value = if (browser.libraryTab == 0) browser.trackSearchQuery else browser.playlistSearchQuery,
                        placeholder = if (browser.libraryTab == 0) "Search ${state.tracks.size} songs or artists" else "Search playlists",
                        onValueChange = { q ->
                            if (browser.libraryTab == 0) update { copy(trackSearchQuery = q) } else update { copy(playlistSearchQuery = q) }
                        }
                    )
                    if (browser.libraryTab == 0) {
                        state.activePlaylistName?.let { name ->
                            Text("▶ $name", style = FczType.label(12.sp, 0.6.sp), color = c.cyanText, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                        }
                        TrackList(
                            listEnd = listEnd,
                            tracks = filteredTracks,
                            query = browser.trackSearchQuery,
                            currentUri = currentUri,
                            isPlaying = isPlaying,
                            selectMode = browser.selectMode,
                            selectedKeys = browser.selectedKeys,
                            onToggleSelect = { key ->
                                // Long-press and "Add to playlist…" arrive here with selection still off:
                                // switch it on, or nothing visible happens.
                                update {
                                    if (!selectMode) copy(selectMode = true, selectedKeys = setOf(key))
                                    else copy(selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key)
                                }
                            },
                            onQueue = onTrackClick,
                            onPlayFrom = { index -> onPlayTracksInOrder(filteredTracks, index) },
                            onRemove = onRemoveTrack,
                            canReorder = browser.trackSearchQuery.isBlank() && !browser.selectMode,
                            onReorder = onReorderLibrary,
                            onPickSongs = onAddSongs,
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
                                icon = FczIcons.ListAdd
                            )
                            Spacer(Modifier.height(navSpace))
                        }
                    } else {
                        FczEntranceScope("playlists") { PlaylistList(
                            listEnd = listEnd,
                            playlists = filteredPlaylists,
                            allTracks = state.tracks,
                            activePlaylistId = state.activePlaylistId,
                            onOpen = { id -> update { copy(openPlaylistId = id, trackSearchQuery = "") } },
                            onPlay = { id -> onPlayPlaylist(id, null, null) },
                            onNew = { update { copy(libraryTab = 0, selectMode = true, selectedKeys = emptySet()) } },
                            canCreate = state.tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) }
                    }
                }
            }
        }

        if (browser.showAddToPlaylistDialog) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { update { copy(showAddToPlaylistDialog = false) } },
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = c.bg,
                contentColor = c.ink,
                dragHandle = { FczSheetHandle() }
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
private fun LibraryTitle(
    onSelect: () -> Unit,
    hasTracks: Boolean,
    onAddSongs: () -> Unit,
    onClearAll: () -> Unit
) {
    val c = LocalFcz.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().fczEnter().padding(top = 8.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Library", style = FczType.heading(29.sp), color = c.ink, modifier = Modifier.weight(1f))
        FczButton("Select", onSelect, style = FczButtonStyle.OUTLINE, height = 38.dp, enabled = hasTracks)
        FczIconButton(FczIcons.Plus, "Add songs", onAddSongs, filled = true)
        Box {
            FczIconButton(FczIcons.More, "Library options", { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Clear library") }, enabled = hasTracks, onClick = { menu = false; onClearAll() })
            }
        }
    }
}

@Composable
private fun SelectBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(42.dp).fczDisplaySurface(c, 14.dp)
            .padding(start = 4.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(44.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Exit selection" },
            contentAlignment = Alignment.Center
        ) { Icon(FczIcons.Close, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        Text("$count selected", style = FczType.heading(17.sp), color = Color.White, modifier = Modifier.weight(1f))
        FczKey(onSelectAll, Modifier.height(32.dp), face = Color(0xFF3A404A), side = Color(0xFF050607), radius = 10.dp, depth = 2.dp) {
            Text("Select all", style = FczType.body(13.sp, FontWeight.Bold), color = Color.White, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun SearchField(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    val c = LocalFcz.current
    Row(
        Modifier.fillMaxWidth().fczEnter().height(40.dp).clip(RoundedCornerShape(13.dp)).background(c.track).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(FczIcons.Search, null, tint = c.faint, modifier = Modifier.size(19.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = FczType.body(14.sp), color = c.soft, maxLines = 1)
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
                Icon(FczIcons.Close, null, tint = c.faint, modifier = Modifier.size(16.dp))
            }
        }
    }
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

private val TRACK_ROW = 60.dp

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
    onPickSongs: () -> Unit,
    listEnd: Dp,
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
        modifier.fillMaxWidth().fczEnter()
            .fczSheetSurface(c)
    ) {
        if (shown.isEmpty()) {
            if (query.isBlank()) {
                EmptyLibrary(onPickSongs)
            } else {
                Text(
                    "No songs match “$query”.",
                    style = FczType.body(13.sp), color = c.muted, modifier = Modifier.padding(16.dp)
                )
            }
        } else LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 7.dp, end = 7.dp, top = 5.dp, bottom = listEnd)) {
            itemsIndexed(shown, key = { _, t -> trackSelectionKey(t) }) { index, track ->
                val key = trackSelectionKey(track)
                val playingThis = currentUri != null && track.uri == currentUri
                val dragging = ctrl.draggingKey == key
                var menu by remember { mutableStateOf(false) }
                val lift = fczSpringTo(if (dragging) 1f else 0f, damping = 0.5f, stiffness = 420f, label = "lift")
                Row(
                    Modifier
                        .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                        .fillMaxWidth()
                        .height(TRACK_ROW)
                        .fczEnter(fromSide = true)
                        .fczLift(lift) { if (dragging) ctrl.offset else 0f }
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            when {
                                dragging -> SolidColor(c.card)
                                playingThis -> Brush.horizontalGradient(listOf(c.cyanText.copy(alpha = 0.20f), c.cyanText.copy(alpha = 0.06f)))
                                else -> SolidColor(Color.Transparent)
                            }
                        )
                                                .combinedClickable(
                            onClick = { if (selectMode) onToggleSelect(key) else onQueue(track) },
                            onDoubleClick = { if (!selectMode) onPlayFrom(index) },
                            onLongClick = { if (!selectMode) onToggleSelect(key) }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Spacer(Modifier.width(0.dp))
                    if (selectMode) CheckBoxBox(key in selectedKeys)
                    val bars: (@Composable () -> Unit)? = if (playingThis) {
                        { FczPlayingBars(color = Color.White, animate = isPlaying) }
                    } else {
                        null
                    }
                    FczAlbumArt(track.uri, track.title, albumArtUri = track.albumArtUri, size = 44.dp, radius = 11.dp, overlay = bars)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(track.title, style = FczType.body(14.sp, FontWeight.Bold),
                            color = if (playingThis) c.cyanText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (playingThis) {
                                Text(if (isPlaying) "Playing" else "Paused", style = FczType.body(12.sp, FontWeight.Bold), color = c.cyanText)
                            }
                            Text(track.artist.ifBlank { "Unknown artist" }, style = FczType.body(12.sp), color = c.muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(fczDur(track.durationMs), style = FczType.num(12.sp), color = c.muted)
                    if (!selectMode) {
                        Box {
                            Box(Modifier.size(width = 26.dp, height = 40.dp).clickable { menu = true }
                                .semantics { contentDescription = "Options for ${track.title}" },
                                contentAlignment = Alignment.Center) {
                                Icon(FczIcons.More, null, tint = c.faint, modifier = Modifier.size(17.dp))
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
                            ) { Icon(FczIcons.Grip, null, tint = c.muted, modifier = Modifier.size(20.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/** First start: say what is missing and how to add it. */
@Composable
private fun EmptyLibrary(onPickSongs: () -> Unit) {
    val c = LocalFcz.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("No music yet", style = FczType.heading(20.sp), color = c.ink) }
        item {
            Text(
                "Pick one or many songs from your phone. Add more any time with +, even during a show.",
                style = FczType.body(13.sp), color = c.muted
            )
        }
        item {
            FczButton("Add songs", onPickSongs, Modifier.fillMaxWidth(), style = FczButtonStyle.GREEN, height = 48.dp,
                fontSize = 15.sp, icon = FczIcons.Music)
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
        if (checked) Icon(FczIcons.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
    }
}

// ------------------------------------------------------------------ playlists

/** Cover for a playlist: a mosaic of its first songs. With [stacked], two more covers peek out behind it. */
@Composable
private fun PlaylistCover(trackIds: List<Long>, allTracks: List<Track>, size: Dp, radius: Dp, stacked: Boolean = false) {
    val covers = remember(trackIds, allTracks) { trackIds.mapNotNull { id -> allTracks.find { it.id == id } }.take(4) }
    Box(contentAlignment = Alignment.BottomCenter) {
        if (stacked) {
            listOf(2, 1).forEach { k ->
                val t = covers.getOrNull(k) ?: covers.firstOrNull()
                Box(
                    Modifier.graphicsLayer {
                        val s = 1f - 0.09f * k
                        scaleX = s
                        scaleY = s
                        translationY = -(size.toPx() * 0.085f * k + size.toPx() * 0.045f * k)
                        alpha = if (k == 2) 0.5f else 0.8f
                    }.size(size).clip(RoundedCornerShape(radius)).background(Color(0xFF3A404A))
                ) { if (t != null) FczAlbumArt(t.uri, t.title, albumArtUri = t.albumArtUri, size = size, radius = radius) }
            }
        }
        Box(
            Modifier.size(size).then(if (stacked) Modifier.shadow(8.dp, RoundedCornerShape(radius)) else Modifier)
                .clip(RoundedCornerShape(radius)).background(Color(0xFF2E3238))
        ) {
            if (covers.isNotEmpty() && covers.size < 4) {
                FczAlbumArt(covers[0].uri, covers[0].title, albumArtUri = covers[0].albumArtUri, size = size, radius = 0.dp)
            } else if (covers.size >= 4) {
                Column {
                    for (r in 0..1) Row {
                        for (k in 0..1) covers[r * 2 + k].let { FczAlbumArt(it.uri, it.title, albumArtUri = it.albumArtUri, size = size / 2, radius = 0.dp) }
                    }
                }
            } else {
                Icon(FczIcons.Music, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center).size(size * 0.4f))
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
    listEnd: Dp,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = listEnd), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().fczEnter().fczPress(onNew, enabled = canCreate, scale = 0.97f).height(46.dp).fczSurface(c, 14.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(FczIcons.Plus, null, tint = c.ink, modifier = Modifier.size(20.dp))
                Text("New playlist", style = FczType.body(14.5.sp, FontWeight.Bold), color = c.ink)
                Spacer(Modifier.weight(1f))
                Text(if (canCreate) "Pick songs" else "Add music first", style = FczType.body(12.sp), color = c.muted)
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text("No playlists yet.", style = FczType.body(14.sp), color = c.muted, modifier = Modifier.padding(8.dp))
            }
        }
        items(playlists.chunked(2), key = { it.first().id }) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { p ->
                    PlaylistTile(p, allTracks, p.id == activePlaylistId, { onOpen(p.id) }, { onPlay(p.id) }, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A playlist as a stack of covers. Tap to open, the round key plays it. */
@Composable
private fun PlaylistTile(p: Playlist, allTracks: List<Track>, active: Boolean, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier) {
    val c = LocalFcz.current
    val duration = remember(p.trackIds, allTracks) {
        p.trackIds.sumOf { id -> (allTracks.find { it.id == id }?.durationMs ?: 0L).coerceAtLeast(0L) }
    }
    Column(modifier.fczEnter().fczPress(onOpen, scale = 0.95f)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 26.dp, start = 5.dp, end = 5.dp), contentAlignment = Alignment.BottomCenter) {
            PlaylistCover(p.trackIds, allTracks, maxWidth, 18.dp, stacked = true)
            Box(Modifier.align(Alignment.BottomEnd).padding(9.dp)) {
                FczKey(onPlay, Modifier.size(width = 38.dp, height = 41.dp), face = c.green, side = Color(0xFF1C8353), radius = 19.dp,
                    contentDescription = "Play ${p.name}") {
                    Icon(FczIcons.Play, null, tint = c.greenInk, modifier = Modifier.size(21.dp))
                }
            }
        }
        Text(p.name, style = FczType.heading(19.sp), color = if (active) c.cyanText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 9.dp))
        Text("${p.trackIds.size} songs · ${durationLabel(duration)}", style = FczType.num(12.sp), color = c.soft, maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp))
    }
}

private data class PlaylistEntry(val key: String, val playlistIndex: Int, val queueIndex: Int, val track: Track)

private val PL_ROW = 56.dp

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
    onDelete: () -> Unit,
    listEnd: Dp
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
        Modifier.fillMaxWidth().fczEnter().padding(top = 8.dp).height(42.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FczIconButton(FczIcons.Back, "Back to playlists", onBack)
        Text("Playlist", style = FczType.heading(26.sp), color = c.ink, modifier = Modifier.weight(1f))
        Box {
            FczIconButton(FczIcons.More, "Playlist options", { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Add tracks") }, onClick = { menu = false; onAddTracks() })
                DropdownMenuItem(text = { Text("Delete playlist") }, leadingIcon = { Icon(FczIcons.Trash, null) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }

    FczDisplay(Modifier.fillMaxWidth(), radius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 20.dp, start = 4.dp, end = 4.dp)) { PlaylistCover(playlist.trackIds, allTracks, 84.dp, 15.dp, stacked = true) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(playlist.name, style = FczType.heading(25.sp), color = c.displayInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${entries.size} songs · ${durationLabel(totalMs)}", style = FczType.num(12.5.sp), color = c.displayDim)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FczButton("Play all", onPlayAll, Modifier.weight(1f), style = FczButtonStyle.GREEN, height = 40.dp,
                icon = FczIcons.Play, enabled = entries.isNotEmpty())
            DarkSquare(FczIcons.Shuffle, "Shuffle play") { onShuffle(entries.map { it.track }) }
            DarkSquare(FczIcons.ListAdd, "Add all to queue") { onQueueAll(entries.map { it.track }) }
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FczLabel("Songs", Modifier.weight(1f))
        Text(
            "+ Add songs", style = FczType.body(13.5.sp, FontWeight.Bold), color = c.cyanText,
            modifier = Modifier.clickable(role = Role.Button, onClick = onAddTracks).padding(vertical = 6.dp)
        )
    }

    Box(
        Modifier.fillMaxWidth().fillMaxHeight().fczEnter().fczSheetSurface(c)
    ) {
        if (entries.isEmpty()) {
            Text("This playlist is empty. Tap + Add tracks.", style = FczType.body(13.sp), color = c.muted,
                modifier = Modifier.padding(16.dp))
        }
        val shown = ctrl.items
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 7.dp, end = 7.dp, top = 5.dp, bottom = listEnd)) {
            itemsIndexed(shown, key = { _, e -> e.key }) { i, entry ->
                val dragging = ctrl.draggingKey == entry.key
                val current = if (nowPlayingQueueIndex >= 0) nowPlayingQueueIndex == entry.queueIndex
                else currentUri != null && entry.track.uri == currentUri && shown.indexOfFirst { it.track.uri == currentUri } == i
                val lift = fczSpringTo(if (dragging) 1f else 0f, damping = 0.5f, stiffness = 420f, label = "lift")
                Row(
                    Modifier
                        .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                        .fillMaxWidth()
                        .height(PL_ROW)
                        .fczEnter(fromSide = true)
                        .fczLift(lift) { if (dragging) ctrl.offset else 0f }
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            when {
                                dragging -> SolidColor(c.card)
                                current -> Brush.horizontalGradient(listOf(c.cyanText.copy(alpha = 0.20f), c.cyanText.copy(alpha = 0.06f)))
                                else -> SolidColor(Color.Transparent)
                            }
                        )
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
                    Box(Modifier.width(26.dp).padding(start = 5.dp), contentAlignment = Alignment.CenterStart) {
                        if (current) {
                            FczPlayingBars(color = c.cyanText, animate = isPlaying)
                        } else {
                            Text("%02d".format(i + 1), style = FczType.num(11.sp), color = c.soft)
                        }
                    }
                    FczAlbumArt(entry.track.uri, entry.track.title, albumArtUri = entry.track.albumArtUri, size = 38.dp, radius = 10.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(entry.track.title, style = FczType.body(14.sp, FontWeight.Bold),
                            color = if (current) c.cyanText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(entry.track.artist, style = FczType.body(12.sp), color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(fczDur(entry.track.durationMs), style = FczType.num(12.sp), color = c.muted)
                    Box(Modifier.size(width = 26.dp, height = 40.dp).clickable { onRemoveAt(entry.playlistIndex) }
                        .semantics { contentDescription = "Remove ${entry.track.title} from playlist" },
                        contentAlignment = Alignment.Center) {
                        Icon(FczIcons.Close, null, tint = c.faint, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        Modifier.size(width = 30.dp, height = PL_ROW)
                            .dragHandle(entry.key, true, rowPx, ctrl, reorderDone)
                            .semantics { contentDescription = "Drag to reorder ${entry.track.title}" },
                        contentAlignment = Alignment.Center
                    ) { Icon(FczIcons.Grip, null, tint = c.muted, modifier = Modifier.size(20.dp)) }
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
    FczKey(onClick, Modifier.size(width = 44.dp, height = 40.dp), face = Color(0xFF3A404A), side = Color(0xFF050607), radius = 12.dp,
        contentDescription = desc) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp)) }
}

/** Card that reaches down behind the footer: only its top corners are round. */
private fun Modifier.fczSheetSurface(c: FczColors): Modifier {
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    return clip(shape).background(c.card).fczEdge(c, 18.dp)
}

/** Dragged row: grows, tilts and casts a shadow while it follows the finger. */
private fun Modifier.fczLift(lift: State<Float>, offset: () -> Float): Modifier = graphicsLayer {
    val v = lift.value
    translationY = offset()
    shadowElevation = 14.dp.toPx() * v.coerceAtLeast(0f)
    shape = RoundedCornerShape(13.dp)
    scaleX = 1f + 0.03f * v
    scaleY = 1f + 0.03f * v
    rotationZ = -1f * v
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
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Add ${selectedTitles.size} track${if (selectedTitles.size == 1) "" else "s"} to…", style = FczType.heading(22.sp), color = c.ink)
            Text(selectedTitles.take(3).joinToString(", ") + if (selectedTitles.size > 3) " +${selectedTitles.size - 3}" else "",
                style = FczType.body(13.sp), color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(c.track)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(FczIcons.Plus, null, tint = c.faint, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (name.isEmpty()) Text("New playlist name", style = FczType.body(15.sp), color = c.soft)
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
