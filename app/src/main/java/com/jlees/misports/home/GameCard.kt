// A game as the scores show it (a match row, as SofaScore lays them out: when on the left, the two sides with their scores
// to the right), a golf or racing event's leaders, and the loading placeholder rows.
package com.jlees.misports.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.ZoneId

/**
 * A game as a match row, as SofaScore and most scores apps lay them out: when (the start time, the clock, or Final) in a
 * narrow column on the left, a thin line, then each side on its own line (logo, name, record) with its score at the
 * end; under them one line (the odds before it, what just happened during it, the event it belongs to).
 *
 * A game on now is its own tinted card with a LIVE badge, the leader's score in the accent, and ([featured], in the
 * home timeline) a size up, so it's easy to spot while scrolling.
 */
@Composable
fun GameCard(g: Game, showOdds: Boolean, follows: Follows, modifier: Modifier = Modifier, featured: Boolean = false, onClick: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val status = statusLine(g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx))
    val live = g.state == GameState.LIVE
    val k = if (featured) 1.2f else 1f
    val frame = if (live) Modifier.padding(horizontal = if (ui.tableLists) 8.dp else 0.dp, vertical = 4.dp)
        .clip(RoundedCornerShape(ui.radius.coerceAtMost(20).dp)).background(liveCard())
        else Modifier.listRow()
    Row(modifier.fillMaxWidth().then(frame).touchable(onClick = onClick).padding(start = 8.dp, end = 15.dp, top = (10 * k).dp, bottom = (10 * k).dp),
        verticalAlignment = Alignment.CenterVertically) {
        // when: the start time, the clock ("7:37" over "4th"), or Final
        Column(Modifier.width((60 * k).dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (live) LiveBadge(k)
            Txt(status.replace(" - ", "\n"), 12f * k, when { live -> ui.cs.primary; g.state == GameState.FINAL -> ui.cs.onSurfaceVariant; else -> ui.cs.onSurface },
                if (live) ui.bold else ui.semibold, Modifier.padding(top = if (live) 4.dp else 0.dp), maxLines = 3, align = TextAlign.Center, lineHeight = 15f * k)
        }
        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height((44 * k).dp).background(if (live) ui.cs.onPrimaryContainer.copy(alpha = 0.2f) else ui.cs.outlineVariant))
        Column(Modifier.weight(1f)) {
            if (g.league.kind == Kind.FIELD) FieldBody(g, live)
            else listOfNotNull(g.away, g.home).forEach { s -> SideLine(g, s, follows.teams.any { it.league == g.league && it.id == s.id }, k) }
            val note = when {
                g.league.kind == Kind.FIELD -> null
                g.state == GameState.PRE && showOdds && g.odds != null -> g.odds
                live && g.situation != null -> g.situation
                else -> g.title
            }
            if (note != null) Txt(note, 12f * k, if (live) ui.cs.onPrimaryContainer.copy(alpha = 0.8f) else ui.cs.onSurfaceVariant, ui.regular,
                Modifier.padding(top = 2.dp), maxLines = if (featured) 2 else 1)
        }
    }
}

/** A live game's card: the accent's container (in dark mode a step toward it from the cards, so it glows rather than shouts). */
@Composable
private fun liveCard() = LocalUi.current.let { if (it.isDark) androidx.compose.ui.graphics.lerp(it.cs.surfaceContainerHighest, it.cs.primaryContainer, 0.7f) else it.cs.primaryContainer }

/** "● LIVE" in a filled accent capsule. */
@Composable
private fun LiveBadge(k: Float) {
    val ui = LocalUi.current
    Row(Modifier.clip(CircleShape).background(ui.cs.primary).padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size((5 * k).dp).clip(CircleShape).background(ui.cs.onPrimary))
        Txt("LIVE", 10f * k, ui.cs.onPrimary, ui.extrabold, Modifier.padding(start = 4.dp), scaled = false)
    }
}

