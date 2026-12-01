package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.adamyork.autotabber.common.data.OutputFormat
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.gui.component.InfoDialogUi
import com.github.adamyork.autotabber.gui.component.PanelUi
import com.github.adamyork.autotabber.gui.component.SecondaryButtonUi
import com.github.adamyork.autotabber.gui.component.TreeNodeUi
import com.github.adamyork.autotabber.service.OutputService
import com.github.adamyork.autotabber.service.SongService
import io.github.oshai.kotlinlogging.KotlinLogging
import me.tatarka.inject.annotations.Inject
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

private val logger = KotlinLogging.logger {}

class SummaryScreen @Inject constructor(
    private val outputServices: Set<OutputService>,
    private val songService: SongService,
    private val treeNodeUi: TreeNodeUi,
    private val panelUi: PanelUi,
    private val infoDialogUi: InfoDialogUi,
    private val secondaryButtonUi: SecondaryButtonUi
) {
    @Composable
    fun Content(song: Song, tuning: Tuning, onTabAnother: () -> Unit) {
        val fileName = remember(song.sourceFilePath) { File(song.sourceFilePath).name }
        var savedStatus by remember { mutableStateOf<String?>(null) }
        var savedDialog by remember { mutableStateOf<String?>(null) }
        var outputFormat by remember { mutableStateOf(OutputFormat.MUSICXML) }
        val mapped = remember(song, tuning) { songService.tabNotes(song, tuning) }
        val barCount = song.sections.sumOf { it.bars.size }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            panelUi.Build {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = savedStatus ?: "Review the detected structure, then save it as ${outputFormat.label}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    secondaryButtonUi.Build(
                        text = "Tab another",
                        onClick = {
                            logger.info { "Tab another requested, returning to the input screen" }
                            onTabAnother()
                        }
                    )

                    Button(
                        onClick = {
                            val defaultOutputName = File(song.sourceFilePath).nameWithoutExtension + "." + outputFormat.extension
                            val destination = openSaveAsDialog(defaultOutputName, outputFormat)
                            if (destination != null) {
                                savedStatus = try {
                                    outputServices.first { it.format == outputFormat }.write(song, tuning, destination)
                                    "Saved to ${destination.absolutePath}".also { savedDialog = it }
                                } catch (e: Exception) {
                                    logger.error(e) { "Could not save ${destination.absolutePath}" }
                                    "Could not save: ${e.message}"
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text("Save")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Stat("BPM", song.bpm.toString(), Modifier.weight(1f))
                    Stat("Key", song.key, Modifier.weight(1f))
                    Stat("Tuning", tuning.displayName, Modifier.weight(2.4f))
                    Stat("Bars", barCount.toString(), Modifier.weight(0.8f))
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Output format",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    OutputFormat.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .selectable(
                                    selected = outputFormat == option,
                                    role = Role.RadioButton,
                                    onClick = {
                                        if (outputFormat != option) {
                                            logger.info { "Output format changed to ${option.label}" }
                                            outputFormat = option
                                            savedStatus = null
                                        }
                                    }
                                )
                                .padding(end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = outputFormat == option, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(text = option.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "Structure",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 16.dp, bottom = 10.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    song.sections.forEachIndexed { sectionIndex, section ->
                        treeNodeUi.Build(
                            label = "Section ${sectionIndex + 1}",
                            detail = "${section.timeSignature}  \u00B7  ${section.bars.size} bars",
                            depth = 0,
                            expandedInitially = sectionIndex == 0
                        ) {
                            section.bars.forEachIndexed { barIndex, bar ->
                                treeNodeUi.Build(
                                    label = "Bar ${barIndex + 1}",
                                    detail = "%.2fs  \u00B7  ${bar.notes.size} notes".format(bar.startSeconds),
                                    depth = 1,
                                    expandedInitially = false
                                ) {
                                    mapped[sectionIndex][barIndex].forEach { (note, position) ->
                                        val where = position?.let { "string ${it.string.number}, fret ${it.fret}" }
                                            ?: "not playable in this tuning"
                                        TreeLeaf(
                                            "at %.2f  %s (MIDI %d)  %s note  ->  %s".format(
                                                note.quarterOffset, Tuning.noteName(note.midiPitch), note.midiPitch,
                                                note.value.displayName, where
                                            ),
                                            depth = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        savedDialog?.let { message ->
            infoDialogUi.Build(
                title = "Save successful",
                message = message,
                onDismiss = { savedDialog = null }
            )
        }
    }

    @Composable
    private fun Stat(label: String, value: String, modifier: Modifier) {
        Column(modifier = modifier) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    @Composable
    private fun TreeLeaf(label: String, depth: Int) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 20 + 38).dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
        )
    }

    private fun openSaveAsDialog(defaultFilename: String, format: OutputFormat): File? {
        val dialog = FileDialog(null as Frame?, "Save ${format.label}", FileDialog.SAVE).apply {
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
