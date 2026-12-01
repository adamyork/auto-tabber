package com.github.adamyork.autotabber.service.data

import com.github.adamyork.autotabber.common.data.TimeSignature

data class Meter(
    val timeSignature: TimeSignature,
    val firstDownbeatIndex: Int,

    val beatsPerBar: Int = timeSignature.beats,

    val beatLengthQuarters: Double = 4.0 / timeSignature.beatUnit
)
