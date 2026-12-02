package com.jlees.misports

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jlees.misports.data.Downloads
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Every way settings change goes through updateSettings, so what follows from them (the Downloads switches) follows. */
@RunWith(RobolectricTestRunner::class)
class SettingsChangesTest {
    @Test fun resettingSettingsTurnsTheDownloadsSwitchesBackOn() {
        val vm = SportsViewModel(ApplicationProvider.getApplicationContext<Application>())
        vm.updateSettings { copy(downloadImages = false, autoRefresh = false) }
        assertFalse(Downloads.images || Downloads.autoRefresh)
        vm.resetSettings()
        assertTrue(Downloads.images && Downloads.autoRefresh)
    }
}
