package com.github.adamyork.autotabber.gui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.adamyork.autotabber.gui.data.ThemeMode
import me.tatarka.inject.annotations.Inject

@Inject
class CommonAutoTabberColorScheme : AutoTabberColorScheme {

    private val appFontFamily = FontFamily(
        Font(resource = "fonts/Roboto-Regular.ttf", weight = FontWeight.Normal),
        Font(resource = "fonts/Roboto-Medium.ttf", weight = FontWeight.Medium),
        Font(resource = "fonts/Roboto-Bold.ttf", weight = FontWeight.Bold)
    )

    private val accent = Color(0xFF7E82DA)
    private val accentHover = Color(0xFF9296E6)
    private val lightAccent = Color(0xFF6B6FD0)
    private val lightAccentHover = Color(0xFF5A5EC2)

    private val darkBackground = Color(0xFF2A2A2A)
    private val darkSidebar = Color(0xFF212121)
    private val darkPanel = Color(0xFF353535)
    private val darkDivider = Color(0xFF4A4A4A)
    private val darkStatusBar = Color(0xFF1A1A1A)
    private val darkTrack = Color(0xFF1A1A1A)
    private val darkText = Color(0xFFFFFFFF)
    private val darkTextMuted = Color(0xFFB8B8B8)
    private val darkOutline = Color(0xFFBDBDBD)

    private val lightBackground = Color(0xFFF4F4F8)
    private val lightSidebar = Color(0xFFE6E6EE)
    private val lightPanel = Color(0xFFFFFFFF)
    private val lightDivider = Color(0xFFD2D2DC)
    private val lightStatusBar = Color(0xFFDADAE4)
    private val lightTrack = Color(0xFFD0D0DC)
    private val lightText = Color(0xFF1F1F29)
    private val lightTextMuted = Color(0xFF5B5B6B)
    private val lightOutline = Color(0xFF8A8A99)

    private val disabledOpacity = 0.45f

    @Composable
    override fun getScheme(): ColorScheme = if (isDarkTheme()) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            primaryContainer = accent,
            onPrimaryContainer = Color.White,
            secondary = accent,
            onSecondary = Color.White,
            background = darkBackground,
            onBackground = darkText,
            surface = darkBackground,
            onSurface = darkText,
            onSurfaceVariant = darkTextMuted,
            surfaceVariant = darkTrack,
            surfaceContainerLowest = darkBackground,
            surfaceContainerLow = darkSidebar,
            surfaceContainer = darkPanel,
            surfaceContainerHigh = darkPanel,
            surfaceContainerHighest = darkPanel,
            outline = darkOutline,
            outlineVariant = darkDivider,
            inverseSurface = darkStatusBar,
            inverseOnSurface = darkText
        )
    } else {
        lightColorScheme(
            primary = lightAccent,
            onPrimary = Color.White,
            primaryContainer = lightAccent,
            onPrimaryContainer = Color.White,
            secondary = lightAccent,
            onSecondary = Color.White,
            background = lightBackground,
            onBackground = lightText,
            surface = lightBackground,
            onSurface = lightText,
            onSurfaceVariant = lightTextMuted,
            surfaceVariant = lightTrack,
            surfaceContainerLowest = lightBackground,
            surfaceContainerLow = lightSidebar,
            surfaceContainer = lightPanel,
            surfaceContainerHigh = lightPanel,
            surfaceContainerHighest = lightPanel,
            outline = lightOutline,
            outlineVariant = lightDivider,
            inverseSurface = lightStatusBar,
            inverseOnSurface = lightText
        )
    }

    @Composable
    override fun getTypography(): Typography {
        val base = Typography()
        return base.copy(
            displayLarge = base.displayLarge.copy(fontFamily = appFontFamily),
            displayMedium = base.displayMedium.copy(fontFamily = appFontFamily),
            displaySmall = base.displaySmall.copy(fontFamily = appFontFamily),
            headlineLarge = base.headlineLarge.copy(fontFamily = appFontFamily),
            headlineMedium = base.headlineMedium.copy(fontFamily = appFontFamily),
            headlineSmall = style(22, FontWeight.Medium, 28, 0.0),
            titleLarge = style(20, FontWeight.Medium, 26, 0.0),
            titleMedium = style(16, FontWeight.Medium, 22, 0.15),
            titleSmall = style(14, FontWeight.Medium, 20, 0.1),
            bodyLarge = style(15, FontWeight.Normal, 22, 0.15),
            bodyMedium = style(14, FontWeight.Normal, 20, 0.15),
            bodySmall = style(12, FontWeight.Normal, 16, 0.2),
            labelLarge = style(14, FontWeight.Medium, 20, 0.2),
            labelMedium = style(13, FontWeight.Medium, 18, 0.3),
            labelSmall = style(12, FontWeight.Normal, 16, 0.3)
        )
    }

    @Composable
    override fun getShapes(): Shapes = Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(4.dp),
        large = RoundedCornerShape(6.dp),
        extraLarge = RoundedCornerShape(8.dp)
    )

    @Composable
    override fun getHoverColor(): Color = if (isDarkTheme()) accentHover else lightAccentHover

    @Composable
    override fun getFocusOutlineColor(): Color = (if (isDarkTheme()) accent else lightAccent).copy(alpha = 0.30f)

    @Composable
    override fun getDisabledOpacity(): Float = disabledOpacity

    @Composable
    override fun getSidebarColor(): Color = if (isDarkTheme()) darkSidebar else lightSidebar

    @Composable
    override fun getPanelColor(): Color = if (isDarkTheme()) darkPanel else lightPanel

    @Composable
    override fun getDividerColor(): Color = if (isDarkTheme()) darkDivider else lightDivider

    @Composable
    override fun getTrackColor(): Color = if (isDarkTheme()) darkTrack else lightTrack

    @Composable
    override fun getStatusBarColor(): Color = if (isDarkTheme()) darkStatusBar else lightStatusBar

    private fun style(size: Int, weight: FontWeight, lineHeight: Int, letterSpacing: Double) = TextStyle(
        fontFamily = appFontFamily,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = letterSpacing.sp
    )

    @Composable
    private fun isDarkTheme(): Boolean = when (LocalThemeMode.current) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}
