// The walkthrough's practice copy of mi. Sports, drawn with the app's own parts where they can stand alone (the game
// cards, the main bar's buttons, the swipe rows, Settings' rows): the home page, a sheet sliding in from its side (what
// you follow, the calendar, Settings) with its search Pill, and a game page that pulls down to refresh. Nothing here
// touches real data. Also the fingertip hint and the checklist line (mi-brand §3 "The walkthrough").
package com.jlees.misports.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jlees.misports.home.GameCard
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.Item
import com.jlees.misports.ui.settings.segment
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

/** The pages the main bar's Pill opens, and the side each comes in from (where the real ones do). */
internal enum class GuideSheet(val title: String, val side: Side) {
    FOLLOWING("Following", Side.LEFT), CALENDAR("Calendar", Side.BOTTOM), SETTINGS("Settings", Side.RIGHT);
    /** Where it comes in from: [dx], [dy] the way a swipe that brings it in goes (its sign on each axis), [open] and [back] the fingertip's moves. */
    enum class Side(val dx: Int, val dy: Int, val open: Move, val back: Move) {
        LEFT(1, 0, Move.RIGHT, Move.LEFT), RIGHT(-1, 0, Move.LEFT, Move.RIGHT), BOTTOM(0, -1, Move.UP, Move.DOWN)
    }
}

/** Which way the fingertip hint moves. */
internal enum class Move { HOLD, UP, DOWN, LEFT, RIGHT }

private fun logo(league: String, team: String) = "https://a.espncdn.com/i/teamlogos/$league/500/$team.png"
private val LAKERS = Team(League.NBA, "13", "Los Angeles Lakers", "Lakers", "LAL", logo("nba", "lal"))
private val CELTICS = Team(League.NBA, "2", "Boston Celtics", "Celtics", "BOS", logo("nba", "bos"))
private val CHIEFS = Team(League.NFL, "12", "Kansas City Chiefs", "Chiefs", "KC", logo("nfl", "kc"))
private val BILLS = Team(League.NFL, "2", "Buffalo Bills", "Bills", "BUF", logo("nfl", "buf"))
private val RANGERS = Team(League.NHL, "13", "New York Rangers", "Rangers", "NYR", logo("nhl", "nyr"))
private val BRUINS = Team(League.NHL, "1", "Boston Bruins", "Bruins", "BOS", logo("nhl", "bos"))

private fun side(t: Team, score: String? = null, home: Boolean = false, winner: Boolean = false) =
    Side(t.id, t.name, t.short, t.abbrev, t.logo, score, winner, home)

/** Today's games on the copy's scores: one on now (the one the tour opens), one over, one to come. */
internal fun guideGames(): List<Game> {
    val now = System.currentTimeMillis()
    return listOf(
        Game("guide_live", League.NBA, now - 5_400_000, GameState.LIVE, "Q3 4:12", sides = listOf(side(CELTICS, "84"), side(LAKERS, "88", home = true))),
        Game("guide_final", League.NHL, now - 10_800_000, GameState.FINAL, "Final", sides = listOf(side(BRUINS, "2"), side(RANGERS, "3", home = true, winner = true))),
        Game("guide_later", League.NFL, now + 7_200_000, GameState.PRE, "8:20 PM", sides = listOf(side(BILLS), side(CHIEFS, home = true))),
    )
}

