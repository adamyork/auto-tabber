package com.github.adamyork.autotabber.gui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

interface AutoTabberColorScheme {
    @Composable
    fun getScheme(): ColorScheme

    @Composable
    fun getTypography(): Typography

    @Composable
    fun getShapes(): Shapes

    @Composable
    fun getHoverColor(): Color

    @Composable
    fun getFocusOutlineColor(): Color

    @Composable
    fun getDisabledOpacity(): Float

    @Composable
    fun getSidebarColor(): Color

    @Composable
    fun getPanelColor(): Color

    @Composable
    fun getDividerColor(): Color

    @Composable
    fun getTrackColor(): Color

    @Composable
    fun getStatusBarColor(): Color
}
