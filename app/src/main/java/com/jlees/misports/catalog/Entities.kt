// What the app knows about each team, player and tournament, kept by its league and id: one record each, merged from
// every answer of every source (a scoreboard names a team and its logo, a roster lists its players with their photos,
// a search finds a player's photo), so each shows the same everywhere and every link resolves through the same record.
// Records only gain what they lack (a photo once known isn't lost to an answer without one), and a roster, when
// fetched, is the team's player list as it stands: who's left goes, who's joined comes. A cache (rebuilt as you
// browse), kept on disk between launches and bounded.
package com.jlees.misports.catalog

import com.jlees.misports.data.JsonStore
import com.jlees.misports.sports.League
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class TeamRecord(
    val league: League, val id: String, val name: String, val short: String = name, val abbrev: String = "",
    val logo: String? = null, val color: String? = null,
    /** Its players' ids, as its roster last listed them (empty until a roster's been seen). */
    val players: List<String> = emptyList(),
    /** How well known it is: its best place in a search's answer (0: first; ESPN's search puts the most popular first). */
    val pop: Int? = null,
    /** When it was last seen in an answer (ms): the oldest go first past the bound. */
    val seen: Long = 0,
) {
    val key get() = "${league.name}:$id"
    /** This record with what [newer] knows: its values where it has them, these where it doesn't. */
    fun merge(newer: TeamRecord) = copy(
        name = newer.name.ifBlank { name }, short = newer.short.ifBlank { short }, abbrev = newer.abbrev.ifBlank { abbrev },
        logo = newer.logo ?: logo, color = newer.color ?: color,
        players = newer.players.ifEmpty { players }, pop = best(pop, newer.pop), seen = maxOf(seen, newer.seen),
    )
}

@Serializable
data class PlayerRecord(
    val league: League, val id: String, val name: String, val photo: String? = null,
    /** The team they play for, as the latest answer that says so has it (a roster, their profile). */
    val teamId: String? = null, val position: String? = null, val jersey: String? = null,
    /** How well known they are: their best place in a search's answer (as a team's). */
    val pop: Int? = null,
    val seen: Long = 0,
) {
    val key get() = "P:${league.name}:$id"
    fun merge(newer: PlayerRecord) = copy(
        name = newer.name.ifBlank { name }, photo = newer.photo ?: photo, teamId = newer.teamId ?: teamId,
        position = newer.position ?: position, jersey = newer.jersey ?: jersey, pop = best(pop, newer.pop), seen = maxOf(seen, newer.seen),
    )
}

/**
 * A tournament: a tennis event, a golf tournament, a race weekend, a fight card, a league's postseason (the NFL
 * playoffs, March Madness, the bowls), or a cup season. Its games are fetched when it's opened (Tournaments).
 */
@Serializable
data class TournamentRef(
    val league: League, val id: String, val name: String, val start: Long = 0, val end: Long = 0,
    /** Other names it's searched by ("Super Bowl", "March Madness", "World Series"). */
    val aliases: List<String> = emptyList(),
    val seen: Long = 0,
) {
    val key get() = "T:${league.name}:$id"
    /** Its season ("post-2025", "season-2025"), for a postseason or cup; null for an event. */
    val season: Int? get() = if (id.startsWith("post-") || id.startsWith("season-")) id.substringAfterLast('-').toIntOrNull() else null
    /** When it is, for putting the newest first: its start, else its season's January. */
    val sortKey: Long get() = start.takeIf { it > 0 } ?: season?.let { java.time.LocalDate.of(it, 1, 1).toEpochDay() * 86_400_000L } ?: 0
    /** What it's one season of: its league's postseason or cup, or an event held every year (Wimbledon, the Masters) by its name. */
    val series: String get() = "${league.name}:" + if (season != null) id.substringBefore('-') else fold(name).replace(Regex("\\d{4}"), "").trim()
    /** Its dates widen to take in [newer]'s (a match seen: the tournament ran at least then). */
    fun merge(newer: TournamentRef) = copy(
        name = newer.name.ifBlank { name }, start = listOf(start, newer.start).filter { it > 0 }.minOrNull() ?: 0, end = maxOf(end, newer.end),
        aliases = (aliases + newer.aliases).distinct(), seen = maxOf(seen, newer.seen),
    )
}

/**
 * The records, by key: thread-safe (the app, widgets and the background check all add to it), written to [disk] when
 * they've changed ([save]), at most [maxTeams], [maxPlayers] and [maxTournaments] kept (the least recently seen go).
 */
