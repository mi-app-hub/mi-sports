// A tournament's page: its bracket (each draw's rounds side by side, every matchup with its seeds and result, a tap
// opening its game), who's taking part (seeded, each opening their team's or player's page), and its games. Golf and
// racing are a field: their leaderboard. Its data is Catalog's (catalog/Tournaments.kt builds the draws).
package com.jlees.misports.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.catalog.Catalog
import com.jlees.misports.catalog.Draw
import com.jlees.misports.catalog.Matchup
import com.jlees.misports.catalog.TournamentRef
import com.jlees.misports.home.GameCard
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TournamentPage(vm: SportsViewModel, ref: TournamentRef) {
    val ui = LocalUi.current
    val field = ref.league.kind == Kind.FIELD
    val tabs = if (field) listOf("Leaderboard", "Games") else listOf("Bracket", if (ref.league.hasTeams) "Teams" else "Players", "Games")
    var tab by rememberSaveable(ref.key) { mutableStateOf(tabs.first()) }
    // fetched again each minute while any of its games is on (then only today's scoreboard: Catalog.tournament), else once
    val live = remember { mutableStateOf(false) }
    val loader = rememberLoad("${ref.key}:tournament", every = { if (live.value) 60 else null }) { Catalog.tournament(ref) }
    val (t, retry) = loader
    val tour = (t as? Load.Done)?.value
    SideEffect { live.value = tour?.games?.any { it.state == GameState.LIVE } == true }
    // each bracket's sideways scroll, shared by its pinned round names and its matchups
    val scrolls = remember(ref.key) { mutableMapOf<Int, ScrollState>() }
    Column(Modifier.fillMaxSize()) {
        PageHeader(
            leading = { Box(Modifier.size(72.dp).clip(CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) { Sym("emoji_events", 40f, ui.cs.onSecondaryContainer) } },
            trailing = {},
        ) {
            Txt(ref.name, 22f, ui.cs.onSurface, ui.extrabold, maxLines = 3, lineHeight = 26f)
            Txt(listOfNotNull(ref.league.title, dates(ref, tour?.games)).joinToString(" · "), 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 2, lineHeight = 18f)
        }
        Tabs(tabs, tab) { tab = it }
        TabContent(tab) { tabName ->
            PageList {
                loaded(t, retry) { tr ->
                    if (tr.games.isEmpty()) { item(key = "none") { EmptyState("emoji_events", "Nothing Yet") }; return@loaded }
                    when (tabName) {
                        "Bracket" -> tr.draws.forEachIndexed { i, d ->
                            if (d.list) {
                                item(key = "d:$i") { Heading(d.name.ifEmpty { "Games" }) }
                                items(d.rounds.flatMap { it.matchups.map { m -> m.latest } }, key = { "dg:$i:${it.key}" }) { g ->
                                    GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) }
                                }
                            } else {
                                // the draw's name and its rounds' stay at the top while its bracket scrolls under them,
                                // moving sideways with it
                                val scroll = scrolls.getOrPut(i) { ScrollState(0) }
                                stickyHeader(key = "bh:$i") { RoundNames(d, scroll) }
                                item(key = "b:$i") { Bracket(vm, d, scroll) }
                            }
                        }
                        "Teams", "Players", "Leaderboard" -> items(tr.participants, key = { "p:${it.id}" }) { s ->
                            val g = tr.games.firstOrNull { gm -> gm.sides.any { it.id == s.id } }
                            ParticipantRow(s, field) { if (g != null && canOpen(g, s)) vm.openSide(g, s) }
                        }
                        else -> items(tr.games.sortedByDescending { it.start }, key = { "g:${it.key}" }) { g ->
                            GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) }
                        }
                    }
                }
            }
        }
    }
}

