// A game's page: the score big at the top (or a leaderboard's name and status), a Pin to put it in the notifications,
// then its summary (leaders, odds and win chance, the league's own live detail, where and when), box score, plays and
// team stats. It refreshes by itself while the game is on.
package com.jlees.misports.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.league.Extra
import com.jlees.misports.league.LeagueExtras
import com.jlees.misports.live.rememberAlertAsk
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.ZoneId

@Composable
fun GamePage(vm: SportsViewModel, league: League, id: String, seed: Game? = null) {
    val ui = LocalUi.current
    // what the scores already know, or what the list that opened it had (shown at once)
    val known = vm.scores.boards.values.firstNotNullOfOrNull { b -> b.games.firstOrNull { it.id == id && it.league == league } } ?: seed
    var current by remember { mutableStateOf(known) }
    /** How often to refetch: the Refresh setting while it's on, every minute while it's about to start, else not. */
    fun every(): Int? = current?.let { g ->
        when {
            g.state == GameState.LIVE -> vm.settings.refresh.seconds
            g.state == GameState.PRE && g.start - System.currentTimeMillis() < 15 * 60_000 -> 60
            else -> null
        }
    }
    // a team game's full page; for golf, racing, tennis and MMA the game itself, from what's on in its league now
    val (detail, retry) = rememberLoad("$league:$id", every = ::every) {
        if (league.kind == Kind.TEAMS) Espn.summary(league, id)
        else Espn.scoreboardNow(league).firstOrNull { it.id == id }?.let { GameDetail(it) }
    }
    val d = (detail as? Load.Done)?.value
    val g = d?.game ?: known
    SideEffect { current = g }
    // the league's own extras, refetched when the game changes state (it starts, it ends) and each minute while on
    val (extra, _) = rememberLoad("$league:$id:extra:${g?.state}", every = { if (current?.state == GameState.LIVE) 60 else null }) { current?.let { LeagueExtras.forGame(it) } }
    val boxes = d?.takeIf { league.kind == Kind.TEAMS }

    val tabs = when (league.kind) {
        Kind.TEAMS -> listOf("Summary", "Box Score", "Plays", "Team Stats")
        Kind.FIELD -> listOf("Leaderboard", "Summary")
        Kind.MATCHES -> listOf("Summary")
    }
    var tab by rememberSaveable(id) { mutableStateOf(tabs.first()) }
    Column(Modifier.fillMaxSize()) {
        if (g == null) {
            if (detail == Load.Failed || detail is Load.Done) Unreachable(retry) else com.jlees.misports.home.SkeletonRows(4)
            return@Column
        }
        Scoreboard(vm, g)
        if (tabs.size > 1) Tabs(tabs, tab) { tab = it }
        // each tab its own list (each starts at its top), crossfading as the tab changes
        TabContent(tab) { t -> PageList {
            when (t) {
                "Leaderboard" -> {
                    if (g.sides.isEmpty()) item(key = "none") { EmptyState(league.icon, "No Leaderboard Yet") }
                    items(g.sides, key = { "s:${it.id}" }) { s ->
                        Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(s.place ?: "", 13f, ui.cs.primary, ui.bold, Modifier.width(36.dp))
                            Logo(s.logo, s.name, 24.dp, round = true)
                            Txt(s.name, 15f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 10.dp).weight(1f), maxLines = 1)
                            s.score?.let { Txt(it, 15f, ui.cs.onSurface, ui.extrabold) }
                        }
                    }
                }
                "Box Score" -> loaded(detail, retry) { _ ->
                    val dd = boxes
                    if (dd == null || dd.box.all { it.second.isEmpty() }) item(key = "none") { EmptyState("bar_chart", "No Box Score Yet") }
                    dd?.box?.forEach { (team, tables) ->
                        if (tables.isNotEmpty()) item(key = "h:$team") { GroupHeader(team) }
                        tables.forEachIndexed { i, t ->
                            item(key = "t:$team:$i") { StatTableView(t, onPlayer = { pid, name -> vm.open(Page.PlayerPage(league, pid, name)) }) }
                        }
                    }
                }
                "Plays" -> loaded(detail, retry) { _ ->
                    val plays = boxes?.plays.orEmpty()
                    if (plays.isEmpty()) item(key = "none") { EmptyState("list", "No Plays Yet") }
                    items(plays.take(300), key = { p -> "p:${p.id}" }) { p -> PlayRow(p, g) }
                }
                "Team Stats" -> loaded(detail, retry) { _ ->
                    val stats = boxes?.teamStats.orEmpty()
                    if (stats.isEmpty()) item(key = "none") { EmptyState("bar_chart", "No Team Stats Yet") }
                    else item(key = "cols") { TeamStatsHeader(g) }
                    items(stats, key = { "ts:${it.first}" }) { (label, a, h) -> TeamStatRow(label, a, h) }
                }
                else -> summary(vm, g, boxes, extra)
            }
        } }
    }
}

