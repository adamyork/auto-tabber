package com.github.adamyork.autotabber.gui

import com.github.adamyork.autotabber.AppScope
import me.tatarka.inject.annotations.Provides

interface GuiConfig {
    val appScaffold: AppScaffold

    @AppScope
    @Provides
    fun provideColorScheme(impl: CommonAutoTabberColorScheme): AutoTabberColorScheme = impl
}
