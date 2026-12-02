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
import kotlinx.serialization.json.decodeFromStream
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

// ---- lenient JSON reading: o["a"] is null for anything missing or of the wrong type

private val json = Json { ignoreUnknownKeys = true; isLenient = true }
internal fun parseJson(text: String): JsonElement? = runCatching { json.parseToJsonElement(text) }.getOrNull()
/** JSON read as it arrives: a whole month of a league's scoreboard is megabytes, so no string of it all first. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
internal fun parseJson(input: java.io.InputStream): JsonElement? = runCatching { json.decodeFromStream(JsonElement.serializer(), input) }.getOrNull()
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal operator fun JsonElement?.get(i: Int): JsonElement? = (this as? JsonArray)?.getOrNull(i)
internal val JsonElement?.list: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
/** Text, from a string or a number ("7" and 7 both read "7"); a blank is null. */
// trimmed: ESPN's text sometimes starts with a space (a play's " (Shotgun) …"), which would show at the start of a line
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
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
fun parseScoreboard(text: String, league: League): List<Game> = parseScoreboard(parseJson(text), league)

/** The same, from JSON already read. */
fun parseScoreboard(root: JsonElement?, league: League): List<Game> {
    if (root == null) return emptyList()
    return root["events"].list.flatMap { e -> runCatching { gamesOfEvent(e, league) }.getOrDefault(emptyList()) }
}

/** An event's games: one for a team game; one per match or bout (tennis, MMA); one leaderboard for golf or a race weekend. */
internal fun gamesOfEvent(e: JsonElement, league: League): List<Game> {
    val name = e["name"].str ?: e["shortName"].str
    return when (league.kind) {
        Kind.TEAMS -> listOfNotNull(gameOf(e["competitions"][0] ?: return emptyList(), league, e["id"].str ?: return emptyList(), e["status"], null)?.let { g ->
            // the season it's in, and where a postseason game sits: from its season's slug where that names its round (a
            // cup's "second-round", MLS's "eastern-conference-playoffs---round-one", college baseball's "super-regionals",
            // whose notes are results: "SEA win series 2-0"), else from ESPN's note for it (its conference or region, its
            // round). A postseason is ESPN's season type 3, or a season whose slug says it's one (MLS's, NWSL's)
            val slug = e["season"]["slug"].str?.takeIf { it.isNotBlank() && !it.startsWith("regular") && it !in plainSeasons }
            val (draw, round) = placeFromNote(if (slug != null) null else g.title, slug)
            val post = e["season"]["type"].str == "3" || slug?.let { postSlug.containsMatchIn(it) } == true
            g.copy(season = e["season"]["year"].str?.toIntOrNull(), postseason = post,
                draw = draw.takeIf { post || league.cup }, round = round.takeIf { post || league.cup })
        })
        Kind.MATCHES -> {
            val groups = e["groupings"].list
            val comps = if (groups.isNotEmpty()) groups.flatMap { g -> g["competitions"].list.map { it to g["grouping"]["displayName"].str } }
                else e["competitions"].list.map { it to null }
            comps.mapNotNull { (c, group) ->
                val kind = c["type"]["text"].str ?: group // "Men's Singles"; MMA's type is the weight class
                val round = c["round"]["displayName"].str
                gameOf(c, league, c["id"].str ?: return@mapNotNull null, e["status"], listOfNotNull(name, kind, round).joinToString(" · "))
                    // qualifying as a draw of its own ("Men's Singles Qualifying"), so the main draw is the bracket
                    ?.copy(eventId = e["id"].str, draw = if (round?.startsWith("Qualifying") == true) "$kind Qualifying".trim() else kind,
                        round = round?.removePrefix("Qualifying ")?.replaceFirstChar { it.uppercase() })
            }
        }
        Kind.FIELD -> {
            // a race weekend has several sessions: the one on now, else the next, else the last
            val comps = e["competitions"].list
            val c = comps.firstOrNull { it["status"]["type"]["state"].str == "in" }
                ?: comps.firstOrNull { it["status"]["type"]["state"].str == "pre" } ?: comps.lastOrNull() ?: return emptyList()
            val session = c["type"]["abbreviation"].str?.takeIf { comps.size > 1 }
            listOfNotNull(gameOf(c, league, e["id"].str ?: return emptyList(), e["status"], listOfNotNull(name, session).joinToString(" · "))?.copy(eventId = e["id"].str))
        }
    }
}

