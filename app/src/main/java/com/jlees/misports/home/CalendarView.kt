// The calendar (the Pill's left button, or a swipe up on it), as mi. Budget's: a month of days, swiped sideways for the
// months around it, each day marked with how many games you follow are on it (a dot while one is live), today ringed,
// the chosen day filled; under it, that day's games. Only what you follow, never every game.
package com.jlees.misports.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private const val MONTHS = 1200
private const val THIS_MONTH = MONTHS / 2
private val CELL = 58.dp
private val GAP = 4.dp

@Composable
fun CalendarView(vm: SportsViewModel) {
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val base = remember { YearMonth.from(vm.today) }
    fun pageOf(m: YearMonth) = THIS_MONTH + ((m.year - base.year) * 12 + (m.monthValue - base.monthValue))
    val pager = rememberPagerState(pageOf(YearMonth.from(vm.calendarDay))) { MONTHS }
    val month = base.plusMonths((pager.currentPage - THIS_MONTH).toLong())
    // the month showing (and the ones either side, for a quick swipe) is fetched; the chosen day stays inside it
    LaunchedEffect(month) {
        vm.loadMonth(month); vm.loadMonth(month.plusMonths(1)); vm.loadMonth(month.minusMonths(1))
        if (YearMonth.from(vm.calendarDay) != month) vm.calendarDay = if (YearMonth.from(vm.today) == month) vm.today else month.atDay(1)
    }
    var query by remember { mutableStateOf("") }
    val follows = vm.follows.all
    val monthGames = vm.scores.months[month]?.games
    val day = vm.calendarDay
    val dayGames = vm.calendarGames(day).let { g -> if (query.isBlank()) g else g.filter { game -> game.sides.any { it.name.contains(query.trim(), true) } } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = sheetPillSpace())) {
            item(key = "month") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) { Sym("chevron_left", 24f, ui.cs.onSurface, label = "Previous month") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())), 20f, ui.cs.onSurface, ui.bold, maxLines = 1)
                        Txt(when {
                            follows.isEmpty -> "Nothing followed yet"
                            monthGames == null -> "Loading…"
                            monthGames.isEmpty() -> "No games you follow"
                            monthGames.size == 1 -> "1 game you follow"
                            else -> "${monthGames.size} games you follow"
                        }, 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
                    }
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Sym("chevron_right", 24f, ui.cs.onSurface, label = "Next month") }
                }
            }
            item(key = "weekdays") { Weekdays() }
            item(key = "grid") {
                HorizontalPager(pager, Modifier.fillMaxWidth().height(CELL * 6 + GAP * 5), key = { it }) { page ->
                    val m = base.plusMonths((page - THIS_MONTH).toLong())
                    val games = vm.scores.months[m]?.games.orEmpty()
                    val zone = ZoneId.systemDefault()
                    val counts = remember(games) { countByDay(games, zone) }
                    val live = remember(games) { games.filter { it.state == GameState.LIVE }.map { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }.toSet() }
                    MonthGrid(m, counts, live, day, vm.today) { vm.calendarDay = it }
                }
            }
            item(key = "day") {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(dayTitle(day, vm.today), 18f, ui.cs.onSurface, ui.bold, maxLines = 1)
                        Txt(countLine(dayGames), 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
                    }
                    if (day != vm.today) TextButton(onClick = {
                        vm.calendarDay = vm.today
                        scope.launch { pager.animateScrollToPage(pageOf(YearMonth.from(vm.today))) }
                    }) {
                        Sym("today", 18f, ui.cs.primary, Modifier.padding(end = 6.dp)); Txt("Today", 14f, ui.cs.primary, ui.bold)
                    }
                }
            }
            if (follows.isEmpty) item(key = "none") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EmptyState("star", "Nothing Followed Yet", top = 24.dp)
                    FilledTonalButton(onClick = { vm.open(Page.Leagues, fromPlus = true) }, Modifier.padding(top = 16.dp).height(48.dp)) {
                        Txt("Follow Teams, Players or Leagues", 15f, ui.cs.onSecondaryContainer, ui.bold)
                    }
                }
            } else if (dayGames.isEmpty()) item(key = "empty") { EmptyState("calendar_month", if (query.isBlank()) "Nothing This Day" else "No Matches", top = 24.dp) }
            items(dayGames, key = { "${it.league}:${it.id}" }) { g ->
                Box(Modifier.padding(horizontal = listSides()).padding(bottom = listGap().dp)) {
                    GameCard(g, vm.settings.showOdds, follows) { vm.open(Page.GamePage(g.league, g.id, g)) }
                }
            }
        }
        SheetSearchPill(query, { query = it }, placeholder = "Search This Day")
    }
}

@Composable
private fun Weekdays() {
    val ui = LocalUi.current
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        repeat(7) { i ->
            Txt(first.plus(i.toLong()).getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3), 12f, ui.cs.onSurfaceVariant, ui.semibold,
                Modifier.weight(1f), align = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, counts: Map<LocalDate, Int>, live: Set<LocalDate>, selected: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value - WeekFields.of(Locale.getDefault()).firstDayOfWeek.value + 7) % 7
    val start = first.minusDays(lead.toLong())
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(GAP)) {
        repeat(6) { w ->
            Row(Modifier.fillMaxWidth().height(CELL), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                repeat(7) { d ->
                    val date = start.plusDays((w * 7 + d).toLong())
                    if (date.month != month.month) Spacer(Modifier.weight(1f))
                    else DayCell(date, counts[date] ?: 0, date in live, date == selected, date == today, Modifier.weight(1f)) { onPick(date) }
                }
            }
        }
    }
}

/** A day: its number top left, how many games you follow that day top right, a dot at the bottom while one is live. */
@Composable
private fun DayCell(date: LocalDate, count: Int, live: Boolean, selected: Boolean, today: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ui = LocalUi.current
    val shape = RoundedCornerShape(14.dp)
    val bg = when { selected -> ui.cs.primary; count > 0 -> ui.cs.primary.copy(alpha = 0.12f); else -> Color.Transparent }
    val fg = if (selected) ui.cs.onPrimary else if (today) ui.cs.primary else ui.cs.onSurface
    val label = "${date.dayOfMonth}" + if (count == 0) "" else if (count == 1) ", 1 game" else ", $count games"
    Box(
        modifier.fillMaxSize().clip(shape).background(bg)
            .then(if (today && !selected) Modifier.border(1.5.dp, ui.cs.primary, shape) else Modifier)
            .touchable(onClick = onClick).semantics { contentDescription = label },
    ) {
        Txt("${date.dayOfMonth}", 14f, fg, if (today || selected) ui.bold else ui.regular, Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = 4.dp), scaled = false)
        if (count > 0) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).height(14.dp).widthIn(min = 14.dp).clip(CircleShape)
                .background(if (selected) ui.cs.onPrimary.copy(alpha = 0.25f) else ui.cs.secondaryContainer).padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center,
        ) { Txt(if (count > 99) "99+" else "$count", 9f, if (selected) ui.cs.onPrimary else ui.cs.onSecondaryContainer, ui.semibold, scaled = false) }
        if (live) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(6.dp).clip(CircleShape).background(if (selected) ui.cs.onPrimary else ui.cs.primary))
    }
}
