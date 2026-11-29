@file:JvmName("Main")

package com.github.adamyork.autotabber

import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.github.adamyork.autotabber.gui.LoadScreen
import com.github.adamyork.autotabber.gui.ProcessScreen
import com.github.adamyork.autotabber.gui.SaveScreen
import com.github.adamyork.autotabber.gui.data.TabResult
import kotlinx.coroutines.delay

fun main() = application {
    val loadScreen = remember { LoadScreen() }
    val processScreen = remember { ProcessScreen() }
    val saveScreen = remember { SaveScreen() }

    var activeFilePath by remember { mutableStateOf<String?>(null) }
    var tabResult by remember { mutableStateOf<TabResult?>(null) }
    var statusText by remember { mutableStateOf("Initializing...") }
    var progress by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(activeFilePath) {
        val path = activeFilePath ?: return@LaunchedEffect

        statusText = "Loading WAV file..."
        progress = 0.2f
        delay(800)

        statusText = "Detecting BPM and time signature..."
        progress = 0.5f
        delay(800)

        statusText = "Identifying notes and generating tab..."
        progress = 0.85f
        delay(800)

        statusText = "Complete"
        progress = 1.0f
        delay(300)

        // Populate TabResult to transition to SaveScreen
        tabResult = TabResult(
            sourceFilePath = path,
            bpm = 120,
            key = "E Minor",
            tabContent = "e|----------------|\nB|----------------|\nG|----------------|\nD|----------------|\nA|----2-----------|\nE|--0---3-0-------|\n"
        )
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "autotabber",
        state = rememberWindowState(width = 500.dp, height = 320.dp)
    ) {
        MaterialTheme {
            val currentResult = tabResult
            when {
                currentResult != null -> {
                    saveScreen.Content(result = currentResult)
                }

                activeFilePath != null -> {
                    processScreen.Content(
                        statusText = statusText,
                        progress = progress
                    )
                }

                else -> {
                    loadScreen.Content(
                        onTabIt = { filePath ->
                            activeFilePath = filePath
                        }
                    )
                }
            }
        }
    }
}