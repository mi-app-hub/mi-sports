// What mi. Sports knows about games, teams and players, as read from ESPN (EspnParse). Teams you follow and the
// scoreboards kept between launches are saved, so those types are @Serializable and only ever gain fields with defaults.
package com.jlees.misports.sports

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class GameState { @SerialName("pre") PRE, @SerialName("in") LIVE, @SerialName("post") FINAL }

/** A team you can follow. */
@Serializable
data class Team(
    val league: League, val id: String, val name: String, val short: String = name, val abbrev: String = "",
    val logo: String? = null,
) { val key get() = "${league.name}:$id" }

/**
 * A player you follow. For team sports their games are their team's ([teamId], kept fresh from their page); for
 * tennis, golf, racing and MMA they're the games they're in themselves.
 */
@Serializable
data class Player(
    val league: League, val id: String, val name: String, val photo: String? = null,
    val teamId: String? = null, val teamName: String? = null,
) { val key get() = "P:${league.name}:$id" }

/** One side of a game: a team, a player (tennis, MMA), or a place on a leaderboard (golf, racing). */
@Serializable
data class Side(
    val id: String, val name: String, val short: String = name, val abbrev: String = "",
    val logo: String? = null, val score: String? = null, val winner: Boolean = false, val home: Boolean = false,
    val record: String? = null, val rank: Int? = null,
    /** Tennis: the games in each set ("6", "7⁴"). */
    val sets: List<String> = emptyList(),
    /** A team's score in each period so far (quarters, halves, periods, innings, sets): the game page's line score. */
    val periods: List<String> = emptyList(),
    /** A golfer's or driver's place ("T3"); for teams, nothing. */
    val place: String? = null,
    /** The team's colours as ESPN gives them ("002a5c"), for the game page's stat bars. */
    val color: String? = null, val altColor: String? = null,
    /** Its seed in a tournament or postseason (a tennis draw's, March Madness's, a playoff's), where it has one. */
    val seed: Int? = null,
)

@Serializable
data class Game(
    val id: String, val league: League, val start: Long, val state: GameState,
    /** Short status: "Q3 4:12", "7:30 PM", "Final/OT". */
    val status: String, val detail: String = status,
    val sides: List<Side>,
    /** "BUF −3 · O/U 45.5", before the game only. */
    val odds: String? = null,
    /** The event a match or session belongs to ("Nitto ATP Finals · Men's Singles"), or a game's note ("NBA Cup"). */
    val title: String? = null,
    val venue: String? = null, val tv: String? = null,
    /** What just happened, while live: the last play, or a baseball count and runners. */
    val situation: String? = null,
    /** Which side has the ball (its id). */
    val possession: String? = null,
    /** A baseball game on now: who's on base, the count and the outs (the game page's diamond). */
    val diamond: Diamond? = null,
    /** The event it's part of (a tennis or golf tournament, a race weekend, a fight card): the tournament's id. */
    val eventId: String? = null,
    /** Where it sits in a tournament: its draw or bracket ("Men's Singles", "AFC", "West Region") and round ("Semifinal"). */
    val draw: String? = null, val round: String? = null,
    /** Its season (ESPN's year for it: an NFL season is the year it starts), and whether it's postseason. */
    val season: Int? = null, val postseason: Boolean = false,
) {
    /** "NBA:401585601": a game's id is only unique within its league. */
    val key get() = "${league.name}:$id"
    /** The day it starts on in [zone]. */
    fun day(zone: java.time.ZoneId): java.time.LocalDate = java.time.Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val away get() = sides.firstOrNull { !it.home } ?: sides.getOrNull(0)
    val home get() = sides.firstOrNull { it.home } ?: sides.getOrNull(1)
    fun involves(t: Team) = t.league == league && sides.any { it.id == t.id }
}

/** A day's games in one league, and when they were fetched. */
@Serializable
data class Scoreboard(val league: League, val day: String, val games: List<Game>, val fetchedAt: Long) {
    /** "NBA:20261126": where ScoresStore keeps it. */
    val key get() = keyOf(league, day)
    companion object { fun keyOf(l: League, day: String) = "${l.name}:$day" }
}

// ---- pages (not saved: fetched each time they open)

/** A player's matches (tennis), and whether there are more to ask for (Show More). */
class Matches(val games: List<Game>, val more: Boolean)

/**
 * A table of stats: a heading, its column labels, and its rows (a name, maybe a player to open, and the values).
 * [more]: the source has more rows than were asked for (a tennis career's older seasons): Show More asks for them.
 */
class StatTable(val title: String, val labels: List<String>, val rows: List<StatRow>, val more: Boolean = false)
/** [image]: a logo or photo before the name (a standings row's team). */
class StatRow(val name: String, val values: List<String>, val playerId: String? = null, val image: String? = null)

/** A play; [id] is ESPN's (unique within a game), or its place in the list when ESPN gives none. */
class Play(val id: String, val text: String, val time: String, val scoring: Boolean, val score: String?, val teamId: String?)
class Leader(val category: String, val name: String, val value: String, val playerId: String?, val teamAbbrev: String)
class OddsFull(val provider: String, val line: String?, val overUnder: String?, val awayMoneyline: String?, val homeMoneyline: String?)

