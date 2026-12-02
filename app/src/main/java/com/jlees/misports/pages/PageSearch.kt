// Searching inside a page, only what's on it: on a player, their info, stats, games and news; on a team, its players,
// games, stats, injuries and news; on a league, its teams, players and games; on a game, its leaders, box score,
// plays and team stats; on Following and Leagues, what's listed there. (Searching everything is the home Pill's.)
// Each loads what it searches once (not again as you type) and filters as you type.
package com.jlees.misports.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GameCard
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
    is Page.GamePage -> "Search This Game"
    is Page.TournamentPage -> "Search This Tournament"
    Page.Following -> "Search Following"
    Page.Leagues -> "Search Leagues"
    Page.Search, null -> "Search Everything"
}

private fun String.has(q: String) = contains(q, ignoreCase = true)

/** The leagues whose names (or sport) match [q]. */
private fun leaguesMatching(q: String) = League.entries.filter { it.title.has(q) || it.short.has(q) || it.sport.has(q) }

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
    val (all, retry) = rememberLoad("$league:$id:player-search") {
        val bio = com.jlees.misports.catalog.Catalog.athlete(league, id)
        val (season, news) = runCatching { com.jlees.misports.catalog.Catalog.overview(league, id) }.getOrDefault(null to emptyList())
        val tables = listOfNotNull(season, runCatching { com.jlees.misports.catalog.Catalog.gameLog(league, id) }.getOrNull()) + runCatching { com.jlees.misports.catalog.Catalog.career(league, id) }.getOrDefault(emptyList())
        val sleeper = if (league == League.NFL) runCatching { Sleeper.forPlayer(ctx, id) }.getOrNull() else null
        PlayerData(bio?.facts.orEmpty() + bio?.season.orEmpty() + sleeper?.lines.orEmpty(), tables, news)
    }
    PageList {
        loaded(all, retry) { d ->
            val facts = d.facts.filter { (k, v) -> k.has(q) || v.has(q) }
            val tables = d.tables.mapNotNull { it.matching(q) }
            val news = d.news.filter { it.headline.has(q) || it.summary.has(q) }
            if (facts.isEmpty() && tables.isEmpty() && news.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            section("f", "Info", facts) { (k, v) -> InfoRow(k, v) }
            section("s", "Stats", tables) { StatTableView(it) }
            section("n", "News", news) { ArticleRow(it) }
        }
    }
}

private class PlayerData(val facts: List<Pair<String, String>>, val tables: List<StatTable>, val news: List<Article>)

