package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.Bar
import com.github.adamyork.autotabber.common.data.GuitarString
import com.github.adamyork.autotabber.common.data.Note
import com.github.adamyork.autotabber.common.data.NoteValue
import com.github.adamyork.autotabber.common.data.Section
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.service.data.FretPosition
import com.github.adamyork.autotabber.service.data.Meter
import com.github.adamyork.autotabber.service.data.NoteEvent
import com.github.adamyork.autotabber.service.data.TabNote
import me.tatarka.inject.annotations.Inject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

class DefaultSongService @Inject constructor() : SongService {
    private companion object {
        const val UNITS_PER_QUARTER = 24
        const val BINARY_STEP = 6
        const val TERNARY_STEP = 4
        const val TRIPLET_ERROR_RATIO = 0.5
        const val TRIPLET_MAX_RMS = 0.04
        const val TRIPLET_MIN_SHARE = 0.3
        const val MAX_FRET = 24
        const val MAX_FRET_SPAN = 4
        const val HAND_MOVE_COST = 0.02
        const val HIGH_FRET_COST = 0.1
        const val COMFORTABLE_FRET = 15
        const val OVERREACH_COST = 0.15
        const val THICK_STRING_REWARD = 0.6
        const val UNSEATED_NOTE_COST = 50.0
        const val MAX_CHORD_ASSIGNMENTS = 2000
    }

    override fun sections(beats: List<Double>, meters: List<Meter>, notes: List<NoteEvent>): List<Section> =
        meters.mapIndexed { index, meter ->
            val next = meters.getOrNull(index + 1)
            if (next == null) {
                sectionFor(beats, meter, notes)
            } else {
                val from = meter.firstDownbeatIndex
                val to = next.firstDownbeatIndex
                val startTime = beats[from]
                val endTime = beats[to]
                sectionFor(
                    beats.subList(from, minOf(to + 1, beats.size)),
                    meter.copy(firstDownbeatIndex = 0),
                    notes.filter { it.startSeconds >= startTime && it.startSeconds < endTime }
                )
            }
        }

    override fun tabNotes(song: Song, tuning: Tuning): List<List<List<TabNote>>> {
        val chords = ArrayList<Triple<Int, Int, List<Int>>>()
        song.sections.forEachIndexed { sectionIndex, section ->
            section.bars.forEachIndexed { barIndex, bar ->
                bar.notes.indices.groupBy { bar.notes[it].quarterOffset }.values.forEach {
                    chords += Triple(sectionIndex, barIndex, it)
                }
            }
        }
        val layers = chords.map { (sectionIndex, barIndex, indices) ->
            val notes = song.sections[sectionIndex].bars[barIndex].notes
            fingerings(indices.map { notes[it].midiPitch }, tuning)
        }
        val chosen = bestFingerings(layers)

        val positions = song.sections.map { section -> section.bars.map { bar -> arrayOfNulls<FretPosition>(bar.notes.size) } }
        chords.forEachIndexed { chord, (sectionIndex, barIndex, indices) ->
            indices.forEachIndexed { slot, noteIndex -> positions[sectionIndex][barIndex][noteIndex] = chosen[chord][slot] }
        }
        return song.sections.mapIndexed { sectionIndex, section ->
            section.bars.mapIndexed { barIndex, bar ->
                bar.notes.mapIndexed { noteIndex, note -> TabNote(note, positions[sectionIndex][barIndex][noteIndex]) }
            }
        }
    }

    override fun playableRange(tuning: Tuning): IntRange {
        val opens = tuning.strings.map { tuning.openPitch(it) }
        return opens.min()..(opens.max() + MAX_FRET)
    }

    override fun keepPlayable(candidates: List<Pair<Int, Double>>, tuning: Tuning): List<Int> {
        val kept = ArrayList<Int>()
        for ((pitch, _) in candidates.sortedByDescending { it.second }) {
            if (playable(kept + pitch, tuning)) kept += pitch
        }
        return kept.sorted()
    }

