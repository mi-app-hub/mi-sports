// Settings › Gestures: what holding the Pill does, and pulling down on a game.
package com.jlees.misports.ui.settings

import com.jlees.misports.SportsViewModel

fun gesturesSection(vm: SportsViewModel) = SettingsSection("gestures", "Gestures", "vibration", "How gestures work throughout mi. Sports", listOf(
    SettingsHeading("Home Pill"),
    SettingsRow("Long Press to Search", "pill hold long press search find") {
        SwitchItem("search", "Long Press to Search", "Hold the Pill to search teams and players", vm.settings.longPressSearch) { vm.updateSettings { copy(longPressSearch = it) } }
    },
    SettingsHeading("Games"),
    SettingsRow("Pull to Refresh", "pull down refresh reload update score game") {
        SwitchItem("refresh", "Pull to Refresh", "Pull down at the top of a game to refresh it", vm.settings.pullToRefresh) { vm.updateSettings { copy(pullToRefresh = it) } }
    },
))
