// The decisions about scores, as pure functions (no Android, no state), each unit-tested in ScoresRulesTest: what order
// games show in, how a game's status and a day read, how often to refresh, and what changed between two looks at a game
// (what the alerts announce).
package com.jlees.misports.sports

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// ---- what you follow, and what that shows

/**
 * Everything you follow: teams, players and whole leagues. The scores, the calendar and the widgets show only the games
 * these cover; alerts and the live notification only your teams' and players' (a whole league would be a flood).
 */
@kotlinx.serialization.Serializable
data class Follows(val teams: List<Team> = emptyList(), val players: List<Player> = emptyList(), val leagues: List<League> = emptyList()) {
    val isEmpty get() = teams.isEmpty() && players.isEmpty() && leagues.isEmpty()

    /** A game involving one of your teams or players. */
    fun mine(g: Game): Boolean = teams.any { g.involves(it) } || players.any { p -> playerIn(p, g) }

    /** A game the scores show: yours, or in a league you follow. */
    fun shows(g: Game): Boolean = g.league in leagues || mine(g)

    /** The leagues to fetch to find every game you follow, each once, in their usual order. */
    fun leagueSet(): List<League> = (teams.map { it.league } + players.map { it.league } + leagues).distinct().sortedBy { it.ordinal }

    /** The leagues holding your teams and players (what alerts look at). */
    fun alertLeagues(): List<League> = (teams.map { it.league } + players.map { it.league }).distinct()

    /** The teams whose season schedule stands in for a league's month (college: see [monthFromSchedules]), in [l]. */
    fun scheduleTeams(l: League): List<String> = (teams.filter { it.league == l }.map { it.id } + players.filter { it.league == l }.mapNotNull { it.teamId }).distinct()
}

/** The keys a Score Delay of its own is kept under (Settings.scoreDelays). */
fun delayKey(t: Team) = "team:${t.key}"
fun delayKey(p: Player) = "player:${p.key}"
fun delayKey(l: League) = "league:${l.name}"

/**
 * How many minutes [g]'s scores are held back in notifications: a delay of its own on a team or player of yours in it
 * (the longer of two, so neither side's is spoiled), else its league's (one you follow, or of what you follow), else
 * the [global] one. What's no longer followed has no say.
 */
fun scoreDelayFor(g: Game, follows: Follows, global: Int, own: Map<String, Int>): Int {
    val sides = follows.teams.filter { g.involves(it) }.mapNotNull { own[delayKey(it)] } +
        follows.players.filter { playerIn(it, g) }.mapNotNull { own[delayKey(it)] }
    return sides.maxOrNull() ?: own[delayKey(g.league)]?.takeIf { g.league in follows.leagueSet() } ?: global
}

/**
 * The game to show for one held back [delayMs]: the newest look at it ([seen], oldest first, each with when) taken at
 * least that long ago; null when there's none yet (it was first seen less than that ago), so its score is kept back.
 */
fun delayedView(seen: List<Pair<Long, Game>>, now: Long, delayMs: Long): Game? =
    if (delayMs <= 0) seen.lastOrNull()?.second else seen.lastOrNull { it.first <= now - delayMs }?.second

/**
 * What a game's live notification shows under Score Delay: [view], the game as it stood [delayMs] ago, or with nothing
 * that old yet (pinned partway through) [held], when its score comes ("Score in 2 min"); and whether it's [over] as
 * shown (a game first seen already over is over at once, as without a delay).
 */
class DelayedLook(val view: Game?, val held: String?, val over: Boolean)

/** [DelayedLook] from a game's looks ([seen], oldest first, never empty). */
fun delayedLook(seen: List<Pair<Long, Game>>, now: Long, delayMs: Long): DelayedLook {
    val view = delayedView(seen, now, delayMs)
    val over = view?.let { watch(it, now) == Watch.DONE } ?: seen.all { watch(it.second, now) == Watch.DONE }
    val held = if (view != null) null else "Score in ${Math.ceil((seen.first().first + delayMs - now) / 60_000.0).toInt().coerceAtLeast(1)} min"
    return DelayedLook(view, held, over)
}