    private fun sectionFor(beats: List<Double>, meter: Meter, notes: List<NoteEvent>): Section {
        val beatsPerBar = meter.beatsPerBar
        val quartersPerBeat = meter.beatLengthQuarters
        val unitsPerBar = (beatsPerBar * quartersPerBeat * UNITS_PER_QUARTER).roundToInt()
        val quartersPerBar = unitsPerBar.toDouble() / UNITS_PER_QUARTER

        val gridBeats = beats.drop(meter.firstDownbeatIndex)
        if (gridBeats.size < 2) return Section(meter.timeSignature, emptyList())

        val barCount = gridBeats.size / beatsPerBar
        val notesByBar = List(barCount) { mutableListOf<Note>() }

        val positioned = notes.mapNotNull { event ->
            val position = beatPosition(gridBeats, event.startSeconds) ?: return@mapNotNull null
            event to position * quartersPerBeat
        }
        val units = snapToGrid(positioned.map { it.second })

        val placed = dropDoubleOnsets(
            positioned.indices
                .map { Triple(positioned[it].first, units[it], positioned[it].second) }
                .filter { it.second / unitsPerBar < barCount }
        )

        val dominantGap = dominantGapQuarters(placed.map { it.second }.distinct())

        for ((i, placement) in placed.withIndex()) {
            val (event, start) = placement
            val bar = start / unitsPerBar
            val offsetQuarters = (start % unitsPerBar).toDouble() / UNITS_PER_QUARTER
            val startQuarters = start.toDouble() / UNITS_PER_QUARTER

            val nextStart = (i + 1 until placed.size).firstOrNull { placed[it].second > start }?.let { placed[it].second }
            val gapQuarters = nextStart?.let { (it - start).toDouble() / UNITS_PER_QUARTER }

            val endQuarters = (beatPosition(gridBeats, event.endSeconds) ?: 0.0) * quartersPerBeat
            val soundingQuarters = (endQuarters - startQuarters).coerceAtLeast(0.0)
            val written = maxOf(dominantGap, NoteValue.roundUp(soundingQuarters).quarters)
            val lengthQuarters = if (gapQuarters != null) minOf(gapQuarters, written) else written

            val barRemainingUnits = unitsPerBar - start % unitsPerBar
            val spaceUnits = minOf(barRemainingUnits, nextStart?.minus(start) ?: Int.MAX_VALUE)
            val value = NoteValue.nearest(
                lengthQuarters,
                maxQuarters = minOf(quartersPerBar - offsetQuarters, gapQuarters ?: Double.MAX_VALUE),
                accept = { NoteValue.fillable(spaceUnits - it.units) }
            )
            notesByBar[bar] += Note(offsetQuarters, value, event.midiPitch)
        }

        val bars = (0 until barCount).map { bar ->
            Bar(
                startSeconds = gridBeats[bar * beatsPerBar],
                notes = notesByBar[bar].sortedBy { it.quarterOffset }
            )
        }
        return Section(meter.timeSignature, bars)
    }

    private fun dropDoubleOnsets(placed: List<Triple<NoteEvent, Int, Double>>): List<Triple<NoteEvent, Int, Double>> {
        val byStart = placed.groupBy { it.second }
        return placed.filter { entry ->
            val sameSlot = byStart.getValue(entry.second)
            val onsets = sameSlot.groupBy { it.first.startSeconds }
            if (onsets.size <= 1) true
            else entry.first.startSeconds == onsets.maxByOrNull { it.value.size }!!.key
        }
    }

