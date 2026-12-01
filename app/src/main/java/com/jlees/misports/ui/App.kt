// The one screen: the scores (home), and over them the sheets (pages about teams, games and players; Settings), menus,
// dialogs and notices.
package com.jlees.misports.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.jlees.misports.Page
import com.jlees.misports.Sheet
import com.jlees.misports.SportsViewModel
import com.jlees.misports.data.PanArea
import com.jlees.misports.data.pans
import com.jlees.misports.home.HomeScreen
import com.jlees.misports.home.MainBarButtons
import com.jlees.misports.onboarding.Walkthrough
import com.jlees.misports.pages.PagesView
import com.jlees.misports.pages.pageTitle
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.SettingsView
import com.jlees.misports.launcher.applyAppIcon
import kotlinx.coroutines.launch

@Composable
fun App(vm: SportsViewModel, activity: Activity) = MiTheme(vm.settings, activity) {
    val s = vm.settings
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val d = density.density
    val imeInsets = WindowInsets.ime
    val imeDp = { imeInsets.getBottom(density) / d }
    val statusDp = maxOf(WindowInsets.statusBars.getTop(density), WindowInsets.displayCutout.getTop(density)) / d
    val navDp = WindowInsets.navigationBars.getBottom(density) / d

    // the status bar takes the colour of what fills the top of the screen (a sheet, or the scores)
    val topColor = if (vm.sheet != Sheet.NONE) ui.cs.surfaceContainerLow else homeBackground()
    val darkIcons = topColor.luminance() > 0.5f
    LaunchedEffect(s.showStatusBar, ui.isDark, s.rotateScreen, darkIcons) {
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        ctl.isAppearanceLightStatusBars = darkIcons
        ctl.isAppearanceLightNavigationBars = !ui.isDark
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (s.showStatusBar) ctl.show(WindowInsetsCompat.Type.statusBars()) else ctl.hide(WindowInsetsCompat.Type.statusBars())
        activity.requestedOrientation = if (s.rotateScreen) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    // the home-screen icon follows App Icon (at launch too, so a restored backup's choice takes effect; it also puts the
    // Follow a Team shortcut under the entry that's on)
    LaunchedEffect(s.appIcon) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { applyAppIcon(activity, s.appIcon) } } }

    // ---- sheets slide in from their side, as their buttons and the Pill's swipes sit: what you follow from the left,
    // Settings and opened pages (a game, a team) from the right, the calendar and the +'s page up from the bottom.
    // sheetX is the offset in screen widths or heights (-1 left, 0 shown, 1 right or below).
    val sheetX = remember { Animatable(1f) }
    var sheetShown by remember { mutableStateOf(Sheet.NONE) }
    var side by remember { mutableFloatStateOf(1f) }
    var fromBottom by remember { mutableStateOf(false) }
    LaunchedEffect(vm.sheet) {
        // already shown: the Pill's swipe is pulling it in with the finger
        if (vm.sheet != Sheet.NONE && sheetShown != vm.sheet) {
            side = sideOf(vm); fromBottom = upFrom(vm)
            sheetShown = vm.sheet; sheetX.snapTo(side); sheetX.animateTo(0f, Motion.switcher)
        }
    }
    fun closeSheet(speed: Float? = null) = scope.launch {
        if (speed == null) sheetX.animateTo(side, Motion.exit(200)) else sheetX.animateTo(side, Motion.switcher, initialVelocity = side * speed)
        vm.sheet = Sheet.NONE; sheetShown = Sheet.NONE; vm.settingsSearch = ""; vm.sheetClosed()
    }
    // closed from inside (Back on the first page, the walkthrough row): it slides away as Back would
    LaunchedEffect(vm.sheet) { if (vm.sheet == Sheet.NONE && sheetShown != Sheet.NONE) closeSheet() }
    // a swipe on the home Pill pulls a sheet in with the finger ([p]: 0..1 open), then settles it open or shut
    val dragSheet: (Sheet, Float) -> Unit = { view, p ->
        if (sheetShown != view) {
            if (view == Sheet.PAGES) vm.open(Page.Following) else vm.sheet = view
            side = sideOf(vm); fromBottom = upFrom(vm); sheetShown = view
        }
        scope.launch { sheetX.snapTo(side * (1f - p)) }
    }
    val releaseSheet: (Boolean) -> Unit = { open -> if (open) scope.launch { sheetX.animateTo(0f, Motion.switcher) } else closeSheet(0f) }

    // Back closes the top layer first: a dialog (its own handler), then a page, then the sheet
    BackHandler(vm.sheet != Sheet.NONE) { if (vm.sheet == Sheet.PAGES && vm.pages.size > 1) vm.back() else closeSheet() }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.size(1.dp).focusable()) // focus sink: keeps Compose from handing focus to the search field
        CompositionLocalProvider(LocalPan provides s.pans(PanArea.SCORES)) { HomeScreen(vm, statusDp, navDp, imeDp, dragSheet, releaseSheet) }

        if (sheetShown != Sheet.NONE) Box(Modifier.fillMaxSize().zIndex(160f)) { CompositionLocalProvider(LocalPan provides s.pans(PanArea.SETTINGS)) {
            OverlaySheet(
                sheetX, statusDp, imeDp, { closeSheet() },
                // swiping its search Pill pushes it back out the way it came, with the finger
                backTowardEnd = side > 0, fromBottom = fromBottom,
                onBackDrag = { p -> scope.launch { sheetX.snapTo(side * p) } },
                onBackRelease = { close, speed -> if (close) closeSheet(speed) else scope.launch { sheetX.animateTo(0f, Motion.switcher) } },
                // its search Pill grows out of the home bar's Pill as it slides in, and back into it as it slides out
                morphFrom = { vm.barPill },
                morphContent = { MainBarButtons({}, {}, {}) },
                header = {
                    when {
                        sheetShown == Sheet.SETTINGS -> Txt("Settings", 28f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                        sheetShown == Sheet.CALENDAR -> Txt("Calendar", 28f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                        // a page further in: a back arrow and a smaller title, as Settings' sections have
                        vm.pages.size > 1 -> Row(Modifier.offset(x = (-16).dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { vm.back() }) { Sym("arrow_back", 24f, ui.cs.onSurface, label = "Back") }
                            Txt(vm.pages.last().let { pageTitle(vm, it) }, 22f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 4.dp), maxLines = 2)
                        }
                        else -> Txt(vm.pages.lastOrNull()?.let { pageTitle(vm, it) } ?: "", 28f, ui.cs.onSurface, ui.extrabold, maxLines = 2)
                    }
                },
            ) {
                when (sheetShown) {
                    Sheet.SETTINGS -> SettingsView(vm)
                    Sheet.PAGES -> CompositionLocalProvider(LocalListPan provides s.pans(PanArea.PAGES)) { PagesView(vm) }
                    Sheet.CALENDAR -> CompositionLocalProvider(LocalListPan provides s.pans(PanArea.SCORES)) { com.jlees.misports.home.CalendarView(vm) }
                    Sheet.NONE -> {}
                }
            }
        } }

        // pop-ups and notices pan as Settings does (the place they belong to is wherever they opened)
        CompositionLocalProvider(LocalPan provides s.pans(PanArea.SETTINGS)) {
            Dialogs(vm)
            com.jlees.misports.update.WhatsNewDialog(vm)
            UndoBar(Notices.current, onTimeout = { Notices.current = null }, Modifier.align(Alignment.BottomCenter).zIndex(400f).padding(bottom = (maxOf(navDp, 0f) + 92).dp).imePadding())
        }
        Walkthrough(vm)
    }
}

/**
 * The side a sheet comes in from (and leaves by), matching its button and swipe on the main bar: what you follow from
 * the left (the left edge button, a swipe right), Settings and opened pages from the right; the calendar and the +'s page
 * from below ([upFrom]).
 */
private fun sideOf(vm: SportsViewModel) = if (vm.sheet == Sheet.PAGES && vm.pages.firstOrNull() == Page.Following && !vm.pagesFromPlus) -1f else 1f

/** The calendar (the Pill's left button, a swipe up) and the +'s page come up from the bottom. */
private fun upFrom(vm: SportsViewModel) = vm.sheet == Sheet.CALENDAR || (vm.sheet == Sheet.PAGES && vm.pagesFromPlus)
