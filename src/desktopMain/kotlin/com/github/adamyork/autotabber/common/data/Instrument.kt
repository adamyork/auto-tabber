package com.github.adamyork.autotabber.common.data

enum class Instrument(val displayName: String) {

    GUITAR("Guitar"),
    BASS("Bass");

    override fun toString() = displayName
}