/**
 * How long the live notification waits before looking again: a minute while a game it [watched] is on, or one it
 * [shown] is still on as shown (Score Delay runs the notification behind the game, so its last minutes still change
 * after the real game is over); else two.
 */
fun liveCheckMs(watched: List<Game>, shown: List<Game>): Long =
    if ((watched + shown).any { it.state == GameState.LIVE }) 60_000L else 120_000L

/**
 * What the background check does for the live notification: [startNow], start it again (it's [running], so Android
 * lets the check do that, and it then watches your teams' games too, not only a pinned one), and when its start alarm
 * goes off ([alarmAt]).
 */
class LiveStart(val startNow: Boolean, val alarmAt: Long?)

/**
 * [LiveStart] for [live] (games unpinned from the notification, [unpinned], left out: starting it for one would only
 * flash "Checking scores"). One on or about to start: started now if it's [running], else its alarm set for now
 * (Android 12+ refuses a foreground service from the check, but lets an exact alarm start one; never now while it's
 * running, as that alarm runs the check again, which would set it again every few seconds). Otherwise the alarm is
 * set for the next one's start; null with none to come.
 */
fun liveStart(live: List<Game>, now: Long, running: Boolean, unpinned: Set<String> = emptySet()): LiveStart {
    val wanted = live.filter { it.key !in unpinned }
    val on = wanted.any { watch(it, now) == Watch.NOW }
    val next = wanted.filter { it.state == GameState.PRE && it.start > now }.minOfOrNull { it.start }
    return LiveStart(startNow = on && running, alarmAt = if (on && !running) now else next)
}

/** Whether [p] plays in [g]: their team's game, or a match, bout or leaderboard they're in (a doubles pair's id holds both). */
fun playerIn(p: Player, g: Game): Boolean = g.league == p.league && g.sides.any { s ->
    s.id == p.id || (p.teamId != null && s.id == p.teamId) || s.id.split('-').contains(p.id)
}

/**
 * College leagues are too big for one month's scoreboard (ESPN stops at 1,000 games, or lists only the top 25), so
 * their month comes from your teams' season schedules instead; other leagues' from the league's month.
 */
// college baseball and volleyball too: a busy month of theirs passes ESPN's 1,000-game cap (college hockey and field
// hockey stay well under it)
fun monthFromSchedules(l: League) = l in setOf(League.CFB, League.MCBB, League.WCBB, League.CBASE, League.WCVB)

/** Your teams' and players' games first, then what's on now, then what's next (soonest first), then what's over. */
fun homeOrder(games: List<Game>, follows: Follows): List<Game> = games.sortedWith(
    compareBy<Game>({ g -> if (follows.mine(g)) 0 else 1 }, { stateRank(it.state) }, { it.start }),
)

/**
 * Fresh scoreboards' games over a month's copy of the same games: each game once, the fresh copy where there is one
 * (the month's is up to an hour old, the live days' seconds), oldest first.
 */
fun freshest(fresh: List<Game>, months: List<Game>): List<Game> {
    val have = fresh.map { it.key }.toSet()
    return (fresh.distinctBy { it.key } + months.filter { it.key !in have }).sortedBy { it.start }
}

/** The days (in [zone]) with one of [games] on now: the calendar's live dots. Give it fresh scores (freshest), not a month's copy. */
fun daysOnNow(games: List<Game>, zone: ZoneId): Set<LocalDate> =
    games.filter { it.state == GameState.LIVE }.map { it.day(zone) }.toSet()

/**
 * The leagues the background check fetches: your teams' and players' (alerts); with widgets kept up to date, everything
 * you follow and the leagues League widgets show ([widgetLeagues]), followed there or not; and those holding
 * anything whose games are pinned ([pins]).
 */
fun checkLeagues(follows: Follows, widgets: Boolean, widgetLeagues: List<League>, pins: Follows = Follows()): List<League> =
    ((if (widgets) follows.leagueSet() + widgetLeagues else follows.alertLeagues()) + pins.leagueSet()).distinct()

/**
 * Whether the live notification shows [g] by itself (without a pin of its own): it's a game of a team, player or
 * league whose games are pinned ([pins]), or, with Live Notification on, one of your teams' or players'.
 */
