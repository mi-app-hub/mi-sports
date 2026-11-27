package com.jlees.misports

import com.jlees.misports.data.JsonStore
import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StoresTest {
    private fun dir(): File = Files.createTempDirectory("store").toFile()

    @Test fun followsSaveAndLoadBack() {
        val d = dir()
        val f = FollowStore(JsonStore(d))
        val team = Team(League.NBA, "13", "Lakers")
        val player = Player(League.ATP, "100", "Somebody")
        f.follow(team); f.follow(team); f.follow(player); f.follow(League.EPL)
        assertEquals("no duplicates", 1, f.teams.size)
        f.savers.forEach { it.writeNow() }
        val again = FollowStore(JsonStore(d)).apply { load() }
        assertEquals(listOf(team), again.teams)
        assertEquals(listOf(player), again.players)
        assertEquals(listOf(League.EPL), again.leagues)
    }

    @Test fun unfollowAndUndoPutsItBackInPlace() {
        val f = FollowStore(JsonStore(dir()))
        val a = Team(League.NBA, "1", "A"); val b = Team(League.NBA, "2", "B")
        f.follow(a); f.follow(b)
        val at = f.unfollow(a)
        assertEquals(listOf(b), f.teams)
        f.put(a, at)
        assertEquals(listOf(a, b), f.teams)
        assertEquals("unfollowing what isn't followed", -1, f.unfollow(Team(League.NFL, "9", "X")))
    }

    @Test fun aBrokenFileIsKeptAsideNotOverwritten() {
        val d = dir()
        File(d, "follows.json").writeText("{ not json")
        val store = JsonStore(d)
        val f = FollowStore(store).apply { load() }
        assertTrue(f.teams.isEmpty())
        assertTrue(store.keptAside)
        assertTrue(d.listFiles()!!.any { it.name.startsWith("follows.json.broken-") })
    }

    @Test fun oldFollowsFileStillReads() {
        // follows.json from 0.1.0: teams only, before players and leagues could be followed
        val d = dir()
        File(d, "follows.json").writeText("""[{"league":"nfl","id":"6","name":"Dallas Cowboys","short":"Cowboys","abbrev":"DAL"}]""")
        val f = FollowStore(JsonStore(d)).apply { load() }
        assertEquals("Cowboys", f.teams.single().short)
        assertTrue(f.players.isEmpty() && f.leagues.isEmpty())
    }
}
