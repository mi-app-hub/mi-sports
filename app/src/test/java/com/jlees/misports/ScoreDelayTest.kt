package com.jlees.misports

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.jlees.misports.data.Settings
import com.jlees.misports.data.json
import com.jlees.misports.live.DelayedAlerts
import com.jlees.misports.live.Notify
import com.jlees.misports.sports.*
import com.jlees.misports.ui.settings.SettingsHeading
import com.jlees.misports.ui.settings.SettingsRow
import com.jlees.misports.ui.settings.placeRows
import org.junit.Assert.*
import org.junit.Rule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import com.jlees.misports.ui.settings.StepSlider
import com.jlees.misports.ui.settings.minutes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Score Delay (issue #2): scores held back in notifications so they don't spoil a stream that runs behind. */
@RunWith(RobolectricTestRunner::class)
class ScoreDelayTest {
    @get:Rule val rule = createComposeRule()
    private val lakers = Team(League.NBA, "13", "Los Angeles Lakers", "Lakers", "LAL")
    private val celtics = Team(League.NBA, "2", "Boston Celtics", "Celtics", "BOS")
    private val sinner = Player(League.ATP, "3623", "Jannik Sinner")
    private fun game(score: String? = null, state: GameState = GameState.LIVE, league: League = League.NBA, a: String = "2", h: String = "13") =
        Game("g1", league, 0, state, "Q3", sides = listOf(Side(a, "Away", score = score), Side(h, "Home", home = true, score = score)))

    @Test fun eachGameTakesTheMostSpecificDelay() {
        val follows = Follows(teams = listOf(lakers, celtics), players = listOf(sinner))
        // nothing of its own: the global delay
        assertEquals(5, scoreDelayFor(game(), follows, 5, emptyMap()))
        // the league's own delay beats the global one; a team's beats the league's
        assertEquals(3, scoreDelayFor(game(), follows, 5, mapOf(delayKey(League.NBA) to 3)))
        assertEquals(8, scoreDelayFor(game(), follows, 5, mapOf(delayKey(League.NBA) to 3, delayKey(lakers) to 8)))
        // two of your teams with their own: the longer, so neither side's is spoiled
        assertEquals(8, scoreDelayFor(game(), follows, 5, mapOf(delayKey(lakers) to 8, delayKey(celtics) to 2)))
        // a player's own delay for their match; 0 is a delay of its own too (no delay), not "use global"
        assertEquals(0, scoreDelayFor(game(league = League.ATP, a = "3623", h = "999"), follows, 5, mapOf(delayKey(sinner) to 0)))
        // what you no longer follow has no say
        assertEquals(5, scoreDelayFor(game(), Follows(), 5, mapOf(delayKey(lakers) to 8, delayKey(League.NBA) to 3)))
    }

    @Test fun theLiveNotificationShowsTheGameAsItStoodThatLongAgo() {
        val looks = listOf(0L to game("0"), 60_000L to game("2"), 120_000L to game("5"))
        // no delay: the latest look
        assertEquals("5", delayedView(looks, 120_000, 0)?.sides?.first()?.score)
        // two minutes behind: the look from two minutes ago
        assertEquals("0", delayedView(looks, 120_000, 120_000)?.sides?.first()?.score)
        assertEquals("2", delayedView(looks, 150_000, 90_000)?.sides?.first()?.score)
        // pinned partway through, nothing that old yet: nothing to show (the score is kept back)
        assertNull(delayedView(looks, 120_000, 300_000))
    }

    @Test fun olderSettingsHaveNoDelayAndDelaysStayInRange() {
        val s = json.decodeFromString(Settings.serializer(), """{"bigMoments":true}""")
        assertEquals(0, s.scoreDelay); assertTrue(s.scoreDelays.isEmpty())
        val wild = Settings(scoreDelay = 99, scoreDelays = mapOf("team:NBA:13" to -4)).sanitized()
        assertEquals(10, wild.scoreDelay); assertEquals(0, wild.scoreDelays["team:NBA:13"])
    }

    @Test fun theLiveNotificationSaysWhenTheScoreComesAndEndsWhenTheGameDoesAsShown() {
        // pinned partway through with 2 minutes' delay: the teams, and when the score comes
        val first = delayedLook(listOf(0L to game("40")), 30_000, 120_000)
        assertNull(first.view); assertEquals("Score in 2 min", first.held); assertFalse(first.over)
        assertEquals("Score in 1 min", delayedLook(listOf(0L to game("40")), 70_000, 120_000).held)
        // the real game is over, but two minutes ago it was still on: not over as shown
        val looks = listOf(0L to game("40"), 60_000L to game("44"), 120_000L to game("50", GameState.FINAL))
        assertFalse(delayedLook(looks, 120_000, 120_000).over)
        assertTrue(delayedLook(looks, 240_000, 120_000).over)
        // first seen already over: gone at once, as without a delay
        assertTrue(delayedLook(listOf(0L to game("50", GameState.FINAL)), 0, 120_000).over)
    }

    // the emulator showed it: the real game ended, the loop slowed to every two minutes, and the notification sat on an
    // old score while the Big Moments above it moved on
    @Test fun theLiveNotificationKeepsLookingEveryMinuteWhileWhatItShowsIsStillOn() {
        assertEquals(60_000L, liveCheckMs(listOf(game("50", GameState.FINAL)), listOf(game("44"))))
        assertEquals(120_000L, liveCheckMs(listOf(game("50", GameState.FINAL)), listOf(game("50", GameState.FINAL))))
        assertEquals(60_000L, liveCheckMs(listOf(game("44")), emptyList()))
    }

    // the background check can't start the live notification itself on Android 12+ (the emulator: "Background started
    // FGS: Disallowed"): it sets the start alarm for now instead
    @Test fun aGameOnNowStartsTheLiveNotificationTheWayAndroidAllows() {
        val now = 10_000_000L
        val live = game("44")
        val later = game(state = GameState.PRE).copy(id = "g9", start = now + 3 * 3_600_000)
        // not running: its alarm, now
        liveStart(listOf(live), now, running = false).let { assertFalse(it.startNow); assertEquals(now, it.alarmAt) }
        // nothing on: the next one's start, or nothing
        assertEquals(now + 3 * 3_600_000, liveStart(listOf(later), now, running = false).alarmAt)
        assertNull(liveStart(listOf(game("50", GameState.FINAL)), now, running = false).alarmAt)
        // running (for a pinned game, say): started again at once, so it watches your teams' games too, and never an
        // alarm for now (the emulator showed that alarm, which runs the check, setting itself again every few seconds)
        liveStart(listOf(live, later), now, running = true).let { assertTrue(it.startNow); assertEquals(now + 3 * 3_600_000, it.alarmAt) }
        // a game unpinned from the notification doesn't start it (it would only flash "Checking scores")
        liveStart(listOf(live), now, running = false, unpinned = setOf(live.key)).let { assertFalse(it.startNow); assertNull(it.alarmAt) }
        assertFalse(liveStart(listOf(live), now, running = true, unpinned = setOf(live.key)).startNow)
    }

    // Final Scores' alarm is inexact: Android may hold it well past half an hour, and a final score is still news then
    @Test fun aFinalScoreHoursLateIsStillPostedButNotALateBigMomentOrADaysOldFinal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notify.channels(app)
        val d = SportsData.get(app)
        d.follows.follow(lakers)
        d.store.write("settings", Settings.serializer(), Settings(bigMoments = true, finalAlerts = true))
        val shade = shadowOf(app.getSystemService(NotificationManager::class.java))
        val m = Moment(MomentKind.FINAL, "g5", "Final: Celtics at Lakers", "BOS 101, LAL 99 · Final")
        DelayedAlerts.post(app, Notify.FINALS, game("101", GameState.FINAL).copy(id = "g5"), m, "final", 5, now = 0)
        DelayedAlerts.post(app, Notify.MOMENTS, game("99").copy(id = "g6"), m.copy(gameId = "g6"), "moment", 5, now = 0)
        DelayedAlerts.deliverDue(app, now = 2 * 3_600_000)
        assertEquals(listOf("Final: Celtics at Lakers"), shade.allNotifications.map { shadowOf(it).contentTitle.toString() })
        // but not days later (the phone was off): the background check would never announce it then either
        DelayedAlerts.post(app, Notify.FINALS, game("101", GameState.FINAL).copy(id = "g7"), m.copy(gameId = "g7"), "final", 5, now = 0)
        DelayedAlerts.deliverDue(app, now = 3 * 24 * 3_600_000L)
        assertEquals(1, shade.allNotifications.size)
        d.follows.unfollow(lakers)
    }

    @Test fun theDelaySliderSaysItsValueInWords() {
        rule.setContent { StepSlider(3, 0..10, ::minutes) {} }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 min")).assertExists()
    }

    @Test fun anAlertNoLongerWantedOrLongOverdueIsDropped() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notify.channels(app)
        val d = SportsData.get(app)
        d.follows.follow(lakers)
        d.store.write("settings", Settings.serializer(), Settings(bigMoments = true, finalAlerts = false))
        val shade = shadowOf(app.getSystemService(NotificationManager::class.java))
        val goal = Moment(MomentKind.SCORE, "g1", "Celtics at Lakers", "BOS 21, LAL 21 · Q3")
        // an hour late (the phone was off): no news any more
        DelayedAlerts.post(app, Notify.MOMENTS, game("21"), goal, "moment", 5, now = 0)
        // Final Scores turned off while it waited
        DelayedAlerts.post(app, Notify.FINALS, game("21").copy(id = "g2"), goal.copy(gameId = "g2"), "final", 5, now = 3_000_000)
        // a game of no team you follow any more
        DelayedAlerts.post(app, Notify.MOMENTS, game("21", a = "7", h = "8").copy(id = "g3"), goal.copy(gameId = "g3"), "moment", 5, now = 3_000_000)
        // and one still wanted
        DelayedAlerts.post(app, Notify.MOMENTS, game("23").copy(id = "g4"), goal.copy(gameId = "g4"), "moment", 5, now = 3_000_000)
        DelayedAlerts.deliverDue(app, now = 3_000_000 + 5 * 60_000)
        assertEquals(1, shade.allNotifications.size)
        d.follows.unfollow(lakers)
    }

    @Test fun anAlertHeldBackIsPostedOnlyOnceItsTimeComes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notify.channels(app)
        // alerts are posted only while they're still wanted: Big Moments and Final Scores on, the team followed
        val d = SportsData.get(app)
        d.follows.follow(lakers)
        d.store.write("settings", Settings.serializer(), Settings(bigMoments = true, finalAlerts = true))
        val shade = shadowOf(app.getSystemService(NotificationManager::class.java))
        val g = game("21")
        val goal = Moment(MomentKind.SCORE, g.id, "Celtics at Lakers", "BOS 21, LAL 21 · Q3")
        DelayedAlerts.post(app, Notify.MOMENTS, g, goal, "moment", 5, now = 1_000_000)
        assertEquals(0, shade.allNotifications.size) // held back
        DelayedAlerts.deliverDue(app, now = 1_000_000 + 4 * 60_000)
        assertEquals(0, shade.allNotifications.size) // not yet
        DelayedAlerts.deliverDue(app, now = 1_000_000 + 5 * 60_000)
        assertEquals(1, shade.allNotifications.size) // its time: posted, with its words
        assertEquals("Celtics at Lakers", shadowOf(shade.allNotifications.single()).contentTitle)
        DelayedAlerts.deliverDue(app, now = 1_000_000 + 9 * 60_000)
        assertEquals(1, shade.allNotifications.size) // and only once
        // no delay: at once, as before
        DelayedAlerts.post(app, Notify.FINALS, g.copy(id = "g2"), goal.copy(gameId = "g2"), "final", 0)
        assertEquals(2, shade.allNotifications.size)
        d.follows.unfollow(lakers)
    }

    // the Alerts page crashed on open: its "Score Delay" heading and the "Score Delay" row under it had one list key
    @Test fun aHeadingAndARowOfTheSameNameKeepApartInTheList() {
        val placed = placeRows(listOf(SettingsHeading("Score Delay"), SettingsRow("Score Delay") {}, SettingsRow("Specific Delays") {}))
        assertEquals(placed.size, placed.map { it.key("alerts") }.toSet().size)
    }
}
