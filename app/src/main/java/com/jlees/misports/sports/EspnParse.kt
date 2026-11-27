// Reading ESPN's public JSON into mi. Sports' models. Pure functions (no network, no Android): each takes the text a
// URL in Espn.kt returned. ESPN's answers differ by sport and change without notice, so everything is read leniently:
// a missing field means a blank, never a crash, and an event that can't be read is skipped.
package com.jlees.misports.sports

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

// ---- lenient JSON reading: o["a"] is null for anything missing or of the wrong type

private val json = Json { ignoreUnknownKeys = true; isLenient = true }
internal fun parseJson(text: String): JsonElement? = runCatching { json.parseToJsonElement(text) }.getOrNull()
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)
internal val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
/** Text, from a string or a number ("7" and 7 both read "7"); a blank is null. */
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
internal val JsonElement?.bool: Boolean get() = (this as? JsonPrimitive)?.contentOrNull == "true"
internal val JsonElement?.num: Double? get() = (this as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

/** An ESPN time ("2026-11-26T21:25Z", "2026-11-25T22:00:00.000+00:00") in ms; 0 when it can't be read. */
internal fun espnTime(s: String?): Long = s?.let { runCatching { OffsetDateTime.parse(it, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() } ?: 0L

/** A logo, preferring the plain one ("default" rel) from a logos list, else a single logo field. */
private fun logoOf(t: JsonElement?): String? =
    t["logo"].str ?: t["logos"].list.firstOrNull { l -> l["rel"].list.any { it.str == "default" } }?.get("href").str ?: t["logos"][0]["href"].str

/** A display score: a plain value, or {value, displayValue} (team schedules). */
private fun scoreOf(e: JsonElement?): String? = (e as? JsonObject)?.let { it["displayValue"].str ?: it["value"].num?.let { v -> v.toLong().toString() } } ?: e.str

/** "-3" as "−3": a real minus sign reads better next to numbers. */
internal fun minus(s: String) = s.replace(Regex("(^|\\s)-(?=\\d)"), "$1−")

// ---- scoreboards

/** A league's scoreboard (…/scoreboard?dates=YYYYMMDD): every game, match or event on it. */
fun parseScoreboard(text: String, league: League): List<Game> {
    val root = parseJson(text) ?: return emptyList()
    return root["events"].list.flatMap { e -> runCatching { gamesOfEvent(e, league) }.getOrDefault(emptyList()) }
}

/** An event's games: one for a team game; one per match or bout (tennis, MMA); one leaderboard for golf or a race weekend. */
internal fun gamesOfEvent(e: JsonElement, league: League): List<Game> {
    val name = e["name"].str ?: e["shortName"].str
    return when (league.kind) {
        Kind.TEAMS -> listOfNotNull(gameOf(e["competitions"][0] ?: return emptyList(), league, e["id"].str ?: return emptyList(), e["status"], null))
        Kind.MATCHES -> {
            val groups = e["groupings"].list
            val comps = if (groups.isNotEmpty()) groups.flatMap { g -> g["competitions"].list.map { it to g["grouping"]["displayName"].str } }
                else e["competitions"].list.map { it to null }
            comps.mapNotNull { (c, group) ->
                val kind = c["type"]["text"].str ?: group // "Men's Singles"; MMA's type is the weight class
                val round = c["round"]["displayName"].str
                gameOf(c, league, c["id"].str ?: return@mapNotNull null, e["status"], listOfNotNull(name, kind, round).joinToString(" · "))
            }
        }
        Kind.FIELD -> {
            // a race weekend has several sessions: the one on now, else the next, else the last
            val comps = e["competitions"].list
            val c = comps.firstOrNull { it["status"]["type"]["state"].str == "in" }
                ?: comps.firstOrNull { it["status"]["type"]["state"].str == "pre" } ?: comps.lastOrNull() ?: return emptyList()
            val session = c["type"]["abbreviation"].str?.takeIf { comps.size > 1 }
            listOfNotNull(gameOf(c, league, e["id"].str ?: return emptyList(), e["status"], listOfNotNull(name, session).joinToString(" · ")))
        }
    }
}

/** One competition as a game; [fallbackStatus]: the event's status, when the competition has none of its own. */
internal fun gameOf(c: JsonElement, league: League, id: String, fallbackStatus: JsonElement?, title: String?): Game? {
    val st = c["status"]?.takeIf { it["type"] != null } ?: fallbackStatus
    val type = st["type"]
    val state = when (type["state"].str) { "in" -> GameState.LIVE; "post" -> GameState.FINAL; else -> GameState.PRE }
    var sides = c["competitors"].list.mapNotNull { sideOf(it, league.kind) }
    if (league.kind == Kind.FIELD) sides = sides.sortedBy { it.place?.filter(Char::isDigit)?.toIntOrNull() ?: Int.MAX_VALUE }
    val odds = c["odds"][0]?.let { o ->
        listOfNotNull(o["details"].str?.let(::minus), o["overUnder"].str?.let { "O/U $it" }).joinToString(" · ").takeIf { it.isNotEmpty() }
    }
    val note = c["notes"][0]["headline"].str
    return Game(
        id = id, league = league, start = espnTime(c["date"].str ?: c["startDate"].str), state = state,
        status = type["shortDetail"].str ?: type["detail"].str ?: type["description"].str ?: "",
        detail = type["detail"].str ?: type["description"].str ?: "",
        sides = sides,
        odds = odds.takeIf { state == GameState.PRE },
        title = title ?: note,
        venue = c["venue"]["fullName"].str,
        tv = c["broadcasts"].list.flatMap { b -> b["names"].list.mapNotNull { it.str } }.ifEmpty { listOfNotNull(c["broadcast"].str) }.joinToString(", ").takeIf { it.isNotEmpty() },
        situation = if (state == GameState.LIVE) situationOf(c["situation"], league) else null,
        possession = c["situation"]["possession"].str,
    )
}

/** One competitor: a team, a player, a pair (tennis doubles), or a golfer or driver with their place. */
private fun sideOf(k: JsonElement, kind: Kind): Side? {
    val t = k["team"]; val a = k["athlete"]; val r = k["roster"]
    val id = k["id"].str ?: t["id"].str ?: a["id"].str ?: return null
    val name = t["displayName"].str ?: a["displayName"].str ?: r["displayName"].str ?: return null
    val short = t["shortDisplayName"].str ?: a["shortName"].str ?: r["shortDisplayName"].str ?: name
    val sets = k["linescores"].list.takeIf { kind == Kind.MATCHES }?.mapNotNull { l ->
        l["value"].num?.toLong()?.toString()?.let { v -> l["tiebreak"].num?.let { tb -> v + superscript(tb.toLong()) } ?: v }
    }.orEmpty()
    return Side(
        id = id, name = name, short = short,
        abbrev = t["abbreviation"].str ?: a["shortName"].str?.substringAfterLast(' ') ?: short,
        logo = logoOf(t) ?: a["headshot"]["href"].str ?: a["flag"]["href"].str ?: r["athletes"][0]["flag"]["href"].str,
        score = scoreOf(k["score"]),
        winner = k["winner"].bool, home = k["homeAway"].str == "home",
        record = k["records"][0]["summary"].str ?: k["record"][0]["displayValue"].str,
        rank = (k["curatedRank"]["current"].num ?: k["rank"].num)?.toInt()?.takeIf { it in 1..50 },
        color = t["color"].str,
        sets = sets,
        place = if (kind != Kind.FIELD) null else k["status"]["position"]["displayName"].str ?: k["order"].num?.toInt()?.toString(),
    )
}

private fun superscript(n: Long) = n.toString().map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it - '0'] }.joinToString("")

/** While live: a baseball count and runners ("1-2, 2 outs · 1st & 3rd"), else the last play. */
private fun situationOf(s: JsonElement?, league: League): String? {
    if (s == null) return null
    if (league == League.MLB && s["outs"] != null) {
        val bases = listOf("onFirst" to "1st", "onSecond" to "2nd", "onThird" to "3rd").filter { s[it.first].bool }.map { it.second }
        val count = "${s["balls"].num?.toInt() ?: 0}-${s["strikes"].num?.toInt() ?: 0}, ${s["outs"].num?.toInt() ?: 0} out${if (s["outs"].num?.toInt() == 1) "" else "s"}"
        return if (bases.isEmpty()) count else "$count · ${if (bases.size == 3) "Bases loaded" else bases.joinToString(" & ")}"
    }
    return s["lastPlay"]["text"].str ?: s["downDistanceText"].str
}

// ---- a game's page (…/summary?event=)

fun parseSummary(text: String, league: League): GameDetail? {
    val r = parseJson(text) ?: return null
    val hc = r["header"]["competitions"][0] ?: return null
    val game = gameOf(hc, league, r["header"]["id"].str ?: hc["id"].str ?: return null, null, null) ?: return null

    // players' stats: most sports give boxscore.players; soccer gives rosters with each player's stats
    val box = r["boxscore"]["players"].list.map { p ->
        val team = p["team"]["abbreviation"].str ?: p["team"]["displayName"].str ?: ""
        team to p["statistics"].list.mapNotNull { g ->
            val labels = g["labels"].list.mapNotNull { it.str }
            val rows = g["athletes"].list.mapNotNull { a ->
                val stats = a["stats"].list.map { it.str ?: "" }
                if (stats.isEmpty()) null else StatRow(a["athlete"]["shortName"].str ?: a["athlete"]["displayName"].str ?: return@mapNotNull null, stats, a["athlete"]["id"].str)
            }
            if (rows.isEmpty()) null else StatTable(titleCase(g["name"].str ?: g["text"].str ?: ""), labels, rows)
        }
    }.ifEmpty { r["rosters"].list.map { ro -> (ro["team"]["abbreviation"].str ?: "") to listOfNotNull(rosterTable(ro["roster"].list)) } }

    // team stats come as one list per team; line them up away | home by label
    val teamBlocks = r["boxscore"]["teams"].list
    val homeId = game.home?.id
    val homeBlock = teamBlocks.firstOrNull { it["team"]["id"].str == homeId } ?: teamBlocks.getOrNull(1)
    val awayBlock = teamBlocks.firstOrNull { it !== homeBlock }
    val homeStats = homeBlock["statistics"].list.associate { (it["label"].str ?: it["name"].str ?: "") to (it["displayValue"].str ?: "") }
    val teamStats = awayBlock["statistics"].list.mapNotNull { s ->
        val label = s["label"].str ?: s["name"].str ?: return@mapNotNull null
        Triple(label, s["displayValue"].str ?: "", homeStats[label] ?: "")
    }

    val leaders = r["leaders"].list.flatMap { t ->
        val abbrev = t["team"]["abbreviation"].str ?: ""
        t["leaders"].list.mapNotNull { cat ->
            val top = cat["leaders"][0] ?: return@mapNotNull null
            Leader(cat["displayName"].str ?: "", top["athlete"]["shortName"].str ?: top["athlete"]["displayName"].str ?: return@mapNotNull null, top["displayValue"].str ?: "", top["athlete"]["id"].str, abbrev)
        }
    }

    // plays: a flat list (basketball, hockey, baseball), drives of plays (football), or key events (soccer)
    val rawPlays = r["plays"].list.ifEmpty {
        (r["drives"]["previous"].list + listOfNotNull(r["drives"]["current"])).flatMap { it["plays"].list }
    }.ifEmpty { r["keyEvents"].list }
    val plays = rawPlays.mapIndexedNotNull { i, p ->
        val t = p["text"].str ?: return@mapIndexedNotNull null
        val period = p["period"]["displayValue"].str ?: p["period"]["number"].num?.toInt()?.let { periodName(league, it) }
        val clock = p["clock"]["displayValue"].str
        val away = p["awayScore"].num?.toInt(); val home = p["homeScore"].num?.toInt()
        Play(p["id"].str ?: "#$i", t, listOfNotNull(period, clock).joinToString(" "), p["scoringPlay"].bool, if (away != null && home != null) "$away-$home" else null, p["team"]["id"].str)
    }.distinctBy { it.id }.asReversed()

    val pc = r["pickcenter"][0] ?: r["odds"][0]
    val odds = pc?.let {
        OddsFull(
            provider = it["provider"]["name"].str ?: "",
            line = it["details"].str?.let(::minus),
            overUnder = it["overUnder"].str,
            awayMoneyline = it["awayTeamOdds"]["moneyLine"].num?.let(::signed),
            homeMoneyline = it["homeTeamOdds"]["moneyLine"].num?.let(::signed),
        )
    }

    val info = listOfNotNull(
        r["gameInfo"]["venue"]["fullName"].str?.let { v -> listOfNotNull(v, r["gameInfo"]["venue"]["address"]["city"].str).joinToString(", ") },
        r["gameInfo"]["attendance"].num?.takeIf { it > 0 }?.let { "Attendance ${"%,d".format(it.toLong())}" },
        game.tv?.let { "On $it" },
    )
    return GameDetail(game, box, teamStats, leaders, plays, odds, r["winprobability"].list.mapNotNull { it["homeWinPercentage"].num?.toFloat() }, info)
}

private fun rosterTable(roster: List<JsonElement>): StatTable? {
    val players = roster.filter { it["athlete"] != null }
    if (players.isEmpty()) return null
    val labels = players.firstNotNullOfOrNull { p -> p["stats"].list.takeIf { it.isNotEmpty() } }?.mapNotNull { it["abbreviation"].str }.orEmpty()
    return StatTable("Lineup", listOf("POS") + labels, players.map { p ->
        val stats = p["stats"].list.map { it["displayValue"].str ?: "" }
        StatRow(
            (if (p["starter"].bool) "" else "· ") + (p["athlete"]["displayName"].str ?: ""),
            listOf(p["position"]["abbreviation"].str ?: "") + stats, p["athlete"]["id"].str,
        )
    })
}

private fun signed(v: Double) = v.toLong().let { if (it > 0) "+$it" else "−${-it}" }

/** "passing" → "Passing"; "defensive" → "Defensive". */
private fun titleCase(s: String) = s.replaceFirstChar { it.uppercase() }

/** A period's name: "Q3", "P2", "2nd Half", "Top 5". */
internal fun periodName(league: League, n: Int) = when (league.sport) {
    "football", "basketball" -> if (league == League.MCBB) (if (n <= 2) "H$n" else "OT${n - 2}") else if (n <= 4) "Q$n" else "OT${if (n > 5) n - 4 else ""}"
    "hockey" -> if (n <= 3) "P$n" else "OT"
    "soccer" -> if (n == 1) "1st Half" else if (n == 2) "2nd Half" else "ET"
    "baseball" -> "Inn $n"
    else -> "$n"
}

// ---- a team's page

fun parseTeamInfo(text: String, league: League): TeamInfo? {
    val t = parseJson(text)["team"] ?: return null
    return TeamInfo(teamOf(t, league) ?: return null, t["record"]["items"][0]["summary"].str, t["standingSummary"].str)
}

internal fun teamOf(t: JsonElement?, league: League): Team? {
    val id = t["id"].str ?: return null
    return Team(league, id, t["displayName"].str ?: t["name"].str ?: return null, t["shortDisplayName"].str ?: t["name"].str ?: "", t["abbreviation"].str ?: "", logoOf(t), t["color"].str)
}

/** Every team in a league (…/teams), sorted by name. */
fun parseTeams(text: String, league: League): List<Team> =
    parseJson(text)["sports"][0]["leagues"][0]["teams"].list.mapNotNull { teamOf(it["team"], league) }.sortedBy { it.name }

/** A team's season (…/teams/{id}/schedule): past results and games to come, in order. */
fun parseSchedule(text: String, league: League): List<Game> =
    parseJson(text)["events"].list.mapNotNull { e -> runCatching { gamesOfEvent(e, league).firstOrNull() }.getOrNull() }.sortedBy { it.start }

/** A team's players (…/teams/{id}/roster): grouped by unit (football) or position. */
fun parseRoster(text: String): List<RosterGroup> {
    val athletes = parseJson(text)["athletes"].list
    fun player(a: JsonElement) = RosterPlayer(
        a["id"].str ?: "", a["displayName"].str ?: a["fullName"].str ?: "", a["jersey"].str, a["position"]["abbreviation"].str, a["headshot"]["href"].str,
        listOfNotNull(a["position"]["displayName"].str, a["displayHeight"].str, a["displayWeight"].str, a["age"].num?.let { "Age ${it.toInt()}" }).joinToString(" · "),
    )
    if (athletes.firstOrNull()?.get("items") != null)
        return athletes.map { g -> RosterGroup(unitName(g["position"].str ?: ""), g["items"].list.map(::player).distinctBy { it.id }) }.filter { it.players.isNotEmpty() }
    // by position, named in full ("Guards", not "G")
    return athletes.groupBy { it["position"]["displayName"].str ?: "" }
        .map { (pos, ps) -> RosterGroup(if (pos.isEmpty()) "Players" else if (pos.endsWith("s")) pos else "${pos}s", ps.map(::player).distinctBy { it.id }.sortedBy { it.name }) }
}

/** A roster group's name: "specialTeam" → "Special Teams"; anything new is split at its capitals ("practiceSquad" → "Practice Squad"). */
private fun unitName(s: String) = when (s) {
    "specialTeam" -> "Special Teams"
    "injuredReserveOrOut" -> "Injured Reserve"
    else -> titleCase(s.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "))
}

/** A team's injury report, from the league's list (…/injuries). */
fun parseInjuries(text: String, teamId: String): List<Injury> =
    parseJson(text)["injuries"].list.firstOrNull { it["id"].str == teamId }?.get("injuries").list.map { i ->
        Injury(i["athlete"]["displayName"].str ?: "", i["status"].str ?: "", i["shortComment"].str ?: "", i["athlete"]["links"][0]["href"].str?.let { Regex("/id/(\\d+)").find(it)?.groupValues?.get(1) })
    }.distinctBy { it.playerId ?: it.name }

/** A team's season stats (…/teams/{id}/statistics): the general and offensive figures, label → value. */
fun parseTeamStats(text: String): List<Pair<String, String>> =
    parseJson(text)["results"]["stats"]["categories"].list.flatMap { c -> c["stats"].list.mapNotNull { s -> (s["displayName"].str ?: return@mapNotNull null) to (s["displayValue"].str ?: "") } }
        .distinctBy { it.first }

/** Headlines (…/news?team= or a player's overview). */
fun parseNews(text: String): List<Article> = articles(parseJson(text)["articles"].list)

/** Headlines, each once (ESPN's feeds repeat a story under several categories). */
private fun articles(list: List<JsonElement>) = list.mapNotNull { a ->
    Article(a["headline"].str ?: return@mapNotNull null, a["description"].str ?: "", espnTime(a["published"].str ?: a["lastModified"].str),
        a["links"]["web"]["href"].str, a["images"][0]["url"].str)
}.distinctBy { it.url ?: it.headline }

// ---- standings (…/apis/v2/…/standings)

/** The columns worth showing, in this order, of whatever a league's standings have. */
private val STANDINGS_COLUMNS = listOf("GP", "W", "L", "T", "D", "OTL", "PCT", "GD", "PTS", "P", "GB", "STRK")

fun parseStandings(text: String, league: League): List<StandingsGroup> {
    val out = ArrayList<StandingsGroup>()
    fun walk(node: JsonElement?, title: String) {
        val entries = node["standings"]["entries"].list
        if (entries.isNotEmpty()) {
            val present = entries[0]["stats"].list.mapNotNull { it["abbreviation"].str }.toSet()
            val cols = STANDINGS_COLUMNS.filter { it in present }
            val rows = entries.mapNotNull { e ->
                val byAbbrev = e["stats"].list.associate { (it["abbreviation"].str ?: "") to (it["displayValue"].str ?: "") }
                StandingsRow(teamOf(e["team"], league) ?: return@mapNotNull null, cols.map { byAbbrev[it] ?: "" })
            }
            out += StandingsGroup(node["name"].str ?: title, cols, rows)
        }
        node["children"].list.forEach { walk(it, it["name"].str ?: title) }
    }
    walk(parseJson(text), league.title)
    return out
}

// ---- a player's page (site.web.api…/common/v3/…/athletes/{id}[/overview|/gamelog|/stats])

fun parseAthlete(text: String, league: League): PlayerBio? {
    val a = parseJson(text)["athlete"] ?: return null
    val team = teamOf(a["team"], league)
    val headline = listOfNotNull(a["displayJersey"].str ?: a["jersey"].str?.let { "#$it" }, a["position"]["displayName"].str, team?.name).joinToString(" · ")
    val facts = listOf(
        "Age" to a["age"].str, "Height" to a["displayHeight"].str, "Weight" to a["displayWeight"].str,
        "Born" to a["displayBirthPlace"].str, "Experience" to a["displayExperience"].str,
        "College" to a["college"]["name"].str, "Draft" to a["displayDraft"].str,
    ).mapNotNull { (k, v) -> v?.let { k to it } }
    val season = a["statsSummary"]["statistics"].list.mapNotNull { s -> (s["shortDisplayName"].str ?: s["displayName"].str ?: return@mapNotNull null) to (s["displayValue"].str ?: "") }
    return PlayerBio(a["id"].str ?: return null, league, a["displayName"].str ?: return null, a["headshot"]["href"].str, team, headline, facts, season)
}

/** A player's overview: this season's stats table, and headlines. */
fun parseOverview(text: String): Pair<StatTable?, List<Article>> {
    val r = parseJson(text)
    val s = r["statistics"]
    val labels = s["labels"].list.mapNotNull { it.str }
    val table = s["splits"].list.map { StatRow(it["displayName"].str ?: "", it["stats"].list.map { v -> v.str ?: "" }) }
        .takeIf { it.isNotEmpty() && labels.isNotEmpty() }?.let { StatTable(s["displayName"].str ?: "Stats", labels, it) }
    return table to articles(r["news"].list)
}

/** A player's game log: one row per game ("vs MIA · W 111-104"), newest first. */
fun parseGameLog(text: String): StatTable? {
    val r = parseJson(text) ?: return null
    val labels = r["labels"].list.mapNotNull { it.str }
    val meta = r["events"]
    val rows = r["seasonTypes"].list.flatMap { st -> st["categories"].list.flatMap { c -> c["events"].list } }.mapNotNull { e ->
        val m = meta[e["eventId"].str ?: return@mapNotNull null]
        val date = espnTime(m["gameDate"].str)
        val name = listOfNotNull(m["atVs"].str, m["opponent"]["abbreviation"].str, m["gameResult"].str?.let { res -> "$res ${m["score"].str ?: ""}".trim() }).joinToString(" ")
        date to StatRow(name, e["stats"].list.map { it.str ?: "" })
    }.sortedByDescending { it.first }.map { it.second }
    return if (rows.isEmpty() || labels.isEmpty()) null else StatTable("Game Log", labels, rows)
}

/** A player's career, season by season (each table one kind: averages, totals…). */
fun parseCareer(text: String): List<StatTable> = parseJson(text)["categories"].list.mapNotNull { c ->
    val labels = c["labels"].list.mapNotNull { it.str }
    val rows = c["statistics"].list.map { s -> StatRow(s["season"]["displayName"].str ?: "", s["stats"].list.map { it.str ?: "" }) }.asReversed()
    if (rows.isEmpty() || labels.isEmpty()) null else StatTable(c["displayName"].str ?: "", labels, rows)
}

// ---- search (site.web.api…/apis/search/v2)

fun parseSearch(text: String): List<Found> = parseJson(text)["results"].list.flatMap { r ->
    val type = r["type"].str
    if (type != "team" && type != "player") return@flatMap emptyList()
    r["contents"].list.mapNotNull { c ->
        val league = League.of(c["sport"].str, c["defaultLeagueSlug"].str) ?: return@mapNotNull null
        val uid = c["uid"].str ?: return@mapNotNull null
        val image = c["image"]["default"].str
        if (type == "team") {
            val id = Regex("~t:([\\w-]+)").find(uid)?.groupValues?.get(1) ?: return@mapNotNull null
            Found.TeamHit(Team(league, id, c["displayName"].str ?: return@mapNotNull null, logo = image), league.title)
        } else {
            val id = Regex("~a:(\\d+)").find(uid)?.groupValues?.get(1) ?: return@mapNotNull null
            Found.PlayerHit(id, c["displayName"].str ?: return@mapNotNull null, listOfNotNull(c["subtitle"].str, league.short).joinToString(" · "), image, league)
        }
    }
}.distinctBy { it.key }