    private fun dominantGapQuarters(starts: List<Int>): Double {
        val counts = starts.zipWithNext { a, b -> b - a }.filter { it >= BINARY_STEP }.groupingBy { it }.eachCount()
        val mode = counts.entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key }).firstOrNull()
        return (mode?.key ?: UNITS_PER_QUARTER).toDouble() / UNITS_PER_QUARTER
    }

    private fun snapToGrid(positions: List<Double>): List<Int> {
        val cells = positions.indices.groupBy { floor(positions[it]).toInt() }

        fun error(cell: Int, indices: List<Int>, step: Int) = indices.sumOf {
            val fraction = positions[it] - cell
            val snapped = (fraction * UNITS_PER_QUARTER / step).roundToInt() * step / UNITS_PER_QUARTER.toDouble()
            (fraction - snapped) * (fraction - snapped)
        }

        val looksTriplet = cells.filter { (_, indices) -> indices.size >= 2 }.mapValues { (cell, indices) ->
            val binaryError = error(cell, indices, BINARY_STEP)
            val ternaryError = error(cell, indices, TERNARY_STEP)
            binaryError > 0.0 &&
                ternaryError < binaryError * TRIPLET_ERROR_RATIO &&
                kotlin.math.sqrt(ternaryError / indices.size) <= TRIPLET_MAX_RMS
        }
        val tripletShare = if (looksTriplet.isEmpty()) 0.0 else looksTriplet.count { it.value }.toDouble() / looksTriplet.size
        val tripletsEnabled = tripletShare >= TRIPLET_MIN_SHARE

        val result = IntArray(positions.size)
        for ((cell, indices) in cells) {
            val step = if (tripletsEnabled && looksTriplet[cell] == true) TERNARY_STEP else BINARY_STEP
            for (it in indices) {
                val fraction = positions[it] - cell
                result[it] = cell * UNITS_PER_QUARTER + (fraction * UNITS_PER_QUARTER / step).roundToInt() * step
            }
        }
        return result.toList()
    }

    private fun beatPosition(gridBeats: List<Double>, time: Double): Double? {
        if (time < gridBeats.first()) return null
        var index = gridBeats.binarySearch(time)
        if (index < 0) index = -index - 2
        index = index.coerceIn(0, gridBeats.size - 2)
        val gap = gridBeats[index + 1] - gridBeats[index]
        return index + (time - gridBeats[index]) / gap
    }

    private fun fingerings(pitches: List<Int>, tuning: Tuning): List<List<FretPosition?>> {
        val options = pitches.map { pitch ->
            tuning.strings.reversed().mapNotNull { string ->
                val fret = pitch - tuning.openPitch(string)
                if (fret in 0..MAX_FRET) FretPosition(string, fret) else null
            }
        }
        val results = ArrayList<List<FretPosition?>>()
        val current = arrayOfNulls<FretPosition>(pitches.size)
        fun place(index: Int, used: Set<GuitarString>) {
            if (results.size >= MAX_CHORD_ASSIGNMENTS) return
            if (index == pitches.size) {
                results += current.toList()
                return
            }
            val free = options[index].filter { it.string !in used }
            if (free.isEmpty()) {
                current[index] = null
                place(index + 1, used)
                return
            }
            for (position in free) {
                current[index] = position
                place(index + 1, used + position.string)
            }
        }
        place(0, emptySet())
        return results
    }

    private fun chordCost(positions: List<FretPosition?>): Double {
        val seated = positions.filterNotNull()
        val unseated = (positions.size - seated.size) * UNSEATED_NOTE_COST
        if (seated.isEmpty()) return unseated
        val height = seated.map { it.fret }.average()
        val thickness = seated.map { it.string.number }.average()
        val overreach = seated.sumOf { maxOf(0, it.fret - COMFORTABLE_FRET) }
        return HIGH_FRET_COST * height - THICK_STRING_REWARD * thickness + OVERREACH_COST * overreach + unseated
    }

    private fun handPosition(positions: List<FretPosition?>): Double? =
        positions.filterNotNull().map { it.fret }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()

    private fun bestFingerings(layers: List<List<List<FretPosition?>>>): List<List<FretPosition?>> {
        if (layers.isEmpty()) return emptyList()
        val costs = layers.map { layer -> layer.map { chordCost(it) } }
        val hands = layers.map { layer -> layer.map { handPosition(it) } }
        var best = costs[0].toDoubleArray()
        val back = ArrayList<IntArray>()
        for (step in 1 until layers.size) {
            val next = DoubleArray(layers[step].size)
            val from = IntArray(layers[step].size)
            for (j in layers[step].indices) {
                var bestValue = Double.POSITIVE_INFINITY
                var bestPrevious = 0
                for (i in layers[step - 1].indices) {
                    val before = hands[step - 1][i]
                    val after = hands[step][j]
                    val movement = if (before != null && after != null) abs(before - after) * HAND_MOVE_COST else 0.0
                    val value = best[i] + movement
                    if (value < bestValue) {
                        bestValue = value
                        bestPrevious = i
                    }
                }
                next[j] = bestValue + costs[step][j]
                from[j] = bestPrevious
            }
            best = next
            back += from
        }
        var choice = best.indices.minByOrNull { best[it] } ?: 0
        val path = ArrayList<Int>()
        path += choice
        for (links in back.asReversed()) {
            choice = links[choice]
            path += choice
        }
        path.reverse()
        return path.mapIndexed { step, pick -> layers[step][pick] }
    }

    private fun playable(pitches: List<Int>, tuning: Tuning): Boolean {
        val sorted = pitches.sorted()
        val opens = tuning.strings.map { tuning.openPitch(it) }
        if (sorted.size > opens.size) return false

        fun place(index: Int, used: Set<Int>, lowFret: Int, highFret: Int): Boolean {
            if (index == sorted.size) return true
            for (s in opens.indices) {
                if (s in used) continue
                val fret = sorted[index] - opens[s]
                if (fret !in 0..MAX_FRET) continue
                val low = if (fret > 0) minOf(lowFret, fret) else lowFret
                val high = if (fret > 0) maxOf(highFret, fret) else highFret
                if (high - low > MAX_FRET_SPAN && high != Int.MIN_VALUE && low != Int.MAX_VALUE) continue
                if (place(index + 1, used + s, low, high)) return true
            }
            return false
        }
        return place(0, emptySet(), Int.MAX_VALUE, Int.MIN_VALUE)
    }
}
