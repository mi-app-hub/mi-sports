// The baseball ESPN doesn't have, from MLB's own Stats API (statsapi.mlb.com), keyless: the minor leagues (Triple-A to
// Rookie Ball), the winter leagues, the independent leagues and international play (the World Baseball Classic). Catalog
// asks here for these leagues (League.mlbSportId, through MlbStatsSource), so the timeline, pages, widgets, alerts and
// search treat them as any other league. The parsers
// are pure, tested against real trimmed answers (MilbTest, test/resources/milb/).
package com.jlees.misports.league

import com.jlees.misports.catalog.Seasons
import com.jlees.misports.catalog.TournamentRef
import com.jlees.misports.sports.*
import java.net.URLEncoder
import java.time.LocalDate
import java.time.YearMonth

object Milb {
    private const val API = "https://statsapi.mlb.com/api/v1"
    /** The levels, in order, as the Stats API numbers them. */
    private val levels get() = League.entries.filter { it.mlbSportId != null }

    // ---- fetching: live scores straight from the network; pages' answers kept 2 minutes and on disk (Saved)

    private val recent = Expiring<String, String>(120_000L, max = 20)
    private fun page(url: String) = recent.get(url) { Saved.get(url) }
    /** Each level's teams, kept 6 hours: standings, search and players' levels go by them. */
    private val teamLists = Expiring<League, String>(6 * 3_600_000L)
    // (kept on disk a day and read from there: a search needs every level's list, and teams barely change)
    private fun teamsText(l: League) = teamLists.get(l) {
        Saved.get("$API/teams?sportId=${l.mlbSportId}&season=${season(l)}", freshForMs = DAY).takeIf { parseJson(it)["teams"].list.isNotEmpty() }
            ?: Saved.get("$API/teams?sportId=${l.mlbSportId}&season=${season(l) - 1}", freshForMs = DAY)
    }
    private const val DAY = 24 * 3_600_000L
    private fun sport(l: League) = l.mlbSportId ?: error("$l isn't a minor league")
    private fun year() = LocalDate.now().year
    /**
     * The season [l] is in: this year's, except the winter leagues' in the first half of a year (their 2026 season runs
     * into February 2027); [ask] falls back a year when that season has nothing yet (a league in its winter break).
     */
    private fun season(l: League) = if (l == League.WINTER && LocalDate.now().monthValue <= 6) year() - 1 else year()
    private fun <T> seasonal(l: League, ask: (Int) -> List<T>): List<T> = ask(season(l)).ifEmpty { ask(season(l) - 1) }

    fun scoreboard(l: League, day: LocalDate): List<Game> =
        parseSchedule(Http.get("$API/schedule?sportId=${sport(l)}&date=$day&hydrate=team,linescore,venue"), l)

    /** A month in one ask: the Stats API takes a range of dates (ESPN doesn't). */
    fun scoreboardMonth(l: League, m: YearMonth): List<Game> =
        parseSchedule(Http.get("$API/schedule?sportId=${sport(l)}&startDate=${m.atDay(1)}&endDate=${m.atEndOfMonth()}&hydrate=team"), l)

    /** A team's season; before this year's is out (the winter), last year's. */
    fun schedule(l: League, teamId: String): List<Game> {
        return seasonal(l) { y -> parseSchedule(page("$API/schedule?sportId=${sport(l)}&teamId=$teamId&season=$y&hydrate=team,linescore"), l) }
    }

    fun summary(l: League, gamePk: String): GameDetail? {
        val game = parseSchedule(Saved.get("$API/schedule?gamePk=$gamePk&hydrate=team,linescore,venue", keepEveryMs = 60_000), l).firstOrNull() ?: return null
        val box = runCatching { Saved.get("$API/game/$gamePk/boxscore", keepEveryMs = 60_000) }.getOrNull()
        val plays = runCatching { Saved.get("$API/game/$gamePk/playByPlay", keepEveryMs = 60_000) }.getOrNull()
        return parseGameDetail(game, box, plays)
    }

    fun teams(l: League): List<Team> = parseTeams(teamsText(l), l)

