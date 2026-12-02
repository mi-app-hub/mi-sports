package com.jlees.misports

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.jlees.misports.ui.common.LocalPan
import com.jlees.misports.ui.common.animationsOff
import com.jlees.misports.ui.common.panning
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Android's "Remove animations": mi.'s own loops (panning text, the loading pulse, the walkthrough's fingertip) stop. */
@RunWith(RobolectricTestRunner::class)
class ReducedMotionTest {
    @get:Rule val rule = createComposeRule()

    private fun seen(scale: Float): Pair<Boolean, Boolean> {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        var off = false; var pans = false
        rule.setContent { CompositionLocalProvider(LocalPan provides true) { off = animationsOff(); pans = panning() } }
        rule.waitForIdle()
        return off to pans
    }

    @Test fun removeAnimationsStopsPanning() = assertEquals(true to false, seen(0f))
    @Test fun withAnimationsTextPansWhereThatsOn() = assertEquals(false to true, seen(1f))
}
