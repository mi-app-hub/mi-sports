// The games each scrolling widget lists, gathered off the main thread (the widget's worker, or its list's binder
// thread): saved scores where they're fresh, fetched where they're not. A team's season comes from its schedule
// (kept 30 minutes); a league's days around today from its scoreboards (saved, refetched when missing or old:
// WidgetRules.boardStale).
package com.jlees.misports.widgets

import com.jlees.misports.sports.*
import java.time.LocalDate
import java.time.ZoneId

internal object WidgetData {
    /** [t]'s season: every game on its schedule, results and fixtures. */
    fun team(t: Team): List<Game> = season(t.league, t.id)

    /** [p]'s games: their team's season, or for tennis, golf, racing and MMA, their league's days around today with them in it. */
    fun player(d: SportsData.Loaded, p: Player): List<Game> =
        if (p.league.hasTeams && p.teamId != null) season(p.league, p.teamId) else days(d, p.league, -7..7).filter { playerIn(p, it) }

    /** [l]'s games from three days back to a week ahead. */
    fun league(d: SportsData.Loaded, l: League): List<Game> = days(d, l, -3..7)

    /** Every game you follow: your teams' and players' seasons, and your whole leagues' days around today. */
    fun following(d: SportsData.Loaded): List<Game> {
        val f = d.follows.all
        return (f.teams.flatMap(::team) + f.players.flatMap { player(d, it) } + f.leagues.flatMap { league(d, it) }).filter { f.shows(it) }
    }

    private fun season(l: League, teamId: String) = runCatching { com.jlees.misports.catalog.Catalog.season(l, teamId) }.getOrDefault(emptyList())

    private fun days(d: SportsData.Loaded, l: League, range: IntRange): List<Game> {
        val today = LocalDate.now(); val zone = ZoneId.systemDefault(); val now = System.currentTimeMillis()
        return range.flatMap { off ->
            val day = today.plusDays(off.toLong())
            val held = d.scores[l, day]
            val board = if (!boardStale(held, off, now)) held
                else runCatching { ScoresStore.fetch(l, day).also { d.scores.put(it) } }.getOrNull() ?: held
            onDay(board?.games.orEmpty(), day, zone)
        }
    }
}
