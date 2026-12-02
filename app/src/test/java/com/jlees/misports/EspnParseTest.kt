package com.jlees.misports

import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test

/** Reads real (trimmed) ESPN answers saved in test/resources/espn: if ESPN's shapes drift, refresh them and fix the parser. */
class EspnParseTest {
    private fun fixture(name: String) = javaClass.getResource("/espn/$name")!!.readText()

    @Test fun aPhotoWhereTheAnswerLeavesItOut() {
        // ESPN's tennis profiles name no headshot, though search shows one at its usual place
        assertEquals("https://a.espncdn.com/i/headshots/tennis/players/full/3623.png", headshotUrl(League.ATP, "3623"))
        assertEquals("https://a.espncdn.com/i/headshots/nba/players/full/5041939.png", headshotUrl(League.NBA, "5041939"))
        assertEquals("https://a.espncdn.com/i/headshots/college-football/players/full/4870906.png", headshotUrl(League.CFB, "4870906"))
        assertEquals("https://a.espncdn.com/i/headshots/rpm/players/full/4665.png", headshotUrl(League.F1, "4665"))
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/45843.png", headshotUrl(League.EPL, "45843"))
        val bio = parseAthlete("""{"athlete":{"id":"3623","displayName":"Jannik Sinner"}}""", League.ATP)!!
        assertEquals(headshotUrl(League.ATP, "3623"), bio.photo)
    }

    @Test fun aMonthReadAsItArrives() {
        // a month's scoreboard is read from the stream (no string of it all first): the same games as from the text
        val text = fixture("nfl_scoreboard.json")
        val streamed = parseScoreboard(parseJson(text.byteInputStream()), League.NFL)
        assertEquals(parseScoreboard(text, League.NFL).map { it.key }, streamed.map { it.key })
        assertTrue(streamed.isNotEmpty())
        assertTrue(parseScoreboard(parseJson("not json".byteInputStream()), League.NFL).isEmpty())
    }

    @Test fun basketballShotsOnTheCourt() {
        val d = parseSummary(fixture("nba_summary.json"), League.NBA)!!
        val home = d.game.home!!.id; val away = d.game.away!!.id
        // every shot from the field, as the box score has them: Miami (away) 42 of 81, 14-31 from three; Cleveland 43 of 87, 12-31
        fun of(id: String) = d.court.filter { it.teamId == id }
        assertEquals(81, of(away).size); assertEquals(42, of(away).count { it.made }); assertEquals(31, of(away).count { it.three })
        assertEquals(87, of(home).size); assertEquals(43, of(home).count { it.made }); assertEquals(31, of(home).count { it.three })
        // each side at the basket it attacks: the away side's on the left half, the home side's on the right
        assertTrue(of(away).all { it.along < 47f } && of(home).all { it.along > 47f })
        assertTrue(d.court.all { it.across in 0f..50f })
    }

    @Test fun soccerShotsOnThePitch() {
        val d = parseSummary(fixture("epl_commentary_summary.json"), League.EPL)!!
        val home = d.game.home!!.id // Everton, 1-1 with Liverpool: Liverpool's goal, and an own goal (left out)
        assertEquals(35, d.pitch.size) // the box score's 14 + 21 shots
        assertEquals(14, d.pitch.count { it.teamId == home })
        assertEquals(1, d.pitch.count { it.end == ShotEnd.GOAL })
        // on target: 3 (the box score's 4 counts Liverpool's own goal as Everton's; left out here)
        assertEquals(3, d.pitch.count { it.teamId == home && it.end != ShotEnd.OFF_TARGET })
        // turned to the goal each side attacks: nearly all of the home side's in the right half, the away side's in the left
        assertTrue(d.pitch.filter { it.teamId == home }.count { it.x > 50f } >= 13)
        assertTrue(d.pitch.filter { it.teamId != home }.count { it.x < 50f } >= 20)
    }

