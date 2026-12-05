package com.fczcaster.feature.mixer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczDisplayMeter
import com.fczcaster.feature.dashboard.components.FczFaderV
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczMeterV
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczSwitchRow
import com.fczcaster.feature.dashboard.components.FczTitleBar
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import kotlin.math.log10
import kotlin.math.pow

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
    meters: AudioMeterLevels,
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
    onGuestMuteToggle: () -> Unit = {}
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val gr = meters.limiterGainReductionDb
        val tp = meters.masterTruePeak.coerceAtLeast(meters.masterPeak)
        Column(
            modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FczTitleBar("Mixer") {
                FczButton(
                    "Reset to 0 dB",
                    onClick = {
                        onLevelsChange(levels.copy(micVolume = 1f, musicVolume = 1f, masterVolume = 1f))
                        onGuestVolume(1f)
                    },
                    style = FczButtonStyle.OUTLINE,
                    height = 36.dp,
                    fontSize = 13.sp
                )
            }

            FczDisplay(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("OUTPUT · TRUE PEAK", style = FczType.label(12.sp, 1.8.sp), color = c.displayDim)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(if (tp > 0.00001f) "%.1f".format(20f * log10(tp)) else "-∞",
                                style = FczType.num(26.sp, FontWeight.Medium), color = c.displayInk)
                            Text(" dBTP", style = FczType.num(13.sp), color = c.displayDim, modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Text(
                            when {
                                meters.clipping -> "CLIPPING"
                                gr > 0.05f -> "Limiter −%.1f dB".format(gr)
                                levels.clipProtection -> "Limiter idle"
                                else -> "Limiter off"
                            },
                            style = FczType.num(11.sp),
                            color = if (meters.clipping) c.redDisplay else if (gr > 0.05f) c.amber else c.displayDim
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        FczDisplayMeter(tp, meters.masterPeakHold, Modifier.fillMaxWidth(), height = 7.dp)
                        FczDisplayMeter(meters.masterRms, 0f, Modifier.fillMaxWidth(), height = 7.dp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 3.dp)) {
                            Text("GR", style = FczType.label(10.sp, 1.2.sp), color = c.displayDim)
                            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.displayChip)) {
                                Box(Modifier.fillMaxWidth((gr / 12f).coerceIn(0f, 1f)).fillMaxHeight()
                                    .background(if (gr > 6f) c.redDisplay else c.amber))
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().height(310.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Strip(
                    name = "MIC",
                    chip = if (levels.micMuted) "MUTED" else if (micEnabled) "LIVE" else "OFF",
                    chipBg = if (levels.micMuted) c.amberSoft else if (micEnabled) c.cyan else c.segTrack,
                    chipFg = if (levels.micMuted) c.amberText else if (micEnabled) c.cyanInk else c.muted,
                    level = if (micEnabled && !levels.micMuted) meters.micRms else 0f,
                    value = levels.micVolume, maxValue = 2f,
                    onChange = { onLevelsChange(levels.copy(micVolume = it)) },
                    button = "MUTE", buttonOn = levels.micMuted,
                    onButton = { onLevelsChange(levels.copy(micMuted = !levels.micMuted)) },
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = "MUSIC",
                    chip = if (levels.musicMuted) "MUTED" else if (meters.musicDuckMultiplier < 0.95f) "DUCK" else "ON",
                    chipBg = if (levels.musicMuted) c.amberSoft else if (meters.musicDuckMultiplier < 0.95f) c.amber else c.segTrack,
                    chipFg = if (levels.musicMuted) c.amberText else if (meters.musicDuckMultiplier < 0.95f) c.amberInk else c.muted,
                    level = if (levels.musicMuted) 0f else meters.musicRms,
                    value = levels.musicVolume, maxValue = 1f,
                    onChange = { onLevelsChange(levels.copy(musicVolume = it)) },
                    button = "MUTE", buttonOn = levels.musicMuted,
                    onButton = { onLevelsChange(levels.copy(musicMuted = !levels.musicMuted)) },
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = "GUEST",
                    chip = if (guestActive) guestCountLabel.ifBlank { "ON" } else "IDLE",
                    chipBg = if (guestActive) c.cyan else c.segTrack,
                    chipFg = if (guestActive) c.cyanInk else c.muted,
                    level = if (guestMuted) 0f else fracToLinear(guestLevel),
                    value = guestVolume, maxValue = 2f,
                    onChange = onGuestVolume,
                    button = "MUTE", buttonOn = guestMuted,
                    onButton = onGuestMuteToggle,
                    enabled = guestActive,
                    modifier = Modifier.weight(1f)
                )
                Strip(
                    name = "MASTER",
                    chip = if (meters.clipping) "CLIP" else if (levels.clipProtection) "LIM" else "NO LIM",
                    chipBg = if (meters.clipping) c.red else c.segTrack,
                    chipFg = if (meters.clipping) Color.White else c.muted,
                    level = meters.masterRms,
                    value = levels.masterVolume, maxValue = 1.5f,
                    onChange = { onLevelsChange(levels.copy(masterVolume = it)) },
                    button = "LIMIT", buttonOn = levels.clipProtection, buttonLit = true,
                    onButton = { onLevelsChange(levels.copy(clipProtection = !levels.clipProtection)) },
                    master = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Text("Drag a fader · double-tap for 0 dB", style = FczType.body(12.sp), color = c.muted,
                modifier = Modifier.align(Alignment.CenterHorizontally))

            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("MIC", style = FczType.label(13.sp, 1.2.sp), color = c.muted, modifier = Modifier.width(44.dp))
                    FczSegmented(
                        options = MicSourceMode.entries.map { it to it.name },
                        selected = micSourceMode,
                        onSelect = onMicSourceModeChange,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                }
                FczHairline()
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("HPF", style = FczType.label(13.sp, 1.2.sp), color = c.muted, modifier = Modifier.width(44.dp))
                    FczSegmented(
                        options = listOf(0 to "Off", 40 to "40", 60 to "60", 80 to "80"),
                        selected = highPassHz,
                        onSelect = onHighPassChange,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp
                    )
                }
                FczSwitchRow("Broadcast limiter", "Look-ahead, ceiling −1 dBFS", levels.clipProtection,
                    { onLevelsChange(levels.copy(clipProtection = it)) }, showDivider = true)
                FczSwitchRow("Auto-duck music", "Music dips while you or a guest talk", duckMusicWhenSpeaking,
                    onDuckMusicChange, showDivider = true)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Strip(
    name: String,
    chip: String,
    chipBg: Color,
    chipFg: Color,
    level: Float,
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
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(c.card)
            .border(1.dp, if (master) Color(0xFFE9C6C1).copy(alpha = if (c.isDark) 0.4f else 1f) else c.cardBorder, shape)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(name, style = FczType.label(15.sp, 0.8.sp), color = c.ink, maxLines = 1)
        FczChip(chip, chipBg, chipFg)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FczMeterV(level, Modifier.fillMaxHeight(), active = enabled)
            FczFaderV(value, maxValue, onChange, onChange, Modifier.fillMaxHeight(),
                capLine = if (master) c.red else null, enabled = enabled, contentDescription = "$name fader")
        }
        Text(dbShort(value), style = FczType.num(12.sp, FontWeight.Medium), color = c.ink)
        FczButton(
            button, onButton, Modifier.fillMaxWidth(),
            style = when {
                buttonOn && buttonLit -> FczButtonStyle.LIT
                buttonOn -> FczButtonStyle.AMBER
                else -> FczButtonStyle.OUTLINE
            },
            height = 32.dp, fontSize = 12.sp, enabled = enabled || master
        )
    }
}
