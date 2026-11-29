package com.github.adamyork.autotabber.gui.data

data class TabResult(
    val sourceFilePath: String,
    val bpm: Int,
    val key: String,
    val tabContent: String
)