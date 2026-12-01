package com.github.adamyork.autotabber.service.data

import com.github.adamyork.autotabber.common.data.NoteValue

data class MeasureEvent(
    val start: Int,
    val duration: Int,
    val value: NoteValue,
    val notes: List<TabNote>
)
