package com.fczcaster.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.AudioChannels
import com.fczcaster.core.model.AudioEncoderType
import com.fczcaster.core.model.RecordingFormat
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.feature.dashboard.components.FczAvatar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczField
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczNavRow
import com.fczcaster.feature.dashboard.components.FczTitleBar
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme

/** SETUP tab hub: active server + every settings screen. */
@Composable
fun SetupScreen(
    settings: AppSettings,
    versionName: String,
    lastTestMessage: String?,
    onOpen: (route: String) -> Unit,
    modifier: Modifier = Modifier,
    onPickPresenterPhoto: () -> Unit = {},
    onPresenterNameChange: (String) -> Unit = {}
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val cfg = settings.streamConfig
        val active = settings.serverProfiles.firstOrNull { it.id == settings.activeProfileId }
        val ic = cfg.serverType == ServerType.ICECAST
        Column(
            modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FczTitleBar("Setup")
            FczDisplay(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("ACTIVE SERVER", style = FczType.label(12.sp, 1.8.sp), color = c.displayDim, modifier = Modifier.weight(1f))
                    Text(
                        if (ic) "ICECAST" else "SHOUTCAST", style = FczType.label(11.sp, 1.2.sp), color = c.displayCyan,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, c.displayCyan.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(active?.name ?: "Main", style = FczType.heading(22.sp), color = c.displayInk)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (cfg.host.isBlank()) "No server set yet" else "${cfg.host}:${cfg.port}" + if (ic) cfg.mountPoint else " · SID ${cfg.shoutcastStreamId}",
                    style = FczType.num(11.sp), color = c.displayChipInk, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val failed = lastTestMessage?.startsWith("Failed", ignoreCase = true) == true
                    if (!lastTestMessage.isNullOrBlank()) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (failed) c.redDisplay else c.green))
                        Text(lastTestMessage, style = FczType.num(11.sp), color = if (failed) c.redDisplay else c.green,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    } else {
                        Text("${settings.serverProfiles.size} saved server${if (settings.serverProfiles.size == 1) "" else "s"}",
                            style = FczType.num(11.sp), color = c.displayDim, modifier = Modifier.weight(1f))
                    }
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).background(c.displayInk)
                            .clickable(role = Role.Button) { onOpen("connection") }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("SWITCH", style = FczType.label(13.sp, 1.sp), color = c.display) }
                }
            }

            FczLabel("Broadcast", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczNavRow(Icons.Default.Dns, "Broadcast server",
                    "${settings.serverProfiles.size} profile${if (settings.serverProfiles.size == 1) "" else "s"} · Icecast & SHOUTcast",
                    { onOpen("connection") }, showDivider = false)
                FczNavRow(Icons.Default.GraphicEq, "Stream quality",
                    "${if (cfg.encoderType == AudioEncoderType.MP3) "MP3" else "AAC"} · ${cfg.bitrate.kbps} kbps · " +
                        "%.1f kHz ".format(cfg.sampleRate.hz / 1000f) + if (cfg.channels == AudioChannels.STEREO) "stereo" else "mono",
                    { onOpen("settings") }, showDivider = true)
                FczNavRow(Icons.Default.FiberManualRecord, "Show recording",
                    (if (cfg.recordingFormat == RecordingFormat.WAV) "WAV" else "AAC") +
                        if (cfg.showRecordingEnabled) " · records when you go live" else " · off",
                    { onOpen("settings") }, showDivider = true)
                FczNavRow(Icons.Default.PersonAdd, "Guest call server",
                    settings.guestCallApiBaseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                    { onOpen("connection") }, showDivider = true)
            }

            FczLabel("Presenter", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onPickPresenterPhoto)
                            .semantics { contentDescription = "Change presenter photo" }
                    ) {
                        FczAvatar(settings.presenterPhotoPath, settings.presenterName, size = 60.dp)
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(c.lit),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.PhotoCamera, null, tint = c.onLit, modifier = Modifier.size(13.dp)) }
                    }
                    // Not keyed on the saved value: re-keying mid-typing would drop characters.
                    var nameDraft by remember { mutableStateOf(settings.presenterName) }
                    FczField(
                        label = "RJ / DJ name",
                        value = nameDraft,
                        onValueChange = { v ->
                            nameDraft = v.take(40)
                            onPresenterNameChange(nameDraft)
                        },
                        placeholder = "e.g. RJ Noorie",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Shown with your photo on the Live screen. Tap the photo to change it.",
                    style = FczType.body(11.sp), color = c.muted)
            }
            FczLabel("App", Modifier.padding(top = 2.dp))
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczNavRow(Icons.Default.Palette, "Appearance",
                    "${themeLabel(settings.themeMode)} · ${accentName(settings.accentColor)} accent",
                    { onOpen("theme") }, showDivider = false)
                FczNavRow(Icons.AutoMirrored.Filled.HelpOutline, "How to use", "Go live in six steps", { onOpen("help") }, showDivider = true)
                FczNavRow(Icons.Default.Info, "About", "Version $versionName", { onOpen("about") }, showDivider = true)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun themeLabel(mode: ThemeMode) = when (mode) {
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Slate"
    ThemeMode.SYSTEM -> "Follows phone"
}

private fun accentName(a: AccentColor) = a.name.lowercase().replaceFirstChar { it.uppercase() }
