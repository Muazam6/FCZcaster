package com.fczcaster.feature.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.MusicPlayerSettings
import com.fczcaster.core.model.PlaybackState
import com.fczcaster.core.model.RepeatMode
import com.fczcaster.core.model.Track
import com.fczcaster.feature.dashboard.components.FczAlbumArt
import com.fczcaster.feature.dashboard.components.FczChip
import com.fczcaster.feature.dashboard.components.FczEntranceScope
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczPlayingBars
import com.fczcaster.feature.dashboard.components.FczRoundKey
import com.fczcaster.feature.dashboard.components.FczSeekBar
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.fczDisplaySurface
import com.fczcaster.feature.dashboard.components.fczDur
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczMinSec
import com.fczcaster.feature.dashboard.components.fczPress
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PlayMode { OFF, ONE, ALL, SHUFFLE }

internal fun playModeOf(music: MusicPlayerSettings): PlayMode = when {
    music.shuffle -> PlayMode.SHUFFLE
    music.repeatMode == RepeatMode.ONE -> PlayMode.ONE
    music.repeatMode == RepeatMode.ALL -> PlayMode.ALL
    else -> PlayMode.OFF
}

internal fun nextPlayMode(music: MusicPlayerSettings): MusicPlayerSettings = when (playModeOf(music)) {
    PlayMode.OFF -> music.copy(repeatMode = RepeatMode.ONE, shuffle = false)
    PlayMode.ONE -> music.copy(repeatMode = RepeatMode.ALL, shuffle = false)
    PlayMode.ALL -> music.copy(repeatMode = RepeatMode.ALL, shuffle = true)
    PlayMode.SHUFFLE -> music.copy(repeatMode = RepeatMode.OFF, shuffle = false)
}

/** Repeat off → this track → all → shuffle, as one round key. */
@Composable
internal fun PlayModeKey(music: MusicPlayerSettings, onChange: (MusicPlayerSettings) -> Unit) {
    val c = LocalFcz.current
    val mode = playModeOf(music)
    FczRoundKey(
        icon = when (mode) {
            PlayMode.ONE -> FczIcons.RepeatOne
            PlayMode.SHUFFLE -> FczIcons.Shuffle
            else -> FczIcons.Repeat
        },
        contentDescription = when (mode) {
            PlayMode.OFF -> "Repeat off"
            PlayMode.ONE -> "Repeat this track"
            PlayMode.ALL -> "Repeat all"
            PlayMode.SHUFFLE -> "Shuffle"
        },
        onClick = { onChange(nextPlayMode(music)) },
        tint = if (mode == PlayMode.OFF) c.muted else c.cyanText,
        spinIcon = true
    )
}

/** Mode · previous · play · next · [last]. */
@Composable
internal fun PlayerKeys(
    isPlaying: Boolean, music: MusicPlayerSettings, actions: StudioActions, modifier: Modifier = Modifier,
    playSize: Dp = 44.dp, last: @Composable () -> Unit
) {
    Row(
        modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp, Alignment.CenterHorizontally)
    ) {
        PlayModeKey(music, actions.onMusicSettingsChange)
        FczRoundKey(FczIcons.Previous, "Previous track", actions.onPrevious)
        FczRoundKey(if (isPlaying) FczIcons.Pause else FczIcons.Play, if (isPlaying) "Pause" else "Play",
            actions.onTogglePlayPause, size = playSize, main = true, spinIcon = true)
        FczRoundKey(FczIcons.Next, "Next track", actions.onNext)
        last()
    }
}

/** Position · bar · length on one line. */
@Composable
internal fun SeekLine(pb: PlaybackState, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalFcz.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(fczMinSec(pb.positionMs), style = FczType.num(12.sp), color = c.muted)
        FczSeekBar(pb.positionMs, pb.durationMs, onSeek, Modifier.weight(1f))
        Text(fczDur(pb.durationMs), style = FczType.num(12.sp), color = c.muted)
    }
}

/** Full player: covers you can swipe in 3D, big controls and what comes next. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FczPlayerSheet(
    playback: PlaybackState,
    music: MusicPlayerSettings,
    queue: List<Track>,
    queueIndex: Int,
    currentUri: String,
    actions: StudioActions,
    onOpenLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalFcz.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = c.bg,
        contentColor = c.ink,
        dragHandle = { FczSheetHandle() }
    ) {
        FczEntranceScope(Unit) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val cover = (LocalConfiguration.current.screenHeightDp * 0.27f).coerceIn(140f, 214f).dp
                FczCoverFlow(queue, queueIndex, playback, currentUri, cover, actions.onNext, actions.onPrevious,
                    Modifier.fillMaxWidth().height(cover + 42.dp))
                Text(playback.title.ifBlank { "No track loaded" }, style = FczType.heading(28.sp), color = c.ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(playback.artist.ifBlank { "Pick music in the Library" }, style = FczType.body(14.sp), color = c.muted, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                SeekLine(playback, actions.onSeek, Modifier.padding(top = 6.dp, bottom = 6.dp))
                PlayerKeys(playback.isPlaying, music, actions, Modifier.fczEnter(), playSize = 50.dp) {
                    FczRoundKey(FczIcons.Music, "Open library", onOpenLibrary)
                }
                val upNext = if (music.shuffle) emptyList() else queue.drop(queueIndex + 1).take(3)
                if (queueIndex >= 0 && (upNext.isNotEmpty() || music.shuffle)) {
                    Text("Up next", style = FczType.heading(18.sp), color = c.ink, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp))
                    if (music.shuffle) {
                        Text("Shuffle picks the next track at random.", style = FczType.body(13.sp), color = c.muted, modifier = Modifier.fillMaxWidth())
                    }
                    upNext.forEachIndexed { i, t ->
                        Row(
                            Modifier.fillMaxWidth().fczEnter(fromSide = true).fczPress({ actions.onPlayUpNext(i) }).height(52.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            FczAlbumArt(t.uri, t.title, albumArtUri = t.albumArtUri, size = 40.dp, radius = 10.dp)
                            Column(Modifier.weight(1f)) {
                                Text(t.title, style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist.ifBlank { "Unknown artist" }, style = FczType.body(12.sp), color = c.muted, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            Text(fczDur(t.durationMs), style = FczType.num(12.sp), color = c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FczSheetHandle() {
    val c = LocalFcz.current
    Box(Modifier.padding(top = 10.dp, bottom = 8.dp).size(width = 46.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(c.raised))
}

/**
 * Covers standing side by side in depth. Drag sideways to browse; past a third of a cover it
 * changes the track, otherwise it swings back.
 */
