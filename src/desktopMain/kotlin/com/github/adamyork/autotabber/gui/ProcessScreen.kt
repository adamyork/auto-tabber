package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.gui.component.PanelUi
import me.tatarka.inject.annotations.Inject

class ProcessScreen @Inject constructor(
    private val panelUi: PanelUi,
    private val colorScheme: AutoTabberColorScheme
) {
    @Composable
    fun Content(
        statusText: String,
        progress: Float? = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            panelUi.Build(modifier = Modifier.widthIn(max = 520.dp)) {
                Text(text = "Analyzing recording", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = colorScheme.getTrackColor(),
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                } else {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = colorScheme.getTrackColor(),
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            }
        }
    }
}
