// A widget's colours: the app's own (its Theme, Accent Color and Pure Black, from the scheme the app uses), so a widget
// looks like the app. Theme set to System gives Android 12+ a light and a dark set, switched by the launcher with the
// phone; older Android takes the phone's mode at each redraw.
package com.jlees.misports.widgets

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.jlees.misports.data.Settings
import com.jlees.misports.data.ThemeMode
import com.jlees.misports.ui.colorScheme

/** One set of a widget's colours. */
internal class WidgetColors(val surface: Int, val text: Int, val subtext: Int, val accent: Int, val today: Int)

/** The light ([day]) and dark ([night]) sets a widget wears: the same set twice unless Theme is System. */
internal class WidgetTheme(private val day: WidgetColors, private val night: WidgetColors, val phoneDark: Boolean) {
    /** Calls [method] (an int setter: setTextColor, setColorFilter) on [view] with [pick]'s colour, in the phone's mode. */
    fun paint(v: RemoteViews, view: Int, method: String, pick: (WidgetColors) -> Int) {
        if (Build.VERSION.SDK_INT >= 31) v.setColorInt(view, method, pick(day), pick(night))
        else v.setInt(view, method, pick(if (phoneDark) night else day))
    }
    fun text(v: RemoteViews, vararg views: Int, pick: (WidgetColors) -> Int) = views.forEach { paint(v, it, "setTextColor", pick) }
    fun tint(v: RemoteViews, vararg views: Int, pick: (WidgetColors) -> Int) = views.forEach { paint(v, it, "setColorFilter", pick) }

    companion object {
        fun of(ctx: Context, s: Settings): WidgetTheme {
            fun set(dark: Boolean): WidgetColors {
                val cs = colorScheme(ctx, s, dark)
                // the app's page colour; light mode tinted with the accent, as the app's light pages are
                val surface = if (dark) cs.surfaceContainerLow else lerp(cs.surfaceContainerLow, cs.primaryContainer, 0.15f)
                // today's section: the accent washed over the page, as the home timeline's today card
                val today = lerp(surface, cs.primary, if (dark) 0.13f else 0.09f)
                return WidgetColors(surface.toArgb(), cs.onSurface.toArgb(), cs.onSurfaceVariant.toArgb(), cs.primary.toArgb(), today.toArgb())
            }
            val phoneDark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val (day, night) = widgetSets(s.themeMode)
            return WidgetTheme(set(day), if (night == day) set(day) else set(night), phoneDark)
        }
    }
}

/** Whether the widget's light-phone and dark-phone sets are dark: the app's Theme for both, or with System the phone's. */
internal fun widgetSets(mode: ThemeMode): Pair<Boolean, Boolean> = when (mode) {
    ThemeMode.LIGHT -> false to false
    ThemeMode.DARK -> true to true
    ThemeMode.SYSTEM -> false to true
}