/**
 * A hockey shot on goal (or a goal) where it was taken, in ESPN's feet from centre ice: [x] along the rink (-100..100),
 * [y] across it (-42.5..42.5), turned so it's at the end its side attacks: the away side's to the left, the home side's
 * to the right (as the football field has the away end zone on the left).
 */
class RinkShot(val x: Float, val y: Float, val teamId: String?, val goal: Boolean)

/**
 * A basketball shot from the field on a 94 by 50 foot court: [along] it from the left baseline, [across] it from the
 * top sideline, turned so it's at the basket its side attacks (the away side's on the left, the home side's on the
 * right). [three]: from behind the arc.
 */
class CourtShot(val along: Float, val across: Float, val teamId: String?, val made: Boolean, val three: Boolean)

/** How a soccer shot ended. */
enum class ShotEnd { GOAL, ON_TARGET, OFF_TARGET }

/**
 * A soccer shot where it was taken, on a pitch 0..100 long and 0..100 wide, turned so it's toward the goal its side
 * attacks: the away side's to the left, the home side's to the right.
 */
class PitchShot(val x: Float, val y: Float, val teamId: String?, val end: ShotEnd)

class GameDetail(
    val game: Game,
    /** Each side's players' stats (one or more tables per side, e.g. passing, rushing). */
    val box: List<Pair<String, List<StatTable>>> = emptyList(),
    /** Side-by-side team stats: label, away, home. */
    val teamStats: List<Triple<String, String, String>> = emptyList(),
    val leaders: List<Leader> = emptyList(),
    /** Newest first. */
    val plays: List<Play> = emptyList(),
    val odds: OddsFull? = null,
    /** The home side's chance of winning after each play, 0..1, oldest first. */
    val winChance: List<Float> = emptyList(),
    val info: List<String> = emptyList(),
    /** A football game on now: where the ball is after the last play (the game page's field). */
    val spot: FieldSpot? = null,
    /** A hockey game's shots on goal and goals, oldest first (the game page's rink). */
    val rink: List<RinkShot> = emptyList(),
    /** A basketball game's shots from the field (the game page's court). */
    val court: List<CourtShot> = emptyList(),
    /** A soccer game's shots (the game page's pitch). */
    val pitch: List<PitchShot> = emptyList(),
)

/** A baseball game's bases (true: a runner on it), count and outs, as it stands. */
@Serializable
data class Diamond(val first: Boolean = false, val second: Boolean = false, val third: Boolean = false, val balls: Int = 0, val strikes: Int = 0, val outs: Int = 0)

/**
 * Where a football game stands: the team with the ball ([teamId]), how far it is from the end zone that team is going
 * for, the down and the distance to gain, and ESPN's words for it ("2nd & 7 at PHI 35").
 */
class FieldSpot(val teamId: String, val yardsToEndzone: Int, val down: Int, val distance: Int, val text: String)

class Injury(val name: String, val status: String, val note: String, val playerId: String?)
class Article(val headline: String, val summary: String, val published: Long, val url: String?, val image: String?)
class RosterPlayer(val id: String, val name: String, val jersey: String?, val photo: String?, val line: String)
class RosterGroup(val title: String, val players: List<RosterPlayer>)

/** One standings table (a conference, a division, a whole league): column labels, then a row per team. */
class StandingsGroup(val title: String, val labels: List<String>, val rows: List<StandingsRow>)
class StandingsRow(val team: Team, val values: List<String>)

class TeamInfo(val team: Team, val record: String?, val standing: String?)

class PlayerBio(
    val id: String, val league: League, val name: String, val photo: String?, val team: Team?,
    /** "#23 · Forward · Philadelphia 76ers". */
    val headline: String,
    /** Label → value: Age, Height, Weight, Birthplace, Experience, College, Draft. */
    val facts: List<Pair<String, String>>,
    /** This season's headline stats: label → value. */
    val season: List<Pair<String, String>>,
) {
    /** The player to follow: with their team, which their games come from. */
    fun asPlayer() = Player(league, id, name, photo, team?.id, team?.short?.ifEmpty { team.name })
}

/** A search result: a team or a player. */
sealed interface Found {
    val name: String; val detail: String; val image: String?; val league: League
    /** Unique among results (a list key). */
    val key: String
    class TeamHit(val team: Team, override val detail: String) : Found {
        override val name get() = team.name; override val image get() = team.logo; override val league get() = team.league; override val key get() = team.key
    }
    class PlayerHit(val id: String, override val name: String, override val detail: String, override val image: String?, override val league: League) : Found {
        override val key get() = "P:${league.name}:$id"
    }
    /** A tournament: a tennis or golf event, a postseason, a cup. */
    class TournamentHit(val ref: com.jlees.misports.catalog.TournamentRef) : Found {
        override val name get() = ref.name; override val image: String? get() = null; override val league get() = ref.league
        override val detail get() = ref.league.title; override val key get() = ref.key
    }
}
