package com.fczcaster.core.data.repository

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.fczcaster.core.audio.music.MusicPlayerEngine
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.data.local.dao.TrackDao
import com.fczcaster.core.data.mapper.toEntity
import com.fczcaster.core.data.mapper.toModel
import com.fczcaster.core.domain.repository.MusicRepository
import com.fczcaster.core.domain.repository.SettingsRepository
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
                // 1. Scan the selected folder for audio files.
                val scanned = mutableListOf<Track>()
                scanDocumentFolder(Uri.parse(folderUri), scanned)
                settingsRepository.saveMusicFolderUri(folderUri)

                // 2. Purely additive merge — never delete or prune anything here. A scan only
                //    ever ADDS newly found tracks to the library. This is intentional: picking
                //    a different folder (or rescanning) must never wipe out music/playlists
                //    that came from a previous folder or a previous scan. Existing DB rows keep
                //    their IDs untouched, so playlists built from earlier scans stay intact.
                //    (Users can still remove tracks explicitly via "Remove"/"Clear".)
                val existingUris = trackDao.getTracks().map { it.uri }.toSet()
                val newTracks = scanned.filter { it.uri !in existingUris }
                if (newTracks.isNotEmpty()) {
                    newTracks.chunked(200).forEach { batch ->
                        trackDao.insertTracks(batch.map { it.toEntity() })
                    }
                }

                applyLibraryOrder(trackDao.getTracks().map { it.toModel() })
            }
            _libraryState.update {
                it.copy(
                    isScanning = false,
                    tracks = persisted,
                    musicFolderUri = folderUri
                )
            }
            if (persisted.isNotEmpty()) {
                setQueue(persisted, 0)
            }
            AppLogger.i(TAG, "Scanned ${persisted.size} tracks (smart merge — playlists preserved)")
        } catch (e: Exception) {
            AppLogger.e(TAG, "Music scan failed", e)
            _libraryState.update { it.copy(isScanning = false) }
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
        val currentQueue = _libraryState.value.queue
        val currentTrack = _libraryState.value.currentTrack
        val newQueue = if (currentQueue.isEmpty()) listOf(track) else currentQueue + track
        val startIndex = currentTrack?.let { ct ->
            newQueue.indexOfFirst { it.id == ct.id && ct.id != 0L }
                .takeIf { it >= 0 }
                ?: newQueue.indexOfFirst { it.uri == ct.uri }
        } ?: 0
        _libraryState.update {
            it.copy(
                queue = newQueue,
                currentTrack = it.currentTrack ?: track,
                upcomingTracks = newQueue.drop(startIndex + 1)
            )
        }
        musicPlayerEngine.setQueue(newQueue, startIndex.coerceAtLeast(0), autoPlay = false)
    }

    override suspend fun removeTrack(track: Track) {
        withContext(Dispatchers.IO) {
            if (track.id != 0L) {
                trackDao.deleteTrack(track.id)
            } else {
                trackDao.deleteTrackByUri(track.uri)
            }
            pruneTrackFromPlaylists(track.id.takeIf { it != 0L })
        }
        val remaining = _libraryState.value.tracks.filter { t ->
            if (track.id != 0L) t.id != track.id else t.uri != track.uri
        }
        _libraryState.update {
            it.copy(
                tracks = remaining,
                queue = it.queue.filter { t ->
                    if (track.id != 0L) t.id != track.id else t.uri != track.uri
                }
            )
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
        trackDao.clearTracks()
        clearAllPlaylistTrackIds()
        musicPlayerEngine.stop()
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

    private fun scanDocumentFolder(folderUri: Uri, tracks: MutableList<Track>) {
        val root = DocumentFile.fromTreeUri(context, folderUri)
        if (root == null) {
            AppLogger.e(TAG, "Cannot access selected folder: $folderUri")
            return
        }
        scanDocumentFileRecursive(root, tracks)
    }

    private fun scanDocumentFileRecursive(file: DocumentFile, tracks: MutableList<Track>) {
        file.listFiles().forEach { child ->
            if (child.isDirectory) {
                scanDocumentFileRecursive(child, tracks)
            } else if (isAudioFile(child.name)) {
                tracks += Track(
                    title = child.name?.substringBeforeLast('.') ?: "Unknown",
                    artist = "Unknown Artist",
                    uri = child.uri.toString()
                )
            }
        }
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
    }
}
