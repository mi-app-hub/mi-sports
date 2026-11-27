// Settings › About: mi. Sports itself (its version and updates), then help (learning it, then reaching out), then the
// fine print (privacy, source, credits).
package com.jlees.misports.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import com.jlees.misports.BuildConfig
import com.jlees.misports.SportsViewModel
import com.jlees.misports.Sheet
import com.jlees.misports.ui.common.*
import com.jlees.misports.update.REPO

private const val SOURCE_URL = "https://github.com/$REPO"
private const val GUIDE_URL = "https://mi-app-hub.github.io/mi-sports/user"
private const val NEW_ISSUE_URL = "$SOURCE_URL/issues/new"
private const val PRIVACY_URL = "https://mi-app-hub.github.io/mi-sports/privacy"

fun aboutSection(vm: SportsViewModel) = SettingsSection("about", "About", "info", "Updates, help, feedback, credits", listOf(
    SettingsHeading("mi. Sports"),
    SettingsRow("Check for Updates", "version update") {
        Item("restart_alt", "Check for Updates", "mi. Sports ${BuildConfig.VERSION_NAME}", onClick = { vm.updater.checkNow() })
    },
    SettingsHeading("Help & Feedback"),
    SettingsRow("Gesture Walkthrough", "help gestures intro tutorial tour guide") {
        Item("toolbar", "Gesture Walkthrough", "Try every swipe, step by step", onClick = { vm.sheet = Sheet.NONE; vm.updateSettings { copy(walkthroughSeen = false) } })
    },
    SettingsRow("User Guide", "help how to") { LinkItem("help", "User Guide", "Every gesture, tool and setting", GUIDE_URL) },
    SettingsRow("Report a Bug or Suggest a Feature", "feedback issue bug report feature request idea github problem") {
        LinkItem("bug_report", "Report a Bug or Suggest a Feature", "Open a new issue on GitHub", NEW_ISSUE_URL)
    },
    // every other mi. app in mi-brand's family table, released or not: each opens the app if it's installed, else its
    // docs site (an app not out yet has its page at the same address once it is)
    SettingsHeading("More mi. Apps"),
    SettingsRow("mi. Browser", "more mi apps other family browser web internet") { AppItem(com.jlees.misports.R.drawable.ic_family_browser, "mi. Browser", "A simple, private browser built around one Pill", "browser") },
    SettingsRow("mi. Notes", "more mi apps other family notes writing") { AppItem(com.jlees.misports.R.drawable.ic_family_notes, "mi. Notes", "Notes in folders on one calm page", "notes") },
    SettingsRow("mi. Budget", "more mi apps other family budget money purchases") { AppItem(com.jlees.misports.R.drawable.ic_family_budget, "mi. Budget", "Your purchases, budgets and subscriptions, private on your phone", "budget") },
    SettingsRow("mi. Edits", "more mi apps other family edits video audio editor") { AppItem(com.jlees.misports.R.drawable.ic_family_edits, "mi. Edits", "A simple, private video and audio editor", "edits") },
    SettingsRow("mi. Weather", "more mi apps other family weather forecast") { AppItem(com.jlees.misports.R.drawable.ic_family_weather, "mi. Weather", "Every detail of the weather where you are, all inside the app", "weather") },
    SettingsHeading("Legal & Credits"),
    SettingsRow("Privacy Policy", "privacy data collection policy network") { LinkItem("shield", "Privacy Policy", "mi. Sports collects no personal data", PRIVACY_URL) },
    SettingsRow("Source Code", "github open source") { LinkItem("code", "Source Code", "github.com/$REPO", SOURCE_URL) },
    SettingsRow("Data Sources", "espn mlb nhl openf1 jolpica ergast sleeper scores data source terms") { SourcesItem() },
    SettingsRow("Credits", "licenses open source attribution") { CreditsItem() },
))

/** A row that opens a page in the phone's browser. */
@Composable
private fun LinkItem(icon: String, title: String, subtitle: String, url: String) {
    val ctx = LocalContext.current
    Item(icon, title, subtitle, onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        trailing = { Sym("open_in_new", 20f, LocalUi.current.cs.onSurfaceVariant) })
}

@Composable
private fun CreditsItem() {
    val ui = LocalUi.current
    ExpandItem("info", "Credits", "Open-source projects mi. Sports is built with", null) { _ ->
        listOf(
            "Font" to "Google Sans Flex, SIL Open Font License",
            "Icons" to "Material Symbols, Apache License 2.0",
            "UI" to "Jetpack Compose & Material 3, Apache License 2.0",
            "Colors" to "MaterialKolor, MIT License",
        ).forEach { (what, who) ->
            Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 20.dp, top = 6.dp, bottom = 6.dp)) {
                Txt(what, 14f, ui.cs.onSurface, ui.semibold)
                Txt(who, 13f, ui.cs.onSurfaceVariant, ui.regular)
            }
        }
    }
}

/** Where the scores come from: each source, what it gives, and on whose terms (mi-brand: credit every source). */
@Composable
private fun SourcesItem() {
    val ui = LocalUi.current
    ExpandItem("public", "Data Sources", "Where scores, odds and stats come from", null) { _ ->
        listOf(
            "ESPN" to "Scores, odds, standings, teams, players and news, from ESPN's public site data. Not affiliated with or endorsed by ESPN.",
            "MLB Stats API" to "Live at-bats in baseball games. © MLB Advanced Media; for personal, non-commercial use.",
            "NHL API" to "Three stars and shots in hockey games, from the NHL's public data.",
            "OpenF1" to "Live race order in Formula 1, from openf1.org (CC BY-NC-SA 4.0). Not affiliated with Formula 1.",
            "Jolpica" to "Formula 1 standings, winners and race results since 1950, from api.jolpi.ca (the Ergast API's successor).",
            "Sleeper" to "NFL depth charts, injury details and fantasy points, from api.sleeper.app. Not affiliated with the NFL.",
        ).forEach { (what, who) ->
            Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 20.dp, top = 6.dp, bottom = 6.dp)) {
                Txt(what, 14f, ui.cs.onSurface, ui.semibold)
                Txt(who, 13f, ui.cs.onSurfaceVariant, ui.regular)
            }
        }
    }
}

/**
 * Another mi. app: its launcher icon (its glyph in its colour on the icon's near-black: that app's icon, the one place
 * another app's colour shows here), its name and one line. Tap: the app itself if it's installed, else its docs site.
 */
@Composable
private fun AppItem(icon: Int, name: String, line: String, slug: String) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().touchable {
            val open = ctx.packageManager.getLaunchIntentForPackage("com.jlees.mi$slug")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://mi-app-hub.github.io/mi-$slug/"))
            runCatching { ctx.startActivity(open) }
        }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(icon), null,
            Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(0xFF0D0D0F)).scale(1.5f),
        )
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
            Txt(name, 16f, ui.cs.onSurface, ui.semibold)
            Txt(line, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), lineHeight = 18f)
        }
        Sym("open_in_new", 20f, ui.cs.onSurfaceVariant)
    }
}