fun pinnedByItself(g: Game, follows: Follows, pins: Follows, liveNotification: Boolean) = pins.shows(g) || (liveNotification && follows.mine(g))

/**
 * The months a refresh fetches again, of those the timeline has loaded ([from]..[to]): this month and those to come,
 * whose games can still change. Months that are over stay as they are (they refresh once a day by themselves), so
 * a refresh after scrolling back years doesn't ask for every one of them.
 */
fun monthsToRefresh(from: YearMonth, to: YearMonth, today: LocalDate): List<YearMonth> =
    generateSequence(maxOf(from, YearMonth.from(today))) { it.plusMonths(1) }.takeWhile { it <= to }.toList()

/**
 * A team stat as a number for its bar: "31:20" (time of possession) in seconds, "45.5%" or "350" as is, "4-12" (made
 * of tried, or count and yards) by its first number; null when there's none ("--").
 */
fun statValue(s: String): Double? {
    val t = s.trim()
    Regex("""^(\d+):(\d{2})$""").find(t)?.let { return it.groupValues[1].toDouble() * 60 + it.groupValues[2].toDouble() }
    return Regex("""^-?\d+(\.\d+)?""").find(t)?.value?.toDoubleOrNull()
}

/** The away side's share (0..1) of a team stat's bar; half each when both are 0; null when either isn't a number. */
fun statShare(away: String, home: String): Float? {
    val a = statValue(away) ?: return null
    val h = statValue(home) ?: return null
    if (a < 0 || h < 0) return null
    return if (a + h == 0.0) 0.5f else (a / (a + h)).toFloat()
}

/** A colour's brightness (0 black … 1 white), from "rrggbb". */
internal fun brightness(hex: String): Double? {
    val v = hex.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16) ?: return null
    fun ch(shift: Int) = ((v shr shift) and 0xFF) / 255.0
    return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
}

/**
 * Each side's bar colour ("rrggbb"), from its team's colours: its own colour, unless that wouldn't show on the page
 * (near-black in dark mode, near-white in light), then its other colour; the home side's other colour when the two are
 * too alike to tell apart. Null for a side with nothing usable (the bar takes a colour of the theme instead).
 */
fun barColors(away: Side?, home: Side?, dark: Boolean): Pair<String?, String?> {
    fun shows(hex: String?) = hex != null && brightness(hex)?.let { if (dark) it > 0.18 else it < 0.88 } == true
    fun pick(s: Side?) = listOf(s?.color, s?.altColor).firstOrNull { shows(it) }
    val a = pick(away)
    var h = pick(home)
    fun far(x: String, y: String): Boolean {
        val p = x.toLong(16); val q = y.toLong(16)
        val d = (0..2).sumOf { i -> val c = ((p shr (i * 8)) and 0xFF) - ((q shr (i * 8)) and 0xFF); c * c }
        return d > 90 * 90
    }
    if (a != null && h != null && !far(a, h)) h = listOf(home?.altColor, home?.color).firstOrNull { shows(it) && far(a, it!!) }
    return a to h
}

/**
 * Where to draw a football game's ball on a field with the away end zone on the left and the home one on the right
 * (0 = the left goal line, 100 = the right): the away side goes right, the home side left. [firstDown] is the line to
 * gain (null on goal to go, or with no distance); null overall when the team with the ball is neither side.
 */
data class FieldMarks(val ball: Float, val firstDown: Float?, val towardRight: Boolean)

fun fieldMarks(spot: FieldSpot, awayId: String?, homeId: String?): FieldMarks? {
    val right = when (spot.teamId) { awayId -> true; homeId -> false; else -> return null }
    val toGo = spot.yardsToEndzone.coerceIn(0, 100).toFloat()
    val ball = if (right) 100f - toGo else toGo
    val line = spot.distance.takeIf { it > 0 && it < spot.yardsToEndzone }?.let { if (right) ball + it else ball - it }
    return FieldMarks(ball, line, right)
}