@Composable
fun TeamSearch(vm: SportsViewModel, team: Team, q: String) {
    val (all, retry) = rememberLoad("${team.key}:search") {
        TeamData(
            roster = runCatching { com.jlees.misports.catalog.Catalog.roster(team.league, team.id) }.getOrDefault(emptyList()).flatMap { it.players }.distinctBy { it.id },
            games = runCatching { com.jlees.misports.catalog.Catalog.schedule(team.league, team.id) }.getOrDefault(emptyList()),
            stats = runCatching { com.jlees.misports.catalog.Catalog.teamStats(team.league, team.id) }.getOrDefault(emptyList()),
            injuries = runCatching { com.jlees.misports.catalog.Catalog.injuries(team.league, team.id) }.getOrDefault(emptyList()),
            news = runCatching { com.jlees.misports.catalog.Catalog.teamNews(team.league, team.id) }.getOrDefault(emptyList()),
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
            section("p", "Players", players, { "p:${it.id}" }) { p -> FollowRow(p.photo, p.name, p.line, round = true, onClick = { vm.open(Page.PlayerPage(team.league, p.id, p.name)) }) }
            section("g", "Games", games, { "g:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
            section("i", "Injuries", injuries) { inj -> InfoRow(inj.name, listOf(inj.status, inj.note).filter { it.isNotEmpty() }.joinToString(" · ")) }
            section("s", "Stats", stats) { (k, v) -> InfoRow(k, v) }
            section("n", "News", news) { ArticleRow(it) }
        }
    }
}

private class TeamData(val roster: List<RosterPlayer>, val games: List<Game>, val stats: List<Pair<String, String>>, val injuries: List<Injury>, val news: List<Article>)

@Composable
fun LeagueSearch(vm: SportsViewModel, league: League, q: String) {
    // its teams (or, for Formula 1, its drivers and constructors) and today's games, loaded once
    val (all, retry) = rememberLoad("$league:search") {
        LeagueData(
            teams = if (league.hasTeams) runCatching { com.jlees.misports.catalog.Catalog.teams(league) }.getOrDefault(emptyList()) else emptyList(),
            games = runCatching { if (league.hasTeams) com.jlees.misports.catalog.Catalog.scoreboard(league, java.time.LocalDate.now()) else com.jlees.misports.catalog.Catalog.scoreboardNow(league) }.getOrDefault(emptyList()),
            tables = if (league == League.F1) listOfNotNull(runCatching { Jolpica.drivers() }.getOrNull(), runCatching { Jolpica.constructors() }.getOrNull()) else emptyList(),
        )
    }
    // its players: the search of the source that covers it (only that one), kept to this league, after a pause in typing
    val players by produceState(emptyList<Found.PlayerHit>(), q) {
        delay(350)
        val cat = com.jlees.misports.catalog.Catalog
        value = withContext(Dispatchers.IO) { runCatching { cat.searchSource(com.jlees.misports.catalog.Sources.of(league), q).found }.getOrDefault(emptyList()) }.filterIsInstance<Found.PlayerHit>().filter { it.league == league }
    }
    PageList {
        loaded(all, retry) { d ->
            val teams = d.teams.filter { it.name.has(q) || it.abbrev.has(q) }
            val games = d.games.filter { g -> g.sides.any { it.name.has(q) || it.abbrev.has(q) } || g.title?.has(q) == true }
            val tables = d.tables.mapNotNull { it.matching(q) }
            if (teams.isEmpty() && games.isEmpty() && tables.isEmpty() && players.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            section("t", "Teams", teams, { it.key }) { t -> TeamRow(vm, t, t.abbrev) { vm.open(Page.TeamPage(t)) } }
            section("p", "Players", players, { it.key }) { p -> FoundRow(vm, p) }
            section("g", "Games", games, { "g:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
            itemsIndexed(tables, key = { i, _ -> "t:$i" }) { _, t -> StatTableView(t) }
        }
    }
}

private class LeagueData(val teams: List<Team>, val games: List<Game>, val tables: List<StatTable>)

/** A game: its leaders, players' lines in the box score, plays, team stats and info (a field or match: who's in it). */
@Composable
fun GameSearch(vm: SportsViewModel, league: League, id: String, seed: Game?, q: String) {
    var allPlays by remember(q) { mutableStateOf(false) }
    val (all, retry) = rememberLoad("$league:$id:game-search") {
        if (league.kind == Kind.TEAMS) com.jlees.misports.catalog.Catalog.summary(league, id)
        else com.jlees.misports.catalog.Catalog.scoreboardNow(league).firstOrNull { it.id == id }?.let { GameDetail(it) }
    }
    PageList {
        loaded(all, retry) { d ->
            val g = d?.game ?: seed
            val sides = g?.sides.orEmpty().filter { it.name.has(q) || it.abbrev.has(q) }.takeIf { g?.league?.kind != Kind.TEAMS }.orEmpty()
            val leaders = d?.leaders.orEmpty().filter { it.name.has(q) || it.category.has(q) || it.teamAbbrev.has(q) }
            // each side's box score cut to the matching players (or the matching columns)
            val box = d?.box.orEmpty().flatMap { (team, tables) -> tables.mapNotNull { it.matching(q) }.map { team to it } }
            val plays = d?.plays.orEmpty().filter { it.text.has(q) }
            val stats = d?.teamStats.orEmpty().filter { it.first.has(q) }
            val info = d?.info.orEmpty().filter { it.has(q) }
            if (g == null || listOf(sides, leaders, box, plays, stats, info).all { it.isEmpty() }) item(key = "none") { EmptyState("search", "No Matches") }
            if (g == null) return@loaded
            section("f", "Players", sides, { "f:${it.id}" }) { s -> InfoRow(s.name, listOfNotNull(s.place, s.score, s.record).joinToString(" · ")) }
            section("l", "Leaders", leaders) { l -> LeaderRow(vm, g, l) }
            section("b", "Box Score", box) { (team, t) ->
                StatTableView(StatTable(listOf(team, t.title).filter { it.isNotEmpty() }.joinToString(" · "), t.labels, t.rows),
                    onPlayer = { pid, name -> vm.open(Page.PlayerPage(league, pid, name)) }, nameLines = 2)
            }
            section("p", "Plays", if (allPlays) plays else plays.take(100), { "p:${it.id}" }) { p -> PlayRow(p, g) }
            if (!allPlays && plays.size > 100) item(key = "more:p") { ShowMore { allPlays = true } }
            section("s", "Team Stats", stats) { (label, a, h) -> TeamStatRow(g, label, a, h) }
            section("i", "Info", info) { line -> InfoRow("", line) }
        }
    }
}

/** Following: the teams, players and leagues you follow whose names match. */
@Composable
fun FollowingSearch(vm: SportsViewModel, q: String) {
    val f = vm.follows
    val teams = f.teams.filter { it.name.has(q) || it.abbrev.has(q) || it.league.title.has(q) }
    val players = f.players.filter { it.name.has(q) || it.teamName?.has(q) == true }
    val leagues = f.leagues.filter { it.title.has(q) || it.short.has(q) }
    PageList {
        if (teams.isEmpty() && players.isEmpty() && leagues.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
        section("t", "Teams", teams, { it.key }) { t -> TeamRow(vm, t) { vm.open(Page.TeamPage(t)) } }
        section("p", "Players", players, { it.key }) { p -> PlayerRow(vm, p) }
        section("g", "Leagues", leagues, { "L:${it.name}" }) { l -> LeagueRow(vm, l) }
    }
}

/** Leagues: the leagues whose names (or sport) match. */
@Composable
fun LeaguesSearch(vm: SportsViewModel, q: String) {
    val leagues = leaguesMatching(q)
    PageList {
        if (leagues.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
        section("g", "Leagues", leagues, { "L:${it.name}" }) { l -> LeagueRow(vm, l) }
    }
}

/**
 * Search, opened from the + (or Following's Search All): everything there is to follow. The leagues whose names (or
 * sport) match, and ESPN's teams and players, after a pause in typing.
 */
@Composable
fun EverythingSearch(vm: SportsViewModel, q: String) {
    val leagues = leaguesMatching(q)
    // what's known shows at once (Catalog's records), then each source's finds join as they come in; the last answer
    // stays up while the next is on its way, and "No Matches" waits for the answer to this query
    // more from the sources (Show More on teams or players): asked for only then
    var wide by remember(q) { mutableStateOf(false) }
    val answer by produceState(Answer("", emptyList(), false), q, wide) {
        if (q.length < 2) { value = Answer(q, emptyList(), false); return@produceState }
        var places = if (wide) value.places else emptyMap()
        val cat = com.jlees.misports.catalog.Catalog
        if (!wide) delay(350)
        val known = withContext(Dispatchers.IO) { runCatching { cat.searchKnown(q) }.getOrDefault(emptyList()) }
        // (asking again for more: what's showing stays while the rest comes)
        var all = if (wide) (value.found + known).distinctBy { it.key } else known
        var more = false
        value = Answer("", all, false, places)
        com.jlees.misports.catalog.Sources.all.forEach { src ->
            withContext(Dispatchers.IO) { runCatching { cat.searchSource(src, q, if (wide) cat.SEARCH_MORE else cat.SEARCH_FIRST) }.getOrNull() }?.let { f ->
                more = more || f.more
                places = places + f.places
                all = (all + f.found).distinctBy { it.key }
            }
            value = Answer("", all, false, places)
        }
        value = Answer(q, all, more && !wide, places)
    }
    // each section what most searches want (a competition's latest two seasons; the first teams and players), the rest
    // behind its Show More
    val (tournaments, teams, players) = com.jlees.misports.catalog.Catalog.sections(answer.found, answer.places)
    val opened = remember(q) { mutableStateListOf<String>() }
    // still being answered (the last answer is for another query, or a source hasn't come back): a bar at the top, and
    // while nothing's found yet, the placeholder rows rather than a blank page
    val searching = q.length >= 2 && answer.q != q
    Box(Modifier.fillMaxSize()) {
        PageList {
            section("g", "Leagues", leagues, { "L:${it.name}" }) { l -> LeagueRow(vm, l) }
            for ((id, title, found) in listOf(Triple("o", "Tournaments", tournaments), Triple("t", "Teams", teams), Triple("p", "Players", players))) {
                val (main, rest) = found
                section(id, title, main + if (id in opened) rest else emptyList(), { it.key }) { f -> FoundRow(vm, f) }
                // (teams and players: also more from the sources, asked for only now)
                val fetchMore = id != "o" && answer.more
                if ((rest.isNotEmpty() || fetchMore) && id !in opened) item(key = "more:$id") { ShowMore { opened += id; if (fetchMore) wide = true } }
            }
            val none = listOf(tournaments, teams, players).all { it.first.isEmpty() }
            if (searching && none) item(key = "searching") { com.jlees.misports.home.SkeletonRows(4) }
            if (answer.q == q && leagues.isEmpty() && none) item(key = "none") { EmptyState("search", "No Matches") }
        }
        if (searching) LoadingBar(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
    }
}

/** What search found for [q] (blank while still answering), whether a source has more to give ([more]), and each find's place in the answers. */
private class Answer(val q: String, val found: List<Found>, val more: Boolean, val places: Map<String, Int> = emptyMap())

/** A group of matches: its heading, then its rows ([key]: each row's, else its place); nothing when none match. */
private fun <T> LazyListScope.section(id: String, title: String, list: List<T>, key: ((T) -> Any)? = null, row: @Composable (T) -> Unit) {
    if (list.isEmpty()) return
    item(key = "h:$id") { Heading(title) }
    itemsIndexed(list, key = { i, x -> key?.invoke(x) ?: "$id:$i" }) { _, x -> row(x) }
}
