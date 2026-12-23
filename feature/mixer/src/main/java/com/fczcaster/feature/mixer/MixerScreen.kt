package com.fczcaster.feature.mixer

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AudioMeterLevels
import com.fczcaster.core.model.MicSourceMode
import com.fczcaster.core.model.MixerChannelLevels
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczChip
import com.fczcaster.feature.dashboard.components.FczFaderV
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczMeterV
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczSoundLandscape
import com.fczcaster.feature.dashboard.components.FczSwitch
import com.fczcaster.feature.dashboard.components.FczSwitchRow
import com.fczcaster.feature.dashboard.components.FczTitleBar
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.FczWaveform
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczDisplaySurface
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczSafe
import com.fczcaster.feature.dashboard.components.fczSurface
import com.fczcaster.feature.dashboard.components.rememberFczSound
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private fun dbShort(linear: Float): String {
    if (linear <= 0.0005f) return "-∞"
    val db = 20f * log10(linear)
    return (if (db >= 0f) "+" else "") + "%.1f".format(db)
}

private fun fracToLinear(f: Float): Float = if (f <= 0.001f) 0f else 10f.pow((f * 60f - 60f) / 20f)

/** MIXER tab — four channel strips, output display, mic input and dynamics. */
@Composable
fun MixerScreen(
    levels: MixerChannelLevels,
    meters: () -> AudioMeterLevels,
    duckMusicWhenSpeaking: Boolean = true,
    onLevelsChange: (MixerChannelLevels) -> Unit,
    onDuckMusicChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    micEnabled: Boolean = false,
    micSourceMode: MicSourceMode = MicSourceMode.STUDIO,
    highPassHz: Int = 80,
    onMicSourceModeChange: (MicSourceMode) -> Unit = {},
    onHighPassChange: (Int) -> Unit = {},
    guestVolume: Float = 1f,
    guestMuted: Boolean = false,
    guestLevel: Float = 0f,
    guestActive: Boolean = false,
    guestCountLabel: String = "",
    onGuestVolume: (Float) -> Unit = {},
    onGuestMuteToggle: () -> Unit = {},
    live: Boolean = false,
    isRecording: Boolean = false,
    /** "Record show on connect" from Stream quality. */
    recordShows: Boolean = false,
    onRecordShowsChange: (Boolean) -> Unit = {}
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val sound = rememberFczSound(meters)
        // Fast readings are rounded so the text changes calmly; the meters themselves draw every frame.
        val gr by remember { derivedStateOf { (fczSafe(meters().limiterGainReductionDb) * 2f).roundToInt() / 2f } }
        val clipping by remember { derivedStateOf { meters().clipping } }
        val ducked by remember { derivedStateOf { meters().musicDuckMultiplier < 0.95f } }
        val peak by remember {
            derivedStateOf {
                val tp = meters().let { it.masterTruePeak.coerceAtLeast(it.masterPeak) }
                if (tp > 0.00001f && tp.isFinite()) (20f * log10(tp) * 2f).roundToInt() / 2f else null
            }
        }
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FczTitleBar("Mixer") {
                FczChip(if (live) "On air" else "Off air", if (live) c.red else c.raised, if (live) Color.White else c.soft)
                FczButton(
                    "Reset",
                    onClick = {
                        onLevelsChange(levels.copy(micVolume = 1f, musicVolume = 1f, masterVolume = 1f))
                        onGuestVolume(1f)
                    },
                    style = FczButtonStyle.OUTLINE, height = 36.dp, fontSize = 13.sp
                )
            }

            Box(Modifier.fillMaxWidth().fczEnter().height(134.dp).fczDisplaySurface(c, 20.dp).background(Color(0xFF15171B))) {
                FczSoundLandscape(sound, live, Modifier.fillMaxSize().semantics { contentDescription = "Live sound" })
                // Exact readings, small in the corner.
                Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp)) {
                    Text(peak?.let { "Peak %.1f dB".format(it) } ?: "Silent", style = FczType.num(12.5.sp), color = c.displayDim,
                        modifier = Modifier.weight(1f))
                    Text(
                        when {
                            clipping -> "Too loud"
                            gr > 0.3f -> "Limiter −%.1f dB".format(gr)
                            else -> ""
                        },
                        style = FczType.num(12.5.sp, FontWeight.Bold), color = if (clipping) c.redDisplay else c.amber
                    )
                }
            }

            Row(Modifier.fillMaxWidth().height(300.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Strip(
                    name = "Mic",
                    level = { if (micEnabled && !levels.micMuted) meters().micRms else 0f },
                    value = levels.micVolume, maxValue = 2f,
                    onChange = { onLevelsChange(levels.copy(micVolume = it)) },
                    button = if (levels.micMuted) "Muted" else "Mute", buttonOn = levels.micMuted,
                    onButton = { onLevelsChange(levels.copy(micMuted = !levels.micMuted)) },
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = "Music",
                    level = { if (levels.musicMuted) 0f else meters().musicRms },
                    value = levels.musicVolume, maxValue = 1f,
                    onChange = { onLevelsChange(levels.copy(musicVolume = it)) },
                    button = if (levels.musicMuted) "Muted" else if (ducked) "Ducked" else "Mute", buttonOn = levels.musicMuted,
                    onButton = { onLevelsChange(levels.copy(musicMuted = !levels.musicMuted)) },
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = if (guestActive) guestCountLabel.ifBlank { "Guest" }.let { "Guest $it" } else "Guest",
                    level = { if (guestMuted) 0f else fracToLinear(guestLevel) },
                    value = guestVolume, maxValue = 2f,
                    onChange = onGuestVolume,
                    button = if (guestMuted) "Muted" else "Mute", buttonOn = guestMuted,
                    onButton = onGuestMuteToggle,
                    enabled = guestActive,
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = "Master",
                    level = { meters().masterRms },
                    value = levels.masterVolume, maxValue = 1.5f,
                    onChange = { onLevelsChange(levels.copy(masterVolume = it)) },
                    button = "Limiter", buttonOn = levels.clipProtection, buttonLit = true,
                    onButton = { onLevelsChange(levels.copy(clipProtection = !levels.clipProtection)) },
                    master = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Text("Drag a fader · double-tap for 0 dB", style = FczType.body(12.5.sp, FontWeight.Medium), color = c.soft,
                modifier = Modifier.align(Alignment.CenterHorizontally))

            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Mic", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, modifier = Modifier.width(52.dp))
                    FczSegmented(
                        options = MicSourceMode.entries.map { it to it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                        selected = micSourceMode,
                        onSelect = onMicSourceModeChange,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                }
                FczHairline()
                Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Low cut", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, modifier = Modifier.width(52.dp))
                    FczSegmented(
                        options = listOf(0 to "Off", 40 to "40 Hz", 60 to "60 Hz", 80 to "80 Hz"),
                        selected = highPassHz,
                        onSelect = onHighPassChange,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                }
                FczSwitchRow("Limiter", "Stops the sound from distorting", levels.clipProtection,
                    { onLevelsChange(levels.copy(clipProtection = it)) }, showDivider = true)
                FczSwitchRow("Auto duck", "Music dips while you or a guest talk", duckMusicWhenSpeaking,
                    onDuckMusicChange, showDivider = true)
            }
            FczCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(width = 112.dp, height = 48.dp).clip(RoundedCornerShape(13.dp)).background(c.display)) {
                        FczWaveform(sound, active = isRecording, Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Show recording", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, maxLines = 1)
                        Text(
                            if (isRecording) "Recording now" else if (recordShows) "Starts when you go live" else "Off",
                            style = FczType.body(12.sp), color = c.muted, maxLines = 1
                        )
                    }
                    FczSwitch(recordShows, onRecordShowsChange, contentDescription = "Record shows")
                }
            }
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}

@Composable
private fun Strip(
    name: String,
    level: () -> Float,
    value: Float,
    maxValue: Float,
    onChange: (Float) -> Unit,
    button: String,
    buttonOn: Boolean,
    onButton: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    master: Boolean = false,
    buttonLit: Boolean = false
) {
    val c = LocalFcz.current
    Column(
        modifier
            .fczEnter()
            .fillMaxHeight()
            .fczSurface(c, 18.dp)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(name, style = FczType.heading(17.sp), color = c.ink, maxLines = 1)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FczMeterV(level, Modifier.fillMaxHeight(), active = enabled)
            FczFaderV(value, maxValue, onChange, onChange, Modifier.fillMaxHeight(),
                capLine = if (master) c.red else null, enabled = enabled, contentDescription = "$name fader")
        }
        Text(dbShort(value), style = FczType.num(12.5.sp, FontWeight.SemiBold), color = c.muted)
        FczButton(
            button, onButton, Modifier.fillMaxWidth(),
            style = when {
                buttonOn && buttonLit -> FczButtonStyle.LIT
                buttonOn -> FczButtonStyle.RED
                else -> FczButtonStyle.OUTLINE
            },
            height = 30.dp, fontSize = 12.5.sp, enabled = enabled || master
        )
    }
}