/**
 * What pins [g] by itself, said as a notice, or null: its pinned team ("Every Bills game is pinned"), player or league,
 * or, with Live Notification on, its being one of your games.
 */
fun pinReason(g: Game, follows: Follows, pins: Follows, liveNotification: Boolean): String? {
    pins.teams.firstOrNull { g.involves(it) }?.let { return "Every ${it.short.ifEmpty { it.name }} game is pinned" }
    pins.players.firstOrNull { playerIn(it, g) }?.let { return "Every ${it.name} game is pinned" }
    if (g.league in pins.leagues) return "Every ${g.league.title} game is pinned"
    if (liveNotification && follows.mine(g)) return "Live Notification pins your games"
    return null
}

/**
 * Of the games unpinned from the live notification, those to keep honouring: the last day's (a game is over within
 * that; anything older is let go so the list never grows).
 */
fun <T> keptUnpinned(unpinned: List<T>, now: Long, at: (T) -> Long): List<T> = unpinned.filter { now - at(it) < 24 * 3_600_000L }

/** How many of [games] start on each day (in [zone]): the calendar's marks. */
fun countByDay(games: List<Game>, zone: ZoneId): Map<LocalDate, Int> =
    games.groupingBy { it.day(zone) }.eachCount()

/**
 * The home timeline: [games] (oldest first) grouped by day in [zone], with [today] always there (empty if nothing's on),
 * so the list has a place to open at.
 */
fun byDay(games: List<Game>, zone: ZoneId, today: LocalDate): List<Pair<LocalDate, List<Game>>> {
    val days = games.groupBy { it.day(zone) }.toMutableMap()
    days.putIfAbsent(today, emptyList())
    return days.toSortedMap().map { it.key to it.value }
}

// ---- the live notification: whether to keep watching a game

enum class Watch {
    /** On now, or starting within 15 minutes: check it every minute. */
    NOW,
    /** Later: don't keep anything running for it; an alarm brings the notification back near its start. */
    LATER,
    /** Over, called off, or long overdue: stop watching it. */
    DONE,
}

/** What the live notification does with [g] at [now]. */
fun watch(g: Game, now: Long): Watch {
    if (g.state == GameState.FINAL) return Watch.DONE
    if (g.state == GameState.LIVE) return Watch.NOW
    if (calledOff(g.detail)) return Watch.DONE
    if (g.start > 0 && now - g.start > 60 * 60_000) return Watch.DONE // an hour past its start and still not under way
    return if (g.start - now <= 15 * 60_000) Watch.NOW else Watch.LATER
}

/** Postponed, canceled or suspended, as ESPN's detail says. */
private fun calledOff(detail: String) = detail.lowercase().let { d -> listOf("postponed", "canceled", "cancelled", "suspended").any { it in d } }

private fun stateRank(s: GameState) = when (s) { GameState.LIVE -> 0; GameState.PRE -> 1; GameState.FINAL -> 2 }

/** A game's status as the score card shows it: the start time before it ("7:30 PM", "TBD"), else ESPN's ("Q3 4:12", "Final/OT"). */
fun statusLine(g: Game, zone: ZoneId, h24: Boolean, locale: Locale = Locale.getDefault()): String {
    if (g.state != GameState.PRE) return g.status
    val d = g.detail.lowercase()
    if (calledOff(d) || "delayed" in d) return g.detail
    if (g.start == 0L || d == "tbd" || "tbd" in g.status.lowercase()) return "TBD"
    return clock(g.start, zone, h24, locale)
}

/**
 * A game's status with its day when that isn't [today] (the game page, the live notification): "Tomorrow · 7:30 PM",
 * "Saturday · 7:30 PM", "Dec 12 · 7:30 PM", "Final · Yesterday"; a game on now, or today's, as [statusLine] has it.
 */
fun statusWithDay(g: Game, zone: ZoneId, h24: Boolean, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val s = statusLine(g, zone, h24, locale)
    if (g.state == GameState.LIVE || g.start == 0L) return s
    val day = g.day(zone)
    if (day == today) return s
    val d = shortDay(day, today, locale)
    return if (g.state == GameState.PRE) "$d · $s" else "$s · $d"
}

