package com.github.adamyork.autotabber.service.data

data class PitchContext(
    val sampleRate: Float,

    val minMidi: Int,
    val maxMidi: Int,

    val tuningCents: Double = 0.0
)
