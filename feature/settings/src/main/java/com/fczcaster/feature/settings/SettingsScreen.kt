package com.fczcaster.feature.settings

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.Bitrate
import com.fczcaster.core.model.MicSettings
import com.fczcaster.core.model.RecordingFormat
import com.fczcaster.core.model.SampleRate
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczKey
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczSeekBar
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczSwitchRow
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczPress
import com.fczcaster.feature.dashboard.components.fczSpringTo
import com.fczcaster.feature.dashboard.components.fczSurface

/** SETUP › Stream quality — encoder, network buffer, metadata, show recording and mic input. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSelectRecordingFolder: () -> Unit = {},
    locked: Boolean = false
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val stream = settings.streamConfig
        val mic = settings.micSettings
        fun updateStream(t: (StreamConfig) -> StreamConfig) = onSettingsChange(settings.copy(streamConfig = t(stream)))
        fun updateMic(t: (MicSettings) -> MicSettings) = onSettingsChange(settings.copy(micSettings = t(mic)))
        val mbPerHour = stream.bitrate.kbps * 3600f / 8f / 1000f
        var buffer by remember(stream.bufferSizeMs) { mutableFloatStateOf(stream.bufferSizeMs.toFloat()) }

        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FczBackBar("Stream quality", onBack)

            FczDisplay(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Your listeners get", style = FczType.body(13.sp), color = c.displayDim)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${stream.bitrate.kbps}", style = FczType.heading(38.sp), color = c.displayInk)
                            Text(" kbps", style = FczType.num(14.sp), color = c.displayDim, modifier = Modifier.padding(bottom = 4.dp))
                        }
                        Text(
                            "${if (stream.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} · " +
                                "%.1f kHz · ".format(stream.sampleRate.hz / 1000f) +
                                if (stream.channels == AudioChannels.STEREO) "Stereo" else "Mono",
                            style = FczType.num(11.sp), color = c.displayCyan
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("%.1f MB".format(mbPerHour), style = FczType.heading(22.sp), color = c.displayInk)
                        Text("upload per hour", style = FczType.body(12.sp), color = c.displayDim)
                    }
                }
            }

            if (locked) {
                Text("You are on air. Changes here start with your next show.", style = FczType.body(13.sp, FontWeight.Medium),
                    color = c.amberText)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CodecCard("MP3", "Plays everywhere", stream.encoderType == AudioEncoderType.MP3, Modifier.weight(1f)) {
                    updateStream { it.copy(encoderType = AudioEncoderType.MP3) }
                }
                CodecCard("AAC", "Better at low speed", stream.encoderType == AudioEncoderType.AAC, Modifier.weight(1f)) {
                    updateStream { it.copy(encoderType = AudioEncoderType.AAC) }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FczLabel("Bitrate, kbps")
                Row(Modifier.fczEnter(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Bitrate.entries.forEach { b ->
                        val on = b == stream.bitrate
                        val up = fczSpringTo(if (on) 1f else 0f)
                        FczKey(
                            { updateStream { it.copy(bitrate = b) } },
                            Modifier.weight(1f).height(41.dp).graphicsLayer { scaleX = 1f + 0.06f * up.value; scaleY = 1f + 0.06f * up.value },
                            face = if (on) c.lit else c.keyBg, side = if (on) c.litDepth else c.keyBorder, radius = 12.dp, role = Role.RadioButton
                        ) { Text("${b.kbps}", style = FczType.num(14.sp, FontWeight.Bold), color = if (on) c.onLit else c.ink) }
                    }
                }
                Text(
                    "128 kbps is the radio standard. Use 64–96 on weak mobile data.",
                    style = FczType.body(12.5.sp), color = c.soft
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FczLabel("Sample rate")
                    FczSegmented(
                        options = SampleRate.entries.map { it to (if (it.hz == 44100) "44.1k" else "${it.hz / 1000}k") },
                        selected = stream.sampleRate,
                        onSelect = { v -> updateStream { it.copy(sampleRate = v) } },
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 13.sp
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FczLabel("Channels")
                    FczSegmented(
                        options = AudioChannels.entries.map { it to (if (it.count == 1) "Mono" else "Stereo") },
                        selected = stream.channels,
                        onSelect = { v -> updateStream { it.copy(channels = v) } },
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 13.sp
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FczLabel("Network buffer", Modifier.weight(1f))
                    Text("${buffer.toInt()} ms", style = FczType.num(13.sp, FontWeight.Bold), color = c.ink)
                }
                FczSeekBar(
                    positionMs = buffer.toLong() - 50L, durationMs = 1950L,
                    onSeek = { v ->
                        buffer = (v + 50L) / 50L * 50f
                        updateStream { s -> s.copy(bufferSizeMs = buffer.toInt()) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    onPreview = { v -> buffer = (v + 50L) / 50L * 50f }
                )
                Row(Modifier.fillMaxWidth()) {
                    Text("Less delay", style = FczType.body(12.sp), color = c.soft, modifier = Modifier.weight(1f))
                    Text("Fewer dropouts", style = FczType.body(12.sp), color = c.soft)
                }
            }

            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczSwitchRow("Auto-reconnect", "Retry if the connection drops", stream.autoReconnect,
                    { v -> updateStream { it.copy(autoReconnect = v) } }, showDivider = false)
                FczSwitchRow("Send song titles", "Listeners see artist and title", stream.sendTrackMetadata,
                    { v -> updateStream { it.copy(sendTrackMetadata = v) } }, showDivider = true)
            }

            FczLabel("Show recording")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczSwitchRow("Record my shows", "Saves a copy every time you go live", stream.showRecordingEnabled,
                    { v -> updateStream { it.copy(showRecordingEnabled = v) } }, showDivider = false)
                FczHairline()
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Format", style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink)
                        Text(
                            when (stream.recordingFormat) {
                                RecordingFormat.MP3 -> "Plays everywhere · ~1.4 MB a minute"
                                RecordingFormat.AAC_ADTS -> "Smaller file · ~1 MB a minute"
                                RecordingFormat.WAV -> "Full quality · ~10 MB a minute"
                            },
                            style = FczType.body(12.sp), color = c.muted)
                    }
                    FczSegmented(
                        options = listOf(RecordingFormat.MP3 to "MP3", RecordingFormat.AAC_ADTS to "AAC", RecordingFormat.WAV to "WAV"),
                        selected = stream.recordingFormat,
                        onSelect = { v -> updateStream { it.copy(recordingFormat = v) } },
                        modifier = Modifier.width(168.dp),
                        height = 36.dp,
                        fontSize = 13.sp
                    )
                }
                FczHairline()
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.Button, onClick = onSelectRecordingFolder),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(FczIcons.Folder, null, tint = c.ink, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Save folder", style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink)
                        Text(recordingFolderLabel(stream.showRecordingFolderUri), style = FczType.num(11.sp), color = c.muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Change", style = FczType.body(14.sp, FontWeight.Bold), color = c.cyanText)
                }
            }

            FczLabel("Microphone input")
            InputDevicePicker(mic.preferredInputDeviceId) { id -> updateMic { it.copy(preferredInputDeviceId = id) } }
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}

@Composable
private fun CodecCard(title: String, note: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalFcz.current
    val up = fczSpringTo(if (selected) 1f else 0f, damping = 0.5f, stiffness = 350f)
    Column(
        modifier.fczEnter().graphicsLayer { translationY = -3.dp.toPx() * up.value }
            .fczPress(onClick, role = Role.RadioButton)
            .height(60.dp).fczSurface(c, 16.dp, border = if (selected) c.cyanText else null).padding(horizontal = 13.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = FczType.heading(20.sp), color = c.ink)
        Text(note, style = FczType.body(12.sp), color = c.muted, maxLines = 1)
    }
}

@Composable
private fun InputDevicePicker(selectedId: Int, onSelect: (Int) -> Unit) {
    val c = LocalFcz.current
    val context = LocalContext.current
    val devices = remember {
        context.getSystemService(AudioManager::class.java)
            ?.getDevices(AudioManager.GET_DEVICES_INPUTS)
            ?.filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY && it.type != AudioDeviceInfo.TYPE_FM_TUNER }
            ?.distinctBy { it.id }
            .orEmpty()
    }
    FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
        DeviceRow("Automatic", "Picks USB or wired mics when plugged in", selectedId == 0, first = true) { onSelect(0) }
        devices.forEach { d ->
            DeviceRow(deviceTypeLabel(d.type), d.productName?.toString().orEmpty(), selectedId == d.id) { onSelect(d.id) }
        }
    }
}

@Composable
private fun DeviceRow(title: String, note: String, selected: Boolean, first: Boolean = false, onClick: () -> Unit) {
    val c = LocalFcz.current
    Column {
        if (!first) FczHairline()
        Row(
            Modifier.fillMaxWidth().height(46.dp).clickable(role = Role.RadioButton, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = FczType.body(14.sp, FontWeight.SemiBold), color = c.ink)
                if (note.isNotBlank()) Text(note, style = FczType.body(12.sp), color = c.muted, maxLines = 1)
            }
            Box(
                Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (selected) c.cyanText else c.knobBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) { if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(c.cyanText)) }
        }
    }
}

private fun deviceTypeLabel(type: Int): String = when (type) {
    AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in mic"
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio"
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
    AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line in"
    else -> "Input"
}

private fun recordingFolderLabel(uri: String): String {
    if (uri.isBlank()) return "App default · Music/FCZCaster/Recordings"
    val decoded = Uri.decode(uri)
    return decoded.substringAfterLast('/').substringAfterLast(':').ifBlank { "Selected folder" }
}
