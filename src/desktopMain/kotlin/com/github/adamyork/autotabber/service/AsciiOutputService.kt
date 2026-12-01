package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.OutputFormat
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import io.github.oshai.kotlinlogging.KotlinLogging
import me.tatarka.inject.annotations.Inject
import java.io.File
import kotlin.math.roundToInt

private val logger = KotlinLogging.logger {}

class AsciiOutputService @Inject constructor(private val songService: SongService) : OutputService {
    private companion object {
        const val SLOTS_PER_QUARTER = 4
        const val SLOT_WIDTH = 3
        const val MAX_LINE_WIDTH = 100
        const val EMPTY_SLOT = "---"
    }

    override val format = OutputFormat.ASCII

    override fun write(song: Song, tuning: Tuning, destination: File) {
        logger.info { "Writing ASCII tab to ${destination.absolutePath}" }
        destination.writeText(render(song, tuning))
        logger.info { "Wrote ${song.sections.sumOf { it.bars.size }} bars" }
    }

    private fun render(song: Song, tuning: Tuning): String {
        val mapped = songService.tabNotes(song, tuning)
        val labels = tuning.strings.map { stringLabel(tuning, it.number) }
        val labelWidth = labels.maxOf { it.length }
        val out = StringBuilder()
        var skipped = 0

        out.appendLine(File(song.sourceFilePath).nameWithoutExtension)
        out.appendLine("Tempo: ${song.bpm} BPM   Key: ${song.key}   Tuning: ${tuning.displayName}")

        var barNumber = 1
        for ((sectionIndex, section) in song.sections.withIndex()) {
            out.appendLine()
            out.appendLine("Section ${sectionIndex + 1}: ${section.timeSignature}")
            out.appendLine()

            val slotsPerBar = (section.timeSignature.beats * 4.0 / section.timeSignature.beatUnit * SLOTS_PER_QUARTER).roundToInt()
            val bodies = section.bars.mapIndexed { barIndex, bar ->
                val rows = List(tuning.stringCount) { CharArray(slotsPerBar * SLOT_WIDTH) { '-' } }
                for (tabNote in mapped[sectionIndex][barIndex]) {
                    val position = tabNote.position
                    if (position == null) {
                        skipped++
                        continue
                    }
                    val slot = (tabNote.note.quarterOffset * SLOTS_PER_QUARTER).roundToInt().coerceIn(0, slotsPerBar - 1)
                    val row = rows[position.string.number - 1]
                    val start = slot * SLOT_WIDTH
                    if (row[start + 1] != '-' || row[start + 2] != '-') continue
                    val text = position.fret.toString()
                    for ((i, c) in text.withIndex()) row[start + 1 + i] = c
                }
                rows.map { String(it) }
            }

            var index = 0
            while (index < bodies.size) {
                val lineBars = ArrayList<List<String>>()
                var width = labelWidth + 1
                while (index < bodies.size && (lineBars.isEmpty() || width + slotsPerBar * SLOT_WIDTH + 1 <= MAX_LINE_WIDTH)) {
                    lineBars += bodies[index]
                    width += slotsPerBar * SLOT_WIDTH + 1
                    index++
                }

                val numbers = StringBuilder(" ".repeat(labelWidth + 1))
                for (i in lineBars.indices) {
                    numbers.append((barNumber + i).toString().padEnd(slotsPerBar * SLOT_WIDTH + 1))
                }
                out.appendLine(numbers.toString().trimEnd())
                for (stringIndex in 0 until tuning.stringCount) {
                    out.append(labels[stringIndex].padEnd(labelWidth)).append('|')
                    for (bar in lineBars) out.append(bar[stringIndex]).append('|')
                    out.appendLine()
                }
                out.appendLine()
                barNumber += lineBars.size
            }
        }

        if (skipped > 0) out.appendLine("$skipped notes could not be played in this tuning and were left out.")
        return out.toString()
    }

    private fun stringLabel(tuning: Tuning, number: Int): String {
        val string = tuning.strings[number - 1]
        return Tuning.NOTE_NAMES[Math.floorMod(tuning.openPitch(string), 12)]
    }
}
