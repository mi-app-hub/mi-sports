package com.jlees.misports

import com.jlees.misports.sports.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {
    private val lakers = Page.TeamPage(Team(League.NBA, "13", "Los Angeles Lakers"))
    private val player = Page.PlayerPage(League.NBA, "4278104", "Walker Kessler")

    @Test fun goingBackPutsEachPagesSearchBack() {
        // Search, "lakers" typed → the Lakers → a player
        var stack = PageStack().push(Page.Search, "")
        stack = stack.push(lakers, "lakers")
        stack = stack.push(player, "")
        assertEquals(listOf(Page.Search, lakers, player), stack.pages)
        // back to the Lakers: their search was empty
        val (onTeam, teamQuery) = stack.pop()
        assertEquals("", teamQuery)
        assertEquals(listOf(Page.Search, lakers), onTeam.pages)
        // back to Search: "lakers" is back in the Pill, so its results show again
        val (onSearch, searchQuery) = onTeam.pop()
        assertEquals("lakers", searchQuery)
        assertEquals(listOf(Page.Search), onSearch.pages)
        assertTrue(onSearch.below.isEmpty())
    }

    @Test fun aFreshStackKeepsNothingFromBefore() {
        // the first page of a sheet has nothing under it, whatever text was passed
        val s = PageStack().push(lakers, "leftover")
        assertEquals(listOf(lakers), s.pages)
        assertTrue(s.below.isEmpty())
    }

    @Test fun whichSidesOpenAPage() {
        fun g(l: League, vararg names: String) = Game("1", l, 0, GameState.FINAL, "", "", names.mapIndexed { i, n -> Side("$i", n) })
        val nba = g(League.NBA, "Lakers", "Rockets")
        assertTrue(canOpen(nba, nba.sides[0])) // a team: its page
        val singles = g(League.ATP, "Jannik Sinner", "Carlos Alcaraz")
        assertTrue(canOpen(singles, singles.sides[0])) // a player: theirs
        val doubles = g(League.ATP, "Granollers / Zeballos", "Arevalo / Pavic")
        assertFalse(canOpen(doubles, doubles.sides[0])) // a pair has no page of its own
    }
}
