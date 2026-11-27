// The pages sheet: what you follow, the leagues, and pages about one league, team, player or game, stacked as you open
// them (Back, the back arrow or a swipe right on the Pill goes down a level). Its Pill searches the page it's on (a
// player, a team, a league: PageSearch.kt), or, elsewhere, ESPN for every team and player.
package com.jlees.misports.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GroupHeader
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import kotlinx.coroutines.launch
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.Item
import com.jlees.misports.ui.settings.SectionHeader
import com.jlees.misports.ui.settings.segment

/** A page's title in the sheet's header. */
fun pageTitle(vm: SportsViewModel, p: Page): String = when (p) {
    Page.Following -> "Following"
    Page.Leagues -> "Leagues"
    is Page.LeaguePage -> p.league.title
    is Page.TeamPage -> p.team.short.ifEmpty { p.team.name }
    is Page.PlayerPage -> p.name
    is Page.GamePage -> (vm.scores.boards.values.firstNotNullOfOrNull { b -> b.games.firstOrNull { it.id == p.id && it.league == p.league } } ?: p.seed)
        ?.let { g -> if (g.league.kind == Kind.TEAMS) matchup(g, abbrev = true) else g.title?.substringBefore(" · ") } ?: p.league.short
}

@Composable
fun PagesView(vm: SportsViewModel) {
    val page = vm.pages.lastOrNull() ?: return
    val depth = vm.pages.size
    val scope = rememberCoroutineScope()
    val sheetBg = LocalUi.current.cs.surfaceContainerLow
    // a swipe right on the Pill goes down a level, the page sliding away under the finger to show the one before
    // (from the first page, it closes the sheet as usual)
    val back = LocalSheetBack.current
    val slide = remember { androidx.compose.animation.core.Animatable(0f) }
    var backing by remember { mutableStateOf(false) }
    var instant by remember { mutableStateOf(false) }
    DisposableEffect(depth) {
        back?.inner = if (depth < 2) null else BackSwipe(
            drag = { p -> backing = true; scope.launch { slide.snapTo(p) } },
            release = { up, speed ->
                scope.launch {
                    if (up) { slide.animateTo(1f, Motion.switcher, initialVelocity = speed); instant = true; vm.back() }
                    else slide.animateTo(0f, tween(200))
                    backing = false; slide.snapTo(0f)
                }
            },
        )
        onDispose { back?.inner = null }
    }
    var lastDepth by remember { mutableIntStateOf(depth) }
    Box(Modifier.fillMaxSize()) {
        // searching: a player's, team's or league's page searches itself; the others, every team and player
        if (vm.pageSearch.isNotBlank()) {
            val q = vm.pageSearch.trim()
            when (page) {
                is Page.PlayerPage -> PlayerSearch(vm, page.league, page.id, q)
                is Page.TeamPage -> TeamSearch(vm, page.team, q)
                is Page.LeaguePage -> LeagueSearch(vm, page.league, q)
                else -> SearchResults(vm)
            }
        }
        else if (backing && depth > 1) Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = -size.width * 0.25f * (1f - slide.value) }) { PageContent(vm, vm.pages[depth - 2]) }
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = size.width * slide.value; shadowElevation = 8.dp.toPx() }.background(sheetBg)) { PageContent(vm, page) }
        } else AnimatedContent(
            page to depth, Modifier.fillMaxSize(), label = "page",
            transitionSpec = {
                val forward = targetState.second >= lastDepth
                lastDepth = targetState.second
                if (instant) { instant = false; return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None }
                (slideInHorizontally(tween(220)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(160))) togetherWith
                    (slideOutHorizontally(tween(220)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(120)))
            },
        ) { (p, _) -> PageContent(vm, p) }
        SheetSearchPill(vm.pageSearch, { vm.pageSearch = it; if (!searchesItself(page)) vm.search(it) }, placeholder = searchHint(page))
    }
}

@Composable
private fun PageContent(vm: SportsViewModel, p: Page) = when (p) {
    Page.Following -> Following(vm)
    Page.Leagues -> Leagues(vm)
    is Page.LeaguePage -> LeaguePage(vm, p.league)
    is Page.TeamPage -> TeamPage(vm, p.team)
    is Page.PlayerPage -> PlayerPage(vm, p.league, p.id)
    is Page.GamePage -> GamePage(vm, p.league, p.id, p.seed)
}

/**
 * A page's list: its rows 20 in from the sides (cards) or edge to edge (table), clear of the Pill at the end. Until
 * it's touched it stays at its top: parts that load at different times (a player's facts, then their numbers) arrive
 * above the placeholder, and the list would otherwise keep the placeholder in view and open partway down.
 */
@Composable
fun PageList(content: LazyListScope.() -> Unit) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(state) { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
    LaunchedEffect(state.layoutInfo.totalItemsCount) { if (!touched) state.scrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 4.dp, bottom = sheetPillSpace()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
        content = content,
    )
}

@Composable
private fun SearchResults(vm: SportsViewModel) = PageList {
    if (vm.found.isEmpty()) item(key = "none") { EmptyState("search", if (vm.pageSearch.trim().length < 2) "Keep Typing" else "No Matches") }
    items(vm.found, key = { it.key }) { f -> FoundRow(vm, f) }
}

