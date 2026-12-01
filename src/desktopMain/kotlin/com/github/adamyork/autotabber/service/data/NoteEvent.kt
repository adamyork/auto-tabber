package com.github.adamyork.autotabber.service.data

data class NoteEvent(
    val startSeconds: Double,
    val endSeconds: Double,
    val midiPitch: Int
)
