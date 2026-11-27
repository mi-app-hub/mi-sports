package com.jlees.misports

import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class ScoresRulesTest {
    private val utc = ZoneId.of("UTC")
    private fun side(id: String, score: String?, home: Boolean) = Side(id, "Team $id", "T$id", "T$id", score = score, home = home)
    private fun game(id: String, state: GameState, start: Long = 0, a: String? = "0", h: String? = "0", status: String = "Q1") =
        Game(id, League.NBA, start, state, status, sides = listOf(side("a$id", a, false), side("h$id", h, true)))

    @Test fun yourTeamsFirstThenLiveThenNextThenOver() {
        val mine = Team(League.NBA, "h4", "Mine")
        val order = homeOrder(listOf(game("1", GameState.FINAL), game("2", GameState.PRE, start = 20), game("3", GameState.PRE, start = 10), game("4", GameState.FINAL), game("5", GameState.LIVE)), Follows(teams = listOf(mine)))
        assertEquals(listOf("4", "5", "3", "2", "1"), order.map { it.id })
    }

    @Test fun statusShowsStartTimeBeforeTheGame() {
        val g = game("1", GameState.PRE, start = 1_700_000_000_000)
        assertEquals("10:13 PM", statusLine(g, utc, false, Locale.US))
        assertEquals("22:13", statusLine(g, utc, true, Locale.US))
        assertEquals("TBD", statusLine(g.copy(start = 0), utc, false))
        assertEquals("Postponed", statusLine(g.copy(detail = "Postponed"), utc, false))
        assertEquals("Final/OT", statusLine(game("1", GameState.FINAL, status = "Final/OT"), utc, false))
    }

    @Test fun dayTitles() {
        val today = LocalDate.of(2026, 11, 26)
        assertEquals("Today", dayTitle(today, today))
        assertEquals("Yesterday", dayTitle(today.minusDays(1), today))
        assertEquals("Tomorrow", dayTitle(today.plusDays(1), today))
        assertEquals("Saturday", dayTitle(today.plusDays(2), today, Locale.US))
        assertEquals("Dec 10", dayTitle(today.plusDays(14), today, Locale.US))
        assertEquals("Jan 3, 2027", dayTitle(LocalDate.of(2027, 1, 3), today, Locale.US))
    }

    @Test fun timelineDays() {
        val today = LocalDate.of(2026, 11, 26)
        assertEquals("Today", timelineDay(today, today))
        assertEquals("Yesterday", timelineDay(today.minusDays(1), today))
        assertEquals("Tomorrow", timelineDay(today.plusDays(1), today))
        assertEquals("never a bare weekday", "Sat, Nov 28", timelineDay(today.plusDays(2), today, Locale.US))
        assertEquals("Mon, Nov 23", timelineDay(today.minusDays(3), today, Locale.US))
        assertEquals("Fri, Jan 1, 2027", timelineDay(LocalDate.of(2027, 1, 1), today, Locale.US))
    }

    @Test fun counts() {
        assertEquals("No games", countLine(emptyList()))
        assertEquals("1 game", countLine(listOf(game("1", GameState.PRE))))
        assertEquals("2 games · 1 live", countLine(listOf(game("1", GameState.PRE), game("2", GameState.LIVE))))
        assertEquals("Updated just now", updatedAgo(0, 30_000))
        assertEquals("Updated 5 min ago", updatedAgo(0, 5 * 60_000))
        assertEquals("Updated 1 hour ago", updatedAgo(0, 61 * 60_000))
        assertEquals("Updated 3 days ago", updatedAgo(0, 3 * 24 * 3_600_000L))
    }

    @Test fun refreshOnlyWhileSomethingIsOnOrSoon() {
        val now = 1_000_000_000L
        assertEquals(15, refreshSeconds(listOf(game("1", GameState.LIVE)), now, 15))
        assertEquals(30, refreshSeconds(listOf(game("1", GameState.PRE, start = now + 5 * 60_000)), now, 30))
        assertEquals(300, refreshSeconds(listOf(game("1", GameState.PRE, start = now + 3 * 3_600_000)), now, 15))
        assertNull(refreshSeconds(listOf(game("1", GameState.FINAL)), now, 15))
        assertNull(refreshSeconds(emptyList(), now, 15))
    }

    @Test fun momentsAnnounceStartsScoresLeadChangesAndFinals() {
        val pre = game("1", GameState.PRE, a = null, h = null)
        val start = game("1", GameState.LIVE, a = "0", h = "0")
        assertEquals(listOf(MomentKind.STARTED), moments(pre, start, true).map { it.kind })
        assertTrue("first sight is never news", moments(null, start, true).isEmpty())
        val homeScores = game("1", GameState.LIVE, a = "0", h = "3")
        assertEquals(listOf(MomentKind.SCORE), moments(start, homeScores, true).map { it.kind })
        assertTrue("scores only when asked", moments(start, homeScores, false).isEmpty())
        val awayLeads = game("1", GameState.LIVE, a = "7", h = "3")
        val m = moments(homeScores, awayLeads, true).single()
        assertEquals(MomentKind.LEAD_CHANGE, m.kind)
        assertEquals("Ta1 take the lead", m.title)
        assertEquals("Ta1 7, Th1 3 · Q1", m.text)
        val tie = game("1", GameState.LIVE, a = "3", h = "3")
        assertEquals("tying isn't a lead change", MomentKind.SCORE, moments(homeScores, tie.copy(sides = listOf(side("a1", "3", false), side("h1", "6", true))), true).single().kind)
        val fin = game("1", GameState.FINAL, a = "7", h = "3", status = "Final")
        assertEquals(listOf(MomentKind.FINAL), moments(awayLeads, fin, true).map { it.kind })
        assertTrue(moments(fin, fin, true).isEmpty())
    }

    @Test fun startingSoonIsYourTeamsOnly() {
        val now = 0L
        val mine = Team(League.NBA, "h1", "Mine")
        val games = listOf(game("1", GameState.PRE, start = 10 * 60_000), game("2", GameState.PRE, start = 10 * 60_000), game("3", GameState.PRE, start = 90 * 60_000))
        assertEquals(listOf("1"), startingSoon(games, Follows(teams = listOf(mine)), now, 30).map { it.id })
        assertTrue("a followed league isn't an alert", startingSoon(games, Follows(leagues = listOf(League.NBA)), now, 30).isEmpty())
    }

    @Test fun gamesAfterMidnightBelongToTheNextDay() {
        val day = LocalDate.of(2026, 11, 26)
        val late = game("1", GameState.PRE, start = day.plusDays(1).atStartOfDay(utc).toInstant().toEpochMilli() + 3_600_000)
        val today = game("2", GameState.PRE, start = day.atStartOfDay(utc).toInstant().toEpochMilli() + 3_600_000)
        assertEquals(listOf("2"), onDay(listOf(late, today), day, utc).map { it.id })
    }

    @Test fun periodNames() {
        assertEquals("Q3", periodName(League.NBA, 3))
        assertEquals("OT", periodName(League.NBA, 5))
        assertEquals("H2", periodName(League.MCBB, 2))
        assertEquals("P2", periodName(League.NHL, 2))
        assertEquals("2nd Half", periodName(League.EPL, 2))
    }

    // ---- following

    @Test fun followsShowOnlyWhatYouFollow() {
        val g = game("1", GameState.PRE)
        assertFalse("nothing followed shows nothing", Follows().shows(g))
        assertTrue(Follows(teams = listOf(Team(League.NBA, "h1", "Home"))).shows(g))
        assertFalse("another league's team with the same id", Follows(teams = listOf(Team(League.NFL, "h1", "Home"))).shows(g))
        assertTrue("a followed league shows every game", Follows(leagues = listOf(League.NBA)).shows(g))
        assertFalse("but isn't yours (no alerts)", Follows(leagues = listOf(League.NBA)).mine(g))
        assertTrue("a player through their team", Follows(players = listOf(Player(League.NBA, "99", "Star", teamId = "a1"))).mine(g))
    }

    @Test fun playersInTheirOwnMatches() {
        val singles = Game("m", League.ATP, 0, GameState.PRE, "", sides = listOf(Side("100", "A"), Side("200", "B")))
        val doubles = Game("d", League.ATP, 0, GameState.PRE, "", sides = listOf(Side("100-300", "A / C"), Side("200-400", "B / D")))
        val p = Player(League.ATP, "300", "C")
        assertFalse(playerIn(p, singles))
        assertTrue("a doubles pair's id holds both", playerIn(p, doubles))
        assertFalse("another tour", playerIn(p.copy(league = League.WTA), doubles))
    }

    @Test fun leaguesToFetch() {
        val f = Follows(teams = listOf(Team(League.NFL, "1", "A"), Team(League.NFL, "2", "B")), players = listOf(Player(League.ATP, "9", "P")), leagues = listOf(League.EPL, League.NBA))
        assertEquals("each once, in the leagues' order", listOf(League.NFL, League.NBA, League.EPL, League.ATP), f.leagueSet())
        assertEquals(listOf(League.NFL, League.ATP), f.alertLeagues())
        assertTrue(monthFromSchedules(League.CFB) && !monthFromSchedules(League.NFL))
        assertEquals(listOf("1", "2"), f.scheduleTeams(League.NFL))
    }

    @Test fun calendarMarksAndTimeline() {
        val day = LocalDate.of(2026, 11, 26)
        fun at(d: LocalDate, h: Long) = d.atStartOfDay(utc).toInstant().toEpochMilli() + h * 3_600_000
        val games = listOf(game("1", GameState.PRE, start = at(day, 12)), game("2", GameState.PRE, start = at(day, 20)), game("3", GameState.FINAL, start = at(day.plusDays(1), 1)))
        assertEquals(mapOf(day to 2, day.plusDays(1) to 1), countByDay(games, utc))
        val timeline = byDay(games, utc, day.plusDays(5))
        assertEquals("by day, oldest first, today always there", listOf(day, day.plusDays(1), day.plusDays(5)), timeline.map { it.first })
        assertEquals(listOf("1", "2"), timeline[0].second.map { it.id })
        assertTrue(timeline.last().second.isEmpty())
    }

    @Test fun watchingAGame() {
        val now = 10_000_000_000L
        assertEquals(Watch.NOW, watch(game("1", GameState.LIVE), now))
        assertEquals(Watch.DONE, watch(game("1", GameState.FINAL), now))
        assertEquals("about to start", Watch.NOW, watch(game("1", GameState.PRE, start = now + 10 * 60_000), now))
        assertEquals("hours away: nothing runs for it", Watch.LATER, watch(game("1", GameState.PRE, start = now + 5 * 3_600_000), now))
        assertEquals("postponed", Watch.DONE, watch(game("1", GameState.PRE, start = now + 60_000).copy(detail = "Postponed"), now))
        assertEquals("an hour overdue and not started", Watch.DONE, watch(game("1", GameState.PRE, start = now - 61 * 60_000), now))
        assertEquals("a little late is still on", Watch.NOW, watch(game("1", GameState.PRE, start = now - 20 * 60_000), now))
    }

    @Test fun checkDaysTakeYesterdayOnlyWhileItWasOn() {
        val d = LocalDate.of(2026, 11, 26)
        assertEquals(listOf(d, d.plusDays(1)), checkDays(d, false))
        assertEquals(listOf(d, d.plusDays(1), d.minusDays(1)), checkDays(d, true))
    }
}
