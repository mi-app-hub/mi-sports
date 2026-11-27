// A league's page (follow it; or browse its scores, teams and standings; for golf, racing, tennis and MMA, what's on now) and a team's
// page (its games, roster and injuries, standings, season stats and news).
package com.jlees.misports.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GameCard
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.LocalDate
import java.time.ZoneId

/**
 * A league: follow it (every game on your scores and calendar), or browse it without following: today's scores, its
 * teams to follow one by one, its standings. Golf, racing, tennis and MMA show what's on now instead.
 */
@Composable
fun LeaguePage(vm: SportsViewModel, league: League) {
    val ui = LocalUi.current
    var tab by rememberSaveable(league) { mutableStateOf("Scores") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) {
                Sym(league.icon, 26f, ui.cs.onSecondaryContainer)
            }
            Txt(if (vm.follows.isFollowed(league)) "Every game is on your scores" else "Follow for every game, or pick teams", 13f, ui.cs.onSurfaceVariant, ui.regular,
                Modifier.padding(start = 16.dp).weight(1f), maxLines = 2, lineHeight = 18f)
            FollowButton(vm.follows.isFollowed(league)) { vm.toggleFollow(league) }
        }
        val tabs = when {
            league.hasTeams -> listOf("Scores", "Teams", "Standings")
            league == League.F1 -> listOf("Scores", "Drivers", "Constructors", "Winners") // Jolpica's
            else -> listOf("Scores")
        }
        if (tabs.size > 1) Tabs(tabs, tab) { tab = it }
        TabContent(tab) { t ->
            when (t) {
                "Teams" -> {
                    val (teams, retry) = rememberLoad(league) { Espn.teams(league) }
                    PageList { loaded(teams, retry) { list -> items(list, key = { it.key }) { tm -> TeamRow(vm, tm, tm.abbrev) { vm.open(Page.TeamPage(tm)) } } } }
                }
                "Standings" -> {
                    val (st, retry) = rememberLoad(league) { Espn.standings(league) }
                    PageList { loaded(st, retry) { groups -> standings(vm, groups, null) } }
                }
                "Drivers", "Constructors", "Winners" -> {
                    val (table, retry) = rememberLoad("f1:$t") {
                        when (t) { "Drivers" -> com.jlees.misports.league.Jolpica.drivers(); "Constructors" -> com.jlees.misports.league.Jolpica.constructors(); else -> com.jlees.misports.league.Jolpica.winners() }
                    }
                    PageList {
                        loaded(table, retry) { tb -> item(key = "t") { StatTableView(tb) } }
                        item(key = "src") { Txt("From Jolpica", 11f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, top = 8.dp)) }
                    }
                }
                else -> {
                    // today's games for a league with teams; what's on now for golf, racing, tennis and MMA (their events span days)
                    val (now, retry) = rememberLoad("$league:now", every = { 60 }) { if (league.hasTeams) Espn.scoreboard(league, java.time.LocalDate.now()) else Espn.scoreboardNow(league) }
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

/** Follow (filled) or Following (tonal, with a filled star), for a team, a player or a league. */
@Composable
fun FollowButton(followed: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    if (followed) FilledTonalButton(onClick = onClick, Modifier.height(40.dp)) { Sym("star_fill", 18f, ui.cs.onSecondaryContainer, Modifier.padding(end = 6.dp)); Txt("Following", 14f, ui.cs.onSecondaryContainer, ui.bold) }
    else Button(onClick = onClick, Modifier.height(40.dp)) { Sym("star", 18f, ui.cs.onPrimary, Modifier.padding(end = 6.dp)); Txt("Follow", 14f, ui.cs.onPrimary, ui.bold) }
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
    val (info, _) = rememberLoad(team.key) { Espn.team(team.league, team.id) }
    // a fresher name or logo for a followed team
    LaunchedEffect(info) { (info as? Load.Done)?.value?.team?.let { vm.follows.refreshDetails(it) } }
    val ti = (info as? Load.Done)?.value
    Column(Modifier.fillMaxSize()) {
        // header: logo, name, record and place, and the follow button
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(ti?.team?.logo ?: team.logo, team.name, 56.dp)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Txt(team.name, 18f, ui.cs.onSurface, ui.bold, maxLines = 2)
                Txt(listOfNotNull(ti?.record, ti?.standing).joinToString(" · ").ifEmpty { team.league.title }, 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2, lineHeight = 18f)
            }
            FollowButton(vm.follows.isFollowed(team)) { vm.toggleFollow(team) }
        }
        // SofaScore's order: an overview first, then matches, squad, standings, stats, news (and the NFL's depth chart)
        Tabs(listOfNotNull("Details", "Games", "Roster", "Depth Chart".takeIf { team.league == League.NFL }, "Standings", "Stats", "News"), tab) { tab = it }
        TabContent(tab) { t -> when (t) {
            "Details" -> {
                val (sched, retry) = rememberLoad(team.key) { Espn.schedule(team.league, team.id) }
                PageList {
                    loaded(sched, retry) { games ->
                        // the next game; when it's on, the scores' live copy (the schedule's has no score)
                        val next = games.firstOrNull { it.state != GameState.FINAL }?.let { n -> vm.scores.boards.values.firstNotNullOfOrNull { b -> b.games.firstOrNull { it.id == n.id } } ?: n }
                        val past = games.filter { it.state == GameState.FINAL }
                        if (next != null) {
                            item(key = "h:next") { GroupHeader(if (next.state == GameState.LIVE) "Now" else "Next Game") }
                            item(key = "next") { GameCard(next, vm.settings.showOdds, vm.follows.all, featured = next.state == GameState.LIVE) { vm.open(Page.GamePage(next.league, next.id, next)) } }
                        }
                        if (past.isNotEmpty()) {
                            item(key = "h:form") { GroupHeader("Form") }
                            item(key = "form") { FormStrip(past.takeLast(5), team) }
                            item(key = "h:last") { GroupHeader("Last Game") }
                            item(key = "last") { past.last().let { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } } }
                        }
                        if (games.isEmpty()) item(key = "none") { EmptyState("event", "No Games Scheduled") }
                        ti?.standing?.let { st -> item(key = "st") { InfoRow("Standing", listOfNotNull(st, ti.record).joinToString(" · ")) } }
                    }
                }
            }
            "Depth Chart" -> {
                // Sleeper's depth chart, lined up with ESPN's roster by player id
                val (chart, retry) = rememberLoad("${team.key}:depth") { com.jlees.misports.league.depthChart(Espn.roster(team.league, team.id), com.jlees.misports.league.Sleeper.players(ctx)) }
                PageList {
                    loaded(chart, retry) { groups ->
                        if (groups.isEmpty()) item(key = "none") { EmptyState("groups", "No Depth Chart") }
                        groups.forEach { g ->
                            item(key = "h:${g.title}") { GroupHeader(g.title) }
                            items(g.players, key = { "d:${g.title}:${it.id}" }) { p ->
                                FollowRow(p.photo, p.name, p.line, round = true, onClick = { vm.open(Page.PlayerPage(team.league, p.id, p.name)) }) { Jersey(p.jersey) }
                            }
                        }
                        item(key = "src") { Txt("From Sleeper", 11f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, top = 8.dp)) }
                    }
                }
            }
            "Games" -> {
                val (sched, retry) = rememberLoad(team.key) { Espn.schedule(team.league, team.id) }
                PageList {
                    loaded(sched, retry) { games ->
                        val upcoming = games.filter { it.state != GameState.FINAL }
                        val results = games.filter { it.state == GameState.FINAL }.asReversed()
                        if (games.isEmpty()) item(key = "none") { EmptyState("event", "No Games Scheduled") }
                        if (upcoming.isNotEmpty()) item(key = "h:up") { GroupHeader("Coming Up") }
                        items(upcoming, key = { "u:${it.id}" }) { g -> ScheduleRow(g, team) { vm.open(Page.GamePage(g.league, g.id, g)) } }
                        if (results.isNotEmpty()) item(key = "h:res") { GroupHeader("Results") }
                        items(results, key = { "r:${it.id}" }) { g -> ScheduleRow(g, team) { vm.open(Page.GamePage(g.league, g.id, g)) } }
                    }
                }
            }
            "Roster" -> {
                val (roster, retry) = rememberLoad(team.key) { Espn.roster(team.league, team.id) to runCatching { Espn.injuries(team.league, team.id) }.getOrDefault(emptyList()) }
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
                val (st, retry) = rememberLoad(team.league) { Espn.standings(team.league) }
                PageList {
                    loaded(st, retry) { groups ->
                        // the table with this team in it first
                        val sorted = groups.sortedBy { g -> if (g.rows.any { it.team.id == team.id }) 0 else 1 }
                        standings(vm, sorted, team)
                    }
                }
            }
            "Stats" -> {
                val (stats, retry) = rememberLoad(team.key) { Espn.teamStats(team.league, team.id) }
                PageList {
                    loaded(stats, retry) { list ->
                        if (list.isEmpty()) item(key = "none") { EmptyState("bar_chart", "No Stats Yet") }
                        items(list, key = { it.first }) { (k, v) -> InfoRow(k, v) }
                    }
                }
            }
            else -> {
                val (news, retry) = rememberLoad(team.key) { Espn.teamNews(team.league, team.id) }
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

/** A game in a team's season: the date, the opponent (vs at home, at away), and the result or start time. */
@Composable
private fun ScheduleRow(g: Game, team: Team, onClick: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    val me = g.sides.firstOrNull { it.id == team.id }
    val them = g.sides.firstOrNull { it.id != team.id }
    Row(Modifier.fillMaxWidth().listRow().touchable(onClick = onClick).padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(92.dp)) {
            Txt(shortDate(g.start, zone, LocalDate.now()), 12f, ui.cs.primary, ui.semibold, maxLines = 1)
            if (g.state == GameState.PRE) Txt(statusLine(g, zone, android.text.format.DateFormat.is24HourFormat(ctx)), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
        }
        Txt(if (me?.home == true) "vs" else "at", 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(22.dp))
        Logo(them?.logo, them?.name ?: "", 24.dp)
        Txt(them?.short ?: g.title ?: "", 15f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 10.dp).weight(1f), maxLines = 1)
        val result = when (g.state) {
            GameState.FINAL -> "${if (me?.winner == true) "W" else if (them?.winner == true) "L" else "T"} ${me?.score ?: ""}-${them?.score ?: ""}"
            GameState.LIVE -> "${me?.score ?: 0}-${them?.score ?: 0} · ${g.status}"
            GameState.PRE -> ""
        }
        Txt(result, 14f, if (g.state == GameState.LIVE) ui.cs.primary else if (me?.winner == true) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.extrabold, Modifier.padding(start = 8.dp), align = TextAlign.End, maxLines = 1)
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
 * error colour, T in grey. Each opens its game.
 */
@Composable
private fun FormStrip(games: List<Game>, team: Team) {
    val ui = LocalUi.current
    Row(Modifier.listInset().padding(start = 4.dp, top = 2.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        games.forEach { g ->
            val me = g.sides.firstOrNull { it.id == team.id }
            val them = g.sides.firstOrNull { it.id != team.id }
            val (letter, bg, fg) = when {
                me?.winner == true -> Triple("W", ui.cs.primary, ui.cs.onPrimary)
                them?.winner == true -> Triple("L", ui.cs.error, ui.cs.onError)
                else -> Triple("T", ui.cs.outline, ui.cs.surface)
            }
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(bg), contentAlignment = Alignment.Center) { Txt(letter, 14f, fg, ui.extrabold, scaled = false) }
        }
    }
}