/** The copy's home page: its header, chips and today's games (each card the app's own), [onGame] a tap on one. */
@Composable
internal fun GuideHome(games: List<Game>, onCard: (String, Rect) -> Unit, onGame: (Game) -> Unit) {
    val ui = LocalUi.current
    val topPad = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    Column(Modifier.fillMaxSize().padding(top = topPad)) {
        Column(Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 4.dp)) {
            Txt("Today", 30f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
            Txt("${games.size} games · Updated just now", 13f, ui.cs.onSurfaceVariant, ui.regular, lineHeight = 18f, maxLines = 1)
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All" to true, "NBA" to false, "NFL" to false, "NHL" to false).forEach { (name, on) -> com.jlees.misports.home.ChipButton(name, on) {} }
        }
        // today's rows on their rounded accent card, as the timeline draws them (todayBand's fill and corners)
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                .background(ui.cs.primary.copy(alpha = if (ui.isDark) 0.13f else 0.09f)).padding(vertical = 8.dp),
        ) {
            Txt("Today", 15f, ui.cs.primary, ui.extrabold, Modifier.padding(start = 16.dp, top = 6.dp, bottom = 4.dp))
            games.forEach { g ->
                GameCard(g, false, Follows(), Modifier.onGloballyPositioned { onCard(g.id, it.boundsInRoot()) }, featured = g.state == GameState.LIVE) { onGame(g) }
            }
        }
    }
}

/** A copy of [sheet], [p] of the way in from its side, with its search Pill (its swipe: [pillSwipe]) at the bottom. */
@Composable
internal fun GuideSheetView(sheet: GuideSheet, p: Float, onPill: (Rect) -> Unit, onRow: (Rect) -> Unit, onUnfollow: () -> Unit, pillSwipe: Modifier) {
    val ui = LocalUi.current
    val following = remember { mutableStateListOf(LAKERS, CHIEFS, RANGERS) }
    Box(
        Modifier.fillMaxSize().zIndex(6f)
            .graphicsLayer {
                translationX = -sheet.side.dx * size.width * (1f - p)
                translationY = -sheet.side.dy * size.height * (1f - p)
                shadowElevation = 8.dp.toPx()
            }
            .background(ui.cs.surfaceContainerLow).blockTouches().windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Column(Modifier.fillMaxWidth()) {
            SheetHeader(sheet.title)
            Column(Modifier.padding(horizontal = 20.dp)) {
                when (sheet) {
                    GuideSheet.FOLLOWING -> {
                        Txt("Teams", 14f, ui.cs.primary, ui.bold, Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp))
                        // the app's own swipe row: left unfollows (here the practice team just leaves the list)
                        following.forEachIndexed { i, t -> key(t.key) {
                            SwipeActionRow(onDelete = { following.remove(t); onUnfollow() }, Modifier.then(if (i == 0) Modifier.onGloballyPositioned { onRow(it.boundsInRoot()) } else Modifier), label = "Unfollow") {
                                Row(Modifier.fillMaxWidth().height(64.dp).background(ui.cs.surfaceContainerLow).padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Logo(t.logo, t.name, 36.dp)
                                    Column(Modifier.padding(start = 15.dp).weight(1f)) {
                                        Txt(t.short, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
                                        Txt(t.league.title, 13f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
                                    }
                                    Sym("star", 24f, ui.cs.primary)
                                }
                            }
                        } }
                    }
                    GuideSheet.CALENDAR -> GuideMonth()
                    GuideSheet.SETTINGS -> listOf(
                        Triple("scoreboard", "Scores", "How scores and odds appear"), Triple("notifications", "Alerts", "How mi. Sports tells you about what you follow"),
                        Triple("download", "Downloads", "How mi. Sports downloads on its own"), Triple("palette", "Look & Feel", "Colors, UI and haptics"),
                    ).forEachIndexed { i, (icon, title, sub) -> Box(Modifier.segment(i, 4)) { Item(icon, title, sub, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) }) } }
                }
            }
        }
        GuidePill("Search", Modifier.align(Alignment.BottomCenter), onPill, pillSwipe)
    }
}

/** A sheet's header: its title, and the tonal close button. */
@Composable
private fun SheetHeader(title: String, back: Boolean = false) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().padding(start = if (back) 12.dp else 24.dp, end = 12.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Sym("arrow_back", 24f, ui.cs.onSurface) }
        Txt(title, 28f, ui.cs.onSurface, ui.extrabold, Modifier.weight(1f).padding(start = if (back) 4.dp else 0.dp), maxLines = 1)
        Box(Modifier.size(48.dp).clip(CircleShape).background(ui.cs.secondaryContainer), contentAlignment = Alignment.Center) { Sym("close", 24f, ui.cs.onSecondaryContainer) }
    }
}

