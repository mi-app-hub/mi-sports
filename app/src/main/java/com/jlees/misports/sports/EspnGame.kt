// A game's page as ESPN's summary has it (…/summary?event=): the box score, team stats, leaders, plays, odds, win
// chance and where it's played, and the game drawn: a football game's spot, and every shot on a hockey rink, a
// basketball court or a soccer pitch. Pure, like the rest of the parsing (EspnParse.kt), and tested in EspnParseTest.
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
                if (stats.isEmpty()) null else StatRow(a["athlete"]["displayName"].str ?: a["athlete"]["shortName"].str ?: return@mapNotNull null, stats, a["athlete"]["id"].str)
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
    // each once: ESPN repeats some (a football game lists "Interceptions thrown" twice)
    val teamStats = awayBlock["statistics"].list.mapNotNull { s ->
        val label = s["label"].str ?: s["name"].str ?: return@mapNotNull null
        Triple(label, s["displayValue"].str ?: "", homeStats[label] ?: "")
    }.distinctBy { it.first }

    val leaders = r["leaders"].list.flatMap { t ->
        val abbrev = t["team"]["abbreviation"].str ?: ""
        t["leaders"].list.mapNotNull { cat ->
            val top = cat["leaders"][0] ?: return@mapNotNull null
            Leader(cat["displayName"].str ?: "", top["athlete"]["displayName"].str ?: top["athlete"]["shortName"].str ?: return@mapNotNull null, top["displayValue"].str ?: "", top["athlete"]["id"].str, abbrev)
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
    // a football game on now: where the ball is, from where the last play ended (each play says whose ball it is then)
    val spot = if (league.sport != "football" || game.state != GameState.LIVE) null else rawPlays.lastOrNull { it["end"]["team"]["id"].str != null }?.get("end")?.let { e ->
        val team = e["team"]["id"].str ?: return@let null
        FieldSpot(team, e["yardsToEndzone"].num?.toInt() ?: return@let null, e["down"].num?.toInt() ?: 0, e["distance"].num?.toInt() ?: 0, e["downDistanceText"].str ?: e["possessionText"].str ?: "")
    }
    return GameDetail(game, box, teamStats, leaders, plays, odds, r["winprobability"].list.mapNotNull { it["homeWinPercentage"].num?.toFloat() }, info, spot,
        if (league.sport == "hockey") rinkShots(rawPlays, game.home?.id) else emptyList(),
        if (league.sport == "basketball") courtShots(rawPlays, game.home?.id) else emptyList(),
        if (league.sport == "soccer") pitchShots(r["commentary"].list, game) else emptyList())
}

/**
 * A basketball game's shots from the field, each at the basket its side attacks. ESPN gives each shot's place on the
 * half court it was taken in (x across, 0..50 feet; y out from the baseline), so the home side's are turned round to
 * the right-hand basket. Plays with no real place (free throws, a jump ball: far-out values) are left out.
 */
internal fun courtShots(plays: List<JsonElement>, homeId: String?): List<CourtShot> = plays.mapNotNull { p ->
    if (!p["shootingPlay"].bool) return@mapNotNull null
    val x = p["coordinate"]["x"].num?.toFloat()?.takeIf { it in 0f..50f } ?: return@mapNotNull null
    val y = p["coordinate"]["y"].num?.toFloat()?.takeIf { it in -5f..47f } ?: return@mapNotNull null
    val team = p["team"]["id"].str
    val home = team == homeId
    // pointsAttempted says it outright; the words are a fallback (a missed 24-footer's text doesn't say "three point")
    val three = p["pointsAttempted"].num?.toInt() == 3 || p["scoreValue"].num?.toInt() == 3 || p["text"].str?.contains("three point", ignoreCase = true) == true
    CourtShot(if (home) 94f - y else y, if (home) 50f - x else x, team, p["scoringPlay"].bool, three)
}

/**
 * A soccer game's shots from its commentary, where each says where it was taken (ESPN's 0..100 along the pitch toward
 * the goal being attacked, and across it) and which side took it (by name). The away side's are turned round to attack
 * the left-hand goal. Own goals are left out: their place says nothing about the side credited.
 */
internal fun pitchShots(commentary: List<JsonElement>, game: Game): List<PitchShot> = commentary.mapNotNull { c ->
    val p = c["play"] ?: return@mapNotNull null
    val type = p["type"]["text"].str ?: return@mapNotNull null
    // goals come as "Goal", "Goal - Header", "Goal - Free-kick"…, and penalties by how they ended ("Own Goal" isn't one)
    val end = when {
        type.startsWith("Goal") || type == "Penalty - Scored" -> ShotEnd.GOAL
        type == "Shot On Target" || type == "Penalty - Saved" -> ShotEnd.ON_TARGET
        type == "Shot Off Target" || type == "Shot Blocked" || type == "Penalty - Missed" -> ShotEnd.OFF_TARGET
        else -> return@mapNotNull null
    }
    val x = p["fieldPositionX"].num?.toFloat() ?: return@mapNotNull null
    val y = p["fieldPositionY"].num?.toFloat() ?: return@mapNotNull null
    val name = p["team"]["displayName"].str
    val side = game.sides.firstOrNull { it.name == name || it.short == name } ?: return@mapNotNull null
    val home = side.id == game.home?.id
    PitchShot(if (home) x else 100f - x, if (home) y else 100f - y, side.id, end)
}

/**
 * A hockey game's shots on goal and goals, each turned to the end its side attacks. Teams switch ends every period, so
 * ESPN's x says only which end it was that period: a shot on the wrong side for its team is the rink turned round
 * (both x and y flip). (ponytail: a shot from its own half, an empty-net try, lands at the other end; rare.)
 */
internal fun rinkShots(plays: List<JsonElement>, homeId: String?): List<RinkShot> = plays.mapNotNull { p ->
    val type = p["type"]["text"].str
    if (type != "Shot" && type != "Goal") return@mapNotNull null
    val x = p["coordinate"]["x"].num?.toFloat() ?: return@mapNotNull null
    val y = p["coordinate"]["y"].num?.toFloat() ?: return@mapNotNull null
    val team = p["team"]["id"].str
    val flip = (team == homeId) != (x >= 0)
    RinkShot(if (flip) -x else x, if (flip) -y else y, team, type == "Goal")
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