/** The score at the top: each side's logo (tap: its page), name and score, the status between them; and Pin. */
@Composable
private fun Scoreboard(vm: SportsViewModel, g: Game) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val status = statusLine(g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx))
    val live = g.state == GameState.LIVE
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        if (g.league.kind == Kind.FIELD || g.sides.size != 2) {
            Txt(g.title ?: g.league.title, 18f, ui.cs.onSurface, ui.bold, maxLines = 2)
            Txt(status, 14f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.semibold)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOfNotNull(g.away, g.home).forEachIndexed { i, s ->
                    if (i == 1) Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(status, 13f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.bold, align = TextAlign.Center, maxLines = 2)
                    }
                    val team = if (g.league.hasTeams) Team(g.league, s.id, s.name, s.short, s.abbrev, s.logo, s.color) else null
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).then(if (team != null) Modifier.touchable { vm.open(Page.TeamPage(team)) } else Modifier).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Logo(s.logo, s.name, 56.dp, round = !g.league.hasTeams)
                        Txt(s.short, 14f, ui.cs.onSurface, ui.semibold, Modifier.padding(top = 6.dp), maxLines = 1)
                        s.record?.let { Txt(it, 11f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1) }
                        if (g.state != GameState.PRE) Txt(if (s.sets.isNotEmpty()) s.sets.joinToString(" ") else s.score ?: "", if (s.sets.isNotEmpty()) 22f else 40f,
                            if (g.state == GameState.FINAL && g.sides.any { it.winner } && !s.winner) ui.cs.onSurfaceVariant else ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    }
                }
            }
            if (live && g.situation != null) Txt(g.situation, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.fillMaxWidth().padding(top = 4.dp), align = TextAlign.Center, maxLines = 2)
        }
        // pin it to the notifications: its live score until it ends
        if (g.state != GameState.FINAL) {
            val ask = rememberAlertAsk(vm)
            FilledTonalButton(onClick = { ask { ok -> if (ok) vm.pin(g) } }, Modifier.padding(top = 8.dp).height(40.dp).align(Alignment.CenterHorizontally)) {
                Sym("push_pin", 18f, ui.cs.onSecondaryContainer, Modifier.padding(end = 6.dp))
                Txt("Pin to Notifications", 14f, ui.cs.onSecondaryContainer, ui.bold)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.summary(vm: SportsViewModel, g: Game, d: GameDetail?, extra: Load<Extra?>) {
    (extra as? Load.Done)?.value?.let { x ->
        item(key = "x:h") { Heading(x.title) }
        items(x.lines, key = { "x:${it.first}:${it.second}" }) { (k, v) -> InfoRow(k, v) }
        item(key = "x:src") { Txt("From ${x.source}", 11f, LocalUi.current.cs.onSurfaceVariant, LocalUi.current.regular, Modifier.listInset().padding(start = 4.dp, top = 4.dp)) }
    }
    if (g.league.kind == Kind.MATCHES && g.sides.isNotEmpty()) {
        item(key = "m:h") { Heading("Players") }
        items(g.sides, key = { "m:${it.id}" }) { s -> InfoRow(s.name, listOfNotNull(s.record, s.sets.joinToString(" ").takeIf { it.isNotEmpty() }).joinToString(" · ").ifEmpty { if (s.winner) "Won" else "" }) }
    }
    if (d == null) {
        val lines = listOfNotNull(g.venue?.let { "Venue" to it }, g.tv?.let { "On" to it }, g.title?.let { "Event" to it })
        // its own keys: the list mustn't hold on to these rows' place when the full page arrives and pushes them down
        if (lines.isNotEmpty()) { item(key = "fi:h") { Heading("Info") }; items(lines, key = { "fi:${it.first}" }) { (k, v) -> InfoRow(k, v) } }
        return
    }
    if (d.leaders.isNotEmpty()) {
        item(key = "l:h") { Heading("Leaders") }
        items(d.leaders, key = { "l:${it.teamAbbrev}:${it.category}" }) { l ->
            val ui = LocalUi.current
            Row(Modifier.fillMaxWidth().listRow().touchable(enabled = l.playerId != null) { l.playerId?.let { vm.open(Page.PlayerPage(g.league, it, l.name)) } }
                .padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(l.name, 15f, ui.cs.onSurface, ui.bold, maxLines = 1)
                    Row { Txt(l.teamAbbrev, 12f, ui.cs.primary, ui.semibold, Modifier.padding(end = 6.dp)); Txt(l.category, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1) }
                }
                Txt(l.value, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 8.dp).widthIn(max = 180.dp), align = TextAlign.End, maxLines = 2)
            }
        }
    }
    if (vm.settings.showOdds && d.odds != null) {
        val o = d.odds
        item(key = "o:h") { Heading("Odds") }
        listOfNotNull(
            o.line?.let { "Line" to it }, o.overUnder?.let { "Over/Under" to it },
            o.awayMoneyline?.let { "${g.away?.abbrev} Moneyline" to it }, o.homeMoneyline?.let { "${g.home?.abbrev} Moneyline" to it },
        ).forEach { (k, v) -> item(key = "o:$k") { InfoRow(k, v) } }
        if (o.provider.isNotEmpty()) item(key = "o:src") { Txt("From ${o.provider}", 11f, LocalUi.current.cs.onSurfaceVariant, LocalUi.current.regular, Modifier.listInset().padding(start = 4.dp, top = 4.dp)) }
    }
    if (d.winChance.size > 1) {
        item(key = "w:h") { Heading("Win Chance") }
        item(key = "w:c") { WinChanceChart(d.winChance, g.away?.short ?: "Away", g.home?.short ?: "Home") }
    }
    if (d.info.isNotEmpty()) {
        item(key = "i:h") { Heading("Info") }
        items(d.info, key = { "i:$it" }) { line ->
            val ui = LocalUi.current
            Txt(line, 14f, ui.cs.onSurface, ui.semibold, Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp))
        }
    }
}