/** This month, the days with games you follow marked, today ringed in the accent (the calendar's own look, simplified). */
@Composable
private fun GuideMonth() {
    val ui = LocalUi.current
    val today = LocalDate.now()
    val first = today.withDayOfMonth(1)
    val lead = first.dayOfWeek.value % 7 // Sunday first
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Txt(today.month.getDisplayName(java.time.format.TextStyle.FULL, locale) + " ${today.year}", 18f, ui.cs.onSurface, ui.extrabold, Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp))
    Row(Modifier.fillMaxWidth()) { listOf("S", "M", "T", "W", "T", "F", "S").forEach { Txt(it, 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Center) } }
    val cells = List(lead) { 0 } + (1..first.lengthOfMonth()).toList()
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            (0 until 7).forEach { i ->
                val d = week.getOrNull(i) ?: 0
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (d > 0) {
                        val isToday = d == today.dayOfMonth
                        Box(Modifier.size(34.dp).clip(CircleShape).background(if (isToday) ui.cs.primaryContainer else Color.Transparent), contentAlignment = Alignment.Center) {
                            Txt("$d", 14f, if (isToday) ui.cs.onPrimaryContainer else ui.cs.onSurface, ui.semibold)
                        }
                        Box(Modifier.padding(top = 2.dp).size(5.dp).clip(CircleShape).background(if (d % 3 == 0 || isToday) ui.cs.primary else Color.Transparent))
                    }
                }
            }
        }
    }
}

/**
 * A copy of [g]'s page, [p] of the way in from the left (as a game opened from the scores comes in), its big score and
 * tabs; pulled down from the top ([pull], dp) its refresh spinner comes down with the finger, and spins while
 * [refreshing]. Its Pill (swipe: [pillSwipe]) and its content (swipe: [contentSwipe]) are where the real ones are.
 */
@Composable
internal fun GuideGame(g: Game, p: Float, pull: Float, refreshing: Boolean, onPill: (Rect) -> Unit, onContent: (Rect) -> Unit, contentSwipe: Modifier, pillSwipe: Modifier) {
    val ui = LocalUi.current
    val away = g.sides[0]; val home = g.sides[1]
    Box(
        Modifier.fillMaxSize().zIndex(5f).graphicsLayer { translationX = -size.width * (1f - p); shadowElevation = 8.dp.toPx() }
            .background(ui.cs.surfaceContainerLow).blockTouches().windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Column(Modifier.fillMaxSize()) {
            SheetHeader("Game", back = true)
            Column(Modifier.fillMaxWidth().weight(1f).onGloballyPositioned { onContent(it.boundsInRoot()) }.then(contentSwipe)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(away, home).forEachIndexed { i, s ->
                        if (i == 1) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Txt("${away.score} – ${home.score}", 34f, ui.cs.onSurface, ui.extrabold)
                            Box(Modifier.padding(top = 4.dp).clip(CircleShape).background(ui.cs.error).padding(horizontal = 8.dp, vertical = 2.dp)) { Txt("LIVE", 11f, ui.cs.onError, ui.bold) }
                            Txt(g.status, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 4.dp))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Logo(s.logo, s.name, 56.dp)
                            Txt(s.short, 14f, ui.cs.onSurface, ui.bold, Modifier.padding(top = 6.dp))
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Summary" to true, "Box Score" to false, "Plays" to false).forEach { (name, on) -> com.jlees.misports.home.ChipButton(name, on) {} }
                }
                listOf("Reaves makes 26-foot three point jumper", "Tatum makes driving layup", "James defensive rebound").forEach {
                    Txt(it, 15f, ui.cs.onSurface, ui.regular, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), maxLines = 1)
                }
            }
        }
        // the refresh spinner, coming down with the pull
        if (pull > 0f || refreshing) Box(
            Modifier.align(Alignment.TopCenter).padding(top = 72.dp).graphicsLayer { translationY = (if (refreshing) 64f else pull.coerceAtMost(96f)).dp.toPx() }
                .size(40.dp).shadow(4.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape).padding(8.dp),
        ) {
            if (refreshing) CircularProgressIndicator(Modifier.fillMaxSize(), strokeWidth = 3.dp)
            else CircularProgressIndicator({ (pull / 80f).coerceIn(0f, 1f) }, Modifier.fillMaxSize(), strokeWidth = 3.dp)
        }
        GuidePill("Search This Game", Modifier.align(Alignment.BottomCenter), onPill, pillSwipe)
    }
}

