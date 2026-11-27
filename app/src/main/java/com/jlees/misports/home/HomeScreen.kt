// The home page: the games you follow, and nothing else, as one timeline. It opens at today; scroll up through what's
// past, down through what's to come, more months arriving as you near either end (three years back, one ahead). The day
// in view heads the page ("Yesterday", "Sat, Nov 28", "2 games"), with Today to come back; games on now are a size up.
// A chip per league you follow anything in (when there's more than one). The Pill at the bottom searches, follows, and
// opens the calendar and the rest.
package com.jlees.misports.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.jlees.misports.Chip
import com.jlees.misports.Page
import com.jlees.misports.Sheet
import com.jlees.misports.SportsViewModel
import com.jlees.misports.pages.Unreachable
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.homeBackground
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** How far the timeline goes: back three years, ahead one (schedules aren't out further). */
private const val MONTHS_BACK = 36L
private const val MONTHS_AHEAD = 12L

/** A row of the home timeline. */
private sealed interface Row {
    val day: LocalDate
    data class Day(override val day: LocalDate, val count: Int) : Row
    /** A league's heading inside a day, over its games (as SofaScore heads each tournament). */
    data class LeagueRow(override val day: LocalDate, val league: League) : Row
    data class GameRow(override val day: LocalDate, val game: Game) : Row
    data class NothingToday(override val day: LocalDate) : Row
}

@Composable
fun HomeScreen(vm: SportsViewModel, statusDp: Float, navDp: Float, imeDp: () -> Float, dragSheet: (Sheet, Float) -> Unit, releaseSheet: (Boolean) -> Unit) {
    val follows = vm.follows.all
    LaunchedEffect(follows, vm.homeFrom, vm.homeTo) { vm.loadHome() }
    val zone = remember { ZoneId.systemDefault() }
    // every game you follow in the loaded months, by day, today always there; worked out once per change in what it reads
    val rows by remember {
        derivedStateOf {
            val f = vm.follows.all
            byDay(vm.timeline(), zone, vm.today).flatMap { (day, games) ->
                listOf<Row>(Row.Day(day, games.size)) + if (games.isEmpty()) listOf(Row.NothingToday(day))
                else games.groupBy { it.league }.toSortedMap(compareBy { it.ordinal }).flatMap { (l, gs) ->
                    listOf<Row>(Row.LeagueRow(day, l)) + homeOrder(gs, f).map { Row.GameRow(day, it) }
                }
            }
        }
    }
    val list = rememberLazyListState()
    val todayIndex = rows.indexOfFirst { it is Row.Day && it.day == vm.today }.coerceAtLeast(0)
    // opens at today, once the months around it are in (and again on a change of chip, or Today)
    val rangeIn = generateSequence(vm.homeFrom) { it.plusMonths(1) }.takeWhile { it <= vm.homeTo }.all { vm.scores.months[it] != null }
    var anchored by remember(vm.chip, follows) { mutableStateOf(false) }
    LaunchedEffect(anchored, rangeIn, vm.loadingMonths.isEmpty()) {
        if (!anchored && rangeIn && vm.loadingMonths.isEmpty()) { list.scrollToItem(todayIndex); anchored = true }
    }
    LaunchedEffect(vm.todayJumps) { if (vm.todayJumps > 0) list.animateScrollToItem(todayIndex) }
    // rows arriving above: the row at the top of the screen stays where it is. (The list does this itself, except when
    // it's at the very top, where it would show the new rows, see the top again, and load another month, and another.)
    var keep by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(rows) {
        val (key, offset) = keep ?: return@LaunchedEffect
        val i = rows.indexOfFirst { rowKey(it) == key }
        if (i >= 0 && i != list.firstVisibleItemIndex) list.scrollToItem(i, offset)
        if (vm.loadingMonths.isEmpty()) keep = null
    }
    // near either end: another month that way (an empty month carries on to the next, within the limits)
    LaunchedEffect(list, anchored) {
        if (!anchored) return@LaunchedEffect
        snapshotFlow { Triple(list.firstVisibleItemIndex, list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0, vm.loadingMonths.size + list.layoutInfo.totalItemsCount) }
            .collect { (first, last, _) ->
                if (vm.loadingMonths.isNotEmpty()) return@collect
                val now = YearMonth.from(vm.today)
                if (first < 3 && vm.homeFrom > now.minusMonths(MONTHS_BACK)) {
                    rows.getOrNull(first)?.let { keep = rowKey(it) to list.firstVisibleItemScrollOffset }
                    vm.extendPast()
                } else if (last > list.layoutInfo.totalItemsCount - 4 && vm.homeTo < now.plusMonths(MONTHS_AHEAD)) vm.extendFuture()
            }
    }
    val visibleDay by remember { derivedStateOf { rows.getOrNull(list.firstVisibleItemIndex)?.day ?: vm.today } }

    Box(Modifier.fillMaxSize().background(homeBackground())) {
        Column(Modifier.fillMaxSize().padding(top = statusDp.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxSize()) {
                Header(vm, if (vm.query.isBlank()) visibleDay else vm.today, rows)
                Chips(vm)
                Box(Modifier.fillMaxSize()) {
                    if (vm.query.isNotBlank()) SearchList(vm, navDp)
                    else Timeline(vm, rows, list, navDp)
                    // a month on its way at either end: a thin bar at the top
                    if (vm.loadingMonths.isNotEmpty() && rows.size > 2) androidx.compose.material3.LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(2.dp).align(Alignment.TopCenter),
                    )
                }
            }
        }
        HomePill(vm, navDp, imeDp, dragSheet, releaseSheet)
    }
}

