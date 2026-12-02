// The home page: the games you follow, and nothing else, as one timeline. It opens at today; scroll up through what's
// past, down through what's to come, more months arriving as you near either end (three years back, one ahead). The day
// in view heads the page ("Yesterday", "Saturday", "Dec 12"; each day in the list is headed in full, "Saturday, November 28"), with Today to come back; games on now are a size up.
// A chip per league you follow anything in (when there's more than one). The Pill at the bottom searches, follows, and
// opens the calendar and the rest; the header's arrow refreshes.
package com.jlees.misports.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch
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
                    // a month on its way at either end, or a search still being answered: a thin bar at the top
                    if ((vm.loadingMonths.isNotEmpty() && rows.size > 2) || (vm.query.isNotBlank() && vm.searching))
                        com.jlees.misports.pages.LoadingBar(Modifier.align(Alignment.TopCenter))
                }
            }
        }
        HomePill(vm, navDp, imeDp, dragSheet, releaseSheet)
    }
}

private fun rowKey(r: Row): String = when (r) {
    is Row.Day -> "d:${r.day}"; is Row.LeagueRow -> "l:${r.day}:${r.league}"; is Row.GameRow -> "g:${r.game.key}"; is Row.NothingToday -> "none:${r.day}"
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
            Txt(shortDay(day, vm.today), 30f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
            val ago = if (vm.follows.all.isEmpty || day != vm.today) null else vm.fetchedAt()?.let { updatedAgo(it, now) }
            Txt(listOfNotNull(countLine(games), ago).joinToString(" · "), 13f, ui.cs.onSurfaceVariant, ui.regular, lineHeight = 18f, maxLines = 1)
        }
        // scrolled away from today: one tap back to it
        if (day != vm.today) TodayButton { vm.goToday() }
        // Refresh: everything showing, now; a turn of the arrow says it heard
        if (!vm.follows.all.isEmpty) {
            val scope = rememberCoroutineScope()
            val turn = remember { androidx.compose.animation.core.Animatable(0f) }
            androidx.compose.material3.IconButton(onClick = {
                vm.refreshNow()
                scope.launch { turn.animateTo(turn.value + 360f, Motion.enter(400)) }
            }) { Sym("refresh", 24f, ui.cs.onSurfaceVariant, Modifier.graphicsLayer { rotationZ = turn.value }, label = "Refresh") }
        }
    }
}

/** Back to today (the home header, the calendar): a tonal chip. */
@Composable
fun TodayButton(onClick: () -> Unit) = ChipButton("Today", on = false, tonal = true, onClick = onClick)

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
fun ChipButton(label: String, on: Boolean, tonal: Boolean = false, onClick: () -> Unit) {
    val ui = LocalUi.current
    val bg by androidx.compose.animation.animateColorAsState(if (on) ui.cs.primaryContainer else if (tonal) ui.cs.secondaryContainer else ui.cs.surfaceContainerHigh, label = "chip")
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.pressScale(press).height(40.dp).clip(CircleShape).background(bg).touchable(source = press, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 14f, if (on) ui.cs.onPrimaryContainer else if (tonal) ui.cs.onSecondaryContainer else ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1) }
}

/**
 * The timeline: every day with a game you follow, oldest at the top. Scroll up for what's past, down for what's to come;
 * games on now are drawn a size up. With nothing followed, a way to start; offline with nothing saved, Try Again.
 */
@Composable
private fun Timeline(vm: SportsViewModel, rows: List<Row>, list: androidx.compose.foundation.lazy.LazyListState, navDp: Float) {
    val ui = LocalUi.current
    val follows = vm.follows.all
    LazyColumn(
        Modifier.fillMaxSize(), list,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 8.dp, bottom = (navDp + 120).dp),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
    ) {
        when {
            follows.isEmpty -> item(key = "start") { com.jlees.misports.pages.NothingFollowed { vm.searchAll() } }
            vm.offline && rows.size <= 2 -> item(key = "offline") { Unreachable { vm.refreshNow() } }
            rows.size <= 2 && vm.loadingMonths.isNotEmpty() -> item(key = "skeleton") { SkeletonRows() }
            else -> itemsIndexed(rows, key = { _, r -> rowKey(r) }) { i, r ->
                Box((if (r is Row.GameRow) Modifier.animateItem() else Modifier).fillMaxWidth().todayBand(r.day == vm.today, rows.getOrNull(i - 1)?.day != r.day, rows.getOrNull(i + 1)?.day != r.day)) {
                when (r) {
                    is Row.Day -> Row(Modifier.listInset().padding(start = 4.dp, top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(dayHeading(r.day, vm.today), 15f, if (r.day == vm.today) ui.cs.primary else ui.cs.onSurface, ui.extrabold, maxLines = 1)
                        if (r.count > 0) Txt(if (r.count == 1) "1 game" else "${r.count} games", 12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(start = 8.dp))
                    }
                    // the league's name opens its page
                    is Row.LeagueRow -> Row(Modifier.listInset().clip(RoundedCornerShape(12.dp)).touchable { vm.open(Page.LeaguePage(r.league)) }.padding(start = 4.dp, top = 6.dp, bottom = 2.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(rowTileColor()), contentAlignment = Alignment.Center) { Sym(r.league.icon, 14f, ui.cs.onSurfaceVariant) }
                        Txt(r.league.title, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 8.dp), maxLines = 1)
                    }
                    is Row.NothingToday -> Txt("No games today", 14f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, top = 4.dp, bottom = 8.dp))
                    is Row.GameRow -> GameCard(r.game, vm.settings.showOdds, follows, featured = r.game.state == GameState.LIVE, dayShown = true) {
                        vm.open(Page.GamePage(r.game.league, r.game.id, r.game))
                    }
                }
                }
            }
        }
    }
}

