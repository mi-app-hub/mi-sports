// The user's settings (saved as settings.json) and the choices they offer. Each choice is an enum saved under a fixed
// text value (@SerialName), so settings load unchanged across versions; an unknown value falls back to the default
// (Store's Json has coerceInputValues).
package com.jlees.misports.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A choice shown in Settings: its label there. */
interface Choice { val label: String }

@Serializable enum class ThemeMode(override val label: String) : Choice {
    @SerialName("light") LIGHT("Light"), @SerialName("dark") DARK("Dark"), @SerialName("system") SYSTEM("System")
}

/** Look & Feel › App Icon: the home-screen icon on near-black or near-white (launcher/AppIcon.kt). */
@Serializable enum class AppIconStyle(override val label: String) : Choice {
    @SerialName("dark") DARK("Dark"), @SerialName("light") LIGHT("Light"),
}

/** Look & Feel › List Style: each game and row its own rounded card, or one table of rows. */
@Serializable enum class ListStyle(override val label: String) : Choice { @SerialName("cards") CARDS("Cards"), @SerialName("table") TABLE("Table") }

@Serializable enum class Spacing(override val label: String) : Choice {
    @SerialName("compact") COMPACT("Compact"), @SerialName("normal") NORMAL("Normal"), @SerialName("airy") AIRY("Airy")
}

/** The typeface for mi's own text: Google Sans Flex, its rounded variant, or the phone's own font. */
@Serializable enum class AppFont(override val label: String) : Choice {
    @SerialName("sans_flex") STANDARD("Standard"), @SerialName("rounded") ROUNDED("Rounded"), @SerialName("system") SYSTEM("System")
}

/** Downloads › Refresh: how often scores on screen update while a game is live. */
@Serializable enum class Refresh(override val label: String, val seconds: Int) : Choice {
    @SerialName("15") FAST("15s", 15), @SerialName("30") NORMAL("30s", 30), @SerialName("60") SLOW("60s", 60),
}

/** Where long text pans (Look & Feel › Pan Overflowed Text); everywhere else it ends in "…". */
@Serializable enum class PanArea(override val label: String, val icon: String) : Choice {
    @SerialName("settings") SETTINGS("Settings", "settings"),
    @SerialName("menu") MENU("Menu", "more_vert"),
    @SerialName("scores") SCORES("Scores", "scoreboard"),
    @SerialName("pages") PAGES("Teams and Games", "groups"),
}

@Serializable
data class Settings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Dark theme on true black (OLED screens): backgrounds black, cards a hair lighter. */
    val pureBlack: Boolean = false,
    /** mi. Sports' basketball orange by default, its icon's colour. */
    val accentColor: String = com.jlees.misports.logic.APP_COLOR,
    /** The home-screen icon: the trophy on near-black (as every mi. icon) or on near-white. */
    val appIcon: AppIconStyle = AppIconStyle.DARK,
    val hapticFeedback: Boolean = true,
    val cornerRadius: Int = 28, // 0 | 12 | 28
    val uiPadding: Spacing = Spacing.NORMAL,
    val listStyle: ListStyle = ListStyle.TABLE,
    /** Look & Feel › Pan Overflowed Text, and where: Settings and the menu to begin with. */
    val panLongText: Boolean = false,
    val panAreas: Set<PanArea> = setOf(PanArea.SETTINGS, PanArea.MENU),
    val fontScale: Float = 1f,
    val font: AppFont = AppFont.STANDARD,
    val showStatusBar: Boolean = true,
    val rotateScreen: Boolean = true,
    // ---- Scores
    /** Betting odds: a line under games still to come, and the full odds on a game's page. */
    val showOdds: Boolean = true,
    val refresh: Refresh = Refresh.FAST,
    // ---- Alerts (each off until switched on, and asked for permission then)
    /** Pin a game you're following: an ongoing notification with its live score, gone at the end. */
    val liveNotification: Boolean = false,
    val finalAlerts: Boolean = false,
    val startAlerts: Boolean = false,
    /** Every score and lead change in your teams' games, while they're on. */
    val bigMoments: Boolean = false,
    /**
     * Minutes scores are held back in notifications (Big Moments, Final Scores, the live notification), so they don't
     * spoil a stream that runs behind; 0: off. Settings › Alerts › Score Delay.
     */
    val scoreDelay: Int = 0,
    /** Delays of their own, overriding [scoreDelay]: minutes by `delayKey` (a team, player or league). */
    val scoreDelays: Map<String, Int> = emptyMap(),
    // ---- Downloads (everything mi. Sports fetches without being asked: each can be turned off)
    /** Checking your teams' games about every 15 minutes while mi. Sports is closed (for alerts and widgets), and the widgets redrawn on leaving. */
    val backgroundUpdates: Boolean = true,
    val wifiOnly: Boolean = false,
    /** Scores on screen fetched again by themselves (the Refresh setting's pace while live); off: once when shown, then on a pull or the refresh button. */
    val autoRefresh: Boolean = true,
    /** Team logos and player photos downloaded as they're shown; off: only those already kept, else initials. */
    val downloadImages: Boolean = true,
    /** Golf, racing, fight and tennis schedules fetched at launch (one small ask a day each), so search finds their tournaments. */
    val tournamentLists: Boolean = true,
    /** A look for a new version on GitHub, once a day at launch. */
    val updateChecks: Boolean = true,
    // ---- Gestures
    /** Holding the home Pill opens search. */
    val longPressSearch: Boolean = true,
    /** Pulling down at the top of a game's page refreshes it (the home timeline has its refresh button instead). */
    val pullToRefresh: Boolean = true,
    /** The walkthrough was shown (or skipped). */
    val walkthroughSeen: Boolean = false,
    /** Not a setting you see: the league chip the home page last showed (null: All; "mine": My Teams). */
    val lastChip: String? = null,
    /** Not a setting you see: when the automatic update check last found nothing new (ms); see update/Updates. */
    val lastUpdateCheck: Long = 0,
    /** Not a setting you see: the version code whose What's New was last shown (0: none yet). */
    val lastSeenVersion: Int = 0,
    /** Bumped when a default changes for existing installs; see [migrated]. */
    val settingsVersion: Int = SETTINGS_VERSION,
) {
    /** Load-time repair of values no screen could set (a hand-edited or damaged backup). */
    fun sanitized() = copy(
        cornerRadius = cornerRadius.takeIf { it in listOf(0, 12, 28) } ?: 28,
        fontScale = fontScale.coerceIn(0.8f, 1.2f),
        scoreDelay = scoreDelay.coerceIn(0, MAX_SCORE_DELAY),
        scoreDelays = scoreDelays.mapValues { it.value.coerceIn(0, MAX_SCORE_DELAY) },
    )
}

/**
 * A backup's settings, in place of [current], except what belongs to this phone: the chip it was showing, when it last
 * checked for updates and the last What's New it showed.
 */
fun Settings.importedOver(current: Settings) =
    copy(lastChip = current.lastChip, lastUpdateCheck = current.lastUpdateCheck, lastSeenVersion = current.lastSeenVersion).sanitized().migrated()

/** Whether long text pans in [area] (Pan Overflowed Text on, and that place picked). */
fun Settings.pans(area: PanArea) = panLongText && area in panAreas

/** The settings' version now; saved settings below it go through [migrated]. */
const val SETTINGS_VERSION = 1

/** The longest Score Delay, in minutes. */
const val MAX_SCORE_DELAY = 10

/** Defaults changed for existing installs, one step per version (none yet). */
fun Settings.migrated(): Settings = this