private fun rowKey(r: Row): String = when (r) {
    is Row.Day -> "d:${r.day}"; is Row.LeagueRow -> "l:${r.day}:${r.league}"; is Row.GameRow -> "g:${r.game.league}:${r.game.id}"; is Row.NothingToday -> "none:${r.day}"
}

@Composable
private fun Header(vm: SportsViewModel, day: LocalDate, rows: List<Row>) {
    val ui = LocalUi.current
    // "Updated 5 min ago" moves on by itself; read here only, so the ticking redraws just this header
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val games = rows.filterIsInstance<Row.GameRow>().filter { it.day == day }.map { it.game }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(timelineDay(day, vm.today), 30f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
            val ago = if (vm.follows.all.isEmpty || day != vm.today) null else vm.fetchedAt()?.let { updatedAgo(it, now) }
            Txt(listOfNotNull(countLine(games), ago).joinToString(" · "), 13f, ui.cs.onSurfaceVariant, ui.regular, lineHeight = 18f, maxLines = 1)
        }
        // scrolled away from today: one tap back to it
        if (day != vm.today) Box(
            Modifier.height(40.dp).clip(CircleShape).background(ui.cs.secondaryContainer).touchable { vm.goToday() }.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) { Txt("Today", 14f, ui.cs.onSecondaryContainer, ui.semibold) }
    }
}

