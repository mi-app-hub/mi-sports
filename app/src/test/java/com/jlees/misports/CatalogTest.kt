package com.jlees.misports

import com.jlees.misports.catalog.*
import com.jlees.misports.data.JsonStore
import com.jlees.misports.sports.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.time.YearMonth

/** The records every answer merges into (catalog/Entities.kt), and tournaments built from games (catalog/Tournaments.kt). */
class CatalogTest {
    private fun fixture(name: String) = javaClass.getResource("/espn/$name")!!.readText()

    @Test fun aRecordGainsWhatItLacksAndKeepsWhatItHas() {
        val store = EntityStore()
        store.add(PlayerRecord(League.ATP, "3623", "Jannik Sinner", photo = "photo.png", seen = 1))
        // a later answer with no photo (a scoreboard naming only a flag) doesn't lose it; a team it gains
        store.add(PlayerRecord(League.ATP, "3623", "J. Sinner", photo = null, teamId = null, seen = 2))
        assertEquals("photo.png", store.player(League.ATP, "3623")!!.photo)
        assertEquals("J. Sinner", store.player(League.ATP, "3623")!!.name)
        store.add(TeamRecord(League.NBA, "13", "Los Angeles Lakers", logo = "lal.png"))
        store.add(TeamRecord(League.NBA, "13", "Los Angeles Lakers", short = "Lakers"))
        assertEquals("lal.png", store.team(League.NBA, "13")!!.logo)
        assertEquals("Lakers", store.team(League.NBA, "13")!!.short)
    }

    @Test fun aRosterIsTheTeamsPlayersAsTheyStand() {
        val store = EntityStore()
        val team = TeamRecord(League.NBA, "13", "Lakers")
        fun p(id: String) = PlayerRecord(League.NBA, id, "Player $id")
        store.roster(team, listOf(p("1"), p("2"), p("3")))
        assertEquals(listOf("1", "2", "3"), store.team(League.NBA, "13")!!.players)
        // 2 traded away, 4 signed: the team's list follows, and 2 is no longer on it
        store.roster(team, listOf(p("1"), p("3"), p("4")))
        assertEquals(listOf("1", "3", "4"), store.team(League.NBA, "13")!!.players)
        assertNull(store.player(League.NBA, "2")!!.teamId)
        assertEquals("13", store.player(League.NBA, "4")!!.teamId)
        // 2 signed elsewhere since: another team's roster leaving the Lakers doesn't take him off his new one
        store.roster(TeamRecord(League.NBA, "2", "Celtics"), listOf(p("2")))
        store.roster(team, listOf(p("1")))
        assertEquals("2", store.player(League.NBA, "2")!!.teamId)
    }

    @Test fun searchFindsKnownThingsByAnyPartOfTheirNamesAndAliases() {
        val store = EntityStore()
        store.add(TeamRecord(League.NBA, "13", "Los Angeles Lakers", "Lakers"))
        store.add(PlayerRecord(League.MLS, "1", "José Martínez"))
        store.add(TournamentRef(League.NFL, "post-2025", "NFL Playoffs 2025-26", aliases = listOf("Super Bowl")))
        val (teams, players, tournaments) = store.search("lak")
        assertEquals("13", teams.single().id)
        assertEquals("1", store.search("jose").second.single().id) // accents don't matter
        assertEquals("post-2025", store.search("super bowl").third.single().id) // nor does the name: an alias finds it
        assertTrue(players.isEmpty() && tournaments.isEmpty())
    }

    @Test fun recordsSurviveARestart() {
        val dir = Files.createTempDirectory("entities").toFile()
        val a = EntityStore(JsonStore(dir, cache = true))
        a.add(TeamRecord(League.NBA, "13", "Lakers", logo = "lal.png"))
        a.save()
        val b = EntityStore(JsonStore(dir, cache = true)).also { it.load() }
        assertEquals("lal.png", b.team(League.NBA, "13")!!.logo)
    }