/** One side: logo, rank, name (bold when it won, or is yours), record, then the score (or sets) at the end. */
@Composable
private fun SideLine(g: Game, s: Side, mine: Boolean, k: Float) {
    val ui = LocalUi.current
    val live = g.state == GameState.LIVE
    val lost = g.state == GameState.FINAL && g.sides.any { it.winner } && !s.winner
    val color = when { live -> ui.cs.onPrimaryContainer; lost -> ui.cs.onSurfaceVariant; else -> ui.cs.onSurface }
    // live: whoever's ahead has their score in the accent, the other's softer
    val ahead = live && s.score?.toIntOrNull()?.let { mine -> g.sides.filter { it.id != s.id }.all { (it.score?.toIntOrNull() ?: 0) < mine } } == true
    val scoreColor = when { !live -> color; ahead -> ui.cs.primary; else -> ui.cs.onPrimaryContainer.copy(alpha = 0.7f) }
    Row(Modifier.heightIn(min = (26 * k).dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(s.logo, s.name, (20 * k).dp, round = g.league.kind == Kind.MATCHES)
        Spacer(Modifier.width(10.dp))
        s.rank?.let { Txt("$it", 11f, if (live) ui.cs.onPrimaryContainer.copy(alpha = 0.7f) else ui.cs.onSurfaceVariant, ui.semibold, Modifier.padding(end = 4.dp)) }
        // the name takes what's left, so every score lines up at the end
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Txt(s.short, 15f * k, color, if (s.winner || mine) ui.bold else ui.semibold, Modifier.weight(1f, fill = false), maxLines = 1)
            if (g.possession == s.id && live) Box(Modifier.padding(start = 6.dp).size((7 * k).dp).clip(CircleShape).background(ui.cs.tertiary))
            s.record?.let { Txt(it, 11f, if (live) ui.cs.onPrimaryContainer.copy(alpha = 0.7f) else ui.cs.onSurfaceVariant, ui.regular, Modifier.padding(start = 6.dp), maxLines = 1) }
        }
        if (s.sets.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.sets.forEach { Txt(it, 15f * k, color, ui.bold) } }
        else if (g.state != GameState.PRE) Txt(s.score ?: "", 16f * k * k, scoreColor, ui.extrabold)
    }
}

/** A golf or racing event: its name, then its first three (place, name, score). */
@Composable
private fun FieldBody(g: Game, live: Boolean) {
    val ui = LocalUi.current
    val text = if (live) ui.cs.onPrimaryContainer else ui.cs.onSurface
    Row(verticalAlignment = Alignment.CenterVertically) {
        Sym(g.league.icon, 20f, if (live) ui.cs.onPrimaryContainer else ui.cs.onSurfaceVariant)
        Txt(g.title ?: g.league.title, 15f, text, ui.bold, Modifier.padding(start = 10.dp).weight(1f), maxLines = 1)
    }
    g.sides.take(3).forEach { s ->
        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(s.place ?: "", 12f, ui.cs.primary, ui.semibold, Modifier.width(30.dp))
            Txt(s.name, 14f, text, ui.semibold, Modifier.weight(1f), maxLines = 1)
            s.score?.let { Txt(it, 14f, text, ui.bold) }
        }
    }
}

/** A pulsing placeholder while scores load for the first time (mi.'s skeleton rows). */
@Composable
fun SkeletonRows(count: Int = 5) {
    val ui = LocalUi.current
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = pulse }) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().listRow().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(ui.cs.surfaceContainerHighest))
                Column(Modifier.padding(start = 15.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.fillMaxWidth(0.55f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(ui.cs.surfaceContainerHighest))
                    Box(Modifier.fillMaxWidth(0.9f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(ui.cs.surfaceContainerHighest))
                    Box(Modifier.fillMaxWidth(0.25f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(ui.cs.surfaceContainerHighest))
                }
            }
            Spacer(Modifier.height(listGap().dp))
        }
    }
}
