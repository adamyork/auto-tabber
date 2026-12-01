package com.github.adamyork.autotabber.service

import com.github.adamyork.autotabber.common.data.OutputFormat
import com.github.adamyork.autotabber.common.data.Song
import com.github.adamyork.autotabber.common.data.Tuning
import java.io.File

interface OutputService {
    val format: OutputFormat

    fun write(song: Song, tuning: Tuning, destination: File)
}
