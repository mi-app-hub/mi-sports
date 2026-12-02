// The pages sheet: what you follow, the leagues, and pages about one league, team, player or game, stacked as you open
// them (Back, the back arrow or a swipe right on the Pill goes down a level). Its Pill searches only the page it's on
// (PageSearch.kt); searching everything is the home Pill's.
package com.jlees.misports.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.Item
import com.jlees.misports.ui.settings.SectionHeader
import com.jlees.misports.ui.settings.segment

/** A page's title in the sheet's header. */
fun pageTitle(vm: SportsViewModel, p: Page): String = when (p) {
    Page.Following -> "Following"
    Page.Leagues -> "Leagues"
    Page.Search -> "Search"
    // what kind of page it is: the name is big in the page's own header (and in its slim bar once that folds), so the
    // title doesn't repeat it (the user's call). A game keeps its matchup
    is Page.LeaguePage -> "League"
    is Page.TeamPage -> "Team"
    is Page.PlayerPage -> "Player"
    is Page.TournamentPage -> "Tournament"
    // the game as a list has it, else as its own page loaded it (one opened from a game log or a notification has no
    // list behind it); the league's name only until then
    is Page.GamePage -> (vm.scores.boards.values.firstNotNullOfOrNull { b -> b.games.firstOrNull { it.id == p.id && it.league == p.league } } ?: p.seed)
        ?.let(::gameTitle) ?: vm.gameTitles[p.league.name + ":" + p.id] ?: p.league.short
}

/** A game's page title: a team game by its sides' abbreviations ("KC at BUF", the full names are on the page), else its event. */
internal fun gameTitle(g: Game): String? = if (g.league.kind == Kind.TEAMS) matchup(g, abbrev = true) else g.title?.substringBefore(" · ")

@Composable
fun PagesView(vm: SportsViewModel) {
    val page = vm.pages.lastOrNull() ?: return
    val depth = vm.pages.size
    // every page in the stack keeps its state (where it was scrolled, its tab, its folded header) while it's there, so
    // going back finds it as it was left; a page taken off the stack takes its state with it
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun stateKey(level: Int) = "$level:${vm.pages.getOrNull(level - 1)}"
    val kept = remember { mutableSetOf<String>() }
    val live = (1..depth).map(::stateKey).toSet()
    LaunchedEffect(live) { (kept - live).forEach(holder::removeState); kept.retainAll(live) }
    Box(Modifier.fillMaxSize()) {
        // a swipe right on the Pill goes down a level, the page sliding away under the finger to show the one before
        // (from the first page, it closes the sheet as usual)
        SwipeBackStack(page, depth, canBack = depth > 1, below = vm.pages.getOrElse(depth - 2) { page }, onBack = vm::back) { p, level ->
            val key = "$level:$p"
            kept += key
            // each page's own search text: the top one's in the Pill, those under it kept for when you come back
            val q = (if (level == depth) vm.pageSearch else vm.belowQueries.getOrNull(level - 1).orEmpty()).trim()
            holder.SaveableStateProvider(key) { PageOrSearch(vm, p, q) }
        }
        SheetSearchPill(vm.pageSearch, { vm.pageSearch = it }, placeholder = searchHint(page), autoFocus = vm.pageTyping && page == Page.Search)
    }
}

/** [p], or while its search has text ([q]), what it found: a player's, team's or league's page searches itself; the others, everything. */
@Composable
private fun PageOrSearch(vm: SportsViewModel, p: Page, q: String) {
    if (q.isEmpty()) PageContent(vm, p)
    else when (p) {
                is Page.PlayerPage -> PlayerSearch(vm, p.league, p.id, q)
                is Page.TeamPage -> TeamSearch(vm, p.team, q)
                is Page.LeaguePage -> LeagueSearch(vm, p.league, q)
                is Page.GamePage -> GameSearch(vm, p.league, p.id, p.seed, q)
                is Page.TournamentPage -> TournamentSearch(vm, p.ref, q)
                Page.Following -> FollowingSearch(vm, q)
                Page.Leagues -> LeaguesSearch(vm, q)
                Page.Search -> EverythingSearch(vm, q)
    }
}

@Composable
private fun PageContent(vm: SportsViewModel, p: Page) = when (p) {
    Page.Following -> Following(vm)
    // before anything's typed, the leagues to browse
    Page.Leagues, Page.Search -> Leagues(vm)
    is Page.LeaguePage -> LeaguePage(vm, p.league)
    is Page.TeamPage -> TeamPage(vm, p.team)
    is Page.PlayerPage -> PlayerPage(vm, p.league, p.id)
    is Page.GamePage -> GamePage(vm, p.league, p.id, p.seed)
    is Page.TournamentPage -> TournamentPage(vm, p.ref)
}

/**
 * A page's list: its rows 20 in from the sides (cards) or edge to edge (table), clear of the Pill at the end. Until
 * it's touched it stays at its top: parts that load at different times (a player's facts, then their numbers) arrive
 * above the placeholder, and the list would otherwise keep the placeholder in view and open partway down. [state]:
 * given when something else scrolls it too (a game's score drags its list).
 */
