package com.jlees.misports

import com.jlees.misports.league.Milb
import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test

/** The minor leagues from MLB's Stats API, read from real trimmed answers (test/resources/milb). */
class MilbTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("milb/$name")!!.readText()

    @Test fun aDaysGames() {
        val games = Milb.parseSchedule(fixture("schedule.json"), League.AAA)
        assertEquals(3, games.size)
        val g = games.first()
        assertEquals("815655", g.id)
        assertEquals(GameState.FINAL, g.state)
        assertEquals("Final", g.status)
        val (away, home) = g.away!! to g.home!!
        assertEquals("Worcester Red Sox", away.name); assertEquals("Red Sox", away.short); assertEquals("WOR", away.abbrev)
        assertEquals("6", away.score); assertTrue(away.winner); assertFalse(home.winner); assertTrue(home.home)
        assertEquals("39-40", away.record)
        assertEquals(9, away.periods.size) // the line score, inning by inning
        assertTrue(away.logo!!.endsWith("/533/spots/128")) // a PNG, not the SVG the Stats API names
        assertEquals("NBT Bank Stadium", g.venue)
    }

    @Test fun aGamesPage() {
        val game = Milb.parseSchedule(fixture("schedule.json"), League.AAA).first()
        val d = Milb.parseGameDetail(game, fixture("boxscore.json"), fixture("playbyplay.json"))
        assertEquals(2, d.box.size)
        val (side, tables) = d.box.first()
        assertEquals("Worcester Red Sox", side)
        assertEquals(listOf("Batting", "Pitching"), tables.map { it.title })
        assertTrue(tables[0].rows.first().name.startsWith("Braiden Ward"))
        assertEquals("685274", tables[0].rows.first().playerId) // a row opens the player
        assertTrue(d.plays.isNotEmpty() && d.plays.any { it.scoring && it.score != null })
        assertTrue(d.plays.first().time.startsWith("Bot") || d.plays.first().time.startsWith("Top"))
        assertTrue(d.teamStats.any { it.first == "Hits" })
    }

    @Test fun teamsStandingsAndRoster() {
        val teams = Milb.parseTeams(fixture("teams.json"), League.AAA)
        assertTrue(teams.isNotEmpty() && teams.all { it.logo != null && it.league == League.AAA })
        assertTrue(Milb.leagueIds(fixture("teams.json")).isNotEmpty())
        val all = Milb.parseTeams(fixture("teams.json"), League.AAA)
        val st = Milb.parseStandings(fixture("standings.json"), null, all)
        assertTrue(st.all { it.labels == listOf("W", "L", "PCT", "GB", "STRK") })
        val roster = Milb.parseRoster(fixture("roster.json"))
        assertTrue(roster.isNotEmpty() && roster.first().title == "Pitchers")
        assertTrue(roster.flatMap { it.players }.all { it.photo != null })
    }

    @Test fun aPlayer() {
        val bio = Milb.parseAthlete(fixture("person.json"), fixture("career.json"), League.AAA)!!
        assertEquals("Braiden Ward", bio.name)
        assertEquals(League.AAA, bio.league) // the level of his latest minor league team, not his winter league's
        assertEquals("533", bio.team?.id)
        assertTrue(bio.facts.any { it.first == "Bats/Throws" && it.second == "L/R" })
        val log = Milb.parseGameLog(fixture("gamelog.json"), "hitting")!!
        assertEquals("815556", log.rows.last().playerId) // oldest last; a row opens its game
        assertTrue(log.rows.last().name.contains("vs"))
        val career = Milb.parseCareer(fixture("career.json"), "hitting")!!
        assertTrue(career.rows.first().name.startsWith("2026")) // newest first
        assertEquals("Level", career.labels.first())
        assertEquals("AAA", career.rows.first().values.first())
        // the season and team: its short name when the answer has it, else the name's last word (this fixture has none)
        assertEquals("2026 Sox", career.rows.first().name)
        assertFalse(Milb.isPitcher(fixture("person.json")))
    }

    @Test fun searchKeepsOnlyMinorLeaguers() {
        // a player whose current team is a minor league one is found at its level; one on an MLB team is left to ESPN
        val found = Milb.parsePeopleSearch(fixture("search.json"), mapOf("533" to League.AAA))
        assertTrue(found.all { it.league == League.AAA })
        assertTrue(Milb.parsePeopleSearch(fixture("search.json"), emptyMap()).isEmpty())
    }
}
