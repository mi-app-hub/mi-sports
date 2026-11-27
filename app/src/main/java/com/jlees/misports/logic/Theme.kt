// Accent seed colours. Colour schemes are generated from the accent seed (Material 3).
package com.jlees.misports.logic

/** accentColor value meaning "use wallpaper colours" (Material You dynamic colour, Android 12+). */
const val DYNAMIC_ACCENT = "dynamic"
const val GRAY_ACCENT = "#8E8E93"
/** mi. Sports's own colour, its icon's: the default accent. */
const val APP_COLOR = "#FF6A13"
val ACCENT_COLORS = listOf(
    "#8E8E93",
    "#3D9BFF",
    "#34C759",
    "#FF3B30",
    "#FF9500",
    "#FFCC00",
    "#AF52DE",
    "#FF6A13",
)

/** "#RRGGBB" → ARGB long, mi. Sports's colour when invalid. */
fun hexColor(hex: String?): Long = hex?.removePrefix("#")?.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { 0xFF000000 or it } ?: 0xFFFF6A13
