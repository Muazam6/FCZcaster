package com.fczcaster.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.fczcaster.feature.dashboard.components.FczHairline
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczPress
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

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
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FczBackBar("About", onBack)
            Column(
                Modifier.fillMaxWidth().fczEnter().padding(top = 4.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                LogoCoin(Modifier.padding(bottom = 14.dp))
                Text("FCZcaster", style = FczType.heading(34.sp), color = c.ink)
                Text("Version $version", style = FczType.body(14.sp, FontWeight.SemiBold), color = c.cyanText)
                Text("Your mobile broadcast studio for Icecast and SHOUTcast", style = FczType.body(14.sp),
                    color = c.soft, textAlign = TextAlign.Center)
            }
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                Row(
                    Modifier.fillMaxWidth().fczPress({ uri.openUri("https://www.friendchatzone.com") }, scale = 1f, slide = 6.dp).height(54.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Website", style = FczType.body(15.sp, FontWeight.Bold), color = c.ink)
                        Text("friendchatzone.com", style = FczType.body(12.5.sp), color = c.muted)
                    }
                    Icon(FczIcons.OpenOut, null, tint = c.faint, modifier = Modifier.size(18.dp))
                }
            }
            FczLabel("Credits")
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                Text("Noorie, Project Owner", style = FczType.body(15.sp, FontWeight.Bold), color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text("FCZcaster was made possible under Noorie's supervision, with her tips, suggestions and help throughout the project.",
                    style = FczType.body(13.sp), color = c.muted)
                Spacer(Modifier.height(12.dp))
                FczHairline()
                Spacer(Modifier.height(12.dp))
                Text("Dedicated to RJ Head Dhanak", style = FczType.body(15.sp, FontWeight.Bold), color = c.ink)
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
                        Text(role, style = FczType.body(13.sp), color = c.muted)
                    }
                }
            }
            Text("Made for broadcasters worldwide", style = FczType.body(13.sp, FontWeight.Medium), color = c.soft,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}

/**
 * The logo as a thick spinning coin. The rim is drawn as a stack of discs shifted sideways by the
 * turn angle, which reads as real thickness. Tap it to toss it.
 */
@Composable
private fun LogoCoin(modifier: Modifier = Modifier) {
    val motion = LocalFczMotion.current
    val scope = rememberCoroutineScope()
    val turn = remember { Animatable(0f) }
    val toss = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (motion) while (true) turn.animateTo(turn.value + 360f, tween(7000, easing = LinearEasing)) else turn.snapTo(0f)
    }
    Box(
        modifier.size(150.dp).graphicsLayer {
            translationY = -46.dp.toPx() * sin(toss.value * PI.toFloat())
        }.clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
            if (motion) scope.launch {
                toss.snapTo(0f)
                toss.animateTo(1f, tween(800, easing = FastOutSlowInEasing))
            }
        },
        contentAlignment = Alignment.Center
    ) {
        val angle = { turn.value + 360f * toss.value }
        val layers = 9
        for (i in 0 until layers) {
            // Back discs first; which side is the back depends on the way the coin faces.
            Box(Modifier.fillMaxSize().graphicsLayer {
                val a = Math.toRadians(angle().toDouble())
                val z = (i - (layers - 1) / 2f) * 1.7f * if (cos(a) >= 0) 1f else -1f
                cameraDistance = 14f * density
                rotationY = angle()
                translationX = (z * sin(a)).toFloat().dp.toPx()
            }.clip(CircleShape).background(if (i == 0 || i == layers - 2) Color(0xFF39B6F5) else Color(0xFF0A66C2)))
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val a = Math.toRadians(angle().toDouble())
                cameraDistance = 14f * density
                rotationY = angle()
                translationX = ((layers + 1) / 2f * 1.7f * sin(a) * if (cos(a) >= 0) 1 else -1).toFloat().dp.toPx()
            }.clip(CircleShape)
                .background(Brush.radialGradient(0f to Color.White, 1f to Color(0xFFDCECF9)))
                .border(8.dp, Color(0xFF1E8DF0), CircleShape).border(2.dp, Color(0xFFBFE0FA), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(R.drawable.fcz_logo), contentDescription = "FCZcaster logo", contentScale = ContentScale.Fit,
                modifier = Modifier.size(118.dp).clip(CircleShape).graphicsLayer {
                    // Never show the logo mirrored on the back.
                    scaleX = if (cos(Math.toRadians(angle().toDouble())) >= 0) 1f else -1f
                })
        }
    }
}
