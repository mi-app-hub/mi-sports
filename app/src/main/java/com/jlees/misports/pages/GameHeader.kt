// A game page's header: the big score (each side's logo, name and score, the clock, Pin) that folds into a slim bar as
// the page scrolls, every piece moving in a straight line to its place in the bar (MorphingScoreboard), or for a field
// or a match the score that fades into a bar (CompactScoreboard). Split from GamePage.kt, which lays out the tabs.
package com.jlees.misports.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jlees.misports.Page
import com.jlees.misports.SportsViewModel
import com.jlees.misports.home.GroupHeader
import com.jlees.misports.league.Extra
import com.jlees.misports.league.LeagueExtras
import com.jlees.misports.live.rememberAlertAsk
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*
import java.time.ZoneId

/** The slim bar a field's or match's score folds into: its name and the clock. Tap: open. */
@Composable
internal fun CompactScoreboard(g: Game, tappable: Boolean, onOpen: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val status = statusWithDay(g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx), java.time.LocalDate.now())
    val live = g.state == GameState.LIVE
    // the tap only once it's the bar (before then it lies over the open score's Pin, and would take its touches)
    Row(Modifier.fillMaxWidth().height(60.dp).then(if (tappable) Modifier.touchable(onClick = onOpen) else Modifier).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(g.title ?: g.league.title, 15f, ui.cs.onSurface, ui.bold, Modifier.weight(1f), maxLines = 1)
        Txt(status, 13f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.bold, maxLines = 1)
    }
}

/**
 * A two-sided game's score, morphing into the slim bar as [state] folds (and back), piece by piece, following the
 * finger, each in a straight line: each logo shrinks and travels from over its name to the bar's end; each side's score shrinks and slides in
 * to meet the other at the middle ("21 – 17", the dash fading in); the clock moves from between the sides to under the
 * score; each full name crossfades into the abbreviation along the same path; what the bar has no room for (records,
 * what's happening, Pin) fades out. Every piece is placed and scaled in layout, so a frame of the fold is a layout
 * pass, never a recomposition.
 */
