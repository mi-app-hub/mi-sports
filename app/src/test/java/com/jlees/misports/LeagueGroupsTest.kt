package com.jlees.misports

import com.jlees.misports.sports.League
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeagueGroupsTest {
    @Test fun everyLeagueIsOnTheLeaguesPageOnce() {
        val listed = League.groups.flatMap { it.second }
        assertEquals("listed twice: ${listed.groupBy { it }.filterValues { it.size > 1 }.keys}", listed.size, listed.toSet().size)
        assertEquals("missing: ${League.entries - listed.toSet()}", League.entries.toSet(), listed.toSet())
    }

    @Test fun eachSportsLeaguesSitTogether() {
        // a sport's leagues are one run in League's order, so the page has one heading per sport (no golf among racing)
        val groups = League.entries.map { it.group }
        assertEquals(groups.distinct(), groups.zipWithNext().filter { (a, b) -> a != b }.map { it.second }.let { listOf(groups.first()) + it })
        assertEquals("Rugby", League.NRL.group)
        assertEquals("Women's", League.WNBA.gender)
    }

    @Test fun savedNamesAreUnique() {
        // follows, chips and widgets store a league by its @SerialName: two the same would mix them up
        val names = League.entries.map { kotlinx.serialization.json.Json.encodeToString(League.serializer(), it) }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.none { it.isBlank() })
    }
}