    @Test fun whereAGameSitsInAPostseason() {
        assertEquals("NFC" to "Wild Card", placeFromNote("NFC Wild Card Playoffs"))
        assertEquals("AFC" to "Championship", placeFromNote("AFC Championship"))
        assertEquals(null to "Super Bowl LX", placeFromNote("Super Bowl LX"))
        assertEquals("East" to "1st Round", placeFromNote("East 1st Round - Game 6"))
        assertEquals(null to "NBA Finals", placeFromNote("NBA Finals - Game 3"))
        assertEquals("West Region" to "First Four", placeFromNote("NCAA Men's Basketball Championship - West Region - First Four"))
        assertEquals(null to "Final Four", placeFromNote("NCAA Men's Basketball Championship - Final Four"))
        assertEquals("College Football Playoff" to "Semifinal", placeFromNote("College Football Playoff Semifinal at the Chick-fil-A Peach Bowl"))
        assertEquals("College Football Playoff" to "National Championship", placeFromNote("College Football Playoff National Championship Presented by AT&T"))
        assertEquals(null to "Bucked Up LA Bowl", placeFromNote("Bucked Up LA Bowl"))
        assertEquals("College Football Playoff" to "First Round", placeFromNote("College Football Playoff First Round Game"))
        assertEquals("AL" to "Division Series", placeFromNote("ALDS - Game 1"))
        assertEquals(null to "Second Round", placeFromNote(null, "second-round")) // a cup's round from its slug
        assertEquals(null to null, placeFromNote(null, "regular-season"))
        // an older season's notes, in capitals
        assertEquals("AFC" to "Wild Card", placeFromNote("AFC WILD CARD PLAYOFF"))
        assertEquals(null to "Super Bowl LII", placeFromNote("SUPER BOWL LII"))
    }

    @Test fun marchMadnessAsABracket() {
        val games = parseScoreboard(fixture("ncaam_tournament.json"), League.MCBB)
        assertTrue(games.all { it.postseason && it.season == 2026 })
        val t = buildTournament(TournamentRef(League.MCBB, "post-2026", "NCAA Tournament 2026"), games)
        // the four regions' Elite 8 first, then the finals (Final Four, then the National Championship)
        assertEquals(listOf("West Region", "South Region", "Midwest Region", "East Region", "Finals").sorted(), t.draws.map { it.name }.sorted())
        assertEquals(listOf("Final Four", "National Championship"), t.draws.first { it.name == "Finals" }.rounds.map { it.name })
        assertEquals("Finals", t.draws.last().name)
        assertTrue(t.participants.first().seed != null) // seeded, best first
    }

    @Test fun aSeriesIsOneMatchupWithItsGames() {
        fun g(id: String, day: Long, winner: String) = Game(id, League.NBA, day, GameState.FINAL, "Final",
            sides = listOf(Side("1", "Celtics", winner = winner == "1"), Side("2", "Knicks", home = true, winner = winner == "2")), draw = "East", round = "1st Round", postseason = true)
        val t = buildTournament(TournamentRef(League.NBA, "post-2026", "NBA Playoffs"), listOf(g("a", 1, "1"), g("b", 2, "2"), g("c", 3, "1")))
        val m = t.draws.single().rounds.single().matchups.single()
        assertTrue(m.series)
        assertEquals(mapOf("1" to 2, "2" to 1), m.wins)
        assertEquals("c", m.latest.id)
    }

    @Test fun tournamentListsFromTennisSeasonsAndCalendars() {
        val atp = EspnTournaments.parseTennisEvents(fixture("atp_events.json"), League.ATP)
        assertEquals(4, atp.size)
        assertTrue(atp.all { it.start > 0 && it.name.isNotEmpty() })
        val pga = EspnTournaments.parseCalendar(fixture("pga_calendar.json"), League.PGA)
        assertEquals("401811927", pga.first().id)
        assertEquals("The Sentry", pga.first().name)
    }

