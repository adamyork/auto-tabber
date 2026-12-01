package com.github.adamyork.autotabber.gui.data

import com.github.adamyork.autotabber.common.data.Tuning

data class AnalysisHints(
    val bpm: Int? = null,
    val key: String? = null
) {
    companion object {
        const val MIN_BPM = 30
        const val MAX_BPM = 300
        val KEYS: List<String> = Tuning.NOTE_NAMES.flatMap { listOf("$it Major", "$it Minor") }
    }
}
