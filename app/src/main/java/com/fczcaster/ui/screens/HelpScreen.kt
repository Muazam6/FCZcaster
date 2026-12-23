package com.fczcaster.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme

private val steps = listOf(
    "Set your name & photo" to "Setup › Presenter. Tap the photo to pick a picture and type your RJ / DJ name. Both show on the Live screen.",
    "Add your server" to "Setup › Broadcast server. Enter host, port, mount and password, tap Test, then Save profile. Save more servers and switch any time.",
    "Choose your music" to "Library › tap + and pick one or many songs. You can add more during a show. Drag ≡ to order songs, or build playlists with Select › Add to playlist.",
    "Turn your mic on" to "Live › MIC card › MIC ON. Music ducks automatically while you talk close to the mic. Too quiet to duck? Raise Gain a little.",
    "Tap GO LIVE" to "Tap the big green button in the middle of the bottom bar. It turns red while on air; tap it and confirm to end the show.",
    "Invite a guest" to "Optional: GUEST card › Invite and share the link. Up to five guests join from any browser — mute or remove each one."
)

private val tips = listOf(
    "Player: tap the repeat button to cycle Repeat off → Repeat one → Repeat all → Shuffle. Drag the bar to seek.",
    "Up next shows the next three songs under the player (hidden on short screens). Tap one to play it now.",
    "Show recording: Setup › Show recording records every show automatically as WAV or AAC.",
    "Keep peaks out of the red. Leave the limiter on; double-tap any fader to reset it to 0 dB.",
    "Appearance: Light or Slate theme, or follow your phone. The layout is compact for small phones.",
    "Use headphones so guests don't hear themselves echo, and so music doesn't leak into your mic.",
    "Removing guests needs the latest api.php and guest.js uploaded to your guest call server.",
    "Shoutcast with a username: type it in DJ name, or enter Username:Password in the password field."
)

/** SETUP › How to use. */
@Composable
fun HelpScreen(modifier: Modifier = Modifier, onBack: () -> Unit = {}) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        Column(
            modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FczBackBar("How to use", onBack)
            FczDisplay(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 18.dp)) {
                Text("On air in six steps", style = FczType.heading(22.sp), color = c.displayInk)
                Spacer(Modifier.height(6.dp))
                Text("FCZcaster v2.0 · about five minutes the first time.", style = FczType.body(12.sp), color = c.displayDim)
            }
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                steps.forEachIndexed { i, (title, body) ->
                    val last = i == steps.lastIndex
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.width(28.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(if (i == 4) c.green else c.lit),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${i + 1}", style = FczType.num(13.sp, FontWeight.Medium), color = if (i == 4) c.greenInk else c.onLit)
                            }
                            if (!last) Box(Modifier.width(2.dp).weight(1f).padding(vertical = 4.dp).background(c.keyBorder))
                        }
                        Column(Modifier.weight(1f).padding(top = 5.dp, bottom = if (last) 0.dp else 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(title, style = FczType.heading(17.sp), color = c.ink)
                            Text(body, style = FczType.body(12.sp), color = c.muted)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.amberSoft).padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.WarningAmber, null, tint = c.amberText, modifier = Modifier.size(20.dp))
                Text("Set FCZcaster to Unrestricted in your phone's battery settings, or Android may stop the stream when the screen is off.",
                    style = FczType.body(13.sp), color = c.amberText)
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
            Spacer(Modifier.height(16.dp))
        }
    }
}
