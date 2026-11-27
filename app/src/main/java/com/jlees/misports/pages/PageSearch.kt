// Searching inside a page: on a player, their info, stats, games and news; on a team, its players, games, stats,
// injuries and news; on a league, its teams, players and games. (Elsewhere the Pill searches every team and player.)
// Each loads what it searches once (not again as you type) and filters as you type.
package com.jlees.misports.pages

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GameCard
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.league.Jolpica
import com.jlees.misports.league.Sleeper
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.EmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The search placeholder for a page: what it searches. */
fun searchHint(p: Page?): String = when (p) {
    is Page.PlayerPage -> "Search ${p.name}"
    is Page.TeamPage -> "Search ${p.team.short.ifEmpty { p.team.name }}"
    is Page.LeaguePage -> "Search ${p.league.short}"
    else -> "Search teams and players"
}

/** Whether a page searches itself (rather than every team and player). */
fun searchesItself(p: Page?) = p is Page.PlayerPage || p is Page.TeamPage || p is Page.LeaguePage

private fun String.has(q: String) = contains(q, ignoreCase = true)

/**
 * [t] cut to what matches [q]: the columns whose label matches (all rows), else the rows whose name matches (all
 * columns); null when nothing does.
 */
internal fun StatTable.matching(q: String): StatTable? {
    val cols = labels.indices.filter { labels[it].has(q) }
    if (cols.isNotEmpty()) return StatTable(title, cols.map { labels[it] }, rows.map { r -> StatRow(r.name, cols.map { r.values.getOrElse(it) { "" } }, r.playerId, r.image) })
    val rows = rows.filter { it.name.has(q) }
    return if (rows.isEmpty()) null else StatTable(title, labels, rows)
}

