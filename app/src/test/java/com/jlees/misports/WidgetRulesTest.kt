package com.jlees.misports

import com.jlees.misports.sports.*
import com.jlees.misports.widgets.WidgetRow
import com.jlees.misports.widgets.TodayPart
import com.jlees.misports.widgets.todayPart
import com.jlees.misports.widgets.anchorRow
import com.jlees.misports.widgets.widgetSets
import com.jlees.misports.data.ThemeMode
import com.jlees.misports.widgets.boardStale
import com.jlees.misports.widgets.inWindow
import com.jlees.misports.widgets.widgetTimeline
import com.jlees.misports.widgets.widgetReanchors
import com.jlees.misports.widgets.widgetRecheck
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WidgetRulesTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 1)
    private fun at(day: LocalDate, hour: Int = 19) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun game(id: String, day: LocalDate, hour: Int = 19) = Game(id, League.NBA, at(day, hour), GameState.PRE, "", "", listOf(Side("a", "A"), Side("b", "B", home = true)))

    @Test fun daysUnderHeadingsOpeningAtToday() {
        val past = game("1", today.minusDays(2)); val late = game("2", today, 22); val early = game("3", today, 12); val next = game("4", today.plusDays(3))
        val rows = widgetTimeline(listOf(next, late, past, early, early), today, zone)
        val open = rows.indexOf(WidgetRow.Day(today))
        // oldest first, each day under its heading, each game once
        assertEquals(listOf(WidgetRow.Day(today.minusDays(2)), WidgetRow.Match(today.minusDays(2), past), WidgetRow.Day(today), WidgetRow.Match(today, early),
            WidgetRow.Match(today, late), WidgetRow.Day(today.plusDays(3)), WidgetRow.Match(today.plusDays(3), next)), rows)
        assertEquals(2, open) // today's heading
    }

    @Test fun todayIsAlwaysThereAndOnlyTheLastFewDaysBack() {
        val games = (1..6).map { game("p$it", today.minusDays(it * 2L)) } + game("n", today.plusDays(2))
        val rows = widgetTimeline(games, today, zone)
        val open = rows.indexOf(WidgetRow.Day(today))
        // a quiet today still has its heading, says so, and is where the list opens
        assertEquals(WidgetRow.Day(today), rows[open])
        assertEquals(WidgetRow.Nothing(today), rows[open + 1])
        // only the last 3 days with games before it
        assertEquals(listOf(today.minusDays(6), today.minusDays(4), today.minusDays(2)), rows.take(open).filterIsInstance<WidgetRow.Day>().map { it.day })
    }

    @Test fun todaysRowsMakeOneSection() {
        val rows = widgetTimeline(listOf(game("y", today.minusDays(1)), game("a", today, 12), game("b", today, 20), game("t", today.plusDays(1))), today, zone)
        val open = rows.indexOf(WidgetRow.Day(today))
        assertEquals(listOf(null, null, TodayPart.TOP, TodayPart.MIDDLE, TodayPart.BOTTOM, null, null), rows.indices.map { todayPart(rows, it, today) })
        assertEquals(2, open)
        val quiet = widgetTimeline(listOf(game("t", today.plusDays(1))), today, zone)
        assertEquals(listOf(TodayPart.TOP, TodayPart.BOTTOM, null, null), quiet.indices.map { todayPart(quiet, it, today) })
        assertEquals(TodayPart.ALONE, todayPart(listOf(WidgetRow.Day(today)), 0, today))
    }

    @Test fun aSavedDayGoesStaleByWhatsInIt() {
        val now = 1_000_000_000_000L
        fun board(age: Long, vararg states: GameState) = Scoreboard(League.NBA, "d", states.mapIndexed { i, s -> Game("$i", League.NBA, 0, s, "", "", emptyList()) }, now - age)
        // last night saved mid-game: stale after 5 minutes, so it isn't still shown live
        assertEquals(true, boardStale(board(10 * 60_000L, GameState.FINAL, GameState.LIVE), -1, now))
        // a past day all finished keeps a day
        assertEquals(false, boardStale(board(10 * 3_600_000L, GameState.FINAL), -1, now))
        assertEquals(true, boardStale(board(25 * 3_600_000L, GameState.FINAL), -1, now))
        // today: 5 minutes; a day ahead: 3 hours; never fetched: stale
        assertEquals(true, boardStale(board(6 * 60_000L, GameState.PRE), 0, now))
        assertEquals(false, boardStale(board(2 * 3_600_000L, GameState.PRE), 2, now))
        assertEquals(true, boardStale(null, 3, now))
    }

    @Test fun aWindowOnALongSeason() {
        val games = listOf(game("1", today.minusDays(30)), game("2", today.minusDays(14)), game("3", today.plusDays(30)), game("4", today.plusDays(31)))
        assertEquals(listOf("2", "3"), inWindow(games, today, zone, 14, 30).map { it.id })
    }

    @Test fun aWidgetGoesBackToTodayAfterAWhileNotEveryRedraw() {
        val zone = ZoneId.of("UTC")
        val noon = LocalDate.of(2026, 12, 1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        assertTrue(widgetReanchors(null, noon, zone)) // first drawn
        assertFalse(widgetReanchors(noon, noon + 60_000, zone)) // a live game's redraw a minute later: left where scrolled
        assertTrue(widgetReanchors(noon, noon + 10 * 60_000, zone)) // left alone a while
        val lateNight = noon + 11 * 3_600_000L + 58 * 60_000
        assertTrue(widgetReanchors(lateNight, lateNight + 5 * 60_000, zone)) // past midnight: a new today
    }

    @Test fun widgetsCheckEveryMinuteWhileAGameIsOn() {
        val now = 1_000_000_000L
        fun g(state: GameState, start: Long) = Game("x", League.NBA, start, state, "", "", emptyList())
        assertEquals(60_000L, widgetRecheck(listOf(g(GameState.FINAL, now - 9_000_000), g(GameState.LIVE, now - 600_000)), now))
        // the screen off: every 5 minutes while it's on
        assertEquals(300_000L, widgetRecheck(listOf(g(GameState.LIVE, now - 600_000)), now, screenOn = false))
        assertEquals(1_200_000L, widgetRecheck(listOf(g(GameState.PRE, now + 1_200_000)), now)) // at the next start
        assertEquals(60_000L, widgetRecheck(listOf(g(GameState.PRE, now + 5_000)), now)) // not sooner than a minute
        assertEquals(null, widgetRecheck(listOf(g(GameState.PRE, now + 3 * 3_600_000)), now)) // hours off: the hourly check
        assertEquals(null, widgetRecheck(emptyList(), now))
    }

    @Test fun theScrollTargetIsTheLastRowAScreenBelowToday() {
        val games = listOf(game("y", today.minusDays(1))) + (0..5).map { game("t$it", today, 12 + it) }
        val rows = widgetTimeline(games, today, zone)
        val open = rows.indexOf(WidgetRow.Day(today))
        // a 200dp list: today's heading (30) and three games (162) fit, the fourth doesn't
        assertEquals(open..open + 3, anchorRow(rows, today, 200))
        // a list shorter than today's first game still gets its heading
        assertEquals(open..open, anchorRow(rows, today, 40))
        assertEquals(null, anchorRow(emptyList(), today, 200))
    }

    @Test fun widgetsWearTheAppsThemeAndOnlySystemFollowsThePhone() {
        assertEquals(false to false, widgetSets(ThemeMode.LIGHT)) // light, even on a dark phone
        assertEquals(true to true, widgetSets(ThemeMode.DARK))
        assertEquals(false to true, widgetSets(ThemeMode.SYSTEM))
    }
}