/** "Jun 22 – Jul 12": its dates as given, else its games' first and last. */
private fun dates(ref: TournamentRef, games: List<Game>?): String? {
    val start = ref.start.takeIf { it > 0 } ?: games?.minOfOrNull { it.start } ?: return null
    val end = ref.end.takeIf { it > 0 } ?: games?.maxOfOrNull { it.start } ?: start
    val f = DateTimeFormatter.ofPattern("MMM d")
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return if (day(start) == day(end)) day(start).format(f) else "${day(start).format(f)} – ${day(end).format(f)}"
}

/**
 * A draw as a bracket: its rounds as columns, side by side (scrolling sideways), each matchup centred against the two
 * it follows from (a round's slot is twice the one before's), as brackets are drawn, with a line from each matchup to
 * the one its winner plays in next ([Draw.feeds]): out from its right edge, along the gap, into the next one's left.
 */
@Composable
private fun Bracket(vm: SportsViewModel, d: Draw, scroll: ScrollState) {
    val ui = LocalUi.current
    val slot = 64.dp
    val colW = COL_W; val gap = COL_GAP; val padX = BRACKET_PAD; val padY = 4.dp
    val first = d.rounds.maxOf { it.matchups.size }.coerceAtLeast(1)
    val feeds = remember(d) { d.feeds }
    val line = ui.cs.outline.copy(alpha = 0.6f)
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll)
        .drawBehind {
            val stroke = 1.5.dp.toPx()
            fun each(r: Int) = slot.toPx() * first / d.rounds[r].matchups.size.coerceAtLeast(1)
            fun y(r: Int, i: Int) = padY.toPx() + each(r) * (i + 0.5f)
            feeds.forEachIndexed { r, targets ->
                val right = padX.toPx() + r * (colW + gap).toPx() + colW.toPx()
                val left = right + gap.toPx()
                val mid = right + gap.toPx() / 2
                targets.forEachIndexed { i, j ->
                    if (j == null) return@forEachIndexed
                    val from = y(r, i); val to = y(r + 1, j)
                    drawLine(line, androidx.compose.ui.geometry.Offset(right, from), androidx.compose.ui.geometry.Offset(mid, from), stroke)
                    drawLine(line, androidx.compose.ui.geometry.Offset(mid, from), androidx.compose.ui.geometry.Offset(mid, to), stroke)
                    drawLine(line, androidx.compose.ui.geometry.Offset(mid, to), androidx.compose.ui.geometry.Offset(left, to), stroke)
                }
            }
        }
        .padding(horizontal = padX, vertical = padY), horizontalArrangement = Arrangement.spacedBy(gap)) {
        d.rounds.forEach { r ->
            Column(Modifier.width(colW)) {
                // each round as tall as the first, its matchups spread evenly through it: the bracket's lines up
                val each = slot * first / r.matchups.size.coerceAtLeast(1)
                r.matchups.forEach { m -> Box(Modifier.height(each), contentAlignment = Alignment.Center) { MatchupCard(m) { vm.open(Page.GamePage(m.latest.league, m.latest.id, m.latest)) } } }
            }
        }
    }
}

private val COL_W = 196.dp
private val COL_GAP = 20.dp
private val BRACKET_PAD = 20.dp

/** A bracket's pinned top: its draw's name, and its rounds' over their columns (scrolled sideways with them by [scroll]). */
@Composable
private fun RoundNames(d: Draw, scroll: ScrollState) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().background(ui.cs.surfaceContainerLow)) {
        Heading(d.name.ifEmpty { "Games" })
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = BRACKET_PAD, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(COL_GAP)) {
            d.rounds.forEach { r -> Txt(r.name.ifEmpty { "Round" }, 12f, ui.cs.onSurfaceVariant, ui.bold, Modifier.width(COL_W).padding(start = 4.dp), maxLines = 1) }
        }
    }
}

