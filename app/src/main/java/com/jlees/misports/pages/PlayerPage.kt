// A player's page: photo, number, position and team, the facts (age, height…), this season's numbers, then their
// season table, game log, career and news.
package com.jlees.misports.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*

@Composable
fun PlayerPage(vm: SportsViewModel, league: League, id: String) {
    val ui = LocalUi.current
    var tab by rememberSaveable(id) { mutableStateOf("Details") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val (bio, retryBio) = rememberLoad("$league:$id:bio") { com.jlees.misports.catalog.Catalog.athlete(league, id) ?: error("no player") }
    val b = (bio as? Load.Done)?.value
    // scrolling folds the big profile into a slim bar (photo, name, pin and star), as a game's score does
    val collapse = androidx.compose.runtime.saveable.rememberSaveable(saver = Collapse.Saver) { Collapse() }
    val scope = rememberCoroutineScope()
    val folding = remember(collapse) { collapse.connection() }
    val lists = androidx.compose.runtime.saveable.rememberSaveable(saver = TabListsSaver) { HashMap<String, androidx.compose.foundation.lazy.LazyListState>() }
    val currentTab by rememberUpdatedState(tab)
    // a drag on the profile or the tabs scrolls the page too (the fold first, then the tab's list)
    val dragTop = androidx.compose.foundation.gestures.rememberScrollableState { delta -> -(lists[currentTab]?.dispatchRawDelta(-delta) ?: 0f) }
    Column(Modifier.fillMaxSize().nestedScroll(folding)) {
        if (bio == Load.Failed) { Unreachable(retryBio); return@Column }
        // ESPN has no page for them (a search result from a league it doesn't profile): nothing to retry
        if (bio == Load.Missing) { EmptyState("person", "Nothing to Show"); return@Column }
        Column(Modifier.scrollable(dragTop, androidx.compose.foundation.gestures.Orientation.Vertical)) {
            PlayerHeader(vm, league, b, collapse) { scope.launch { collapse.settle(0f) } }
            // no news for the minor leagues: MLB's Stats API has none, and ESPN doesn't cover them
            Tabs(listOfNotNull("Details", "Game Log", "Career", "News".takeIf { league.mlbSportId == null }), tab) { tab = it }
        }
        TabContent(tab) { t -> when (t) {
            "Details" -> {
                val (ov, retry) = rememberLoad("$league:$id:ov") { com.jlees.misports.catalog.Catalog.overview(league, id) }
                // NFL: where they sit on the depth chart, any injury, and their fantasy numbers (Sleeper)
                val (sleeper, _) = rememberLoad("$league:$id:sleeper") { if (league == League.NFL) com.jlees.misports.league.Sleeper.forPlayer(ctx, id) else null }
                PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) {
                    if (b != null && b.facts.isNotEmpty()) {
                        item(key = "h:about") { Heading("Player Info") }
                        item(key = "facts") { InfoGrid(b.facts) }
                    }
                    (sleeper as? Load.Done)?.value?.let { extra(it) }
                    loaded(ov, retry) { (table, _) ->
                        // the season table is a section of its own, headed as Player Info is (not with a table's small label)
                        if (table != null) { item(key = "h:season") { Heading(table.title) }; item(key = "season") { StatTableView(StatTable("", table.labels, table.rows)) } }
                        else if (b?.facts.isNullOrEmpty()) item(key = "none") { EmptyState("bar_chart", "No Stats Yet") }
                    }
                }
            }
            // tennis: their matches, as the scores show them (ESPN keeps no game log for a tennis player)
            "Game Log" -> if (league.sport == "tennis") {
                // their last five tournaments' matches, five more at each Show More (kept showing while they come)
                var tournaments by rememberSaveable(id) { mutableIntStateOf(5) }
                val load = rememberLoad("$league:$id:matches") { com.jlees.misports.catalog.Catalog.playerMatches(league, id, tournaments) }
                PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) {
                    loaded(load.state, load.retry) { m ->
                        val gs = m?.games.orEmpty()
                        if (gs.isEmpty()) item(key = "none") { EmptyState("event", "No Matches Yet") }
                        items(gs, key = { it.key }) { g -> com.jlees.misports.home.GameCard(g, vm.settings.showOdds, vm.follows.all) { vm.open(Page.GamePage(league, g.id, g)) } }
                        // their log names more tournaments than these
                        if (m?.more == true) item(key = "more") { ShowMore(busy = load.refreshing) { tournaments += 5; load.refresh() } }
                    }
                }
            } else {
                val (log, retry) = rememberLoad("$league:$id:log") { com.jlees.misports.catalog.Catalog.gameLog(league, id) }
                PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) { loaded(log, retry) { t -> item(key = "log") { if (t == null) EmptyState("event", "No Games Yet") else StatTableView(t, onPlayer = { gameId, _ -> vm.open(Page.GamePage(league, gameId)) }) } } }
            }
            "Career" -> {
                // the latest seasons; where each is its own ask (tennis), the older ones at Show More, ten at a time
                var seasons by rememberSaveable(id) { mutableIntStateOf(5) }
                val load = rememberLoad("$league:$id:career") { com.jlees.misports.catalog.Catalog.career(league, id, seasons) }
                PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) {
                    loaded(load.state, load.retry) { tables ->
                        if (tables.isEmpty()) item(key = "none") { EmptyState("bar_chart", "No Career Stats") }
                        itemsIndexed(tables, key = { i, _ -> "c:$i" }) { _, t -> StatTableView(t) }
                        if (tables.any { it.more }) item(key = "more") { ShowMore(busy = load.refreshing) { seasons += 10; load.refresh() } }
                    }
                }
            }
            else -> {
                val (ov, retry) = rememberLoad("$league:$id:ov") { com.jlees.misports.catalog.Catalog.overview(league, id) }
                PageList(lists.getOrPut(t) { androidx.compose.foundation.lazy.LazyListState() }) {
                    loaded(ov, retry) { (_, news) ->
                        if (news.isEmpty()) item(key = "none") { EmptyState("newspaper", "No News") }
                        itemsIndexed(news, key = { i, _ -> "n:$i" }) { _, a -> ArticleRow(a) }
                    }
                }
            }
        } }
    }
}

