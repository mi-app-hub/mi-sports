// The home page's main bar (the mi. standard): what you follow at the left edge, Settings at the right, and the Pill
// between them holding Calendar, + (follow something) and ⋮. Swiping the Pill sideways pulls in the page at that side,
// and up the calendar from the bottom; holding it widens it from its centre into the search field (teams, players,
// the day's games). ⋮ opens a panel growing from it.
package com.jlees.misports.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jlees.misports.Ask
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.Sheet
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.ChoiceItem
import com.jlees.misports.ui.settings.SwitchItem
import com.jlees.misports.data.pans
import com.jlees.misports.ui.settings.Item
import com.jlees.misports.ui.settings.SectionHeader
import com.jlees.misports.ui.settings.segment
import kotlin.math.abs

@Composable
fun BoxScope.HomePill(vm: SportsViewModel, navDp: Float, imeDp: () -> Float, dragSheet: (Sheet, Float) -> Unit, releaseSheet: (Boolean) -> Unit) {
    val ui = LocalUi.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val density = LocalDensity.current.density
    // searching: the Pill is the search field. Back from a page with a search still in it, it's still a field (but
    // the keyboard stays down until it's tapped)
    var searching by rememberSaveable { mutableStateOf(vm.query.isNotEmpty()) }
    var focusOnOpen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var swipeTo by remember { mutableStateOf<Sheet?>(null) } // the page a swipe is pulling in
    var swipeOpen by remember { mutableFloatStateOf(0f) }    // and how far (0..1)
    var dotsX by remember { mutableFloatStateOf(0f) }
    val screenW = LocalConfiguration.current.screenWidthDp.toFloat()
    @OptIn(ExperimentalLayoutApi::class) val keyboardUp = WindowInsets.isImeVisible
    LaunchedEffect(keyboardUp) { if (!keyboardUp && searching) focus.clearFocus() }
    // nothing matches the search: the field shakes its head
    val noMatch by remember { derivedStateOf { vm.query.trim().length >= 2 && vm.found.isEmpty() && vm.timeline().isEmpty() } }
    /** How far a swipe toward [to] has pulled its page in (0..1). */
    fun progress(to: Sheet, x: Float, y: Float) = when (to) {
        Sheet.PAGES -> x / screenW
        Sheet.CALENDAR -> -y / 220f
        else -> -x / screenW
    }.coerceIn(0f, 1f)
    val shake = shakeOffset(noMatch)

    fun search() { menu = false; focusOnOpen = true; searching = true; vm.searchOpened = true }
    fun endSearch() { vm.query = ""; vm.search(""); searching = false; focus.clearFocus() }
    BackHandler(enabled = searching) { endSearch() }
    BackHandler(enabled = menu) { menu = false }

    // ⋮'s panel: a tap outside closes it
    if (menu) Box(Modifier.fillMaxSize().blockTouches { menu = false })
    // it grows out of (and shrinks back into) the ⋮
    val panelW = minOf(screenW - 24f, COMFORTABLE_WIDTH.toFloat())
    val from = TransformOrigin(((dotsX - (screenW - panelW) / 2f) / panelW).coerceIn(0f, 1f), 1f)
    AnimatedVisibility(
        menu, Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(tween(120)) + scaleIn(Motion.noBounce(), initialScale = 0.85f, transformOrigin = from),
        exit = fadeOut(Motion.exit(100)) + scaleOut(Motion.exit(120), targetScale = 0.9f, transformOrigin = from),
    ) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = (navDp + 88).dp).widthIn(max = COMFORTABLE_WIDTH.dp).fillMaxWidth()
                .shadow(10.dp, RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                .background(ui.cs.surfaceContainerLow, RoundedCornerShape(ui.radius.coerceAtMost(28).dp))
                .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) { CompositionLocalProvider(LocalPan provides vm.settings.pans(com.jlees.misports.data.PanArea.MENU)) { HomeMenu(vm) { menu = false } } }
    }

    // the bar: 16 in from the sides, 12 above the navigation bar (above the keyboard while searching)
    Box(
        // on the keyboard only for its own search: another field's keyboard (a dialog's) leaves the bar where it is
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().paddingDp(bottom = { if (searching) maxOf(imeDp(), navDp) else navDp })
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp).widthIn(max = COMFORTABLE_WIDTH.dp),
        contentAlignment = Alignment.Center,
    ) {
        Slot(!searching, Modifier.align(Alignment.CenterStart), fadeIn() + scaleIn(), fadeOut() + scaleOut()) {
            EdgeButton("star", "Following") { menu = false; vm.open(Page.Following) }
        }
        // a Box rather than a Surface: its shape, shadow and colour sit outside the size animation, so the Pill stays
        // round at every width while it grows into the search field
        Box(
            Modifier.onGloballyPositioned { if (!searching) vm.barPill = it.boundsInWindow() }
                // (never once a swipe has begun pulling a page in)
                .pillLongPress(!searching && vm.settings.longPressSearch) { if (swipeTo == null && vm.sheet == Sheet.NONE) search() }
                // swipe sideways: the page at that side comes in with the finger (a swipe right, your teams from the
                // left; left, Settings from the right) and ticks where letting go opens it, as the browser's
                // main bar does. The Pill itself stays put
                .panGesture(
                    enabled = !searching && !menu,
                    onStart = { swipeTo = null; swipeOpen = 0f },
                    onMove = { x, y ->
                        // the first move decides: up, the calendar from the bottom (220dp of drag brings it all the way);
                        // sideways, the page at that side
                        if (swipeTo == null) swipeTo = if (abs(y) > abs(x)) { if (y < 0) Sheet.CALENDAR else return@panGesture } else if (x > 0) Sheet.PAGES else Sheet.SETTINGS
                        val p = progress(swipeTo!!, x, y)
                        if ((p >= OPEN_AT) != (swipeOpen >= OPEN_AT)) haptics?.tick()
                        swipeOpen = p
                        dragSheet(swipeTo!!, p)
                    },
                    onRelease = { x, y, vx, vy ->
                        swipeTo?.let { to ->
                            // where the finger let go (not the last move seen: a busy frame can drop moves); a flick
                            // toward the page opens it too, however short
                            val p = progress(to, x, y)
                            val toward = when (to) { Sheet.PAGES -> vx; Sheet.CALENDAR -> -vy; else -> -vx } * density * 1000f
                            releaseSheet(p >= OPEN_AT || (toward > FLICK_PX_PER_S && p > 0.03f))
                        }
                        swipeTo = null
                    },
                    onTap = null,
                )
                .semantics {
                    customActions = listOf(CustomAccessibilityAction("Search teams and players") { search(); true }) // the long press, for screen readers
                }
                .shadow(6.dp, CircleShape).background(ui.cs.surfaceContainerHigh, CircleShape)
                // grows from its middle: both edges move out to the field's width (and back), the buttons staying put
                .animateContentSize(Motion.noBounce(), alignment = Alignment.Center)
                .then(if (searching) Modifier.fillMaxWidth() else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Slot(searching, enter = PILL_IN, exit = PILL_OUT) {
                // a field reports "not focused" once as it appears, before it takes focus: only a loss after having it counts
                var hadFocus by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 10.dp).graphicsLayer { translationX = shake.dp.toPx() }, contentAlignment = Alignment.Center) {
                    SheetSearchField(
                        vm.query, { vm.query = it; vm.search(it) }, placeholder = "Search teams and players", autoFocus = focusOnOpen,
                        // let go of with nothing typed, the search ends; with a search in it, it stays to browse the results
                        onFocus = { if (it) hadFocus = true else if (hadFocus && vm.query.isBlank()) searching = false },
                        trailing = { IconButton(onClick = ::endSearch) { Sym("close", 22f, ui.cs.onSurfaceVariant, label = "Close search") } },
                    )
                }
            }
            Slot(!searching, enter = PILL_IN, exit = PILL_OUT) {
                MainBarButtons(
                    onCalendar = { menu = false; vm.sheet = Sheet.CALENDAR },
                    onFollow = { menu = false; vm.open(Page.Leagues, fromPlus = true) },
                    onMenu = { menu = !menu },
                    menuOpen = menu,
                    menuModifier = Modifier.onGloballyPositioned { dotsX = it.boundsInWindow().center.x / density },
                )
            }
        }
        Slot(!searching, Modifier.align(Alignment.CenterEnd), fadeIn() + scaleIn(), fadeOut() + scaleOut()) {
            EdgeButton("settings", "Settings") { menu = false; vm.sheet = Sheet.SETTINGS }
        }
    }
}

