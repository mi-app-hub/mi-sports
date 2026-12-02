// Settings › Downloads: everything mi. Sports fetches without being asked, each with its own switch. What's fetched
// because you opened or searched for it (a page, a search) isn't here: that's asked for by you.
package com.jlees.misports.ui.settings

import com.jlees.misports.SportsViewModel

fun downloadsSection(vm: SportsViewModel) = SettingsSection("downloads", "Downloads", "download", "How mi. Sports downloads on its own", listOf(
    SettingsHeading("While Open"),
    SettingsRow("Auto Refresh", "auto refresh update live scores automatic data download") {
        SwitchItem("refresh", "Auto Refresh", "Scores update by themselves while you watch", vm.settings.autoRefresh) { vm.updateSettings { copy(autoRefresh = it) } }
    },
    SettingsRow("Refresh", "refresh update live interval seconds often") {
        ChoiceItem("update", "Refresh", "How often live scores update", vm.settings.refresh) { vm.updateSettings { copy(refresh = it) } }
    },
    SettingsRow("Logos & Photos", "images logos photos headshots pictures data download") {
        SwitchItem("image", "Logos & Photos", "Team logos and player photos as they show", vm.settings.downloadImages) { vm.updateSettings { copy(downloadImages = it) } }
    },
    SettingsHeading("By Itself"),
    SettingsRow("Background Updates", "background refresh widgets job battery") {
        SwitchItem("sync", "Background Updates", "Keep widgets up to date, even while mi. Sports is closed", vm.settings.backgroundUpdates) { vm.updateSettings { copy(backgroundUpdates = it) } }
    },
    SettingsRow("Wi-Fi Only", "wifi wi-fi mobile data cellular metered") {
        SwitchItem("wifi", "Wi-Fi Only", "Background updates wait for Wi-Fi", vm.settings.wifiOnly) { vm.updateSettings { copy(wifiOnly = it) } }
    },
    SettingsRow("Tournament Lists", "tournaments schedules golf racing tennis fights calendar search download") {
        SwitchItem("emoji_events", "Tournament Lists", "Golf, racing, fight and tennis schedules, so search finds them", vm.settings.tournamentLists) { vm.updateSettings { copy(tournamentLists = it) } }
    },
    SettingsRow("Update Checks", "updates new version github check automatic") {
        SwitchItem("restart_alt", "Update Checks", "Look for a new version once a day", vm.settings.updateChecks) { vm.updateSettings { copy(updateChecks = it) } }
    },
))
