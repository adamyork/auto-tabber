package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

class LoadScreen {

    @Composable
    fun Content(onTabIt: (String) -> Unit) {
        var selectedFilePath by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Text(
                text = "Source",
                style = MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold
            )

            // File Picker Trigger
            OutlinedButton(
                onClick = {
                    val pickedPath = openWavFilePicker()
                    if (pickedPath != null) {
                        selectedFilePath = pickedPath
                    }
                }
            ) {
                Text("Choose WAV File...")
            }

            // Full Filename and Path Label
            Text(
                text = selectedFilePath ?: "No file selected",
                style = MaterialTheme.typography.body2,
                color = if (selectedFilePath != null) {
                    MaterialTheme.colors.onSurface
                } else {
                    MaterialTheme.colors.onSurface.copy(alpha = 0.6f)
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Action Button
            Button(
                onClick = {
                    selectedFilePath?.let { path -> onTabIt(path) }
                },
                enabled = selectedFilePath != null
            ) {
                Text("Tab It")
            }
        }
    }

    private fun openWavFilePicker(): String? {
        val dialog = FileDialog(null as Frame?, "Select Isolated Guitar WAV", FileDialog.LOAD).apply {
            file = "*.wav"
            setFilenameFilter { _, name -> name.endsWith(".wav", ignoreCase = true) }
            isVisible = true
        }

        val directory = dialog.directory
        val filename = dialog.file
        return if (directory != null && filename != null) {
            File(directory, filename).absolutePath
        } else {
            null
        }
    }
}