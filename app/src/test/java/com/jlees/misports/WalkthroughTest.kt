package com.jlees.misports

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.jlees.misports.onboarding.Walkthrough
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The gesture walkthrough: a step done moves on by itself, but never twice when Next was tapped meanwhile. */
@RunWith(RobolectricTestRunner::class)
class WalkthroughTest {
    @get:Rule val rule = createComposeRule()

    @Test fun nextDuringNiceDoesNotSkipTheFollowingStep() {
        val vm = SportsViewModel(ApplicationProvider.getApplicationContext<Application>())
        // the practice copy's team logos: none fetched from ESPN in a test (Logos & Photos off), initials instead
        com.jlees.misports.data.Downloads.images = false
        try { run(vm) } finally { com.jlees.misports.data.Downloads.images = true }
    }

    private fun run(vm: SportsViewModel) {
        rule.setContent { Walkthrough(vm) }
        // past the sheets' steps to Search
        repeat(3) { rule.onNodeWithText("Next").performClick() }
        rule.onNodeWithText("Search").assertExists()
        // hold the Pill (done: "Nice!"), then Next before it moves on by itself
        rule.onNodeWithContentDescription("Calendar").performTouchInput { longClick() }
        rule.onNodeWithText("Nice!").assertExists()
        rule.onNodeWithText("Next").performClick()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        // on Open a Game, not on past it to Refresh a Game
        rule.onNodeWithText("Open a Game").assertExists()
    }
}
