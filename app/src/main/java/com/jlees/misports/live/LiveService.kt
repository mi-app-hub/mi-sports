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
import com.jlees.misports.sports.*
import com.jlees.misports.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalTime

class LiveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null
    /** Games pinned by hand: "LEAGUE:id". */
    private val pinned = LinkedHashSet<String>()
    /** Your teams' and players' games under way are followed too (Live Notification / Big Moments). */
    private var auto = false
    /** Games unpinned from their notification: not shown again, even when followed automatically. */
    private val dismissed = HashSet<String>()
    /** Games with a notification up, in order (the first is the service's own). */
    private val shown = LinkedHashSet<String>()
    /** Something changed (a pin, an unpin): look again now rather than at the end of the wait. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // foreground at once, as Android requires, with a placeholder until the first score arrives
        if (shown.isEmpty()) startInForeground(placeholder())
        when (intent?.action) {
            PIN -> intent.getStringExtra("key")?.let { pinned += it; dismissed -= it }
            UNPIN -> intent.getStringExtra("key")?.let { k -> pinned -= k; dismissed += k; cancel(k) }
            AUTO -> auto = true
        }
        if (loop?.isActive != true) loop = scope.launch { run() } else wake.trySend(Unit)
        return START_NOT_STICKY
    }

    /** Android 15+ caps this kind of service at 6 hours a day: when it says time's up, stop (not stopping crashes the app). */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun run() {
        val d = SportsData.get(this)
        val before = HashMap<String, Game>()
        while (scope.isActive) {
            val s = d.settings
            val follows = d.follows.all
            val today = LocalDate.now()
            val now = System.currentTimeMillis()
            // the leagues to look at: pinned games' and, when following automatically, your teams' and players'
            val leagues = (pinned.map { League.valueOf(it.substringBefore(':')) } + if (auto) follows.alertLeagues() else emptyList()).distinct()
            fun day(l: League, day: LocalDate) = runCatching { ScoresStore.fetch(l, day).also { d.scores.put(it) }.games }.getOrDefault(d.scores[l, day]?.games.orEmpty())
            var games = leagues.flatMap { day(it, today) }
            // yesterday's games only in the small hours (one may still be on), or for a pin not found today
            val missing = pinned.filter { k -> games.none { "${it.league.name}:${it.id}" == k } }.map { League.valueOf(it.substringBefore(':')) }.distinct()
            val lateLeagues = if (LocalTime.now().hour < 6) leagues else missing
            games = games + lateLeagues.flatMap { day(it, today.minusDays(1)) }
            val tracked = games.filter { g ->
                val key = "${g.league.name}:${g.id}"
                key !in dismissed && (key in pinned || (auto && follows.mine(g))) && watch(g, now) != Watch.LATER
            }.distinctBy { it.id }
            for (g in tracked) {
                val key = "${g.league.name}:${g.id}"
                val mine = follows.mine(g)
                if (s.bigMoments && mine) moments(before[key], g, true).filter { it.kind != MomentKind.FINAL && it.kind != MomentKind.STARTED }
                    .forEach { Notify.post(this, Notify.MOMENTS, g, it, "moment") }
                if (watch(g, now) == Watch.DONE) {
                    if (g.state == GameState.FINAL && s.finalAlerts && mine && Alerts.once(this, "final:${g.id}"))
                        moments(before[key] ?: g.copy(state = GameState.LIVE), g, false).firstOrNull()?.let { Notify.post(this, Notify.FINALS, g, it, "final") }
                    pinned -= key; cancel(key)
                } else if (key in pinned || s.liveNotification) notifyLive(g, key)
                before[key] = g
            }
            // a pin whose game can't be found, or that's over, goes
            pinned.retainAll(tracked.filter { watch(it, now) != Watch.DONE }.map { "${it.league.name}:${it.id}" }.toSet())
            Widgets.updateAll(this)
            // nothing left to watch: stop (the next game's alarm starts it again)
            if (pinned.isEmpty() && tracked.none { watch(it, now) == Watch.NOW && "${it.league.name}:${it.id}" !in dismissed }) break
            withTimeoutOrNull(if (tracked.any { it.state == GameState.LIVE }) 60_000L else 120_000L) { wake.receive() }
        }
        d.scores.saver.writeNow()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifyLive(g: Game, key: String) {
        val unpin = PendingIntent.getService(this, key.hashCode(), Intent(this, LiveService::class.java).setAction(UNPIN).putExtra("key", key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notify.live(this, g, unpin)
        // the first game's notification is the service's own; any others sit beside it
        if (shown.isEmpty() || shown.first() == key) startInForeground(n, key.hashCode()) else getSystemService(NotificationManager::class.java).notify(key.hashCode(), n)
        if (shown.add(key) && shown.size == 1) getSystemService(NotificationManager::class.java).cancel(PLACEHOLDER_ID)
    }

    private fun cancel(key: String) { shown -= key; getSystemService(NotificationManager::class.java).cancel(key.hashCode()) }

    private fun placeholder() = android.app.Notification.Builder(this, Notify.LIVE).setSmallIcon(R.drawable.sym_scoreboard)
        .setContentTitle("Checking scores").setOngoing(true).setShowWhen(false).setLocalOnly(true).build()

    private fun startInForeground(n: android.app.Notification, id: Int = shown.firstOrNull()?.hashCode() ?: PLACEHOLDER_ID) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(id, n)
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val PIN = "pin"
        private const val UNPIN = "unpin"
        private const val AUTO = "auto"
        private const val PLACEHOLDER_ID = 7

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