/** A time of day in the phone's 12- or 24-hour style. */
fun clock(ms: Long, zone: ZoneId, h24: Boolean, locale: Locale = Locale.getDefault()): String =
    Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm a", locale))

/**
 * A day as a heading (mi-brand §6, as mi. Budget's): "Today", "Yesterday", "Tomorrow", else "Friday, October 3"
 * ("Friday, October 3, 2025" another year). The home timeline's days and the calendar's chosen day.
 */
fun dayHeading(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (ChronoUnit.DAYS.between(today, day)) {
    0L -> "Today"
    -1L -> "Yesterday"
    1L -> "Tomorrow"
    else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE, MMMM d" else "EEEE, MMMM d, yyyy", locale))
}

/**
 * A day in a line (mi-brand §6, as mi. Notes'): "Today", "Yesterday", "Tomorrow", the weekday within a week ("Friday"),
 * else "Oct 3" ("Oct 3, 2025" another year). A game row's date, the game page's clock line, a headline's date.
 */
fun shortDay(day: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
    val apart = ChronoUnit.DAYS.between(today, day)
    return when {
        apart == 0L -> "Today"
        apart == -1L -> "Yesterday"
        apart == 1L -> "Tomorrow"
        apart in -6L..6L -> day.format(DateTimeFormatter.ofPattern("EEEE", locale))
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "MMM d" else "MMM d, yyyy", locale))
    }
}

/** Under the day's title: "6 games · 2 live", "1 game", "No games". */
fun countLine(games: List<Game>): String {
    if (games.isEmpty()) return "No games"
    val live = games.count { it.state == GameState.LIVE }
    val n = if (games.size == 1) "1 game" else "${games.size} games"
    return if (live > 0) "$n · $live live" else n
}

/** How old shown data is: "Updated just now", "Updated 5 min ago", "Updated 2 hours ago", "Updated 3 days ago". */
fun updatedAgo(fetchedAt: Long, now: Long): String {
    val min = (now - fetchedAt) / 60_000
    return when {
        min < 1 -> "Updated just now"
        min < 60 -> "Updated $min min ago"
        min < 60 * 24 -> (min / 60).let { if (it == 1L) "Updated 1 hour ago" else "Updated $it hours ago" }
        else -> (min / (60 * 24)).let { if (it == 1L) "Updated 1 day ago" else "Updated $it days ago" }
    }
}

/**
 * How often to refresh the games on screen, in seconds: [every] (the Refresh setting) while one is live or about to
 * start (within 15 minutes), every 5 minutes on a day with games still to come, and not at all once they're all over.
 */
fun refreshSeconds(games: List<Game>, now: Long, every: Int): Int? = when {
    games.any { it.state == GameState.LIVE || (it.state == GameState.PRE && it.start - now < 15 * 60_000) } -> every
    games.any { it.state == GameState.PRE } -> 300
    else -> null
}

/**
 * When the scores on show were fetched, for "Updated 5 min ago": the oldest of the boards that can still change (a game
 * live or to come), since a day that's all over is as fresh as it gets, however long ago it was fetched; all over, the
 * oldest of them all. Null with none yet.
 */
fun shownFetchedAt(boards: List<Scoreboard>, now: Long): Long? =
    (boards.filter { refreshSeconds(it.games, now, 1) != null }.ifEmpty { boards }).minOfOrNull { it.fetchedAt }

/**
 * A month's fetch, league by league ([byLeague]: null where that league's failed): the games that came back, or null
 * when none did (offline), so what's held stays rather than a month of nothing counted as fresh.
 */
fun monthResult(byLeague: List<List<Game>?>): List<Game>? =
    if (byLeague.isNotEmpty() && byLeague.all { it == null }) null else byLeague.filterNotNull().flatten()

/** [teamId]'s games among [games] (a league's scoreboards standing in for the team's schedule), each once, oldest first. */
fun teamSeason(games: List<Game>, teamId: String): List<Game> = games.filter { g -> g.sides.any { it.id == teamId } }.distinctBy { it.id }.sortedBy { it.start }