@Composable
fun PlayerSearch(vm: SportsViewModel, league: League, id: String, q: String) {
    val ctx = LocalContext.current
    val (all, retry) = rememberLoad("$league:$id:search") {
        val bio = Espn.athlete(league, id)
        val (season, news) = runCatching { Espn.overview(league, id) }.getOrDefault(null to emptyList())
        val tables = listOfNotNull(season, runCatching { Espn.gameLog(league, id) }.getOrNull()) + runCatching { Espn.career(league, id) }.getOrDefault(emptyList())
        val sleeper = if (league == League.NFL) runCatching { Sleeper.forPlayer(ctx, id) }.getOrNull() else null
        PlayerData(bio?.facts.orEmpty() + bio?.season.orEmpty() + sleeper?.lines.orEmpty(), tables, news)
    }
    PageList {
        loaded(all, retry) { d ->
            val facts = d.facts.filter { (k, v) -> k.has(q) || v.has(q) }
            val tables = d.tables.mapNotNull { it.matching(q) }
            val news = d.news.filter { it.headline.has(q) || it.summary.has(q) }
            if (facts.isEmpty() && tables.isEmpty() && news.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            if (facts.isNotEmpty()) item(key = "h:f") { GroupHeader("Info") }
            itemsIndexed(facts, key = { i, _ -> "f:$i" }) { _, (k, v) -> InfoRow(k, v) }
            if (tables.isNotEmpty()) item(key = "h:s") { GroupHeader("Stats") }
            itemsIndexed(tables, key = { i, _ -> "s:$i" }) { _, t -> StatTableView(t) }
            news(news)
        }
    }
}

private class PlayerData(val facts: List<Pair<String, String>>, val tables: List<StatTable>, val news: List<Article>)

@Composable
fun TeamSearch(vm: SportsViewModel, team: Team, q: String) {
    val (all, retry) = rememberLoad("${team.key}:search") {
        TeamData(
            roster = runCatching { Espn.roster(team.league, team.id) }.getOrDefault(emptyList()).flatMap { it.players }.distinctBy { it.id },
            games = runCatching { Espn.schedule(team.league, team.id) }.getOrDefault(emptyList()),
            stats = runCatching { Espn.teamStats(team.league, team.id) }.getOrDefault(emptyList()),
            injuries = runCatching { Espn.injuries(team.league, team.id) }.getOrDefault(emptyList()),
            news = runCatching { Espn.teamNews(team.league, team.id) }.getOrDefault(emptyList()),
        )
    }
    PageList {
        loaded(all, retry) { d ->
            val players = d.roster.filter { it.name.has(q) || it.line.has(q) || it.jersey == q.trim() }
            val games = d.games.filter { g -> g.sides.any { it.id != team.id && (it.name.has(q) || it.abbrev.has(q)) } || g.title?.has(q) == true }
            val stats = d.stats.filter { (k, v) -> k.has(q) || v.has(q) }
            val injuries = d.injuries.filter { it.name.has(q) || it.status.has(q) || it.note.has(q) }
            val news = d.news.filter { it.headline.has(q) || it.summary.has(q) }
            if (players.isEmpty() && games.isEmpty() && stats.isEmpty() && injuries.isEmpty() && news.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            if (players.isNotEmpty()) item(key = "h:p") { GroupHeader("Players") }
            items(players, key = { "p:${it.id}" }) { p -> FollowRow(p.photo, p.name, p.line, round = true, onClick = { vm.open(Page.PlayerPage(team.league, p.id, p.name)) }) }
            if (games.isNotEmpty()) item(key = "h:g") { GroupHeader("Games") }
            items(games, key = { "g:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
            if (injuries.isNotEmpty()) item(key = "h:i") { GroupHeader("Injuries") }
            itemsIndexed(injuries, key = { i, _ -> "i:$i" }) { _, inj -> InfoRow(inj.name, listOf(inj.status, inj.note).filter { it.isNotEmpty() }.joinToString(" · ")) }
            if (stats.isNotEmpty()) item(key = "h:s") { GroupHeader("Stats") }
            itemsIndexed(stats, key = { i, _ -> "s:$i" }) { _, (k, v) -> InfoRow(k, v) }
            news(news)
        }
    }
}

private class TeamData(val roster: List<RosterPlayer>, val games: List<Game>, val stats: List<Pair<String, String>>, val injuries: List<Injury>, val news: List<Article>)

@Composable
fun LeagueSearch(vm: SportsViewModel, league: League, q: String) {
    // its teams (or, for Formula 1, its drivers and constructors) and today's games, loaded once
    val (all, retry) = rememberLoad("$league:search") {
        LeagueData(
            teams = if (league.hasTeams) runCatching { Espn.teams(league) }.getOrDefault(emptyList()) else emptyList(),
            games = runCatching { if (league.hasTeams) Espn.scoreboard(league, java.time.LocalDate.now()) else Espn.scoreboardNow(league) }.getOrDefault(emptyList()),
            tables = if (league == League.F1) listOfNotNull(runCatching { Jolpica.drivers() }.getOrNull(), runCatching { Jolpica.constructors() }.getOrNull()) else emptyList(),
        )
    }
    // its players: ESPN's search, kept to this league, after a pause in typing
    val players by produceState(emptyList<Found.PlayerHit>(), q) {
        delay(350)
        value = withContext(Dispatchers.IO) { runCatching { Espn.search(q) }.getOrDefault(emptyList()) }.filterIsInstance<Found.PlayerHit>().filter { it.league == league }
    }
    PageList {
        loaded(all, retry) { d ->
            val teams = d.teams.filter { it.name.has(q) || it.abbrev.has(q) }
            val games = d.games.filter { g -> g.sides.any { it.name.has(q) || it.abbrev.has(q) } || g.title?.has(q) == true }
            val tables = d.tables.mapNotNull { it.matching(q) }
            if (teams.isEmpty() && games.isEmpty() && tables.isEmpty() && players.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            if (teams.isNotEmpty()) item(key = "h:t") { GroupHeader("Teams") }
            items(teams, key = { it.key }) { t -> TeamRow(vm, t, t.abbrev) { vm.open(Page.TeamPage(t)) } }
            if (players.isNotEmpty()) item(key = "h:p") { GroupHeader("Players") }
            items(players, key = { it.key }) { p -> FoundRow(vm, p) }
            if (games.isNotEmpty()) item(key = "h:g") { GroupHeader("Games") }
            items(games, key = { "g:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
            itemsIndexed(tables, key = { i, _ -> "t:$i" }) { _, t -> StatTableView(t) }
        }
    }
}

private class LeagueData(val teams: List<Team>, val games: List<Game>, val tables: List<StatTable>)

private fun LazyListScope.news(news: List<Article>) {
    if (news.isNotEmpty()) item(key = "h:n") { GroupHeader("News") }
    itemsIndexed(news, key = { i, _ -> "n:$i" }) { _, a -> ArticleRow(a) }
}
