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
import com.jlees.misports.sports.scoreText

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

    /** A game's ongoing notification: the score as the title, the status under it. */
    fun live(ctx: Context, g: Game, unpin: PendingIntent): android.app.Notification =
        android.app.Notification.Builder(ctx, LIVE)
            .setSmallIcon(R.drawable.sym_scoreboard)
            .setContentTitle(scoreText(g))
            .setContentText(listOfNotNull(if (g.state == GameState.PRE) "Starts ${g.status}" else g.status, g.situation).joinToString(" · "))
            .setSubText(g.league.short)
            .setContentIntent(openGame(ctx, g))
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setLocalOnly(true)
            .setCategory(android.app.Notification.CATEGORY_PROGRESS)
            .addAction(android.app.Notification.Action.Builder(null, "Unpin", unpin).build())
            .build()

    /** A one-off alert (a moment, a start, a final). */
    fun post(ctx: Context, channel: String, g: Game, m: Moment, tag: String) {
        if (!allowed(ctx)) return
        val n = android.app.Notification.Builder(ctx, channel)
            .setSmallIcon(if (channel == FINALS) R.drawable.sym_emoji_events else R.drawable.sym_scoreboard)
            .setContentTitle(m.title).setContentText(m.text).setSubText(g.league.short)
            .setContentIntent(openGame(ctx, g)).setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(tag, g.id.hashCode(), n)
    }
}

/**
 * Turning an alert on: asks for notifications (Android 13+) with mi.'s question first, then Android's prompt; then, for
 * alerts that must be on time, for exact alarms (Android 12+, where they're a setting of their own). [onResult] says
 * whether the alert can work. Refused for good, Android's settings for the app open (the user just switched it on).
 */
@Composable
fun rememberAlertAsk(vm: SportsViewModel): ((onResult: (Boolean) -> Unit) -> Unit) {
    val ctx = LocalContext.current
    // the switch waiting on Android's answer (kept across recompositions: the answer comes back to a later one)
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    val activity = ctx as? android.app.Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && activity != null && Build.VERSION.SDK_INT >= 33 && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }
        pending[0]?.invoke(granted); pending[0] = null
        if (granted) offerExactAlarms(ctx, vm)
    }
    return remember(launcher) {
        { onResult ->
            if (Notify.allowed(ctx)) { onResult(true); offerExactAlarms(ctx, vm) }
            else vm.ask = Ask("Allow Notifications?", "mi. Sports needs to send notifications to tell you about the games you follow.", "Allow", cancel = "Not Now") {
                pending[0] = onResult; launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** On Android 12+ alarms on the minute are a setting: without it, alerts can come a few minutes late, so offer it once. */
private fun offerExactAlarms(ctx: Context, vm: SportsViewModel) {
    if (Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) return
    vm.ask = Ask("Allow Alarms?", "With alarms allowed, mi. Sports can pin a game and alert you the moment it starts. Without, alerts can come a few minutes late.", "Allow", cancel = "Not Now") {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${ctx.packageName}"))) }
    }
}