    @Test fun eachRoundSitsBesideTheMatchesThatFedIt() {
        fun g(id: String, round: String, a: String, b: String, day: Long) = Game(id, League.ATP, day, GameState.FINAL, "Final",
            sides = listOf(Side(a, a, winner = true), Side(b, b)), draw = "Men's Singles", round = round)
        // ESPN's order: the semifinals' feeders listed the other way round
        val games = listOf(g("1", "Quarterfinal", "C", "x", 1), g("2", "Quarterfinal", "D", "y", 1), g("3", "Quarterfinal", "A", "z", 1), g("4", "Quarterfinal", "B", "w", 1),
            g("5", "Semifinal", "A", "B", 2), g("6", "Semifinal", "C", "D", 2), g("7", "Final", "A", "C", 3))
        val d = buildTournament(TournamentRef(League.ATP, "e", "Event"), games).draws.single()
        assertEquals(listOf("A|B", "C|D"), d.rounds[1].matchups.map { m -> m.sides.map { it.id }.sorted().joinToString("|") })
        assertEquals(listOf("3", "4", "1", "2"), d.rounds[0].matchups.map { it.latest.id }) // A's, B's, then C's, D's
        // the bracket's lines: each quarterfinal into its semifinal, each semifinal into the final
        assertEquals(listOf(listOf<Int?>(0, 0, 1, 1), listOf<Int?>(0, 0)), d.feeds)
    }

    @Test fun seasonsAreListedOnceTheyreClose() {
        // the NFL's playoffs come the January after its season: in November the coming ones aren't listed, in December they are
        val nfl = Seasons(2000, opens = 13)
        assertEquals(2025, nfl.upTo(YearMonth.of(2026, 11)).first())
        assertEquals(2026, nfl.upTo(YearMonth.of(2026, 12)).first())
        assertEquals(2000, nfl.upTo(YearMonth.of(2026, 12)).last())
        // a World Cup every four years, a season with none skipped
        assertEquals(listOf(2026, 2022, 2018), Seasons(2018, opens = 6, every = 4).upTo(YearMonth.of(2029, 1)))
        assertEquals(listOf(1996, 1995, 1993), Seasons(1993, opens = 10, skip = setOf(1994)).upTo(YearMonth.of(1997, 3)))
    }

    @Test fun postseasonsBackToTheFirstEspnHasWithTheComingOneOnlyWhenClose() {
        val nfl = EspnTournaments.index(League.NFL, YearMonth.of(2026, 12))
        assertEquals("NFL Playoffs 2026-27", nfl.first().name)
        assertEquals("post-2000", nfl.last().id)
        // the NBA's seasons are named by the year they end: its 2026 playoffs are 2025-26's, and 2027's wait for March
        val nba = EspnTournaments.index(League.NBA, YearMonth.of(2026, 12))
        assertEquals("post-2026", nba.first().id)
        assertEquals("NBA Playoffs 2025-26", nba.first().name)
        assertEquals("post-2027", EspnTournaments.index(League.NBA, YearMonth.of(2027, 3)).first().id)
    }

    @Test fun aSearchShowsEachCompetitionsLatestTwoSeasonsAndTheRestOnShowMore() {
        val store = EntityStore()
        (2000..2026).forEach { store.add(TournamentRef(League.NFL, "post-$it", "NFL Playoffs $it", aliases = listOf("Super Bowl"))) }
        val (latest, older) = latestFirst(store.search("super bowl").third)
        assertEquals(listOf("post-2026", "post-2025"), latest.map { it.id })
        assertEquals(25, older.size)
        assertEquals("post-2024", older.first().id) // newest first
        // events held every year go by their name: this year's and last year's Wimbledon, then the one before
        val w = (2024..2026).map { TournamentRef(League.ATP, "e$it", "Wimbledon", start = java.time.LocalDate.of(it, 6, 30).toEpochDay() * 86_400_000L) }
        assertEquals(listOf("e2026", "e2025") to listOf("e2024"), latestFirst(w).let { (a, b) -> a.map { it.id } to b.map { it.id } })
    }

