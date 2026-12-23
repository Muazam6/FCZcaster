package com.fczcaster.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.LightTint
import com.fczcaster.core.model.RecordingFormat
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.feature.dashboard.components.FczAvatar
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczField
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczNavRow
import com.fczcaster.feature.dashboard.components.FczTitleBar
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczPress

/** SETUP tab hub: active server + every settings screen. */
@Composable
fun SetupScreen(
    settings: AppSettings,
    versionName: String,
    lastTestMessage: String?,
    onOpen: (route: String) -> Unit,
    modifier: Modifier = Modifier,
    onPickPresenterPhoto: () -> Unit = {},
    onPresenterNameChange: (String) -> Unit = {},
    live: Boolean = false
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val cfg = settings.streamConfig
        val active = settings.serverProfiles.firstOrNull { it.id == settings.activeProfileId }
        val ic = cfg.serverType == ServerType.ICECAST
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FczTitleBar("Setup")
            FczDisplay(Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                val failed = lastTestMessage?.startsWith("Failed", ignoreCase = true) == true
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(FczIcons.Person, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    AirWire(live, Modifier.weight(1f))
                    Icon(FczIcons.Server, null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(11.dp))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(active?.name ?: "Main", style = FczType.heading(24.sp), color = c.displayInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (cfg.host.isBlank()) "No server set yet"
                            else "${cfg.host}:${cfg.port}" + if (ic) cfg.mountPoint else ", stream ${cfg.shoutcastStreamId}",
                            style = FczType.num(13.sp), color = c.displayDim, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (!lastTestMessage.isNullOrBlank()) {
                            Text(lastTestMessage, style = FczType.body(12.5.sp, FontWeight.SemiBold), color = if (failed) c.redDisplay else Color(0xFF6FE0A6),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    FczButton(if (cfg.host.isBlank()) "Add" else "Switch", { onOpen("connection") }, height = 36.dp)
                }
            }

            FczLabel("Broadcast", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczNavRow(FczIcons.Server, "Broadcast server",
                    "${settings.serverProfiles.size} profile${if (settings.serverProfiles.size == 1) "" else "s"} · Icecast & SHOUTcast",
                    { onOpen("connection") }, showDivider = false, tile = Color(0xFF0A66C2))
                FczNavRow(FczIcons.Wave, "Stream quality",
                    "${if (cfg.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} · ${cfg.bitrate.kbps} kbps · " +
                        "%.1f kHz ".format(cfg.sampleRate.hz / 1000f) + if (cfg.channels == AudioChannels.STEREO) "stereo" else "mono",
                    { onOpen("settings") }, showDivider = true, tile = Color(0xFF0A6F7D))
                FczNavRow(FczIcons.Record, "Show recording",
                    when (cfg.recordingFormat) {
                        RecordingFormat.MP3 -> "MP3"
                        RecordingFormat.AAC_ADTS -> "AAC"
                        RecordingFormat.WAV -> "WAV"
                    } +
                        if (cfg.showRecordingEnabled) " · records when you go live" else " · off",
                    { onOpen("settings") }, showDivider = true, tile = Color(0xFFB8322C))
                FczNavRow(FczIcons.PersonAdd, "Guest call server",
                    settings.guestCallApiBaseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                    { onOpen("connection") }, showDivider = true, tile = Color(0xFF5B48B8))
            }

            FczLabel("Presenter", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.fczPress(onPickPresenterPhoto, scale = 0.92f)
                            .semantics { contentDescription = "Change presenter photo" }
                    ) {
                        FczAvatar(settings.presenterPhotoPath, settings.presenterName, size = 58.dp)
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(c.lit),
                            contentAlignment = Alignment.Center
                        ) { Icon(FczIcons.Camera, null, tint = c.onLit, modifier = Modifier.size(13.dp)) }
                    }
                    // Not keyed on the saved value: re-keying mid-typing would drop characters.
                    var nameDraft by remember { mutableStateOf(settings.presenterName) }
                    FczField(
                        label = "Your name on air",
                        value = nameDraft,
                        onValueChange = { v ->
                            nameDraft = v.take(40)
                            onPresenterNameChange(nameDraft)
                        },
                        placeholder = "e.g. DJ Alex",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Shown on the Live screen. Tap the picture to add your photo.",
                    style = FczType.body(12.sp), color = c.muted)
            }
            FczLabel("App", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczNavRow(FczIcons.Palette, "Appearance",
                    themeLabel(settings) + if (settings.animations) " · animations on" else " · animations off",
                    { onOpen("theme") }, showDivider = false, tile = Color(0xFFA86400))
                FczNavRow(FczIcons.Help, "How to use", "Six quick steps", { onOpen("help") }, showDivider = true, tile = Color(0xFF1B8A56))
                FczNavRow(FczIcons.Info, "About", "Version $versionName", { onOpen("about") }, showDivider = true, tile = Color(0xFF3A404A))
            }
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}

/** Presenter → server: green dashes run along the wire while on air. */
@Composable
private fun AirWire(live: Boolean, modifier: Modifier) {
    val run = if (live && LocalFczMotion.current) {
        rememberInfiniteTransition(label = "wire").animateFloat(0f, 1f, infiniteRepeatable(tween(600, easing = LinearEasing)), label = "run")
    } else {
        null
    }
    Canvas(modifier.height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.13f))) {
        if (!live) return@Canvas
        val dash = 15.dp.toPx()
        val step = 31.dp.toPx()
        var x = -step + step * (run?.value ?: 0f)
        while (x < size.width) {
            drawRoundRect(Color(0xFF35C480), Offset(x, 0f), Size(dash, size.height), CornerRadius(size.height / 2f))
            x += step
        }
    }
}

private fun themeLabel(s: AppSettings) = when {
    s.themeMode == ThemeMode.DARK -> "Slate"
    s.themeMode == ThemeMode.SYSTEM -> "Follows phone"
    s.lightTint == LightTint.SAND -> "Sand"
    s.lightTint == LightTint.LILAC -> "Lilac"
    else -> "Ice blue"
}
