package com.fczcaster.feature.settings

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fczcaster.core.model.AccentColor
import com.fczcaster.core.model.AppSettings
import com.fczcaster.core.model.ThemeMode
import com.fczcaster.feature.dashboard.components.FczBackBar
import com.fczcaster.feature.dashboard.components.FczCard
import com.fczcaster.feature.dashboard.components.FczLabel
import com.fczcaster.feature.dashboard.components.FczSwitchRow
import com.fczcaster.feature.dashboard.components.FczType
import com.fczcaster.feature.dashboard.components.LocalFcz
import com.fczcaster.feature.dashboard.components.fczColorsForTheme

/** SETUP › Appearance — Light / Slate theme, follow phone setting, accent colour. */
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
        Column(
            modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            FczBackBar("Appearance", onBack)
            FczLabel("Theme", Modifier.padding(bottom = 0.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ThemeCard(
                    name = "Light",
                    selected = settings.themeMode == ThemeMode.LIGHT || (followPhone && !c.isDark),
                    bg = Color(0xFFF2F1EC), card = Color(0xFFFFFFFF), line = Color(0xFFE2E0D8), display = Color(0xFF15171B),
                    modifier = Modifier.weight(1f)
                ) { onSettingsChange(settings.copy(themeMode = ThemeMode.LIGHT)) }
                ThemeCard(
                    name = "Slate",
                    selected = settings.themeMode == ThemeMode.DARK || (followPhone && c.isDark),
                    bg = Color(0xFF2B3038), card = Color(0xFF343A43), line = Color(0xFF48505B), display = Color(0xFF1B1E23),
                    modifier = Modifier.weight(1f)
                ) { onSettingsChange(settings.copy(themeMode = ThemeMode.DARK)) }
            }
            FczCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp)) {
                FczSwitchRow(
                    "Follow phone setting", "Switch to Slate when your phone is in dark mode", followPhone,
                    { on -> onSettingsChange(settings.copy(themeMode = if (on) ThemeMode.SYSTEM else if (c.isDark) ThemeMode.DARK else ThemeMode.LIGHT)) },
                    showDivider = false
                )
            }
            FczLabel("Accent")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                AccentColor.entries.forEach { accent ->
                    val selected = settings.accentColor == accent
                    Column(
                        Modifier.clickable(role = Role.RadioButton) { onSettingsChange(settings.copy(accentColor = accent)) }
                            .semantics { contentDescription = "${accentLabel(accent)} accent" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .then(if (selected) Modifier.border(2.dp, c.ink, RoundedCornerShape(17.dp)) else Modifier)
                                .padding(3.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accentSwatchColor(accent)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text(accentLabel(accent), style = FczType.body(11.sp, if (selected) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (selected) c.ink else c.muted)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.segTrack).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Signal colours never change", style = FczType.body(13.sp, FontWeight.SemiBold), color = c.ink)
                Text(
                    "Green, amber and red always mean safe level, headroom and clip / on air, whatever accent you pick. " +
                        "The accent colours buttons and links in the settings screens.",
                    style = FczType.body(12.sp), color = c.muted
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ThemeCard(
    name: String,
    selected: Boolean,
    bg: Color,
    card: Color,
    line: Color,
    display: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val c = LocalFcz.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(c.card)
            .border(if (selected) 3.dp else 1.5.dp, if (selected) c.ink else c.keyBorder, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)).background(bg).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(9.dp)).background(display).padding(horizontal = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
            ) {
                Box(Modifier.fillMaxWidth(0.6f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xD9F5F6F8)))
                Box(Modifier.fillMaxWidth(0.7f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF34D17E)))
            }
            Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(8.dp)).background(card).border(1.dp, line, RoundedCornerShape(8.dp)))
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)).background(card).border(1.dp, line, RoundedCornerShape(8.dp)))
                Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)).background(card).border(1.dp, line, RoundedCornerShape(8.dp)))
            }
            Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(7.dp)).background(display).padding(3.dp)) {
                Box(Modifier.size(16.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF34D17E)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = FczType.heading(18.sp), color = c.ink, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) c.ink else c.knobBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) { if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(c.ink)) }
        }
    }
}

/** Matches ui.theme.Color.kt base tones (this module can't reach the app module's palette). */
private fun accentSwatchColor(accent: AccentColor): Color = when (accent) {
    AccentColor.TEAL -> Color(0xFF07617E)
    AccentColor.OCEAN -> Color(0xFF1565C0)
    AccentColor.PURPLE -> Color(0xFF6A3FA0)
    AccentColor.CRIMSON -> Color(0xFFC62839)
    AccentColor.EMERALD -> Color(0xFF1E8A5A)
    AccentColor.SUNSET -> Color(0xFFD9791D)
}

private fun accentLabel(accent: AccentColor): String = when (accent) {
    AccentColor.TEAL -> "Teal"
    AccentColor.OCEAN -> "Ocean"
    AccentColor.PURPLE -> "Purple"
    AccentColor.CRIMSON -> "Crimson"
    AccentColor.EMERALD -> "Emerald"
    AccentColor.SUNSET -> "Sunset"
}