    @Test fun aSeasonNoLongerOfferedIsForgotten() {
        val store = EntityStore()
        store.add(TournamentRef(League.WORLDCUP, "season-2025", "World Cup 2025")) // learned before World Cups went every four years
        store.add(TournamentRef(League.WORLDCUP, "season-2026", "World Cup 2026"))
        store.seasonsAre(League.WORLDCUP, listOf(TournamentRef(League.WORLDCUP, "season-2026", "World Cup 2026")))
        assertNull(store.tournament(League.WORLDCUP, "season-2025"))
        assertNotNull(store.tournament(League.WORLDCUP, "season-2026"))
    }

    @Test fun mlsPlayoffsFromTheirSeasonsSlug() {
        // MLS's playoffs aren't ESPN's season type 3, and their notes are results ("SEA win series 2-0")
        val games = parseScoreboard(fixture("mls_playoffs.json"), League.MLS)
        assertTrue(games.isNotEmpty() && games.all { it.postseason })
        assertEquals("Eastern Conference" to "Round One", games.first().draw to games.first().round)
        assertEquals("Eastern Conference" to "Semi Finals", placeFromNote(null, "semi-finals---eastern-conf"))
        assertEquals(null to "Quarterfinals", placeFromNote(null, "playoffs---quarterfinals"))
        assertEquals(null to "MLS Cup", placeFromNote(null, "mls-cup"))
    }

    @Test fun seasonNames() {
        assertEquals("2025-26", EspnTournaments.seasonLabel(League.NFL, 2025))
        assertEquals("2025-26", EspnTournaments.seasonLabel(League.NBA, 2026))
        assertEquals("2026", EspnTournaments.seasonLabel(League.MCBB, 2026))
    }

    @Test fun recordsAreWrittenOnlyWhenTheyChange() {
        val dir = Files.createTempDirectory("entities").toFile()
        val store = EntityStore(JsonStore(dir, cache = true))
        val file = java.io.File(dir, "teams.json")
        /** Whether [save] rewrote the file (its modified time, set back first so a rewrite shows). */
        fun saveWrites(): Boolean { file.setLastModified(0); store.save(); return file.lastModified() != 0L }
        store.add(TeamRecord(League.NBA, "13", "Lakers", seen = 1_000))
        assertTrue(saveWrites())
        // the same team named again a minute later (a scoreboard's refresh): nothing to write
        store.add(TeamRecord(League.NBA, "13", "Lakers", seen = 61_000))
        assertFalse(saveWrites())
        // its logo learned, or seen again a day on: written
        store.add(TeamRecord(League.NBA, "13", "Lakers", logo = "lal.png", seen = 62_000))
        assertTrue(saveWrites())
        store.add(TeamRecord(League.NBA, "13", "Lakers", seen = 62_000 + 24 * 3_600_000L))
        assertTrue(saveWrites())
    }

    @Test fun aLiveRefreshPutsInTodaysGamesOfTheTournamentOnly() {
        fun g(id: String, score: String?, post: Boolean = true, title: String? = null) = Game(id, League.NFL, 1, GameState.LIVE, "Q2",
            sides = listOf(Side("1", "Bills", score = score), Side("2", "Chiefs", home = true)), title = title, season = 2025, postseason = post, round = "Divisional")
        val before = buildTournament(TournamentRef(League.NFL, "post-2025", "NFL Playoffs 2025-26"), listOf(g("a", "7")))
        val after = Catalog.withGames(before, listOf(g("a", "14"), g("b", "3", post = false), g("c", "0", title = "Pro Bowl Games")))
        assertEquals(listOf("a"), after.games.map { it.id }) // not the regular season's, nor the Pro Bowl
        assertEquals("14", after.games.single().sides.first().score) // the fresh copy in place of the older
    }