/** One competition as a game; [fallbackStatus]: the event's status, when the competition has none of its own. */
internal fun gameOf(c: JsonElement, league: League, id: String, fallbackStatus: JsonElement?, title: String?): Game? {
    val st = c["status"]?.takeIf { it["type"] != null } ?: fallbackStatus
    val type = st["type"]
    val state = when (type["state"].str) { "in" -> GameState.LIVE; "post" -> GameState.FINAL; else -> GameState.PRE }
    var sides = c["competitors"].list.mapNotNull { sideOf(it, league) }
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
        diamond = if (state == GameState.LIVE && league == League.MLB) diamondOf(c["situation"]) else null,
    )
}

/** One competitor: a team, a player, a pair (tennis doubles), or a golfer or driver with their place. */
private fun sideOf(k: JsonElement, league: League): Side? {
    val kind = league.kind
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
        // a player's photo: ESPN's tennis scoreboards name only their flag, so its usual place for the photo, the flag
        // behind it for a player without one (a doubles pair keeps its flags)
        logo = logoOf(t) ?: a["headshot"]["href"].str
            // (the athlete's id is the competitor's: ESPN's athlete object has none)
            ?: (a["id"].str ?: id.takeIf { a != null })?.let { withFallback(headshotUrl(league, it), a["flag"]["href"].str) } ?: r["athletes"][0]["flag"]["href"].str,
        score = scoreOf(k["score"]),
        winner = k["winner"].bool, home = k["homeAway"].str == "home",
        record = k["records"][0]["summary"].str ?: k["record"][0]["displayValue"].str,
        rank = (k["curatedRank"]["current"].num ?: k["rank"].num)?.toInt()?.takeIf { it in 1..50 },
        seed = k["seed"].num?.toInt()?.takeIf { it in 1..128 } ?: (k["curatedRank"]["current"].num?.toInt()?.takeIf { kind == Kind.MATCHES && it in 1..64 }),
        sets = sets,
        periods = k["linescores"].list.takeIf { kind == Kind.TEAMS }?.mapNotNull { l -> l["displayValue"].str ?: l["value"].num?.toLong()?.toString() }.orEmpty(),
        place = if (kind != Kind.FIELD) null else k["status"]["position"]["displayName"].str ?: k["order"].num?.toInt()?.toString(),
        color = t["color"].str, altColor = t["alternateColor"].str,
    )
}

private fun superscript(n: Long) = n.toString().map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it - '0'] }.joinToString("")

/** A live baseball game's bases, count and outs; null when the situation has none of them. */
internal fun diamondOf(s: JsonElement?): Diamond? {
    if (s == null || s["outs"] == null) return null
    return Diamond(s["onFirst"].bool, s["onSecond"].bool, s["onThird"].bool, s["balls"].num?.toInt() ?: 0, s["strikes"].num?.toInt() ?: 0, s["outs"].num?.toInt() ?: 0)
}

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

/** "passing" → "Passing"; "defensive" → "Defensive". */
internal fun titleCase(s: String) = s.replaceFirstChar { it.uppercase() }

// ---- a team's page

fun parseTeamInfo(text: String, league: League): TeamInfo? {
    val t = parseJson(text)["team"] ?: return null
    return TeamInfo(teamOf(t, league) ?: return null, t["record"]["items"][0]["summary"].str, t["standingSummary"].str)
}