/** A sheet's search Pill, where the real one sits: the search field inside the darker outer area. */
@Composable
private fun GuidePill(text: String, modifier: Modifier, onPill: (Rect) -> Unit, swipe: Modifier) {
    val ui = LocalUi.current
    // rounded as the real one is (SheetSearchPill): fully at Round, twice the Corners radius below that
    val shape = RoundedCornerShape(if (ui.radius >= 20) 35.dp else (ui.radius * 2).dp)
    Box(
        modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp).height(70.dp)
            .onGloballyPositioned { onPill(it.boundsInRoot()) }.then(swipe)
            .shadow(10.dp, shape).clip(shape).background(ui.pillBar).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { GuideField(text) }
}

/** The copy's search field: the Pill's lighter field with the search symbol and [text]. */
@Composable
internal fun GuideField(text: String, modifier: Modifier = Modifier.fillMaxWidth()) {
    val ui = LocalUi.current
    Row(modifier.height(49.dp).background(ui.pillField, RoundedCornerShape((ui.radius * 1.5f).dp)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Sym("search", 24f, ui.cs.onSurfaceVariant, Modifier.padding(end = 12.dp))
        Txt(text, 16f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
    }
}

/** A translucent fingertip acting out [move] over [at], on a loop (1400 ms a pass). */
@Composable
internal fun FingerHint(move: Move, at: Rect) {
    val ui = LocalUi.current
    // with animations off, still half-way along its move (no loop of our own then), so it still shows where and which way
    val moving = if (animationsOff()) null else rememberInfiniteTransition("hint").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), "t")
    val size = 30.dp
    Box(
        // read as it draws (graphicsLayer), so the loop redraws the fingertip without recomposing anything
        Modifier.zIndex(10f).graphicsLayer {
            val t = moving?.value ?: 0.5f
            // (down starts above: a Pill at the bottom has little room below it)
            val (x, y) = when (move) { Move.HOLD -> 0f to 0f; Move.UP -> 0f to -110f * t; Move.DOWN -> 0f to -70f + 100f * t; Move.RIGHT -> 90f * t to 0f; Move.LEFT -> -90f * t to 0f }
            val half = size.toPx() / 2
            translationX = at.center.x - half + x.dp.toPx()
            translationY = at.center.y - half + y.dp.toPx()
            val s = if (move == Move.HOLD) 1f - 0.2f * (if (t < 0.7f) t / 0.7f else 1f) else 1f
            scaleX = s; scaleY = s
            alpha = if (move == Move.HOLD) 0.7f else 0.8f * sin(PI * t).toFloat()
        }.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)).border(2.dp, ui.cs.primary, CircleShape),
    )
}

/** One line of a step's checklist: an empty circle, then a check that pops once it's done. */
@Composable
internal fun Check(label: String, on: Boolean) {
    val ui = LocalUi.current
    val circle by animateColorAsState(if (on) ui.cs.primary else Color.Transparent, label = "check")
    val pop = popScale(on)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape).background(circle).border(2.dp, if (on) ui.cs.primary else ui.cs.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Sym("check", 16f, ui.cs.onPrimary) }
        Txt(label, 14f, if (on) ui.cs.onSurface else ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(start = 10.dp))
    }
}