/** How far a page has to be pulled in for letting go to open it. */
private const val OPEN_AT = 0.2f
/** A release at least this fast toward the page opens it, however far it was pulled. */
private const val FLICK_PX_PER_S = 700f

/** A button outside the Pill at a side of the screen: icon only, straight on the background. */
@Composable
fun EdgeButton(icon: String, label: String, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, Modifier.size(52.dp).pressScale(press), interactionSource = press) { Sym(icon, 26f, LocalUi.current.cs.onSurface, label = label) }
}

/** The Pill's buttons: Calendar, + (follow something) and ⋮. Shared with the sheets' morph and the walkthrough's bar. */
@Composable
fun MainBarButtons(onCalendar: () -> Unit, onFollow: () -> Unit, onMenu: () -> Unit, menuOpen: Boolean = false, menuModifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val pressCal = remember { MutableInteractionSource() }
    val pressNew = remember { MutableInteractionSource() }
    val pressMenu = remember { MutableInteractionSource() }
    Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCalendar, Modifier.padding(horizontal = 4.dp).size(52.dp).pressScale(pressCal), interactionSource = pressCal) { Sym("calendar_month", 24f, ui.cs.onSurface, label = "Calendar") }
        FilledIconButton(
            onClick = onFollow, modifier = Modifier.size(56.dp).pressScale(pressNew), interactionSource = pressNew,
            // shaped by the Corners setting, as everything rounded is: a circle at Round, a rounded square at Soft
            shape = androidx.compose.foundation.shape.RoundedCornerShape(ui.radius.dp),
            // the main action in the accent itself (mainAction: the seed as picked), so it stands out in every theme
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = ui.mainAction, contentColor = ui.onMainAction),
        ) { Sym("add", 30f, ui.onMainAction, label = "Follow") }
        IconButton(onClick = onMenu, menuModifier.padding(horizontal = 4.dp).size(52.dp).pressScale(pressMenu), interactionSource = pressMenu) {
            Sym(if (menuOpen) "close" else "more_vert", 24f, ui.cs.onSurface, label = if (menuOpen) "Close menu" else "Menu")
        }
    }
}

