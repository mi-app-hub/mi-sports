package com.jlees.misports

import com.jlees.misports.data.Backup
import com.jlees.misports.data.DataTransfer
import com.jlees.misports.data.ImportError
import com.jlees.misports.data.Refresh
import com.jlees.misports.data.Settings
import com.jlees.misports.data.importedOver
import com.jlees.misports.sports.League
import com.jlees.misports.sports.Player
import com.jlees.misports.sports.Team
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val lakers = Team(League.NBA, "13", "Los Angeles Lakers", "Lakers", "LAL", "https://a.espncdn.com/i/teamlogos/nba/500/lal.png")

    @Test fun roundTrip() {
        val lebron = Player(League.NBA, "1966", "LeBron James", teamId = "20")
        val b = Backup(Settings(showOdds = false, refresh = Refresh.SLOW, cornerRadius = 12), listOf(lakers), listOf(lebron), listOf(League.EPL))
        val back = DataTransfer.decode(DataTransfer.encode(b))
        assertEquals(listOf(lakers), back.follows)
        assertEquals(listOf(lebron), back.players)
        assertEquals(listOf(League.EPL), back.leagues)
        assertFalse(back.settings.showOdds)
        assertEquals(Refresh.SLOW, back.settings.refresh)
        assertEquals(12, back.settings.cornerRadius)
    }

    @Test fun repairsWhatNoScreenCouldSet() {
        val text = """{"settings":{"cornerRadius":7,"fontScale":9,"refresh":"5"},"follows":[{"league":"nba","id":"13","name":"Lakers"},{"league":"nba","id":"13","name":"Lakers"},{"league":"nba","id":"","name":"?"}],"unknown":1}"""
        val b = DataTransfer.decode(text)
        assertEquals(28, b.settings.cornerRadius)
        assertEquals(1.2f, b.settings.fontScale)
        assertEquals("an unknown choice falls back to its default", Refresh.FAST, b.settings.refresh)
        assertEquals("duplicates and blanks go", 1, b.follows.size)
    }

    @Test fun thisPhonesStateIsKept() {
        val mine = Settings(lastChip = "mine", lastUpdateCheck = 5, lastSeenVersion = 3)
        val theirs = Settings(lastChip = "NBA", lastUpdateCheck = 9, lastSeenVersion = 1, showOdds = false).importedOver(mine)
        assertEquals("mine", theirs.lastChip)
        assertEquals(5, theirs.lastUpdateCheck)
        assertEquals(3, theirs.lastSeenVersion)
        assertFalse(theirs.showOdds)
    }

    @Test(expected = ImportError::class) fun notABackup() { DataTransfer.decode("[1,2]") }

    @Test fun aBackupFromBeforePlayersAndLeaguesReads() {
        val old = """{"settings":{},"follows":[{"league":"nba","id":"13","name":"Lakers"}]}"""
        val b = DataTransfer.decode(old)
        assertEquals(1, b.follows.size)
        assertTrue(b.players.isEmpty() && b.leagues.isEmpty())
    }

    @Test fun appIconIsKeptAndReadByItsSavedName() {
        val light = com.jlees.misports.data.AppIconStyle.LIGHT
        val dark = com.jlees.misports.data.AppIconStyle.DARK
        assertEquals(light, DataTransfer.decode(DataTransfer.encode(Backup(Settings(appIcon = light)))).settings.appIcon)
        // saved as "light"; an older backup without it, or a name this version doesn't know, is the dark icon
        assertTrue(DataTransfer.encode(Backup(Settings(appIcon = light))).contains("\"appIcon\":\"light\""))
        assertEquals(dark, DataTransfer.decode("""{"settings":{"appIcon":"neon"}}""").settings.appIcon)
        assertEquals(dark, DataTransfer.decode("""{"settings":{}}""").settings.appIcon)
    }

    @Test fun theLauncherEntriesOpenTheHandOffAndOnlyDarkStartsOn() {
        // the home-screen entries applyAppIcon switches between; both open LaunchActivity, never MainActivity (Android
        // closes the task an entry opened when it's turned off), and they're the only launcher entries
        val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
        val aliases = Regex("""<activity-alias(.*?)</activity-alias>""", RegexOption.DOT_MATCHES_ALL).findAll(manifest).map { it.groupValues[1] }.toList()
        listOf("AppIconDark" to true, "AppIconLight" to false).forEach { (name, on) ->
            val a = aliases.single { it.contains("android:name=\".$name\"") }
            assertTrue(a.contains("android:targetActivity=\".launcher.LaunchActivity\""))
            assertTrue(a.contains("android.intent.category.LAUNCHER"))
            assertEquals("$name enabled", on, a.contains("android:enabled=\"true\""))
        }
        assertEquals("only the entries are launcher entries", aliases.size, Regex("category.LAUNCHER").findAll(manifest).count())
    }

    @Test fun pinsGoInTheBackupAndOldBackupsHaveNone() {
        val pins = com.jlees.misports.sports.Follows(teams = listOf(lakers), leagues = listOf(League.EPL))
        assertEquals(pins, DataTransfer.decode(DataTransfer.encode(Backup(pins = pins))).pins)
        assertTrue(DataTransfer.decode("""{"settings":{},"follows":[]}""").pins.isEmpty)
    }
}
