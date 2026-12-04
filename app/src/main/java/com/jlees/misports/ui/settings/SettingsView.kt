// Settings: a main page (the sections, under headings) where the search Pill covers every setting, and one page per
// section (back arrow, no search). Each section is built in its own file (LookAndFeelSettings.kt, ScoresSettings.kt…);
// this file is the screen: the list, the headings over it, search and paging.
package com.jlees.misports.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.jlees.misports.BuildConfig
import com.jlees.misports.SportsViewModel
import com.jlees.misports.ui.common.*

@Composable
fun SettingsView(vm: SportsViewModel) {
    val ui = LocalUi.current
    val search = vm.settingsSearch
    val list = rememberLazyListState()
    LaunchedEffect(search) { list.scrollToItem(0) }

    val groups = listOf(scoresSection(vm), alertsSection(vm), downloadsSection(vm), lookAndFeelSection(vm), gesturesSection(vm), backupSection(vm), aboutSection(vm))
    // the main page's headings, each over its own block of sections (by id): a new section is added to one here. The
    // family's order (mi-brand §4a): the app's own heading first, then Appearance, Navigation, Saved, General
    val headings = listOf(
        "Sports" to listOf("scores", "alerts", "downloads"),
        "Appearance" to listOf("look"),
        "Navigation" to listOf("gestures"),
        "General" to listOf("data", "about"),
    ).map { (title, ids) -> title to ids.mapNotNull { id -> groups.firstOrNull { it.id == id } } }.filter { it.second.isNotEmpty() }

    val q = search.trim().lowercase()
    val visible = if (q.isEmpty()) emptyList() else groups.mapNotNull { g ->
        val placed = placeRows(g.rows).filter { !it.row.header }
        val hits = if (g.title.lowercase().contains(q)) placed
            else placed.filter { it.row.label.lowercase().contains(q) || it.row.keywords.contains(q) || it.heading?.lowercase()?.contains(q) == true }
        hits.takeIf { it.isNotEmpty() }?.let { g to it }
    }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Pair<String?, String>?>(null) } // a search result opened: (heading, label)
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var subPage by remember { mutableStateOf<SettingsSubPage?>(null) } // a full page opened from a row of the section
    // pages opened so far, by id: a page sliding away after Back is still drawn as itself
    val subPages = remember { mutableMapOf<String, SettingsSubPage>() }
    val nav: (SettingsSubPage) -> Unit = remember { { subPages[it.id] = it; subPage = it } }
    BackHandler(enabled = openId != null || subPage != null) { if (subPage != null) subPage = null else openId = null }
    val sheetBg = ui.cs.surfaceContainerLow

    @Composable
    fun Page(state: Pair<String?, String?>) {
        val (pageId, subId) = state
        val page = groups.firstOrNull { it.id == pageId }
        val sub = subId?.let { subPages[it] }
        if (sub != null) TopBarOver(sheetBg, bar = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { subPage = null }) { Sym("arrow_back", 24f, ui.cs.onSurface, label = "Back") }
                Sym(sub.icon, 22f, ui.cs.primary, Modifier.padding(start = 4.dp, end = 10.dp))
                Txt(sub.title, 22f, ui.cs.onSurface, ui.bold, maxLines = 1)
            }
        }) { top ->
            // no room kept for the Pill here: the page's list scrolls on behind it and leaves the room at its end
            CompositionLocalProvider(LocalSettingsNav provides nav) { Box(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = top)) { sub.content() } }
        } else if (page == null) TopBarOver(sheetBg, bar = {}) { top ->
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = sheetPillSpace())) {
                if (q.isEmpty()) {
                    headings.forEach { (title, sections) ->
                        item(key = "g:$title") { SectionHeader(null, title) }
                        itemsIndexed(sections, key = { _, g -> "s:${g.id}" }) { i, g ->
                            Box(Modifier.segment(i, sections.size)) { Item(g.icon, g.title, g.summary, onClick = { openId = g.id }, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) }) }
                        }
                    }
                } else {
                    if (visible.isEmpty()) item(key = "empty") { EmptyState("search", "No settings match \"$search\"", top = 60.dp) }
                    visible.forEach { (g, hits) ->
                        item(key = "h:${g.id}") { SectionHeader(g.icon, g.title) }
                        itemsIndexed(hits, key = { _, p -> p.key(g.id) }) { i, p ->
                            Box(Modifier.animateItem().segment(i, hits.size)) {
                                Item(g.icon, p.row.label, p.heading, onClick = { focusManager.clearFocus(); found = p.heading to p.row.label; openId = g.id }, trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) })
                            }
                        }
                    }
                }
                item(key = "footer") {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp), contentAlignment = Alignment.Center) {
                        Txt("mi. Sports v${BuildConfig.VERSION_NAME}", 12f, ui.cs.onSurfaceVariant, ui.regular, Modifier.graphicsLayer { alpha = 0.5f })
                    }
                }
            }
        } else TopBarOver(sheetBg, bar = {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openId = null }) { Sym("arrow_back", 24f, ui.cs.onSurface, label = "Back") }
                Sym(page.icon, 22f, ui.cs.primary, Modifier.padding(start = 4.dp, end = 10.dp))
                Txt(page.title, 22f, ui.cs.onSurface, ui.bold, maxLines = 1)
            }
        }) { top ->
            val pageList = rememberLazyListState()
            // opened from a search result: scroll to the setting and light it up for a moment
            val flash = remember { androidx.compose.animation.core.Animatable(0f) }
            val placed = placeRows(page.rows)
            val target = found?.let { (heading, label) -> placed.indexOfFirst { !it.row.header && it.heading == heading && it.row.label == label } }?.takeIf { it >= 0 }
            LaunchedEffect(page.id, target) {
                if (target == null) return@LaunchedEffect
                pageList.animateScrollToItem(target)
                flash.animateTo(1f, tween(250)); flash.animateTo(0f, tween(900, delayMillis = 400))
                found = null
            }
            LazyColumn(Modifier.fillMaxSize(), state = pageList, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = top, bottom = sheetPillSpace())) {
                itemsIndexed(placed, key = { _, p -> p.key(page.id) }) { i, p ->
                    if (p.row.header) SectionHeader(null, p.row.label)
                    else CompositionLocalProvider(LocalSettingsNav provides nav) {
                        Box(Modifier.segment(p.index, p.count).then(
                            if (i == target) Modifier.drawWithContent { drawContent(); drawRect(ui.cs.primary.copy(alpha = 0.18f * flash.value)) } else Modifier,
                        )) { p.row.content() }
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        // a section over the main page; swiping the search Pill right inside one goes up a level, following the finger
        // (a page opened from a section's row sits one level deeper: back from it returns to the section)
        val state = openId to subPage?.id
        val depth = (if (openId != null) 1 else 0) + (if (subPage != null) 1 else 0)
        SwipeBackStack(state, depth, canBack = depth > 0, below = if (subPage != null) openId to null else null to null,
            onBack = { if (subPage != null) subPage = null else openId = null }) { s, _ -> Page(s) }
        SheetSearchPill(search, { vm.settingsSearch = it; if (it.isNotEmpty()) { subPage = null; openId = null } })
    }
}