/**
 * A player's profile, morphing into the slim bar as [state] folds (and back), each piece in a straight line with the
 * finger: the photo shrinks to the bar's start, the name shrinks beside it, the pin and star move into the bar and
 * stay; their team, position and this season's tiles fade out. Placed and scaled in layout, never recomposed per frame.
 */
@Composable
private fun PlayerHeader(vm: SportsViewModel, league: League, b: PlayerBio?, state: Collapse, onOpen: () -> Unit) {
    val ui = LocalUi.current
    val folded by remember { derivedStateOf { state.progress > 0.5f } }
    androidx.compose.ui.layout.Layout(
        content = {
            // 0: the photo; 1: the name
            Logo(b?.photo, b?.name ?: "", 96.dp, round = true)
            Txt(b?.name ?: "", 20f, ui.cs.onSurface, ui.extrabold, maxLines = 3)
            // 2: their team (tap: its page, while open) and position
            Column {
                if (b?.team != null) Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).then(if (!folded) Modifier.touchable { vm.open(Page.TeamPage(b.team)) } else Modifier),
                    verticalAlignment = Alignment.CenterVertically) {
                    Logo(b.team.logo, b.team.name, 18.dp)
                    Txt(b.team.name, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 6.dp), maxLines = 2)
                }
                Txt(b?.headline?.substringBeforeLast(" · ${b.team?.name}")?.ifEmpty { null } ?: "", 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), maxLines = 1)
            }
            // 3: pin and follow (they stay, in the bar)
            Row {
                if (b != null) {
                    val player = b.asPlayer()
                    LaunchedEffect(player) { vm.follows.refreshDetails(player) } // a trade moves their games
                    PinAllButton(vm, vm.follows.isPinned(player), player.name) { vm.togglePin(player) }
                    FollowStar(vm.follows.isFollowed(player), player.name) { vm.toggleFollow(player) }
                }
            }
            // 4: this season's headline numbers as tiles
            Box { if (b != null && b.season.isNotEmpty()) InfoGrid(b.season.take(4), perRow = 4, valueSp = 20f, Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
            // 5: the bar's tap target (open it), only once it's the bar (before then it would take the profile's touches)
            Box(if (folded) Modifier.touchable(onClick = onOpen) else Modifier)
        },
        modifier = Modifier.fillMaxWidth().clipToBounds(),
    ) { m, c ->
        val w = c.maxWidth
        val start = 24.dp.roundToPx(); val end = 20.dp.roundToPx(); val bar = 60.dp.roundToPx()
        val free = androidx.compose.ui.unit.Constraints()
        val photo = m[0].measure(free)
        val follow = m[3].measure(free)
        val textX = start + photo.width + 16.dp.roundToPx()
        val textW = (w - textX - end - follow.width - 8.dp.roundToPx()).coerceAtLeast(1)
        val name = m[1].measure(androidx.compose.ui.unit.Constraints(maxWidth = textW))
        val rest = m[2].measure(androidx.compose.ui.unit.Constraints(maxWidth = textW))
        val tiles = m[4].measure(androidx.compose.ui.unit.Constraints(maxWidth = w))
        val tap = m[5].measure(androidx.compose.ui.unit.Constraints.fixed(w, bar))

        // open: the photo, the name over team and position beside it, pin and star at the end; the tiles under them
        val top = 4.dp.roundToPx()
        val rowH = maxOf(photo.height, name.height + rest.height)
        val textY = top + (rowH - name.height - rest.height) / 2
        val tilesY = top + rowH + 4.dp.roundToPx()
        val openH = tilesY + tiles.height + 4.dp.roundToPx()
        state.range = (openH - bar).coerceAtLeast(0).toFloat()
        val p = state.progress
        val h = (openH - state.offset.coerceIn(0f, state.range)).toInt()
        fun mix(a: Float, b: Float) = a + (b - a) * p
        fun fade(from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)

        // the bar (measured from where it ends up, so every piece goes straight): photo, name, then pin and star
        val photoK = 36.dp.toPx() / photo.height.coerceAtLeast(1)
        val nameK = 0.8f
        val photoX1 = 20.dp.toPx(); val nameX1 = photoX1 + 36.dp.toPx() + 12.dp.toPx()
        val nameY1 = (bar - name.height * nameK) / 2f
        layout(w, h) {
            fun androidx.compose.ui.layout.Placeable.at(x0: Float, y0: Float, x1: Float, y1: Float, k: Float = 1f, alpha: Float = 1f) =
                placeWithLayer(mix(x0, x1).toInt(), mix(y0, y1).toInt()) {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = mix(1f, k); scaleY = scaleX
                    this.alpha = alpha
                }
            photo.at(start.toFloat(), (top + (rowH - photo.height) / 2).toFloat(), photoX1, (bar - photo.height * photoK) / 2f, photoK)
            name.at(textX.toFloat(), textY.toFloat(), nameX1, nameY1, nameK)
            rest.at(textX.toFloat(), (textY + name.height).toFloat(), nameX1, nameY1 + name.height * nameK, nameK, alpha = 1f - fade(0f, 0.4f))
            val followX = (w - end - follow.width).toFloat()
            follow.at(followX, (top + (rowH - follow.height) / 2).toFloat(), followX, (bar - follow.height) / 2f)
            tiles.placeWithLayer(0, tilesY) { alpha = 1f - fade(0f, 0.5f) }
            tap.place(0, h - bar)
        }
    }
}

/** Facts as tiles, [perRow] across (SofaScore's player info, and the season's numbers): the value large, what it is under it. */
@Composable
private fun InfoGrid(facts: List<Pair<String, String>>, perRow: Int = 3, valueSp: Float = 15f, modifier: Modifier = Modifier.listInset()) {
    val ui = LocalUi.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (k, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(ui.cs.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(v, valueSp, ui.cs.onSurface, ui.extrabold, maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
                        Txt(k, 11f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 2.dp), maxLines = 1)
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
