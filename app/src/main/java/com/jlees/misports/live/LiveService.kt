// The live notification: a foreground service that runs only while a game you pinned (or, with Live Notification or
// Big Moments on, one of your teams' or players' games) is on or about to start. It checks the score about once a
// minute, keeps a pinned notification per game up to date, sends Big Moments, and stops itself when nothing is left to
// watch (ScoresRules.watch decides). A game pinned ahead of time waits for an alarm (Alerts.pinLater), not here.
package com.jlees.misports.live

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.jlees.misports.R
import com.jlees.misports.data.MAX_SCORE_DELAY
import com.jlees.misports.sports.*
import com.jlees.misports.widgets.Widgets
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalTime

class LiveService : Service() {
    // the main thread: onStartCommand changes the sets below there too, so they're only ever touched on one thread;
    // the fetches and file reads go to Dispatchers.IO
    // an error in the loop (an answer of a shape not seen before, a bad saved pin) stops the live notification, never
    // the app: without the handler it would be thrown on the main thread
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, _ -> stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() })
    private var loop: Job? = null
    /** Games pinned by hand: "LEAGUE:id". */
    private val pinned = LinkedHashSet<String>()
    /** Your teams' and players' games under way are followed too (Live Notification / Big Moments). */
    private var auto = false
    /** Games unpinned from their notification: not shown again, even when something pins them by itself (saved a day,
     *  unpinned.json, so a restart doesn't bring them back). */
    private val dismissed = HashSet<String>()
    /** Games with a notification up, in order (the first is the service's own). */
    private val shown = LinkedHashSet<String>()
    /** Something changed (a pin, an unpin): look again now rather than at the end of the wait. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); running = true }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // foreground at once, as Android requires, with a placeholder until the first score arrives; refused (Android 15's
        // daily limit used up, or a start from the background it didn't allow), there's nothing to show: stop
        if (shown.isEmpty() && !startInForeground(placeholder())) { stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            PIN -> intent.getStringExtra("key")?.let { k ->
                pinned += k; dismissed -= k; PinnedGames.dismissed = PinnedGames.dismissed - k
                saveUnpinned(k, false)
            }
            UNPIN -> intent.getStringExtra("key")?.let { k -> pinned -= k; dismissed += k; cancel(k); saveUnpinned(k, true) }
            AUTO -> auto = true
        }
        publish()
        if (loop?.isActive != true) loop = scope.launch { run() } else wake.trySend(Unit)
        return START_NOT_STICKY
    }

    /** Android 15+ caps this kind of service at 6 hours a day: when it says time's up, stop (not stopping crashes the app). */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun run() {
        val d = withContext(Dispatchers.IO) { SportsData.get(this@LiveService) }
        // what was unpinned in the last day stays unpinned (the notification may have stopped and started since)
        dismissed += withContext(Dispatchers.IO) { Alerts.unpinned(this@LiveService) }
        val before = HashMap<String, Game>()
        // each game's looks in the last minutes (when, and the game): Score Delay shows one from that long ago
        val seen = HashMap<String, ArrayDeque<Pair<Long, Game>>>()
        while (scope.isActive) {
            val s = withContext(Dispatchers.IO) { d.settings }
            val follows = d.follows.all
            val today = LocalDate.now()
            val now = System.currentTimeMillis()
            // the leagues to look at: pinned games' and, when following automatically, your teams' and players'
            val pins = d.follows.pins
            // the leagues to look at: pinned games', pinned teams', players' and leagues', and, following automatically,
            // your teams' and players'
            val leagues = (pinned.mapNotNull { leagueOfKey(it) } + (if (auto) follows.alertLeagues() else emptyList()) + pins.leagueSet()).distinct()
            suspend fun day(l: League, day: LocalDate) =
                withContext(Dispatchers.IO) { runCatching { ScoresStore.fetch(l, day) } }.getOrNull()?.also { d.scores.put(it) }?.games ?: d.scores[l, day]?.games.orEmpty()
            var games = leagues.flatMap { day(it, today) }
            // yesterday's games only in the small hours (one may still be on), or for a pin not found today
            val missing = pinned.filter { k -> games.none { it.key == k } }.mapNotNull { leagueOfKey(it) }.distinct()
            val lateLeagues = if (LocalTime.now().hour < 6) leagues else missing
            games = games + lateLeagues.flatMap { day(it, today.minusDays(1)) }
            val tracked = games.filter { g ->
                val key = g.key
                key !in dismissed && (key in pinned || pins.shows(g) || (auto && (s.liveNotification || s.bigMoments) && follows.mine(g))) && watch(g, now) != Watch.LATER
            }.distinctBy { it.id }
            // what each game's notification shows (as it stood Score Delay ago, or held back), and the games still showing
            val views = HashMap<String, Pair<Game, String?>>()
            val showing = HashSet<String>()
            for (g in tracked) {
                val key = g.key
                val mine = follows.mine(g)
                val delay = scoreDelayFor(g, follows, s.scoreDelay, s.scoreDelays)
                val looks = seen.getOrPut(key) { ArrayDeque() }.apply {
                    addLast(now to g)
                    while (size > 1 && first().first < now - (MAX_SCORE_DELAY + 2) * 60_000L) removeFirst()
                }
                val look = delayedLook(looks.toList(), now, delay * 60_000L)
                // the alerts, seen now, posted once their delay has passed (DelayedAlerts)
                if (s.bigMoments && mine) moments(before[key], g, true).filter { it.kind != MomentKind.FINAL && it.kind != MomentKind.STARTED }
                    .forEach { DelayedAlerts.post(this, Notify.MOMENTS, g, it, "moment", delay) }
                if (watch(g, now) == Watch.DONE && g.state == GameState.FINAL && s.finalAlerts && mine && withContext(Dispatchers.IO) { Alerts.once(this@LiveService, "final:${g.id}") })
                    moments(before[key] ?: g.copy(state = GameState.LIVE), g, false).firstOrNull()?.let { DelayedAlerts.post(this, Notify.FINALS, g, it, "final", delay) }
                // over, and over as shown too: with a delay the notification runs on until its delayed game ends
                if (watch(g, now) == Watch.DONE && look.over) {
                    pinned -= key; cancel(key)
                } else {
                    showing += key
                    if (key in pinned || pinnedByItself(g, follows, pins, s.liveNotification)) {
                        // (nothing seen that long ago yet, pinned partway through: the teams, and when the score comes)
                        val view = look.view ?: g
                        views[key] = view to look.held
                        notifyLive(view, key, look.held)
                    }
                }
                before[key] = g
            }
            // a pin whose game can't be found, or that's over (as shown), goes
            pinned.retainAll(showing)
            // two or more up: one group in the shade, under a summary ("3 games on")
            val up = tracked.filter { it.key in shown }.mapNotNull { views[it.key] }
            if (up.size >= 2) getSystemService(NotificationManager::class.java).notify(SUMMARY_ID, Notify.liveSummary(this, up))
            else getSystemService(NotificationManager::class.java).cancel(SUMMARY_ID)
            publish()
            Widgets.updateAll(this)
            // nothing left to watch: stop (the next game's alarm starts it again)
            withContext(Dispatchers.IO) { runCatching { DelayedAlerts.deliverDue(this@LiveService) } }
            // (a game that's over still showing, held back by Score Delay, keeps it going until it's shown ending)
            if (pinned.isEmpty() && tracked.none { (watch(it, now) == Watch.NOW || it.key in showing && it.key in shown) && it.key !in dismissed }) break
            withTimeoutOrNull(liveCheckMs(tracked, views.values.map { it.first })) { wake.receive() }
        }
        withContext(Dispatchers.IO) { d.scores.saver.writeNow() }
        getSystemService(NotificationManager::class.java).cancel(SUMMARY_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun notifyLive(g: Game, key: String, held: String? = null) {
        val unpin = PendingIntent.getService(this, key.hashCode(), Intent(this, LiveService::class.java).setAction(UNPIN).putExtra("key", key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // the two logos (from memory or the cache folder after the first time; fetched off the main thread)
        val (awayLogo, homeLogo) = withContext(Dispatchers.IO) { Logos.load(this@LiveService, g.away?.logo, 128) to Logos.load(this@LiveService, g.home?.logo, 128) }
        val n = Notify.live(this, g, unpin, awayLogo, homeLogo, held)
        // the first game's notification is the service's own; any others sit beside it
        if (shown.isEmpty() || shown.first() == key) { if (!startInForeground(n, key.hashCode())) { stopSelf(); return } } else getSystemService(NotificationManager::class.java).notify(key.hashCode(), n)
        if (shown.add(key) && shown.size == 1) getSystemService(NotificationManager::class.java).cancel(PLACEHOLDER_ID)
    }

    private fun cancel(key: String) { shown -= key; getSystemService(NotificationManager::class.java).cancel(key.hashCode()) }

    private fun placeholder() = android.app.Notification.Builder(this, Notify.LIVE).setSmallIcon(R.drawable.sym_scoreboard)
        .setContentTitle("Checking scores").setOngoing(true).setShowWhen(false).setLocalOnly(true).build()

    /** Puts the service in the foreground with [n]; false when Android refuses (it throws rather than return). */
    private fun startInForeground(n: android.app.Notification, id: Int = shown.firstOrNull()?.hashCode() ?: PLACEHOLDER_ID): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 29) startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(id, n)
    }.isSuccess

    /**
     * However it stops (nothing left to watch, Android's daily time limit, or Android closing it), every notification
     * it put up goes: the game shown as its own goes with the service, but the others and the summary are ongoing
     * and can't be swiped away, so left behind they'd sit in the shade with frozen scores.
     */
    override fun onDestroy() {
        scope.cancel()
        val nm = getSystemService(NotificationManager::class.java)
        shown.forEach { nm.cancel(it.hashCode()) }
        nm.cancel(SUMMARY_ID); nm.cancel(PLACEHOLDER_ID)
        shown.clear()
        PinnedGames.now = emptySet()
        running = false
        super.onDestroy()
    }

    /**
     * Saves a game as unpinned from the notification (or pinned again) on a thread of its own: not one of the
     * service's tasks, which stopping cancels (unpinning the last game on stops it at once).
     */
    private fun saveUnpinned(key: String, on: Boolean) { val app = applicationContext; Thread { runCatching { Alerts.setUnpinned(app, key, on) } }.start() }

    /** Tells the app what the notification holds now (PinnedGames), so a game page's Pin can say "Pinned". */
    private fun publish() { PinnedGames.now = pinned + shown; PinnedGames.dismissed = PinnedGames.dismissed + dismissed }

    companion object {
        /** It's on (this process): the background check then starts it again itself, never by an alarm (liveStart). */
        @Volatile var running = false
            private set
        private const val PIN = "pin"
        private const val UNPIN = "unpin"
        private const val AUTO = "auto"
        private const val PLACEHOLDER_ID = 7
        private const val SUMMARY_ID = 8

        /**
         * Pins [g] (from the app, on screen): now when it's on or about to start, else for later (an alarm brings it up
         * shortly before the start, and nothing runs meanwhile). Returns whether it was pinned for later.
         */
        fun pin(ctx: Context, g: Game): Boolean {
            if (watch(g, System.currentTimeMillis()) == Watch.LATER) { Thread { Alerts.pinLater(ctx, g) }.start(); return true }
            pinNow(ctx, g.league, g.id)
            return false
        }

        /** Starts watching a game now. */
        fun pinNow(ctx: Context, league: League, id: String) = start(ctx, PIN, "${league.name}:$id")

        /** Takes a game ([key]) off the live notification (only while it's running: nothing to take off otherwise). */
        fun unpin(ctx: Context, key: String) { if (key in PinnedGames.now) start(ctx, UNPIN, key) }

        /** Follows your teams' and players' live games (from the next game's alarm, which may start it). */
        fun startAuto(ctx: Context) = start(ctx, AUTO)

        /**
         * Android may refuse a start from the background: then nothing happens (a check's own alerts still come, and
         * the next alarm tries again).
         */
        private fun start(ctx: Context, action: String, key: String? = null) {
            runCatching { ctx.startForegroundService(Intent(ctx, LiveService::class.java).setAction(action).putExtra("key", key)) }
        }
    }
}