@Composable
internal fun MorphingScoreboard(vm: SportsViewModel, g: Game, state: Collapse, onOpen: () -> Unit) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val status = statusWithDay(g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx), java.time.LocalDate.now())
    val live = g.state == GameState.LIVE
    val sides = listOf(g.away!!, g.home!!)
    val folded by remember { derivedStateOf { state.progress > 0.5f } }
    fun lost(s: Side) = g.state == GameState.FINAL && g.sides.any { it.winner } && !s.winner
    androidx.compose.ui.layout.Layout(
        content = {
            // 0, 1: logos (tap: the team's page, while open)
            sides.forEach { s ->
                // a team's page, or a player's (tennis, MMA)
                Box(Modifier.clip(RoundedCornerShape(16.dp)).then(if (!folded && canOpen(g, s)) Modifier.touchable { vm.openSide(g, s) }
                    .semantics { contentDescription = "Open ${s.name}" } else Modifier)) {
                    Logo(s.logo, s.name, 80.dp, round = !g.league.hasTeams)
                }
            }
            // 2, 3: full names and records
            sides.forEach { s ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(s.name, 14f, ui.cs.onSurface, ui.semibold, maxLines = 3, align = TextAlign.Center)
                    s.record?.let { Txt(it, 11f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1) }
                }
            }
            // 4, 5: abbreviations (the bar's names)
            sides.forEach { s -> Txt(s.abbrev.ifEmpty { s.short }, 15f, ui.cs.onSurface, ui.bold, maxLines = 1) }
            // 6, 7: scores, at the open size (drawn smaller as they fold)
            sides.forEach { s ->
                Txt(if (g.state == GameState.PRE) "" else if (s.sets.isNotEmpty()) s.sets.joinToString(" ") else s.score ?: "", if (s.sets.isNotEmpty()) 22f else 40f,
                    if (lost(s)) ui.cs.onSurfaceVariant else ui.cs.onSurface, ui.extrabold, maxLines = 1)
            }
            // 8: the clock; 9: the dash between the bar's scores
            Txt(status, 13f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.bold, align = TextAlign.Center, maxLines = 2)
            Txt(if (g.state == GameState.PRE) "" else "–", 40f, ui.cs.onSurfaceVariant, ui.extrabold)
            // 10: what only the open score has: what's happening, and Pin
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (live && g.situation != null) Txt(g.situation, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.fillMaxWidth(), align = TextAlign.Center, maxLines = 2)
                if (g.state != GameState.FINAL) PinButton(vm, g, Modifier.padding(top = 8.dp), enabled = !folded)
            }
            // 11: the bar's tap target (open it), only once it's the bar. Not just switched off before then but not
            // there at all: it sits over Pin, and Compose gives a touch to the topmost thing under it, enabled or not
            Box(if (folded) Modifier.touchable(onClick = onOpen) else Modifier)
        },
        modifier = Modifier.fillMaxWidth().clipToBounds(),
    ) { m, c ->
        val w = c.maxWidth
        val pad = 20.dp.roundToPx(); val mid = 96.dp.roundToPx(); val bar = 60.dp.roundToPx()
        val colW = ((w - 2 * pad - mid) / 2).coerceAtLeast(1)
        val free = androidx.compose.ui.unit.Constraints()
        val logos = listOf(m[0].measure(free), m[1].measure(free))
        val names = listOf(m[2].measure(androidx.compose.ui.unit.Constraints(maxWidth = colW)), m[3].measure(androidx.compose.ui.unit.Constraints(maxWidth = colW)))
        val abbrs = listOf(m[4].measure(free), m[5].measure(free))
        val scores = listOf(m[6].measure(free), m[7].measure(free))
        val clock = m[8].measure(androidx.compose.ui.unit.Constraints(maxWidth = mid))
        val dash = m[9].measure(free)
        val extras = m[10].measure(androidx.compose.ui.unit.Constraints(maxWidth = (w - 2 * pad).coerceAtLeast(1)))
        val tap = m[11].measure(androidx.compose.ui.unit.Constraints.fixed(w, bar))

        // open: two columns (logo, name, score) with the clock between them, what's happening and Pin under
        val top = 10.dp.roundToPx()
        val nameY = top + logos[0].height + 8.dp.roundToPx()
        val scoreY = nameY + maxOf(names[0].height, names[1].height)
        val rowH = scoreY + maxOf(scores[0].height, scores[1].height)
        val extrasY = rowH + 6.dp.roundToPx()
        val openH = extrasY + extras.height + (if (extras.height > 0) 8.dp.roundToPx() else 0)
        state.range = (openH - bar).coerceAtLeast(0).toFloat()
        val p = state.progress
        val h = (openH - state.offset.coerceIn(0f, state.range)).toInt()
        fun colX(side: Int, width: Int) = if (side == 0) pad + (colW - width) / 2 else w - pad - colW + (colW - width) / 2
        fun mix(a: Float, b: Float) = a + (b - a) * p
        fun fade(from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)

        // the bar: logos at the ends with the abbreviations beside them; "21 – 17" in the middle over the clock
        val logoK = 30.dp.toPx() / logos[0].height.coerceAtLeast(1)
        val scoreK = 0.5f; val clockK = 12f / 13f
        val gap = 6.dp.toPx()
        val sw = scores.map { it.width * scoreK }; val dw = dash.width * scoreK
        val scoreW = if (g.state == GameState.PRE) 0f else sw[0] + gap + dw + gap + sw[1]
        val scoreH = if (g.state == GameState.PRE) 0f else scores[0].height * scoreK
        val block = scoreH + clock.height * clockK
        val blockTop = (bar - block) / 2f
        val scoreX = (w - scoreW) / 2f
        // the bar's spots measured from where it ends up (the top: folded, the header is the bar), so every piece goes
        // in a straight line from its open spot to its bar spot (measured from the shrinking bottom edge instead, each
        // target would rise as the piece travels, and the path would swoop)
        val barTop = 0f

        layout(w, h) {
            fun androidx.compose.ui.layout.Placeable.at(x0: Float, y0: Float, x1: Float, y1: Float, k: Float = 1f, alpha: Float = 1f) =
                placeWithLayer(mix(x0, x1).toInt(), mix(y0, y1).toInt()) {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    scaleX = mix(1f, k); scaleY = scaleX
                    this.alpha = alpha
                }
            for (i in 0..1) {
                val lw = logos[i].width * logoK
                val logoX1 = if (i == 0) pad.toFloat() else w - pad - lw
                logos[i].at(colX(i, logos[i].width).toFloat(), top.toFloat(), logoX1, barTop + (bar - logos[i].height * logoK) / 2, logoK)
                val abbrX1 = if (i == 0) pad + lw + 8.dp.toPx() else w - pad - lw - 8.dp.toPx() - abbrs[i].width
                val abbrY1 = barTop + (bar - abbrs[i].height) / 2f
                // the full name and the abbreviation travel together from under the logo to the bar, one fading into the other
                names[i].at(colX(i, names[i].width).toFloat(), nameY.toFloat(), abbrX1, abbrY1, 0.8f, alpha = 1f - fade(0f, 0.45f))
                abbrs[i].at(colX(i, abbrs[i].width).toFloat(), nameY.toFloat(), abbrX1, abbrY1, alpha = fade(0.35f, 0.8f))
                val scoreX1 = if (i == 0) scoreX else scoreX + sw[0] + gap + dw + gap
                scores[i].at(colX(i, scores[i].width).toFloat(), scoreY.toFloat(), scoreX1, barTop + blockTop, scoreK)
            }
            dash.at((w - dash.width) / 2f, scoreY.toFloat(), scoreX + sw[0] + gap, barTop + blockTop, scoreK, alpha = fade(0.3f, 0.8f))
            clock.at(pad + colW + (mid - clock.width) / 2f, (rowH - clock.height) / 2f + top / 2f,
                (w - clock.width * clockK) / 2f, barTop + blockTop + scoreH, clockK)
            extras.placeWithLayer(pad, extrasY) { alpha = 1f - fade(0f, 0.4f) }
            tap.place(0, h - bar)
        }
    }
}

