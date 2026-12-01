package com.github.adamyork.autotabber.common.data

data class Song(
    val sourceFilePath: String,
    val bpm: Int,
    val key: String,
    val sections: List<Section>
)
