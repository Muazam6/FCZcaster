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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.semantics.Role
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
import com.fczcaster.feature.dashboard.components.FczSegmented
import com.fczcaster.feature.dashboard.components.FczSwitch
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme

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

        Column(modifier.fillMaxSize().background(c.bg)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FczBackBar("Broadcast server", onBack) {
                    Box {
                        FczIconButton(Icons.Default.MoreVert, "Server options", { menu = true })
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
                        Icon(Icons.Default.Lock, null, tint = c.redText, modifier = Modifier.size(18.dp))
                        Text("On air — server settings are locked. End the show to edit them.",
                            style = FczType.body(13.sp, FontWeight.Medium), color = c.redText)
                    }
                }

                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    profiles.forEach { p ->
                        ProfileCard(p, p.id == activeProfileId, enabled = editable || p.id == activeProfileId) { onSelectProfile(p.id) }
                    }
                    Column(
                        Modifier.size(72.dp).clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, c.keyBorder, RoundedCornerShape(16.dp))
                            .clickable(enabled = editable, role = Role.Button, onClick = onAddProfile)
                            .semantics { contentDescription = "Add server profile" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                    ) {
                        Icon(Icons.Default.Add, null, tint = c.ink, modifier = Modifier.size(22.dp))
                        Text("NEW", style = FczType.label(12.sp, 1.sp), color = c.ink)
                    }
                }

                FczField("Profile name", name, { name = it }, Modifier.fillMaxWidth(), enabled = editable, placeholder = "e.g. FCZ Main")

                FczSegmented(
                    options = listOf(ServerType.ICECAST to "Icecast", ServerType.SHOUTCAST to "Shoutcast"),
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
                                Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, null,
                                    tint = c.faint, modifier = Modifier.size(18.dp))
                            }
                        }
                    )
                }

                if (ic) {
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FczSwitch(streamConfig.useTls, { onConfigChange(streamConfig.copy(useTls = it)) }, enabled = editable,
                            contentDescription = "Use TLS")
                        Text("TLS", style = FczType.label(14.sp, 1.sp), color = c.ink)
                        Spacer(Modifier.weight(1f))
                        FczSegmented(
                            options = IcecastProtocol.entries.map { it to it.name },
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
                        Text("LIST PUBLICLY", style = FczType.label(14.sp, 1.sp), color = c.ink)
                        Spacer(Modifier.weight(1f))
                        Text("SHOUTcast v2 · DJ auth", style = FczType.num(10.sp), color = c.muted)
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
                            bad -> Icon(Icons.Default.ErrorOutline, null, tint = c.redText, modifier = Modifier.size(18.dp))
                            else -> Icon(Icons.Default.Check, null, tint = c.greenText, modifier = Modifier.size(18.dp))
                        }
                        Text(testMessage ?: "Testing…", style = FczType.num(11.sp),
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
                Modifier.fillMaxWidth().background(c.navBg).navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FczButton("Test", onTestConnection, Modifier.weight(1f), style = FczButtonStyle.OUTLINE, height = 50.dp,
                    fontSize = 16.sp, enabled = !testRunning && editable)
                FczButton("Save profile", { onSaveProfile(name) }, Modifier.weight(2f), height = 50.dp, fontSize = 16.sp,
                    enabled = editable)
            }
        }
    }
}

@Composable
private fun ProfileCard(p: ServerProfile, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .width(152.dp)
            .height(72.dp)
            .clip(shape)
            .background(if (active) c.display else c.card)
            .border(1.dp, if (active) c.display else c.cardBorder, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (p.serverType == ServerType.ICECAST) "ICECAST" else "SHOUTCAST", style = FczType.label(11.sp, 1.2.sp),
                color = if (active) c.displayCyan else c.muted, modifier = Modifier.weight(1f))
            if (active) Box(Modifier.size(8.dp).clip(CircleShape).background(c.green))
        }
        Text(p.name, style = FczType.heading(19.sp), color = if (active) c.displayInk else c.ink, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Text(
            if (p.serverType == ServerType.ICECAST) ":${p.port}${p.mountPoint}" else ":${p.port} · SID ${p.shoutcastStreamId}",
            style = FczType.num(10.sp), color = if (active) c.displayDim else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
