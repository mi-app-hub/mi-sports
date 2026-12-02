// The months behind the home timeline and the calendar: fetching a month of the games you follow (each pro league's
// month in one ask, college teams from their season schedules), growing the timeline as it's scrolled past either end,
// and laying the live days' fresh scores over the months' copies (ScoresRules.freshest).
package com.jlees.misports.home

import androidx.lifecycle.viewModelScope
import com.jlees.misports.SportsViewModel
import com.jlees.misports.sports.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private fun SportsViewModel.homeMonths() = generateSequence(homeFrom) { it.plusMonths(1) }.takeWhile { it <= homeTo }

/**
 * [m]'s games you follow now (null: not fetched yet). Checked as it's read, not only when fetched, so a month fetched
 * before an unfollow never shows that team's games.
 */
fun SportsViewModel.followedIn(m: YearMonth): List<Game>? = scores.months[m]?.games?.let { g -> val f = follows.all; g.filter { f.shows(it) } }

/**
 * Every game you follow in the months the timeline has loaded, for the chip and the search, oldest first, the live days'
 * fresh scores over the months' copies. (ponytail: it re-sorts everything loaded on each live refresh; fine for a few
 * thousand games, keep the months' part sorted apart if years of history ever feel slow.)
 */
fun SportsViewModel.timeline(): List<Game> {
    val f = follows.all
    val leagues = shownLeagues().toSet()
    val q = query.trim()
    val zone = ZoneId.systemDefault()
    val live = liveDays().flatMap { d -> leagues.flatMap { l -> onDay(scores[l, d]?.games.orEmpty(), d, zone) } }
    val months = homeMonths().flatMap { followedIn(it).orEmpty() }.filter { it.league in leagues }.toList()
    return freshest(live, months)
        .filter { f.shows(it) }
        .let { g -> if (q.isEmpty()) g else g.filter { game -> game.sides.any { it.name.contains(q, true) } || game.title?.contains(q, true) == true } }
}

/** The games you follow on [d], for the calendar's list: that day's scoreboards over the month's copy. */
fun SportsViewModel.calendarGames(d: LocalDate): List<Game> {
    val f = follows.all
    val zone = ZoneId.systemDefault()
    val fromDay = onDay(f.leagueSet().flatMap { l -> scores[l, d]?.games.orEmpty() }, d, zone).filter { f.shows(it) }
    val fromMonth = followedIn(YearMonth.from(d)).orEmpty().filter { it.day(zone) == d }
    return homeOrder(freshest(fromDay, fromMonth), f)
}

/** The months the timeline shows, fetched where they aren't (or are stale). */
fun SportsViewModel.loadHome() = homeMonths().forEach { loadMonth(it) }
/** Scrolled up to the oldest month: the one before it too. */
fun SportsViewModel.extendPast() { if (homeFrom.minusMonths(1) !in loadingMonths) { homeFrom = homeFrom.minusMonths(1); loadMonth(homeFrom) } }
/** Scrolled down to the newest month: the one after it too. */
fun SportsViewModel.extendFuture() { if (homeTo.plusMonths(1) !in loadingMonths) { homeTo = homeTo.plusMonths(1); loadMonth(homeTo) } }

/**
 * Fetches [m]'s games you follow, unless fresh enough (a month that's over: a day; this month and those to come: an
 * hour): each pro league's month in one ask, college teams from their season schedules (fetched once and shared).
 */
fun SportsViewModel.loadMonth(m: YearMonth, force: Boolean = false) {
    val held = scores.months[m]
    val fresh = if (m < YearMonth.from(today)) 24 * 3_600_000L else 3_600_000L
    if (!force && held != null && System.currentTimeMillis() - held.fetchedAt < fresh) return
    if (m in loadingMonths) return
    val f = follows.all
    if (f.isEmpty) { scores.months[m] = ScoresStore.Month(emptyList(), System.currentTimeMillis()); return }
    loadingMonths += m
    viewModelScope.launch {
        // each league's games, or null where its fetch failed (told apart from a month with no games)
        val byLeague = withContext(Dispatchers.IO) {
            f.leagueSet().map { l ->
                async {
                    runCatching {
                        if (monthFromSchedules(l) && l !in f.leagues) f.scheduleTeams(l).flatMap { t -> com.jlees.misports.catalog.Catalog.season(l, t) }
                        else com.jlees.misports.catalog.Catalog.scoreboardMonth(l, m)
                    }.getOrNull()
                }
            }.awaitAll()
        }
        loadingMonths -= m
        // what you follow changed while it was fetching: fetch again for what you follow now
        if (follows.all != f) return@launch loadMonth(m, force = true)
        // nothing came back at all (offline): what's held stays, and the timeline asks again when the connection's back
        val games = monthResult(byLeague) ?: return@launch
        val zone = ZoneId.systemDefault()
        val inMonth = games.filter { f.shows(it) && YearMonth.from(it.day(zone)) == m }.distinctBy { it.key }
        val month = ScoresStore.Month(inMonth, System.currentTimeMillis())
        scores.months[m] = month
        withContext(Dispatchers.IO) { scores.keepMonth(m, month) } // shown at the next launch, offline or not, while it's fetched again
    }
}