/** A play: when, what happened, and the score after it (scoring plays in the accent). */
@Composable
private fun PlayRow(p: Play, g: Game) {
    val ui = LocalUi.current
    val team = g.sides.firstOrNull { it.id == p.teamId }
    Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp)) {
        Column(Modifier.width(64.dp)) {
            Txt(p.time, 12f, if (p.scoring) ui.cs.primary else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 2)
            team?.let { Logo(it.logo, it.name, 18.dp, Modifier.padding(top = 4.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Txt(p.text, 14f, ui.cs.onSurface, if (p.scoring) ui.bold else ui.regular, lineHeight = 19f)
            if (p.scoring && p.score != null) Txt(p.score.replace("-", " – "), 12f, ui.cs.primary, ui.bold, Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun TeamStatsHeader(g: Game) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listInset().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(72.dp), verticalAlignment = Alignment.CenterVertically) { Logo(g.away?.logo, g.away?.name ?: "", 20.dp); Txt(g.away?.abbrev ?: "", 13f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 6.dp)) }
        Spacer(Modifier.weight(1f))
        Row(Modifier.width(72.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { Txt(g.home?.abbrev ?: "", 13f, ui.cs.onSurface, ui.bold, Modifier.padding(end = 6.dp)); Logo(g.home?.logo, g.home?.name ?: "", 20.dp) }
    }
}

@Composable
private fun TeamStatRow(label: String, away: String, home: String) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(away, 14f, ui.cs.onSurface, ui.bold, Modifier.width(72.dp), maxLines = 1)
        Txt(label, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), align = TextAlign.Center, maxLines = 2)
        Txt(home, 14f, ui.cs.onSurface, ui.bold, Modifier.width(72.dp), align = TextAlign.End, maxLines = 1)
    }
}