/** ⋮'s panel, built as Settings is: rows with a tonal icon circle, in rounded blocks under headings. */
@Composable
private fun ColumnScope.HomeMenu(vm: SportsViewModel, close: () -> Unit) {
    val s = vm.settings
    SectionHeader(null, "Scores")
    Box(Modifier.segment(0, 3)) { Item("refresh", "Refresh Now", null, onClick = { close(); vm.pullRefresh() }) }
    Box(Modifier.segment(1, 3)) { Item("today", "Go to Today", null, onClick = { close(); vm.goToday() }) }
    Box(Modifier.segment(2, 3)) { Item("calendar_month", "Calendar", null, onClick = { close(); vm.sheet = Sheet.CALENDAR }) }
    SectionHeader(null, "Browse")
    Box(Modifier.segment(0, 2)) { Item("star", "Following", null, onClick = { close(); vm.open(Page.Following) }) }
    Box(Modifier.segment(1, 2)) { Item("leaderboard", "Leagues & Standings", null, onClick = { close(); vm.open(Page.Leagues, fromPlus = true) }) }
    SectionHeader(null, "View")
    Box(Modifier.segment(0, 2)) { SwitchItem("percent", "Odds", null, s.showOdds) { vm.updateSettings { copy(showOdds = it) } } }
    Box(Modifier.segment(1, 2)) { ChoiceItem("update", "Refresh", null, s.refresh) { vm.updateSettings { copy(refresh = it) } } }
}

/** A plain AnimatedVisibility, called from here (inside a Column, the Column-only overload would be picked). */
@Composable
private fun Slot(visible: Boolean, modifier: Modifier = Modifier, enter: EnterTransition, exit: ExitTransition, content: @Composable () -> Unit) =
    AnimatedVisibility(visible, modifier, enter = enter, exit = exit) { content() }

// the Pill's buttons and its search field, fading as the other takes over: a quick fade out as the field fills the
// Pill's width, and the Pill shrinks back only once it has gone
private val PILL_IN = fadeIn(tween(200, delayMillis = 60))
private val PILL_OUT = fadeOut(tween(90))
