// A game's page: the score big at the top (or a leaderboard's name and status), a Pin to put it in the notifications,
// then its summary (leaders, odds and win chance, the league's own live detail, where and when), box score, plays and
// team stats. It refreshes by itself while the game is on.
package com.jlees.misports.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
    val loader = rememberLoad("$league:$id:game", every = ::every) {
        if (league.kind == Kind.TEAMS) Espn.summary(league, id)
        else Espn.scoreboardNow(league).firstOrNull { it.id == id }?.let { GameDetail(it) }
    }
    val (detail, retry) = loader
    val d = (detail as? Load.Done)?.value
    // the summary's game, with the live situation the scoreboard's copy has (the summary's header leaves it out)
    val g = d?.game?.let { s -> if (known == null) s else s.copy(situation = s.situation ?: known.situation, possession = s.possession ?: known.possession, diamond = s.diamond ?: known.diamond) } ?: known
    SideEffect { current = g }
    // its title, for the top bar when no list has this game
    LaunchedEffect(g?.id, g?.sides?.size) { g?.let { gameTitle(it) }?.let { vm.gameTitles[league.name + ":" + id] = it } }
    // the league's own extras, refetched when the game changes state (it starts, it ends) and each minute while on
    val (extra, _) = rememberLoad("$league:$id:extra:${g?.state}", every = { if (current?.state == GameState.LIVE) 60 else null }) { current?.let { LeagueExtras.forGame(it) } }
    val boxes = d?.takeIf { league.kind == Kind.TEAMS }

    val tabs = when (league.kind) {
        // a game that's over leaves out what ESPN never gave it (rugby, lacrosse and volleyball have no plays or team
        // stats): an empty tab would stay empty. Before and during a game every tab stays, as each may still fill
        Kind.TEAMS -> listOf("Summary", "Box Score", "Plays", "Team Stats").filter { t ->
            g?.state != GameState.FINAL || boxes == null || when (t) {
                "Box Score" -> boxes.box.any { it.second.isNotEmpty() }
                "Plays" -> boxes.plays.isNotEmpty()
                "Team Stats" -> boxes.teamStats.isNotEmpty()
                else -> true
            }
        }
        Kind.FIELD -> listOf("Leaderboard", "Summary")
        Kind.MATCHES -> listOf("Summary")
    }
    var picked by rememberSaveable(id) { mutableStateOf(tabs.first()) }
    // the one picked, unless it's been left out since
    val tab = picked.takeIf { it in tabs } ?: tabs.first()
    // the box score shows one side at a time (away first), picked above it
    var boxSide by rememberSaveable(id) { mutableIntStateOf(0) }
    // scrolling the stats up folds the big score into a slim bar under the finger, and back at the top it opens again
    val collapse = androidx.compose.runtime.saveable.rememberSaveable(saver = Collapse.Saver) { Collapse() }
    val scope = rememberCoroutineScope()
    val folding = remember(collapse) { collapse.connection() }
    // each tab's list (kept, so a drag on the score can scroll the one showing)
    val lists = androidx.compose.runtime.saveable.rememberSaveable(saver = TabListsSaver) { HashMap<String, androidx.compose.foundation.lazy.LazyListState>() }
    val currentTab by rememberUpdatedState(tab)
    // a drag on the score or tabs, after the fold has had its share: the showing list scrolls by it (forward when the
    // finger goes up); whatever the list can't take goes on up (opening the score, then pull to refresh)
    val dragTop = androidx.compose.foundation.gestures.rememberScrollableState { delta -> -(lists[currentTab]?.dispatchRawDelta(-delta) ?: 0f) }
    // pulling down at the top refreshes it: outside the fold, so a pull first opens the big score, then refreshes
    PullToRefreshIf(vm.settings.pullToRefresh, loader.refreshing, loader.refresh) {
        Column(Modifier.fillMaxSize().nestedScroll(folding)) {
            if (g == null) {
                when (detail) {
                    Load.Missing -> EmptyState("scoreboard", "Nothing to Show") // ESPN has no page for it, and no list gave us the game
                    Load.Failed, is Load.Done -> Unreachable(retry)
                    Load.Loading -> com.jlees.misports.home.SkeletonRows(4)
                }
                return@Column
            }
            val open = { scope.launch { collapse.settle(0f) }; Unit }
            // the score and the tabs scroll the page too: a drag there goes through the same nested scroll as the list's
            // (the fold first, then pull to refresh at the top), and what's left scrolls the tab's list
            Column(Modifier.scrollable(dragTop, androidx.compose.foundation.gestures.Orientation.Vertical)) {
                // a two-sided game's score morphs into the bar piece by piece; a field or match fades between the two
                if (g.league.kind != Kind.FIELD && g.away != null && g.home != null && g.sides.size == 2) MorphingScoreboard(vm, g, collapse, open)
                else CollapsingHeader(collapse, full = { Scoreboard(vm, g) }, compact = { tappable -> CompactScoreboard(g, tappable, open) })
                if (tabs.size > 1) Tabs(tabs, tab) { picked = it }
            }
            // each tab its own list (each starts at its top), crossfading as the tab changes
            TabContent(tab) { t -> PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) {
                when (t) {
                    "Leaderboard" -> {
                        if (g.sides.isEmpty()) item(key = "none") { EmptyState(league.icon, "No Leaderboard Yet") }
                        items(g.sides, key = { "s:${it.id}" }) { s ->
                            // each golfer or driver opens their page
                            Row(Modifier.fillMaxWidth().listRow().touchable { vm.openSide(g, s) }.padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        else {
                            // each side its own box score: the two sides as a choice, then the picked one's tables
                            val sides = listOfNotNull(g.away, g.home)
                            val picked = sides.getOrNull(boxSide) ?: sides.firstOrNull()
                            item(key = "sides") { SidePicker(sides, picked) { boxSide = sides.indexOf(it) } }
                            val tables = dd.box.firstOrNull { (team, _) -> picked != null && (team == picked.abbrev || team == picked.name) }?.second
                                ?: dd.box.getOrNull(boxSide)?.second.orEmpty()
                            if (tables.isEmpty()) item(key = "none-side") { EmptyState("bar_chart", "No Box Score Yet", top = 24.dp) }
                            tables.forEachIndexed { i, t ->
                                item(key = "t:${picked?.id}:$i") { StatTableView(t, onPlayer = { pid, name -> vm.open(Page.PlayerPage(league, pid, name)) }, nameLines = 2) }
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
                        itemsIndexed(stats, key = { i, _ -> "ts:$i" }) { _, (label, a, h) -> TeamStatRow(g, label, a, h) }
                    }
                    else -> summary(vm, g, boxes, extra)
                }
            } }
        }
    }
}

/** Pull to refresh around [content] when [on] (Gestures › Pull to Refresh), else just the content. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PullToRefreshIf(on: Boolean, refreshing: Boolean, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    if (on) androidx.compose.material3.pulltorefresh.PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) { content() }
    else content()
}

private fun androidx.compose.foundation.lazy.LazyListScope.summary(vm: SportsViewModel, g: Game, d: GameDetail?, extra: Load<Extra?>) {
    // first, the game drawn. On now: where things stand on the field (football, baseball)
    if (g.state == GameState.LIVE) {
        val spot = d?.spot
        val marks = spot?.let { fieldMarks(it, g.away?.id, g.home?.id) }
        if (spot != null && marks != null) { item(key = "live:h") { Heading("On the Field") }; item(key = "live:field") { LiveField(g, spot, marks) } }
        g.diamond?.let { dm -> item(key = "live:h") { Heading("On the Field") }; item(key = "live:diamond") { LiveDiamond(dm) } }
    }
    // every shot so far, where it was taken (hockey, basketball, soccer), during the game and after it
    d?.rink?.takeIf { it.isNotEmpty() }?.let { r -> item(key = "rink:h") { Heading("Shot Map") }; item(key = "rink") { LiveRink(g, r) } }
    d?.court?.takeIf { it.isNotEmpty() }?.let { c -> item(key = "court:h") { Heading("Shot Chart") }; item(key = "court") { LiveCourt(g, c) } }
    d?.pitch?.takeIf { it.isNotEmpty() }?.let { p -> item(key = "pitch:h") { Heading("Shot Map") }; item(key = "pitch") { LivePitch(g, p) } }
    // the scoring by period, for every sport that has periods to show
    lineScore(g)?.let { ls -> item(key = "ls:h") { Heading("Scoring") }; item(key = "ls") { LineScoreView(ls, g) { s -> vm.openSide(g, s) } } }
    // on now: the latest plays
    if (g.state == GameState.LIVE) {
        val latest = d?.plays.orEmpty().take(5)
        if (latest.isNotEmpty()) {
            item(key = "lp:h") { Heading("Latest Plays") }
            items(latest, key = { "lp:${it.id}" }) { p -> PlayRow(p, g) }
        }
    }
    (extra as? Load.Done)?.value?.let { extra(it) }
    if (g.league.kind == Kind.MATCHES && g.sides.isNotEmpty()) {
        item(key = "m:h") { Heading("Players") }
        // the sets only where there's no Scoring table above to show them
        val table = lineScore(g) != null
        items(g.sides, key = { "m:${it.id}" }) { s ->
            InfoRow(s.name, listOfNotNull(s.record, s.sets.joinToString(" ").takeIf { it.isNotEmpty() && !table }).joinToString(" · ").ifEmpty { if (s.winner) "Won" else "" },
                onClick = if (canOpen(g, s)) ({ vm.openSide(g, s) }) else null)
        }
    }
    if (d == null) {
        val lines = listOfNotNull(g.venue?.let { "Venue" to it }, g.tv?.let { "On" to it }, g.title?.let { "Event" to it })
        // its own keys: the list mustn't hold on to these rows' place when the full page arrives and pushes them down
        item(key = "fi:h") { Heading("Info") }
        item(key = "fi:league") { InfoRow("League", g.league.title) { vm.open(Page.LeaguePage(g.league)) } }
        items(lines, key = { "fi:${it.first}" }) { (k, v) -> InfoRow(k, v) }
        return
    }
    if (d.leaders.isNotEmpty()) {
        item(key = "l:h") { Heading("Leaders") }
        // each side's leaders under its own name, away first (as the score reads)
        val bySide = d.leaders.groupBy { it.teamAbbrev }
        val order = listOfNotNull(g.away?.abbrev, g.home?.abbrev).filter { it in bySide } + bySide.keys.filter { it != g.away?.abbrev && it != g.home?.abbrev }
        order.forEach { abbrev ->
            val side = g.sides.firstOrNull { it.abbrev == abbrev }
            item(key = "l:s:$abbrev") { SideHeader(side, abbrev) }
            itemsIndexed(bySide[abbrev].orEmpty(), key = { i, _ -> "l:$abbrev:$i" }) { _, l -> LeaderRow(vm, g, l) }
        }
    }
    if (vm.settings.showOdds && d.odds != null) {
        val o = d.odds
        item(key = "o:h") { Heading("Odds") }
        listOfNotNull(
            o.line?.let { "Line" to it }, o.overUnder?.let { "Over/Under" to it },
            o.awayMoneyline?.let { "${g.away?.abbrev} Moneyline" to it }, o.homeMoneyline?.let { "${g.home?.abbrev} Moneyline" to it },
        ).forEach { (k, v) -> item(key = "o:$k") { InfoRow(k, v) } }
        if (o.provider.isNotEmpty()) item(key = "o:src") { SourceLine(o.provider) }
    }
    if (d.winChance.size > 1) {
        item(key = "w:h") { Heading("Win Chance") }
        item(key = "w:c") { WinChanceChart(d.winChance, g.away?.short ?: "Away", g.home?.short ?: "Home") }
    }
    // where it's played, and the league it's in (open: its page)
    item(key = "i:h") { Heading("Info") }
    item(key = "i:league") { InfoRow("League", g.league.title) { vm.open(Page.LeaguePage(g.league)) } }
    run {
        items(d.info, key = { "i:$it" }) { line ->
            val ui = LocalUi.current
            Txt(line, 14f, ui.cs.onSurface, ui.semibold, Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp))
        }
    }
}

/** A leader: who (full name, tap: their page), what for, and their numbers. */
@Composable
internal fun LeaderRow(vm: SportsViewModel, g: Game, l: Leader) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().touchable(enabled = l.playerId != null) { l.playerId?.let { vm.open(Page.PlayerPage(g.league, it, l.name)) } }
        .padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(l.name, 15f, ui.cs.onSurface, ui.bold, maxLines = 2)
            Txt(l.category, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
        }
        Txt(l.value, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 8.dp).widthIn(max = 180.dp), align = TextAlign.End, maxLines = 2)
    }
}

