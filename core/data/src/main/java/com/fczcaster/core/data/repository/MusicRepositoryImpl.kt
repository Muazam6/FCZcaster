package com.fczcaster.core.data.repository

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.fczcaster.core.audio.music.MusicPlayerEngine
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.data.local.dao.TrackDao
import com.fczcaster.core.data.mapper.toEntity
import com.fczcaster.core.data.mapper.toModel
import com.fczcaster.core.domain.repository.MusicRepository
import com.fczcaster.core.domain.repository.SettingsRepository
import com.fczcaster.core.model.AddSongsResult
import com.fczcaster.core.model.MusicLibraryState
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.RepeatMode
import com.fczcaster.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val musicPlayerEngine: MusicPlayerEngine,
    private val settingsRepository: SettingsRepository
) : MusicRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _libraryState = MutableStateFlow(MusicLibraryState())
    override val libraryState: StateFlow<MusicLibraryState> = _libraryState.asStateFlow()
    override val playbackState: StateFlow<PlaybackState> = musicPlayerEngine.playbackState

    // Declared before init {} — the init coroutines read these from a background thread.
    private val orderPrefs by lazy { context.getSharedPreferences("fcz_library_order", Context.MODE_PRIVATE) }

    /** One import at a time, or the same new file could be added twice. */
    private val importMutex = Mutex()

    @Volatile
    private var fillingMetadata = false

    init {
        scope.launch {
            trackDao.observeTracks().collect { entities ->
                val tracks = applyLibraryOrder(entities.map { it.toModel() })
                _libraryState.update { it.copy(tracks = tracks) }
                if (tracks.any { it.durationMs == 0L }) fillMissingMetadata()
            }
        }
        scope.launch {
            trackDao.observePlaylists().collect { entities ->
                val playlists = entities.map { it.toModel() }
                _libraryState.update { it.copy(playlists = playlists) }
            }
        }
        // Remember the chosen music folder across app restarts (it was saved but never read back).
        scope.launch {
            val saved = settingsRepository.musicFolderUri.first()
            if (!saved.isNullOrBlank()) {
                _libraryState.update { if (it.musicFolderUri == null) it.copy(musicFolderUri = saved) else it }
            }
        }
        musicPlayerEngine.onQueueIndexChanged = { index, track ->
            val queue = _libraryState.value.queue
            _libraryState.update {
                it.copy(
                    currentTrack = track,
                    currentQueueIndex = index,
                    upcomingTracks = if (queue.size > index + 1) queue.drop(index + 1) else emptyList()
                )
            }
        }
    }

    override suspend fun scanStorage(folderUri: String) {
        // A specific folder must always be selected first — this never scans the whole
        // device. A blank/non-folder URI is a caller bug and is simply ignored.
        if (!folderUri.startsWith("content://")) {
            AppLogger.i(TAG, "scanStorage ignored — no folder selected")
            return
        }
        _libraryState.update { it.copy(isScanning = true, musicFolderUri = folderUri) }
        try {
            val persisted = withContext(Dispatchers.IO) {
                // 1. Find audio files in the selected folder .
                settingsRepository.saveMusicFolderUri(folderUri)

                // 2. Purely additive merge — never delete or prune anything here. A scan only
                //    ever ADDS newly found tracks to the library. This is intentional: picking
                //    a different folder (or rescanning) must never wipe out music/playlists
                //    that came from a previous folder or a previous scan. Existing DB rows keep
                //    their IDs untouched, so playlists built from earlier scans stay intact.
                //    (Users can still remove tracks explicitly via "Remove"/"Clear".)
                importNewSongs(folderUri, manual = true)

                applyLibraryOrder(trackDao.getTracks().map { it.toModel() })
            }
            _libraryState.update {
                it.copy(
                    isScanning = false,
                    tracks = persisted,
                    musicFolderUri = folderUri
                )
            }
            // Never touch the queue while a song is in use: loading track 0 here cut the music
            // off on air when the RJ rescanned the folder during a show.
            val playback = musicPlayerEngine.playbackState.value
            val songInUse = playback.isPlaying || playback.positionMs > 0L
            if (persisted.isNotEmpty() && !songInUse) {
                setQueue(persisted, 0)
            }
            AppLogger.i(TAG, "Scanned ${persisted.size} tracks (smart merge — playlists preserved)")
        } catch (e: Exception) {
            AppLogger.e(TAG, "Music scan failed", e)
            _libraryState.update { it.copy(isScanning = false) }
        }
    }

    override suspend fun findNewSongs(): List<String> = withContext(Dispatchers.IO) {
        // A scan is already running: it will find the same files.
        if (importMutex.isLocked || _libraryState.value.isScanning) return@withContext emptyList()
        try {
            val folder = _libraryState.value.musicFolderUri ?: settingsRepository.musicFolderUri.first()
            val added = importNewSongs(folder, manual = false)
            // The list itself refreshes through observeTracks(). The queue is left alone.
            if (added.isNotEmpty()) AppLogger.i(TAG, "Found ${added.size} new songs")
            added.map { it.title }
        } catch (e: Exception) {
            AppLogger.w(TAG, "Check for new songs failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Adds files that are not in the library yet and returns them.
     * [manual] = the user asked for it: songs they removed earlier come back. The automatic check
     * must not bring those back, and skips files that are still being written.
     */
    private suspend fun importNewSongs(folderUri: String?, manual: Boolean): List<Track> = importMutex.withLock {
        val known = trackDao.getTracks().map { fileKey(it.uri) }.toMutableSet()
        val hidden = hiddenKeys()
        val now = System.currentTimeMillis()
        val found = mutableListOf<FoundSong>()
        if (!folderUri.isNullOrBlank()) {
            listFolder(Uri.parse(folderUri), found)
        }
        val fresh = found.filter { song ->
            val key = fileKey(song.uri)
            when {
                !manual && key in hidden -> false
                !manual && now - song.modifiedMs in 0L until STILL_WRITING_MS -> false // next check gets it
                else -> known.add(key)
            }
        }
        if (fresh.isEmpty()) return@withLock emptyList()
        val tracks = fresh.map { Track(title = it.title, artist = "Unknown Artist", uri = it.uri) }
        tracks.chunked(200).forEach { batch -> trackDao.insertTracks(batch.map { it.toEntity() }) }
        unhide(fresh.map { fileKey(it.uri) })
        tracks
    }

    private class FoundSong(val uri: String, val title: String, val modifiedMs: Long)

    /** One query per folder. DocumentFile needs several per FILE, too slow to repeat during a show. */
    private fun listFolder(tree: Uri, out: MutableList<FoundSong>) {
        val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
        while (pending.isNotEmpty()) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, pending.removeFirst())
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1)
                    if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.addLast(id)
                    } else if (isAudioFile(name)) {
                        out += FoundSong(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                            title = name.substringBeforeLast('.'),
                            modifiedMs = cursor.getLong(3)
                        )
                    }
                }
            }
        }
    }

    // Songs the user removed. Without this list the automatic check would put them straight back.
    private fun hiddenKeys(): Set<String> = orderPrefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()

    private fun hide(uris: List<String>) {
        orderPrefs.edit().putStringSet(KEY_HIDDEN, hiddenKeys() + uris.map { fileKey(it) }).apply()
    }

    private fun unhide(keys: List<String>) {
        val before = hiddenKeys()
        val after = before - keys.toSet()
        if (after.size != before.size) orderPrefs.edit().putStringSet(KEY_HIDDEN, after).apply()
    }

    override suspend fun addSongs(uris: List<String>): AddSongsResult = withContext(Dispatchers.IO) {
        importMutex.withLock { addSongsLocked(uris) }
    }

    private suspend fun addSongsLocked(uris: List<String>): AddSongsResult {
        val resolver = context.contentResolver
        val known = trackDao.getTracks().map { fileKey(it.uri) }.toMutableSet()
        val folders = resolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
        // Past its cap Android silently drops the OLDEST access grants, which would break songs
        // (or the music folder) added earlier. Stop before that.
        val cap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) 500 else 120
        var slots = cap - resolver.persistedUriPermissions.size
        var duplicates = 0
        var overLimit = 0
        val newTracks = mutableListOf<Track>()
        for (raw in uris) {
            val picked = Uri.parse(raw)
            if (!known.add(fileKey(raw))) {
                duplicates++
                continue
            }
            val viaFolder = folders.firstNotNullOfOrNull { asFolderDocument(it, picked) }
            if (viaFolder == null) {
                if (slots <= 0) {
                    overLimit++
                    continue
                }
                try {
                    resolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    slots--
                } catch (e: SecurityException) {
                    // Would play now but fail after a restart, so don't add it.
                    AppLogger.w(TAG, "No lasting access to picked song: ${e.message}")
                    continue
                }
            }
            val name = runCatching { DocumentFile.fromSingleUri(context, picked)?.name }.getOrNull()
            newTracks += Track(
                title = name?.substringBeforeLast('.')?.ifBlank { null } ?: "Unknown",
                artist = "Unknown Artist",
                uri = (viaFolder ?: picked).toString()
            )
        }
        if (newTracks.isNotEmpty()) {
            newTracks.chunked(200).forEach { batch -> trackDao.insertTracks(batch.map { it.toEntity() }) }
            unhide(newTracks.map { fileKey(it.uri) })
            val all = applyLibraryOrder(trackDao.getTracks().map { it.toModel() })
            _libraryState.update { it.copy(tracks = all) }
            // Same rule as a folder scan: never replace the queue while a song is in use.
            val playback = musicPlayerEngine.playbackState.value
            if (!playback.isPlaying && playback.positionMs == 0L) setQueue(all, 0)
        }
        AppLogger.i(TAG, "Picked songs: added=${newTracks.size} duplicates=$duplicates overLimit=$overLimit")
        return AddSongsResult(newTracks.size, duplicates, overLimit)
    }

    /** Same file -> same key, whether it was picked directly or found through a folder. */
    private fun fileKey(uri: String): String = runCatching {
        val u = Uri.parse(uri)
        "${u.authority}|${DocumentsContract.getDocumentId(u)}"
    }.getOrDefault(uri)

    /** [file] addressed through [folder] when it lies inside it: the folder's grant already covers it. */
    private fun asFolderDocument(folder: Uri, file: Uri): Uri? = runCatching {
        if (folder.authority != file.authority) return@runCatching null
        val folderId = DocumentsContract.getTreeDocumentId(folder)
        val fileId = DocumentsContract.getDocumentId(file)
        val prefix = if (folderId.endsWith(":")) folderId else "$folderId/"
        if (fileId.startsWith(prefix)) DocumentsContract.buildDocumentUriUsingTree(folder, fileId) else null
    }.getOrNull()

    /** Give back the access slot of a hand-picked song that left the library. */
    private fun releaseSongAccess(uris: List<String>) {
        val held = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }.toSet()
        uris.filter { it in held }.forEach { uri ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        val index = startIndex.coerceIn(0, maxOf(0, tracks.size - 1))
        _libraryState.update {
            it.copy(
                queue = tracks,
                currentTrack = tracks.getOrNull(index),
                currentQueueIndex = if (tracks.isEmpty()) -1 else index,
                upcomingTracks = if (tracks.size > index + 1) tracks.drop(index + 1) else emptyList()
            )
        }
        musicPlayerEngine.setQueue(tracks, index, autoPlay = false)
    }

    override suspend fun playTrack(track: Track) {
        playTrackFromLibrary(track)
    }

    override suspend fun playTrackFromLibrary(track: Track) {
        playTracksInOrder(_libraryState.value.tracks, track)
    }

    override suspend fun playTracksInOrder(
        tracks: List<Track>,
        startTrack: Track?,
        startIndex: Int?
    ) {
        if (tracks.isEmpty()) return
        val playerSettings = settingsRepository.settings.first().musicSettings
        musicPlayerEngine.setPlayerSettings(playerSettings)
        val index = when {
            startIndex != null -> startIndex.coerceIn(0, tracks.lastIndex)
            startTrack != null -> {
                tracks.indexOfFirst { it.id == startTrack.id && startTrack.id != 0L }
                    .takeIf { it >= 0 }
                    ?: tracks.indexOfFirst { it.uri == startTrack.uri }
                        .takeIf { it >= 0 }
                    ?: 0
            }
            else -> 0
        }
        _libraryState.update { it.copy(activePlaylistId = null, activePlaylistName = null) }
        setQueueAndPlay(tracks, index)
    }

    override suspend fun playPlaylist(playlistId: Long, startTrack: Track?, startIndex: Int?) {
        val entity = trackDao.getPlaylistById(playlistId) ?: return
        val playlist = entity.toModel()
        val allTracks = _libraryState.value.tracks
        // Keep duplicate entries so the same song can appear more than once.
        val playlistTracks = playlist.trackIds.mapNotNull { id ->
            allTracks.find { it.id == id }
        }
        if (playlistTracks.isEmpty()) return
        val index = when {
            startIndex != null -> startIndex.coerceIn(0, playlistTracks.lastIndex)
            startTrack != null -> {
                playlistTracks.indexOfFirst { it.id == startTrack.id && startTrack.id != 0L }
                    .takeIf { it >= 0 }
                    ?: playlistTracks.indexOfFirst { it.uri == startTrack.uri }
                        .takeIf { it >= 0 }
                    ?: 0
            }
            else -> 0
        }
        val playerSettings = settingsRepository.settings.first().musicSettings
        musicPlayerEngine.setPlayerSettings(playerSettings.copy(repeatMode = RepeatMode.ALL))
        _libraryState.update {
            it.copy(activePlaylistId = playlistId, activePlaylistName = playlist.name)
        }
        setQueueAndPlay(playlistTracks, index)
    }

    private suspend fun setQueueAndPlay(tracks: List<Track>, startIndex: Int) {
        val index = startIndex.coerceIn(0, maxOf(0, tracks.size - 1))
        _libraryState.update {
            it.copy(
                queue = tracks,
                currentTrack = tracks.getOrNull(index),
                currentQueueIndex = if (tracks.isEmpty()) -1 else index,
                upcomingTracks = if (tracks.size > index + 1) tracks.drop(index + 1) else emptyList()
            )
        }
        musicPlayerEngine.setQueue(tracks, index, autoPlay = true)
    }

    override suspend fun addToQueue(track: Track) {
        val state = _libraryState.value
        val newQueue = state.queue + track
        // Use the real position, not a search by song: a playlist may hold the same song twice.
        val startIndex = state.currentQueueIndex.takeIf { it in newQueue.indices } ?: 0
        _libraryState.update {
            it.copy(
                queue = newQueue,
                currentTrack = it.currentTrack ?: track,
                currentQueueIndex = startIndex,
                upcomingTracks = newQueue.drop(startIndex + 1)
            )
        }
        musicPlayerEngine.setQueue(newQueue, startIndex, autoPlay = false)
    }

    override suspend fun removeTrack(track: Track) {
        withContext(Dispatchers.IO) {
            if (track.id != 0L) {
                trackDao.deleteTrack(track.id)
            } else {
                trackDao.deleteTrackByUri(track.uri)
            }
            pruneTrackFromPlaylists(track.id.takeIf { it != 0L })
            releaseSongAccess(listOf(track.uri))
            hide(listOf(track.uri))
        }
        fun isRemoved(t: Track) = if (track.id != 0L) t.id == track.id else t.uri == track.uri
        val before = _libraryState.value
        val current = before.currentQueueIndex
        val removingCurrent = before.queue.getOrNull(current)?.let { isRemoved(it) } == true
        val newQueue = before.queue.filterNot { isRemoved(it) }
        val removedBefore = before.queue.take(current.coerceAtLeast(0)).count { isRemoved(it) }
        val newIndex = if (newQueue.isEmpty()) -1 else (current - removedBefore).coerceIn(0, newQueue.lastIndex)
        _libraryState.update {
            it.copy(
                tracks = it.tracks.filterNot { t -> isRemoved(t) },
                queue = newQueue,
                currentTrack = newQueue.getOrNull(newIndex),
                currentQueueIndex = newIndex,
                upcomingTracks = newQueue.drop(newIndex + 1)
            )
        }
        // Keep the player's own queue in step. Before, it still played the removed song and
        // "Up next" pointed at the wrong tracks.
        if (newQueue.size != before.queue.size) {
            val wasPlaying = musicPlayerEngine.playbackState.value.isPlaying
            if (newQueue.isEmpty()) musicPlayerEngine.stop()
            musicPlayerEngine.setQueue(newQueue, newIndex.coerceAtLeast(0), autoPlay = removingCurrent && wasPlaying)
        }
    }

    private suspend fun pruneTrackFromPlaylists(trackId: Long?) {
        if (trackId == null) return
        trackDao.getPlaylists().forEach { entity ->
            val ids = entity.toModel().trackIds
            val pruned = ids.filter { it != trackId }
            if (pruned.size != ids.size) {
                trackDao.updatePlaylist(entity.copy(trackIdsCsv = pruned.joinToString(",")))
            }
        }
    }

    override suspend fun removeAllTracks() {
        val removedUris = trackDao.getTracks().map { it.uri }
        trackDao.clearTracks()
        withContext(Dispatchers.IO) { releaseSongAccess(removedUris) }
        hide(removedUris)
        clearAllPlaylistTrackIds()
        musicPlayerEngine.stop()
        musicPlayerEngine.setQueue(emptyList()) // or Play would still start the cleared songs
        _libraryState.update {
            it.copy(
                tracks = emptyList(),
                queue = emptyList(),
                currentTrack = null,
                currentQueueIndex = -1,
                upcomingTracks = emptyList(),
                activePlaylistId = null,
                activePlaylistName = null
            )
        }
    }

    /** Empty every playlist's track list (keeps playlist names). */
    private suspend fun clearAllPlaylistTrackIds() {
        trackDao.getPlaylists().forEach { entity ->
            if (entity.trackIdsCsv.isNotBlank()) {
                trackDao.updatePlaylist(entity.copy(trackIdsCsv = ""))
            }
        }
    }

    override suspend fun createPlaylist(name: String, trackIds: List<Long>): Long {
        return trackDao.insertPlaylist(
            com.fczcaster.core.data.local.entity.PlaylistEntity(
                name = name.trim(),
                trackIdsCsv = trackIds.joinToString(","),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun deletePlaylist(id: Long) {
        trackDao.deletePlaylist(id)
        _libraryState.update {
            if (it.activePlaylistId == id) {
                it.copy(activePlaylistId = null, activePlaylistName = null)
            } else {
                it
            }
        }
    }

    override suspend fun updatePlaylistTracks(playlistId: Long, trackIds: List<Long>) {
        val entity = trackDao.getPlaylistById(playlistId) ?: return
        trackDao.updatePlaylist(entity.copy(trackIdsCsv = trackIds.joinToString(",")))
    }

    // ---------------------------------------------------------------- library order

    private fun savedOrder(): Map<Long, Int> =
        orderPrefs.getString(KEY_ORDER, "").orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
            .withIndex().associate { (i, id) -> id to i }

    /** Custom order first (as the user dragged it); tracks never ordered stay A–Z after them. */
    private fun applyLibraryOrder(tracks: List<Track>): List<Track> {
        val order = savedOrder()
        if (order.isEmpty()) return tracks
        return tracks.withIndex()
            .sortedWith(compareBy({ order[it.value.id] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    override suspend fun reorderLibrary(trackIds: List<Long>) {
        orderPrefs.edit().putString(KEY_ORDER, trackIds.joinToString(",")).apply()
        _libraryState.update { it.copy(tracks = applyLibraryOrder(it.tracks)) }
    }

    // ---------------------------------------------------------------- duration / artist

    /**
     * Folder scans only know the file name. Read real duration (and artist when the file has
     * one) in the background and store it, so lists show 03:42 instead of 00:00.
     * Files that can't be read are stored with duration −1 so they aren't retried every launch.
     */
    private fun fillMissingMetadata() {
        if (fillingMetadata) return
        fillingMetadata = true
        scope.launch {
            try {
                val pending = trackDao.getTracks().filter { it.durationMs == 0L }
                pending.chunked(25).forEach { batch ->
                    val updated = batch.map { e ->
                        val r = MediaMetadataRetriever()
                        try {
                            r.setDataSource(context, Uri.parse(e.uri))
                            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
                            val artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
                            val album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
                            e.copy(
                                durationMs = if (dur > 0) dur else -1L,
                                artist = if (artist.isNotBlank() && (e.artist.isBlank() || e.artist == "Unknown Artist")) artist else e.artist,
                                album = e.album.ifBlank { album }
                            )
                        } catch (_: Exception) {
                            e.copy(durationMs = -1L)
                        } finally {
                            try {
                                r.release()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    trackDao.insertTracks(updated)
                }
            } catch (e: Exception) {
                AppLogger.e(TAG, "Reading track durations failed", e)
            } finally {
                fillingMetadata = false
            }
        }
    }

    override suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val entity = trackDao.getPlaylistById(playlistId) ?: return
        val existing = entity.toModel().trackIds
        // Allow the same song multiple times in a playlist.
        val merged = existing + trackIds
        trackDao.updatePlaylist(entity.copy(trackIdsCsv = merged.joinToString(",")))
    }

    override fun play() {
        if (musicPlayerEngine.playbackState.value.title.isBlank() && _libraryState.value.tracks.isNotEmpty()) {
            scope.launch {
                val state = _libraryState.value
                val playlistId = state.activePlaylistId
                if (playlistId != null) {
                    playPlaylist(playlistId)
                } else {
                    setQueueAndPlay(state.tracks, 0)
                }
            }
            return
        }
        musicPlayerEngine.play()
    }

    override fun pause() = musicPlayerEngine.pause()
    override fun stop() = musicPlayerEngine.stop()
    override fun previous() = musicPlayerEngine.previous()
    override fun next() = musicPlayerEngine.next()
    override fun seekTo(positionMs: Long) = musicPlayerEngine.seekTo(positionMs)
    override fun seekBy(deltaMs: Long) = musicPlayerEngine.seekBy(deltaMs)

    override fun updatePlayerSettings(settings: MusicPlayerSettings) {
        musicPlayerEngine.setPlayerSettings(settings)
    }

    override fun release() {
        musicPlayerEngine.release()
    }

    private fun isAudioFile(name: String?): Boolean {
        if (name == null) return false
        val lower = name.lowercase()
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
            lower.endsWith(".aac") || lower.endsWith(".wav") ||
            lower.endsWith(".ogg") || lower.endsWith(".flac")
    }

    companion object {
        private const val TAG = "MusicRepository"
        private const val KEY_ORDER = "library_order"
        private const val KEY_HIDDEN = "removed_songs"
        /** A file changed this recently is probably still downloading. */
        private const val STILL_WRITING_MS = 5_000L
    }
}