/** All, then each league you follow anything in; only when there's more than one to choose between. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Chips(vm: SportsViewModel) {
    val leagues = vm.follows.all.leagueSet()
    if (leagues.size < 2) return
    val chips = listOf<Chip>(Chip.All) + leagues.map { Chip.One(it) }
    val state = rememberLazyListState()
    LaunchedEffect(vm.chip) { chips.indexOf(vm.chip).takeIf { it >= 0 }?.let { state.animateScrollToItem(maxOf(0, it - 1)) } }
    LazyRow(Modifier.fillMaxWidth(), state, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(chips, key = { it.saved ?: "all" }) { c ->
            ChipButton(when (c) { Chip.All -> "All"; is Chip.One -> c.league.short }, vm.chip == c) { vm.showChip(c) }
        }
    }
}

@Composable
fun ChipButton(label: String, on: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val bg by androidx.compose.animation.animateColorAsState(if (on) ui.cs.primaryContainer else ui.cs.surfaceContainerHigh, label = "chip")
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.pressScale(press).height(40.dp).clip(CircleShape).background(bg).touchable(source = press, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 14f, if (on) ui.cs.onPrimaryContainer else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
}

/**
 * The timeline: every day with a game you follow, oldest at the top. Scroll up for what's past, down for what's to come;
 * games on now are drawn a size up. With nothing followed, a way to start; offline with nothing saved, Try Again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(vm: SportsViewModel, rows: List<Row>, list: androidx.compose.foundation.lazy.LazyListState, navDp: Float) {
    val ui = LocalUi.current
    val follows = vm.follows.all
    val content: @Composable () -> Unit = {
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 8.dp, bottom = (navDp + 120).dp),
            verticalArrangement = Arrangement.spacedBy(listGap().dp),
        ) {
            when {
                follows.isEmpty -> item(key = "start") {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyState("star", "Nothing Followed Yet")
                        FilledTonalButton(onClick = { vm.open(Page.Leagues, fromPlus = true) }, Modifier.padding(top = 16.dp).height(48.dp)) {
                            Txt("Follow Teams, Players or Leagues", 15f, ui.cs.onSecondaryContainer, ui.bold)
                        }
                    }
                }
                vm.offline && rows.size <= 2 -> item(key = "offline") { Unreachable { vm.pullRefresh() } }
                rows.size <= 2 && vm.loadingMonths.isNotEmpty() -> item(key = "skeleton") { SkeletonRows() }
                else -> items(rows, key = ::rowKey) { r ->
                    when (r) {
                        is Row.Day -> Row(Modifier.listInset().padding(start = 4.dp, top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(timelineDay(r.day, vm.today), 15f, if (r.day == vm.today) ui.cs.primary else ui.cs.onSurface, ui.extrabold, maxLines = 1)
                            if (r.count > 0) Txt(if (r.count == 1) "1 game" else "${r.count} games", 12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(start = 8.dp))
                        }
                        is Row.LeagueRow -> Row(Modifier.listInset().padding(start = 4.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(rowTileColor()), contentAlignment = Alignment.Center) { Sym(r.league.icon, 14f, ui.cs.onSurfaceVariant) }
                            Txt(r.league.title, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 8.dp), maxLines = 1)
                        }
                        is Row.NothingToday -> Txt("No games today", 14f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, top = 4.dp, bottom = 8.dp))
                        is Row.GameRow -> GameCard(r.game, vm.settings.showOdds, follows, Modifier.animateItem(), featured = r.game.state == GameState.LIVE) {
                            vm.open(Page.GamePage(r.game.league, r.game.id, r.game))
                        }
                    }
                }
            }
        }
    }
    if (vm.settings.pullToRefresh && !follows.isEmpty) PullToRefreshBox(vm.refreshing, onRefresh = { vm.pullRefresh() }, Modifier.fillMaxSize()) { content() }
    else Box(Modifier.fillMaxSize()) { content() }
}

/** Searching (the Pill held): teams and players ESPN finds, then the games you follow that match, nearest to now first. */
@Composable
private fun SearchList(vm: SportsViewModel, navDp: Float) {
    val follows = vm.follows.all
    val now = System.currentTimeMillis()
    val games = vm.timeline().sortedBy { kotlin.math.abs(it.start - now) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 8.dp, bottom = (navDp + 120).dp),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
    ) {
        if (vm.found.isNotEmpty()) item(key = "found-h") { GroupHeader("Teams & Players") }
        items(vm.found, key = { "found:${it.key}" }) { f -> com.jlees.misports.pages.FoundRow(vm, f) }
        if (games.isNotEmpty()) item(key = "games-h") { GroupHeader("Games") }
        items(games, key = { "g:${it.league}:${it.id}" }) { g -> GameCard(g, vm.settings.showOdds, follows, featured = g.state == GameState.LIVE) { vm.open(Page.GamePage(g.league, g.id, g)) } }
        if (games.isEmpty() && vm.found.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
    }
}

@Composable
fun GroupHeader(title: String) {
    val ui = LocalUi.current
    Txt(title, 14f, ui.cs.onSurfaceVariant, ui.bold, Modifier.listInset().padding(top = 12.dp, bottom = 4.dp, start = 4.dp), maxLines = 1)
}
