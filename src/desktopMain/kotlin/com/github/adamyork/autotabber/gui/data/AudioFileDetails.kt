package com.github.adamyork.autotabber.gui.data

data class AudioFileDetails(
    val sizeBytes: Long,
    val durationSeconds: Double?,
    val sampleRate: Float,
    val channels: Int,
    val bitDepth: Int
)
