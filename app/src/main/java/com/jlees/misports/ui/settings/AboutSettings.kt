// Settings › About: mi. Sports itself (its version and updates), then help (learning it, reaching out, the other mi.
// apps in one row), then the fine print (privacy, source, credits).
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
import com.jlees.misports.launcher.AppIconPreview

private const val SOURCE_URL = "https://github.com/$REPO"
private const val GUIDE_URL = "https://mi-app-hub.github.io/mi-sports/user"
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
    // GitHub issue forms with the version filled in (mi-brand §10 Feedback); nothing is sent until it's submitted there
    SettingsRow("Report a Bug", "feedback issue bug report problem crash broken github") {
        LinkItem("bug_report", "Report a Bug", "Tell us what isn't working, on GitHub", com.jlees.misports.logic.Feedback.bugReport(BuildConfig.VERSION_NAME))
    },
    SettingsRow("Suggest a Feature", "feedback feature request idea suggestion github") {
        LinkItem("star", "Suggest a Feature", "Share an idea for mi. Sports, on GitHub", com.jlees.misports.logic.Feedback.featureRequest(BuildConfig.VERSION_NAME))
    },
    // every other mi. app in mi-brand's family table, released or not, folded into one row (opened, each opens the app
    // if it's installed, else its docs site: an app not out yet has its page at the same address once it is)
    SettingsRow("More mi. Apps", "more mi apps other family " + FAMILY.joinToString(" ") { "${it.name} ${it.keywords}" }.lowercase()) { FamilyItem() },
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

/** Another mi. app: its launcher icon (`ic_family_<slug>.xml`, a copy of that app's), its name and one line, words to find it by. */
private class FamilyApp(val icon: Int, val name: String, val line: String, val slug: String, val keywords: String)

private val FAMILY = listOf(
    FamilyApp(com.jlees.misports.R.drawable.ic_family_browser, "mi. Browser", "A simple, private browser built around one Pill", "browser", "web internet"),
    FamilyApp(com.jlees.misports.R.drawable.ic_family_notes, "mi. Notes", "Notes in folders on one calm page", "notes", "writing"),
    FamilyApp(com.jlees.misports.R.drawable.ic_family_budget, "mi. Budget", "Your purchases, budgets and subscriptions, private on your phone", "budget", "money purchases"),
    FamilyApp(com.jlees.misports.R.drawable.ic_family_edits, "mi. Edits", "A simple, private video and audio editor", "edits", "video audio editor"),
    FamilyApp(com.jlees.misports.R.drawable.ic_family_weather, "mi. Weather", "Every detail of the weather where you are, all inside the app", "weather", "forecast"),
)

/**
 * More mi. Apps: one row naming them; opened, a row for each with its own launcher icon (its glyph in its colour on the
 * icon's near-black). A tap opens it if it's installed (its package is in the manifest's <queries>), else its website.
 */
@Composable
private fun FamilyItem() {
    val ctx = LocalContext.current
    ExpandItem("apps", "More mi. Apps", FAMILY.map { it.name.removePrefix("mi. ") }.let { n -> n.dropLast(1).joinToString(", ") + " and " + n.last() }, null) { _ ->
        FAMILY.forEach { app ->
            OptionRow(app.name, selected = false, leading = { AppIconPreview(app.icon, androidx.compose.ui.graphics.Color(0xFF0D0D0F), 36.dp) }, detail = app.line) {
                val open = ctx.packageManager.getLaunchIntentForPackage("com.jlees.mi${app.slug}")
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://mi-app-hub.github.io/mi-${app.slug}/"))
                runCatching { ctx.startActivity(open) }
            }
        }
    }
}
