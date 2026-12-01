@file:JvmName("Main")

package com.github.adamyork.autotabber

import androidx.compose.ui.window.application
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger {}

fun main() {
    logger.info { "Auto-Tabber starting" }
    application {
        AppConfig::class.create().appScaffold.Build(this)
    }
}
