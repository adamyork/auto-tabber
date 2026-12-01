package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.service.data.Meter
import com.github.adamyork.autotabber.service.data.NoteEvent
interface AudioService {
    suspend fun load(filePath: String, onProgress: (Float) -> Unit = {})

    suspend fun calculateBpm(): Int

    suspend fun calculateKey(): String

    suspend fun calculateBeats(bpm: Int? = null): List<Double>

    suspend fun calculateMeters(beats: List<Double>, notes: List<NoteEvent>): List<Meter>

    suspend fun calculateNotes(tuning: Tuning, beats: List<Double>): List<NoteEvent>

    fun clear()
}