    @Test fun whatsOverIsSettledTwoDaysOn() {
        val end = java.time.LocalDate.of(2026, 1, 31)
        assertFalse(Saved.settled(end, java.time.LocalDate.of(2026, 2, 2)))
        assertTrue(Saved.settled(end, java.time.LocalDate.of(2026, 2, 3)))
    }

    @Test fun searchShowsTheFirstTeamsAndPlayersAndTheRestOnShowMore() {
        val teams = (1..10).map { Found.TeamHit(Team(League.NBA, "$it", "Team $it"), "NBA") }
        val players = (1..3).map { Found.PlayerHit("$it", "Player $it", "", null, League.NBA) }
        val (ts, tm, pl) = Catalog.sections(teams + players)
        assertTrue(ts.first.isEmpty() && ts.second.isEmpty())
        assertEquals(8 to 2, tm.first.size to tm.second.size)
        assertEquals(3 to 0, pl.first.size to pl.second.size)
    }

    @Test fun minorLeaguePostseasons() {
        val winter = com.jlees.misports.league.Milb.tournaments(League.WINTER, YearMonth.of(2026, 12))
        assertEquals("Winter Leagues Playoffs 2026-27".substringAfterLast(' '), winter.first().name.substringAfterLast(' ')) // named by the winter it starts
        assertEquals("post-2008", winter.last().id)
        val aaa = com.jlees.misports.league.Milb.tournaments(League.AAA, YearMonth.of(2026, 7)).map { it.id }
        assertEquals("post-2025", aaa.first()) // 2026's waits for August
        assertFalse("post-2020" in aaa || "post-2021" in aaa) // no Triple-A playoffs then
    }

    @Test fun aTournamentIsLearnedFromItsMatchesWithTheirDates() {
        val store = EntityStore()
        store.add(TournamentRef(League.ATP, "e1", "Wimbledon", start = 300, end = 300))
        store.add(TournamentRef(League.ATP, "e1", "Wimbledon", start = 100, end = 100))
        store.add(TournamentRef(League.ATP, "e1", "Wimbledon", start = 500, end = 500))
        assertEquals(100L to 500L, store.tournament(League.ATP, "e1")!!.let { it.start to it.end })
    }

    @Test fun theBestKnownComeFirst() {
        val before = Catalog.store
        try {
            Catalog.store = EntityStore()
            fun p(id: String, l: League) = Found.PlayerHit(id, "Player $id", "", null, l)
            // Novak was ESPN's first find for "djokovic" once; the others only known
            Catalog.store.add(PlayerRecord(League.ATP, "296", "Novak Djokovic", pop = 0))
            Catalog.store.add(PlayerRecord(League.UCL, "170672", "Aleksandar Djokovic", pop = 2))
            val found = listOf(p("170672", League.UCL), p("9", League.CBASE), p("296", League.ATP), p("8", League.EPL))
            // known places first (best first), then by the league's reach: a Premier League player before a college one
            assertEquals(listOf("296", "170672", "8", "9"), Catalog.popularFirst(found).map { it.id })
            // this search's own answer first: a find it placed 1st beats one only an earlier search placed 1st
            val smithA = p("1", League.NBA); val smithC = p("3", League.NBA)
            Catalog.store.add(PlayerRecord(League.NBA, "3", "Smith C", pop = 0)) // first for some other query once
            assertEquals(listOf("1", "3"), Catalog.popularFirst(listOf(smithC, smithA), mapOf(smithA.key to 0, smithC.key to 5)).map { it.id })
            // and a find this answer placed beats one the records know only from before
            assertEquals(listOf("1", "3"), Catalog.popularFirst(listOf(smithC, smithA), mapOf(smithA.key to 7)).map { it.id })
            // a better place in a later search replaces a worse one, never the other way
            Catalog.store.add(PlayerRecord(League.UCL, "170672", "Aleksandar Djokovic", pop = 7))
            assertEquals(2, Catalog.store.player(League.UCL, "170672")!!.pop)
        } finally { Catalog.store = before }
    }
}