internal fun teamOf(t: JsonElement?, league: League): Team? {
    val id = t["id"].str ?: return null
    return Team(league, id, t["displayName"].str ?: t["name"].str ?: return null, t["shortDisplayName"].str ?: t["name"].str ?: "", t["abbreviation"].str ?: "", logoOf(t))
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
        a["id"].str ?: "", a["displayName"].str ?: a["fullName"].str ?: "", a["jersey"].str, a["headshot"]["href"].str,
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
            // ESPN lists a table as it likes (an NBA conference worst first): by its seed, else its win percentage
            fun stat(e: JsonElement?, name: String) = e["stats"].list.firstOrNull { it["name"].str == name }?.get("value").num
            val seeded = entries.all { stat(it, "playoffSeed") != null }
            val sorted = when {
                seeded -> entries.sortedBy { stat(it, "playoffSeed") }
                entries.all { stat(it, "winPercent") != null } -> entries.sortedByDescending { stat(it, "winPercent") }
                else -> entries
            }
            val rows = sorted.mapNotNull { e ->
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

/**
 * Where ESPN keeps [id]'s photo when an answer leaves it out (a tennis or golf profile names none, though search shows
 * one): its image server's folder for the sport (team sports by league: nba, wnba, college-football; the rest by sport:
 * soccer, tennis, golf, mma, racing's "rpm"). Where it has none, the image fails and the monogram shows, as before.
 */
/**
 * Where a game sits in a postseason or cup, from ESPN's note for it ([note]) or, failing that, its round's slug
 * ([slug]: a cup's "second-round"): its draw (a conference, a region, or null for what has none) and its round.
 * "NFC Wild Card Playoffs" → NFC, Wild Card; "East 1st Round - Game 6" → East, 1st Round; "NCAA Men's Basketball
 * Championship - West Region - First Four" → West Region, First Four; "... - Final Four" → none, Final Four; "College
 * Football Playoff Semifinal at the Peach Bowl" → College Football Playoff, Semifinal; "ALDS - Game 1" → AL, Division
 * Series; a bowl's or a final's name → none, that name.
 */
fun placeFromNote(note: String?, slug: String? = null): Pair<String?, String?> {
    val n = note?.replace(Regex(" - Game \\d+$"), "")?.trim()?.let(::unshouted) ?: return placeFromSlug(slug)
    val parts = n.split(" - ")
    if (parts.size >= 3) return parts[parts.size - 2] to parts.last()
    if (parts.size == 2) return (if ("Championship" in parts[0] || "Tournament" in parts[0]) null else parts[0]) to parts[1]
    Regex("^College Football Playoff (.+?)(?: at the .*| Presented by .*)?$").find(n)?.let { return "College Football Playoff" to it.groupValues[1].removeSuffix(" Game") }
    Regex("^([AN]L)(DS|CS)$").find(n)?.let { return it.groupValues[1] to if (it.groupValues[2] == "DS") "Division Series" else "Championship Series" }
    Regex("^(AFC|NFC|AL|NL|East|West|Eastern Conference|Western Conference|American League|National League) (.+)$").find(n)?.let {
        return it.groupValues[1] to it.groupValues[2].removeSuffix(" Playoffs").removeSuffix(" Playoff").removeSuffix(" Series").ifBlank { it.groupValues[2] }
    }
    return null to n
}

/**
 * An older season's note in capitals ("AFC WILD CARD PLAYOFF") as the newer ones are written: each word capitalised,
 * the short ones (AFC, LII) kept as they are; one word (ALDS) left alone.
 */
private fun unshouted(note: String): String = if (note.any { it.isLowerCase() } || ' ' !in note) note else note.split(' ').joinToString(" ") { w ->
    if (w.length <= 3 && w !in setOf("THE", "AND", "OF", "AT", "FOR")) w else w.lowercase().replaceFirstChar { it.uppercase() }
}

/** Season slugs that name no round: the leagues whose rounds are in their notes. */
private val plainSeasons = setOf("post-season", "preseason", "off-season")
/** A season slug that's a postseason's round. */
private val postSlug = Regex("playoff|final|semi|regional|world-series|championship|mls-cup")

/**
 * A round from its season's slug: "second-round" → Second Round; a conference's ("eastern-conference-playoffs---round-one",
 * or the other way round, "semi-finals---eastern-conf") → Eastern Conference, Round One; "playoffs---quarterfinals" →
 * Quarterfinals.
 */
private fun placeFromSlug(slug: String?): Pair<String?, String?> {
    if (slug.isNullOrBlank() || slug.startsWith("regular")) return null to null
    fun words(s: String) = s.split('-').filter { it.isNotEmpty() }.joinToString(" ") { w -> if (w == "mls") "MLS" else w.replaceFirstChar { it.uppercase() } }
    val parts = slug.split("---")
    if (parts.size != 2) return null to words(slug)
    val conf = parts.firstOrNull { "conf" in it }
    val round = parts.firstOrNull { it != conf && it != "playoffs" } ?: parts.last()
    return conf?.replace(Regex("-playoffs$"), "")?.replace(Regex("conf$"), "conference")?.let(::words) to words(round)
}

/**
 * An image with another to show when it can't be had ([fallback]: a player's flag behind their photo): Logos tries each
 * in turn. Kept in one string, so everything that holds an image address holds both.
 */
fun withFallback(image: String, fallback: String?): String = if (fallback.isNullOrBlank()) image else "$image\n$fallback"

fun headshotUrl(league: League, id: String): String {
    if (league.mlbSportId != null) return com.jlees.misports.league.Milb.headshot(id)
    val folder = when (league.sport) {
        "football", "basketball", "baseball", "hockey" -> league.slug
        "racing" -> "rpm"
        else -> league.sport
    }
    return "https://a.espncdn.com/i/headshots/$folder/players/full/$id.png"
}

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
    val id = a["id"].str ?: return null
    return PlayerBio(id, league, a["displayName"].str ?: return null, a["headshot"]["href"].str ?: headshotUrl(league, id), team, headline, facts, season)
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
        // the row's id is its game's, so a tap opens that game
        date to StatRow(name, e["stats"].list.map { it.str ?: "" }, e["eventId"].str)
    }.sortedByDescending { it.first }.map { it.second }
    return if (rows.isEmpty() || labels.isEmpty()) null else StatTable("Game Log", labels, rows)
}

