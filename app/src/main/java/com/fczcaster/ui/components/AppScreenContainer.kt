package com.fczcaster.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fczcaster.feature.dashboard.components.WindowWidthClass
import com.fczcaster.feature.dashboard.components.contentMaxWidthDp
import com.fczcaster.feature.dashboard.components.rememberWindowWidthClass

@Composable
fun AppScreenContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val widthClass = rememberWindowWidthClass()
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (widthClass == WindowWidthClass.MEDIUM || widthClass == WindowWidthClass.EXPANDED) {
            // Tablets / foldables: centred readable column instead of stretched panels.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = widthClass.contentMaxWidthDp().dp).fillMaxWidth()) {
                    content()
                }
            }
        } else {
            content()
        }
    }
}
