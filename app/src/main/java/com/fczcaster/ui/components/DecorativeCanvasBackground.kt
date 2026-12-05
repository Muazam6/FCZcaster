package com.fczcaster.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.fczcaster.feature.dashboard.components.TitaniumFlowDecoration
import com.fczcaster.feature.dashboard.components.TitaniumFlowStyle

@Composable
fun DecorativeCanvasBackground(modifier: Modifier = Modifier) {
    TitaniumFlowDecoration(
        modifier = modifier,
        style = TitaniumFlowStyle.Screen
    )
}