@Composable
fun PageList(state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    // kept with the page (rememberSaveable): back on a page you'd scrolled, it isn't sent to the top as its parts load
    var touched by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
    // read in a flow, not in composition: layoutInfo changes on every scroll frame
    LaunchedEffect(state) { snapshotFlow { state.layoutInfo.totalItemsCount }.collect { if (!touched) state.scrollToItem(0) } }
    LazyColumn(
        Modifier.fillMaxSize().dismissKeyboardOnTap(), state,
        contentPadding = PaddingValues(start = listSides(), end = listSides(), top = 4.dp, bottom = sheetPillSpace()),
        verticalArrangement = Arrangement.spacedBy(listGap().dp),
        content = content,
    )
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
        if (f.all.isEmpty) item(key = "empty") { NothingFollowed { vm.searchAll(fromPlus = false) } }
        if (f.teams.isNotEmpty()) item(key = "h:teams") { GroupHeader("Teams") }
        items(f.teams, key = { it.key }) { t ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(t) }, modifier = Modifier.animateItem()) { TeamRow(vm, t) { vm.open(Page.TeamPage(t)) } }
        }
        if (f.players.isNotEmpty()) item(key = "h:players") { GroupHeader("Players") }
        items(f.players, key = { it.key }) { p ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(p) }, modifier = Modifier.animateItem()) { PlayerRow(vm, p) }
        }
        if (f.leagues.isNotEmpty()) item(key = "h:leagues") { GroupHeader("Leagues") }
        items(f.leagues, key = { "L:${it.name}" }) { l ->
            SwipeActionRow(label = "Unfollow", onDelete = { vm.toggleFollow(l) }, modifier = Modifier.animateItem()) { LeagueRow(vm, l) }
        }
        if (!f.all.isEmpty) item(key = "more") {
            // everything to follow: teams, players and leagues, searched as you type
            Box(Modifier.listInset().padding(top = 12.dp)) { Box(Modifier.segment(0, 1)) { Item("search", "Search All", "Teams, players and leagues to follow", onClick = { vm.searchAll(fromPlus = false) }) } }
        }
    }
}

/** A followed player's row: photo, name, team and league, a star. */
@Composable
fun PlayerRow(vm: SportsViewModel, p: Player) =
    // a player followed before their photo was known: ESPN's usual place for it
    FollowRow(p.photo ?: headshotUrl(p.league, p.id), p.name, listOfNotNull(p.teamName, p.league.short).joinToString(" · "), round = true, onClick = { vm.open(Page.PlayerPage(p.league, p.id, p.name)) }) {
        FollowStar(vm.follows.isFollowed(p), p.name) { vm.toggleFollow(p) }
    }

/** A league's row: its symbol, name and what you follow in it, a star to follow every game. */
@Composable
fun LeagueRow(vm: SportsViewModel, l: League) {
    val ui = LocalUi.current
    val n = vm.follows.teams.count { it.league == l }
    Row(Modifier.fillMaxWidth().listRow().touchable { vm.open(Page.LeaguePage(l)) }.padding(start = 15.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RowIconTile { Sym(l.icon, 24f, ui.cs.onSurfaceVariant) }
        Column(Modifier.weight(1f)) {
            Txt(l.title, 16f, ui.cs.onSurface, ui.bold, maxLines = 1)
            Txt(listOfNotNull(l.gender, if (vm.follows.isFollowed(l)) "Every game" else if (n == 0) l.short else if (n == 1) "1 team followed" else "$n teams followed").joinToString(" · "), 12f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1)
        }
        FollowStar(vm.follows.isFollowed(l), l.title) { vm.toggleFollow(l) }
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

/**
 * The pin on a profile: every game of this team, player or league comes up in the live notification by itself (lit
 * while on). Turning it on asks for what that needs first (notifications; Alarms & reminders, for the live score to
 * come up while mi. Sports is closed).
 */
@Composable
fun PinAllButton(vm: SportsViewModel, pinned: Boolean, name: String, onToggle: () -> Unit) {
    val ui = LocalUi.current
    val ask = com.jlees.misports.live.rememberAlertAsk(vm)
    val pop = popScale(pinned)
    androidx.compose.material3.IconButton(onClick = { if (pinned) onToggle() else ask { ok -> if (ok) onToggle() } }) {
        Box(Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (pinned) ui.cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent), contentAlignment = Alignment.Center) {
            Sym("push_pin", 22f, if (pinned) ui.cs.onPrimaryContainer else ui.cs.onSurfaceVariant,
                Modifier.graphicsLayer { scaleX = pop; scaleY = pop }, label = if (pinned) "Stop pinning $name games" else "Pin every $name game to notifications")
        }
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
    val groups = League.groups
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = sheetPillSpace())) {
        groups.forEach { (title, leagues) ->
            item(key = "h:$title") { SectionHeader(null, title) }
            leagues.forEachIndexed { i, l ->
                item(key = l.name) {
                    val n = vm.follows.teams.count { it.league == l }
                    Box(Modifier.segment(i, leagues.size)) {
                        // who plays in it where the name doesn't say ("Women's" under the WNBA), then what you follow in it
                        val following = if (vm.follows.isFollowed(l)) "Every game" else if (n == 0) null else if (n == 1) "1 team followed" else "$n teams followed"
                        Item(l.icon, l.title, listOfNotNull(l.gender, following).joinToString(" · ").ifEmpty { null },
                            onClick = { vm.open(Page.LeaguePage(l)) }, trailing = { Sym("chevron_right", 22f, LocalUi.current.cs.onSurfaceVariant) })
                    }
                }
            }
        }
    }
}

/** A team or player found by search: their logo or photo, name, and where they play. */
@Composable
fun FoundRow(vm: SportsViewModel, f: Found) {
    // a tournament: its trophy and league (nothing to follow); a team or player, followed right from the results
    if (f is Found.TournamentHit) Box(Modifier.listRow()) { Item("emoji_events", f.name, f.detail, onClick = { vm.open(f) }) }
    else FollowRow(f.image, f.name, f.detail, round = f is Found.PlayerHit, onClick = { vm.open(f) }) { FollowStar(vm.isFollowed(f), f.name) { vm.toggleFollow(f) } }
}
