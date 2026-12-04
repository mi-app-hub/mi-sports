// Watching what you follow while mi. Sports is closed, without a constant connection: a JobScheduler check (only while
// something uses it: an alert that's on, or a widget on the home screen with Background Updates on; every 15 minutes
// for alerts, else hourly; Wi-Fi Only when chosen) refreshes the scoreboards the widgets show, sends Final Scores and
// Game Starting, and sets alarms for your next game: its heads-up, and its start (which brings up the live
// notification), and the start of any game you pinned ahead of time.
package com.jlees.misports.live

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jlees.misports.data.Settings
import com.jlees.misports.sports.*
import com.jlees.misports.widgets.Widgets
import com.jlees.misports.widgets.widgetRecheck
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate

/** A game unpinned from the live notification ([key] "NFL:401…"), and when ([at], ms). */
@Serializable
data class Unpinned(val key: String, val at: Long)

/** A game pinned ahead of its start: the live notification comes up for it then. */
@Serializable
data class LaterPin(val league: League, val id: String, val start: Long)

object Alerts {
    private const val PERIODIC = 1
    private const val NOW = 2
    private const val EXPEDITED = 3
    private const val WIDGETS_SOON = 4
    /** When the background check last saved the scores (it saves at most every 10 minutes). */
    @Volatile private var scoresWritten = 0L

    /**
     * Sets the background check (and alarms) as the settings say. Cheap, and safe on the main thread: call whenever
     * they, what you follow, or the widgets change.
     */
    fun schedule(ctx: Context, s: Settings) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        val alertsOn = s.liveNotification || s.bigMoments || s.startAlerts || s.finalAlerts || !SportsData.get(ctx).follows.pins.isEmpty
        val widgets = s.backgroundUpdates && Widgets.anyPlaced(ctx)
        if (!alertsOn && !widgets) { js.cancel(PERIODIC); cancelAlarms(ctx); return }
        js.schedule(JobInfo.Builder(PERIODIC, ComponentName(ctx, CheckJob::class.java))
            // alerts need to be close to the minute; widgets are fine within the hour
            .setPeriodic(if (alertsOn) 15 * 60_000L else 60 * 60_000L, if (alertsOn) 5 * 60_000L else 20 * 60_000L)
            .setRequiredNetworkType(if (s.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true).build())
        if (!alertsOn) cancelAlarms(ctx)
    }