class EntityStore(
    private val disk: JsonStore? = null,
    private val maxTeams: Int = 5_000, private val maxPlayers: Int = 20_000, private val maxTournaments: Int = 3_000,
) {
    private val teams = ConcurrentHashMap<String, TeamRecord>()
    private val players = ConcurrentHashMap<String, PlayerRecord>()
    private val tournaments = ConcurrentHashMap<String, TournamentRef>()
    @Volatile private var dirty = false

    fun team(league: League, id: String): TeamRecord? = teams["${league.name}:$id"]
    fun player(league: League, id: String): PlayerRecord? = players["P:${league.name}:$id"]
    fun tournament(league: League, id: String): TournamentRef? = tournaments["T:${league.name}:$id"]

    /** Every tournament known in [league]. */
    fun tournamentsIn(league: League) = tournaments.values.filter { it.league == league }.sortedByDescending { it.start }

    fun add(t: TeamRecord) = put(teams, t.key, t, TeamRecord::merge, { it.copy(seen = 0) }, { it.seen })
    fun add(p: PlayerRecord) = put(players, p.key, p, PlayerRecord::merge, { it.copy(seen = 0) }, { it.seen })
    fun add(t: TournamentRef) = put(tournaments, t.key, t, TournamentRef::merge, { it.copy(seen = 0) }, { it.seen })

    /**
     * [r] merged into [key]'s record. Only a change worth writing marks the records unsaved: something it gained, or
     * being seen again a day or more since (what keeps it within the bounds); a scoreboard naming the same teams every
     * minute changes nothing on disk.
     */
    private fun <R : Any> put(map: ConcurrentHashMap<String, R>, key: String, r: R, merge: (R, R) -> R, content: (R) -> R, seen: (R) -> Long) {
        var changed = false
        map.compute(key) { _, old ->
            val new = old?.let { merge(it, r) } ?: r
            if (old == null || content(old) != content(new) || seen(new) - seen(old) >= DAY_MS) changed = true
            new
        }
        if (changed) dirty = true
    }
    /** [league]'s postseasons and cup seasons are [listed] now: any other kept (a season no longer offered) goes. */
    fun seasonsAre(league: League, listed: Collection<TournamentRef>) {
        val ids = listed.mapTo(HashSet()) { it.key }
        if (tournaments.values.removeIf { it.league == league && it.season != null && it.key !in ids }) dirty = true
    }

    /**
     * [team]'s roster as it stands now: its players added or updated, the team's list set to them, and anyone listed on
     * it before but not now no longer on it (traded, released, sent down).
     */
    fun roster(team: TeamRecord, roster: List<PlayerRecord>) {
        val now = roster.map { it.copy(teamId = team.id) }
        val before = team(team.league, team.id)?.players.orEmpty()
        now.forEach(::add)
        (before - now.map { it.id }.toSet()).forEach { gone ->
            players.computeIfPresent("P:${team.league.name}:$gone") { _, p -> if (p.teamId == team.id) p.copy(teamId = null) else p }
        }
        add(team.copy(players = now.map { it.id }))
    }

    /** Teams, players and tournaments whose name (or a tournament's other names) has [q], best matches first. */
    fun search(q: String, limit: Int = 30): Triple<List<TeamRecord>, List<PlayerRecord>, List<TournamentRef>> {
        val needle = fold(q.trim())
        if (needle.length < 2) return Triple(emptyList(), emptyList(), emptyList())
        fun rank(names: List<String>): Int? = names.map(::fold).let { ns ->
            when { ns.any { it.startsWith(needle) } -> 0; ns.any { n -> n.split(' ').any { it.startsWith(needle) } } -> 1; ns.any { needle in it } -> 2; else -> null }
        }
        // the best matches first; among them the best known (their place in searches, then their league's reach)
        fun <T> best(items: Collection<T>, names: (T) -> List<String>, pop: (T) -> Int?, league: (T) -> League) =
            items.mapNotNull { i -> rank(names(i))?.let { i to it } }
                .sortedWith(compareBy({ it.second }, { pop(it.first) ?: Int.MAX_VALUE }, { league(it.first).reach })).take(limit).map { it.first }
        // tournaments: every season that matches (the page shows the latest and keeps the rest behind Show More), the
        // best matches first, then the biggest leagues', each newest first
        val ts = tournaments.values.mapNotNull { t -> rank(listOf(t.name) + t.aliases)?.let { t to it } }
            .sortedWith(compareBy<Pair<TournamentRef, Int>> { it.second }.thenBy { it.first.league.reach }.thenByDescending { it.first.sortKey }).take(200).map { it.first }
        return Triple(best(teams.values, { listOf(it.name, it.short) }, { it.pop }, { it.league }), best(players.values, { listOf(it.name) }, { it.pop }, { it.league }), ts)
    }

    fun load() {
        disk ?: return
        disk.read("teams", ListSerializer(TeamRecord.serializer()))?.forEach { teams[it.key] = it }
        disk.read("players", ListSerializer(PlayerRecord.serializer()))?.forEach { players[it.key] = it }
        disk.read("tournaments", ListSerializer(TournamentRef.serializer()))?.forEach { tournaments[it.key] = it }
    }

    /** Writes what's changed since the last save, within the bounds (off the main thread). */
    fun save() {
        if (!dirty || disk == null) return
        dirty = false
        disk.write("teams", ListSerializer(TeamRecord.serializer()), teams.values.sortedByDescending { it.seen }.take(maxTeams))
        disk.write("players", ListSerializer(PlayerRecord.serializer()), players.values.sortedByDescending { it.seen }.take(maxPlayers))
        disk.write("tournaments", ListSerializer(TournamentRef.serializer()), tournaments.values.sortedByDescending { it.seen }.take(maxTournaments))
    }
}

private const val DAY_MS = 24 * 3_600_000L

/** The better (lower) of two places in searches. */
private fun best(a: Int?, b: Int?) = listOfNotNull(a, b).minOrNull()

private val accents = Regex("\\p{M}+")
/** [s] lowercased without accents, for matching names as people type them ("José" is found by "jose"). */
internal fun fold(s: String): String = accents.replace(java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD), "")
