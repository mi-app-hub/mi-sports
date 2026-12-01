package com.jlees.misports

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.ShortcutManager
import androidx.test.core.app.ApplicationProvider
import com.jlees.misports.data.AppIconStyle
import com.jlees.misports.launcher.addFollowShortcut
import com.jlees.misports.launcher.applyAppIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Look & Feel › App Icon: exactly one launcher entry on, and the Follow a Team shortcut following it (from mi-notes). */
@RunWith(RobolectricTestRunner::class)
class AppIconTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val dark = ComponentName(app, "com.jlees.misports.AppIconDark")
    private val light = ComponentName(app, "com.jlees.misports.AppIconLight")
    private fun state(c: ComponentName) = app.packageManager.getComponentEnabledSetting(c)
    private fun shortcutEntry() = app.getSystemService(ShortcutManager::class.java).dynamicShortcuts.single { it.id == "follow" }.activity

    @Test fun pickingALookTurnsItsEntryOnAndTheOtherOffAndMovesTheShortcut() {
        app.addFollowShortcut()
        assertEquals(dark, shortcutEntry()) // the manifest's default
        applyAppIcon(app, AppIconStyle.LIGHT)
        assertEquals(COMPONENT_ENABLED_STATE_ENABLED, state(light))
        assertEquals(COMPONENT_ENABLED_STATE_DISABLED, state(dark))
        assertEquals(light, shortcutEntry())
        applyAppIcon(app, AppIconStyle.DARK)
        assertEquals(COMPONENT_ENABLED_STATE_ENABLED, state(dark))
        assertEquals(COMPONENT_ENABLED_STATE_DISABLED, state(light))
        assertEquals(dark, shortcutEntry())
    }
}