/**
 * Today's rows on a wash of the accent: one rounded card from its heading to its last game, with a soft shadow for depth, so today is easy to find while scrolling, games or not. Each row draws its slice of the one
 * shape (reaching over the gap below it; the shape's open ends run on past the row, cut off by the clip), so the slices
 * meet as one. Rounded by Corners; in Table lists, which run edge to edge, set in a little so the corners show.
 */
@Composable
private fun Modifier.todayBand(on: Boolean, first: Boolean, last: Boolean): Modifier {
    if (!on) return this
    val ui = LocalUi.current
    val fill = ui.cs.primary.copy(alpha = if (ui.isDark) 0.13f else 0.09f)
    val shadow = androidx.compose.ui.graphics.Color.Black.copy(alpha = if (ui.isDark) 0.5f else 0.12f)
    val gap = listGap().dp
    val r = ui.radius.coerceAtMost(28).dp
    val inset = if (ui.tableLists) 8.dp else 0.dp
    // built once per size (drawWithCache), not on every draw
    return drawWithCache {
        val rad = r.toPx(); val x = inset.toPx(); val blur = 6.dp.toPx(); val drop = 2.dp.toPx()
        val h = size.height + if (last) 0f else gap.toPx()
        // starts below the heading's 18dp of space above it, leaving it the 10dp a game row has under its last line, so
        // the card's content sits evenly inside it
        val top = if (first) 8.dp.toPx() else -2 * rad - 2 * blur
        val bottom = if (last) h else h + 2 * rad + 2 * blur
        val band = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(x, top, size.width - x, bottom, androidx.compose.ui.geometry.CornerRadius(rad)))
        }
        // the soft shadow: blurred, which Android draws only from 9 on (before, it'd be a hard line, so there's none)
        val shadowPaint = if (android.os.Build.VERSION.SDK_INT < 28) null else androidx.compose.ui.graphics.Paint().apply {
            color = shadow
            asFrameworkPaint().maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        onDrawBehind {
            // the shadow only outside the card (its fill is see-through), a little below it
            if (shadowPaint != null) clipRect(-blur * 2, if (first) top - blur * 2 else 0f, size.width + blur * 2, if (last) h + blur * 3 else h) {
                clipPath(band, androidx.compose.ui.graphics.ClipOp.Difference) {
                    drawIntoCanvas { c -> c.drawRoundRect(x, top + drop, size.width - x, bottom + drop, rad, rad, shadowPaint) }
                }
            }
            clipRect(-1f, 0f, size.width + 1f, h) { drawPath(band, fill) }
        }
    }
}

/** Searching (the Pill held): teams and players ESPN finds, then the games you follow that match, nearest to now first. */
@Composable
private fun SearchList(vm: SportsViewModel, navDp: Float) {
    val follows = vm.follows.all
    // worked out when the search or the scores change, not on every redraw
    val games by remember { derivedStateOf { val now = System.currentTimeMillis(); vm.timeline().sortedBy { kotlin.math.abs(it.start - now) } } }
    val sections by remember { derivedStateOf { com.jlees.misports.catalog.Catalog.sections(vm.found, vm.searchPlaces) } }
    val opened = remember(vm.query) { mutableStateListOf<Int>() }
    LazyColumn(
        Modifier.fillMaxSize().dismissKeyboardOnTap(),
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 8.dp, bottom = (navDp + 120).dp),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
    ) {
        // still being answered, with nothing found yet: the placeholder rows, not a blank page
        if (vm.searching && vm.found.isEmpty() && games.isEmpty()) item(key = "searching") { SkeletonRows(4) }
        if (vm.found.isNotEmpty()) item(key = "found-h") {
            // what's in it: tournaments too, when any are
            GroupHeader(if (vm.found.any { it is Found.TournamentHit }) "Tournaments, Teams & Players" else "Teams & Players")
        }
        // tournaments, teams, then players: what most searches want (a competition's latest two seasons; the first teams
        // and players), each kind's rest behind its Show More
        sections.forEachIndexed { i, (main, rest) ->
            items(main + if (i in opened) rest else emptyList(), key = { "found:${it.key}" }) { f -> com.jlees.misports.pages.FoundRow(vm, f) }
            // (teams and players: also more from the sources, asked for only now)
            val fetchMore = i > 0 && vm.searchHasMore
            if ((rest.isNotEmpty() || fetchMore) && i !in opened) item(key = "more:$i") { com.jlees.misports.pages.ShowMore { opened += i; if (fetchMore) vm.searchMore() } }
        }
        if (games.isNotEmpty()) item(key = "games-h") { GroupHeader("Games") }
        items(games, key = { "g:${it.key}" }) { g -> GameCard(g, vm.settings.showOdds, follows, featured = g.state == GameState.LIVE) { vm.open(Page.GamePage(g.league, g.id, g)) } }
        if (games.isEmpty() && vm.found.isEmpty()) item(key = "none") { EmptyState("search", "No Matches") }
    }
}

@Composable
fun GroupHeader(title: String) {
    val ui = LocalUi.current
    Txt(title, 14f, ui.cs.onSurfaceVariant, ui.bold, Modifier.listInset().padding(top = 12.dp, bottom = 4.dp, start = 4.dp), maxLines = 1)
}
