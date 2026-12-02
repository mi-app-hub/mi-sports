package com.jlees.misports

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.jlees.misports.ui.common.panGesture
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The swipe reader outlives recompositions: it must call the callbacks passed last, not the first ones (which acted on
 * the walkthrough's first step whatever step it was on, so Settings' swipe left did nothing).
 */
@RunWith(RobolectricTestRunner::class)
class PanGestureTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aSwipeCallsTheLatestCallbacks() {
        var step by mutableStateOf("Following")
        val seen = mutableListOf<String>()
        rule.setContent {
            val now = step // a plain value the callbacks capture, as the walkthrough's step
            Box(Modifier.size(300.dp).testTag("pill").panGesture(enabled = true, onMove = { _, _ -> seen += now }, onRelease = { _, _, _, _ -> seen += now }))
        }
        // a swipe on the first step starts the reader (Compose starts it at the first touch, and keeps it running)
        rule.onNodeWithTag("pill").performTouchInput { swipeLeft() }
        step = "Settings"
        rule.waitForIdle()
        seen.clear()
        rule.onNodeWithTag("pill").performTouchInput { swipeLeft() }
        assertTrue("callbacks seen: $seen", seen.isNotEmpty() && seen.all { it == "Settings" })
    }
}
