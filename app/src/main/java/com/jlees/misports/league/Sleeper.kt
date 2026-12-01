// NFL depth charts, injury details and fantasy numbers from Sleeper (api.sleeper.app: free, keyless). Its player list
// is big (about 2.5 MB), so, as Sleeper asks, it's fetched at most once a day and kept in the cache folder trimmed to
// what's used, keyed by ESPN's player id (Sleeper carries it), so ESPN's rosters and players line up with it.
package com.jlees.misports.league

import android.content.Context
import com.jlees.misports.data.json
import kotlinx.serialization.json.decodeFromStream
import com.jlees.misports.sports.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** What mi. Sports keeps of a Sleeper player. */
@Serializable
data class SleeperPlayer(
    val sleeperId: String, val depthPosition: String? = null, val depthOrder: Int? = null,
    val injury: String? = null, val injuryPart: String? = null, val injuryNotes: String? = null,
)

object Sleeper {
    private const val BASE = "https://api.sleeper.app/v1"
    private val ser = MapSerializer(String.serializer(), SleeperPlayer.serializer())
    @Volatile private var held: Pair<Long, Map<String, SleeperPlayer>>? = null
    /** A week's stats or projections for every player ("stats/2026/11"), fetched at most every 6 hours. */
    private val weeks = Expiring<String, kotlinx.serialization.json.JsonElement?>(6 * 3_600_000L)
    private fun week(kind: String, season: String, wk: Int) = weeks.get("$kind/$season/$wk") { parseJson(Saved.get("$BASE/$kind/nfl/regular/$season/$wk")) }

    /** The NFL's current season and week, fetched at most hourly. */
    private val states = Expiring<Unit, kotlinx.serialization.json.JsonElement?>(3_600_000L)
    private fun state() = states.get(Unit) { parseJson(Saved.get("$BASE/state/nfl")) }

    /** ESPN player id → Sleeper's record: from memory, the cache folder (under a day old), or Sleeper. Off the main thread. */
    @Synchronized
    fun players(ctx: Context): Map<String, SleeperPlayer> {
        val dayAgo = System.currentTimeMillis() - 24 * 3_600_000
        held?.let { (at, m) -> if (at > dayAgo) return m }
        val file = File(ctx.cacheDir, "sleeper_nfl.json")
        if (file.exists() && file.lastModified() > dayAgo) runCatching { json.decodeFromString(ser, file.readText()) }.getOrNull()?.let { held = file.lastModified() to it; return it }
        val fresh = runCatching { Http.stream("$BASE/players/nfl", ::parsePlayers) }.getOrNull()
            ?: return held?.second ?: runCatching { json.decodeFromString(ser, file.readText()) }.getOrDefault(emptyMap())
        file.writeText(json.encodeToString(ser, fresh))
        held = System.currentTimeMillis() to fresh
        return fresh
    }

    /** What Sleeper adds to an NFL player's page: their place on the depth chart, injury, and fantasy points. */
    fun forPlayer(ctx: Context, espnId: String): Extra? {
        val p = players(ctx)[espnId] ?: return null
        val week = state()
        val season = week["season"].str
        val wk = week["display_week"].num?.toInt() ?: week["week"].num?.toInt()
        val fantasy = if (season == null || wk == null) emptyList() else runCatching {
            val last = week("stats", season, wk - 1)[p.sleeperId]
            val next = week("projections", season, wk)[p.sleeperId]
            listOfNotNull(
                last["pts_ppr"].num?.let { "Week ${wk - 1} Fantasy" to "${"%.1f".format(it)} pts (PPR)" + (last["pos_rank_ppr"].num?.takeIf { r -> r < 999 }?.let { r -> " · #${r.toInt()}" } ?: "") },
                next["pts_ppr"].num?.let { "Week $wk Projection" to "${"%.1f".format(it)} pts (PPR)" },
            )
        }.getOrDefault(emptyList())
        val lines = listOfNotNull(
            p.depthPosition?.let { "Depth Chart" to "$it${p.depthOrder?.let { o -> " $o" } ?: ""}" },
            p.injury?.let { "Injury" to listOfNotNull(it, p.injuryPart).joinToString(" · ") },
            p.injuryNotes?.let { "Injury Note" to it },
        ) + fantasy
        return if (lines.isEmpty()) null else Extra("Depth Chart & Fantasy", "Sleeper", lines)
    }
}

/** Sleeper's fields mi. Sports reads (the rest of each player is skipped as it streams past). */
@Serializable
@Suppress("PropertyName")
private class RawPlayer(
    val espn_id: Long? = null, val depth_chart_position: String? = null, val depth_chart_order: Int? = null,
    val injury_status: String? = null, val injury_body_part: String? = null, val injury_notes: String? = null,
)

/**
 * Sleeper's player list (about 15 MB of text), read as it streams into small records rather than parsed whole, kept to
 * those with an ESPN id, trimmed to what's shown.
 */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
internal fun parsePlayers(input: java.io.InputStream): Map<String, SleeperPlayer> =
    json.decodeFromStream(MapSerializer(String.serializer(), RawPlayer.serializer()), input).mapNotNull { (sid, p) ->
        val espn = p.espn_id?.toString() ?: return@mapNotNull null
        espn to SleeperPlayer(sid, p.depth_chart_position, p.depth_chart_order, p.injury_status, p.injury_body_part, p.injury_notes)
    }.toMap()

/** A team's depth chart from its roster: starters (order 1) and backups, by position, in the order positions list. */
fun depthChart(roster: List<RosterGroup>, sleeper: Map<String, SleeperPlayer>): List<RosterGroup> {
    val placed = roster.flatMap { it.players }.distinctBy { it.id }.mapNotNull { p -> sleeper[p.id]?.let { s -> if (s.depthPosition != null && s.depthOrder != null) Triple(p, s.depthPosition, s.depthOrder) else null } }
    // offense, defense, then special teams, as depth charts are read (Sleeper's codes)
    val order = listOf(
        "QB", "RB", "FB", "LWR", "RWR", "SWR", "WR", "TE", "LT", "LG", "C", "RG", "RT", "OL",
        "LDE", "LDT", "NT", "RDT", "RDE", "DL", "LOLB", "LILB", "MLB", "RILB", "ROLB", "WLB", "SLB", "LB",
        "LCB", "RCB", "NB", "CB", "SS", "FS", "S", "K", "P", "LS", "KR", "PR",
    )
    return placed.groupBy { it.second }.toList()
        .sortedBy { (pos, _) -> order.indexOf(pos).let { if (it < 0) 99 else it } }
        .map { (pos, ps) -> RosterGroup(pos, ps.sortedBy { it.third }.map { (p, _, o) -> RosterPlayer(p.id, p.name, p.jersey, p.photo, "$pos$o") }) }
}