    /**
     * A level's postseasons (international play: its tournaments, as the World Baseball Classic), back to the first the
     * Stats API has, newest first: none in 2020's lost season (nor 2021's for Triple-A and Rookie ball); the winter
     * leagues' named by the winter they start, their finals in its December and January.
     */
    private val seasons = mapOf(
        League.AAA to Seasons(2005, opens = 9, skip = setOf(2020, 2021)), League.AA to Seasons(2005, opens = 9, skip = setOf(2020)),
        League.HIGH_A to Seasons(2005, opens = 9, skip = setOf(2020)), League.SINGLE_A to Seasons(2005, opens = 9, skip = setOf(2020)),
        League.ROOKIE to Seasons(2005, opens = 9, skip = setOf(2020, 2021)), League.WINTER to Seasons(2008, opens = 12),
        League.INDEPENDENT to Seasons(2021, opens = 9),
        // (the years with a tournament: the World Baseball Classic and its qualifiers)
        League.INTL_BASEBALL to Seasons(2006, opens = 3, skip = setOf(2007, 2010, 2011, 2014, 2015, 2018, 2019, 2020, 2021, 2024)),
    )

    fun tournaments(l: League, now: java.time.YearMonth): List<TournamentRef> = seasons[l]?.upTo(now).orEmpty().map { y ->
        val label = if (l == League.WINTER) "$y-%02d".format((y + 1) % 100) else "$y"
        TournamentRef(l, "post-$y", if (l == League.INTL_BASEBALL) "International Baseball $label" else "${l.title} Playoffs $label",
            aliases = if (l == League.INTL_BASEBALL) listOf("World Baseball Classic", "WBC") else listOf("${l.title} Championship", "${l.short} Playoffs"))
    }

    /** A postseason's games (every game but the regular season's and spring's), rounds by their series' names. */
    fun tournamentGames(t: TournamentRef): List<Game> {
        val year = t.id.substringAfterLast('-').toIntOrNull() ?: return emptyList()
        val types = if (t.league == League.INTL_BASEBALL) "" else "&gameType=F,D,L,W"
        val url = "$API/schedule?sportId=${sport(t.league)}&season=$year$types&hydrate=team,linescore"
        // a past season's, from disk once kept: it won't change
        return parseSchedule(if (year < season(t.league)) Saved.get(url, freshForMs = Saved.SETTLED_MS) else page(url), t.league).filter { it.postseason }
    }

    fun team(l: League, id: String): TeamInfo? {
        val t = teams(l).firstOrNull { it.id == id } ?: return null
        val row = runCatching { standings(l) }.getOrDefault(emptyList()).firstNotNullOfOrNull { g -> g.rows.firstOrNull { it.team.id == id }?.let { g to it } }
        return TeamInfo(t, row?.second?.let { "${it.values[0]}-${it.values[1]}" },
            row?.let { (g, r) -> "${ordinal(g.rows.indexOf(r) + 1)} in ${g.title}" })
    }

    fun roster(teamId: String): List<RosterGroup> = parseRoster(page("$API/teams/$teamId/roster?rosterType=active&hydrate=person"))

    fun teamStats(l: League, id: String): List<Pair<String, String>> =
        listOf("hitting", "pitching").flatMap { g -> runCatching { seasonal(l) { y -> parseTeamStats(page("$API/teams/$id/stats?stats=season&group=$g&season=$y&sportId=${sport(l)}"), g) } }.getOrDefault(emptyList()) }

    /** Each division's table, every team with its logo and name from the level's own list. */
    fun standings(l: League): List<StandingsGroup> {
        val teamsText = teamsText(l)
        val ids = leagueIds(teamsText).joinToString(",").ifEmpty { return emptyList() }
        val divisions = runCatching { page("$API/divisions?sportId=${sport(l)}") }.getOrNull()
        val leagues = parseJson(teamsText)["teams"].list.mapNotNull { t -> t["league"]["id"].str?.let { id -> t["league"]["name"].str?.let { id to it } } }.toMap()
        return seasonal(l) { y -> parseStandings(page("$API/standings?leagueId=$ids&season=$y&standingsTypes=regularSeason"), divisions, parseTeams(teamsText, l), leagues) }
    }

    /** Whether [l] is one of the minor leagues proper (Triple-A to Rookie Ball), whose players' stats are asked for together. */
    private fun minors(l: League) = (l.mlbSportId ?: 0) in 11..16
    /** Which of a player's stats a page of [l] shows: every minor league level's together, or that league's own. */
    private fun scope(l: League) = if (minors(l)) "leagueListId=milb_all" else "sportId=${sport(l)}"

