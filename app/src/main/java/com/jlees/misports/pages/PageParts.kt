// What the pages (a team, a game, a player, a league) share: loading from the network with a skeleton and Try Again,
// tabs, headings, tables of stats, label/value rows, headlines, and the win-chance chart.
package com.jlees.misports.pages

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.togetherWith
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jlees.misports.home.ChipButton
import com.jlees.misports.home.SkeletonRows
import com.jlees.misports.sports.Article
import com.jlees.misports.sports.StatTable
import com.jlees.misports.sports.StatRow
import com.jlees.misports.sports.Logo
import com.jlees.misports.sports.shortDate
import com.jlees.misports.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Something fetched for a page: still coming, here, or not reachable (with a way to try again). */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data object Failed : Load<Nothing>
}

/**
 * Fetches [block] (off the main thread) when [key] changes, keeping what's shown while it refreshes. With [every], it
 * asks again every [every] seconds while that says a number (a live game, or one about to start), and keeps checking
 * twice a minute while it says null, so a game that starts while its page is open starts refreshing. [block] and
 * [every] are always the latest ones passed (what they read can change after the first fetch). The pair's second
 * part fetches again now (Try Again).
 */
@Composable
fun <T> rememberLoad(key: Any?, every: (() -> Int?)? = null, block: () -> T): Pair<Load<T>, () -> Unit> {
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Loading) }
    var attempt by remember(key) { mutableIntStateOf(0) }
    val latestBlock by rememberUpdatedState(block)
    val latestEvery by rememberUpdatedState(every)
    LaunchedEffect(key, attempt) {
        while (true) {
            val r = withContext(Dispatchers.IO) { runCatching { latestBlock() } }
            r.onSuccess { state = Load.Done(it) }.onFailure { if (state !is Load.Done) state = Load.Failed }
            if (latestEvery == null) break
            // wait for the next fetch: as often as it says, rechecking what it says while it says nothing
            while (true) { val s = latestEvery?.invoke(); if (s != null) { delay(s * 1000L); break } else delay(30_000) }
        }
    }
    return state to { state = Load.Loading; attempt++ }
}

/** A page's tab content, crossfading when the tab changes (mi.'s switch of what a sheet shows: in 180, out 90). */
@Composable
fun TabContent(tab: String, content: @Composable (String) -> Unit) = androidx.compose.animation.AnimatedContent(
    tab, Modifier.fillMaxSize(), label = "tab",
    transitionSpec = { androidx.compose.animation.fadeIn(Motion.enter(180)) togetherWith androidx.compose.animation.fadeOut(Motion.exit(90)) },
) { content(it) }

/** A loading page's content: a skeleton while it comes, "Couldn't reach ESPN" with Try Again if it doesn't. */
fun <T> LazyListScope.loaded(load: Load<T>, retry: () -> Unit, content: LazyListScope.(T) -> Unit) {
    when (load) {
        Load.Loading -> item(key = "loading") { SkeletonRows(4) }
        Load.Failed -> item(key = "failed") { Unreachable(retry) }
        is Load.Done -> content(load.value)
    }
}

@Composable
fun Unreachable(retry: () -> Unit) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth().padding(top = 50.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Sym("public", 50f, ui.cs.onSurfaceVariant)
        Txt("Couldn't Reach ESPN", 16f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(top = 10.dp))
        FilledTonalButton(onClick = retry, Modifier.padding(top = 16.dp).height(48.dp)) { Txt("Try Again", 15f, ui.cs.onSecondaryContainer, ui.bold) }
    }
}

/** The page's tabs, as chips in a row under its header. */
@Composable
fun Tabs(tabs: List<String>, current: String, onPick: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tabs, key = { it }) { t -> ChipButton(t, t == current) { onPick(t) } }
    }
}

/** A heading inside a page: Settings' heading, kept off the screen's edges in a table. */
@Composable
fun Heading(title: String) = Box(Modifier.listInset()) { com.jlees.misports.ui.settings.SectionHeader(null, title) }

/** A label and its value on one line ("Height · 6' 9\""). */
@Composable
fun InfoRow(label: String, value: String) {
    val ui = LocalUi.current
    Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 14f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f), maxLines = 2)
        Txt(value, 14f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 12.dp).widthIn(max = 220.dp), align = TextAlign.End, maxLines = 3)
    }
}

/**
 * A table of stats: names down the left (fixed), columns to the right (scrolling sideways when they don't fit). A row
 * naming a player opens them ([onPlayer]).
 */