    /** A check as soon as there's a network (a widget just added, its refresh button). */
    fun checkSoon(ctx: Context) {
        ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(NOW, ComponentName(ctx, CheckJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(60_000).build())
    }

    /** A check at once, Doze or not (an expedited job, Android 12+): false when there's no such job or Android refused it. */
    fun checkExpedited(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(EXPEDITED, ComponentName(ctx, CheckJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)

    fun cancelAll(ctx: Context) { ctx.getSystemService(JobScheduler::class.java).cancelAll(); cancelAlarms(ctx) }

    // ---- the check

    /**
     * Fetches the days [checkDays] names for the leagues [checkLeagues] names (your teams' and players' for alerts; with
     * widgets, everything you follow and the leagues their scoreboards show), announces what's new, starts the live notification for one of your games under
     * way, and sets the next alarms. Off the main thread.
     */
    fun check(ctx: Context) {
        val d = SportsData.get(ctx)
        val s = d.settings
        val follows = d.follows.all
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val widgets = s.backgroundUpdates && Widgets.anyPlaced(ctx)
        val pins = d.follows.pins
        val boards = if (widgets) Widgets.scoreboardLeagues(ctx) else emptyList()
        val leagues = checkLeagues(follows, widgets, boards, pins)
        val mine = ArrayList<Game>()
        val onWidgets = ArrayList<Game>()
        val pinnedGames = ArrayList<Game>()
        for (l in leagues) {
            val yesterdayOn = d.scores[l, today.minusDays(1)]?.games?.any { it.state == GameState.LIVE } == true
            for (day in checkDays(today, yesterdayOn)) {
                val before = d.scores[l, day]
                val fresh = runCatching { ScoresStore.fetch(l, day) }.getOrNull() ?: continue
                d.scores.put(fresh)
                if (widgets) onWidgets += fresh.games.filter { follows.shows(it) || it.league in boards }
                pinnedGames += fresh.games.filter { pins.shows(it) }
                for (g in fresh.games.filter { follows.mine(it) }) {
                    mine += g
                    // (held back by Score Delay, when there's one: DelayedAlerts)
                    if (s.finalAlerts) moments(before?.games?.firstOrNull { it.id == g.id }, g, false)
                        .filter { it.kind == MomentKind.FINAL }
                        .forEach { m -> if (once(ctx, "final:${g.id}")) DelayedAlerts.post(ctx, Notify.FINALS, g, m, "final", scoreDelayFor(g, follows, s.scoreDelay, s.scoreDelays)) }
                }
            }
        }
        if (s.startAlerts) startingSoon(mine, follows, now, 20).forEach { g ->
            val at = clock(g.start, java.time.ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx))
            if (once(ctx, "start:${g.id}")) Notify.post(ctx, Notify.STARTING, g, Moment(MomentKind.STARTED, g.id, matchup(g), "Starts at $at"), "start")
        }
        // the live notification: for your games with Live Notification or Big Moments on, and for pinned things' games;
        // started again if it's running, else by its alarm set for now (liveStart: Android won't let this check start it)
        val live = (if (s.liveNotification || s.bigMoments) mine else emptyList()) + pinnedGames
        val start = liveStart(live, now, LiveService.running, unpinned(ctx))
        if (start.startNow) runCatching { LiveService.startAuto(ctx) }
        scheduleAlarms(ctx, s, mine.filter { it.state == GameState.PRE && it.start > now }.minOfOrNull { it.start }, start.alarmAt)
        // held-back alerts whose alarm was missed (DelayedAlerts)
        runCatching { DelayedAlerts.deliverDue(ctx) }
        // saved for the next launch at most every 10 minutes: while a widget's game is on this runs every minute, and the
        // file (every followed league's days around today) needn't be rewritten each time; the app saves it on leaving too
        if (now - scoresWritten >= 10 * 60_000L) { d.scores.saver.writeNow(); scoresWritten = now }
        SportsData.trimCaches(ctx)
        runCatching { com.jlees.misports.catalog.Catalog.store.save() }
        // the widgets drawn before the job ends (and before the next is booked below: booking a job under the ID that's
        // running stops it, and Android may then let the phone sleep before a redraw still going finishes)
        runCatching { Widgets.updateAll(ctx)?.get(30, java.util.concurrent.TimeUnit.SECONDS) }
        // widgets keep up with a game on now (every minute or so), and catch the next one starting, between the hourly checks
        val js = ctx.getSystemService(JobScheduler::class.java)
        val soon = if (widgets) widgetRecheck(onWidgets, now, ctx.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false) else null
        if (soon == null) js.cancel(WIDGETS_SOON)
        else js.schedule(JobInfo.Builder(WIDGETS_SOON, ComponentName(ctx, CheckJob::class.java)).setMinimumLatency(soon)
            .setRequiredNetworkType(if (s.wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY).build())
    }

    // ---- games pinned ahead of time

    /** Pins [g] for later: its live notification comes up 10 minutes before it starts. */
    fun pinLater(ctx: Context, g: Game) {
        val store = SportsData.get(ctx).store
        val pins = (store.list("later_pins", LaterPin.serializer()).filter { it.start > System.currentTimeMillis() } + LaterPin(g.league, g.id, g.start)).distinct()
        store.putList("later_pins", LaterPin.serializer(), pins)
        PinnedGames.post(later = pins.map { "${it.league.name}:${it.id}" }.toSet())
        alarm(ctx, ACTION_PINNED, pins.minOf { it.start } - 10 * 60_000)
    }

    /** Takes a game pinned for later ([key]) off the waiting list; the next one's alarm stays (or goes, with none). */
    fun unpinLater(ctx: Context, key: String) {
        val store = SportsData.get(ctx).store
        val pins = store.list("later_pins", LaterPin.serializer()).filter { "${it.league.name}:${it.id}" != key }
        store.putList("later_pins", LaterPin.serializer(), pins)
        PinnedGames.post(later = pins.map { "${it.league.name}:${it.id}" }.toSet())
        val next = pins.minOfOrNull { it.start }
        if (next != null) alarm(ctx, ACTION_PINNED, next - 10 * 60_000) else ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx, ACTION_PINNED))
    }

    /** Games unpinned from the live notification in the last day (unpinned.json): it doesn't bring them back. */
    fun unpinned(ctx: Context): Set<String> =
        keptUnpinned(SportsData.get(ctx).store.list("unpinned", Unpinned.serializer()), System.currentTimeMillis()) { it.at }.map { it.key }.toSet()

    /** Saves [key] as unpinned from the notification ([on]), or pinned again; the screen hears at once. Off the main thread. */
    @Synchronized
    fun setUnpinned(ctx: Context, key: String, on: Boolean) {
        val store = SportsData.get(ctx).store
        val now = System.currentTimeMillis()
        val kept = keptUnpinned(store.list("unpinned", Unpinned.serializer()), now) { it.at }.filter { it.key != key } + if (on) listOf(Unpinned(key, now)) else emptyList()
        store.putList("unpinned", Unpinned.serializer(), kept)
        PinnedGames.post(dismissed = kept.map { it.key }.toSet())
    }

    /** The games waiting for their start, for PinnedGames (at launch). Off the main thread. */
    fun laterPins(ctx: Context): Set<String> =
        SportsData.get(ctx).store.list("later_pins", LaterPin.serializer()).filter { it.start > System.currentTimeMillis() - 6 * 3_600_000 }.map { "${it.league.name}:${it.id}" }.toSet()

    /** The pins due now (starting within 15 minutes), taken off the waiting list; the next one's alarm is set. */
    fun duePins(ctx: Context): List<LaterPin> {
        val store = SportsData.get(ctx).store
        val now = System.currentTimeMillis()
        val (due, waiting) = store.list("later_pins", LaterPin.serializer()).partition { it.start - now < 15 * 60_000 }
        store.putList("later_pins", LaterPin.serializer(), waiting)
        PinnedGames.post(later = waiting.map { "${it.league.name}:${it.id}" }.toSet())
        waiting.minOfOrNull { it.start }?.let { alarm(ctx, ACTION_PINNED, it - 10 * 60_000) }
        return due.filter { now - it.start < 6 * 3_600_000 } // long gone (the phone was off): let them go
    }

    // ---- alarms: one for the next game's heads-up (15 minutes before), one for its start, one for pinned games

    /** [nextMine]: your next game (its heads-up); [nextLive]: the next game the live notification will show (its start). */
    private fun scheduleAlarms(ctx: Context, s: Settings, nextMine: Long?, nextLive: Long?) {
        cancelAlarms(ctx)
        if (s.startAlerts && nextMine != null) alarm(ctx, ACTION_SOON, nextMine - 15 * 60_000)
        if (nextLive != null) alarm(ctx, ACTION_START, nextLive)
    }

    internal fun alarm(ctx: Context, action: String, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx, action)
        val time = maxOf(at, System.currentTimeMillis() + 1_000)
        // on the minute where allowed (Android 12+ makes it a setting); otherwise as close as Android lets it be
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
    }

