package com.fczcaster.feature.logs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.fczcaster.core.common.AppLogger
import com.fczcaster.core.model.LogEntry
import com.fczcaster.core.model.LogLevel

@Composable
fun LogsScreen(
    logs: List<LogEntry>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("Logs", style = MaterialTheme.typography.headlineLarge)
        Button(onClick = onClear, modifier = Modifier.padding(vertical = 8.dp)) { Text("Clear Logs") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(logs.reversed(), key = { it.id }) { entry ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "${AppLogger.formatTimestamp(entry.timestamp)} [${entry.level}] ${entry.tag}",
                            color = levelColor(entry.level),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(entry.message, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun levelColor(level: LogLevel): Color = when (level) {
    LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
    LogLevel.INFO -> MaterialTheme.colorScheme.primary
    LogLevel.WARN -> Color(0xFFE6A817)
    LogLevel.ERROR -> MaterialTheme.colorScheme.error
}
