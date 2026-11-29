package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.layout.*
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.gui.data.TabResult
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

class SaveScreen {

    @Composable
    fun Content(result: TabResult) {
        val fileName = remember(result.sourceFilePath) {
            File(result.sourceFilePath).name
        }
        var savedStatus by remember { mutableStateOf<String?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // File Name Header
            Text(
                text = fileName,
                style = MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold
            )

            // BPM Label and Value
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "BPM:",
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = result.bpm.toString(),
                    style = MaterialTheme.typography.body1
                )
            }

            // Key Label and Value
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Key:",
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = result.key,
                    style = MaterialTheme.typography.body1
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Save Button
            Button(
                onClick = {
                    val defaultOutputName = File(result.sourceFilePath).nameWithoutExtension + ".txt"
                    val destination = openSaveAsDialog(defaultOutputName)
                    if (destination != null) {
                        destination.writeText(result.tabContent)
                        savedStatus = "Saved to ${destination.absolutePath}"
                    }
                }
            ) {
                Text("Save")
            }

            // Optional confirmation feedback after saving
            savedStatus?.let { status ->
                Text(
                    text = status,
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }

    private fun openSaveAsDialog(defaultFilename: String): File? {
        val dialog = FileDialog(null as Frame?, "Save Guitar Tab", FileDialog.SAVE).apply {
            file = defaultFilename
            isVisible = true
        }

        val directory = dialog.directory
        val filename = dialog.file
        return if (directory != null && filename != null) {
            File(directory, filename)
        } else {
            null
        }
    }
}