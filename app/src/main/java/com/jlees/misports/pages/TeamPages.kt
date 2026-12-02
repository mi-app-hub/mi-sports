// A league's page (follow it; or browse its scores, teams and standings; for golf, racing, tennis and MMA, what's on now) and a team's
// page (its games, roster and injuries, standings, season stats and news).
package com.jlees.misports.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GameCard
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.LocalDate

/**
 * A league: follow it (every game on your scores and calendar), or browse it without following: today's scores, its
 * teams to follow one by one, its standings. Golf, racing, tennis and MMA show what's on now instead.
 */
@Composable
fun LeaguePage(vm: SportsViewModel, league: League) {
    val ui = LocalUi.current
    var tab by rememberSaveable(league) { mutableStateOf("Scores") }
    Column(Modifier.fillMaxSize()) {
        PageHeader(
            leading = { Box(Modifier.size(72.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) { Sym(league.icon, 40f, ui.cs.onSecondaryContainer) } },
            trailing = { Row { PinAllButton(vm, vm.follows.isPinned(league), league.title) { vm.togglePin(league) }; FollowStar(vm.follows.isFollowed(league), league.title) { vm.toggleFollow(league) } } },
        ) {
            // its name here, as a team's and player's pages have theirs (the sheet's title only says "League")
            Txt(league.title, 22f, ui.cs.onSurface, ui.extrabold, maxLines = 2, lineHeight = 26f)
            Txt(listOfNotNull(league.gender, if (vm.follows.isFollowed(league)) "Every game is on your scores" else "Follow for every game, or pick teams").joinToString(" · "), 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2, lineHeight = 18f)
        }
        val tabs = when {
            league.hasTeams -> listOf("Scores", "Teams", "Standings")
            league == League.F1 -> listOf("Scores", "Drivers", "Constructors", "Winners") // Jolpica's
            else -> listOf("Scores")
        } + listOfNotNull("Tournaments".takeIf { com.jlees.misports.catalog.Catalog.hasTournaments(league) })
        if (tabs.size > 1) Tabs(tabs, tab) { tab = it }
        TabContent(tab) { t ->
            when (t) {
                "Teams" -> {
                    val (teams, retry) = rememberLoad("$league:teams") { com.jlees.misports.catalog.Catalog.teams(league) }
                    PageList {
                        loaded(teams, retry) { list ->
                            // a league whose teams ESPN doesn't list (college field hockey): its games still open each team
                            if (list.isEmpty()) item(key = "none") { EmptyState("groups", "No Teams Listed") }
                            items(list, key = { it.key }) { tm -> TeamRow(vm, tm, tm.abbrev) { vm.open(Page.TeamPage(tm)) } }
                        }
                    }
                }
                "Tournaments" -> LeagueTournaments(vm, league)
                "Standings" -> {
                    val (st, retry) = rememberLoad("$league:standings") { com.jlees.misports.catalog.Catalog.standings(league) }
                    PageList { loaded(st, retry) { groups -> standings(vm, groups, null) } }
                }
                "Drivers", "Constructors", "Winners" -> {
                    val (table, retry) = rememberLoad("f1:$t") {
                        when (t) { "Drivers" -> com.jlees.misports.league.Jolpica.drivers(); "Constructors" -> com.jlees.misports.league.Jolpica.constructors(); else -> com.jlees.misports.league.Jolpica.winners() }
                    }
                    PageList {
                        loaded(table, retry) { tb -> item(key = "t") { StatTableView(tb) } }
                        item(key = "src") { SourceLine("Jolpica") }
                    }
                }
                else -> {
                    // today's games for a league with teams; what's on now for golf, racing, tennis and MMA (their events span days)
                    val (now, retry) = rememberLoad("$league:now", every = { 60 }) { if (league.hasTeams) com.jlees.misports.catalog.Catalog.scoreboard(league, java.time.LocalDate.now()) else com.jlees.misports.catalog.Catalog.scoreboardNow(league) }
                    PageList {
                        loaded(now, retry) { games ->
                            if (games.isEmpty()) item(key = "none") { EmptyState(league.icon, if (league.hasTeams) "No Games Today" else "Nothing On Right Now") }
                            items(homeOrder(games, vm.follows.all), key = { "g:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
                        }
                    }
                }
            }
        }
    }
}

/** Standings tables; [mine]: the team to light up. Tapping a team opens it. */
private fun androidx.compose.foundation.lazy.LazyListScope.standings(vm: SportsViewModel, groups: List<StandingsGroup>, mine: Team?) {
    if (groups.isEmpty()) item(key = "none") { EmptyState("leaderboard", "No Standings") }
    groups.forEachIndexed { i, g ->
        item(key = "st:$i") {
            val teams = g.rows.associateBy { it.team.id }
            // each team's logo, and the one this page is about (or any you follow) lit up
            StatTableView(
                StatTable(g.title, g.labels, g.rows.mapIndexed { n, r -> StatRow("${n + 1}  ${r.team.short.ifEmpty { r.team.name }}", r.values, r.team.id, r.team.logo) }),
                onPlayer = { id, _ -> teams[id]?.let { vm.open(Page.TeamPage(it.team)) } },
                highlight = { r -> r.playerId == mine?.id || teams[r.playerId]?.team?.let { vm.follows.isFollowed(it) } == true },
            )
        }
    }
}

@Composable
fun TeamPage(vm: SportsViewModel, team: Team) {
    val ui = LocalUi.current
    var tab by rememberSaveable(team.key) { mutableStateOf("Details") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val (info, _) = rememberLoad("${team.key}:info") { com.jlees.misports.catalog.Catalog.team(team.league, team.id) }
    // a fresher name or logo for a followed team
    LaunchedEffect(info) { (info as? Load.Done)?.value?.team?.let { vm.follows.refreshDetails(it) } }
    val ti = (info as? Load.Done)?.value
    Column(Modifier.fillMaxSize()) {
        // header: logo, name, record and place, and the follow button
        PageHeader(leading = { Logo(ti?.team?.logo ?: team.logo, team.name, 88.dp) }, trailing = { Row { PinAllButton(vm, vm.follows.isPinned(team), team.short.ifEmpty { team.name }) { vm.togglePin(team) }; FollowStar(vm.follows.isFollowed(team), team.name) { vm.toggleFollow(team) } } }) {
            Txt(team.name, 20f, ui.cs.onSurface, ui.extrabold, maxLines = 3)
            Txt(listOfNotNull(ti?.record, ti?.standing).joinToString(" · ").ifEmpty { team.league.title }, 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2, lineHeight = 18f)
        }
        // SofaScore's order: an overview first, then matches, squad, standings, stats, news (and the NFL's depth chart)
        Tabs(listOfNotNull("Details", "Games", "Roster", "Depth Chart".takeIf { team.league == League.NFL }, "Standings", "Stats", "News".takeIf { team.league.mlbSportId == null }), tab) { tab = it }
        TabContent(tab) { t -> when (t) {
            "Details" -> {
                val (sched, retry) = rememberLoad("${team.key}:schedule") { com.jlees.misports.catalog.Catalog.schedule(team.league, team.id) }
                PageList {
                    loaded(sched, retry) { games ->
                        // the next game; when it's on, the scores' live copy (the schedule's has no score)
                        val next = games.firstOrNull { it.state != GameState.FINAL }?.let { n -> vm.scores.boards.values.firstNotNullOfOrNull { b -> b.games.firstOrNull { it.id == n.id } } ?: n }
                        val past = games.filter { it.state == GameState.FINAL }
                        if (next != null) {
                            item(key = "h:next") { Heading(if (next.state == GameState.LIVE) "Now" else "Next Game") }
                            item(key = "next") { GameCard(next, vm.settings.showOdds, vm.follows.all, featured = next.state == GameState.LIVE) { vm.open(Page.GamePage(next.league, next.id, next)) } }
                        }
                        if (past.isNotEmpty()) {
                            item(key = "h:form") { Heading("Form") }
                            item(key = "form") { FormStrip(past.takeLast(5), team) { g -> vm.open(Page.GamePage(g.league, g.id, g)) } }
                            item(key = "h:last") { Heading("Last Game") }
                            item(key = "last") { past.last().let { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } } }
                        }
                        if (games.isEmpty()) item(key = "none") { EmptyState("event", "No Games Scheduled") }
                        ti?.standing?.let { st -> item(key = "st") { InfoRow("Standing", listOfNotNull(st, ti.record).joinToString(" · ")) } }
                        item(key = "league") { InfoRow("League", team.league.title) { vm.open(Page.LeaguePage(team.league)) } }
                    }
                }
            }
            "Depth Chart" -> {
                // Sleeper's depth chart, lined up with ESPN's roster by player id
                val (chart, retry) = rememberLoad("${team.key}:depth") { com.jlees.misports.league.depthChart(com.jlees.misports.catalog.Catalog.roster(team.league, team.id), com.jlees.misports.league.Sleeper.players(ctx)) }
                PageList {
                    loaded(chart, retry) { groups ->
                        if (groups.isEmpty()) item(key = "none") { EmptyState("groups", "No Depth Chart") }
                        groups.forEach { g ->
                            item(key = "h:${g.title}") { GroupHeader(g.title) }
                            items(g.players, key = { "d:${g.title}:${it.id}" }) { p ->
                                FollowRow(p.photo, p.name, p.line, round = true, onClick = { vm.open(Page.PlayerPage(team.league, p.id, p.name)) }) { Jersey(p.jersey) }
                            }
                        }
                        item(key = "src") { SourceLine("Sleeper") }
                    }
                }
            }
            "Games" -> {
                val (sched, retry) = rememberLoad("${team.key}:schedule") { com.jlees.misports.catalog.Catalog.schedule(team.league, team.id) }
                PageList {
                    loaded(sched, retry) { games ->
                        val upcoming = games.filter { it.state != GameState.FINAL }
                        val results = games.filter { it.state == GameState.FINAL }.asReversed()
                        if (games.isEmpty()) item(key = "none") { EmptyState("event", "No Games Scheduled") }
                        if (upcoming.isNotEmpty()) item(key = "h:up") { GroupHeader("Coming Up") }
                        items(upcoming, key = { "u:${it.id}" }) { g -> SeasonGame(vm, g) }
                        if (results.isNotEmpty()) item(key = "h:res") { GroupHeader("Results") }
                        items(results, key = { "r:${it.id}" }) { g -> SeasonGame(vm, g) }
                    }
                }
            }
            "Roster" -> {
                val (roster, retry) = rememberLoad("${team.key}:roster") { com.jlees.misports.catalog.Catalog.roster(team.league, team.id) to runCatching { com.jlees.misports.catalog.Catalog.injuries(team.league, team.id) }.getOrDefault(emptyList()) }
                PageList {
                    loaded(roster, retry) { (groups, injuries) ->
                        if (injuries.isNotEmpty()) {
                            item(key = "h:inj") { GroupHeader("Injuries") }
                            items(injuries, key = { "i:${it.playerId ?: it.name}" }) { inj -> InjuryRow(inj) { inj.playerId?.let { vm.open(Page.PlayerPage(team.league, it, inj.name)) } } }
                        }
                        if (groups.isEmpty()) item(key = "none") { EmptyState("groups", "No Roster") }
                        groups.forEach { g ->
                            item(key = "h:${g.title}") { GroupHeader(g.title) }
                            items(g.players, key = { "p:${g.title}:${it.id}" }) { p ->
                                FollowRow(p.photo, p.name, p.line, round = true, onClick = { vm.open(Page.PlayerPage(team.league, p.id, p.name)) }) { Jersey(p.jersey) }
                            }
                        }
                    }
                }
            }
            "Standings" -> {
                val (st, retry) = rememberLoad("${team.league}:standings") { com.jlees.misports.catalog.Catalog.standings(team.league) }
                PageList {
                    loaded(st, retry) { groups ->
                        // the table with this team in it first
                        val sorted = groups.sortedBy { g -> if (g.rows.any { it.team.id == team.id }) 0 else 1 }
                        standings(vm, sorted, team)
                    }
                }
            }
            "Stats" -> {
                val (stats, retry) = rememberLoad("${team.key}:stats") { com.jlees.misports.catalog.Catalog.teamStats(team.league, team.id) }
                PageList {
                    loaded(stats, retry) { list ->
                        if (list.isEmpty()) item(key = "none") { EmptyState("bar_chart", "No Stats Yet") }
                        items(list, key = { it.first }) { (k, v) -> InfoRow(k, v) }
                    }
                }
            }
            else -> {
                val (news, retry) = rememberLoad("${team.key}:news") { com.jlees.misports.catalog.Catalog.teamNews(team.league, team.id) }
                PageList {
                    loaded(news, retry) { list ->
                        if (list.isEmpty()) item(key = "none") { EmptyState("newspaper", "No News") }
                        itemsIndexed(list, key = { i, _ -> "n:$i" }) { _, a -> ArticleRow(a) }
                    }
                }
            }
        } }
    }
}

@Composable
private fun InjuryRow(i: Injury, onClick: () -> Unit) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().listRow().touchable(onClick = onClick).padding(horizontal = 15.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(i.name, 16f, ui.cs.onSurface, ui.bold, Modifier.weight(1f), maxLines = 1)
            Txt(i.status, 12f, if (i.status.equals("Out", true)) ui.cs.error else ui.cs.tertiary, ui.bold)
        }
        if (i.note.isNotEmpty()) Txt(i.note, 12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), maxLines = 2, lineHeight = 16f)
    }
}