    /** A minor leaguer's team is his latest minor league one (his career's); anyone else's, his current team, in [l]. */
    fun athlete(l: League, id: String): PlayerBio? {
        val career = if (!minors(l)) null else runCatching { page("$API/people/$id/stats?stats=yearByYear&group=${group(id)}&leagueListId=milb_all") }.getOrNull()
        return parseAthlete(page("$API/people/$id?hydrate=currentTeam"), career, l)
    }

    /** Whether [id] pitches (their stats are pitching, not hitting). */
    private fun group(id: String) = if (isPitcher(runCatching { page("$API/people/$id") }.getOrNull())) "pitching" else "hitting"

    fun overview(l: League, id: String): Pair<StatTable?, List<Article>> =
        seasonal(l) { y -> listOfNotNull(parseSeason(page("$API/people/$id/stats?stats=season&group=${group(id)}&season=$y&${scope(l)}"), group(id), y)) }.firstOrNull() to emptyList()

    fun gameLog(l: League, id: String): StatTable? =
        seasonal(l) { y -> listOfNotNull(parseGameLog(page("$API/people/$id/stats?stats=gameLog&group=${group(id)}&season=$y&${scope(l)}"), group(id), y)) }.firstOrNull()

    /** Every season in the majors and minors (a player who's been up and down has both); else [l]'s own seasons. */
    fun career(l: League, id: String): List<StatTable> {
        fun ask(scope: String) = parseCareer(page("$API/people/$id/stats?stats=yearByYear&group=${group(id)}&$scope&hydrate=team"), group(id))
        return listOfNotNull(ask("leagueListId=mlb_milb") ?: if (minors(l)) null else ask("sportId=${sport(l)}"))
    }

