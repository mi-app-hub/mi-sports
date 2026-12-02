// Where each league's data comes from. A source answers every kind of question the app asks about the leagues it
// covers; Catalog asks the one that covers a league and keeps what it says (Entities). A new source: implement Source
// and add it to Sources.all (each league covered by one; their order is search's: the first's finds rank first).
package com.jlees.misports.catalog

import com.jlees.misports.league.Milb
import com.jlees.misports.sports.*
import java.time.LocalDate
import java.time.YearMonth

interface Source {
    /** Whether it's where [l]'s data comes from. */
    fun covers(l: League): Boolean

    fun scoreboard(l: League, day: LocalDate): List<Game>
    /** What's on now or next (golf and racing events span days). */
    fun scoreboardNow(l: League): List<Game>
    fun scoreboardMonth(l: League, month: YearMonth): List<Game>
    fun summary(l: League, id: String): GameDetail?

    fun teams(l: League): List<Team>
    fun team(l: League, id: String): TeamInfo?
    fun schedule(l: League, teamId: String): List<Game>
    fun roster(l: League, teamId: String): List<RosterGroup>
    fun injuries(l: League, teamId: String): List<Injury> = emptyList()
    fun teamStats(l: League, teamId: String): List<Pair<String, String>> = emptyList()
    fun teamNews(l: League, teamId: String): List<Article> = emptyList()
    fun standings(l: League): List<StandingsGroup>

    fun athlete(l: League, id: String): PlayerBio?
    fun overview(l: League, id: String): Pair<StatTable?, List<Article>>
    fun gameLog(l: League, id: String): StatTable?
    /** Their career, season by season ([seasons]: how many, where each is its own ask, as tennis's; Show More asks for more). */
    fun career(l: League, id: String, seasons: Int = 5): List<StatTable>
    /** An individual sport's player's own matches (tennis), where the game log can't give them; null where it can. */
    fun playerMatches(l: League, id: String, tournaments: Int): Matches? = null

    /** Teams, players and tournaments named like [q] in the leagues it covers. */
    /** At most [limit] of each kind (teams, players): Show More asks again for more. */
    fun search(q: String, limit: Int): List<Found>

    /** [l]'s tournaments by [now] (its events, its postseasons, its cup seasons), newest first, for search and the league's page. */
    fun tournaments(l: League, now: java.time.YearMonth): List<TournamentRef> = emptyList()
    /** [t]'s games, every round. */
    fun tournamentGames(t: TournamentRef): List<Game> = emptyList()
}

object Sources {
    /** Every source, the one that covers a league answering for it; ESPN's first in search (its search ranks by popularity). */
    val all: List<Source> = listOf(EspnSource, MlbStatsSource)
    fun of(l: League): Source = all.first { it.covers(l) }
}

/** ESPN's public site data: every league but the baseball only MLB's Stats API has. */
object EspnSource : Source {
    override fun covers(l: League) = l.mlbSportId == null
    override fun scoreboard(l: League, day: LocalDate) = Espn.scoreboard(l, day)
    override fun scoreboardNow(l: League) = Espn.scoreboardNow(l)
    override fun scoreboardMonth(l: League, month: YearMonth) = Espn.scoreboardMonth(l, month)
    override fun summary(l: League, id: String) = Espn.summary(l, id)
    override fun teams(l: League) = Espn.teams(l)
    override fun team(l: League, id: String) = Espn.team(l, id)
    override fun schedule(l: League, teamId: String) = Espn.schedule(l, teamId)
    override fun roster(l: League, teamId: String) = Espn.roster(l, teamId)
    override fun injuries(l: League, teamId: String) = Espn.injuries(l, teamId)
    override fun teamStats(l: League, teamId: String) = Espn.teamStats(l, teamId)
    override fun teamNews(l: League, teamId: String) = Espn.teamNews(l, teamId)
    override fun standings(l: League) = Espn.standings(l)
    override fun athlete(l: League, id: String) = Espn.athlete(l, id)
    override fun overview(l: League, id: String) = Espn.overview(l, id)
    override fun gameLog(l: League, id: String) = Espn.gameLog(l, id)
    override fun career(l: League, id: String, seasons: Int) = Espn.career(l, id, seasons)
    override fun playerMatches(l: League, id: String, tournaments: Int) = if (l.sport == "tennis") Espn.tennisMatches(l, id, tournaments) else null
    override fun search(q: String, limit: Int) = Espn.search(q, limit)
    override fun tournaments(l: League, now: java.time.YearMonth) = EspnTournaments.index(l, now)
    override fun tournamentGames(t: TournamentRef) = EspnTournaments.games(t)
}

/** MLB's Stats API: the minor leagues, winter, independent and international baseball (league/Milb.kt). */
object MlbStatsSource : Source {
    override fun covers(l: League) = l.mlbSportId != null
    override fun scoreboard(l: League, day: LocalDate) = Milb.scoreboard(l, day)
    override fun scoreboardNow(l: League) = Milb.scoreboard(l, LocalDate.now())
    override fun scoreboardMonth(l: League, month: YearMonth) = Milb.scoreboardMonth(l, month)
    override fun summary(l: League, id: String) = Milb.summary(l, id)
    override fun teams(l: League) = Milb.teams(l)
    override fun team(l: League, id: String) = Milb.team(l, id)
    override fun schedule(l: League, teamId: String) = Milb.schedule(l, teamId)
    override fun roster(l: League, teamId: String) = Milb.roster(teamId)
    override fun teamStats(l: League, teamId: String) = Milb.teamStats(l, teamId)
    override fun standings(l: League) = Milb.standings(l)
    override fun athlete(l: League, id: String) = Milb.athlete(l, id)
    override fun overview(l: League, id: String) = Milb.overview(l, id)
    override fun gameLog(l: League, id: String) = Milb.gameLog(l, id)
    override fun career(l: League, id: String, seasons: Int) = Milb.career(l, id)
    override fun search(q: String, limit: Int) = Milb.search(q, limit)
    override fun tournaments(l: League, now: java.time.YearMonth) = Milb.tournaments(l, now)
    override fun tournamentGames(t: TournamentRef) = Milb.tournamentGames(t)
}