    private fun alarmIntent(ctx: Context, action: String) =
        PendingIntent.getBroadcast(ctx, action.hashCode(), Intent(ctx, AlarmReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun cancelAlarms(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        listOf(ACTION_SOON, ACTION_START).forEach { am.cancel(alarmIntent(ctx, it)) }
    }

    const val ACTION_SOON = "com.jlees.misports.SOON"
    const val ACTION_START = "com.jlees.misports.START"
    const val ACTION_PINNED = "com.jlees.misports.PINNED"
    /** Alerts held back by Score Delay whose time has come (DelayedAlerts). */
    const val ACTION_DELIVER = "com.jlees.misports.DELIVER"

    // ---- each alert once: the games already announced (newest 300 kept)

    @Synchronized
    fun once(ctx: Context, key: String): Boolean {
        val store = SportsData.get(ctx).store
        val sent = store.list("alerted", String.serializer())
        if (key in sent) return false
        store.putList("alerted", String.serializer(), (sent + key).takeLast(300))
        return true
    }
}

/** The background check: it does its work on another thread and returns at once (or Android calls the app stuck). */
class CheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread { runCatching { Alerts.check(applicationContext) }; jobFinished(params, false) }.start()
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}

/**
 * The alarms: a game's heads-up, its start (which starts the live notification; an exact alarm may start it from the
 * background), and games pinned ahead of time. Saved data is read on a thread of its own, never the main one; the
 * check that follows (alerts, the next alarms) is handed to an expedited job where Android has them.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val done = goAsync()
        Thread {
            runCatching {
                when (intent.action) {
                    Alerts.ACTION_DELIVER -> { DelayedAlerts.deliverDue(app); return@runCatching }
                    Alerts.ACTION_PINNED -> Alerts.duePins(app).forEach { LiveService.pinNow(app, it.league, it.id) }
                    Alerts.ACTION_START -> SportsData.get(app).let { d -> if (d.settings.liveNotification || d.settings.bigMoments || !d.follows.pins.isEmpty) LiveService.startAuto(app) }
                }
                // the check's fetches can outlast a broadcast's time on a slow network (Android then calls the app stuck):
                // it runs as an expedited job, at once even in Doze; where there's none (Android 11 and older, or Android
                // won't take one now), here as before
                if (intent.action != Alerts.ACTION_PINNED && !Alerts.checkExpedited(app)) Alerts.check(app)
            }
            done.finish()
        }.start()
    }
}

/** After a restart: the check and alarms again (jobs are persisted, alarms aren't). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = ctx.applicationContext
        val done = goAsync()
        Thread {
            runCatching {
                Alerts.schedule(app, SportsData.get(app).settings)
                // alerts Score Delay was holding back: their alarm went with the restart (posted if due, else set again)
                DelayedAlerts.deliverDue(app)
                // pins due now come up (where Android allows it from here); the next one's alarm is set again
                Alerts.duePins(app).forEach { LiveService.pinNow(app, it.league, it.id) }
            }
            done.finish()
        }.start()
    }
}
