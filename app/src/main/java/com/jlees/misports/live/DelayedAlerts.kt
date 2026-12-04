// Alerts held back by Score Delay (Settings › Alerts), so a goal or a final score doesn't arrive before a stream that
// runs behind shows it. Each waits in a small saved queue ("pending_alerts", so closing the app loses none) and is posted
// once its time comes: by an alarm set for the soonest, or by the live notification's loop, which looks every minute
// while a game is on. Without a delay an alert is posted at once, as before.
package com.jlees.misports.live

import android.content.Context
import com.jlees.misports.sports.*
import kotlinx.serialization.Serializable

/** An alert waiting for its time ([due], ms): what [Notify.post] is given. */
@Serializable
data class PendingAlert(val due: Long, val channel: String, val tag: String, val game: Game, val title: String, val text: String)

object DelayedAlerts {
    private const val KEY = "pending_alerts"

    /** [m] about [g] on [channel], now, or [delayMinutes] from now. */
    fun post(ctx: Context, channel: String, g: Game, m: Moment, tag: String, delayMinutes: Int, now: Long = System.currentTimeMillis()) {
        if (delayMinutes <= 0) { Notify.post(ctx, channel, g, m, tag); return }
        add(ctx, PendingAlert(now + delayMinutes * 60_000L, channel, tag, g, m.title, m.text))
    }

    @Synchronized
    private fun add(ctx: Context, a: PendingAlert) {
        val store = SportsData.get(ctx).store
        store.putList(KEY, PendingAlert.serializer(), store.list(KEY, PendingAlert.serializer()) + a)
        schedule(ctx)
    }

    /** Posts every alert whose time has come, and sets the alarm for the next. */
    @Synchronized
    fun deliverDue(ctx: Context, now: Long = System.currentTimeMillis()) {
        val d = SportsData.get(ctx)
        val store = d.store
        val all = store.list(KEY, PendingAlert.serializer())
        if (all.isEmpty()) return
        val (due, waiting) = all.partition { it.due <= now }
        wanted(due, now, d.settings, d.follows.all).forEach { Notify.post(ctx, it.channel, it.game, Moment(MomentKind.SCORE, it.game.id, it.title, it.text), it.tag) }
        if (due.isNotEmpty()) store.putList(KEY, PendingAlert.serializer(), waiting)
        schedule(ctx)
    }

    /**
     * The due alerts still worth posting: their switch still on, their game still one of yours, and not long past their
     * time (the phone was asleep or off, an alarm was held back): a Big Moment within half an hour (a goal from an hour
     * ago is no news), a final score within a day (still news hours later, and Final Scores' alarm is an inexact one
     * Android may hold well past half an hour; a day, as the background check announces only yesterday's to tomorrow's).
     */
    private fun wanted(due: List<PendingAlert>, now: Long, s: com.jlees.misports.data.Settings, follows: Follows) = due.filter { a ->
        follows.mine(a.game) && when (a.channel) {
            Notify.MOMENTS -> s.bigMoments && now - a.due <= STALE_MS
            Notify.FINALS -> s.finalAlerts && now - a.due <= FINAL_STALE_MS
            else -> true
        }
    }

    /** How late a held-back Big Moment may still be posted. */
    private const val STALE_MS = 30 * 60_000L

    /** How late a held-back final score may still be posted. */
    private const val FINAL_STALE_MS = 24 * 3_600_000L

    /** The alarm for the soonest alert still waiting (none when the queue is empty). */
    private fun schedule(ctx: Context) {
        val next = SportsData.get(ctx).store.list(KEY, PendingAlert.serializer()).minOfOrNull { it.due } ?: return
        Alerts.alarm(ctx, Alerts.ACTION_DELIVER, next)
    }
}