/** One matchup: each side's seed, logo and name, then its series wins (or its score), the winner in bold. */
@Composable
private fun MatchupCard(m: Matchup, onClick: () -> Unit) {
    val ui = LocalUi.current
    val g = m.latest
    val wins = m.wins
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ui.cs.surfaceContainerHigh).touchable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        m.sides.forEach { s ->
            val won = if (m.series) (wins[s.id] ?: 0) > (wins.filterKeys { it != s.id }.values.maxOrNull() ?: 0) && m.games.all { it.state == GameState.FINAL } else s.winner
            Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt((s.seed ?: s.rank)?.toString() ?: "", 10f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(18.dp), maxLines = 1)
                Logo(s.logo, s.name, 16.dp, round = g.league.kind != Kind.TEAMS)
                Txt(s.short, 13f, if (won) ui.cs.onSurface else ui.cs.onSurfaceVariant, if (won) ui.bold else ui.semibold, Modifier.padding(start = 6.dp).weight(1f), maxLines = 1)
                val score = if (m.series) (wins[s.id] ?: 0).toString() else if (s.sets.isNotEmpty()) s.sets.joinToString(" ") else s.score ?: ""
                Txt(score, 12f, if (won) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.bold, maxLines = 1)
            }
        }
    }
}

/** Someone taking part: their seed (a field: their place), logo or photo, name, and in a field their score. */
@Composable
private fun ParticipantRow(s: Side, field: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().touchable(onClick = onClick).padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt((if (field) s.place else (s.seed ?: s.rank)?.toString()) ?: "", 13f, ui.cs.primary, ui.bold, Modifier.width(34.dp), maxLines = 1)
        Logo(s.logo, s.name, 32.dp, round = !field && s.logo?.contains("/headshots/") == true)
        Txt(s.name, 15f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 12.dp).weight(1f), maxLines = 1)
        if (field) s.score?.let { Txt(it, 14f, ui.cs.onSurface, ui.bold) }
    }
}

/** Search on a tournament's page: its games and who's in it, matching [q]. */
@Composable
fun TournamentSearch(vm: SportsViewModel, ref: TournamentRef, q: String) {
    val (t, retry) = rememberLoad("${ref.key}:tournament") { Catalog.tournament(ref) }
    PageList {
        loaded(t, retry) { tr ->
            val people = tr.participants.filter { it.name.contains(q, true) }
            val games = tr.games.filter { g -> g.sides.any { it.name.contains(q, true) } || g.round?.contains(q, true) == true }.sortedByDescending { it.start }
            if (people.isEmpty() && games.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
            if (people.isNotEmpty()) item(key = "h:p") { Heading(if (ref.league.hasTeams) "Teams" else "Players") }
            items(people, key = { "p:${it.id}" }) { s ->
                val g = tr.games.firstOrNull { gm -> gm.sides.any { it.id == s.id } }
                ParticipantRow(s, ref.league.kind == Kind.FIELD) { if (g != null && canOpen(g, s)) vm.openSide(g, s) }
            }
            if (games.isNotEmpty()) item(key = "h:g") { Heading("Games") }
            items(games, key = { "g:${it.key}" }) { g -> GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(g.league, g.id, g)) } }
        }
    }
}

/** The tournament [g] is part of, as an Info row that opens it (none when it's in no tournament). */
@Composable
fun TournamentRow(vm: SportsViewModel, g: Game) {
    val ref by produceState<TournamentRef?>(null, g.key) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Catalog.tournamentOf(g) }.getOrNull() }
    }
    ref?.let { r -> InfoRow("Tournament", r.name) { vm.open(Page.TournamentPage(r)) } }
}

/** A league's tournaments: its events, its postseason, its cup seasons, the latest first, each opening its page. */
@Composable
fun LeagueTournaments(vm: SportsViewModel, league: League) {
    val (list, retry) = rememberLoad("$league:tournaments") { Catalog.tournaments(league).sortedByDescending { it.sortKey } }
    PageList {
        loaded(list, retry) { ts ->
            if (ts.isEmpty()) item(key = "none") { EmptyState("emoji_events", "No Tournaments") }
            items(ts, key = { it.key }) { t ->
                Box(Modifier.listRow()) { com.jlees.misports.ui.settings.Item("emoji_events", t.name, dates(t, null), onClick = { vm.open(Page.TournamentPage(t)) }) }
            }
        }
    }
}
