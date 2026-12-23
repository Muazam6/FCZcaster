package com.fczcaster.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczTile
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczSpringTo

private class Step(val icon: ImageVector, val color: Color, val title: String, val text: String)

private val steps = listOf(
    Step(FczIcons.Person, Color(0xFF0A6F7D), "Set your name and photo", "Setup › Presenter. Both show on the Live screen."),
    Step(FczIcons.Server, Color(0xFF0A66C2), "Add your server", "Setup › Broadcast server. Fill in the details, tap Test, then Save profile."),
    Step(FczIcons.Music, Color(0xFFA86400), "Choose your music", "Library: tap + and pick songs. Drag the two lines to change the order."),
    Step(FczIcons.Mic, Color(0xFF3A404A), "Turn your mic on", "Live › Mic card. Music dips by itself while you talk."),
    Step(FczIcons.Radio, Color(0xFF1B8A56), "Tap GO LIVE", "The big middle button. It turns red on air; tap it again to end."),
    Step(FczIcons.PersonAdd, Color(0xFF5B48B8), "Invite a guest", "Guest card › Invite, then share the link. Up to five guests, no app needed.")
)

/** Problem to fix. Texts name the buttons exactly as they appear in the app. */
private val fixes = listOf(
    "Can't go live" to "Setup › Broadcast server › Test. Check the address, port and password with your radio host. Icecast needs the right mount, SHOUTcast the right stream ID. Try switching TLS off.",
    "Connects, then drops" to "Move closer to WiFi or lower the bitrate to 64 or 96 in Setup › Stream quality, and raise the network buffer. Keep Auto-reconnect on.",
    "Stream stops when the screen is off" to "In your phone's battery settings, set FCZcaster to Unrestricted. On Xiaomi, Oppo, Vivo and Huawei also allow Autostart.",
    "Listeners can't hear me" to "Turn the Mic card on and check that its bar moves when you talk. A phone call or another app can take the mic: end it, then tap Mic off and Mic on.",
    "Listeners can't hear the music" to "Look at the Music card: it must say Playing, not Muted. Ducked means the music dips because you are talking.",
    "Song names don't show" to "Turn on Send song titles in Setup › Stream quality. If the Live screen says Song names refused, ask your radio host to allow title updates for your login.",
    "Sound is distorted" to "Lower Mic or Music until Master no longer says Too loud. Keep the Limiter on.",
    "Echo while a guest is on" to "Use headphones, and ask the guest to do the same.",
    "The guest link doesn't open" to "Check Guest call server in Setup › Broadcast server. Guests need to allow the microphone in their browser.",
    "A song won't play" to "The file was moved or deleted. Remove it from the Library and add it again with +.",
    "The app feels slow or the phone gets warm" to "Setup › Appearance: turn Animations off."
)

private val tips = listOf(
    "Tap the song on the Live screen for the full player, then swipe the covers to change song.",
    "The repeat button goes: off, this song, all songs, shuffle.",
    "Up next is hidden on short screens. The full player always shows it.",
    "Double-tap any fader to put it back to 0 dB. Leave the limiter on.",
    "Appearance has four themes. Turn animations off there to save battery.",
    "Record every show: Mixer › Show recording.",
    "Use headphones, so guests don't hear an echo and music doesn't leak into your mic.",
    "SHOUTcast with a username: type it in DJ name, or put Username:Password in the password box."
)

/** SETUP › How to use. */
@Composable
fun HelpScreen(modifier: Modifier = Modifier, onBack: () -> Unit = {}) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FczBackBar("How to use", onBack)
            steps.forEach { step ->
                FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FczTile(step.icon, step.color, size = 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(step.title, style = FczType.heading(19.sp), color = c.ink)
                            Text(step.text, style = FczType.body(13.sp), color = c.muted)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.amberSoft).padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(FczIcons.Alert, null, tint = c.amberText, modifier = Modifier.size(20.dp))
                Text("Set FCZcaster to Unrestricted in your phone's battery settings, or Android may stop the stream when the screen is off.",
                    style = FczType.body(13.sp), color = c.amberText)
            }
            FczLabel("Something not working?")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
                var open by remember { mutableStateOf(-1) }
                fixes.forEachIndexed { i, (problem, fix) ->
                    if (i > 0) FczHairline()
                    val turn by fczSpringTo(if (open == i) 1f else 0f)
                    Column(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }.padding(vertical = 13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(problem, style = FczType.body(14.5.sp, FontWeight.Bold), color = c.ink, modifier = Modifier.weight(1f))
                            Icon(FczIcons.Forward, null, tint = c.muted, modifier = Modifier.size(18.dp).rotate(90f * turn))
                        }
                        if (open == i) Text(fix, style = FczType.body(13.5.sp), color = c.muted, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
            FczLabel("Tips")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                tips.forEachIndexed { i, t ->
                    if (i > 0) Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("•", style = FczType.body(13.sp), color = c.muted)
                        Text(t, style = FczType.body(13.sp), color = c.ink)
                    }
                }
            }
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}
