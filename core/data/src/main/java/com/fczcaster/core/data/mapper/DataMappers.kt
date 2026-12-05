package com.fczcaster.core.data.mapper

import com.fczcaster.core.data.local.entity.PlaylistEntity
import com.fczcaster.core.data.local.entity.TrackEntity
import com.fczcaster.core.model.Playlist
import com.fczcaster.core.model.Track

fun TrackEntity.toModel(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    uri = uri,
    albumArtUri = albumArtUri
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    uri = uri,
    albumArtUri = albumArtUri
)

fun PlaylistEntity.toModel(): Playlist = Playlist(
    id = id,
    name = name,
    trackIds = if (trackIdsCsv.isBlank()) emptyList() else trackIdsCsv.split(",").map { it.toLong() },
    createdAt = createdAt
)

fun Playlist.toEntity(): PlaylistEntity = PlaylistEntity(
    id = id,
    name = name,
    trackIdsCsv = trackIds.joinToString(","),
    createdAt = createdAt
)
