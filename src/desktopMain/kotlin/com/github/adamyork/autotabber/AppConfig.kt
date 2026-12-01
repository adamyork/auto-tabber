package com.github.adamyork.autotabber

import com.github.adamyork.autotabber.gui.GuiConfig
import com.github.adamyork.autotabber.service.ServiceConfig
import me.tatarka.inject.annotations.Component

@AppScope
@Component
abstract class AppConfig : GuiConfig, ServiceConfig
