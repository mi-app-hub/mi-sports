// The gesture walkthrough: a hands-on tour over a light copy of mi. Sports itself, everything where it really is (as
// mi. Notes' and mi. Browser's): the scores with the main bar at the bottom; what you follow, the calendar and
// Settings coming in from their sides with their search Pills; the Pill turning into search; a game opening, pulling
// down to refresh and going back. It teaches only the gestures: the buttons explain themselves. Each step asks for the
// real gesture and the copy responds as the app does; a caption card says what to try and ticks it off as you do, the
// part to try lit up and a fingertip acting it out. Nothing real is touched: nothing is followed or unfollowed, no
// setting changes but the flag that it was seen. Shows once to everyone (Settings.walkthroughSeen), and again from
// Settings › About › Gesture Walkthrough. The copy's parts are in GuideParts.kt.
package com.jlees.misports.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.EdgeButton
import com.jlees.misports.home.MainBarButtons
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.homeBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One thing a step asks you to try: a line in the caption's checklist. [leaves]: going back out of the step's sheet. */
private enum class Task(val label: String, val leaves: Boolean = false) {
    UNFOLLOW("Swipe a team left to unfollow it"),
    LEAVE_FOLLOWING("Swipe the search Pill left to go back", leaves = true),
    LEAVE_CALENDAR("Swipe the search Pill down to go back", leaves = true),
    LEAVE_SETTINGS("Swipe the search Pill right to go back", leaves = true),
}

/** The tour. [inside]: the caption once the step's sheet is open. [chips]: what the step needs, ticked off as it's done. */
private enum class Step(val title: String, val text: String, val inside: String = "", val chips: List<Task> = emptyList(), val sheet: GuideSheet? = null) {
    FOLLOWING("What You Follow", "Swipe the Pill right for the teams, players and leagues you follow.",
        "Everything you follow is here. Swipe one left to unfollow it.", listOf(Task.UNFOLLOW, Task.LEAVE_FOLLOWING), GuideSheet.FOLLOWING),
    CALENDAR("Calendar", "Swipe the Pill up for the calendar.", "Every day with your games is marked: tap one to see it.", listOf(Task.LEAVE_CALENDAR), GuideSheet.CALENDAR),
    SETTINGS("Settings", "Swipe the Pill left for Settings.", "Every setting is here. Inside a section, swipe its Pill right to go up a level.",
        listOf(Task.LEAVE_SETTINGS), GuideSheet.SETTINGS),
    SEARCH("Search", "Hold the Pill to search teams, players and today's games."),
    OPEN("Open a Game", "Tap a game to open it."),
    REFRESH("Refresh a Game", "Pull down at the top of a game to refresh it."),
    BACK("Back to the Scores", "Swipe the game's Pill left to go back to the scores."),
    DONE("You're All Set", "That's every gesture. Enjoy mi. Sports."),
}

