package com.fczcaster.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.IcecastProtocol
import com.fczcaster.core.model.ServerProfile
import com.fczcaster.core.model.ServerType
import com.fczcaster.core.model.StreamConfig
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczButton
import com.fczcaster.feature.dashboard.components.FczButtonStyle
import com.fczcaster.feature.dashboard.components.FczField
import com.fczcaster.feature.dashboard.components.FczIconButton
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczSwitch
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczDisplaySurface
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczPress
import com.fczcaster.feature.dashboard.components.fczSurface

/** SETUP › Broadcast server — saved server profiles + connection fields + guest call server. */
@Composable
fun ConnectionScreen(
    streamConfig: StreamConfig,
    savedMessage: String?,
    onConfigChange: (StreamConfig) -> Unit,
    onTestConnection: () -> Unit = {},
    testRunning: Boolean = false,
    testMessage: String? = null,
    guestCallApiBaseUrl: String = "",
    onGuestCallApiBaseUrlChange: (String) -> Unit = {},
    profiles: List<ServerProfile> = emptyList(),
    activeProfileId: String = "",
    onSelectProfile: (String) -> Unit = {},
    onAddProfile: () -> Unit = {},
    onDeleteProfile: (String) -> Unit = {},
    onSaveProfile: (name: String) -> Unit = {},
    locked: Boolean = false,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val active = profiles.firstOrNull { it.id == activeProfileId }
        var name by remember(activeProfileId, active?.name) { mutableStateOf(active?.name ?: "Main") }
        var showPassword by remember { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        val ic = streamConfig.serverType == ServerType.ICECAST
        val editable = !locked

        Column(modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FczBackBar("Broadcast server", onBack) {
                    Box {
                        FczIconButton(FczIcons.More, "Server options", { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("New server") }, enabled = editable,
                                onClick = { menu = false; onAddProfile() })
                            DropdownMenuItem(text = { Text("Delete this server") }, enabled = editable && profiles.size > 1,
                                onClick = { menu = false; onDeleteProfile(activeProfileId) })
                        }
                    }
                }

                if (locked) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.redSoft)
                            .border(1.dp, c.red.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(FczIcons.Lock, null, tint = c.redText, modifier = Modifier.size(18.dp))
                        Text("You are on air, so these are locked. End the show to edit them.",
                            style = FczType.body(13.sp, FontWeight.Medium), color = c.redText)
                    }
                }

                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    profiles.forEach { p ->
                        ProfileCard(p, p.id == activeProfileId, enabled = editable || p.id == activeProfileId) { onSelectProfile(p.id) }
                    }
                    Column(
                        Modifier.fczEnter().fczPress(onAddProfile, enabled = editable).size(74.dp).clip(RoundedCornerShape(16.dp)).background(c.track)
                            .semantics { contentDescription = "Add server profile" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                    ) {
                        Icon(FczIcons.Plus, null, tint = c.ink, modifier = Modifier.size(22.dp))
                        Text("New", style = FczType.body(13.sp, FontWeight.Bold), color = c.ink)
                    }
                }

                FczField("Profile name", name, { name = it }, Modifier.fillMaxWidth(), enabled = editable, placeholder = "e.g. FCZ Main")

                FczSegmented(
                    options = listOf(ServerType.ICECAST to "Icecast", ServerType.SHOUTCAST to "SHOUTcast"),
                    selected = streamConfig.serverType,
                    onSelect = { t ->
                        val port = if (t == ServerType.SHOUTCAST && streamConfig.port == 8000) 8010 else streamConfig.port
                        onConfigChange(streamConfig.copy(serverType = t, port = port))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                    enabled = editable,
                    fontSize = 15.sp
                )

                FczField("Host / IP", streamConfig.host, { onConfigChange(streamConfig.copy(host = it)) }, Modifier.fillMaxWidth(),
                    enabled = editable, placeholder = "radio.example.com")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FczField(
                        "Port", streamConfig.port.toString(),
                        { v -> v.filter { it.isDigit() }.take(5).toIntOrNull()?.let { onConfigChange(streamConfig.copy(port = it)) } },
                        Modifier.width(104.dp), enabled = editable, numeric = true
                    )
                    if (ic) {
                        FczField("Mount point", streamConfig.mountPoint, { onConfigChange(streamConfig.copy(mountPoint = it)) },
                            Modifier.weight(1f), enabled = editable, placeholder = "/stream")
                    } else {
                        FczField("Stream ID (SID)", streamConfig.shoutcastStreamId,
                            { onConfigChange(streamConfig.copy(shoutcastStreamId = it)) }, Modifier.weight(1f), enabled = editable, numeric = true)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (ic) {
                        FczField("Username", streamConfig.username, { onConfigChange(streamConfig.copy(username = it)) },
                            Modifier.weight(1f), enabled = editable, placeholder = "source")
                    } else {
                        FczField("DJ name", streamConfig.shoutcastDjName, { onConfigChange(streamConfig.copy(shoutcastDjName = it)) },
                            Modifier.weight(1f), enabled = editable, placeholder = "optional")
                    }
                    FczField(
                        if (ic) "Password" else "DJ password", streamConfig.password,
                        { onConfigChange(streamConfig.copy(password = it)) }, Modifier.weight(1f),
                        enabled = editable, password = !showPassword,
                        trailing = {
                            Box(Modifier.size(28.dp).clickable { showPassword = !showPassword }
                                .semantics { contentDescription = if (showPassword) "Hide password" else "Show password" },
                                contentAlignment = Alignment.Center) {
                                Icon(if (showPassword) FczIcons.EyeOff else FczIcons.Eye, null,
                                    tint = c.soft, modifier = Modifier.size(18.dp))
                            }
                        }
                    )
                }

                if (ic) {
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FczSwitch(streamConfig.useTls, { onConfigChange(streamConfig.copy(useTls = it)) }, enabled = editable,
                            contentDescription = "Use TLS")
                        Text("TLS", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink)
                        Spacer(Modifier.weight(1f))
                        FczSegmented(
                            options = IcecastProtocol.entries.map { it to it.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } },
                            selected = streamConfig.icecastProtocol,
                            onSelect = { onConfigChange(streamConfig.copy(icecastProtocol = it)) },
                            modifier = Modifier.width(196.dp),
                            height = 36.dp,
                            enabled = editable,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FczSwitch(streamConfig.shoutcastPublic, { onConfigChange(streamConfig.copy(shoutcastPublic = it)) },
                            enabled = editable, contentDescription = "List publicly")
                        Text("List publicly", style = FczType.body(14.sp, FontWeight.Bold), color = c.ink)
                        Spacer(Modifier.weight(1f))
                        Text("SHOUTcast v2 with DJ login", style = FczType.body(12.sp), color = c.soft)
                    }
                }

                if (testRunning || !testMessage.isNullOrBlank()) {
                    val ok = testMessage != null && !testMessage.startsWith("Failed", ignoreCase = true) && !testRunning
                    val bad = testMessage != null && testMessage.startsWith("Failed", ignoreCase = true)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (bad) c.redSoft else if (ok) c.greenSoft else c.segTrack).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            testRunning -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = c.ink)
                            bad -> Icon(FczIcons.Alert, null, tint = c.redText, modifier = Modifier.size(18.dp))
                            else -> Icon(FczIcons.Check, null, tint = c.greenText, modifier = Modifier.size(18.dp))
                        }
                        Text(testMessage ?: "Testing…", style = FczType.body(13.sp, FontWeight.SemiBold),
                            color = if (bad) c.redText else if (ok) c.greenText else c.ink)
                    }
                }

                FczField("Station name", streamConfig.streamName, { onConfigChange(streamConfig.copy(streamName = it)) },
                    Modifier.fillMaxWidth(), enabled = editable, placeholder = "FCZCaster Live")
                FczField("Guest call server", guestCallApiBaseUrl, onGuestCallApiBaseUrlChange, Modifier.fillMaxWidth(),
                    enabled = editable, placeholder = "https://your-server.example/fczcaster/")
                if (!savedMessage.isNullOrBlank()) {
                    Text(savedMessage, style = FczType.body(13.sp, FontWeight.Medium), color = c.greenText)
                }
                Spacer(Modifier.height(4.dp))
            }

            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FczButton("Test", onTestConnection, Modifier.weight(1f), style = FczButtonStyle.OUTLINE, height = 42.dp,
                    fontSize = 14.5.sp, enabled = !testRunning && editable)
                FczButton("Save profile", { onSaveProfile(name) }, Modifier.weight(2f), height = 42.dp, fontSize = 14.5.sp,
                    enabled = editable)
            }
        }
    }
}

@Composable
private fun ProfileCard(p: ServerProfile, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalFcz.current
    Column(
        Modifier
            .fczEnter()
            .fczPress(onClick, enabled = enabled)
            .width(152.dp)
            .height(74.dp)
            .then(if (active) Modifier.fczDisplaySurface(c, 16.dp) else Modifier.fczSurface(c, 16.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (p.serverType == ServerType.ICECAST) "Icecast" else "SHOUTcast", style = FczType.body(12.sp, FontWeight.SemiBold),
                color = if (active) c.displayCyan else c.muted, modifier = Modifier.weight(1f))
            if (active) Box(Modifier.size(8.dp).clip(CircleShape).background(c.green))
        }
        Text(p.name, style = FczType.heading(19.sp), color = if (active) c.displayInk else c.ink, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text(
            if (p.serverType == ServerType.ICECAST) ":${p.port}${p.mountPoint}" else ":${p.port} · SID ${p.shoutcastStreamId}",
            style = FczType.num(12.sp), color = if (active) c.displayDim else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
