package com.fczcaster.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.BuildConfig
import com.fczcaster.R
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczDisplay
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme

private val builtWith = listOf(
    "Jetpack Compose" to "Interface",
    "Media3 ExoPlayer" to "Music deck",
    "TAndroidLame" to "MP3 encoder",
    "Agora Voice SDK" to "Guest calls",
    "OkHttp" to "Networking"
)

/** SETUP › About — version, credits, links. */
@Composable
fun AboutScreen(modifier: Modifier = Modifier, onBack: () -> Unit = {}) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val uri = LocalUriHandler.current
        val version = BuildConfig.VERSION_NAME.replace("-debug", "", ignoreCase = true)
        Column(
            modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FczBackBar("About", onBack)
            FczDisplay(Modifier.fillMaxWidth(), padding = PaddingValues(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 22.dp), radius = 22.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(68.dp).clip(RoundedCornerShape(18.dp)).background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(painterResource(R.drawable.fcz_logo), contentDescription = null, contentScale = ContentScale.Fit,
                            modifier = Modifier.size(46.dp))
                    }
                    Text("FCZcaster", style = FczType.heading(26.sp), color = c.displayInk)
                    Text("Your mobile broadcast studio for Icecast & SHOUTcast", style = FczType.body(14.sp),
                        color = Color(0xFFB9BEC6), textAlign = TextAlign.Center)
                    Text(
                        "VERSION $version", style = FczType.num(11.sp), color = c.displayCyan,
                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).border(1.dp, c.displayCyan.copy(alpha = 0.4f), RoundedCornerShape(7.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(46.dp).clickable(role = Role.Button) { uri.openUri("https://www.friendchatzone.com") },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Website", style = FczType.body(15.sp, FontWeight.SemiBold), color = c.ink)
                        Text("friendchatzone.com", style = FczType.num(11.sp), color = c.muted)
                    }
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = c.faint, modifier = Modifier.size(18.dp))
                }
            }
            FczLabel("Credits")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                Text("Noorie — Project Owner", style = FczType.body(15.sp, FontWeight.SemiBold), color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text("FCZCaster was made possible under Noorie's supervision, with her tips, suggestions and help throughout the project.",
                    style = FczType.body(13.sp), color = c.muted)
                Spacer(Modifier.height(12.dp))
                FczHairline()
                Spacer(Modifier.height(12.dp))
                Text("Dedicated to RJ Head Dhanak", style = FczType.body(15.sp, FontWeight.SemiBold), color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text("With respect and gratitude for the inspiration behind live radio broadcasting.",
                    style = FczType.body(13.sp), color = c.muted)
            }
            FczLabel("Built with")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                builtWith.forEachIndexed { i, (lib, role) ->
                    if (i > 0) FczHairline()
                    Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(lib, style = FczType.body(14.sp, FontWeight.Medium), color = c.ink, modifier = Modifier.weight(1f))
                        Text(role.uppercase(), style = FczType.label(12.sp, 1.2.sp), color = c.muted)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_flag_pakistan), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Made in Pakistan for broadcasters worldwide", style = FczType.num(11.sp), color = c.muted)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
