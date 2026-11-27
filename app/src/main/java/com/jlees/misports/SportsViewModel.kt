// Holds the stores and the app-wide UI state (the day and league showing, which sheet and page is open, which dialog),
// and coordinates between them: keeping the followed games on screen fresh while they're shown, the calendar's months,
// following teams, players and leagues (with Undo), search, and pinning a game to the notifications.
package com.jlees.misports

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jlees.misports.data.Backup
import com.jlees.misports.data.Saver
import com.jlees.misports.data.Settings
import com.jlees.misports.data.importedOver
import com.jlees.misports.data.migrated
import com.jlees.misports.live.Alerts
import com.jlees.misports.live.LiveService
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.Notices
import com.jlees.misports.ui.common.Undo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The full-screen sheets over the scores: Settings (from the right), the calendar (up from the bottom), and pages about
 * what you follow, teams, games and players.
 */
enum class Sheet { NONE, SETTINGS, PAGES, CALENDAR }

/** A page in the pages sheet; they stack, and Back (or the back arrow) goes down a level. */
sealed interface Page {
    /** Everything you follow (the left edge button). */
    data object Following : Page
    /** Every league, to follow it or its teams (the + opens this). */
    data object Leagues : Page
    data class LeaguePage(val league: League) : Page
    data class TeamPage(val team: Team) : Page
    data class PlayerPage(val league: League, val id: String, val name: String) : Page
    /** [seed]: the game as the list that opened it had it (shown at once, and all there is for some events). */
    data class GamePage(val league: League, val id: String, val seed: Game? = null) : Page
}

/** The chip showing on the scores: everything you follow, or what you follow in one league. */
sealed interface Chip {
    data object All : Chip
    data class One(val league: League) : Chip
    val saved get() = when (this) { All -> null; is One -> league.name }
    companion object { fun of(saved: String?) = saved?.let { runCatching { One(League.valueOf(it)) }.getOrNull() } ?: All }
}

/** A dialog mi. Sports asks with: a message, or a question with [confirm] (and [cancel]) as its answers. */
data class Ask(
    val title: String, val message: String, val confirm: String? = null, val destructive: Boolean = false,
    val cancel: String = "Cancel", val onConfirm: () -> Unit = {},
)

class SportsViewModel(app: Application) : AndroidViewModel(app) {
    private lateinit var data: SportsData.Loaded
    val follows get() = data.follows
    val scores get() = data.scores

    var settings by mutableStateOf(Settings()); private set
    private var settingsSaver: Saver<Settings>? = null
    var ready by mutableStateOf(false); private set

    // ---- what the scores show
    /** Today, moved on when the app comes back after midnight. */
    var today by mutableStateOf(LocalDate.now()); private set
    /** The day the scores refresh live (today; yesterday too in the small hours, see [liveDays]). */
    val day get() = today
    /** The first and last months the home timeline has loaded; scrolling past either end adds a month. */
    var homeFrom by mutableStateOf(YearMonth.now().minusMonths(1)); private set
    var homeTo by mutableStateOf(YearMonth.now().plusMonths(1)); private set
    /** Months being fetched (the timeline shows a placeholder at that end meanwhile). */
    val loadingMonths = androidx.compose.runtime.mutableStateListOf<YearMonth>()
    /** Bumped to send the home timeline back to today (Today, Go to Today). */
    var todayJumps by mutableStateOf(0); private set
    var chip by mutableStateOf<Chip>(Chip.All); private set
    /** The home Pill's search, and what ESPN found for it (teams and players). */
    var query by mutableStateOf("")
    var found by mutableStateOf<List<Found>>(emptyList()); private set
    var refreshing by mutableStateOf(false); private set
    /** Nothing could be fetched and nothing's saved: the scores say so, with Try Again. */
    var offline by mutableStateOf(false); private set
    /** The Pill has been held to search (the walkthrough's last step). */
    var searchOpened by mutableStateOf(false)

