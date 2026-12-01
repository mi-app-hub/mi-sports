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

    @Test fun dayWordsFollowTheBrand() {
        val today = LocalDate.of(2026, 11, 26) // a Thursday
        assertEquals("Today", dayHeading(today, today))
        assertEquals("Yesterday", dayHeading(today.minusDays(1), today))
        assertEquals("Tomorrow", dayHeading(today.plusDays(1), today))
        // headings: the weekday and the date in full
        assertEquals("Saturday, November 28", dayHeading(today.plusDays(2), today, Locale.US))
        assertEquals("Friday, January 1, 2027", dayHeading(LocalDate.of(2027, 1, 1), today, Locale.US))
        // in a line: the weekday within a week, else the short date
        assertEquals("Saturday", shortDay(today.plusDays(2), today, Locale.US))
        assertEquals("Monday", shortDay(today.minusDays(3), today, Locale.US))
        assertEquals("Dec 12", shortDay(LocalDate.of(2026, 12, 12), today, Locale.US))
        assertEquals("Jan 1, 2027", shortDay(LocalDate.of(2027, 1, 1), today, Locale.US))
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

    @Test fun aMonthFetchedOfflineIsntEmpty() {
        val a = game("1", GameState.FINAL); val b = game("2", GameState.FINAL)
        // offline: nothing at all, so what's held stays (not saved as a month with no games, fresh for a day)
        assertNull(monthResult(listOf(null, null)))
        // one league failed: what came back is kept
        assertEquals(listOf(a), monthResult(listOf(listOf(a), null)))
        // a month with no games is a real answer, not a failure
        assertEquals(listOf(a, b), monthResult(listOf(listOf(a), listOf(b))))
        assertEquals(emptyList<Game>(), monthResult(listOf(emptyList())))
    }

    @Test fun lineScores() {
        fun g(l: League, state: GameState, a: Pair<String, List<String>>, h: Pair<String, List<String>>) = Game("1", l, 0, state, "", "",
            listOf(Side("a", "Away", score = a.first, periods = a.second), Side("h", "Home", score = h.first, home = true, periods = h.second)))
        // a football game under way: the quarters so far, adding up to each score
        val nfl = lineScore(g(League.NFL, GameState.LIVE, "28" to listOf("14", "14", "0"), "10" to listOf("0", "10", "0")))!!
        assertEquals(listOf("Q1", "Q2", "Q3"), nfl.labels)
        assertEquals(listOf("14", "14", "0"), nfl.rows[0].second)
        // overtime is labelled, and its column stays when someone scored in it
        assertEquals(listOf("Q1", "Q2", "Q3", "Q4", "OT"), lineScore(g(League.NBA, GameState.FINAL, "110" to listOf("25", "25", "25", "25", "10"), "105" to listOf("25", "25", "25", "25", "5")))!!.labels)
        // rugby league's unused extra-time slots go; rugby union's "periods" are running totals (0, 40 for a 40): no table
        assertEquals(listOf("H1", "H2"), lineScore(g(League.NRL, GameState.FINAL, "19" to listOf("6", "13", "0", "0"), "18" to listOf("12", "6", "0", "0")))!!.labels)
        assertNull(lineScore(g(League.PREMRUGBY, GameState.FINAL, "40" to listOf("0", "40", "0", "0"), "34" to listOf("0", "34", "0", "0"))))
        // volleyball: each set's points, though the score is sets won
        val vb = lineScore(g(League.WCVB, GameState.FINAL, "3" to listOf("25", "25", "25"), "0" to listOf("12", "11", "16")))!!
        assertEquals(listOf("S1", "S2", "S3"), vb.labels)
        // hockey: P1-P3, then OT
        assertEquals(listOf("P1", "P2", "P3", "OT"), lineScore(g(League.NHL, GameState.FINAL, "3" to listOf("1", "1", "0", "1"), "2" to listOf("0", "2", "0", "0")))!!.labels)
        assertEquals(listOf("28", "10"), nfl.totals)
        // tennis: each set's games (a tiebreak's points kept), the sets each has won as the total; a set under way isn't won yet
        val t = Game("1", League.ATP, 0, GameState.LIVE, "", "", listOf(Side("a", "Alcaraz", sets = listOf("6", "6⁵", "3")), Side("b", "Sinner", sets = listOf("4", "7⁷", "2"))))
        val tl = lineScore(t)!!
        assertEquals(listOf("1", "2", "3"), tl.labels)
        assertEquals(listOf("1", "1"), tl.totals)
        assertEquals(listOf("6", "6⁵", "3"), tl.rows[0].second)
        // nothing before it starts, or with no periods
        assertNull(lineScore(g(League.NFL, GameState.PRE, "0" to emptyList(), "0" to emptyList())))
        assertNull(lineScore(g(League.EPL, GameState.FINAL, "1" to emptyList(), "1" to emptyList())))
    }

    @Test fun gameKeysLeague() {
        assertEquals(League.NFL, leagueOfKey("NFL:401772"))
        // a league this version doesn't know (a saved pin from another version) is skipped, not a crash
        assertNull(leagueOfKey("CRICKET:1"))
        assertNull(leagueOfKey(""))
    }

    @Test fun updatedGoesByWhatCanStillChange() {
        val now = 1_000_000_000L
        // a finished day fetched long ago doesn't make the live scores look stale
        val over = Scoreboard(League.NHL, "20261129", listOf(game("1", GameState.FINAL)), now - 24 * 60_000)
        val live = Scoreboard(League.NFL, "20261129", listOf(game("2", GameState.LIVE)), now - 10_000)
        assertEquals(now - 10_000, shownFetchedAt(listOf(over, live), now))
        // all over: the oldest
        assertEquals(now - 24 * 60_000, shownFetchedAt(listOf(over, over.copy(fetchedAt = now)), now))
        assertNull(shownFetchedAt(emptyList(), now))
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
        assertEquals("2nd Half", periodName(League.SIXNATIONS, 2))
        assertEquals("1st Half", periodName(League.NRL, 1))
        assertEquals("Q4", periodName(League.AFL, 4))
        assertEquals("OT", periodName(League.NLL, 5))
        assertEquals("Q3", periodName(League.WCFH, 3))
        assertEquals("Set 5", periodName(League.WCVB, 5))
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
        // a busy month of college baseball or volleyball passes ESPN's 1,000-game cap; college hockey stays under it
        assertTrue(monthFromSchedules(League.CBASE) && monthFromSchedules(League.WCVB) && !monthFromSchedules(League.MCHOCKEY))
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

    @Test fun freshScoresWinOverTheMonthsCopy() {
        val old = game("1", GameState.PRE, start = 10)
        val live = game("1", GameState.LIVE, start = 10, a = "3")
        val other = game("2", GameState.FINAL, start = 5)
        val merged = freshest(listOf(live), listOf(old, other))
        assertEquals(listOf("2", "1"), merged.map { it.id })
        assertEquals(GameState.LIVE, merged.last().state)
    }

    @Test fun calendarLiveDotsComeFromFreshScores() {
        val now = 1_764_000_000_000L // a day in UTC
        val day = java.time.Instant.ofEpochMilli(now).atZone(utc).toLocalDate()
        val monthCopy = game("1", GameState.PRE, start = now)
        val fresh = game("1", GameState.LIVE, start = now)
        assertEquals("the month's hour-old copy alone shows nothing live", emptySet<LocalDate>(), daysOnNow(listOf(monthCopy), utc))
        assertEquals(setOf(day), daysOnNow(freshest(listOf(fresh), listOf(monthCopy)), utc))
    }

    @Test fun backgroundCheckFetchesWidgetLeaguesFollowedOrNot() {
        val f = Follows(teams = listOf(Team(League.NBA, "1", "Mine")), leagues = listOf(League.NFL))
        assertEquals("alerts only: your teams' and players' leagues", listOf(League.NBA), checkLeagues(f, false, listOf(League.EPL)))
        assertEquals(listOf(League.NFL, League.NBA, League.EPL), checkLeagues(f, true, listOf(League.EPL, League.NBA)))
    }

    @Test fun refreshFetchesOnlyMonthsThatCanStillChange() {
        val today = LocalDate.of(2026, 11, 28)
        val ym = { y: Int, m: Int -> java.time.YearMonth.of(y, m) }
        // scrolled back two years: only this month and the one ahead come again (not 25 months of finished games)
        assertEquals(listOf(ym(2026, 11), ym(2026, 12)), monthsToRefresh(ym(2024, 11), ym(2026, 12), today))
        // a range all in the past: nothing to fetch again
        assertEquals(emptyList<java.time.YearMonth>(), monthsToRefresh(ym(2025, 1), ym(2025, 6), today))
        // a range all ahead: every month of it
        assertEquals(listOf(ym(2027, 1), ym(2027, 2)), monthsToRefresh(ym(2027, 1), ym(2027, 2), today))
    }

    @Test fun teamStatBars() {
        assertEquals(1880.0, statValue("31:20")!!, 0.0)
        assertEquals(45.5, statValue("45.5%")!!, 0.0)
        assertEquals(4.0, statValue("4-12")!!, 0.0)
        assertNull(statValue("--"))
        assertEquals(0.25f, statShare("10", "30")!!, 0.001f)
        assertEquals(0.5f, statShare("0", "0")!!, 0.001f)
        assertNull(statShare("--", "3"))
    }

    @Test fun barColoursShowOnThePageAndTellTheSidesApart() {
        val cowboys = Side("6", "Cowboys", color = "002a5c", altColor = "b0b7bc")
        val eagles = Side("21", "Eagles", color = "06424d", altColor = "000000")
        // dark mode: the Cowboys' navy is too dark to show, so their silver; the Eagles' green shows
        assertEquals("b0b7bc" to "06424d", barColors(cowboys, eagles, dark = true).let { it.first to it.second })
        // light mode: navy and midnight green are too alike to tell apart, so the Eagles take their black
        assertEquals("002a5c" to "000000", barColors(cowboys, eagles, dark = false))
        // two teams in alike reds: the home side takes its other colour
        val a = Side("1", "A", color = "c8102e"); val b = Side("2", "B", color = "ce1126", altColor = "ffd100")
        assertEquals("c8102e" to "ffd100", barColors(a, b, dark = true))
        assertEquals(null to null, barColors(Side("1", "A"), null, dark = true))
    }

    @Test fun footballFieldMarks() {
        // the away side (going right) at the opponent's 35, 2nd & 7: the ball at 65, the line to gain at 72
        assertEquals(FieldMarks(65f, 72f, true), fieldMarks(FieldSpot("21", 35, 2, 7, ""), "21", "6"))
        // the home side (going left) on its own 20, 1st & 10
        assertEquals(FieldMarks(80f, 70f, false), fieldMarks(FieldSpot("6", 80, 1, 10, ""), "21", "6"))
        // goal to go: no line to gain
        assertEquals(FieldMarks(97f, null, true), fieldMarks(FieldSpot("21", 3, 1, 3, ""), "21", "6"))
        assertNull(fieldMarks(FieldSpot("99", 50, 1, 10, ""), "21", "6"))
    }

    @Test fun statusSaysTheDayWhenItIsntToday() {
        val today = LocalDate.of(2026, 11, 26)
        fun at(d: LocalDate, hour: Int) = d.atTime(hour, 30).atZone(utc).toInstant().toEpochMilli()
        val tomorrow = game("1", GameState.PRE, start = at(today.plusDays(1), 19))
        assertEquals("Tomorrow · 7:30 PM", statusWithDay(tomorrow, utc, false, today, Locale.US))
        assertEquals("Saturday · 7:30 PM", statusWithDay(tomorrow.copy(start = at(today.plusDays(2), 19)), utc, false, today, Locale.US))
        assertEquals("7:30 PM", statusWithDay(tomorrow.copy(start = at(today, 19)), utc, false, today, Locale.US))
        assertEquals("Final · Yesterday", statusWithDay(game("2", GameState.FINAL, start = at(today.minusDays(1), 19), status = "Final"), utc, false, today, Locale.US))
        assertEquals("Q3 4:12", statusWithDay(game("3", GameState.LIVE, start = at(today.minusDays(1), 23), status = "Q3 4:12"), utc, false, today, Locale.US))
    }

    @Test fun pinnedThingsGamesComeUpByThemselves() {
        val bills = Team(League.NFL, "2", "Bills")
        val pins = Follows(teams = listOf(bills))
        val billsGame = Game("9", League.NFL, 0, GameState.LIVE, "Q1", sides = listOf(Side("2", "Bills"), Side("12", "Chiefs")))
        assertTrue(pinnedByItself(billsGame, Follows(), pins, liveNotification = false))
        assertFalse(pinnedByItself(billsGame, Follows(teams = listOf(bills)), Follows(), liveNotification = false))
        assertTrue(pinnedByItself(billsGame, Follows(teams = listOf(bills)), Follows(), liveNotification = true))
        // the background check looks at a pinned league even with nothing followed in it
        assertEquals(listOf(League.EPL), checkLeagues(Follows(), false, emptyList(), Follows(leagues = listOf(League.EPL))))
    }

    @Test fun whatPinsAGame() {
        val bills = Team(League.NFL, "2", "Buffalo Bills", "Bills", "BUF")
        val g = Game("9", League.NFL, 0, GameState.PRE, "", sides = listOf(Side("2", "Buffalo Bills"), Side("12", "Kansas City Chiefs")))
        assertEquals("Every Bills game is pinned", pinReason(g, Follows(), Follows(teams = listOf(bills)), false))
        assertEquals("Every NFL game is pinned", pinReason(g, Follows(), Follows(leagues = listOf(League.NFL)), false))
        assertEquals("Live Notification pins your games", pinReason(g, Follows(teams = listOf(bills)), Follows(), true))
        assertNull(pinReason(g, Follows(teams = listOf(bills)), Follows(), false))
    }

    @Test fun unpinnedGamesAreHonouredForADay() {
        val now = 1_000_000_000_000L
        val list = listOf("old" to now - 25 * 3_600_000L, "recent" to now - 3_600_000L)
        assertEquals(listOf("recent"), keptUnpinned(list, now) { it.second }.map { it.first })
    }
}