@Composable
fun Walkthrough(vm: SportsViewModel) {
    if (vm.settings.walkthroughSeen) return
    val ui = LocalUi.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val px = LocalDensity.current.density
    val screenW = LocalConfiguration.current.screenWidthDp.toFloat()
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()

    // holding the Pill to search, and pulling a game down, are only taught while they're on (Settings › Gestures)
    val steps = remember(vm.settings.longPressSearch, vm.settings.pullToRefresh) {
        Step.entries.filter { (it != Step.SEARCH || vm.settings.longPressSearch) && (it != Step.REFRESH || vm.settings.pullToRefresh) }
    }
    // the step kept across a rotation (as a place in the list: steps are an enum, saved by their place)
    var at by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    // read live (a delegate), so code that runs later (a timer, a gesture) sees the step as it is then
    val step by remember(steps) { derivedStateOf { steps[at.coerceIn(0, steps.lastIndex)] } }
    var stepDone by remember { mutableStateOf(false) }
    val lit = remember { mutableStateListOf<Task>() }
    fun finish() = vm.updateSettings { copy(walkthroughSeen = true) }
    fun advance() { if (at < steps.lastIndex) { at++; stepDone = false; lit.clear() } }
    fun complete() {
        if (stepDone) return
        stepDone = true; haptics?.tick()
        // on to the next step after a moment, unless Next has moved on meanwhile (by its place: live state)
        val done = at
        scope.launch { delay(900); if (at == done) advance() }
    }
    fun rowsDone() = step.chips.filterNot { it.leaves }.all { it in lit }
    fun light(t: Task) {
        if (t !in step.chips || t in lit) return
        lit += t; haptics?.tick()
        if (step.chips.all { it in lit }) complete()
    }
    BackHandler { finish() }

    // ---- the copy's state
    val games = remember { guideGames() }
    val live = games.first()
    val sheetP = remember { Animatable(0f) }   // the step's sheet: 0 away … 1 in place
    val open = remember { Animatable(0f) }     // the game's page: 0 away … 1 in place
    val search = remember { Animatable(0f) }   // the Pill turning into the search field
    var pull by remember { mutableFloatStateOf(0f) } // how far the game's been pulled down (dp)
    var refreshing by remember { mutableStateOf(false) }
    var sheetOpened by remember { mutableStateOf(false) }
    var barRect by remember { mutableStateOf<Rect?>(null) }
    var sheetPillRect by remember { mutableStateOf<Rect?>(null) }
    var rowRect by remember { mutableStateOf<Rect?>(null) }
    var gamePillRect by remember { mutableStateOf<Rect?>(null) }
    var gameTopRect by remember { mutableStateOf<Rect?>(null) }
    val cardRects = remember { mutableStateMapOf<String, Rect>() }
    LaunchedEffect(step) { sheetP.snapTo(0f); sheetOpened = false }
    // back after a rotation on a step inside the game: the game open, as Next leaves it
    LaunchedEffect(Unit) { if (step == Step.REFRESH || step == Step.BACK) open.snapTo(1f) }

    /** How far a swipe on the main bar's Pill pulls [s] in (0..1): right for the left one, left for the right, up for the bottom. */
    fun pullIn(s: GuideSheet, x: Float, y: Float) = s.side.dx * x / screenW + s.side.dy * y / screenH
    fun towardIn(s: GuideSheet, vx: Float, vy: Float) = (s.side.dx * vx + s.side.dy * vy) * px * 1000f // px/s

    Box(Modifier.fillMaxSize().zIndex(1000f).background(homeBackground()).blockTouches()) {
        // ---- the scores, as the app lays them out; a tap on the game on now opens it
        GuideHome(games, onCard = { id, r -> cardRects[id] = r }) { g ->
            if (step == Step.OPEN && g.id == live.id) scope.launch { open.animateTo(1f, Motion.switcher); complete() }
        }

        // ---- the main bar, where it always is: Following · ( Calendar  +  ⋮ ) · Settings
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp).widthIn(max = COMFORTABLE_WIDTH.dp),
            contentAlignment = Alignment.Center,
        ) {
            val s = search.value
            Box(Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = 1f - s }) { EdgeButton("star", "Following") {} }
            Box(
                Modifier.onGloballyPositioned { barRect = it.boundsInRoot() }
                    .pillLongPress(step == Step.SEARCH) {
                        scope.launch { search.animateTo(1f, Motion.noBounce()); complete(); delay(800); search.animateTo(0f, Motion.exit(200)) }
                    }
                    .panGesture(
                        enabled = step.sheet != null,
                        onMove = { x, y -> step.sheet?.let { sh -> scope.launch { sheetP.snapTo(pullIn(sh, x, y).coerceIn(0f, 1f)) } } },
                        onRelease = { x, y, vx, vy ->
                            val sh = step.sheet ?: return@panGesture
                            val p = pullIn(sh, x, y)
                            val go = p > 0.2f || (towardIn(sh, vx, vy) > 700f && p > 0.03f)
                            if (go) sheetOpened = true
                            scope.launch { sheetP.animateTo(if (go) 1f else 0f, Motion.switcher) }
                        },
                    )
                    .shadow(6.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape)
                    .then(if (s > 0f) Modifier.fillMaxWidth(lerp(0.6f, 1f, s)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                // its buttons explain themselves: the tour is for gestures
                if (s < 0.5f) Box(Modifier.graphicsLayer { alpha = 1f - s * 2f }) { MainBarButtons(onCalendar = {}, onFollow = {}, onMenu = {}) }
                else Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 10.dp).graphicsLayer { alpha = (s - 0.5f) * 2f }, contentAlignment = Alignment.Center) {
                    GuideField("Search teams and players")
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = 1f - s }) { EdgeButton("settings", "Settings") {} }
        }

        // ---- the game's page: pulled down, it refreshes; its Pill swiped left, it goes back to the scores
        if (open.value > 0f) GuideGame(
            live, open.value, pull, refreshing,
            onPill = { gamePillRect = it },
            onContent = { gameTopRect = Rect(it.left, it.top, it.right, it.top + 160 * px) },
            contentSwipe = Modifier.panGesture(
                enabled = step == Step.REFRESH && !refreshing,
                onMove = { x, y -> if (y > 0 && y > abs(x)) pull = y * 0.6f },
                onRelease = { _, _, _, _ ->
                    if (pull >= 80f) scope.launch { refreshing = true; pull = 0f; delay(900); refreshing = false; complete() } else pull = 0f
                },
            ),
            pillSwipe = Modifier.panGesture(
                enabled = step == Step.BACK,
                onMove = { x, _ -> scope.launch { open.snapTo((1f + x / screenW).coerceIn(0f, 1f)) } },
                onRelease = { x, _, vx, _ ->
                    val back = -x / screenW > 0.25f || -vx * px * 1000f > 500f
                    scope.launch { open.animateTo(if (back) 0f else 1f, if (back) Motion.exit(220) else Motion.switcher); if (back) complete() }
                },
            ),
        )

        // ---- the step's sheet, coming in from its side with the finger
        val sheet = step.sheet
        if (sheet != null && sheetP.value > 0f) GuideSheetView(
            sheet, sheetP.value, onPill = { sheetPillRect = it }, onRow = { rowRect = it }, onUnfollow = { light(Task.UNFOLLOW) },
            pillSwipe = Modifier.panGesture(
                enabled = true,
                onMove = { x, y -> if (rowsDone()) scope.launch { sheetP.snapTo((1f - pullIn(sheet, -x, -y)).coerceIn(0f, 1f)) } },
                onRelease = { x, y, vx, vy ->
                    if (!rowsDone()) return@panGesture
                    val back = pullIn(sheet, -x, -y) > 0.25f || towardIn(sheet, -vx, -vy) > 500f
                    scope.launch { sheetP.animateTo(if (back) 0f else 1f, Motion.switcher) }
                    if (back) step.chips.firstOrNull { it.leaves }?.let(::light)
                },
            ),
        )

        // ---- dim everything but what to try
        val sheetOpen = sheet != null && sheetP.value > 0f
        val spot = when {
            stepDone || step == Step.DONE -> null
            step == Step.OPEN -> cardRects[live.id]
            step == Step.BACK -> gamePillRect
            step == Step.REFRESH -> null
            sheetOpen -> null
            else -> barRect
        }
        val dim by animateFloatAsState(if (spot == null) 0f else 0.5f, label = "dim")
        Canvas(Modifier.fillMaxSize().zIndex(8f).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha = dim))
            spot?.let { r ->
                val pad = 8.dp.toPx()
                drawRoundRect(Color.Transparent, Offset(r.left - pad, r.top - pad), Size(r.width + pad * 2, r.height + pad * 2), CornerRadius(minOf(r.height / 2 + pad, 28.dp.toPx())), blendMode = BlendMode.Clear)
            }
        }

        // ---- the fingertip, acting out what to do next
        if (!stepDone && step != Step.DONE && !refreshing) {
            val hint: Pair<Rect?, Move> = when (step) {
                Step.SEARCH -> barRect to Move.HOLD
                Step.OPEN -> cardRects[live.id] to Move.HOLD
                Step.REFRESH -> gameTopRect to Move.DOWN
                Step.BACK -> gamePillRect to Move.LEFT
                else -> when {
                    sheet == null -> null to Move.HOLD
                    !sheetOpen -> barRect to sheet.side.open
                    !rowsDone() -> rowRect to Move.LEFT
                    else -> sheetPillRect to sheet.side.back
                }
            }
            hint.first?.let { FingerHint(hint.second, it) }
        }

        // ---- the caption: at the top, out of the Pill's way; down above the Pills while a sheet or the game is open
        // (so their headers stay in view), and while a game card or the end is what to look at
        val low = (sheetOpen && sheetP.value > 0.5f) || open.value > 0.5f || step == Step.OPEN || step == Step.DONE
        val bias by animateFloatAsState(if (low) 1f else -1f, spring(0.85f, 300f), label = "caption")
        Box(Modifier.fillMaxSize().zIndex(9f).windowInsetsPadding(WindowInsets.systemBars).padding(top = 8.dp, bottom = 96.dp)) {
            Column(
                Modifier.align(BiasAlignment(0f, bias)).padding(horizontal = 16.dp).widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxWidth()
                    .shadow(8.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(ui.cs.surfaceContainerHigh).padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        steps.forEach { s -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (steps.indexOf(s) <= steps.indexOf(step)) ui.cs.primary else ui.cs.outlineVariant)) }
                    }
                    if (step != Step.DONE) TextButton(onClick = ::finish, Modifier.padding(start = 8.dp)) { Txt("Skip", 15f, ui.cs.primary, ui.semibold) }
                }
                Txt(step.title, 22f, ui.cs.onSurface, ui.extrabold, Modifier.padding(top = 8.dp))
                Txt(if (sheetP.value >= 1f && step.inside.isNotEmpty()) step.inside else step.text, 15f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 4.dp), lineHeight = 22f)
                // a sheet's checklist shows once it's open; going back joins it once its row task is done
                val shown = when {
                    sheet == null -> step.chips
                    !sheetOpened -> emptyList()
                    else -> step.chips.filter { rowsDone() || !it.leaves }
                }
                if (shown.isNotEmpty()) Column(Modifier.padding(top = 12.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { shown.forEach { Check(it.label, it in lit) } }
                if (step == Step.DONE) Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    Button(onClick = ::finish) { Txt("Start Following", 15f, ui.cs.onPrimary, ui.semibold) }
                } else Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.animation.AnimatedVisibility(
                        stepDone,
                        enter = androidx.compose.animation.scaleIn(spring(0.5f, 500f), initialScale = 0.5f) + androidx.compose.animation.fadeIn(Motion.enter(150)),
                        exit = androidx.compose.animation.fadeOut(Motion.exit(100)),
                    ) { Row(verticalAlignment = Alignment.CenterVertically) { Sym("check", 20f, ui.cs.primary, Modifier.padding(end = 6.dp)); Txt("Nice!", 15f, ui.cs.primary, ui.semibold) } }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        // skipping a step leaves the copy where that step would have
                        scope.launch {
                            when (step) {
                                Step.OPEN -> open.snapTo(1f)
                                Step.REFRESH -> { pull = 0f; refreshing = false }
                                Step.BACK -> open.snapTo(0f)
                                else -> sheetP.snapTo(0f)
                            }
                            advance()
                        }
                    }) { Txt("Next", 15f, ui.cs.onSurfaceVariant, ui.semibold) }
                }
            }
        }
    }
}
