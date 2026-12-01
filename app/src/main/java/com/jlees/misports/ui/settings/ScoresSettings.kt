// Settings › Scores (odds, how often live scores refresh) and Settings › Alerts (the live notification and the
// notifications about your teams, and the background check they need).
package com.jlees.misports.ui.settings

import androidx.compose.runtime.Composable
import com.jlees.misports.SportsViewModel
import com.jlees.misports.data.Settings
import com.jlees.misports.live.rememberAlertAsk

fun scoresSection(vm: SportsViewModel) = SettingsSection("scores", "Scores", "scoreboard", "How scores and odds appear", listOf(
    SettingsRow("Odds", "odds betting spread moneyline over under line gambling") {
        SwitchItem("percent", "Odds", "Show the betting line on games still to come", vm.settings.showOdds) { vm.updateSettings { copy(showOdds = it) } }
    },
    SettingsRow("Refresh", "refresh update live interval seconds often") {
        ChoiceItem("update", "Refresh", "How often live scores update while you watch", vm.settings.refresh) { vm.updateSettings { copy(refresh = it) } }
    },
))

fun alertsSection(vm: SportsViewModel) = SettingsSection("alerts", "Alerts", "notifications", "How mi. Sports tells you about what you follow", listOf(
    SettingsHeading("Teams and Players"),
    SettingsRow("Live Notification", "pin pinned ongoing notification live score") {
        AlertSwitch(vm, "push_pin", "Live Notification", "Their games pinned to your notifications with the live score", { liveNotification }) { copy(liveNotification = it) }
    },
    SettingsRow("Big Moments", "scores lead change touchdown goal alerts big moments") {
        AlertSwitch(vm, "notifications_active", "Big Moments", "Every score and lead change while they play", { bigMoments }) { copy(bigMoments = it) }
    },
    SettingsRow("Game Starting", "start starting soon reminder kickoff tipoff") {
        AlertSwitch(vm, "schedule", "Game Starting", "A heads-up 15 minutes before they play", { startAlerts }, alarms = false) { copy(startAlerts = it) }
    },
    SettingsRow("Final Scores", "final result end game alerts") {
        AlertSwitch(vm, "emoji_events", "Final Scores", "The result when they finish", { finalAlerts }, alarms = false) { copy(finalAlerts = it) }
    },
    SettingsHeading("Background"),
    SettingsRow("Background Updates", "background refresh widgets job battery") {
        SwitchItem("sync", "Background Updates", "Keep widgets up to date while mi. Sports is closed", vm.settings.backgroundUpdates) { vm.updateSettings { copy(backgroundUpdates = it) } }
    },
    SettingsRow("Wi-Fi Only", "wifi wi-fi mobile data cellular metered") {
        SwitchItem("wifi", "Wi-Fi Only", "Background updates wait for Wi-Fi", vm.settings.wifiOnly) { vm.updateSettings { copy(wifiOnly = it) } }
    },
))

/**
 * An alert's switch: turning it on asks for what it needs first (notifications; with [alarms], Alarms & reminders for
 * the live score to start by itself), and stays off if notifications are refused.
 */
@Composable
private fun AlertSwitch(vm: SportsViewModel, icon: String, title: String, subtitle: String, value: Settings.() -> Boolean, alarms: Boolean = true, set: Settings.(Boolean) -> Settings) {
    val ask = rememberAlertAsk(vm, alarms)
    SwitchItem(icon, title, subtitle, vm.settings.value()) { on ->
        if (!on) vm.updateSettings { set(false) } else ask { granted -> if (granted) vm.updateSettings { set(true) } }
    }
}