@Composable
private fun FczCoverFlow(
    queue: List<Track>,
    index: Int,
    playback: PlaybackState,
    currentUri: String,
    cover: Dp,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = LocalFczMotion.current
    val scope = rememberCoroutineScope()
    val here = index.coerceAtLeast(0)
    val at = remember { Animatable(here.toFloat()) }
    val current by rememberUpdatedState(here)
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    val settle = spring<Float>(dampingRatio = 0.68f, stiffness = 130f)
    LaunchedEffect(here) {
        val gap = here - at.value
        if (!motion) at.snapTo(here.toFloat())
        else {
            if (abs(gap) > 2.5f) at.snapTo(here - 2f * (if (gap > 0) 1 else -1))
            at.animateTo(here.toFloat(), settle)
        }
    }
    val middle by remember { derivedStateOf { at.value.roundToInt() } }
    Box(
        modifier
            .semantics { contentDescription = "Covers. Swipe for next or previous track" }
            .pointerInput(Unit) {
                val perCover = 150.dp.toPx()
                fun finish() {
                    val moved = at.value - current
                    when {
                        moved > 0.35f -> next()
                        moved < -0.35f -> previous()
                    }
                    scope.launch {
                        // The track change moves the covers; if there is no next track, swing back.
                        if (abs(moved) > 0.35f) delay(350)
                        at.animateTo(current.toFloat(), settle)
                    }
                }
                detectHorizontalDragGestures(onDragEnd = { finish() }, onDragCancel = { finish() }) { change, dx ->
                    change.consume()
                    scope.launch { at.snapTo((at.value - dx / perCover).coerceIn(current - 1.4f, current + 1.4f)) }
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        val shown = if (queue.isEmpty() || index < 0) listOf(0) else (middle - 2..middle + 2).filter { it in queue.indices }
        shown.sortedByDescending { abs(it - middle) }.forEach { i ->
            key(i) {
                val track = if (index >= 0) queue.getOrNull(i) else null
                val uri = track?.uri ?: currentUri
                Box(
                    Modifier
                        .padding(top = 12.dp)
                        .graphicsLayer {
                            val o = i - at.value
                            val far = abs(o).coerceAtMost(2.4f)
                            val q = o.coerceIn(-1f, 1f)
                            val unit = cover.toPx() / 214f
                            val depth = 900f / (900f + far * 120f)
                            cameraDistance = 14f * density
                            translationX = (q * 112f + (o - q) * 46f) * unit * depth
                            rotationY = -q * 58f
                            scaleX = depth
                            scaleY = depth
                            alpha = if (far > 1.9f) ((2.4f - far) * 2f).coerceIn(0f, 1f) else 1f
                        }
                        .shadow(16.dp, RoundedCornerShape(24.dp))
                        .size(cover)
                ) {
                    FczAlbumArt(uri, track?.title ?: playback.title, albumArtUri = track?.albumArtUri ?: playback.albumArtUri,
                        size = cover, radius = 24.dp)
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(
                        Brush.linearGradient(0f to Color.White.copy(alpha = 0.3f), 0.42f to Color.Transparent)))
                    if (i == here && playback.isPlaying) {
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(12.dp).clip(RoundedCornerShape(9.dp))
                                .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 9.dp, vertical = 6.dp)
                        ) { FczPlayingBars(color = Color.White) }
                    }
                }
            }
        }
    }
}

/** Small black player floating above the footer on Library, Mixer and Setup. Tap it for the full player. */
@Composable
fun FczMiniPlayer(
    title: String,
    artist: String,
    uri: String,
    albumArtUri: String?,
    fraction: Float,
    isPlaying: Boolean,
    isLive: Boolean,
    onTogglePlayPause: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalFcz.current
    Row(
        modifier.fillMaxWidth().fczPress(onOpen, scale = 0.97f).height(52.dp).fczDisplaySurface(c, 17.dp)
            .drawWithContent {
                drawContent()
                val y = size.height - 2.5.dp.toPx()
                drawRect(c.displayLine, Offset(0f, y), Size(size.width, 2.5.dp.toPx()))
                drawRect(c.green, Offset(0f, y), Size(size.width * fraction.coerceIn(0f, 1f), 2.5.dp.toPx()))
            }
            .padding(start = 7.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        FczAlbumArt(uri, title, albumArtUri = albumArtUri, size = 38.dp, radius = 11.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = FczType.body(14.sp, FontWeight.Bold), color = c.displayInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist.ifBlank { "Unknown artist" }, style = FczType.body(12.sp), color = c.displayDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isLive) FczChip("On air", c.red, Color.White)
        FczPlayingBars(color = Color.White, animate = isPlaying)
        FczRoundKey(if (isPlaying) FczIcons.Pause else FczIcons.Play, if (isPlaying) "Pause" else "Play",
            onTogglePlayPause, main = true, spinIcon = true)
    }
}