    // ---- sheets, pages, dialogs
    var sheet by mutableStateOf(Sheet.NONE)
    var pages by mutableStateOf<List<Page>>(emptyList()); private set
    /** The pages were opened from the + (they come up from the bottom, as the + sits there). */
    var pagesFromPlus by mutableStateOf(false); private set
    var settingsSearch by mutableStateOf("")
    /** The pages sheet's search Pill (teams and players). */
    var pageSearch by mutableStateOf("")
    /** The calendar's chosen day. */
    var calendarDay by mutableStateOf(LocalDate.now())
    var ask by mutableStateOf<Ask?>(null)
    val updater = com.jlees.misports.update.Updater(this)
    val whatsNew = com.jlees.misports.update.WhatsNew(this)
    /** Where the home bar's Pill is (window px): the sheets' search Pills grow out of it. */
    var barPill: Rect? = null

    /** Whether the app is on screen: scores refresh only then (MainActivity's onStart/onStop). */
    var visible = false
        set(v) {
            field = v
            if (v) rollToday()
            if (v && ready) startRefreshing() else refreshJob?.cancel()
        }

    private var started = false

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                data = SportsData.get(getApplication())
                settings = data.settings.migrated()
            }
            chip = Chip.of(settings.lastChip).let { if (it is Chip.One && it.league !in follows.all.leagueSet()) Chip.All else it }
            settingsSaver = Saver(300, { settings }) { data.store.write("settings", Settings.serializer(), it) }
            (listOf(settingsSaver!!, scores.saver) + follows.savers).forEach { it.launchIn(viewModelScope) }
            ready = true
            if (data.store.keptAside) Notices.show("Couldn't read some saved data. It was kept aside", long = true)
            if (visible) startRefreshing()
            whatsNew.checkAtLaunch()
            updater.checkQuietly()
            Alerts.schedule(getApplication(), settings)
            withContext(Dispatchers.IO) {
                Logos.trim(getApplication())
                File(getApplication<Application>().cacheDir, "updates").deleteRecursively() // an update downloaded last time is installed by now
            }
        }
    }

    fun updateSettings(f: Settings.() -> Settings) {
        val before = settings
        settings = settings.f()
        if (settings.backgroundUpdates != before.backgroundUpdates || settings.wifiOnly != before.wifiOnly || alertsChanged(before, settings))
            Alerts.schedule(getApplication(), settings)
    }

    private fun alertsChanged(a: Settings, b: Settings) =
        a.liveNotification != b.liveNotification || a.finalAlerts != b.finalAlerts || a.startAlerts != b.startAlerts || a.bigMoments != b.bigMoments

    /** Past midnight since it was last looked at: today moves on (and the scores with it, if they showed today). */
    private fun rollToday() {
        val now = LocalDate.now()
        if (now == today) return
        if (calendarDay == today) calendarDay = now
        today = now
    }

    // ---- the scores showing

    /** The leagues the chip shows: those you follow anything in, or the one picked. */
    fun shownLeagues(): List<League> = when (val c = chip) {
        Chip.All -> follows.all.leagueSet()
        is Chip.One -> listOf(c.league)
    }

    /** The days refreshed live: today, and yesterday too before 6am (a late game may still be on). */
    private fun liveDays(): List<LocalDate> = if (java.time.LocalTime.now().hour < 6) listOf(today, today.minusDays(1)) else listOf(today)

    /**
     * Every game you follow in the months the timeline has loaded, for the chip and the search, oldest first: the
     * live days' scoreboards where they have the game (fresher), the months' otherwise.
     */
    fun timeline(): List<Game> {
        val f = follows.all
        val leagues = shownLeagues().toSet()
        val q = query.trim()
        val zone = ZoneId.systemDefault()
        val live = liveDays().flatMap { d -> leagues.flatMap { l -> onDay(scores[l, d]?.games.orEmpty(), d, zone) } }
        val months = generateSequence(homeFrom) { it.plusMonths(1) }.takeWhile { it <= homeTo }.flatMap { scores.months[it]?.games.orEmpty() }.filter { it.league in leagues }
        return (live + months).distinctBy { "${it.league}:${it.id}" }
            .filter { f.shows(it) }
            .let { g -> if (q.isEmpty()) g else g.filter { game -> game.sides.any { it.name.contains(q, true) } || game.title?.contains(q, true) == true } }
            .sortedBy { it.start }
    }

    /** When the oldest of today's showing scoreboards was fetched (for "Updated 5 min ago"), or null if none yet. */
    fun fetchedAt(): Long? = shownLeagues().mapNotNull { scores[it, today]?.fetchedAt }.minOrNull()

    fun showChip(c: Chip) { chip = c; if (settings.lastChip != c.saved) updateSettings { copy(lastChip = c.saved) }; refreshSoon() }

    /** Back to today on the timeline. */
    fun goToday() { todayJumps++ }

    /** The months the timeline shows, fetched where they aren't (or are stale). */
    fun loadHome() { generateSequence(homeFrom) { it.plusMonths(1) }.takeWhile { it <= homeTo }.forEach { loadMonth(it) } }
    /** Scrolled up to the oldest month: the one before it too. */
    fun extendPast() { if (homeFrom.minusMonths(1) !in loadingMonths) { homeFrom = homeFrom.minusMonths(1); loadMonth(homeFrom) } }
    /** Scrolled down to the newest month: the one after it too. */
    fun extendFuture() { if (homeTo.plusMonths(1) !in loadingMonths) { homeTo = homeTo.plusMonths(1); loadMonth(homeTo) } }

    private var refreshJob: Job? = null
    /** Per league: how many fetches in a row failed, and not to try again before when (ms). */
    private val failed = HashMap<League, Pair<Int, Long>>()

    /**
     * While the scores are on screen: each league's live day is refetched when it's older than it should be (the
     * Refresh setting while something's live or about to start, every 5 minutes on a day with games to come, hourly once
     * it's over); the timeline's other days come from the months, refreshed hourly. A league that fails waits longer each time (5s, 10s… up to 5 minutes) on its own.
     */
    private fun startRefreshing() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            while (isActive) {
                rollToday()
                val now = System.currentTimeMillis()
                for (d in liveDays()) {
                    val due = shownLeagues().filter { l ->
                        if ((failed[l]?.second ?: 0L) > now) return@filter false
                        val b = scores[l, d] ?: return@filter true
                        val every = refreshSeconds(b.games, now, settings.refresh.seconds) ?: 3600
                        now - b.fetchedAt >= every * 1000L
                    }
                    if (due.isNotEmpty()) fetch(due, d)
                }
                delay(5_000L)
            }
        }
    }

    /** A change of chip or follows: fetch what it shows now rather than at the next tick. */
    private fun refreshSoon() { if (visible && ready) startRefreshing() }

    private suspend fun fetch(leagues: List<League>, d: LocalDate): Boolean {
        val results = withContext(Dispatchers.IO) {
            leagues.map { l -> l to async { runCatching { ScoresStore.fetch(l, d) } } }.map { (l, r) -> l to r.await() }
        }
        val now = System.currentTimeMillis()
        results.forEach { (l, r) ->
            r.onSuccess { scores.put(it); failed.remove(l) }
                .onFailure { val n = (failed[l]?.first ?: 0) + 1; failed[l] = n to now + minOf(5_000L shl minOf(n - 1, 6), 300_000L) }
        }
        val ok = results.isEmpty() || results.any { it.second.isSuccess }
        val nothingShown = shownLeagues().none { scores[it, d] != null }
        offline = !ok && nothingShown
        // said once per run of failures (when there's something on screen; with nothing, the page itself says it)
        if (!ok && !nothingShown && results.all { (l, _) -> failed[l]?.first == 1 })
            Notices.current = Undo("Couldn't reach ESPN", action = "Try Again", ok = false, ms = 6000) { pullRefresh() }
        if (results.any { it.second.isSuccess }) com.jlees.misports.widgets.Widgets.updateAll(getApplication())
        return ok
    }

    /** Pull to refresh (and Try Again): everything showing, now. */
    fun pullRefresh() = viewModelScope.launch {
        refreshing = true
        failed.clear()
        liveDays().forEach { fetch(shownLeagues(), it) }
        generateSequence(homeFrom) { it.plusMonths(1) }.takeWhile { it <= homeTo }.forEach { loadMonth(it, force = true) }
        refreshing = false
    }

    // ---- the calendar: a month of what you follow

    /**
     * Fetches [m]'s games you follow, unless fetched in the last hour: each pro league's month in one ask, college teams
     * from their season schedules (fetched once and shared across months).
     */
    fun loadMonth(m: YearMonth, force: Boolean = false) {
        val held = scores.months[m]
        // a month that's over changes little (a day); this month and those to come, hourly
        val fresh = if (m < YearMonth.from(today)) 24 * 3_600_000L else 3_600_000L
        if (!force && held != null && System.currentTimeMillis() - held.fetchedAt < fresh) return
        if (m in loadingMonths) return
        val f = follows.all
        if (f.isEmpty) { scores.months[m] = ScoresStore.Month(emptyList(), System.currentTimeMillis()); return }
        loadingMonths += m
        viewModelScope.launch {
            val games = withContext(Dispatchers.IO) {
                f.leagueSet().map { l ->
                    async {
                        runCatching {
                            if (monthFromSchedules(l) && l !in f.leagues) f.scheduleTeams(l).flatMap { schedule(l, it) }
                            else Espn.scoreboardMonth(l, m)
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }
            val zone = ZoneId.systemDefault()
            val inMonth = games.filter { f.shows(it) && YearMonth.from(java.time.Instant.ofEpochMilli(it.start).atZone(zone)) == m }
                .distinctBy { "${it.league}:${it.id}" }
            // nothing came back at all (offline): keep what was there rather than a month with no marks
            if (inMonth.isNotEmpty() || held == null) scores.months[m] = ScoresStore.Month(inMonth, System.currentTimeMillis())
            loadingMonths -= m
        }
    }

    /** A team's season, fetched at most every 6 hours (off the main thread). */
    private fun schedule(l: League, teamId: String): List<Game> {
        val key = "${l.name}:$teamId"
        synchronized(scores.schedules) { scores.schedules[key]?.let { (at, g) -> if (System.currentTimeMillis() - at < 6 * 3_600_000) return g } }
        val g = Espn.schedule(l, teamId)
        synchronized(scores.schedules) { scores.schedules[key] = System.currentTimeMillis() to g }
        return g
    }

    /**
     * The games you follow on [d], for the calendar's list: the day's scoreboards when they're loaded (they're the
     * freshest), else the month's.
     */
    fun calendarGames(d: LocalDate): List<Game> {
        val f = follows.all
        val zone = ZoneId.systemDefault()
        val fromDay = f.leagueSet().flatMap { l -> scores[l, d]?.games.orEmpty() }.filter { f.shows(it) }
        val fromMonth = scores.months[YearMonth.from(d)]?.games.orEmpty().filter { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == d }
        val have = fromDay.map { "${it.league}:${it.id}" }.toSet()
        return homeOrder(onDay(fromDay, d, zone) + fromMonth.filter { "${it.league}:${it.id}" !in have }, f)
    }

    // ---- search (the home Pill, and the pages sheet's)

    private var searchJob: Job? = null
    /** ESPN's teams and players for [q], after a pause in typing; what's found replaces [found] (nothing, if it fails). */
    fun search(q: String) {
        searchJob?.cancel()
        if (q.trim().length < 2) { found = emptyList(); return }
        searchJob = viewModelScope.launch {
            delay(350)
            found = withContext(Dispatchers.IO) { runCatching { Espn.search(q.trim()) }.getOrDefault(emptyList()) }
        }
    }

    // ---- pages

    /** Opens [p] on top of the pages showing (or opens the sheet with it; [fromPlus]: it comes up from the bottom). */
    fun open(p: Page, fromPlus: Boolean = false) {
        if (sheet == Sheet.PAGES) pages = pages + p
        else { pages = listOf(p); pagesFromPlus = fromPlus }
        sheet = Sheet.PAGES
        pageSearch = ""
    }

    /** Down a level; from the first page, the sheet closes (App slides it away). */
    fun back() { if (pages.size > 1) pages = pages.dropLast(1) else sheet = Sheet.NONE }

    fun open(f: Found) = when (f) {
        is Found.TeamHit -> open(Page.TeamPage(f.team))
        is Found.PlayerHit -> open(Page.PlayerPage(f.league, f.id, f.name))
    }

    /** The sheet has slid away: its pages go. */
    fun sheetClosed() { pages = emptyList(); pageSearch = "" }

    // ---- following

    fun toggleFollow(t: Team) = toggle(follows.isFollowed(t), t.short.ifEmpty { t.name }, { follows.follow(t) }, { follows.unfollow(t) }) { follows.put(t, it) }
    fun toggleFollow(p: Player) = toggle(follows.isFollowed(p), p.name, { follows.follow(p) }, { follows.unfollow(p) }) { follows.put(p, it) }
    fun toggleFollow(l: League) = toggle(follows.isFollowed(l), l.title, { follows.follow(l) }, { follows.unfollow(l) }) { follows.put(l, it) }

    /** Follows (with a ✓) or unfollows (with Undo); either way the month's marks and the background check catch up. */
    private fun toggle(on: Boolean, name: String, follow: () -> Unit, unfollow: () -> Int, put: (Int) -> Unit) {
        if (!on) { follow(); Notices.show("Following $name", done = true) }
        else {
            val at = unfollow()
            if (at < 0) return
            Notices.current = Undo("Unfollowed $name") { put(at); followsChanged() }
        }
        followsChanged()
    }

    private fun followsChanged() {
        if (chip is Chip.One && (chip as Chip.One).league !in follows.all.leagueSet()) showChip(Chip.All)
        scores.months.clear() // their games depend on what you follow
        loadHome()
        Alerts.schedule(getApplication(), settings)
        refreshSoon()
    }

    // ---- the live notification

    /** Pins [g] to the notifications: its live score now, or from shortly before it starts if that's later on. */
    fun pin(g: Game) {
        val later = LiveService.pin(getApplication(), g)
        Notices.show(if (later) "Pinned for the start" else "Pinned to notifications", done = true)
    }

    // ---- backup

    fun backup() = Backup(settings, follows.teams, follows.players, follows.leagues)

    /** A backup read back: what it follows joins yours; its settings replace yours. */
    fun restore(b: Backup) {
        val before = follows.teams.size + follows.players.size + follows.leagues.size
        follows.addAll(Follows(b.follows, b.players, b.leagues))
        settings = b.settings.importedOver(settings)
        val added = follows.teams.size + follows.players.size + follows.leagues.size - before
        Notices.show(if (added == 1) "Restored 1 follow" else "Restored $added follows", done = true)
        followsChanged()
    }

    /** Back to the defaults; the hidden state (the walkthrough seen, this phone's update and What's New marks) stays. */
    fun resetSettings() {
        val s = settings
        settings = Settings(walkthroughSeen = s.walkthroughSeen, lastChip = s.lastChip, lastUpdateCheck = s.lastUpdateCheck, lastSeenVersion = s.lastSeenVersion)
        Alerts.schedule(getApplication(), settings)
        Notices.show("Settings reset", done = true)
    }

    /** Wipe All Data: everything followed, saved scores and settings are deleted, and the app starts again fresh. */
    fun wipeAll(activity: android.app.Activity) {
        val app = getApplication<Application>()
        Alerts.cancelAll(app)
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            activity.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        Runtime.getRuntime().exit(0)
    }

    /** Leaving the app: whatever changed since it was last on disk. */
    fun saveNow() { if (ready) (listOfNotNull(settingsSaver, scores.saver) + follows.savers).forEach { it.writeNow() } }
}
