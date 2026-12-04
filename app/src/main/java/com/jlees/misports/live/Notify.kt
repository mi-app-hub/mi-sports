// mi. Sports' notifications: a channel for each kind (so each can be turned off on its own), how each looks, and asking
// for permission the first time an alert is switched on.
package com.jlees.misports.live

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.jlees.misports.Ask
import com.jlees.misports.MainActivity
import com.jlees.misports.R
import com.jlees.misports.SportsViewModel
import com.jlees.misports.sports.Game
import com.jlees.misports.sports.GameState
import com.jlees.misports.sports.Moment
import com.jlees.misports.sports.matchup
import com.jlees.misports.sports.scoreText
import com.jlees.misports.sports.statusWithDay

object Notify {
    const val LIVE = "live"
    const val MOMENTS = "moments"
    const val STARTING = "starting"
    const val FINALS = "finals"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        fun ch(id: String, name: String, desc: String, imp: Int) = NotificationChannel(id, name, imp).apply { description = desc; setShowBadge(false) }
        nm.createNotificationChannels(listOf(
            ch(LIVE, "Live games", "The live score of a game you pinned", NotificationManager.IMPORTANCE_LOW),
            ch(MOMENTS, "Big moments", "Scores and lead changes in the games of teams and players you follow", NotificationManager.IMPORTANCE_DEFAULT),
            ch(STARTING, "Game starting", "When teams and players you follow are about to play", NotificationManager.IMPORTANCE_DEFAULT),
            ch(FINALS, "Final scores", "Results of the teams and players you follow", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Opens the game's page in the app. */
    fun openGame(ctx: Context, g: Game): PendingIntent = PendingIntent.getActivity(
        ctx, g.id.hashCode(),
        Intent(ctx, MainActivity::class.java).setAction(MainActivity.OPEN_GAME).putExtra("league", g.league.name).putExtra("id", g.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * A game's ongoing notification. A two-sided game is drawn folded as just the logos and the score ([awayLogo]
     * "21 – 17" [homeLogo], the clock small at the end), and opened as a little score table: each side's logo, full
     * name over its record, a dot for the ball and its score on its own row, then the clock and what's happening (before
     * it starts: where to watch, the odds, where it's played). Left-aligned, as notifications read; the title and text
     * stay set for the lock screen, screen readers and anything that can't show the drawing.
     */
    fun live(ctx: Context, g: Game, unpin: PendingIntent, awayLogo: android.graphics.Bitmap? = null, homeLogo: android.graphics.Bitmap? = null, held: String? = null): android.app.Notification {
        // [held]: Score Delay has nothing old enough to show yet: the teams, with "Score in 4 min" in place of the score
        val status = held ?: statusWithDay(g, java.time.ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx), java.time.LocalDate.now())
            .let { if (g.state == GameState.PRE) "Starts $it" else it }
        val b = android.app.Notification.Builder(ctx, LIVE)
            // the league's sport (a football, a tennis ball), not a generic mark
            .setSmallIcon(com.jlees.misports.ui.common.SymbolRes[g.league.icon] ?: R.drawable.sym_scoreboard)
            .setContentTitle(if (held != null) matchup(g) else scoreText(g))
            .setContentText(if (held != null) held else listOfNotNull(status, g.situation).joinToString(" · "))
            .setSubText(g.league.short)
            .setContentIntent(openGame(ctx, g))
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setLocalOnly(true)
            .setCategory(android.app.Notification.CATEGORY_PROGRESS)
            .setGroup(LIVE_GROUP)
            .addAction(android.app.Notification.Action.Builder(null, "Unpin", unpin).build())
        val away = g.away; val home = g.home
        if (away != null && home != null) {
            val pre = g.state == GameState.PRE || held != null
            val G = android.view.View.GONE; val V = android.view.View.VISIBLE
            // folded: the logos and the score; a side without a logo shows its abbreviation instead
            val small = android.widget.RemoteViews(ctx.packageName, R.layout.notification_live).apply {
                // the logos stand for the teams here (no names folded), so TalkBack reads each team's name
                setContentDescription(R.id.away_logo, away.name); setContentDescription(R.id.home_logo, home.name)
                if (awayLogo != null) setImageViewBitmap(R.id.away_logo, awayLogo)
                else { setViewVisibility(R.id.away_logo, G); setTextViewText(R.id.away_name, away.abbrev.ifEmpty { away.short }); setViewVisibility(R.id.away_name, V) }
                if (homeLogo != null) setImageViewBitmap(R.id.home_logo, homeLogo)
                else { setViewVisibility(R.id.home_logo, G); setTextViewText(R.id.home_name, home.abbrev.ifEmpty { home.short }); setViewVisibility(R.id.home_name, V) }
                setTextViewText(R.id.score, if (pre) "vs" else "${away.score ?: "0"} – ${home.score ?: "0"}")
                setTextViewText(R.id.status, status)
            }
            // opened: each side's row (logo, name over record, the ball, score), the clock, and what's happening or,
            // before it starts, where to watch, the odds and where it's played
            val detail = when {
                held != null -> null
                g.state == GameState.LIVE -> g.situation
                pre -> listOfNotNull(g.tv?.let { "On $it" }, g.odds, g.venue).joinToString(" · ").ifEmpty { null }
                else -> g.title
            }
            val big = android.widget.RemoteViews(ctx.packageName, R.layout.notification_live_big).apply {
                if (awayLogo != null) setImageViewBitmap(R.id.away_logo, awayLogo) else setViewVisibility(R.id.away_logo, G)
                if (homeLogo != null) setImageViewBitmap(R.id.home_logo, homeLogo) else setViewVisibility(R.id.home_logo, G)
                setTextViewText(R.id.away_name, away.name)
                setTextViewText(R.id.home_name, home.name)
                if (away.record != null) setTextViewText(R.id.away_record, away.record) else setViewVisibility(R.id.away_record, G)
                if (home.record != null) setTextViewText(R.id.home_record, home.record) else setViewVisibility(R.id.home_record, G)
                if (held == null && g.state == GameState.LIVE && g.possession == away.id) setViewVisibility(R.id.away_ball, V)
                if (held == null && g.state == GameState.LIVE && g.possession == home.id) setViewVisibility(R.id.home_ball, V)
                setTextViewText(R.id.away_score, if (pre) "" else away.score ?: "0")
                setTextViewText(R.id.home_score, if (pre) "" else home.score ?: "0")
                setTextViewText(R.id.status, status)
                if (detail != null) setTextViewText(R.id.detail, detail) else setViewVisibility(R.id.detail, G)
            }
            b.setStyle(android.app.Notification.DecoratedCustomViewStyle())
                .setCustomContentView(small)
                .setCustomBigContentView(big)
        }
        return b.build()
    }

    /** The live games' group: several up at once fold into one entry in the shade, under [liveSummary]. */
    private const val LIVE_GROUP = "live_games"

    /** Over the live games when two or more are up: "3 games on", each score a line ("KC 21, BUF 17 · Q3 4:12"). */
    fun liveSummary(ctx: Context, games: List<Pair<Game, String?>>): android.app.Notification {
        val title = "${games.size} games on"
        val style = android.app.Notification.InboxStyle().setBigContentTitle(title)
        // (a game held back by Score Delay: its teams and when its score comes, never the score)
        fun line(g: Game, held: String?) = if (held != null) "${matchup(g, abbrev = true)} · $held" else "${scoreText(g)} · ${g.status}"
        games.forEach { (g, held) -> style.addLine(line(g, held)) }
        return android.app.Notification.Builder(ctx, LIVE)
            .setSmallIcon(R.drawable.sym_scoreboard)
            .setContentTitle(title)
            .setContentText(games.joinToString(" · ") { (g, held) -> if (held != null) matchup(g, abbrev = true) else scoreText(g) })
            .setStyle(style)
            .setGroup(LIVE_GROUP).setGroupSummary(true)
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setLocalOnly(true)
            .build()
    }

    /** A one-off alert (a moment, a start, a final). */
    fun post(ctx: Context, channel: String, g: Game, m: Moment, tag: String) {
        if (!allowed(ctx)) return
        val n = android.app.Notification.Builder(ctx, channel)
            // the league's sport, as the live notification shows it; a final score keeps the trophy
            .setSmallIcon(if (channel == FINALS) R.drawable.sym_emoji_events else com.jlees.misports.ui.common.SymbolRes[g.league.icon] ?: R.drawable.sym_scoreboard)
            .setContentTitle(m.title).setContentText(m.text).setSubText(g.league.short)
            .setContentIntent(openGame(ctx, g)).setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(tag, g.id.hashCode(), n)
    }
}

/**
 * Turning an alert on: asks for notifications (Android 13+) with mi.'s question first, then Android's prompt. With
 * [alarms] (the live score coming up by itself: Live Notification, Big Moments, a pin), then for Alarms & reminders
 * too (Android 12+): Android lets a closed app start the live score at kickoff only from an exact alarm. Final Scores
 * and Game Starting don't need it (the background check sends them). [onResult] says whether the alert can work.
 * Refused for good, Android's settings for the app open (the user just switched it on).
 */
@Composable
fun rememberAlertAsk(vm: SportsViewModel, alarms: Boolean = true): ((onResult: (Boolean) -> Unit) -> Unit) {
    val ctx = LocalContext.current
    // the switch waiting on Android's answer (kept across recompositions: the answer comes back to a later one)
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    // the Activity itself, not a cast of the context (a wrapped context isn't one, and the check below would be skipped)
    val activity = androidx.activity.compose.LocalActivity.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && activity != null && Build.VERSION.SDK_INT >= 33 && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
        pending[0]?.invoke(granted); pending[0] = null
        if (granted && alarms) offerExactAlarms(ctx, vm)
    }
    return remember(launcher, alarms) {
        { onResult ->
            if (Notify.allowed(ctx)) { onResult(true); if (alarms) offerExactAlarms(ctx, vm) }
            else vm.ask = Ask("Allow Notifications?", "mi. Sports needs to send notifications to tell you about the games you follow.", "Allow", cancel = "Not Now") {
                pending[0] = onResult; launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/**
 * On Android 12+ exact alarms are a setting (Alarms & reminders), and only from one may a closed app start the live
 * score at kickoff: offered when an alert that needs it is switched on.
 */
private fun offerExactAlarms(ctx: Context, vm: SportsViewModel) {
    if (Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) return
    vm.ask = Ask("Allow Alarms & Reminders?", "So the live score can come up by itself when a game starts while mi. Sports is closed. Without it, it comes up once you open the app.", "Allow", cancel = "Not Now") {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${ctx.packageName}"))) }
    }
}