@Composable
fun StatTableView(t: StatTable, onPlayer: ((String, String) -> Unit)? = null, highlight: (StatRow) -> Boolean = { false }) {
    val ui = LocalUi.current
    val nameW = 132.dp
    val cellW = 52.dp
    // tall enough for a line of the names at any font size (the app's and the phone's), so rows never clip
    val rowH = maxOf(36.dp, with(androidx.compose.ui.platform.LocalDensity.current) { (13f * ui.fontScale * 2.2f).sp.toDp() })
    val line = ui.cs.outlineVariant.copy(alpha = 0.6f)
    Column(Modifier.fillMaxWidth().listInset()) {
        if (t.title.isNotEmpty()) Txt(t.title, 14f, ui.cs.onSurfaceVariant, ui.bold, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp))
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(nameW)) {
                Box(Modifier.height(rowH))
                t.rows.forEach { r ->
                    val tap = r.playerId != null && onPlayer != null
                    val on = highlight(r)
                    Row(Modifier.height(rowH).fillMaxWidth().background(if (on) ui.cs.primary.copy(alpha = 0.1f) else androidx.compose.ui.graphics.Color.Transparent)
                        .then(if (tap) Modifier.touchable { onPlayer!!(r.playerId!!, r.name) } else Modifier).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (r.image != null) Logo(r.image, r.name, 18.dp, Modifier.padding(end = 8.dp))
                        Txt(r.name, 13f, if (on) ui.cs.primary else ui.cs.onSurface, if (on) ui.bold else ui.semibold, maxLines = 1)
                    }
                }
            }
            Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                Row(Modifier.height(rowH), verticalAlignment = Alignment.CenterVertically) {
                    t.labels.forEach { Txt(it, 11f, ui.cs.onSurfaceVariant, ui.bold, Modifier.width(cellW), align = TextAlign.Center, maxLines = 1, scaled = false) }
                }
                t.rows.forEach { r ->
                    val on = highlight(r)
                    Row(Modifier.height(rowH).background(if (on) ui.cs.primary.copy(alpha = 0.1f) else androidx.compose.ui.graphics.Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                        r.values.forEach { v -> Txt(v, 13f, if (on) ui.cs.primary else ui.cs.onSurface, if (on) ui.bold else ui.regular, Modifier.width(cellW), align = TextAlign.Center, maxLines = 1, scaled = false) }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(line))
    }
}

/** A headline: tap to read it in the browser. */
@Composable
fun ArticleRow(a: Article) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().listRow().touchable(enabled = a.url != null) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(a.url))) }
    }.padding(15.dp)) {
        Txt(a.headline, 16f, ui.cs.onSurface, ui.bold, maxLines = 3)
        if (a.summary.isNotEmpty()) Txt(a.summary, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(top = 4.dp), maxLines = 3, lineHeight = 18f)
        if (a.published > 0) Txt(shortDate(a.published, ZoneId.systemDefault(), LocalDate.now()), 12f, ui.cs.primary, ui.semibold, Modifier.padding(top = 6.dp))
    }
}

/**
 * The home side's chance of winning, play by play (mi.'s chart: a 2dp line in the accent with a fading fill under it,
 * a dashed 50% line, the latest point ringed). Above the line the home side is ahead.
 */
@Composable
fun WinChanceChart(values: List<Float>, awayLabel: String, homeLabel: String) {
    val ui = LocalUi.current
    val primary = ui.cs.primary
    val grid = ui.cs.outlineVariant
    Column(Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp)) {
        Row { Txt(homeLabel, 12f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.weight(1f)); Txt("${(values.last() * 100).toInt()}%", 12f, primary, ui.bold) }
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(vertical = 6.dp)) {
            val w = size.width; val h = size.height
            drawLine(grid, Offset(0f, h / 2), Offset(w, h / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())))
            if (values.size < 2) return@Canvas
            val pts = values.mapIndexed { i, v -> Offset(w * i / (values.size - 1), h * (1f - v.coerceIn(0f, 1f))) }
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            val fill = Path().apply { addPath(path); lineTo(w, h); lineTo(0f, h); close() }
            drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.25f), primary.copy(alpha = 0f))))
            drawPath(path, primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(primary, 5.dp.toPx(), pts.last(), style = Stroke(1.5.dp.toPx()))
        }
        Txt(awayLabel, 12f, ui.cs.onSurfaceVariant, ui.semibold)
    }
}
