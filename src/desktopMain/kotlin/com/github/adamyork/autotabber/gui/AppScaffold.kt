package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.gui.component.SidebarUi
import com.github.adamyork.autotabber.gui.component.StatusBarUi
import com.github.adamyork.autotabber.gui.data.AnalysisHints
import com.github.adamyork.autotabber.gui.data.AppStep
import com.github.adamyork.autotabber.gui.data.ThemeMode
import com.github.adamyork.autotabber.service.AudioService
import com.github.adamyork.autotabber.service.SongService
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.delay
import me.tatarka.inject.annotations.Inject

private val logger = KotlinLogging.logger {}

class AppScaffold @Inject constructor(
    private val inputScreen: InputScreen,
    private val processScreen: ProcessScreen,
    private val summaryScreen: SummaryScreen,
    private val sidebarUi: SidebarUi,
    private val statusBarUi: StatusBarUi,
    private val audioService: AudioService,
    private val songService: SongService,
    private val colorScheme: AutoTabberColorScheme
) {
    @Composable
    fun Build(scope: ApplicationScope) {
        var activeFilePath by remember { mutableStateOf<String?>(null) }
        var tuning by remember { mutableStateOf(Tuning.STANDARD_6) }
        var hints by remember { mutableStateOf(AnalysisHints()) }
        var song by remember { mutableStateOf<Song?>(null) }
        var statusText by remember { mutableStateOf("Initializing...") }
        var progress by remember { mutableStateOf<Float?>(null) }
        var darkThemeOverride by remember { mutableStateOf<Boolean?>(null) }
        val darkTheme = darkThemeOverride ?: isSystemInDarkTheme()

        LaunchedEffect(activeFilePath) {
            val path = activeFilePath ?: return@LaunchedEffect
            val startedAt = System.nanoTime()
            logger.info { "Processing started: $path, ${tuning.instrument} ${tuning.stringCount} strings ${tuning.displayName}, BPM ${hints.bpm ?: "auto"}, key ${hints.key ?: "auto"}" }

            fun step(text: String) {
                statusText = text
                logger.info { "Processing step: $text" }
            }

            step("Loading WAV file...")
            progress = 0f
            audioService.load(path) { progress = it }

            progress = null
            val bpm = hints.bpm?.also { logger.info { "Processing step: using the BPM you gave ($it), skipping tempo detection" } } ?: run {
                step("Detecting BPM...")
                audioService.calculateBpm()
            }

            val key = hints.key?.also { logger.info { "Processing step: using the key you gave ($it), skipping key detection" } } ?: run {
                step("Detecting key...")
                audioService.calculateKey()
            }

            step("Tracking beats...")
            val beats = audioService.calculateBeats(hints.bpm)

            step("Detecting notes...")
            val notes = audioService.calculateNotes(tuning, beats)

            step("Detecting time signature...")
            val meters = audioService.calculateMeters(beats, notes)

            statusText = "Complete"
            progress = 1.0f
            delay(300)

            logger.info { "Processing step: building the song from ${beats.size} beats and ${notes.size} notes" }
            val result = Song(
                sourceFilePath = path,
                bpm = bpm,
                key = key,
                sections = songService.sections(beats, meters, notes)
            )
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            logger.info {
                "Processing complete in $elapsedMs ms: ${result.sections.sumOf { it.bars.size }} bars, " +
                    "${result.sections.sumOf { section -> section.bars.sumOf { it.notes.size } }} notes"
            }
            song = result
        }

        Window(
            onCloseRequest = scope::exitApplication,
            title = "Auto-Tabber",
            state = rememberWindowState(width = 1040.dp, height = 720.dp)
        ) {
            window.minimumSize = java.awt.Dimension(900, 620)
            CompositionLocalProvider(
                LocalThemeMode provides when (darkThemeOverride) {
                    null -> ThemeMode.SYSTEM
                    true -> ThemeMode.DARK
                    false -> ThemeMode.LIGHT
                }
            ) {
                MaterialTheme(
                    colorScheme = colorScheme.getScheme(),
                    typography = colorScheme.getTypography(),
                    shapes = colorScheme.getShapes()
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        val currentSong = song
                        val step = when {
                            currentSong != null -> AppStep.TABS
                            activeFilePath != null -> AppStep.ANALYZE
                            else -> AppStep.SOURCE
                        }
                        Row(modifier = Modifier.fillMaxSize()) {
                            sidebarUi.Build(
                                step = step,
                                darkTheme = darkTheme,
                                onDarkThemeChange = { darkThemeOverride = it }
                            )
                            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when {
                                        currentSong != null -> {
                                            summaryScreen.Content(
                                                song = currentSong,
                                                tuning = tuning,
                                                onTabAnother = {
                                                    logger.info { "Resetting for another recording" }
                                                    audioService.clear()
                                                    song = null
                                                    activeFilePath = null
                                                    tuning = Tuning.STANDARD_6
                                                    hints = AnalysisHints()
                                                    statusText = "Initializing..."
                                                    progress = null
                                                }
                                            )
                                        }

                                        activeFilePath != null -> {
                                            processScreen.Content(
                                                statusText = statusText,
                                                progress = progress
                                            )
                                        }

                                        else -> {
                                            inputScreen.Content(
                                                onTabIt = { filePath, chosenTuning, chosenHints ->
                                                    tuning = chosenTuning
                                                    hints = chosenHints
                                                    activeFilePath = filePath
                                                }
                                            )
                                        }
                                    }
                                }
                                statusBarUi.Build(
                                    statusText = when (step) {
                                        AppStep.SOURCE -> "Ready"
                                        AppStep.ANALYZE -> statusText
                                        AppStep.TABS -> "Complete"
                                    },
                                    detail = when (step) {
                                        AppStep.TABS -> currentSong?.let { "${it.sections.sumOf { s -> s.bars.size }} bars" } ?: ""
                                        else -> ""
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