/** A squad row's shirt number, at the end and muted (as SofaScore shows it). */
@Composable
private fun Jersey(n: String?) {
    val ui = LocalUi.current
    if (n != null) Txt(n, 15f, ui.cs.onSurfaceVariant, ui.bold, Modifier.padding(start = 8.dp))
}

/**
 * The last few results as letters in coloured squares, oldest first (SofaScore's form): W in the accent, L in the
 * error colour, T in grey. Each opens its game (a 48dp target around the 30dp square).
 */
@Composable
private fun FormStrip(games: List<Game>, team: Team, onOpen: (Game) -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.listInset().padding(bottom = 2.dp)) {
        games.forEach { g ->
            val me = g.sides.firstOrNull { it.id == team.id }
            val them = g.sides.firstOrNull { it.id != team.id }
            val (letter, bg, fg) = when {
                me?.winner == true -> Triple("W", ui.cs.primary, ui.cs.onPrimary)
                them?.winner == true -> Triple("L", ui.cs.error, ui.cs.onError)
                else -> Triple("T", ui.cs.outline, ui.cs.surface)
            }
            // a screen reader hears the result and who it was against, not just the letter
            val said = "${when (letter) { "W" -> "Won"; "L" -> "Lost"; else -> "Tied" }} vs ${them?.short ?: ""}"
            // 30dp to see, 48dp to tap
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).touchable { onOpen(g) }.semantics(mergeDescendants = true) { contentDescription = said }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(bg), contentAlignment = Alignment.Center) { Txt(letter, 14f, fg, ui.extrabold, scaled = false) }
            }
        }
    }
}

/** A game in a team's season: the match row (with its date, as every game not today has). */
@Composable
private fun SeasonGame(vm: SportsViewModel, g: Game) = GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) }
