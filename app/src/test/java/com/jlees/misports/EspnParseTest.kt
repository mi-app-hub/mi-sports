package com.jlees.misports

import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test

/** Reads real (trimmed) ESPN answers saved in test/resources/espn: if ESPN's shapes drift, refresh them and fix the parser. */
class EspnParseTest {
    private fun fixture(name: String) = javaClass.getResource("/espn/$name")!!.readText()

    @Test fun nflScoreboard() {
        val games = parseScoreboard(fixture("nfl_scoreboard.json"), League.NFL)
        assertEquals(16, games.size)
        val live = games.first { it.state == GameState.LIVE }
        assertEquals(2, live.sides.size)
        assertTrue(live.home!!.home && !live.away!!.home)
        assertNotNull(live.home!!.logo)
        assertNotNull(live.away!!.score)
        val pre = games.first { it.state == GameState.PRE && it.odds != null }
        assertTrue(pre.odds!!.contains("O/U"))
        assertTrue("minus sign", pre.odds!!.contains("−"))
        assertTrue(games.all { it.start > 0 })
        assertTrue(games.filter { it.state != GameState.PRE }.all { it.odds == null })
    }

    @Test fun golfIsOneLeaderboardInPlaceOrder() {
        val g = parseScoreboard(fixture("golf_scoreboard.json"), League.PGA).single()
        assertTrue(g.sides.size > 50)
        assertEquals("1", g.sides.first().place)
        assertEquals("-20", g.sides.first().score)
        assertTrue(g.sides.all { it.sets.isEmpty() })
    }

    @Test fun tennisMatchesHaveSetsAndTheirEvent() {
        val games = parseScoreboard(fixture("tennis_scoreboard.json"), League.ATP)
        assertTrue(games.size > 1)
        val m = games.first()
        assertEquals(2, m.sides.size)
        assertTrue(m.sides.any { it.sets.isNotEmpty() })
        assertTrue(m.title!!.startsWith("Nitto ATP Finals"))
        assertTrue("tiebreak shown small", m.sides.flatMap { it.sets }.any { s -> s.any { it in "⁰¹²³⁴⁵⁶⁷⁸⁹" } })
    }

    @Test fun ufcBoutsAreGames() {
        val games = parseScoreboard(fixture("ufc_scoreboard.json"), League.UFC)
        assertEquals(14, games.size)
        assertTrue(games.all { it.sides.size == 2 })
        assertEquals("21-5-0", games.flatMap { it.sides }.first { it.name.startsWith("Mateusz") }.record)
    }

    @Test fun f1WeekendPicksTheNextSession() {
        val g = parseScoreboard(fixture("f1_scoreboard.json"), League.F1).single()
        assertTrue(g.title!!.contains("Grand Prix"))
        assertEquals(GameState.PRE, g.state)
    }

    @Test fun soccerScoreboardHasRecordsAndLogos() {
        val g = parseScoreboard(fixture("epl_scoreboard.json"), League.EPL).first()
        assertTrue(g.sides.all { it.logo != null && it.abbrev.isNotEmpty() })
    }

    @Test fun nflSummary() {
        val d = parseSummary(fixture("nfl_summary.json"), League.NFL)!!
        assertEquals(2, d.box.size)
        assertTrue(d.box[0].second.any { it.title == "Passing" && it.rows.isNotEmpty() })
        assertTrue(d.teamStats.any { it.first == "1st Downs" })
        assertTrue(d.plays.isNotEmpty())
        assertTrue(d.leaders.isNotEmpty())
        assertNotNull(d.odds)
        assertTrue(d.odds!!.line!!.contains("−"))
        assertTrue(d.winChance.isNotEmpty() && d.winChance.all { it in 0f..1f })
    }

    @Test fun soccerSummaryUsesLineupsAndKeyEvents() {
        val d = parseSummary(fixture("soccer_summary.json"), League.EPL)!!
        assertEquals(2, d.box.size)
        assertEquals("Lineup", d.box[0].second.single().title)
        assertTrue(d.plays.isNotEmpty())
    }

    @Test fun standings() {
        val groups = parseStandings(fixture("nba_standings.json"), League.NBA)
        assertEquals(listOf("Eastern Conference", "Western Conference"), groups.map { it.title })
        assertEquals(15, groups[0].rows.size)
        assertTrue(groups[0].labels.containsAll(listOf("W", "L", "PCT", "GB")))
        assertTrue(groups[0].rows.all { it.values.size == groups[0].labels.size })
    }

    @Test fun teamPage() {
        assertEquals("1st in Pacific Division", parseTeamInfo(fixture("team.json"), League.NBA)!!.standing)
        val sched = parseSchedule(fixture("nba_schedule.json"), League.NBA)
        assertEquals(4, sched.size)
        assertTrue("scores from {value, displayValue}", sched.first().sides.all { it.score != null })
        val nba = parseRoster(fixture("nba_roster.json"))
        assertTrue(nba.isNotEmpty() && nba.all { g -> g.players.all { it.id.isNotEmpty() } })
        assertTrue("positions in full", nba.map { it.title }.containsAll(listOf("Guards", "Forwards")))
        assertEquals(listOf("Offense", "Defense", "Special Teams", "Injured Reserve", "Practice Squad"), parseRoster(fixture("nfl_roster.json")).map { it.title })
        assertTrue(parseTeamStats(fixture("team_stats.json")).any { it.first == "Rebounds Per Game" })
        parseInjuries(fixture("nba_injuries.json"), "13").forEach { assertTrue(it.name.isNotEmpty()) }
    }

    @Test fun playerPage() {
        val bio = parseAthlete(fixture("athlete.json"), League.NBA)!!
        assertEquals("LeBron James", bio.name)
        assertTrue(bio.facts.any { it.first == "Height" })
        assertTrue(bio.season.isNotEmpty())
        val (season, news) = parseOverview(fixture("overview.json"))
        assertEquals("GP", season!!.labels.first())
        assertTrue(news.isNotEmpty())
        val log = parseGameLog(fixture("gamelog.json"))!!
        assertTrue(log.rows.first().name.contains("MIA"))
        assertTrue(log.rows.all { it.values.size == log.labels.size })
        assertTrue(parseCareer(fixture("career.json")).first().rows.isNotEmpty())
    }

    @Test fun search() {
        val hits = parseSearch(fixture("search.json"))
        val lebron = hits.first() as Found.PlayerHit
        assertEquals("1966", lebron.id)
        assertEquals(League.NBA, lebron.league)
    }

    @Test fun brokenTextIsNothingNotACrash() {
        assertTrue(parseScoreboard("not json", League.NBA).isEmpty())
        assertNull(parseSummary("{}", League.NBA))
        assertTrue(parseStandings("[]", League.NBA).isEmpty())
    }

    @Test fun repeatedItemsComeOnce() {
        val a = """{"headline":"Same","links":{"web":{"href":"https://x/1"}}}"""
        assertEquals("a story repeated across feeds is one row", 1, parseNews("""{"articles":[$a,$a]}""").size)
        val d = parseSummary(fixture("nfl_summary.json"), League.NFL)!!
        assertEquals("plays have unique ids (list keys)", d.plays.size, d.plays.map { it.id }.toSet().size)
        val hits = parseSearch(fixture("search.json"))
        assertEquals(hits.size, hits.map { it.key }.toSet().size)
    }
}
