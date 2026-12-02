// Holds the stores and the app-wide UI state (the league showing, the timeline's months, which sheet and page is open,
// which dialog), and coordinates between them: keeping the followed games on screen fresh while they're shown,
// following teams, players and leagues (with Undo), search, and pinning a game to the notifications. The timeline's and
// calendar's months are in home/Months.kt.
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
import com.jlees.misports.home.loadHome
import com.jlees.misports.home.loadMonth
import com.jlees.misports.live.Alerts
import com.jlees.misports.live.LiveService
import com.jlees.misports.live.PinnedGames
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.Notices
import com.jlees.misports.ui.common.Undo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * The full-screen sheets over the scores: Settings (from the right), the calendar (up from the bottom), and pages about
 * what you follow, teams, games and players.
 */
enum class Sheet { NONE, SETTINGS, PAGES, CALENDAR }

/** A page in the pages sheet; they stack, and Back (or the back arrow) goes down a level. */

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
    /** The first and last months the home timeline has loaded; scrolling past either end adds a month. */
    var homeFrom by mutableStateOf(YearMonth.now().minusMonths(1)); internal set
    var homeTo by mutableStateOf(YearMonth.now().plusMonths(1)); internal set
    /** Months being fetched (the timeline shows a placeholder at that end meanwhile). */
    val loadingMonths = androidx.compose.runtime.mutableStateListOf<YearMonth>()
    /** Bumped to send the home timeline back to today (Today, Go to Today). */
    var todayJumps by androidx.compose.runtime.mutableIntStateOf(0); private set
    var chip by mutableStateOf<Chip>(Chip.All); private set
    /** The home Pill's search, and what ESPN found for it (teams and players). */
    var query by mutableStateOf("")
    var found by mutableStateOf<List<Found>>(emptyList()); private set
    /** A search is on its way (from the first key to the last source's answer): its loading bar and placeholder rows. */
    var searching by mutableStateOf(false); private set
    /** A source answered with as many as it was asked for: Show More asks it again for more ([searchMore]). */
    var searchHasMore by mutableStateOf(false); private set
    /** Each find's place in this search's answers (Catalog.popularFirst orders by it). */
    var searchPlaces by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    /** Nothing could be fetched and nothing's saved: the scores say so, with Try Again. */
    var offline by mutableStateOf(false); private set

    // ---- sheets, pages, dialogs
    var sheet by mutableStateOf(Sheet.NONE)
    /** The pages sheet's stack (PageStack: each page, and the search text left on those under the top one). */
    var stack by mutableStateOf(PageStack()); private set
    val pages: List<Page> get() = stack.pages
    /** The pages were opened from the + (they come up from the bottom, as the + sits there). */
    var pagesFromPlus by mutableStateOf(false); private set
    var settingsSearch by mutableStateOf("")
    /** The pages sheet's search Pill (each page searches itself; Leagues, everything). */
    var pageSearch by mutableStateOf("")
    /** Game pages' titles as they loaded them ("LEAGUE:id" → "CAR at NYR"), for a game no list has (opened from a game log). */
    val gameTitles = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** The search Pill's text on each page under the top one (the top one's is [pageSearch]): back on a page, its search is back too. */
    val belowQueries: List<String> get() = stack.below
    /** The page on top was opened to search from (the +, Following's Search All): its Pill takes the keyboard at once. */
    var pageTyping by mutableStateOf(false); private set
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
            // the widgets drawn once on leaving, with everything fetched or followed meanwhile: while the app is on
            // screen they can't be seen, so it doesn't redraw them on each refresh
            // (only with Background Updates on: redrawing may fetch a team's season)
            if (!v && ready && settings.backgroundUpdates) com.jlees.misports.widgets.Widgets.updateAll(getApplication())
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
            com.jlees.misports.data.Downloads.follow(settings)
            chip = Chip.of(settings.lastChip).let { if (it is Chip.One && it.league !in follows.all.leagueSet()) Chip.All else it }
            var look = Triple(settings.themeMode, settings.accentColor, settings.pureBlack)
            settingsSaver = Saver(300, { settings }) {
                data.store.write("settings", Settings.serializer(), it)
                // widgets wear the app's colours: redrawn once a new Theme, accent or Pure Black is saved (they read the file)
                val now = Triple(it.themeMode, it.accentColor, it.pureBlack)
                if (now != look) { look = now; com.jlees.misports.widgets.Widgets.updateAll(getApplication()) }
            }
            (listOf(settingsSaver!!, scores.saver) + follows.savers).forEach { it.launchIn(viewModelScope) }
            ready = true
            if (data.store.keptAside) Notices.show("Couldn't read some saved data. It was kept aside", long = true)
            if (visible) startRefreshing()
            whatsNew.checkAtLaunch()
            if (settings.updateChecks) updater.checkQuietly()
            Alerts.schedule(getApplication(), settings)
            withContext(Dispatchers.IO) {
                PinnedGames.post(later = Alerts.laterPins(getApplication()), dismissed = Alerts.unpinned(getApplication()))
                SportsData.trimCaches(getApplication())
                // every league's tournaments, learned once a day (their lists kept on disk), so search finds them at once
                if (settings.tournamentLists) com.jlees.misports.catalog.Catalog.learnTournaments()
                File(getApplication<Application>().cacheDir, "updates").deleteRecursively() // an update downloaded last time is installed by now
            }
        }
    }

    fun updateSettings(f: Settings.() -> Settings) {
        val before = settings
        settings = settings.f()
        com.jlees.misports.data.Downloads.follow(settings)
        if (settings.autoRefresh && !before.autoRefresh) refreshSoon()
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
    internal fun liveDays(): List<LocalDate> = if (java.time.LocalTime.now().hour < 6) listOf(today, today.minusDays(1)) else listOf(today)

    /** When today's showing scores were fetched (for "Updated 5 min ago": [shownFetchedAt]), or null if none yet. */
    fun fetchedAt(): Long? = shownFetchedAt(shownLeagues().mapNotNull { scores[it, today] }, System.currentTimeMillis())

    fun showChip(c: Chip) { chip = c; if (settings.lastChip != c.saved) updateSettings { copy(lastChip = c.saved) }; refreshSoon() }

    /** Back to today on the timeline. */
    fun goToday() { todayJumps++ }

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
                // Settings › Downloads › Auto Refresh off: fetched once when shown, then on a pull or the refresh button
                if (!settings.autoRefresh) break
                delay(5_000L)
            }
        }
    }

    /** A change of chip or follows: fetch what it shows now rather than at the next tick. */
    private fun refreshSoon() { if (visible && ready) startRefreshing() }

    private suspend fun fetch(leagues: List<League>, d: LocalDate): Boolean {
        // after a run of failures (offline), the first answer means the connection's back
        val wasFailing = leagues.any { it in failed }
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
            Notices.current = Undo("Couldn't reach ESPN", action = "Try Again", ok = false, ms = 6000) { refreshNow() }
        // back online: the timeline's months that never came (an offline start) are fetched now
        if (wasFailing && results.any { it.second.isSuccess }) loadHome()
        return ok
    }

    /** The home header's refresh (and Try Again): everything showing, now. */
    fun refreshNow() = viewModelScope.launch {
        failed.clear()
        liveDays().forEach { fetch(shownLeagues(), it) }
        monthsToRefresh(homeFrom, homeTo, today).forEach { loadMonth(it, force = true) }
        // and any earlier month the timeline has never had (an offline start): fresh ones are left alone
        loadHome()
    }

    // ---- search (the home Pill, and the pages sheet's)

    private var searchJob: Job? = null
    /**
     * Teams, players and tournaments for [q], after a pause in typing: what's known already at once (Catalog's
     * records), then each source's finds added as they come in, so a slow source never holds up the rest.
     */
    fun search(q: String, wide: Boolean = false) {
        searchJob?.cancel()
        if (q.trim().length < 2) { found = emptyList(); searching = false; searchHasMore = false; return }
        searching = true
        searchJob = viewModelScope.launch {
            if (!wide) delay(350)
            val term = q.trim()
            val cat = com.jlees.misports.catalog.Catalog
            val limit = if (wide) cat.SEARCH_MORE else cat.SEARCH_FIRST
            // (asking again for more: what's showing stays while the rest comes)
            val known = withContext(Dispatchers.IO) { cat.searchKnown(term) }
            found = if (wide) (found + known).distinctBy { it.key } else known
            if (!wide) searchPlaces = emptyMap()
            var more = false
            val asks = com.jlees.misports.catalog.Sources.all.map { s -> async(Dispatchers.IO) { runCatching { cat.searchSource(s, term, limit) }.getOrNull() } }
            asks.forEach { a -> a.await()?.let { f -> more = more || f.more; searchPlaces = searchPlaces + f.places; found = (found + f.found).distinctBy { it.key } } }
            searchHasMore = more && !wide
            searching = false
        }
    }

    /** Show More on the search's teams or players: each source asked again, for more. */
    fun searchMore() { if (searchHasMore) search(query, wide = true) }

    // ---- pages

    /** Opens [p] on top of the pages showing (or opens the sheet with it; [fromPlus]: it comes up from the bottom). */
    /** Opens [p] (onto the pages sheet if it's up); [typing]: to search from, the keyboard up at once. */
    fun open(p: Page, fromPlus: Boolean = false, typing: Boolean = false) {
        if (sheet == Sheet.PAGES) stack = stack.push(p, pageSearch)
        else { stack = PageStack().push(p, ""); pagesFromPlus = fromPlus }
        sheet = Sheet.PAGES
        pageSearch = ""
        pageTyping = typing
    }

    /** Search everything (teams, players, leagues): the +, Following's Search All, the Follow a Team shortcut. */
    fun searchAll(fromPlus: Boolean = true) = open(Page.Search, fromPlus = fromPlus, typing = true)

    /** Down a level; from the first page, the sheet closes (App slides it away). */
    fun back() {
        pageTyping = false
        if (pages.size > 1) { val (under, query) = stack.pop(); stack = under; pageSearch = query }
        else sheet = Sheet.NONE
    }

    fun open(f: Found) = when (f) {
        is Found.TeamHit -> open(Page.TeamPage(f.team))
        is Found.PlayerHit -> open(Page.PlayerPage(f.league, f.id, f.name))
        is Found.TournamentHit -> open(Page.TournamentPage(f.ref))
    }

    /** The sheet has slid away: its pages go. */
    fun sheetClosed() { stack = PageStack(); pageSearch = ""; gameTitles.clear() } // the titles were for pages now gone

    // ---- following

    fun toggleFollow(t: Team) = toggle(follows.isFollowed(t), t.short.ifEmpty { t.name }, { follows.follow(t) }, { follows.unfollow(t) }) { follows.put(t, it) }
    fun toggleFollow(p: Player) = toggle(follows.isFollowed(p), p.name, { follows.follow(p) }, { follows.unfollow(p) }) { follows.put(p, it) }
    /**
     * A search result's star. A player found by search comes without their team, which their games come from: followed
     * at once, their team is filled in from their profile (as opening their page would).
     */
    fun toggleFollow(f: Found) {
        if (f is Found.TeamHit) { toggleFollow(f.team); return }
        val hit = f as? Found.PlayerHit ?: return // a tournament: not something to follow
        val p = Player(hit.league, hit.id, hit.name, hit.image)
        val following = !follows.isFollowed(p)
        toggleFollow(p)
        if (following) viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { com.jlees.misports.catalog.Catalog.athlete(hit.league, hit.id) }.getOrNull() }?.let { follows.refreshDetails(it.asPlayer()) }
        }
    }

    fun isFollowed(f: Found) = when (f) {
        is Found.TeamHit -> follows.isFollowed(f.team)
        is Found.PlayerHit -> follows.isFollowed(Player(f.league, f.id, f.name))
        is Found.TournamentHit -> false
    }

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

    fun togglePin(t: Team) = pinAll(follows.isPinned(t), t.short.ifEmpty { t.name }) { follows.togglePin(t) }
    fun togglePin(p: Player) = pinAll(follows.isPinned(p), p.name) { follows.togglePin(p) }
    fun togglePin(l: League) = pinAll(follows.isPinned(l), l.title) { follows.togglePin(l) }

    /**
     * Pins every game of something to the notifications (or stops): its games then come up in the live notification
     * by themselves as they start. One on now shows at once (the live notification stops itself if none is).
     */
    private fun pinAll(on: Boolean, name: String, flip: () -> Unit) {
        flip()
        Notices.show(if (on) "Unpinned $name games" else "Pinned every $name game", done = !on)
        Alerts.schedule(getApplication(), settings)
        if (!on) LiveService.startAuto(getApplication())
    }

    /** Pins [g] to the notifications: its live score now, or from shortly before it starts if that's later on. */
    fun pin(g: Game) {
        val later = LiveService.pin(getApplication(), g)
        if (later) PinnedGames.later = PinnedGames.later + g.key // shown at once (it's saved on a thread)
        Notices.show(if (later) "Pinned for the start" else "Pinned to notifications", done = true)
    }

    /** Whether [g] is pinned by hand: up in the live notification, or waiting for its start. */
    fun pinnedByHand(g: Game) = g.key in PinnedGames.now || g.key in PinnedGames.later

    /**
     * What pins [g] by itself, said as a notice, if anything does (and it wasn't unpinned from the notification): a
     * pinned team, player or league ("Every Bills game is pinned"), or Live Notification.
     */
    fun pinnedBy(g: Game): String? = if (g.key in PinnedGames.dismissed) null else pinReason(g, follows.all, follows.pins, settings.liveNotification)

    /** Takes [g] off the notifications: off the live notification, or off the waiting list. */
    fun unpin(g: Game) {
        val app = getApplication<Application>()
        if (g.key in PinnedGames.later) {
            PinnedGames.later = PinnedGames.later - g.key
            Thread { Alerts.unpinLater(app, g.key) }.start()
        }
        LiveService.unpin(app, g.key)
        Notices.show("Unpinned from notifications")
    }

    // ---- backup

    fun backup() = Backup(settings, follows.teams, follows.players, follows.leagues, follows.pins)

    /** A backup read back: what it follows joins yours; its settings replace yours. */
    fun restore(b: Backup) {
        val before = follows.teams.size + follows.players.size + follows.leagues.size
        follows.addAll(Follows(b.follows, b.players, b.leagues))
        follows.addPins(b.pins)
        // (through updateSettings, as every change: the Downloads switches follow, background work is rescheduled)
        updateSettings { b.settings.importedOver(this) }
        val added = follows.teams.size + follows.players.size + follows.leagues.size - before
        Notices.show(if (added == 1) "Restored 1 follow" else "Restored $added follows", done = true)
        followsChanged()
    }

    /** Back to the defaults; the hidden state (the walkthrough seen, this phone's update and What's New marks) stays. */
    fun resetSettings() {
        updateSettings { Settings(walkthroughSeen = walkthroughSeen, lastChip = lastChip, lastUpdateCheck = lastUpdateCheck, lastSeenVersion = lastSeenVersion) }
        Notices.show("Settings reset", done = true)
    }

    /** Wipe All Data: everything followed, saved scores and settings are deleted, and the app starts again fresh. */
    fun wipeAll() {
        val app = getApplication<Application>()
        Alerts.cancelAll(app)
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
            // from the app itself (a new task needs no Activity), so nothing here assumes what the screen's context is
            app.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        Runtime.getRuntime().exit(0)
    }

    /** Leaving the app: whatever changed since it was last on disk. */
    fun saveNow() {
        if (!ready) return
        (listOfNotNull(settingsSaver, scores.saver) + follows.savers).forEach { it.writeNow() }
        viewModelScope.launch(Dispatchers.IO) { runCatching { com.jlees.misports.catalog.Catalog.store.save() } }
    }
}
