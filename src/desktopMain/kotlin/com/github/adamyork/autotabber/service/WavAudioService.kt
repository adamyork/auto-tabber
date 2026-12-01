package com.github.adamyork.autotabber.service

import be.tarsos.dsp.AudioDispatcher
import be.tarsos.dsp.AudioEvent
import be.tarsos.dsp.AudioProcessor
import be.tarsos.dsp.io.jvm.JVMAudioInputStream
import be.tarsos.dsp.util.fft.FFT
import be.tarsos.dsp.util.fft.HannWindow
import com.github.adamyork.autotabber.common.data.TimeSignature
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.service.data.Meter
import com.github.adamyork.autotabber.service.data.MeterSegment
import com.github.adamyork.autotabber.service.data.NoteEvent
import com.github.adamyork.autotabber.service.data.Peak
import com.github.adamyork.autotabber.service.data.PitchCandidate
import com.github.adamyork.autotabber.service.data.PitchContext
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

private val logger = KotlinLogging.logger {}

class WavAudioService @Inject constructor(private val songService: SongService) : AudioService {
    private companion object {
        const val CHUNK_SIZE = 64 * 1024
        const val FFT_SIZE = 2048
        const val HOP_SIZE = 256
        const val LOG_COMPRESSION = 100f
        const val MIN_BPM = 60
        const val MAX_BPM = 200
        const val PREFERRED_BPM = 110.0
        const val PRIOR_WIDTH_OCTAVES = 1.0
        const val TIGHTNESS = 100.0
        const val ACCENT_WINDOW = 3
        const val SUBDIVISION_WINDOW = 2
        const val TERNARY_RATIO = 1.25
        const val ONSET_THRESHOLD_STDS = 0.7
        const val ONSET_PEAK_RADIUS = 2
        const val GRID_ONSET_THRESHOLD_STDS = 0.25
        const val GRID_TOLERANCE_SECONDS = 0.045
        const val FILL_LEVEL_START = 0.02
        const val FILL_LEVEL_END = 0.10
        const val FILL_LEVEL_RATIO = 0.45
        const val FILL_WINDOW = 8
        const val FILL_MIN_DENSITY = 0.6
        const val FILL_MAX_OFF_GRID = 0.3
        const val MIN_NOTE_GAP_SECONDS = 0.04
        const val MAX_NOTE_SECONDS = 2.0
        const val ATTACK_SKIP_SECONDS = 0.03
        const val SOUND_WINDOW_SECONDS = 0.01
        const val SOUND_HOP_SECONDS = 0.005
        const val SOUND_PEAK_SECONDS = 0.1
        const val SOUND_END_RATIO = 0.1
        const val CONSENSUS_MIN_GROUP_SIZE = 4
        const val CONSENSUS_KEEP_RATIO = 0.4
        const val PITCH_FFT_SIZE = 32768
        const val PITCH_MAX_WINDOW = 8192
        const val PITCH_MIN_WINDOW = 2048
        const val PITCH_COMPRESSION = 20.0
        const val PITCH_HARMONICS = 6
        const val PITCH_EXPLAINED_HARMONICS = 6
        const val PITCH_MAX_NOTES = 4
        const val PITCH_MAX_CANDIDATES = 7
        const val PITCH_RELATIVE_THRESHOLD = 0.4
        const val PITCH_ABSOLUTE_THRESHOLD = 0.8
        const val PITCH_MIN_SEPARATION_SEMITONES = 2
        const val TUNING_MIN_HZ = 60.0
        const val TUNING_MAX_HZ = 700.0
        const val PEAK_FLOOR = 0.2
        const val HARMONIC_DECAY = 0.5
        const val MATCH_CENTS = 60.0
        const val SIGMA_CENTS = 50.0
        const val FIFTH_SEMITONES = 7
        const val WEAK_ABSOLUTE_THRESHOLD = 0.3
        const val WEAK_RELATIVE_THRESHOLD = 0.15
        const val ROOT_THRESHOLD = 0.35
        const val METER_MIN_BEATS = 12
        val METER_PERIODS = listOf(4, 5, 6, 7, 8)
        const val METER_CHANGE_MIN_BEATS = 24
        const val METER_CHANGE_WINDOW = 6
        const val METER_SWITCH_COST = 3.0
        const val METER_BINARY_BONUS = 0.03
        const val METER_MIN_MARGIN = 0.10
        const val METER_ONSET_SLACK = 0.03
        const val METER_BASS_WEIGHT = 2.0
        const val METER_FEATURE_SIZE = 14
        const val MIN_EXPLAINED_VARIANCE = 0.05
        val CANDIDATE_BEATS_PER_BAR = listOf(2, 3, 4)
        const val CHROMA_FFT_SIZE = 8192
        const val CHROMA_HOP_SIZE = 4096
        const val CHROMA_MIN_HZ = 70.0
        const val CHROMA_MAX_HZ = 1400.0
        val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

        val MAJOR_PROFILE = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
        val MINOR_PROFILE = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)
    }

    var waveData: ByteArray? = null
        private set

    private val pitchFft by lazy { FFT(PITCH_FFT_SIZE) }
    private var cachedEnvelope: Pair<DoubleArray, Double>? = null

    override suspend fun load(filePath: String, onProgress: (Float) -> Unit) {
        withContext(Dispatchers.IO) {
            logger.info { "Loading $filePath" }
            val file = File(filePath)
            if (!file.isFile) throw FileNotFoundException("WAV file not found: $filePath")

            val total = file.length()
            require(total <= Int.MAX_VALUE) { "WAV file too large to load into memory: $total bytes" }

            val buffer = ByteArray(total.toInt())
            var offset = 0
            onProgress(0f)
            file.inputStream().buffered().use { input ->
                while (offset < buffer.size) {
                    coroutineContext.ensureActive()
                    val count = input.read(buffer, offset, minOf(CHUNK_SIZE, buffer.size - offset))
                    if (count < 0) break
                    offset += count
                    onProgress(offset.toFloat() / buffer.size)
                }
            }
            check(offset == buffer.size) { "Unexpected end of file while reading $filePath" }
            onProgress(1f)
            waveData = buffer
            cachedEnvelope = null
            logger.info { "Loaded ${buffer.size} bytes" }
        }
    }

    override suspend fun calculateBpm(): Int {
        val data = waveData ?: error("No WAV file loaded; call load() first")
        return withContext(Dispatchers.Default) {
            val (envelope, frameRate) = envelopeFor(data)
            Math.round(estimateTempo(envelope, frameRate)).toInt().also { logger.info { "Detected tempo: $it BPM" } }
        }
    }

    override suspend fun calculateBeats(bpm: Int?): List<Double> {
        val data = waveData ?: error("No WAV file loaded; call load() first")
        return withContext(Dispatchers.Default) {
            val (envelope, frameRate) = envelopeFor(data)
            val tempo = bpm?.toDouble() ?: estimateTempo(envelope, frameRate)
            if (tempo <= 0.0) emptyList() else trackBeats(envelope, frameRate, tempo).also {
                logger.info { "Tracked ${it.size} beats at ${"%.1f".format(tempo)} BPM" }
            }
        }
    }

    override suspend fun calculateMeters(beats: List<Double>, notes: List<NoteEvent>): List<Meter> {
        val data = waveData ?: error("No WAV file loaded; call load() first")
        return withContext(Dispatchers.Default) {
            val (envelope, frameRate) = envelopeFor(data)
            val base = estimateMeter(envelope, frameRate, beats)
            val meters = if (base.beatLengthQuarters == 1.0) detectMeterChanges(beats, notes, base) else listOf(base)
            meters.forEach {
                logger.info { "Detected meter ${it.timeSignature} from beat ${it.firstDownbeatIndex}" }
            }
            meters
        }
    }

    override suspend fun calculateNotes(tuning: Tuning, beats: List<Double>): List<NoteEvent> {
        val data = waveData ?: error("No WAV file loaded; call load() first")
        return withContext(Dispatchers.Default) {
            val (envelope, frameRate) = envelopeFor(data)
            val (monoBytes, format) = decodeToMono16(data)
            val samples = FloatArray(monoBytes.size / 2)
            val pcm = ByteBuffer.wrap(monoBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in samples.indices) samples[i] = pcm.short / 32768f
            val onsets = fillMissingHits(findOnsets(envelope, frameRate, beats), beats, samples, format.sampleRate)
            detectNotes(samples, format.sampleRate, onsets, tuning)
        }
    }

    override suspend fun calculateKey(): String {
        val data = waveData ?: error("No WAV file loaded; call load() first")
        return withContext(Dispatchers.Default) {
            estimateKey(chromagram(data)).also { logger.info { "Detected key: $it" } }
        }
    }

    override fun clear() {
        logger.info { "Clearing the loaded audio" }
        waveData = null
        cachedEnvelope = null
    }

    private fun detectMeterChanges(beats: List<Double>, notes: List<NoteEvent>, base: Meter): List<Meter> {
        val features = beatFeatures(beats, notes)
        if (features.size < METER_CHANGE_MIN_BEATS) return listOf(base)

        val scores = METER_PERIODS.associateWith { period -> periodScores(features, period) }
        val path = bestPeriodPath(scores, features.size)
        val segments = confidentSegments(path, scores)
        logger.info { "Bar length by stretch (start beat, end beat, beats per bar): ${segments.map { Triple(it.start, it.end, it.period) }}" }

        if (segments.size == 1 && segments[0].period == 4) return listOf(base)
        return snapToBars(segments, beats.size, base.firstDownbeatIndex)
    }

    private fun beatFeatures(beats: List<Double>, notes: List<NoteEvent>): List<DoubleArray> =
        (0 until beats.size - 1).map { i ->
            val from = beats[i]
            val to = beats[i + 1]
            val middle = (from + to) / 2
            val inBeat = notes.filter { it.startSeconds >= from - METER_ONSET_SLACK && it.startSeconds < to - METER_ONSET_SLACK }
            val feature = DoubleArray(METER_FEATURE_SIZE)
            val starts = inBeat.map { it.startSeconds }.distinct()
            if (starts.any { it < middle - METER_ONSET_SLACK }) feature[0] = 1.0
            if (starts.any { it >= middle - METER_ONSET_SLACK }) feature[1] = 1.0
            inBeat.minOfOrNull { it.midiPitch }?.let { feature[2 + it % 12] = METER_BASS_WEIGHT }
            feature
        }

    private fun featureSimilarity(a: DoubleArray, b: DoubleArray): Double {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (k in a.indices) {
            dot += a[k] * b[k]
            normA += a[k] * a[k]
            normB += b[k] * b[k]
        }
        return if (normA == 0.0 || normB == 0.0) 0.0 else dot / (kotlin.math.sqrt(normA) * kotlin.math.sqrt(normB))
    }

    private fun periodScores(features: List<DoubleArray>, period: Int): DoubleArray =
        DoubleArray(features.size) { i ->
            val centre = i - period / 2
            val from = maxOf(0, centre - METER_CHANGE_WINDOW)
            val to = minOf(features.size - period, centre + METER_CHANGE_WINDOW + 1)
            if (to <= from) 0.0 else (from until to).sumOf { featureSimilarity(features[it], features[it + period]) } / (to - from)
        }

    private fun bestPeriodPath(scores: Map<Int, DoubleArray>, count: Int): List<Int> {
        fun bonus(period: Int) = if (period == 4 || period == 8) METER_BINARY_BONUS else 0.0
        var best = METER_PERIODS.associateWith { scores.getValue(it)[0] + bonus(it) }
        val back = ArrayList<Map<Int, Int>>()
        for (i in 1 until count) {
            val next = HashMap<Int, Double>()
            val from = HashMap<Int, Int>()
            for (period in METER_PERIODS) {
                val (previous, value) = METER_PERIODS
                    .map { it to best.getValue(it) - if (it == period) 0.0 else METER_SWITCH_COST }
                    .maxByOrNull { it.second }!!
                next[period] = value + scores.getValue(period)[i] + bonus(period)
                from[period] = previous
            }
            best = next
            back += from
        }
        var period = best.maxByOrNull { it.value }!!.key
        val path = arrayListOf(period)
        for (links in back.asReversed()) {
            period = links.getValue(period)
            path += period
        }
        return path.asReversed()
    }

    private fun confidentSegments(path: List<Int>, scores: Map<Int, DoubleArray>): List<MeterSegment> {
        val raw = ArrayList<MeterSegment>()
        var start = 0
        for (i in 1..path.size) {
            if (i == path.size || path[i] != path[start]) {
                raw += MeterSegment(start, i, path[start])
                start = i
            }
        }
        val settled = raw.map { segment ->
            val period = segment.period
            if (period == 4 || period == 8) return@map segment.copy(period = 4)
            val margin = (segment.start until segment.end).sumOf { i ->
                scores.getValue(period)[i] - maxOf(scores.getValue(4)[i], scores.getValue(8)[i])
            } / (segment.end - segment.start)
            segment.copy(period = if (margin >= METER_MIN_MARGIN) period else 4)
        }
        val merged = ArrayList<MeterSegment>()
        for (segment in settled) {
            val last = merged.lastOrNull()
            if (last != null && last.period == segment.period) merged[merged.lastIndex] = last.copy(end = segment.end)
            else merged += segment
        }
        return merged
    }

    private fun snapToBars(segments: List<MeterSegment>, beatCount: Int, firstStart: Int): List<Meter> {
        val meters = ArrayList<Meter>()
        var start = firstStart.coerceAtLeast(0)
        for ((index, segment) in segments.withIndex()) {
            if (start >= beatCount) break
            meters += Meter(TimeSignature(segment.period, 4), start)
            val bars = maxOf(1, Math.round((segment.end - start).toDouble() / segment.period).toInt())
            start = if (index == segments.lastIndex) beatCount else minOf(start + bars * segment.period, beatCount)
        }
        return meters
    }

    private fun estimateMeter(envelope: DoubleArray, frameRate: Double, beats: List<Double>): Meter {
        val simple = estimateSimpleMeter(envelope, frameRate, beats)
        if (beats.size < METER_MIN_BEATS || subdivisionRatio(envelope, frameRate, beats) < TERNARY_RATIO) return simple

        return Meter(
            TimeSignature(simple.beatsPerBar * 3, 8),
            simple.firstDownbeatIndex,
            beatsPerBar = simple.beatsPerBar,
            beatLengthQuarters = 1.5
        )
    }

    private fun subdivisionRatio(envelope: DoubleArray, frameRate: Double, beats: List<Double>): Double {
        val detrended = detrend(envelope, frameRate)
        fun meanAt(fraction: Double): Double {
            var sum = 0.0
            var count = 0
            for (i in 1 until beats.size - 1) {
                val time = beats[i] + fraction * (beats[i + 1] - beats[i])
                val frame = (time * frameRate).toInt()
                val window = maxOf(0, frame - SUBDIVISION_WINDOW)..minOf(detrended.lastIndex, frame + SUBDIVISION_WINDOW)
                if (window.isEmpty()) continue
                sum += window.maxOf { detrended[it] }
                count++
            }
            return if (count == 0) 0.0 else sum / count
        }
        val ternary = (meanAt(1.0 / 3) + meanAt(2.0 / 3)) / 2
        val binary = meanAt(0.5)
        return if (binary <= 0.0) 1.0 else ternary / binary
    }

    private fun estimateSimpleMeter(envelope: DoubleArray, frameRate: Double, beats: List<Double>): Meter {
        val fallback = Meter(TimeSignature(4, 4), 0)
        if (beats.size < METER_MIN_BEATS) return fallback

        val accents = beats.drop(1).map { time ->
            val frame = (time * frameRate).toInt()
            val window = maxOf(0, frame - ACCENT_WINDOW)..minOf(envelope.lastIndex, frame + ACCENT_WINDOW)
            ln(1.0 + window.maxOf { envelope[it] })
        }
        val n = accents.size
        val accentMean = accents.average()
        val totalSumOfSquares = accents.sumOf { (it - accentMean).pow(2) }

        var bestRss = totalSumOfSquares
        var bestBars = 4
        var bestBic = Double.POSITIVE_INFINITY
        var bestPhase = 0
        for (beatsPerBar in CANDIDATE_BEATS_PER_BAR) {
            val phaseMeans = DoubleArray(beatsPerBar) { phase ->
                accents.filterIndexed { i, _ -> i % beatsPerBar == phase }.average()
            }
            val rss = accents.indices.sumOf { (accents[it] - phaseMeans[it % beatsPerBar]).pow(2) }
            val bic = n * ln(maxOf(rss, 1e-9) / n) + beatsPerBar * ln(n.toDouble())
            if (bic < bestBic) {
                bestBic = bic
                bestRss = rss
                bestBars = beatsPerBar
                bestPhase = phaseMeans.indices.maxByOrNull { phaseMeans[it] } ?: 0
            }
        }

        val explained = if (totalSumOfSquares > 0.0) 1.0 - bestRss / totalSumOfSquares else 0.0
        if (explained < MIN_EXPLAINED_VARIANCE) return fallback

        return Meter(TimeSignature(bestBars, 4), bestPhase + 1)
    }

    private fun findOnsets(envelope: DoubleArray, frameRate: Double, beats: List<Double>): List<Double> {
        val detrended = detrend(envelope, frameRate)
        val mean = detrended.average()
        val std = kotlin.math.sqrt(detrended.sumOf { (it - mean).pow(2) } / detrended.size)
        val threshold = mean + ONSET_THRESHOLD_STDS * std
        val minGap = (frameRate * MIN_NOTE_GAP_SECONDS).toInt()
        val onsets = ArrayList<Int>()
        fun isPeak(i: Int): Boolean {
            val from = maxOf(0, i - ONSET_PEAK_RADIUS)
            val to = minOf(detrended.lastIndex, i + ONSET_PEAK_RADIUS)
            return (from..to).none { detrended[it] > detrended[i] }
        }
        for (i in detrended.indices) {
            if (detrended[i] < threshold || !isPeak(i)) continue
            if (onsets.isNotEmpty() && i - onsets.last() < minGap) continue
            onsets += i
        }

        val weakThreshold = mean + GRID_ONSET_THRESHOLD_STDS * std
        val tolerance = (frameRate * GRID_TOLERANCE_SECONDS).toInt()
        val slots = beats.indices.flatMap { i ->
            if (i + 1 < beats.size) listOf(beats[i], (beats[i] + beats[i + 1]) / 2) else listOf(beats[i])
        }
        for (slot in slots) {
            val centre = Math.round(slot * frameRate).toInt()
            if (onsets.any { kotlin.math.abs(it - centre) <= tolerance }) continue
            val from = maxOf(0, centre - tolerance)
            val to = minOf(detrended.lastIndex, centre + tolerance)
            if (from > to) continue
            val peak = (from..to).maxByOrNull { detrended[it] } ?: continue
            if (detrended[peak] < weakThreshold || !isPeak(peak)) continue
            if (onsets.any { kotlin.math.abs(it - peak) < minGap }) continue
            onsets += peak
        }
        return onsets.sorted().map { it / frameRate }
    }

    private fun fillMissingHits(onsets: List<Double>, beats: List<Double>, samples: FloatArray, sampleRate: Float): List<Double> {
        val slots = beats.indices.flatMap { i ->
            if (i + 1 < beats.size) listOf(beats[i], (beats[i] + beats[i + 1]) / 2) else listOf(beats[i])
        }
        val levels = slots.map { slot -> rmsLevel(samples, sampleRate, slot + FILL_LEVEL_START, slot + FILL_LEVEL_END) }
        val struck = slots.map { slot -> onsets.any { kotlin.math.abs(it - slot) <= GRID_TOLERANCE_SECONDS } }
        val added = ArrayList<Double>()
        for (i in slots.indices) {
            if (struck[i]) continue
            val neighbours = (maxOf(0, i - FILL_WINDOW)..minOf(slots.lastIndex, i + FILL_WINDOW)).filter { it != i }
            val hits = neighbours.filter { struck[it] }
            if (hits.isEmpty() || hits.size.toDouble() / neighbours.size < FILL_MIN_DENSITY) continue
            val from = slots[neighbours.first()] - GRID_TOLERANCE_SECONDS
            val to = slots[neighbours.last()] + GRID_TOLERANCE_SECONDS
            val nearby = onsets.filter { it in from..to }
            val offGrid = nearby.count { onset -> slots.none { kotlin.math.abs(it - onset) <= GRID_TOLERANCE_SECONDS } }
            if (nearby.isNotEmpty() && offGrid.toDouble() / nearby.size > FILL_MAX_OFF_GRID) continue
            val typical = hits.map { levels[it] }.sorted()[hits.size / 2]
            if (levels[i] >= FILL_LEVEL_RATIO * typical) added += slots[i]
        }
        if (added.isNotEmpty()) logger.info { "Restored ${added.size} hits on the beat grid where the sound level showed the riff continuing" }
        return (onsets + added).sorted()
    }

    private fun rmsLevel(samples: FloatArray, sampleRate: Float, from: Double, to: Double): Double {
        val start = (from * sampleRate).toInt().coerceIn(0, samples.size - 1)
        val end = (to * sampleRate).toInt().coerceIn(start + 1, samples.size)
        var sum = 0.0
        for (i in start until end) sum += samples[i] * samples[i].toDouble()
        return kotlin.math.sqrt(sum / (end - start))
    }

    private fun detectNotes(samples: FloatArray, sampleRate: Float, onsets: List<Double>, tuning: Tuning): List<NoteEvent> {
        val range = songService.playableRange(tuning)
        val untuned = PitchContext(sampleRate, minMidi = range.first, maxMidi = range.last)

        val windows = onsets.mapIndexed { index, onset ->
            val end = minOf(onsets.getOrNull(index + 1) ?: Double.MAX_VALUE, onset + MAX_NOTE_SECONDS)

            val start = onset + FFT_SIZE / 2.0 / sampleRate + ATTACK_SKIP_SECONDS
            Triple(onset, end, (start * sampleRate).toInt() to ((end - start) * sampleRate).toInt())
        }
        val context = untuned.copy(tuningCents = estimateTuningCents(samples, windows.map { it.third }, untuned))
        logger.info { "Analysing ${onsets.size} onsets, tuning offset ${"%.1f".format(context.tuningCents)} cents" }

        val analyses = windows.map { (_, _, window) -> analyzeChord(samples, context, window.first, window.second) }

        val pitches = settleChords(analyses).mapIndexed { index, chord ->
            songService.keepPlayable(chord.map { it to (analyses[index].firstOrNull { c -> c.midi == it }?.score ?: 0.0) }, tuning)
        }

        val notes = ArrayList<NoteEvent>()
        for ((index, window) in windows.withIndex()) {
            val (onset, limit) = window

            val end = soundingEnd(samples, sampleRate, onset, limit)
            for (midi in pitches[index]) notes += NoteEvent(onset, end, midi)
        }
        logger.info { "Detected ${notes.size} notes" }
        return notes
    }

    private fun analyzeChord(samples: FloatArray, context: PitchContext, start: Int, length: Int): List<PitchCandidate> {
        val peaks = spectralPeaks(samples, context, start, length)
        if (peaks.isEmpty()) return emptyList()

        val found = ArrayList<PitchCandidate>()
        fun pickBest(): Pair<Int, Double>? {
            var bestMidi = -1
            var bestScore = 0.0
            for (midi in context.minMidi..context.maxMidi) {
                if (found.any { kotlin.math.abs(it.midi - midi) < PITCH_MIN_SEPARATION_SEMITONES }) continue
                val score = salience(peaks, midi, context)
                if (score > bestScore) {
                    bestScore = score
                    bestMidi = midi
                }
            }
            return if (bestMidi < 0) null else bestMidi to bestScore
        }

        repeat(PITCH_MAX_NOTES) {
            val (midi, score) = pickBest() ?: return@repeat
            val strongest = found.firstOrNull()?.score ?: score
            if (score < PITCH_ABSOLUTE_THRESHOLD || score < PITCH_RELATIVE_THRESHOLD * strongest) return@repeat
            found += PitchCandidate(midi, score, strict = true)
            explain(peaks, midi, context)
        }
        addMissingRoot(peaks, found, context)

        repeat(PITCH_MAX_CANDIDATES - found.size) {
            val (midi, score) = pickBest() ?: return@repeat
            val strongest = found.firstOrNull()?.score ?: score
            if (score < WEAK_ABSOLUTE_THRESHOLD || score < WEAK_RELATIVE_THRESHOLD * strongest) return@repeat
            found += PitchCandidate(midi, score, strict = false)
            explain(peaks, midi, context)
        }
        return found
    }

    private fun addMissingRoot(peaks: List<Peak>, found: MutableList<PitchCandidate>, context: PitchContext) {
        if (found.isEmpty()) return
        val lowest = found.minBy { it.midi }.midi
        val root = lowest - FIFTH_SEMITONES
        if (root < context.minMidi || found.any { kotlin.math.abs(it.midi - root) < PITCH_MIN_SEPARATION_SEMITONES }) return
        val rootHz = pitchFrequency(root, context)
        var sum = 0.0
        for (h in 1..PITCH_HARMONICS) {
            val target = rootHz * h
            val sharedWithLowest = (1..PITCH_HARMONICS).any {
                kotlin.math.abs(centsBetween(target, pitchFrequency(lowest, context) * it)) <= MATCH_CENTS
            }
            if (sharedWithLowest) continue
            var best = 0.0
            for (peak in peaks) {
                if (!peak.active) continue
                val deviation = kotlin.math.abs(centsBetween(peak.hz, target))
                if (deviation > MATCH_CENTS) continue
                best = maxOf(best, peak.amplitude * exp(-(deviation / SIGMA_CENTS).pow(2)))
            }
            sum += best / h.toDouble().pow(HARMONIC_DECAY)
        }
        if (sum >= ROOT_THRESHOLD) found += PitchCandidate(root, sum, strict = true)
    }

    private fun spectralPeaks(samples: FloatArray, context: PitchContext, start: Int, length: Int): List<Peak> {
        val n = minOf(length, PITCH_MAX_WINDOW, samples.size - start)
        if (n < PITCH_MIN_WINDOW) return emptyList()
        val buffer = FloatArray(PITCH_FFT_SIZE)
        for (i in 0 until n) buffer[i] = samples[start + i] * (0.5 - 0.5 * cos(2 * PI * i / (n - 1))).toFloat()
        pitchFft.forwardTransform(buffer)
        val magnitude = FloatArray(PITCH_FFT_SIZE / 2)
        pitchFft.modulus(buffer, magnitude)

        val strongest = magnitude.max()
        if (strongest <= 0f) return emptyList()

        val s = DoubleArray(magnitude.size) { ln(1.0 + PITCH_COMPRESSION * magnitude[it] / strongest) / ln(1.0 + PITCH_COMPRESSION) }

        val binHz = context.sampleRate.toDouble() / PITCH_FFT_SIZE
        val peaks = ArrayList<Peak>()
        val maxHz = pitchFrequency(context.maxMidi, context) * (PITCH_HARMONICS + 1)
        var k = 2
        while (k < s.size - 2 && k * binHz < maxHz) {
            if (s[k] > PEAK_FLOOR && s[k] > s[k - 1] && s[k] >= s[k + 1]) {
                val denominator = s[k - 1] - 2 * s[k] + s[k + 1]
                val offset = if (denominator != 0.0) 0.5 * (s[k - 1] - s[k + 1]) / denominator else 0.0
                peaks += Peak((k + offset) * binHz, s[k])
            }
            k++
        }
        return peaks
    }

    private fun pitchFrequency(midi: Int, context: PitchContext): Double =
        440.0 * 2.0.pow((midi - 69) / 12.0 + context.tuningCents / 1200.0)

    private fun estimateTuningCents(samples: FloatArray, slices: List<Pair<Int, Int>>, context: PitchContext): Double {
        var sumCos = 0.0
        var sumSin = 0.0
        val untuned = context.copy(tuningCents = 0.0)
        for ((start, length) in slices) {
            for (peak in spectralPeaks(samples, untuned, start, length)) {
                if (peak.hz < TUNING_MIN_HZ || peak.hz > TUNING_MAX_HZ) continue
                val semitones = 12.0 * ln(peak.hz / 440.0) / ln(2.0)
                val angle = 2 * PI * (semitones - Math.round(semitones))
                sumCos += peak.amplitude * cos(angle)
                sumSin += peak.amplitude * kotlin.math.sin(angle)
            }
        }
        if (sumCos == 0.0 && sumSin == 0.0) return 0.0
        return kotlin.math.atan2(sumSin, sumCos) / (2 * PI) * 100.0
    }

    private fun centsBetween(hz: Double, reference: Double): Double = 1200.0 * ln(hz / reference) / ln(2.0)

    private fun salience(peaks: List<Peak>, midi: Int, context: PitchContext): Double {
        val f0 = pitchFrequency(midi, context)
        var sum = 0.0
        for (h in 1..PITCH_HARMONICS) {
            val target = f0 * h
            var best = 0.0
            for (peak in peaks) {
                if (!peak.active) continue
                val deviation = kotlin.math.abs(centsBetween(peak.hz, target))
                if (deviation > MATCH_CENTS) continue
                val value = peak.amplitude * exp(-(deviation / SIGMA_CENTS).pow(2))
                if (value > best) best = value
            }
            sum += best / h.toDouble().pow(HARMONIC_DECAY)
        }
        return sum
    }

    private fun explain(peaks: List<Peak>, midi: Int, context: PitchContext) {
        val f0 = pitchFrequency(midi, context)
        for (h in 1..PITCH_EXPLAINED_HARMONICS) {
            for (peak in peaks) if (kotlin.math.abs(centsBetween(peak.hz, f0 * h)) <= MATCH_CENTS) peak.active = false
        }
    }

    private fun settleChords(analyses: List<List<PitchCandidate>>): List<List<Int>> {
        val accepted = analyses.map { list -> list.filter { it.strict }.sortedBy { it.midi } }
        val groups = accepted.indices
            .filter { accepted[it].isNotEmpty() }
            .groupBy { i -> accepted[i][0].midi to accepted[i].getOrNull(1)?.midi }

        val result = accepted.map { list -> list.map { it.midi } }.toMutableList()
        for ((key, members) in groups) {
            if (members.size < CONSENSUS_MIN_GROUP_SIZE) continue
            val keyNotes = listOfNotNull(key.first, key.second)
            val keyScore = members.sumOf { i -> keyNotes.sumOf { n -> scoreOf(analyses[i], n) } } / (members.size * keyNotes.size)
            if (keyScore <= 0.0) continue

            val others = members.flatMap { i -> analyses[i].map { it.midi } }.distinct().filter { it !in keyNotes }
            val kept = others.filter { pitch ->
                members.sumOf { i -> scoreOf(analyses[i], pitch) } / members.size >= CONSENSUS_KEEP_RATIO * keyScore
            }
            for (i in members) result[i] = (keyNotes + kept).distinct().sorted()
        }
        return result
    }

    private fun scoreOf(candidates: List<PitchCandidate>, midi: Int): Double =
        candidates.firstOrNull { it.midi == midi }?.score ?: 0.0

    private fun soundingEnd(samples: FloatArray, sampleRate: Float, onset: Double, limit: Double): Double {
        val window = (SOUND_WINDOW_SECONDS * sampleRate).toInt()
        val hop = (SOUND_HOP_SECONDS * sampleRate).toInt()
        val attack = onset + FFT_SIZE / 2.0 / sampleRate
        val first = (attack * sampleRate).toInt()
        val last = minOf((limit * sampleRate).toInt(), samples.size - window)
        if (first >= last) return limit

        fun rms(from: Int): Double {
            var sum = 0.0
            for (i in from until from + window) sum += samples[i] * samples[i].toDouble()
            return kotlin.math.sqrt(sum / window)
        }

        var peak = 0.0
        var peakAt = first
        var position = first
        while (position < minOf(last, first + (SOUND_PEAK_SECONDS * sampleRate).toInt())) {
            val level = rms(position)
            if (level > peak) {
                peak = level
                peakAt = position
            }
            position += hop
        }
        if (peak <= 0.0) return onset
        position = peakAt
        while (position < last) {
            if (rms(position) < peak * SOUND_END_RATIO) return position / sampleRate.toDouble()
            position += hop
        }
        return limit
    }

    private fun envelopeFor(data: ByteArray): Pair<DoubleArray, Double> =
        cachedEnvelope ?: onsetStrengthEnvelope(data).also { cachedEnvelope = it }

    private fun detrend(envelope: DoubleArray, frameRate: Double): DoubleArray {
        val half = (frameRate * 0.5).toInt()
        return DoubleArray(envelope.size) { i ->
            val from = maxOf(0, i - half)
            val to = minOf(envelope.lastIndex, i + half)
            var sum = 0.0
            for (j in from..to) sum += envelope[j]
            maxOf(0.0, envelope[i] - sum / (to - from + 1))
        }
    }

    private fun trackBeats(envelope: DoubleArray, frameRate: Double, bpm: Double): List<Double> {
        val detrended = detrend(envelope, frameRate)
        val std = kotlin.math.sqrt(detrended.sumOf { it * it } / detrended.size)
        if (std == 0.0) return emptyList()
        val onset = DoubleArray(detrended.size) { detrended[it] / std }

        val period = frameRate * 60.0 / bpm
        val minGap = maxOf(1, Math.round(period / 2).toInt())
        val maxGap = Math.round(period * 2).toInt()
        val score = onset.copyOf()
        val backlink = IntArray(onset.size) { -1 }
        for (t in onset.indices) {
            var best = Double.NEGATIVE_INFINITY
            var bestPrev = -1
            for (gap in minGap..maxGap) {
                val prev = t - gap
                if (prev < 0) break
                val candidate = score[prev] - TIGHTNESS * ln(gap / period).pow(2)
                if (candidate > best) {
                    best = candidate
                    bestPrev = prev
                }
            }
            if (bestPrev >= 0) {
                score[t] = onset[t] + best
                backlink[t] = bestPrev
            }
        }

        val tailStart = maxOf(0, onset.size - Math.round(period).toInt())
        var last = tailStart
        for (t in tailStart until onset.size) if (score[t] > score[last]) last = t

        val beatFrames = ArrayList<Int>()
        var t = last
        while (t >= 0) {
            beatFrames += t
            t = backlink[t]
        }
        return beatFrames.reversed().map { it * HOP_SIZE / frameRate / HOP_SIZE }
    }

    private fun onsetStrengthEnvelope(data: ByteArray): Pair<DoubleArray, Double> {
        val (dispatcher, sampleRate) = createDispatcher(data, FFT_SIZE, HOP_SIZE)
        val fft = FFT(FFT_SIZE, HannWindow())
        val magnitudes = FloatArray(FFT_SIZE / 2)
        var previous = FloatArray(FFT_SIZE / 2)
        val flux = ArrayList<Double>()
        dispatcher.addAudioProcessor(object : AudioProcessor {
            override fun process(audioEvent: AudioEvent): Boolean {
                val frame = audioEvent.floatBuffer.copyOf()
                fft.forwardTransform(frame)
                fft.modulus(frame, magnitudes)
                var sum = 0.0
                for (k in magnitudes.indices) {
                    magnitudes[k] = ln(1f + LOG_COMPRESSION * magnitudes[k])
                    val diff = magnitudes[k] - previous[k]
                    if (diff > 0f) sum += diff
                }
                previous = magnitudes.copyOf()
                flux += sum
                return true
            }

            override fun processingFinished() {}
        })
        dispatcher.run()
        return flux.toDoubleArray() to sampleRate / HOP_SIZE
    }

    private fun createDispatcher(data: ByteArray, frameSize: Int, hopSize: Int): Pair<AudioDispatcher, Double> {
        val (monoBytes, format) = decodeToMono16(data)
        val stream = AudioInputStream(
            ByteArrayInputStream(monoBytes), format, (monoBytes.size / format.frameSize).toLong()
        )
        val dispatcher = AudioDispatcher(JVMAudioInputStream(stream), frameSize, frameSize - hopSize)
        return dispatcher to format.sampleRate.toDouble()
    }

    private fun chromagram(data: ByteArray): DoubleArray {
        val (dispatcher, sampleRate) = createDispatcher(data, CHROMA_FFT_SIZE, CHROMA_HOP_SIZE)
        val fft = FFT(CHROMA_FFT_SIZE, HannWindow())
        val magnitudes = FloatArray(CHROMA_FFT_SIZE / 2)
        val binToPitchClass = IntArray(magnitudes.size) { bin ->
            val frequency = bin * sampleRate / CHROMA_FFT_SIZE
            if (frequency < CHROMA_MIN_HZ || frequency > CHROMA_MAX_HZ) -1
            else Math.floorMod(Math.round(12 * ln(frequency / 440.0) / ln(2.0)).toInt() + 9, 12)
        }
        val chroma = DoubleArray(12)
        dispatcher.addAudioProcessor(object : AudioProcessor {
            override fun process(audioEvent: AudioEvent): Boolean {
                val frame = audioEvent.floatBuffer.copyOf()
                fft.forwardTransform(frame)
                fft.modulus(frame, magnitudes)
                for (bin in magnitudes.indices) {
                    val pitchClass = binToPitchClass[bin]
                    if (pitchClass >= 0) chroma[pitchClass] += magnitudes[bin].toDouble()
                }
                return true
            }

            override fun processingFinished() {}
        })
        dispatcher.run()
        return chroma
    }

    private fun estimateKey(chroma: DoubleArray): String {
        if (chroma.all { it == 0.0 }) return "Unknown"
        var bestKey = "Unknown"
        var bestScore = Double.NEGATIVE_INFINITY
        for (tonic in 0 until 12) {
            for ((profile, mode) in listOf(MAJOR_PROFILE to "Major", MINOR_PROFILE to "Minor")) {
                val rotated = DoubleArray(12) { chroma[(it + tonic) % 12] }
                val score = correlation(rotated, profile)
                if (score > bestScore) {
                    bestScore = score
                    bestKey = "${NOTE_NAMES[tonic]} $mode"
                }
            }
        }
        return bestKey
    }

    private fun correlation(a: DoubleArray, b: DoubleArray): Double {
        val meanA = a.average()
        val meanB = b.average()
        var numerator = 0.0
        var sumA = 0.0
        var sumB = 0.0
        for (i in a.indices) {
            numerator += (a[i] - meanA) * (b[i] - meanB)
            sumA += (a[i] - meanA).pow(2)
            sumB += (b[i] - meanB).pow(2)
        }
        return numerator / kotlin.math.sqrt(sumA * sumB)
    }

    private fun decodeToMono16(data: ByteArray): Pair<ByteArray, AudioFormat> {
        AudioSystem.getAudioInputStream(ByteArrayInputStream(data)).use { source ->
            val channels = source.format.channels
            val pcmFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED, source.format.sampleRate, 16,
                channels, channels * 2, source.format.sampleRate, false
            )
            val pcm = AudioSystem.getAudioInputStream(pcmFormat, source).readAllBytes()
            val frames = pcm.size / (channels * 2)
            val mono = ByteArray(frames * 2)
            val buf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            val out = ByteBuffer.wrap(mono).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames) {
                var sum = 0
                repeat(channels) { sum += buf.short }
                out.putShort((sum / channels).toShort())
            }
            val monoFormat = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED, source.format.sampleRate, 16, 1, 2, source.format.sampleRate, false
            )
            return mono to monoFormat
        }
    }

    private fun estimateTempo(envelope: DoubleArray, frameRate: Double): Double {
        if (envelope.size < frameRate * 4) return 0.0

        val detrended = detrend(envelope, frameRate)

        fun autocorrelation(lag: Int): Double {
            if (lag >= detrended.size) return 0.0
            var sum = 0.0
            for (i in 0 until detrended.size - lag) sum += detrended[i] * detrended[i + lag]
            return sum / (detrended.size - lag)
        }

        val minLag = (frameRate * 60.0 / MAX_BPM).toInt()
        val maxLag = (frameRate * 60.0 / MIN_BPM).toInt()
        val scores = DoubleArray(maxLag + 2)
        for (lag in minLag - 1..maxLag + 1) {
            if (lag < 1) continue
            val bpm = 60.0 * frameRate / lag
            val prior = exp(-0.5 * (ln(bpm / PREFERRED_BPM) / ln(2.0) / PRIOR_WIDTH_OCTAVES).pow(2))
            scores[lag] = (autocorrelation(lag) + 0.5 * autocorrelation(lag * 2) + 0.25 * autocorrelation(lag * 4)) * prior
        }

        var bestLag = minLag
        for (lag in minLag..maxLag) if (scores[lag] > scores[bestLag]) bestLag = lag

        val y0 = scores[bestLag - 1]
        val y1 = scores[bestLag]
        val y2 = scores[bestLag + 1]
        val denominator = y0 - 2 * y1 + y2
        val offset = if (denominator != 0.0) 0.5 * (y0 - y2) / denominator else 0.0
        return 60.0 * frameRate / (bestLag + offset)
    }
}
