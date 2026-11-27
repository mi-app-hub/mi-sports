package com.jlees.misports

import com.jlees.misports.pages.matching
import com.jlees.misports.sports.StatRow
import com.jlees.misports.sports.StatTable
import org.junit.Assert.*
import org.junit.Test

class PageSearchTest {
    private val log = StatTable("Game Log", listOf("MIN", "REB", "PTS"), listOf(StatRow("vs MIA W 111-104", listOf("35", "10", "25")), StatRow("at BOS L 98-101", listOf("38", "7", "31"))))

    @Test fun aColumnMatchKeepsEveryRowAndJustThatColumn() {
        val t = log.matching("pts")!!
        assertEquals(listOf("PTS"), t.labels)
        assertEquals(listOf(listOf("25"), listOf("31")), t.rows.map { it.values })
    }

    @Test fun otherwiseRowsWhoseNameMatches() {
        val t = log.matching("bos")!!
        assertEquals(listOf("at BOS L 98-101"), t.rows.map { it.name })
        assertEquals(3, t.labels.size)
    }

    @Test fun nothingMatchingIsNothing() { assertNull(log.matching("xyz")) }
}
