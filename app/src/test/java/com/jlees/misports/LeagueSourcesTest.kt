package com.jlees.misports

import com.jlees.misports.league.*
import com.jlees.misports.sports.RosterGroup
import com.jlees.misports.sports.RosterPlayer
import org.junit.Assert.*
import org.junit.Test

/** Jolpica's and Sleeper's real (trimmed) answers, in test/resources: refresh them if their shapes drift. */
class LeagueSourcesTest {
    private fun fixture(name: String) = javaClass.getResource("/$name")!!.readText()

    @Test fun jolpicaStandingsAndWinners() {
        val drivers = parseDrivers(fixture("jolpica/drivers.json"))
        assertEquals(listOf("TEAM", "PTS", "WINS"), drivers.labels)
        assertTrue(drivers.rows.first().name.startsWith("1  "))
        assertTrue(drivers.title.startsWith("After round"))
        assertEquals(listOf("PTS", "WINS"), parseConstructors(fixture("jolpica/constructors.json")).labels)
        val winners = parseWinners(fixture("jolpica/winners.json"))
        assertTrue("latest race first", winners.rows.first().name.startsWith("R2"))
        assertFalse(winners.rows.any { it.name.contains("Grand Prix") })
        val result = parseResult(fixture("jolpica/result.json"))!!
        assertEquals("P1", result.lines.first().first)
        assertTrue(result.lines.first().second.endsWith("pts"))
    }

    @Test fun sleeperKeepsPlayersWithAnEspnId() {
        val players = parsePlayers(fixture("sleeper/players.json").byteInputStream())
        assertEquals(6, players.size)
        val p = players.getValue("16802")
        assertEquals("LOLB", p.depthPosition)
        assertEquals(1, p.depthOrder)
    }

    @Test fun depthChartLinesUpWithTheRosterById() {
        val sleeper = parsePlayers(fixture("sleeper/players.json").byteInputStream())
        val roster = listOf(RosterGroup("Defense", listOf(RosterPlayer("16802", "DeMarcus Lawrence", "0", "DE", null, ""), RosterPlayer("999", "Not In Sleeper", "1", "S", null, ""))))
        val chart = depthChart(roster, sleeper)
        assertEquals(listOf("LOLB"), chart.map { it.title })
        assertEquals("LOLB1", chart.single().players.single().line)
    }
}