/** A team in a list: logo, name, league; a star to follow or unfollow it. */
@Composable
fun TeamRow(vm: SportsViewModel, t: Team, detail: String = t.league.title, onClick: () -> Unit) =
    FollowRow(t.logo, t.name, detail, round = false, onClick = onClick) { FollowStar(vm.follows.isFollowed(t), t.name) { vm.toggleFollow(t) } }

/** Everything you follow: teams, players and leagues, each swiped away to unfollow (with Undo). */
@Composable
private fun Following(vm: SportsViewModel) {
    val ui = LocalUi.current
    val f = vm.follows
    PageList {
        if (f.all.isEmpty) item(key = "empty") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState("star", "Nothing Followed Yet")
                FilledTonalButton(onClick = { vm.open(Page.Leagues) }, Modifier.padding(top = 16.dp).height(48.dp)) { Txt("Follow Teams, Players or Leagues", 15f, ui.cs.onSecondaryContainer, ui.bold) }
            }
        }
        if (f.teams.isNotEmpty()) item(key = "h:teams") { GroupHeader("Teams") }
        items(f.teams, key = { it.key }) { t ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(t) }, modifier = Modifier.animateItem()) { TeamRow(vm, t) { vm.open(Page.TeamPage(t)) } }
        }
        if (f.players.isNotEmpty()) item(key = "h:players") { GroupHeader("Players") }
        items(f.players, key = { it.key }) { p ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(p) }, modifier = Modifier.animateItem()) {
                FollowRow(p.photo, p.name, listOfNotNull(p.teamName, p.league.short).joinToString(" · "), round = true, onClick = { vm.open(Page.PlayerPage(p.league, p.id, p.name)) }) {
                    FollowStar(true, p.name) { vm.toggleFollow(p) }
                }
            }
        }
        if (f.leagues.isNotEmpty()) item(key = "h:leagues") { GroupHeader("Leagues") }
        items(f.leagues, key = { "L:${it.name}" }) { l ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(l) }, modifier = Modifier.animateItem()) {
                Row(Modifier.fillMaxWidth().listRow().touchable { vm.open(Page.LeaguePage(l)) }.padding(start = 15.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RowIconTile { Sym(l.icon, 24f, ui.cs.onSurfaceVariant) }
                    Column(Modifier.weight(1f)) {
                        Txt(l.title, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
                        Txt("Every game", 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
                    }
                    FollowStar(true, l.title) { vm.toggleFollow(l) }
                }
            }
        }
        if (!f.all.isEmpty) item(key = "more") {
            Box(Modifier.listInset().padding(top = 12.dp)) { Box(Modifier.segment(0, 1)) { Item("add", "Follow More", null, onClick = { vm.open(Page.Leagues) }) } }
        }
    }
}

/** A team's, player's or search result's row: its picture, name and detail, and maybe a control at the end (a star). */
@Composable
fun FollowRow(image: String?, name: String, detail: String, round: Boolean, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().touchable(onClick = onClick).padding(start = 15.dp, end = if (trailing != null) 4.dp else 15.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(image, name, 44.dp, round = round)
        Column(Modifier.padding(start = 15.dp).weight(1f)) {
            ListRowPan { Txt(name, 16f, ui.cs.onSurface, ui.bold, maxLines = 1) }
            Txt(detail, 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/** The star that follows or unfollows; it pops when turned on. */
@Composable
fun FollowStar(followed: Boolean, name: String, onClick: () -> Unit) {
    val ui = LocalUi.current
    val pop = popScale(followed)
    androidx.compose.material3.IconButton(onClick = onClick) {
        Sym(if (followed) "star_fill" else "star", 24f, if (followed) ui.cs.primary else ui.cs.onSurfaceVariant,
            Modifier.graphicsLayer { scaleX = pop; scaleY = pop }, label = if (followed) "Unfollow $name" else "Follow $name")
    }
}

/** The leagues, by kind; each opens its teams and standings (or, for golf, racing, tennis and MMA, what's on). */
@Composable
private fun Leagues(vm: SportsViewModel) {
    val groups = listOf(
        "Pro" to listOf(League.NFL, League.NBA, League.MLB, League.NHL, League.WNBA),
        "College" to listOf(League.CFB, League.MCBB, League.WCBB),
        "Soccer" to listOf(League.EPL, League.MLS, League.LALIGA, League.BUNDESLIGA, League.SERIEA, League.UCL),
        "More" to listOf(League.F1, League.PGA, League.ATP, League.WTA, League.UFC),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = sheetPillSpace())) {
        groups.forEach { (title, leagues) ->
            item(key = "h:$title") { SectionHeader(null, title) }
            leagues.forEachIndexed { i, l ->
                item(key = l.name) {
                    val n = vm.follows.teams.count { it.league == l }
                    Box(Modifier.segment(i, leagues.size)) {
                        Item(l.icon, l.title, if (vm.follows.isFollowed(l)) "Following every game" else if (n == 0) null else if (n == 1) "1 team followed" else "$n teams followed",
                            onClick = { vm.open(Page.LeaguePage(l)) }, trailing = { Sym("chevron_right", 22f, LocalUi.current.cs.onSurfaceVariant) })
                    }
                }
            }
        }
    }
}

/** A team or player found by search: their logo or photo, name, and where they play. */
@Composable
fun FoundRow(vm: SportsViewModel, f: Found) = FollowRow(f.image, f.name, f.detail, round = f is Found.PlayerHit, onClick = { vm.open(f) })
