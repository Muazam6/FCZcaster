package com.fczcaster.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.LightTint
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczColors
import com.fczcaster.feature.dashboard.components.FczIcons
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczPalettes
import com.fczcaster.feature.dashboard.components.FczSwitchRow
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.LocalFczMotion
import com.fczcaster.feature.dashboard.components.LocalFczNavSpace
import com.fczcaster.feature.dashboard.components.LocalFczReveal
import com.fczcaster.feature.dashboard.components.fczColorsForTheme
import com.fczcaster.feature.dashboard.components.fczEnter
import com.fczcaster.feature.dashboard.components.fczPress
import com.fczcaster.feature.dashboard.components.fczSurface

/** SETUP › Appearance: the four themes, animations on/off, button colour. */
@Composable
fun ThemeScreen(
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {}
) {
    CompositionLocalProvider(LocalFcz provides fczColorsForTheme()) {
        val c = LocalFcz.current
        val followPhone = settings.themeMode == ThemeMode.SYSTEM
        val reveal = LocalFczReveal.current
        val motion = LocalFczMotion.current
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FczBackBar("Appearance", onBack)
            FczLabel("Theme")
            val light = settings.themeMode != ThemeMode.DARK && !(followPhone && c.isDark)
            LIGHT_LOOKS.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (tint, name) ->
                        ThemeCard(
                            name = name,
                            selected = if (tint == null) !light else light && settings.lightTint == tint,
                            look = FczPalettes.of(tint ?: LightTint.ICE, tint == null, settings.accentColor),
                            modifier = Modifier.weight(1f)
                        ) { at ->
                            val next = when {
                                tint == null -> settings.copy(themeMode = ThemeMode.DARK)
                                followPhone && !c.isDark -> settings.copy(lightTint = tint)
                                else -> settings.copy(themeMode = ThemeMode.LIGHT, lightTint = tint)
                            }
                            if (next != settings) {
                                if (reveal != null) reveal.change(at, motion) { onSettingsChange(next) } else onSettingsChange(next)
                            }
                        }
                    }
                }
            }
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczSwitchRow(
                    "Follow phone setting", "Slate when your phone is in dark mode", followPhone,
                    { on -> onSettingsChange(settings.copy(themeMode = if (on) ThemeMode.SYSTEM else if (c.isDark) ThemeMode.DARK else ThemeMode.LIGHT)) },
                    showDivider = false
                )
                FczSwitchRow(
                    "Animations", "Turn off to save battery", settings.animations,
                    { on -> onSettingsChange(settings.copy(animations = on)) }, showDivider = true
                )
            }
            FczLabel("Button colour")
            Row(Modifier.fillMaxWidth().fczEnter(), horizontalArrangement = Arrangement.SpaceBetween) {
                AccentColor.entries.forEach { accent ->
                    val selected = settings.accentColor == accent
                    Column(
                        Modifier.fczPress({ onSettingsChange(settings.copy(accentColor = accent)) }, role = Role.RadioButton, scale = 0.88f)
                            .semantics { contentDescription = "${accentLabel(accent)} accent" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .then(if (selected) Modifier.border(2.5.dp, c.ink, CircleShape) else Modifier)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(Modifier.fillMaxSize().clip(CircleShape).background(accentSwatchColor(accent)), contentAlignment = Alignment.Center) {
                                if (selected) Icon(FczIcons.Check, null, tint = Color.White, modifier = Modifier.size(17.dp))
                            }
                        }
                        Text(accentLabel(accent), style = FczType.body(12.sp, if (selected) FontWeight.Bold else FontWeight.Medium),
                            color = if (selected) c.ink else c.soft)
                    }
                }
            }
            Text("Green, amber and red always mean safe, careful and on air, whatever you pick.",
                style = FczType.body(12.5.sp), color = c.soft)
            Spacer(Modifier.height(LocalFczNavSpace.current))
        }
    }
}

/** The four looks. null = Slate (dark). */
private val LIGHT_LOOKS = listOf(LightTint.ICE to "Ice blue", LightTint.SAND to "Sand", LightTint.LILAC to "Lilac", null to "Slate")

/** A small picture of the Live screen in that theme. Reports where it was tapped, so the change can grow from there. */
@Composable
private fun ThemeCard(name: String, selected: Boolean, look: FczColors, modifier: Modifier, onPick: (Offset) -> Unit) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(18.dp)
    var middle by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier
            .fczEnter()
            .onGloballyPositioned { middle = it.boundsInRoot().center }
            .fczPress({ onPick(middle) }, role = Role.RadioButton, scale = 0.94f)
            .fczSurface(c, 18.dp, border = if (selected) c.cyanText else null)
            .semantics { this.selected = selected }
    ) {
        Column(
            Modifier.fillMaxWidth().height(96.dp).background(Brush.linearGradient(listOf(look.bg, look.bg2))).padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(look.displayHi, look.display))), contentAlignment = Alignment.Center) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFFD4F1FF), Color(0xFF1E8DF0), Color(0xFF073F7E)))))
            }
            Row(Modifier.fillMaxWidth().height(20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) { Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(6.dp)).background(look.card)) }
            }
            Box(Modifier.fillMaxWidth().height(13.dp).clip(CircleShape).background(look.card.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
                Box(Modifier.size(11.dp).clip(CircleShape).background(look.green))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = FczType.body(14.sp, FontWeight.Bold), color = c.ink, modifier = Modifier.weight(1f))
            if (selected) Icon(FczIcons.Check, null, tint = c.cyanText, modifier = Modifier.size(18.dp))
        }
    }
}

/** Same tones as FczPalettes.of(). */
private fun accentSwatchColor(accent: AccentColor): Color = when (accent) {
    AccentColor.TEAL -> Color(0xFF07617E)
    AccentColor.OCEAN -> Color(0xFF0A66C2)
    AccentColor.PURPLE -> Color(0xFF6A3FA0)
    AccentColor.CRIMSON -> Color(0xFFB8213A)
    AccentColor.EMERALD -> Color(0xFF18734A)
    AccentColor.SUNSET -> Color(0xFFA9560C)
}

private fun accentLabel(accent: AccentColor): String = when (accent) {
    AccentColor.TEAL -> "Teal"
    AccentColor.OCEAN -> "Blue"
    AccentColor.PURPLE -> "Purple"
    AccentColor.CRIMSON -> "Crimson"
    AccentColor.EMERALD -> "Emerald"
    AccentColor.SUNSET -> "Sunset"
}
