// mi.'s colours and type for mi. Sports: the scheme from the accent seed (or the wallpaper), Pure Black, and the
// UiConfig every screen reads. The scheme block is mi-browser's (via mi-notes), word for word, so the family matches.
package com.jlees.misports.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.jlees.misports.data.Settings
import com.jlees.misports.data.ThemeMode
import com.jlees.misports.logic.DYNAMIC_ACCENT
import com.jlees.misports.logic.GRAY_ACCENT
import com.jlees.misports.logic.hexColor
import com.jlees.misports.ui.common.LocalHaptics
import com.jlees.misports.ui.common.LocalUi
import com.jlees.misports.ui.common.UiConfig
import com.jlees.misports.ui.common.appFont
import com.jlees.misports.ui.common.appTypography
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiTheme(s: Settings, activity: android.app.Activity, content: @Composable () -> Unit) {
    val dark = when (s.themeMode) { ThemeMode.LIGHT -> false; ThemeMode.DARK -> true; ThemeMode.SYSTEM -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = remember(s.accentColor, dark, s.pureBlack) { colorScheme(ctx, s, dark) }
    val ui = UiConfig(scheme, dark, s.cornerRadius, s.fontScale, s.uiPadding, appFont(s.font), pureBlack = dark && s.pureBlack, listStyle = s.listStyle,
        vivid = if (s.accentColor == DYNAMIC_ACCENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) null else Color(hexColor(s.accentColor)))
    // the latest settings, read at each haptic: Gesture Haptics switched off takes effect at once
    val latest by androidx.compose.runtime.rememberUpdatedState(s)
    val haptics = remember(activity) { com.jlees.misports.ui.common.Haptics(activity.window.decorView) { latest.hapticFeedback } }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = appTypography(s.font)) {
        CompositionLocalProvider(LocalUi provides ui, LocalHaptics provides haptics, content = content)
    }
}

/** The scheme for [s] in light or [dark]: from the accent seed, or the wallpaper (Adaptive), Pure Black applied. The app's and the widgets'. */
fun colorScheme(ctx: android.content.Context, s: Settings, dark: Boolean): androidx.compose.material3.ColorScheme {
    val base = if (s.accentColor == DYNAMIC_ACCENT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else dynamicColorScheme(
        seedColor = Color(hexColor(s.accentColor)), isDark = dark,
        style = if (s.accentColor == GRAY_ACCENT) PaletteStyle.Monochrome else PaletteStyle.Vibrant,
    )
    return if (dark && s.pureBlack) pureBlack(base) else base
}

/** The home page's background. Light mode mixes in a little accent, so it doesn't read as colourless. */
@Composable
fun homeBackground(): Color {
    val ui = LocalUi.current
    return if (ui.isDark) ui.cs.surface else lerp(ui.cs.surface, ui.cs.primaryContainer, 0.15f)
}

/**
 * The OLED variant of a dark scheme: everything that fills the screen is true black; cards, menus, dialogs and the
 * Pill stay a step above it, with a hint of the accent, so they still read as surfaces.
 */
private fun pureBlack(cs: androidx.compose.material3.ColorScheme): androidx.compose.material3.ColorScheme {
    fun step(v: Int) = androidx.compose.ui.graphics.lerp(Color(0xFF000000.toInt() or (v shl 16) or (v shl 8) or v), cs.primary, 0.04f)
    return cs.copy(
        background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black, surfaceContainer = step(0x12), surfaceContainerHigh = step(0x1C),
        surfaceContainerHighest = step(0x26), surfaceBright = step(0x2E), inverseOnSurface = Color.Black,
    )
}
