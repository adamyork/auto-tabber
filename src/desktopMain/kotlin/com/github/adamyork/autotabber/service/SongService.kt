package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.Section
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import com.github.adamyork.autotabber.service.data.Meter
import com.github.adamyork.autotabber.service.data.NoteEvent
import com.github.adamyork.autotabber.service.data.TabNote

interface SongService {
    fun sections(beats: List<Double>, meters: List<Meter>, notes: List<NoteEvent>): List<Section>

    fun tabNotes(song: Song, tuning: Tuning): List<List<List<TabNote>>>

    fun playableRange(tuning: Tuning): IntRange

    fun keepPlayable(candidates: List<Pair<Int, Double>>, tuning: Tuning): List<Int>
}
