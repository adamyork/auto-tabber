package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.gui.component.DropdownPickerUi
import com.github.adamyork.autotabber.gui.component.ErrorDialogUi
import com.github.adamyork.autotabber.gui.component.PanelUi
import com.github.adamyork.autotabber.gui.component.SecondaryButtonUi
import com.github.adamyork.autotabber.gui.component.TuningPickersUi
import com.github.adamyork.autotabber.gui.data.AnalysisHints
import com.github.adamyork.autotabber.gui.data.AudioFileDetails
import io.github.oshai.kotlinlogging.KotlinLogging
import me.tatarka.inject.annotations.Inject
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.sound.sampled.AudioSystem

private val logger = KotlinLogging.logger {}

private const val WAV_HEADER_BYTES = 12

class InputScreen @Inject constructor(
    private val tuningPickersUi: TuningPickersUi,
    private val dropdownPickerUi: DropdownPickerUi,
    private val panelUi: PanelUi,
    private val secondaryButtonUi: SecondaryButtonUi,
    private val errorDialogUi: ErrorDialogUi
) {
    @Composable
    fun Content(onTabIt: (String, Tuning, AnalysisHints) -> Unit) {
        var selectedFilePath by remember { mutableStateOf<String?>(null) }
        var tuning by remember { mutableStateOf(Tuning.STANDARD_6) }
        var bpmText by remember { mutableStateOf("") }
        var key by remember { mutableStateOf<String?>(null) }
        var fileError by remember { mutableStateOf<String?>(null) }

        val fileDetails = remember(selectedFilePath) { selectedFilePath?.let { readDetails(File(it)) } }
        val bpm = bpmText.toIntOrNull()?.takeIf { it in AnalysisHints.MIN_BPM..AnalysisHints.MAX_BPM }
        val bpmInvalid = bpmText.isNotEmpty() && bpm == null

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "Source", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "Pick the instrument and tuning, then choose an isolated recording to turn into a tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionTitle("Instrument and tuning")
            panelUi.Build {
                tuningPickersUi.Build(
                    tuning = tuning,
                    onTuningSelected = { selected ->
                        if (selected != tuning) {
                            logger.info { "Input changed: tuning is now ${selected.instrument}, ${selected.stringCount} strings, ${selected.displayName}" }
                            tuning = selected
                        }
                    }
                )
            }

            SectionTitle("Hints (optional)")
            panelUi.Build {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    TextField(
                        value = bpmText,
                        onValueChange = { input ->
                            val cleaned = input.filter { it.isDigit() }.take(3)
                            if (cleaned != bpmText) {
                                logger.info { "Input changed: BPM is now ${cleaned.ifEmpty { "empty (auto-detect)" }}" }
                                bpmText = cleaned
                            }
                        },
                        label = { Text("BPM") },
                        placeholder = { Text("auto-detect") },
                        isError = bpmInvalid,
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            errorContainerColor = Color.Transparent,
                            unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    dropdownPickerUi.Build(
                        label = "Key",
                        options = listOf<String?>(null) + AnalysisHints.KEYS,
                        selected = key,
                        optionLabel = { it ?: "Detect automatically" },
                        onSelected = { selected ->
                            if (selected != key) {
                                logger.info { "Input changed: key is now ${selected ?: "auto-detect"}" }
                                key = selected
                            }
                        },
                        modifier = Modifier.weight(2f)
                    )
                }
                if (bpmInvalid) {
                    Text(
                        text = "BPM must be between ${AnalysisHints.MIN_BPM} and ${AnalysisHints.MAX_BPM}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            SectionTitle("Recording")
            panelUi.Build {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    secondaryButtonUi.Build(
                        text = "Choose WAV File...",
                        onClick = {
                            val pickedPath = openWavFilePicker()
                            if (pickedPath != null) {
                                val problem = wavProblem(File(pickedPath))
                                if (problem == null) {
                                    logger.info { "Input changed: audio file is now $pickedPath" }
                                    selectedFilePath = pickedPath
                                } else {
                                    logger.warn { "Rejected $pickedPath: $problem" }
                                    fileError = problem
                                }
                            } else {
                                logger.info { "Audio file selection cancelled" }
                            }
                        }
                    )

                    Text(
                        text = selectedFilePath?.let { File(it).name } ?: "No file selected",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (selectedFilePath != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                fileDetails?.let { details ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Detail("Runtime", details.durationSeconds?.let { formatRuntime(it) } ?: "Unknown", Modifier.weight(1f))
                        Detail("Sample rate", formatSampleRate(details.sampleRate), Modifier.weight(1f))
                        Detail("Channels", if (details.channels == 1) "Mono" else if (details.channels == 2) "Stereo" else "${details.channels}", Modifier.weight(1f))
                        Detail("Bit depth", "${details.bitDepth}-bit", Modifier.weight(1f))
                        Detail("File size", formatSize(details.sizeBytes), Modifier.weight(1f))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = {
                        selectedFilePath?.let { path ->
                            logger.info { "Analyze requested for $path" }
                            onTabIt(path, tuning, AnalysisHints(bpm, key))
                        }
                    },
                    enabled = selectedFilePath != null && !bpmInvalid,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp)
                ) {
                    Text("Analyze")
                }
            }
        }

        fileError?.let { message ->
            errorDialogUi.Build(
                title = "Not a WAV file",
                message = message,
                onDismiss = { fileError = null }
            )
        }
    }

    @Composable
    private fun Detail(label: String, value: String, modifier: Modifier) {
        Column(modifier = modifier) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(text = value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }

    @Composable
    private fun SectionTitle(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    private fun readDetails(file: File): AudioFileDetails? = try {
        val format = AudioSystem.getAudioFileFormat(file)
        val audio = format.format
        val duration = format.frameLength.takeIf { it > 0 && audio.frameRate > 0 }?.let { it / audio.frameRate.toDouble() }
        AudioFileDetails(file.length(), duration, audio.sampleRate, audio.channels, audio.sampleSizeInBits)
    } catch (e: Exception) {
        logger.warn { "Could not read the details of ${file.name}: ${e.message}" }
        null
    }

    private fun formatRuntime(seconds: Double): String {
        val minutes = (seconds / 60).toInt()
        return "%d:%04.1f".format(minutes, seconds - minutes * 60)
    }

    private fun formatSampleRate(rate: Float): String =
        if (rate % 1000f == 0f) "${(rate / 1000).toInt()} kHz" else "%.1f kHz".format(rate / 1000)

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun openWavFilePicker(): String? {
        val dialog = FileDialog(null as Frame?, "Select Isolated Guitar WAV", FileDialog.LOAD).apply {
            File("audio").takeIf { it.isDirectory }?.let { directory = it.absolutePath }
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

    private fun wavProblem(file: File): String? {
        if (!file.name.endsWith(".wav", ignoreCase = true)) {
            return "\"${file.name}\" is not a WAV file. Please choose a file that ends in .wav."
        }
        val header = try {
            file.inputStream().use { it.readNBytes(WAV_HEADER_BYTES) }
        } catch (e: java.io.IOException) {
            return "\"${file.name}\" could not be read: ${e.message}"
        }
        val isWav = header.size == WAV_HEADER_BYTES &&
            String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(header, 8, 4, Charsets.US_ASCII) == "WAVE"
        return if (isWav) null else "\"${file.name}\" is named like a WAV file but its contents are not a valid WAV."
    }
}
