// What a scrolling widget lists (Following, Team, Player, League): the games as days under their headings, oldest
// first, as the home timeline has them, today always, and where it scrolls to. Pure, tested in WidgetRulesTest.
package com.jlees.misports.widgets

import com.jlees.misports.sports.Game
import com.jlees.misports.sports.GameState
import com.jlees.misports.sports.Scoreboard
import java.time.LocalDate
import java.time.ZoneId

/** A scrolling widget's row: a day's heading, a game, or a quiet today's "No games today". */
sealed interface WidgetRow {
    val day: LocalDate
    data class Day(override val day: LocalDate) : WidgetRow
    data class Match(override val day: LocalDate, val game: Game) : WidgetRow
    data class Nothing(override val day: LocalDate) : WidgetRow
}

/**
 * [games] as a widget's rows: each day that has games under its heading, oldest first, each game once, and today always
 * (games or not), as the home timeline has it. Of the past, only the last [pastDays] days with games: enough to look
 * back on, and a short way for the list to scroll to today when it opens.
 */
fun widgetTimeline(games: List<Game>, today: LocalDate, zone: ZoneId, pastDays: Int = 3): List<WidgetRow> {
    val byDay = games.distinctBy { it.key }.filter { it.start > 0 }.sortedBy { it.start }.groupBy { it.day(zone) }
    val days = (byDay.keys + today).sorted()
    return (days.filter { it < today }.takeLast(pastDays) + days.filter { it >= today }).flatMap { day ->
        val gs = byDay[day].orEmpty()
        listOf(WidgetRow.Day(day)) + if (gs.isEmpty()) listOf(WidgetRow.Nothing(day)) else gs.map { WidgetRow.Match(day, it) }
    }
}

/** Where a row sits in today's tinted section: its first row (rounded on top), its last (rounded below), both, or between. */
enum class TodayPart { TOP, MIDDLE, BOTTOM, ALONE }

/** [rows]'s row [i]'s part of today's section, or null when it isn't today's. */
fun todayPart(rows: List<WidgetRow>, i: Int, today: LocalDate): TodayPart? {
    if (rows.getOrNull(i)?.day != today) return null
    val first = rows.getOrNull(i - 1)?.day != today
    val last = rows.getOrNull(i + 1)?.day != today
    return when { first && last -> TodayPart.ALONE; first -> TodayPart.TOP; last -> TodayPart.BOTTOM; else -> TodayPart.MIDDLE }
}

/**
 * Whether a saved scoreboard for the day [offset] days from today is too old for a widget: one with a game on or to
 * come today goes stale in 5 minutes (a past day saved mid-game would otherwise still show it live); a past day all
 * finished keeps a day; a day ahead, 3 hours. [board] null: never fetched.
 */
fun boardStale(board: Scoreboard?, offset: Int, now: Long): Boolean {
    if (board == null) return true
    val age = now - board.fetchedAt
    val settled = board.games.all { it.state == GameState.FINAL }
    return age > when {
        offset > 0 -> 3 * 3_600_000L
        offset < 0 && settled -> 24 * 3_600_000L
        else -> 5 * 60_000L
    }
}

/** [games] from [back] days before [today] to [ahead] days after: a widget's window on a long season. */
fun inWindow(games: List<Game>, today: LocalDate, zone: ZoneId, back: Long, ahead: Long): List<Game> =
    games.filter { g -> val d = g.day(zone); !d.isBefore(today.minusDays(back)) && !d.isAfter(today.plusDays(ahead)) }

/**
 * Whether a scrolling widget last sent to today at [last] goes back there at a redraw at [now]: when first drawn, on a new
 * day, or after 10 minutes. A redraw sooner (scores every minute while a game is on) leaves it where it was scrolled.
 */
fun widgetReanchors(last: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    last == null || now - last >= 10 * 60_000L ||
        java.time.Instant.ofEpochMilli(last).atZone(zone).toLocalDate() != java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

/**
 * How long until the background check runs again for the widgets, given the games they show ([games]): while one is on,
 * a minute ([screenOn]) or 5 minutes with the screen off (nobody's looking; the check after it's on comes sooner again);
 * else until the next one starts (the hourly check would miss its first hour); else null (the hourly check will do).
 */
fun widgetRecheck(games: List<Game>, now: Long, screenOn: Boolean = true): Long? = when {
    games.any { it.state == GameState.LIVE } -> if (screenOn) 60_000L else 5 * 60_000L
    else -> games.filter { it.state == GameState.PRE && it.start > now }.minOfOrNull { it.start }
        ?.let { (it - now).coerceAtLeast(60_000L) }?.takeIf { it < 60 * 60_000L }
}

/**
 * Today's heading, and the last row that fits below it in a list [listDp] tall (by each row's height: a heading 30dp,
 * a game 54dp, "No games today" 32dp: widget_day_row, widget_game_row, widget_nothing_row): the rows a widget's list
 * scrolls to so today's heading ends up at its top (Android scrolls only until the row it's given shows). Null when
 * today isn't listed.
 */
fun anchorRow(rows: List<WidgetRow>, today: LocalDate, listDp: Int): IntRange? {
    val start = rows.indexOfFirst { it is WidgetRow.Day && it.day == today }.takeIf { it >= 0 } ?: return null
    var used = 0
    var last = start
    for (i in start until rows.size) {
        used += when (rows[i]) { is WidgetRow.Day -> 30; is WidgetRow.Match -> 54; is WidgetRow.Nothing -> 32 }
        if (used > listDp) break
        last = i
    }
    return start..last
}
