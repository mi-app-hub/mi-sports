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
    val (bio, retryBio) = rememberLoad("$league:$id") { Espn.athlete(league, id) ?: error("no player") }
    val b = (bio as? Load.Done)?.value
    Column(Modifier.fillMaxSize()) {
        when (bio) {
            Load.Failed -> { Unreachable(retryBio); return@Column }
            else -> Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(b?.photo, b?.name ?: "", 72.dp, round = true)
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Txt(b?.name ?: "", 20f, ui.cs.onSurface, ui.extrabold, maxLines = 2)
                    // their team, with its logo (tap: its page), as SofaScore puts it under the name
                    if (b?.team != null) Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).touchable { vm.open(Page.TeamPage(b.team)) }, verticalAlignment = Alignment.CenterVertically) {
                        Logo(b.team.logo, b.team.name, 18.dp)
                        Txt(b.team.name, 13f, ui.cs.onSurface, ui.semibold, Modifier.padding(start = 6.dp), maxLines = 1)
                    }
                    Txt(b?.headline?.substringBeforeLast(" · ${b.team?.name}")?.ifEmpty { null } ?: "", 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 2.dp), maxLines = 1)
                }
                // follow them: their games (their team's, or their own matches) come onto your scores and calendar
                if (b != null) {
                    val player = Player(league, b.id, b.name, b.photo, b.team?.id, b.team?.short?.ifEmpty { b.team.name })
                    LaunchedEffect(player) { vm.follows.refreshDetails(player) } // a trade moves their games
                    FollowButton(vm.follows.isFollowed(player)) { vm.toggleFollow(player) }
                }
            }
        }
        // this season's headline numbers as tiles
        if (b != null && b.season.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            b.season.take(4).forEach { (k, v) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(ui.cs.surfaceContainerHighest).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(v, 20f, ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    Txt(k, 11f, ui.cs.onSurfaceVariant, ui.semibold, maxLines = 1)
                }
            }
        }
        Tabs(listOf("Details", "Game Log", "Career", "News"), tab) { tab = it }
        TabContent(tab) { t -> when (t) {
            "Details" -> {
                val (ov, retry) = rememberLoad("$league:$id:ov") { Espn.overview(league, id) }
                // NFL: where they sit on the depth chart, any injury, and their fantasy numbers (Sleeper)
                val (sleeper, _) = rememberLoad("$league:$id:sleeper") { if (league == League.NFL) com.jlees.misports.league.Sleeper.forPlayer(ctx, id) else null }
                PageList {
                    if (b != null && b.facts.isNotEmpty()) {
                        item(key = "h:about") { Heading("Player Info") }
                        item(key = "facts") { InfoGrid(b.facts) }
                    }
                    (sleeper as? Load.Done)?.value?.let { x ->
                        item(key = "x:h") { Heading(x.title) }
                        items(x.lines, key = { "x:${it.first}" }) { (k, v) -> InfoRow(k, v) }
                        item(key = "x:src") { Txt("From ${x.source}", 11f, ui.cs.onSurfaceVariant, ui.regular, Modifier.listInset().padding(start = 4.dp, top = 4.dp)) }
                    }
                    loaded(ov, retry) { (table, _) ->
                        if (table != null) item(key = "season") { StatTableView(table) }
                        else if (b?.facts.isNullOrEmpty()) item(key = "none") { EmptyState("bar_chart", "No Stats Yet") }
                    }
                }
            }
            "Game Log" -> {
                val (log, retry) = rememberLoad("$league:$id:log") { Espn.gameLog(league, id) }
                PageList { loaded(log, retry) { t -> item(key = "log") { if (t == null) EmptyState("event", "No Games Yet") else StatTableView(t) } } }
            }
            "Career" -> {
                val (career, retry) = rememberLoad("$league:$id:career") { Espn.career(league, id) }
                PageList {
                    loaded(career, retry) { tables ->
                        if (tables.isEmpty()) item(key = "none") { EmptyState("bar_chart", "No Career Stats") }
                        itemsIndexed(tables, key = { i, _ -> "c:$i" }) { _, t -> StatTableView(t) }
                    }
                }
            }
            else -> {
                val (ov, retry) = rememberLoad("$league:$id:ov") { Espn.overview(league, id) }
                PageList {
                    loaded(ov, retry) { (_, news) ->
                        if (news.isEmpty()) item(key = "none") { EmptyState("newspaper", "No News") }
                        itemsIndexed(news, key = { i, _ -> "n:$i" }) { _, a -> ArticleRow(a) }
                    }
                }
            }
        } }
    }
}

/** Facts as tiles, three across (SofaScore's player info): the value large, what it is under it. */
@Composable
private fun InfoGrid(facts: List<Pair<String, String>>) {
    val ui = LocalUi.current
    Column(Modifier.listInset().fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (k, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(ui.cs.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(v, 15f, ui.cs.onSurface, ui.bold, maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.Center)
                        Txt(k, 11f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 2.dp), maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