/** Whether a side of [g] has a page to open: a team, or a player (tennis, golf, racing, MMA); a doubles pair ("A / B") has none. */
fun canOpen(g: Game, s: Side) = g.league.hasTeams || !s.name.contains(" / ")

/** A game key's league ("NFL:401…" → NFL), or null for one this version doesn't know (a saved pin, an intent). */
fun leagueOfKey(key: String): League? = League.entries.firstOrNull { it.name == key.substringBefore(':') }

/** The games on [day] (in [zone]): a scoreboard asked for one day can hold games that start after midnight there. */
fun onDay(games: List<Game>, day: LocalDate, zone: ZoneId): List<Game> =
    games.filter { it.start == 0L || it.league.kind != Kind.TEAMS || it.day(zone) == day }

// ---- what changed (the alerts)

enum class MomentKind { STARTED, SCORE, LEAD_CHANGE, FINAL }

/** Something an alert announces: what kind, and the words ("BUF 21, KC 17 · Q3 4:12"). */
data class Moment(val kind: MomentKind, val gameId: String, val title: String, val text: String)

/** "Chiefs at Bills" (or "KC at BUF" with [abbrev]): away first, as the cards show. */
fun matchup(g: Game, abbrev: Boolean = false): String = listOfNotNull(g.away, g.home).joinToString(" at ") { if (abbrev) it.abbrev else it.short }

/** "BUF 21, KC 17" (away first, as the cards show). */
fun scoreText(g: Game): String = listOfNotNull(g.away, g.home).joinToString(", ") { "${it.abbrev.ifEmpty { it.short }} ${it.score ?: "0"}" }

/**
 * What changed in a game you follow between two looks at it ([before] null: it wasn't seen yet, so nothing is "new"
 * except its end). A start, every score (when [scores]), a lead changing hands, and the final.
 */
fun moments(before: Game?, after: Game, scores: Boolean): List<Moment> {
    if (before == null) return emptyList()
    val title = matchup(after)
    val out = ArrayList<Moment>()
    if (before.state == GameState.PRE && after.state == GameState.LIVE) out += Moment(MomentKind.STARTED, after.id, title, "Underway · ${scoreText(after)}")
    if (before.state != GameState.FINAL && after.state == GameState.FINAL) {
        out += Moment(MomentKind.FINAL, after.id, "Final: $title", "${scoreText(after)} · ${after.status}")
        return out
    }
    if (after.state == GameState.LIVE && scores && after.league.kind == Kind.TEAMS) {
        fun pts(g: Game, s: Side?) = s?.let { side -> g.sides.firstOrNull { it.id == side.id }?.score?.toIntOrNull() } ?: 0
        val a0 = pts(before, after.away); val h0 = pts(before, after.home)
        val a1 = pts(after, after.away); val h1 = pts(after, after.home)
        if (a1 != a0 || h1 != h0) {
            val leadBefore = Integer.signum(h0 - a0); val leadNow = Integer.signum(h1 - a1)
            val kind = if (leadBefore != 0 && leadNow != 0 && leadBefore != leadNow) MomentKind.LEAD_CHANGE else MomentKind.SCORE
            val who = if (a1 - a0 > h1 - h0) after.away else after.home
            out += Moment(kind, after.id, if (kind == MomentKind.LEAD_CHANGE) "${who?.short} take the lead" else "${who?.short} score", "${scoreText(after)} · ${after.status}")
        }
    }
    return out
}

/** Your teams' and players' games that start within [withinMin] minutes from [now] (for "Game Starting"). */
fun startingSoon(games: List<Game>, follows: Follows, now: Long, withinMin: Int): List<Game> =
    games.filter { g -> g.state == GameState.PRE && g.start > now && g.start - now <= withinMin * 60_000L && follows.mine(g) }

/**
 * The days the background check fetches: today and tomorrow (tomorrow's first game sets the next alarm), and yesterday
 * only while one of its games was still on at the last look (it may have ended after midnight).
 */
fun checkDays(today: LocalDate, yesterdayStillOn: Boolean): List<LocalDate> =
    listOf(today, today.plusDays(1)) + if (yesterdayStillOn) listOf(today.minusDays(1)) else emptyList()