/**
 * Pin to Notifications, saying when the game already is: "Pinned", filled, when it's pinned by hand (now, or for its
 * start), up in the live notification, or pinned by something else (its team, player or league, or Live
 * Notification). Tapped then: unpinned where it can be (by hand, or up now); pinned by something else and not up yet,
 * a notice says what pins it.
 */
@Composable
internal fun PinButton(vm: SportsViewModel, g: Game, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val ui = LocalUi.current
    val held = vm.pinnedByHand(g)
    val by = vm.pinnedBy(g)
    val on = held || by != null
    // a game already on needs no alarm to bring its live score up at kickoff: only one to come asks for Alarms & reminders
    val ask = rememberAlertAsk(vm, alarms = g.state == GameState.PRE)
    val pop = popScale(on)
    val fg = if (on) ui.cs.onPrimaryContainer else ui.cs.onSecondaryContainer
    FilledTonalButton(
        onClick = {
            when {
                held -> vm.unpin(g)
                by != null -> Notices.show(by)
                else -> ask { ok -> if (ok) vm.pin(g) }
            }
        },
        modifier.height(40.dp), enabled = enabled,
        colors = if (on) androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = ui.cs.primaryContainer, contentColor = ui.cs.onPrimaryContainer)
            else androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(),
    ) {
        Sym(if (on) "check" else "push_pin", 18f, fg, Modifier.padding(end = 6.dp).graphicsLayer { scaleX = pop; scaleY = pop })
        Txt(if (on) "Pinned" else "Pin to Notifications", 14f, fg, ui.bold)
    }
}

/** The score at the top: each side's logo (tap: its page), name and score, the status between them; and Pin. */
@Composable
internal fun Scoreboard(vm: SportsViewModel, g: Game) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val status = statusWithDay(g, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx), java.time.LocalDate.now())
    val live = g.state == GameState.LIVE
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        if (g.league.kind == Kind.FIELD || g.sides.size != 2) {
            Txt(g.title ?: g.league.title, 18f, ui.cs.onSurface, ui.bold, maxLines = 2)
            Txt(status, 14f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.semibold)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOfNotNull(g.away, g.home).forEachIndexed { i, s ->
                    if (i == 1) Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Txt(status, 13f, if (live) ui.cs.primary else ui.cs.onSurfaceVariant, ui.bold, align = TextAlign.Center, maxLines = 2)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).then(if (canOpen(g, s)) Modifier.touchable { vm.openSide(g, s) } else Modifier).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Logo(s.logo, s.name, 80.dp, round = !g.league.hasTeams)
                        Txt(s.name, 14f, ui.cs.onSurface, ui.semibold, Modifier.padding(top = 8.dp), maxLines = 3, align = TextAlign.Center)
                        s.record?.let { Txt(it, 11f, ui.cs.onSurfaceVariant, ui.regular, maxLines = 1) }
                        if (g.state != GameState.PRE) Txt(if (s.sets.isNotEmpty()) s.sets.joinToString(" ") else s.score ?: "", if (s.sets.isNotEmpty()) 22f else 40f,
                            if (g.state == GameState.FINAL && g.sides.any { it.winner } && !s.winner) ui.cs.onSurfaceVariant else ui.cs.onSurface, ui.extrabold, maxLines = 1)
                    }
                }
            }
            if (live && g.situation != null) Txt(g.situation, 13f, ui.cs.onSurfaceVariant, ui.regular, Modifier.fillMaxWidth().padding(top = 4.dp), align = TextAlign.Center, maxLines = 2)
        }
        // pin it to the notifications: its live score until it ends
        if (g.state != GameState.FINAL) PinButton(vm, g, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally))
    }
}
