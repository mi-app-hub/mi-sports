// A tournament as its page shows it: its draws (a tennis event's singles and doubles, a postseason's conferences or
// regions, its finals), each a bracket of rounds, each round its matchups (a game, or a playoff series' games); and
// who's taking part, seeded. Built from its games (pure: CatalogTest), wherever they came from.
package com.jlees.misports.catalog

import com.jlees.misports.sports.*
import java.time.YearMonth

/** One pairing in a round: a single game, or a series (every game between the same two in that round). */
class Matchup(val games: List<Game>) {
    /** The two (or more) sides, as the first game has them. */
    val sides: List<Side> get() = games.first().sides
    /** Games each side has won, by side id (a series' score; a single game's 1-0). */
    val wins: Map<String, Int> get() = games.filter { it.state == GameState.FINAL }.mapNotNull { g -> g.sides.firstOrNull { it.winner }?.id }.groupingBy { it }.eachCount()
    /** More than one game: a series. */
    val series get() = games.size > 1
    /** The latest game: the one a tap opens. */
    val latest get() = games.maxBy { it.start }
}

class Round(val name: String, val matchups: List<Matchup>)

/** A bracket: its rounds in the order they're played. [list]: no bracket to draw (each round a single game, as bowls). */
class Draw(val name: String, val rounds: List<Round>) {
    val list get() = rounds.size > 4 && rounds.all { it.matchups.size <= 1 }

    /**
     * Where each round's matchups lead: for each round but the last, each matchup's place in the next round (the one a
     * side of it plays in there), or null where it leads nowhere yet (its winner's next game not set). The bracket's
     * lines are drawn from these.
     */
    val feeds: List<List<Int?>> get() = rounds.zipWithNext { r, next ->
        r.matchups.map { m -> next.matchups.indexOfFirst { n -> n.sides.any { s -> m.sides.any { it.id == s.id } } }.takeIf { it >= 0 } }
    }
}

class Tournament(val ref: TournamentRef, val draws: List<Draw>, val games: List<Game>) {
    /** Everyone taking part, seeds first (best first), then by name; a field (golf, racing) in its finishing order. */
    val participants: List<Side> get() {
        if (ref.league.kind == Kind.FIELD) return games.firstOrNull()?.sides.orEmpty()
        return games.flatMap { it.sides }.groupBy { it.id }.map { (_, all) -> all.first().let { s -> s.copy(seed = all.firstNotNullOfOrNull { it.seed ?: it.rank }) } }
            .sortedWith(compareBy<Side>({ it.seed ?: Int.MAX_VALUE }, { it.name }))
    }
}

/**
 * [rounds] with each laid out as a bracket is drawn: from the last round back, each matchup's two feeders (the earlier
 * round's matchups its sides came from) next to each other, in its order, so the lines between rounds meet; what feeds
 * nothing yet (a round still being played) after them, as it came.
 */
internal fun inBracketOrder(rounds: List<Round>): List<Round> {
    val out = rounds.toMutableList()
    for (r in out.size - 2 downTo 0) {
        val feeders = out[r + 1].matchups.flatMap { m -> m.sides.mapNotNull { s -> out[r].matchups.firstOrNull { f -> f.sides.any { it.id == s.id } } } }.distinct()
        out[r] = Round(out[r].name, feeders + out[r].matchups.filter { it !in feeders })
    }
    return out
}

/**
 * [games] as [ref]'s draws: grouped by draw (its name, else "Finals" for what comes after the brackets, or the bowls'
 * and cups' one list), each draw's rounds in the order they start, each round's games paired into matchups (a series:
 * every game between the same sides in that round).
 */
fun buildTournament(ref: TournamentRef, games: List<Game>): Tournament {
    val sorted = games.distinctBy { it.key }.sortedBy { it.start }
    val draws = sorted.groupBy { it.draw ?: "" }.map { (draw, gs) ->
        val rounds = gs.groupBy { it.round ?: "" }.map { (round, rgs) ->
            Round(round, rgs.groupBy { g -> g.sides.map { it.id }.sorted().joinToString("|") }.values.map { Matchup(it) })
        }
        Draw(draw, inBracketOrder(rounds))
    }
    // the named draws first (as they're first played; qualifying after the main draws), then what has none (the finals
    // after them, or a cup's rounds)
    val named = draws.filter { it.name.isNotEmpty() }
    // the unnamed one: a list of single games (the bowls) by what they are, else the finals after the brackets
    val ordered = named.filter { "Qualifying" !in it.name } + draws.filter { it.name.isEmpty() }.map { d ->
        Draw(when { d.list && ref.league == League.CFB -> "Bowl Games"; d.list -> "Games"; draws.size > 1 -> "Finals"; else -> ref.name }, d.rounds)
    } + named.filter { "Qualifying" in it.name }
    return Tournament(ref, ordered, sorted)
}

/**
 * A postseason's or cup's seasons: from [since], every [every] years (a World Cup's four), but [skip] (none played:
 * a lockout, a cancelled year). [opens]: the month its tournament starts, counted from its season's January (13: the
 * next January, as the NFL's playoffs after its season). A season is listed once it's close: a month before it opens.
 */
class Seasons(val since: Int, val opens: Int, val every: Int = 1, val skip: Set<Int> = emptySet()) {
    fun opensIn(season: Int): YearMonth = YearMonth.of(season, 1).plusMonths(opens - 1L)
    /** Those under way, played, or about to start by [now], newest first. */
    fun upTo(now: YearMonth): List<Int> = (now.year + 1 downTo since)
        .filter { (it - since) % every == 0 && it !in skip && !opensIn(it).isAfter(now.plusMonths(1)) }
}

/** How far ahead an event (a tennis or golf tournament, a race) is listed: about a month before it starts. */
const val SOON_MS = 31 * 24 * 3_600_000L

/**
 * Tournaments found ([ts], best match first) as what most searches want, each competition's latest [keep] seasons (the
 * NFL Playoffs this season and last), and the rest (behind Show More), each newest first.
 */
fun latestFirst(ts: List<TournamentRef>, keep: Int = 2): Pair<List<TournamentRef>, List<TournamentRef>> {
    val each = ts.groupBy { it.series }.values.map { s -> s.sortedByDescending { it.sortKey } }
    return each.flatMap { it.take(keep) } to each.flatMap { it.drop(keep) }
}
