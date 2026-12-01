package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.Bar
import com.github.adamyork.autotabber.common.data.NoteValue
import com.github.adamyork.autotabber.common.data.OutputFormat
import com.github.adamyork.autotabber.common.data.Section
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.TimeSignature
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.service.data.MeasureEvent
import com.github.adamyork.autotabber.service.data.SpelledPitch
import com.github.adamyork.autotabber.service.data.TabNote
import io.github.oshai.kotlinlogging.KotlinLogging
import me.tatarka.inject.annotations.Inject
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.math.roundToInt

private val logger = KotlinLogging.logger {}

class MusicXmlOutputService @Inject constructor(private val songService: SongService) : OutputService {
    private companion object {
        const val PART_ID = "P1"
        const val DIVISIONS_PER_QUARTER = 24
        const val NOTATION_STAFF = 1
        const val TAB_STAFF = 2
        const val NOTATION_VOICE = 1
        const val TAB_VOICE = 5
        const val WRITTEN_OCTAVE_SHIFT = 12
        const val STEM_DOWN_FROM_PITCH = 71
        val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val FLAT_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    }

    override val format = OutputFormat.MUSICXML

    override fun write(song: Song, tuning: Tuning, destination: File) {
        logger.info { "Writing MusicXML to ${destination.absolutePath}" }
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        buildScore(document, song, tuning)

        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.DOCTYPE_PUBLIC, "-//Recordare//DTD MusicXML 4.0 Partwise//EN")
            setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, "http://www.musicxml.org/dtds/partwise.dtd")
        }
        destination.outputStream().use { transformer.transform(DOMSource(document), StreamResult(it)) }
        logger.info { "Wrote ${song.sections.sumOf { it.bars.size }} bars" }
    }

    private fun buildScore(document: Document, song: Song, tuning: Tuning) {
        val score = document.element("score-partwise").also { it.setAttribute("version", "4.0") }
        document.appendChild(score)

        score.element("work").element("work-title", File(song.sourceFilePath).nameWithoutExtension)
        score.element("identification").element("encoding").element("software", "Auto-Tabber")

        val partList = score.element("part-list")
        val scorePart = partList.element("score-part").also { it.setAttribute("id", PART_ID) }
        scorePart.element("part-name", tuning.instrument.displayName)

        val part = score.element("part").also { it.setAttribute("id", PART_ID) }
        val mapped = songService.tabNotes(song, tuning)
        val preferFlats = keySignature(song.key).first < 0

        var measureNumber = 1
        var previousTimeSignature: TimeSignature? = null
        val sections = song.sections.ifEmpty { listOf(Section(TimeSignature(4, 4), emptyList())) }
        for ((sectionIndex, section) in sections.withIndex()) {
            val bars = section.bars.ifEmpty { listOf(Bar(0.0, emptyList())) }
            for ((barIndex, bar) in bars.withIndex()) {
                val measure = part.element("measure").also { it.setAttribute("number", measureNumber.toString()) }
                if (measureNumber == 1) {
                    measure.attributes(song, tuning, section.timeSignature, includeSetup = true, preferFlats = preferFlats)
                    measure.tuningName(tuning)
                    measure.tempo(song.bpm, section.timeSignature)
                    measure.dynamic()
                } else if (barIndex == 0 && section.timeSignature != previousTimeSignature) {
                    measure.attributes(song, tuning, section.timeSignature, includeSetup = false, preferFlats = preferFlats)
                }
                previousTimeSignature = section.timeSignature

                val tabNotes = mapped.getOrNull(sectionIndex)?.getOrNull(barIndex).orEmpty()
                val measureDivisions = measureDivisions(section.timeSignature)
                val events = measureEvents(tabNotes, measureDivisions)
                val beams = computeBeams(events, beatDivisions(section.timeSignature))

                measure.writeStaff(events, beams, measureDivisions, NOTATION_STAFF, preferFlats)
                measure.element("backup").element("duration", measureDivisions.toString())
                if (measureNumber == 1) measure.dynamic()
                measure.writeStaff(events, beams, measureDivisions, TAB_STAFF, preferFlats)
                measureNumber++
            }
        }
    }

    private fun Element.attributes(
        song: Song,
        tuning: Tuning,
        timeSignature: TimeSignature,
        includeSetup: Boolean,
        preferFlats: Boolean
    ) {
        val attributes = element("attributes")
        if (includeSetup) {
            attributes.element("divisions", DIVISIONS_PER_QUARTER.toString())
            val (fifths, mode) = keySignature(song.key)
            attributes.element("key").apply {
                element("fifths", fifths.toString())
                element("mode", mode)
            }
        }
        attributes.element("time").apply {
            element("beats", timeSignature.beats.toString())
            element("beat-type", timeSignature.beatUnit.toString())
        }
        if (includeSetup) {
            attributes.element("staves", "2")
            attributes.element("clef").apply {
                setAttribute("number", NOTATION_STAFF.toString())
                element("sign", "G")
                element("line", "2")
            }
            attributes.element("clef").apply {
                setAttribute("number", TAB_STAFF.toString())
                element("sign", "TAB")
                element("line", "5")
            }
            attributes.element("staff-details").setAttribute("number", NOTATION_STAFF.toString())
            attributes.element("staff-details").apply {
                setAttribute("number", TAB_STAFF.toString())
                element("staff-lines", tuning.stringCount.toString())
                for ((index, string) in tuning.strings.reversed().withIndex()) {
                    val pitch = spell(tuning.openPitch(string), preferFlats)
                    element("staff-tuning").apply {
                        setAttribute("line", (index + 1).toString())
                        element("tuning-step", pitch.step)
                        if (pitch.alter != 0) element("tuning-alter", pitch.alter.toString())
                        element("tuning-octave", pitch.octave.toString())
                    }
                }
            }
            attributes.element("transpose").apply {
                setAttribute("number", NOTATION_STAFF.toString())
                element("diatonic", "0")
                element("chromatic", "0")
                element("octave-change", "-1")
            }
        }
    }

    private fun Element.tempo(bpm: Int, timeSignature: TimeSignature) {
        val compound = timeSignature.beatUnit == 8 && timeSignature.beats % 3 == 0
        val direction = element("direction").also { it.setAttribute("placement", "above") }
        direction.element("direction-type").element("metronome").apply {
            element("beat-unit", "quarter")
            if (compound) element("beat-unit-dot")
            element("per-minute", bpm.toString())
        }
        val quarterNotesPerMinute = if (compound) bpm * 1.5 else bpm.toDouble()
        direction.element("sound").setAttribute("tempo", quarterNotesPerMinute.toString())
    }

    private fun Element.tuningName(tuning: Tuning) {
        val name = tuning.displayName.substringBefore(" (")
        if (name.startsWith("Standard")) return
        val direction = element("direction").also { it.setAttribute("placement", "above") }
        direction.element("direction-type").element("words", name)
    }

    private fun Element.dynamic() {
        element("direction").element("direction-type").element("dynamics").element("mf")
    }

    private fun Element.writeStaff(
        events: List<MeasureEvent>,
        beams: List<Map<Int, String>>,
        measureDivisions: Int,
        staff: Int,
        preferFlats: Boolean
    ) {
        val voice = if (staff == NOTATION_STAFF) NOTATION_VOICE else TAB_VOICE
        if (events.isEmpty()) {
            element("note").apply {
                element("rest").setAttribute("measure", "yes")
                element("duration", measureDivisions.toString())
                element("voice", voice.toString())
                element("staff", staff.toString())
            }
            return
        }
        for ((index, event) in events.withIndex()) {
            if (event.notes.isEmpty()) writeRest(event, staff, voice) else writeChord(event, beams[index], staff, voice, preferFlats)
        }
    }

    private fun Element.writeRest(event: MeasureEvent, staff: Int, voice: Int) {
        element("note").apply {
            element("rest")
            element("duration", event.duration.toString())
            element("voice", voice.toString())
            element("type", event.value.musicXmlType)
            repeat(event.value.dots) { element("dot") }
            if (event.value.triplet) timeModification()
            element("staff", staff.toString())
        }
    }

    private fun Element.writeChord(event: MeasureEvent, beams: Map<Int, String>, staff: Int, voice: Int, preferFlats: Boolean) {
        val onNotation = staff == NOTATION_STAFF
        val shift = if (onNotation) WRITTEN_OCTAVE_SHIFT else 0
        val sorted = event.notes.sortedBy { it.note.midiPitch }
        val stem = if (onNotation && sorted.map { it.note.midiPitch + shift }.average() >= STEM_DOWN_FROM_PITCH) "down" else "up"
        for ((index, tabNote) in sorted.withIndex()) {
            val pitch = spell(tabNote.note.midiPitch + shift, preferFlats)
            element("note").apply {
                if (index > 0) element("chord")
                element("pitch").apply {
                    element("step", pitch.step)
                    if (pitch.alter != 0) element("alter", pitch.alter.toString())
                    element("octave", pitch.octave.toString())
                }
                element("duration", event.duration.toString())
                element("voice", voice.toString())
                element("type", event.value.musicXmlType)
                repeat(event.value.dots) { element("dot") }
                if (event.value.triplet) timeModification()
                element("stem", stem)
                if (onNotation) element("notehead", "normal")
                element("staff", staff.toString())
                beams.toSortedMap().forEach { (level, kind) -> element("beam", kind).setAttribute("number", level.toString()) }
                if (!onNotation) {
                    val position = tabNote.position!!
                    element("notations").element("technical").apply {
                        element("string", position.string.number.toString())
                        element("fret", position.fret.toString())
                    }
                }
            }
        }
    }

    private fun Element.timeModification() {
        element("time-modification").apply {
            element("actual-notes", "3")
            element("normal-notes", "2")
        }
    }

    private fun measureDivisions(timeSignature: TimeSignature): Int =
        timeSignature.beats * DIVISIONS_PER_QUARTER * 4 / timeSignature.beatUnit

    private fun beatDivisions(timeSignature: TimeSignature): Int {
        val compound = timeSignature.beatUnit == 8 && timeSignature.beats % 3 == 0
        return if (compound) DIVISIONS_PER_QUARTER * 3 / 2 else DIVISIONS_PER_QUARTER * 4 / timeSignature.beatUnit
    }

    private fun measureEvents(tabNotes: List<TabNote>, measureDivisions: Int): List<MeasureEvent> {
        val playable = tabNotes.filter { it.position != null }
        if (playable.isEmpty()) return emptyList()

        val events = ArrayList<MeasureEvent>()
        var cursor = 0
        val chords = playable.sortedBy { it.note.quarterOffset }.groupBy { (it.note.quarterOffset * DIVISIONS_PER_QUARTER).roundToInt() }
        for ((start, chord) in chords) {
            val value = chord.first().note.value
            val duration = (value.quarters * DIVISIONS_PER_QUARTER).roundToInt()
            events += restEvents(cursor, start - cursor)
            events += MeasureEvent(start, duration, value, chord)
            cursor = start + duration
        }
        events += restEvents(cursor, measureDivisions - cursor)
        return events
    }

    private fun restEvents(from: Int, divisions: Int): List<MeasureEvent> {
        if (divisions <= 0) return emptyList()
        val values = NoteValue.entries.sortedByDescending { it.quarters }
        val lengths = values.map { (it.quarters * DIVISIONS_PER_QUARTER).roundToInt() }
        val fewest = IntArray(divisions + 1) { Int.MAX_VALUE }.also { it[0] = 0 }
        val choice = IntArray(divisions + 1) { -1 }
        for (total in 1..divisions) {
            for (v in values.indices) {
                val rest = total - lengths[v]
                if (rest >= 0 && fewest[rest] != Int.MAX_VALUE && fewest[rest] + 1 < fewest[total]) {
                    fewest[total] = fewest[rest] + 1
                    choice[total] = v
                }
            }
        }
        var remaining = divisions
        while (remaining > 0 && choice[remaining] == -1) remaining--
        val rests = ArrayList<MeasureEvent>()
        var at = from
        while (remaining > 0) {
            val v = choice[remaining]
            rests += MeasureEvent(at, lengths[v], values[v], emptyList())
            at += lengths[v]
            remaining -= lengths[v]
        }
        return rests
    }

    private fun beamCount(event: MeasureEvent): Int = when (event.value.musicXmlType) {
        "eighth" -> 1
        "16th" -> 2
        "32nd" -> 3
        else -> 0
    }

    private fun computeBeams(events: List<MeasureEvent>, beatDivisions: Int): List<Map<Int, String>> {
        val result = List(events.size) { mutableMapOf<Int, String>() }
        fun beamable(index: Int) = events[index].notes.isNotEmpty() && beamCount(events[index]) > 0
        var i = 0
        while (i < events.size) {
            if (!beamable(i)) {
                i++
                continue
            }
            val beat = events[i].start / beatDivisions
            var j = i
            while (j + 1 < events.size && beamable(j + 1) && events[j + 1].start / beatDivisions == beat) j++
            if (j > i) {
                for (level in 1..3) {
                    var k = i
                    while (k <= j) {
                        if (beamCount(events[k]) < level) {
                            k++
                            continue
                        }
                        var m = k
                        while (m + 1 <= j && beamCount(events[m + 1]) >= level) m++
                        if (m > k) {
                            for (x in k..m) result[x][level] = if (x == k) "begin" else if (x == m) "end" else "continue"
                        } else if (level > 1) {
                            result[k][level] = if (k == i) "forward hook" else "backward hook"
                        }
                        k = m + 1
                    }
                }
            }
            i = j + 1
        }
        return result
    }

    private fun spell(midiPitch: Int, preferFlats: Boolean): SpelledPitch {
        val pitchClass = Math.floorMod(midiPitch, 12)
        val name = (if (preferFlats) FLAT_NAMES else SHARP_NAMES)[pitchClass]
        val alter = when {
            name.endsWith("#") -> 1
            name.endsWith("b") -> -1
            else -> 0
        }
        return SpelledPitch(name.substring(0, 1), alter, midiPitch / 12 - 1)
    }

    private fun keySignature(key: String): Pair<Int, String> {
        val parts = key.split(" ")
        val tonic = Tuning.NOTE_NAMES.indexOf(parts.getOrNull(0))
        if (tonic < 0) return 0 to "major"
        val isMinor = parts.getOrNull(1).equals("Minor", ignoreCase = true)
        val relativeMajor = if (isMinor) (tonic + 3) % 12 else tonic
        var fifths = relativeMajor * 7 % 12
        if (fifths > 6) fifths -= 12
        return fifths to (if (isMinor) "minor" else "major")
    }

    private fun Document.element(name: String): Element = createElement(name)

    private fun org.w3c.dom.Node.element(name: String, text: String? = null): Element {
        val owner = ownerDocument ?: this as Document
        return owner.createElement(name).also {
            if (text != null) it.textContent = text
            appendChild(it)
        }
    }
}
