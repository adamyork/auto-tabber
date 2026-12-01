package com.github.adamyork.autotabber.common.data

data class TimeSignature(val beats: Int, val beatUnit: Int) {
    override fun toString() = "$beats/$beatUnit"
}