/** A player's career, season by season (each table one kind: averages, totals…). */
fun parseCareer(text: String): List<StatTable> = parseJson(text)["categories"].list.mapNotNull { c ->
    val labels = c["labels"].list.mapNotNull { it.str }
    val rows = c["statistics"].list.map { s -> StatRow(s["season"]["displayName"].str ?: "", s["stats"].list.map { it.str ?: "" }) }.asReversed()
    if (rows.isEmpty() || labels.isEmpty()) null else StatTable(c["displayName"].str ?: "", labels, rows)
}

// ---- tennis players (ESPN's site gives a tennis player no career or game log: its core API, sports.core.api…/v2)

/**
 * A tennis player's career table from their core statistics answers ([seasons]: a row's name, "2026" or "Career", and
 * its answer, in order): singles won and lost, titles and prize money (four columns, so it fits a phone's width
 * without scrolling). Null when no answer has them.
 */
fun parseTennisCareer(seasons: List<Pair<String, String>>): StatTable? {
    val rows = seasons.mapNotNull { (name, text) ->
        val stats = parseJson(text)["splits"]["categories"].list.flatMap { it["stats"].list }.associate { (it["name"].str ?: "") to it["value"].num }
        if (stats.values.all { it == null }) return@mapNotNull null
        fun n(k: String) = stats[k]?.toLong()?.toString() ?: ""
        StatRow(name, listOf(n("singlesWon"), n("singlesLost"), n("singlesTitles"), stats["prize"]?.let(::money) ?: ""))
    }
    return if (rows.isEmpty()) null else StatTable("Singles", listOf("W", "L", "Titles", "Prize"), rows)
}

/** Prize money short enough for a table's column: "$70.7M", "$850K", "$900". */
internal fun money(v: Double): String = when {
    v >= 1_000_000 -> "$" + "%.1fM".format(java.util.Locale.US, v / 1_000_000)
    v >= 1_000 -> "$" + "%.0fK".format(java.util.Locale.US, v / 1_000)
    else -> "$" + v.toLong()
}

/** The tournaments in a player's event log answer, newest first (each once: a tournament lists every match played in it). */
fun parseEventLog(text: String): List<String> =
    parseJson(text)["events"]["items"].list.mapNotNull { it["event"]["\$ref"].str?.substringAfter("/events/")?.substringBefore('?') }.distinct()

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
            Found.PlayerHit(id, c["displayName"].str ?: return@mapNotNull null, listOfNotNull(c["subtitle"].str, league.short).joinToString(" · "), image ?: headshotUrl(league, id), league)
        }
    }
}.distinctBy { it.key }