    @Test fun aRugbyTeamsSeasonFromTheScoreboard() {
        // ESPN's rugby team schedules fail on its side: the season comes from the league's year scoreboard instead
        val games = parseScoreboard(fixture("rugby_season.json"), League.SIXNATIONS)
        assertEquals(15, games.size)
        val england = teamSeason(games + games, "1")
        assertEquals(5, england.size) // each side plays the other five, each game once however often it's listed
        assertTrue(england.all { g -> g.sides.any { it.name == "England" } })
        assertEquals(england.sortedBy { it.start }, england)
        assertTrue(games.all { it.sides.size == 2 && it.state == GameState.FINAL })
    }

    @Test fun hockeyShotsOnTheRink() {
        val d = parseSummary(fixture("nhl_summary.json"), League.NHL)!!
        val home = d.game.home!!.id
        assertTrue(d.rink.size > 20)
        // every goal is there: as many as the final score
        assertEquals(d.game.sides.sumOf { it.score!!.toInt() }, d.rink.count { it.goal })
        // each side's shots at the end it attacks, though teams switch ends every period (the raw x says only which end
        // that period): the home side's to the right, the away side's to the left
        assertTrue(d.rink.all { if (it.teamId == home) it.x >= 0 else it.x <= 0 })
        // turned round with the rink: the home side's 2nd-period goal, at (-67, -9) as ESPN has it, is at (67, 9); its
        // 1st-period one, already at the right end, stays at (83, 12)
        assertTrue(d.rink.any { it.goal && it.x == 67f && it.y == 9f })
        assertTrue(d.rink.any { it.goal && it.x == 83f && it.y == 12f })
        // no rink for other sports
        assertTrue(parseSummary(fixture("nfl_summary.json"), League.NFL)!!.rink.isEmpty())
    }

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
        // ESPN sends a conference worst first (Milwaukee, 2-17, at the top): the table is by seed
        val pct = groups[0].labels.indexOf("PCT")
        val pcts = groups[0].rows.map { it.values[pct].toDouble() }
        assertEquals(pcts.sortedDescending(), pcts)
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
        // the fixture has a play that ESPN starts with a space (" (Shotgun) J.Milton sacked…"): read without it
        assertTrue(d.plays.any { it.text.startsWith("(Shotgun) J.Milton sacked") })
        assertTrue(d.plays.none { it.text.first().isWhitespace() })
        val hits = parseSearch(fixture("search.json"))
        assertEquals(hits.size, hits.map { it.key }.toSet().size)
    }

    @Test fun gamePagesHaveTeamColoursAndFullNames() {
        val d = parseSummary(fixture("nfl_summary.json"), League.NFL)!!
        assertEquals("002a5c", d.game.home!!.color)
        assertEquals("b0b7bc", d.game.home!!.altColor)
        // leaders and box scores by full name ("Jalen Hurts"), not ESPN's short one ("J. Hurts")
        assertTrue(d.leaders.all { !Regex("""^[A-Z]\. """).containsMatchIn(it.name) })
        assertTrue(d.box.flatMap { it.second }.flatMap { it.rows }.none { Regex("""^[A-Z]\. """).containsMatchIn(it.name) })
    }

    @Test fun liveFootballSpotComesFromWhereTheLastPlayEnded() {
        val text = """{"header":{"id":"1","competitions":[{"id":"1","status":{"type":{"state":"in"}},"competitors":[
            {"id":"21","homeAway":"away","team":{"id":"21","displayName":"Philadelphia Eagles","abbreviation":"PHI"}},
            {"id":"6","homeAway":"home","team":{"id":"6","displayName":"Dallas Cowboys","abbreviation":"DAL"}}]}]},
            "drives":{"current":{"plays":[{"id":"9","text":"Pass complete","end":{"team":{"id":"21"},"yardsToEndzone":35,"down":2,"distance":7,"downDistanceText":"2nd & 7 at DAL 35"}}]}}}"""
        val spot = parseSummary(text, League.NFL)!!.spot!!
        assertEquals("21", spot.teamId)
        assertEquals(35, spot.yardsToEndzone)
        assertEquals("2nd & 7 at DAL 35", spot.text)
        // over: no spot
        assertNull(parseSummary(text.replace("\"state\":\"in\"", "\"state\":\"post\""), League.NFL)!!.spot)
    }

    @Test fun liveBaseballDiamond() {
        val d = diamondOf(parseJson("""{"balls":2,"strikes":1,"outs":2,"onFirst":true,"onThird":true}"""))!!
        assertEquals(Diamond(first = true, second = false, third = true, balls = 2, strikes = 1, outs = 2), d)
        assertNull(diamondOf(parseJson("""{"lastPlay":{"text":"x"}}""")))
    }

    @Test fun teamStatsEachOnceThoughEspnRepeatsSome() {
        // this game lists "Interceptions thrown" twice; two rows with one key crashed the list as it scrolled
        val stats = parseSummary(fixture("nfl_summary.json"), League.NFL)!!.teamStats
        assertEquals(stats.size, stats.map { it.first }.toSet().size)
        assertTrue(stats.any { it.first == "Interceptions thrown" })
    }

    @Test fun tennisPlayersCareerAndTournaments() {
        fun stats(w: Int, l: Int, t: Int, prize: Long) = """{"splits":{"categories":[{"stats":[
            {"name":"singlesWon","value":$w},{"name":"singlesLost","value":$l},{"name":"singlesTitles","value":$t},
            {"name":"doublesTitles","value":0},{"name":"prize","value":$prize}]}]}}"""
        val t = parseTennisCareer(listOf("2026" to stats(44, 3, 6, 11607775), "Career" to stats(365, 89, 30, 70675661)))!!
        assertEquals(listOf("W", "L", "Titles", "Prize"), t.labels)
        assertEquals(listOf("2026", "Career"), t.rows.map { it.name })
        assertEquals(listOf("365", "89", "30", "$70.7M"), t.rows[1].values)
        assertEquals(listOf("$850K", "$900"), listOf(money(850_000.0), money(900.0)))
        // no stats at all (a player ESPN keeps none for): no table
        assertEquals(null, parseTennisCareer(listOf("Career" to """{"splits":{"categories":[]}}""")))
        // the event log: each tournament once, newest first, as listed
        val ref = { e: String, c: Int -> """{"event":{"${'$'}ref":"http://sports.core.api.espn.com/v2/sports/tennis/leagues/atp/events/$e?lang=en"},"competition":{"${'$'}ref":"x/$c"}}""" }
        val log = """{"events":{"items":[${ref("188-2026", 1)},${ref("188-2026", 2)},${ref("172-2026", 3)}]}}"""
        assertEquals(listOf("188-2026", "172-2026"), parseEventLog(log))
    }

    @Test fun aTennisPlayerShowsTheirPhotoWithTheirFlagBehindIt() {
        val sb = """{"events":[{"id":"e","name":"Wimbledon","competitions":[{"id":"m1","date":"2026-07-12T13:00Z","status":{"type":{"state":"post"}},
            "competitors":[{"id":"3623","type":"athlete","athlete":{"displayName":"Jannik Sinner","flag":{"href":"https://a.espncdn.com/flags/ita.png"}}},
                           {"id":"2874","type":"athlete","athlete":{"displayName":"Alexander Zverev"}}]}]}]}"""
        val g = parseScoreboard(sb, League.ATP).single()
        assertEquals("https://a.espncdn.com/i/headshots/tennis/players/full/3623.png\nhttps://a.espncdn.com/flags/ita.png", g.sides[0].logo)
        assertEquals("https://a.espncdn.com/i/headshots/tennis/players/full/2874.png", g.sides[1].logo) // no flag: the photo alone
    }
}