    /**
     * Teams whose name has [q], and players the Stats API finds at any level. A player ESPN lists under his major league
     * club and the Stats API under the minor league team he's playing for shows twice, once for each (the user's call):
     * each page has its own games and stats.
     */
    fun search(q: String, limit: Int): List<Found> {
        // the players asked for while every level's team list is read (all at once, from disk when kept)
        val pool = com.jlees.misports.catalog.Catalog.pool
        val peopleText = pool.submit<String?> { runCatching { Http.get("$API/people/search?names=${URLEncoder.encode(q, "UTF-8")}&sportIds=${levels.joinToString(",") { "${it.mlbSportId}" }}&active=true&hydrate=currentTeam") }.getOrNull() }
        val lists = levels.map { l -> l to pool.submit<List<Team>> { runCatching { teams(l) }.getOrDefault(emptyList()) } }
            .associate { (l, f) -> l to runCatching { f.get(15, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList()) }
        val teamHits = lists.flatMap { (l, ts) -> ts.filter { it.name.contains(q, true) }.map { Found.TeamHit(it, l.title) } }
        val levelOf = lists.flatMap { (l, ts) -> ts.map { it.id to l } }.toMap()
        val people = runCatching { peopleText.get(15, java.util.concurrent.TimeUnit.SECONDS)?.let { parsePeopleSearch(it, levelOf) } }.getOrNull().orEmpty()
        // the Stats API doesn't rank by how well known: the highest levels first (Triple-A down to Rookie Ball, then the
        // winter, independent and international), each as it came
        return teamHits.sortedBy { it.league.ordinal }.take(limit) + people.filterIsInstance<Found.PlayerHit>().sortedBy { it.league.ordinal }.take(limit)
    }

    /** The team logo at [px]: a PNG (the Stats API's own logos are SVG, which Android's decoder can't read). */
    fun logo(teamId: String) = "https://midfield.mlbstatic.com/v1/team/$teamId/spots/128"
    fun headshot(id: String) = "https://img.mlbstatic.com/mlb-photos/image/upload/w_213,d_people:generic:headshot:silo:current.png,q_auto:best,f_png/v1/people/$id/headshot/milb/current"

    // ---- parsing (pure)

    fun parseSchedule(text: String, l: League): List<Game> =
        parseJson(text)["dates"].list.flatMap { d -> d["games"].list.mapNotNull { runCatching { gameOf(it, l) }.getOrNull() } }

    private fun gameOf(g: kotlinx.serialization.json.JsonElement, l: League): Game? {
        val id = g["gamePk"].str ?: return null
        val st = g["status"]
        val detail = st["detailedState"].str ?: ""
        val calledOff = listOf("postponed", "cancelled", "canceled", "suspended").any { it in detail.lowercase() }
        val state = when {
            calledOff -> GameState.FINAL
            st["abstractGameState"].str == "Live" && detail != "Warmup" -> GameState.LIVE
            st["abstractGameState"].str == "Final" -> GameState.FINAL
            else -> GameState.PRE
        }
        val ls = g["linescore"]
        val innings = ls["innings"].list
        fun side(k: String): Side {
            val s = g["teams"][k]; val t = s["team"]; val tid = t["id"].str ?: ""
            val rec = s["leagueRecord"]
            return Side(
                id = tid, name = t["name"].str ?: "", short = t["teamName"].str ?: t["clubName"].str ?: t["name"].str ?: "",
                abbrev = t["abbreviation"].str ?: "", logo = logo(tid),
                score = s["score"].str?.takeIf { state != GameState.PRE && !calledOff },
                winner = s["isWinner"].bool, home = k == "home",
                record = rec["wins"].str?.let { w -> "$w-${rec["losses"].str ?: "0"}" },
                periods = innings.map { it[k]["runs"].str ?: "" }.takeIf { state != GameState.PRE }.orEmpty(),
            )
        }
        val inning = ls["currentInningOrdinal"].str
        val half = when (ls["inningState"].str) { "Top" -> "Top"; "Bottom" -> "Bot"; "Middle" -> "Mid"; "End" -> "End"; else -> null }
        val extras = innings.size.takeIf { it > (ls["scheduledInnings"].str?.toIntOrNull() ?: 9) }
        val status = when {
            calledOff -> detail
            state == GameState.LIVE -> listOfNotNull(half, inning).joinToString(" ").ifEmpty { detail }
            state == GameState.FINAL -> if (extras != null) "Final/$extras" else "Final"
            st["startTimeTBD"].bool -> "TBD"
            else -> detail
        }
        val off = ls["offense"]
        return Game(
            id = id, league = l, start = espnTime(g["gameDate"].str), state = state, status = status, detail = detail,
            sides = listOf(side("away"), side("home")),
            title = when (g["gameType"].str) { "F", "D", "L", "W" -> "Playoffs"; else -> null }
                ?.let { p -> if (g["doubleHeader"].str != "N") "$p · Game ${g["gameNumber"].str}" else p }
                ?: if (g["doubleHeader"].str != "N" && g["doubleHeader"].str != null) "Game ${g["gameNumber"].str}" else null,
            venue = g["venue"]["name"].str,
            // a postseason or tournament game: its round by its series' name ("Semifinals", "Pool A", "Championship")
            season = g["season"].str?.toIntOrNull(), postseason = g["gameType"].str != "R" && g["gameType"].str != "S",
            round = g["seriesDescription"].str?.takeIf { g["gameType"].str != "R" },
            diamond = if (state == GameState.LIVE) Diamond(off["first"] != null, off["second"] != null, off["third"] != null,
                ls["balls"].num?.toInt() ?: 0, ls["strikes"].num?.toInt() ?: 0, ls["outs"].num?.toInt() ?: 0) else null,
        )
    }

    /** The game page: each side's batting and pitching tables, team totals, and the plays (newest first). */
    fun parseGameDetail(game: Game, boxText: String?, playsText: String?): GameDetail {
        val box = boxText?.let(::parseJson)
        val sides = listOf("away", "home")
        val tables = sides.mapNotNull { k ->
            val t = box["teams"][k] ?: return@mapNotNull null
            val players = t["players"]
            fun p(id: String) = players["ID$id"]
            val batting = StatTable("Batting", listOf("AB", "R", "H", "RBI", "HR", "BB", "K", "AVG"), t["batters"].list.mapNotNull { it.str }.mapNotNull { id ->
                val pl = p(id) ?: return@mapNotNull null; val b = pl["stats"]["batting"] ?: return@mapNotNull null
                if (b["atBats"] == null) return@mapNotNull null
                val sub = (pl["battingOrder"].str?.toIntOrNull() ?: 0) % 100 != 0
                StatRow((if (sub) "  " else "") + (pl["person"]["fullName"].str ?: ""),
                    listOf("atBats", "runs", "hits", "rbi", "homeRuns", "baseOnBalls", "strikeOuts").map { b[it].str ?: "0" } + (pl["seasonStats"]["batting"]["avg"].str ?: ""), playerId = id)
            })
            val pitching = StatTable("Pitching", listOf("IP", "H", "R", "ER", "BB", "K", "HR", "PC", "ERA"), t["pitchers"].list.mapNotNull { it.str }.mapNotNull { id ->
                val pl = p(id) ?: return@mapNotNull null; val s = pl["stats"]["pitching"] ?: return@mapNotNull null
                StatRow(pl["person"]["fullName"].str ?: "", listOf("inningsPitched", "hits", "runs", "earnedRuns", "baseOnBalls", "strikeOuts", "homeRuns", "numberOfPitches").map { s[it].str ?: "0" } +
                    (pl["seasonStats"]["pitching"]["era"].str ?: ""), playerId = id)
            })
            val name = (if (k == "away") game.away else game.home)?.name ?: t["team"]["name"].str ?: k
            name to listOf(batting, pitching).filter { it.rows.isNotEmpty() }
        }
        fun team(k: String, g: String, s: String) = box["teams"][k]["teamStats"][g][s].str ?: ""
        val teamStats = if (box == null) emptyList() else listOf(
            "Hits" to Triple("batting", "hits", ""), "Home Runs" to Triple("batting", "homeRuns", ""), "Walks" to Triple("batting", "baseOnBalls", ""),
            "Strikeouts" to Triple("batting", "strikeOuts", ""), "Left on Base" to Triple("batting", "leftOnBase", ""),
        ).map { (label, s) -> Triple(label, team("away", s.first, s.second), team("home", s.first, s.second)) }.filter { it.second.isNotEmpty() || it.third.isNotEmpty() }
        val awayId = game.away?.id; val homeId = game.home?.id
        val plays = parseJson(playsText ?: "")["allPlays"].list.mapNotNull { pl ->
            val r = pl["result"]; val a = pl["about"]
            val text = r["description"].str ?: return@mapNotNull null
            val top = a["halfInning"].str == "top"
            Play(a["atBatIndex"].str ?: text.hashCode().toString(), text, "${if (top) "Top" else "Bot"} ${ordinal(a["inning"].str?.toIntOrNull() ?: 0)}",
                a["isScoringPlay"].bool, "${r["awayScore"].str ?: 0}-${r["homeScore"].str ?: 0}".takeIf { a["isScoringPlay"].bool }, if (top) awayId else homeId)
        }.asReversed()
        // the box score's notes as ESPN gives an MLB game's (the scorer's tallies left out): weather, wind, time, crowd
        val keep = mapOf("Weather" to "Weather", "Wind" to "Wind", "First pitch" to "First Pitch", "T" to "Time", "Att" to "Attendance")
        val info = box["info"].list.mapNotNull { i -> keep[i["label"].str]?.let { l -> i["value"].str?.let { v -> "$l: ${v.trimEnd('.')}" } } }
        return GameDetail(game, box = tables, teamStats = teamStats, plays = plays, info = listOfNotNull(game.venue) + info)
    }

    fun parseTeams(text: String, l: League): List<Team> = parseJson(text)["teams"].list.mapNotNull { t ->
        val id = t["id"].str ?: return@mapNotNull null
        Team(l, id, t["name"].str ?: return@mapNotNull null, t["teamName"].str ?: t["clubName"].str ?: t["name"].str!!, t["abbreviation"].str ?: "", logo(id))
    }.sortedBy { it.name }

    /** The leagues a level's teams play in (the Stats API's standings are asked for by league). */
    fun leagueIds(teamsText: String): List<String> = parseJson(teamsText)["teams"].list.mapNotNull { it["league"]["id"].str }.distinct()

    /** Each table under its division's name, else its league's ([leagues]: a winter league has no divisions). */
    fun parseStandings(text: String, divisionsText: String?, teams: List<Team>, leagues: Map<String, String> = emptyMap()): List<StandingsGroup> {
        val byId = teams.associateBy { it.id }
        val divisions = parseJson(divisionsText ?: "")["divisions"].list.associate { (it["id"].str ?: "") to (it["name"].str ?: "") }
        return parseJson(text)["records"].list.mapNotNull { r ->
            val rows = r["teamRecords"].list.sortedBy { it["divisionRank"].str?.toIntOrNull() ?: 99 }.mapNotNull { tr ->
                val team = byId[tr["team"]["id"].str] ?: return@mapNotNull null
                StandingsRow(team, listOf(tr["wins"].str ?: "", tr["losses"].str ?: "", tr["winningPercentage"].str ?: "", tr["gamesBack"].str ?: "", tr["streak"]["streakCode"].str ?: ""))
            }
            if (rows.isEmpty()) null else StandingsGroup(divisions[r["division"]["id"].str] ?: leagues[r["league"]["id"].str] ?: "Standings", listOf("W", "L", "PCT", "GB", "STRK"), rows)
        }
    }

    fun parseRoster(text: String): List<RosterGroup> {
        val order = listOf("Pitcher" to "Pitchers", "Catcher" to "Catchers", "Infielder" to "Infielders", "Outfielder" to "Outfielders", "Two-Way Player" to "Two-Way Players")
        val all = parseJson(text)["roster"].list.mapNotNull { r ->
            val p = r["person"]; val id = p["id"].str ?: return@mapNotNull null
            val pos = r["position"]
            val hands = listOfNotNull(p["batSide"]["code"].str, p["pitchHand"]["code"].str).joinToString("/")
            (pos["type"].str ?: "") to RosterPlayer(id, p["fullName"].str ?: return@mapNotNull null, r["jerseyNumber"].str, headshot(id),
                listOfNotNull(pos["abbreviation"].str, hands.takeIf { it.isNotEmpty() }, p["currentAge"].str?.let { "Age $it" }).joinToString(" · "))
        }
        return order.mapNotNull { (type, title) -> all.filter { it.first == type }.map { it.second }.takeIf { it.isNotEmpty() }?.let { RosterGroup(title, it) } } +
            listOfNotNull(all.filter { (t, _) -> order.none { it.first == t } }.map { it.second }.takeIf { it.isNotEmpty() }?.let { RosterGroup("Others", it) })
    }

    fun parseTeamStats(text: String, group: String): List<Pair<String, String>> {
        val s = parseJson(text)["stats"][0]["splits"][0]["stat"]
        val keys = if (group == "pitching") listOf("ERA" to "era", "WHIP" to "whip", "Strikeouts" to "strikeOuts", "Walks Allowed" to "baseOnBalls")
            else listOf("Batting Average" to "avg", "Runs" to "runs", "Home Runs" to "homeRuns", "On-Base %" to "obp", "Slugging %" to "slg", "OPS" to "ops", "Stolen Bases" to "stolenBases")
        return keys.mapNotNull { (label, k) -> s[k].str?.let { label to it } }
    }

    fun isPitcher(personText: String?): Boolean = parseJson(personText ?: "")["people"][0]["primaryPosition"]["abbreviation"].str == "P"

    /**
     * A player's profile. Their team is the latest minor league one in their [careerText] (the Stats API's current team
     * can be a winter league's), and their level (the league they're followed in) that team's.
     */
    fun parseAthlete(personText: String, careerText: String?, opened: League): PlayerBio? {
        val p = parseJson(personText)["people"][0] ?: return null
        val id = p["id"].str ?: return null
        // no career given (a winter, independent or national team's player): his current team, in the league he was opened in
        val last = careerText?.let { parseJson(it)["stats"][0]["splits"].list.lastOrNull { s -> s["team"]["id"] != null } }
        val level = if (careerText == null) opened else levelOf(last["sport"]["id"].str) ?: opened
        val t = if (careerText == null) p["currentTeam"] else last["team"]
        val team = t["id"].str?.let { tid -> Team(level, tid, t["name"].str ?: "", t["name"].str ?: "", logo = logo(tid)) }
        val pos = p["primaryPosition"]
        val birth = listOfNotNull(p["birthCity"].str, p["birthStateProvince"].str ?: p["birthCountry"].str).joinToString(", ")
        val facts = listOf(
            "Age" to p["currentAge"].str, "Height" to p["height"].str, "Weight" to p["weight"].str?.let { "$it lbs" },
            "Bats/Throws" to listOfNotNull(p["batSide"]["code"].str, p["pitchHand"]["code"].str).joinToString("/").takeIf { it.isNotEmpty() },
            "Birthplace" to birth.takeIf { it.isNotEmpty() }, "Draft" to p["draftYear"].str,
            "MLB Debut" to p["mlbDebutDate"].str?.let { d -> runCatching { LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US)) }.getOrDefault(d) },
        ).mapNotNull { (k, v) -> v?.let { k to it } }
        return PlayerBio(id, level, p["fullName"].str ?: return null, headshot(id), team,
            listOfNotNull(p["primaryNumber"].str?.let { "#$it" }, pos["name"].str, team?.name).joinToString(" · "), facts, emptyList())
    }

    private fun levelOf(sportId: String?) = League.entries.firstOrNull { it.mlbSportId?.toString() == sportId }

    private val hitting = listOf("G" to "gamesPlayed", "AB" to "atBats", "R" to "runs", "H" to "hits", "HR" to "homeRuns", "RBI" to "rbi", "SB" to "stolenBases", "AVG" to "avg", "OBP" to "obp", "OPS" to "ops")
    private val pitching = listOf("G" to "gamesPlayed", "GS" to "gamesStarted", "W" to "wins", "L" to "losses", "IP" to "inningsPitched", "K" to "strikeOuts", "BB" to "baseOnBalls", "ERA" to "era", "WHIP" to "whip")
    private fun columns(group: String) = if (group == "pitching") pitching else hitting

    /** This season, a row per level they've played at. */
    fun parseSeason(text: String, group: String, year: Int = LocalDate.now().year): StatTable? {
        val cols = columns(group)
        val rows = parseJson(text)["stats"][0]["splits"].list.filter { it["team"]["id"] != null }.map { s ->
            StatRow("${s["sport"]["abbreviation"].str ?: ""} ${s["team"]["name"].str ?: ""}".trim(), cols.map { (_, k) -> s["stat"][k].str ?: "" })
        }
        return if (rows.isEmpty()) null else StatTable("$year Season", cols.map { it.first }, rows)
    }

    /** This season's games, newest first: the opponent, then the line; a row opens its game. */
    fun parseGameLog(text: String, group: String, year: Int = LocalDate.now().year): StatTable? {
        val cols = if (group == "pitching") listOf("IP" to "inningsPitched", "H" to "hits", "ER" to "earnedRuns", "BB" to "baseOnBalls", "K" to "strikeOuts", "ERA" to "era")
            else listOf("AB" to "atBats", "R" to "runs", "H" to "hits", "HR" to "homeRuns", "RBI" to "rbi", "BB" to "baseOnBalls", "K" to "strikeOuts", "AVG" to "avg")
        val rows = parseJson(text)["stats"][0]["splits"].list.mapNotNull { s ->
            val date = s["date"].str?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val opp = s["opponent"]["name"].str ?: ""
            StatRow("${date.monthValue}/${date.dayOfMonth} ${if (s["isHome"].bool) "vs" else "@"} ${opp.substringAfterLast(' ')}",
                cols.map { (_, k) -> s["stat"][k].str ?: "" }, playerId = s["game"]["gamePk"].str)
        }.asReversed()
        return if (rows.isEmpty()) null else StatTable("$year Game Log", cols.map { it.first }, rows)
    }

    /**
     * Every season, newest first, a row per team they played for: the season and team ("2025 Cardinals": a season can
     * have several; its short name when the answer has it, as a career asked for with hydrate=team does), then the
     * level ("MLB", "AAA") and the line.
     */
    fun parseCareer(text: String, group: String): StatTable? {
        val cols = columns(group)
        val rows = parseJson(text)["stats"][0]["splits"].list.filter { it["team"]["id"] != null }.map { s ->
            val t = s["team"]
            StatRow("${s["season"].str ?: ""} ${t["teamName"].str ?: t["name"].str?.substringAfterLast(' ') ?: ""}",
                listOf(s["sport"]["abbreviation"].str ?: "") + cols.map { (_, k) -> s["stat"][k].str ?: "" })
        }.asReversed()
        return if (rows.isEmpty()) null else StatTable("Career", listOf("Level") + cols.map { it.first }, rows)
    }

    /** Players found, at the level of their current team (those not on a minor league team are left to ESPN). */
    fun parsePeopleSearch(text: String, levelOf: Map<String, League>): List<Found> = parseJson(text)["people"].list.mapNotNull { p ->
        val id = p["id"].str ?: return@mapNotNull null
        val team = p["currentTeam"]
        val level = levelOf[team["id"].str] ?: return@mapNotNull null
        Found.PlayerHit(id, p["fullName"].str ?: return@mapNotNull null, listOfNotNull(team["name"].str, level.title).joinToString(" · "), headshot(id), level)
    }

    private fun ordinal(n: Int) = "$n" + when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }
}