/** A side's heading over its part of the page: its logo and full name. */
@Composable
internal fun SideHeader(side: Side?, fallback: String) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listInset().padding(start = 4.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (side != null) Logo(side.logo, side.name, 24.dp)
        Txt(side?.name ?: fallback, 15f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 10.dp), maxLines = 2)
    }
}

/** The two sides as a choice (a box score shows one at a time): each its logo and name, the picked one filled. */
@Composable
private fun SidePicker(sides: List<Side>, picked: Side?, onPick: (Side) -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listInset().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sides.forEach { s ->
            val on = s == picked
            val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Row(
                Modifier.weight(1f).pressScale(press).heightIn(min = 48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (on) ui.cs.primaryContainer else ui.cs.surfaceContainerHigh).touchable(source = press) { onPick(s) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                Logo(s.logo, s.name, 22.dp)
                Txt(s.short, 14f, if (on) ui.cs.onPrimaryContainer else ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }
    }
}

/** A play: when, what happened, and the score after it (scoring plays in the accent). */
@Composable
internal fun PlayRow(p: Play, g: Game) {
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

/** Each side's colour on the stat bars: its team's (ScoresRules.barColors), else one of the theme's. */
@Composable
internal fun sideColors(g: Game): Pair<Color, Color> {
    val ui = LocalUi.current
    val (a, h) = remember(g.away, g.home, ui.isDark) { barColors(g.away, g.home, ui.isDark) }
    fun hex(s: String?) = s?.let { Color(0xFF000000 or it.toLong(16)) }
    return (hex(a) ?: ui.cs.primary) to (hex(h) ?: ui.cs.tertiary)
}

/** Over the team stats: each side's logo and name, with a dot in the colour its bars are drawn in. */
@Composable
private fun TeamStatsHeader(g: Game) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    Row(Modifier.fillMaxWidth().listInset().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Logo(g.away?.logo, g.away?.name ?: "", 28.dp)
            Box(Modifier.padding(start = 8.dp).size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(ac))
            Txt(g.away?.short ?: "", 14f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 6.dp), maxLines = 1)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Txt(g.home?.short ?: "", 14f, ui.cs.onSurface, ui.bold, Modifier.padding(end = 6.dp), maxLines = 1)
            Box(Modifier.padding(end = 8.dp).size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(hc))
            Logo(g.home?.logo, g.home?.name ?: "", 28.dp)
        }
    }
}

/**
 * A team stat as the score sites show it: each side's number at its end, what it is between them, and under them one
 * bar split between the two in their team colours, each side's part as big as its share (none when it isn't a number).
 */
@Composable
internal fun TeamStatRow(g: Game, label: String, away: String, home: String) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    val share = statShare(away, home)
    Column(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(away, 15f, ui.cs.onSurface, ui.bold, Modifier.width(80.dp), maxLines = 1)
            Txt(label, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), align = TextAlign.Center, maxLines = 2)
            Txt(home, 15f, ui.cs.onSurface, ui.bold, Modifier.width(80.dp), align = TextAlign.End, maxLines = 1)
        }
        if (share != null) Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // a weight can't be 0: a side with none gets a sliver
            Box(Modifier.weight(share.coerceIn(0.01f, 0.99f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(ac))
            Box(Modifier.weight((1f - share).coerceIn(0.01f, 0.99f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(hc))
        }
    }
}
