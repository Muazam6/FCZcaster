package com.fczcaster.core.model

data class Track(
    val id: Long = 0,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val uri: String,
    val albumArtUri: String? = null
)

data class Playlist(
    val id: Long = 0,
    val name: String,
    val trackIds: List<Long> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

data class MusicLibraryState(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val queue: List<Track> = emptyList(),
    val currentTrack: Track? = null,
    /** Index into [queue] for the track that is loaded/playing (-1 if none). */
    val currentQueueIndex: Int = -1,
    val upcomingTracks: List<Track> = emptyList(),
    val activePlaylistId: Long? = null,
    val activePlaylistName: String? = null,
    val musicFolderUri: String? = null,
    val isScanning: Boolean = false
)

/** In-session Music tab UI (All Tracks / Playlists / open playlist). Cleared when the app process dies. */
data class MusicBrowserUiState(
    /** 0 = All Tracks, 1 = Playlists */
    val libraryTab: Int = 0,
    val openPlaylistId: Long? = null,
    val trackSearchQuery: String = "",
    val playlistSearchQuery: String = "",
    val selectMode: Boolean = false,
    val selectedKeys: Set<String> = emptySet(),
    val showAddToPlaylistDialog: Boolean = false,
    val playlistName: String = ""
)

/** Result of adding hand-picked songs. */
data class AddSongsResult(
    val added: Int = 0,
    val duplicates: Int = 0,
    /** Left out because Android caps how many single files an app may keep access to. */
    val overLimit: Int = 0
)

data class ShowRecordingState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0L,
    val filePath: String? = null,
    val lastSavedPath: String? = null
)
