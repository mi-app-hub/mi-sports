// Extra live detail from the leagues' own public, keyless data, where it's richer than ESPN's: the at-bat in a baseball
// game (MLB Stats API), the three stars and shots in a hockey game (NHL), and the running order in a Formula 1 session
// (OpenF1), a finished race's result (Jolpica, Jolpica.kt), and an NFL player's depth chart and fantasy points (Sleeper,
// Sleeper.kt). Each is found by the game's date and teams, and is only a bonus: when it can't be had, the page goes without.
package com.jlees.misports.league

import com.jlees.misports.sports.*
import java.time.Instant
import java.time.ZoneId

/** A section of extra detail for a game's page: a heading and its lines (label, value). */
class Extra(val title: String, val source: String, val lines: List<Pair<String, String>>)

object LeagueExtras {
    /** What the league's own data adds to [g], or null (not a league with extras, not found, or not reachable). */
    fun forGame(g: Game): Extra? = runCatching {
        when (g.league) {
            League.MLB -> if (g.state == GameState.LIVE) mlbAtBat(g) else null
            // the minor leagues' games are the Stats API's own: their id is the game's
            League.AAA, League.AA, League.HIGH_A, League.SINGLE_A -> if (g.state == GameState.LIVE) atBat(g.id) else null
            League.NHL -> if (g.state != GameState.PRE) nhlStars(g) else null
            // a race that's over: its full classification (every era); a session on now, or a practice or qualifying, from OpenF1
            League.F1 -> if (g.state == GameState.FINAL && g.title?.contains("Race") != false) Jolpica.raceResult(g) ?: f1Order(g) else f1Order(g)
            else -> null
        }
    }.getOrNull()

    /** The game's date in the US Eastern zone, which both leagues' schedules go by. */
    private fun usDay(g: Game) = g.day(ZoneId.of("America/New_York")).toString()

    private fun mlbAtBat(g: Game): Extra? {
        val sched = parseJson(Http.get("https://statsapi.mlb.com/api/v1/schedule?sportId=1&date=${usDay(g)}"))
        val pk = sched["dates"][0]["games"].list.firstOrNull { m ->
            m["teams"]["home"]["team"]["name"].str == g.home?.name && m["teams"]["away"]["team"]["name"].str == g.away?.name
        }?.get("gamePk").str ?: return null
        return atBat(pk)
    }

    /** The at-bat in the Stats API's game [pk]: batter, pitcher, count, who's on, and the pitches so far. */
    private fun atBat(pk: String): Extra? {
        val feed = parseJson(Http.get("https://statsapi.mlb.com/api/v1.1/game/$pk/feed/live"))
        val play = feed["liveData"]["plays"]["currentPlay"] ?: return null
        val c = play["count"]
        val pitches = play["playEvents"].list.filter { it["isPitch"].bool }.map { e ->
            listOfNotNull(e["details"]["type"]["description"].str, e["pitchData"]["startSpeed"].num?.let { "%.0f mph".format(it) }).joinToString(", ") to (e["details"]["description"].str ?: "")
        }
        val off = feed["liveData"]["linescore"]["offense"]
        val bases = listOf("first" to "1st", "second" to "2nd", "third" to "3rd").mapNotNull { (k, label) -> off[k]["fullName"].str?.let { "$label: $it" } }
        return Extra("At Bat", "MLB Stats API", listOfNotNull(
            "Batter" to (play["matchup"]["batter"]["fullName"].str ?: ""),
            "Pitcher" to (play["matchup"]["pitcher"]["fullName"].str ?: ""),
            "Count" to "${c["balls"].num?.toInt() ?: 0}-${c["strikes"].num?.toInt() ?: 0}, ${c["outs"].num?.toInt() ?: 0} out",
            ("On Base" to bases.joinToString(" · ")).takeIf { bases.isNotEmpty() },
        ) + pitches.asReversed().take(6).mapIndexed { i, (pitch, result) -> "Pitch ${pitches.size - i}" to "$pitch · $result" })
    }

    private fun nhlStars(g: Game): Extra? {
        val score = parseJson(Http.get("https://api-web.nhle.com/v1/score/${usDay(g)}"))
        val game = score["games"].list.firstOrNull { m ->
            m["homeTeam"]["name"]["default"].str.equals(g.home?.short, true) && m["awayTeam"]["name"]["default"].str.equals(g.away?.short, true)
        } ?: return null
        val landing = parseJson(Http.get("https://api-web.nhle.com/v1/gamecenter/${game["id"].str}/landing"))
        val stars = landing["summary"]["threeStars"].list.map { s ->
            "★".repeat(s["star"].num?.toInt() ?: 1) to "${s["name"]["default"].str ?: ""} (${s["teamAbbrev"].str ?: ""}) · ${s["goals"].num?.toInt() ?: 0}G ${s["assists"].num?.toInt() ?: 0}A"
        }
        val shots = "Shots on Goal" to "${game["awayTeam"]["abbrev"].str} ${game["awayTeam"]["sog"].str ?: "–"}, ${game["homeTeam"]["abbrev"].str} ${game["homeTeam"]["sog"].str ?: "–"}"
        return Extra(if (stars.isEmpty()) "Shots" else "Three Stars", "NHL", stars + shots)
    }

    /**
     * The running order of the session [g] is (OpenF1's session starting within 3 hours of it): live, from the last few
     * minutes of position changes (not the whole session's thousands); over, from the session's result.
     */
    private fun f1Order(g: Game): Extra? {
        if (g.start == 0L) return null
        fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString().substringBefore('.').removeSuffix("Z")
        val session = parseJson(Http.get("https://api.openf1.org/v1/sessions?date_start>=${iso(g.start - 3 * 3_600_000)}&date_start<=${iso(g.start + 3 * 3_600_000)}"))[0] ?: return null
        val key = session["session_key"].str ?: return null
        val drivers = parseJson(Http.get("https://api.openf1.org/v1/drivers?session_key=$key")).list.associateBy { it["driver_number"].str }
        val order: Map<String?, Int> = if (g.state == GameState.LIVE) {
            // every place change in the last 10 minutes, oldest first: the last one per driver is where they are now
            parseJson(Http.get("https://api.openf1.org/v1/position?session_key=$key&date>=${iso(System.currentTimeMillis() - 10 * 60_000)}")).list
                .groupBy { it["driver_number"].str }.mapValues { (_, v) -> v.last()["position"].num?.toInt() ?: 99 }
        } else {
            parseJson(Http.get("https://api.openf1.org/v1/session_result?session_key=$key")).list
                .associate { it["driver_number"].str to (it["position"].num?.toInt() ?: 99) }
        }
        if (order.isEmpty()) return null
        val title = listOfNotNull(session["session_name"].str, session["circuit_short_name"].str).joinToString(" · ")
        return Extra(if (g.state == GameState.LIVE) "Running Order: $title" else "Result: $title", "OpenF1", order.entries.sortedBy { it.value }.take(20).map { (num, pos) ->
            val d = drivers[num]
            "P$pos" to "${d["full_name"].str ?: "#$num"} · ${d["team_name"].str ?: ""}"
        })
    }
}
