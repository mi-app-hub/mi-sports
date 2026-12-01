// A game on now, drawn: a football game's field (where the ball is, which way it's going, the line to gain) and a
// baseball game's diamond (runners, count, outs). Only where ESPN says where things are: hockey, soccer and basketball
// have no positions in its data, so their live view is the latest plays alone.
package com.jlees.misports.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*

/**
 * A football field, the away end zone on the left in its team's colour and the home one on the right, each with its
 * logo in the middle of it: yard lines every five yards with their numbers, the line of scrimmage at the ball, the
 * line to gain, the ball where the last play ended with an arrow the way its team is going, and the down and distance
 * under it.
 */
@Composable
fun LiveField(g: Game, spot: FieldSpot, marks: FieldMarks) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    val turf = ui.cs.surfaceContainerHighest
    val lines = ui.cs.outlineVariant
    val numbers = ui.cs.onSurfaceVariant
    val ball = ui.cs.primary
    val gain = ui.cs.tertiary
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val numberStyle = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(9f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = ui.font, color = numbers)
    val holder = g.sides.firstOrNull { it.id == spot.teamId }
    Column(Modifier.fillMaxWidth().listInset().padding(vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(holder?.name?.let { "$it ball" }, spot.text).joinToString(", ") }) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(12.dp))) {
            // 120 units across: a 10-yard end zone, the 100-yard field, the other end zone
            val zone = maxWidth / 12
            val logo = minOf(28.dp, zone * 0.8f)
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                fun x(yard: Float) = w * (yard + 10f) / 120f
                drawRect(turf)
                drawRect(ac.copy(alpha = 0.6f), size = Size(x(0f), h))
                drawRect(hc.copy(alpha = 0.6f), topLeft = Offset(x(100f), 0f), size = Size(w - x(100f), h))
                // yard lines: every five, the tens a little stronger, midfield strongest; the tens numbered near the bottom
                for (yard in 0..100 step 5) {
                    val ten = yard % 10 == 0
                    drawLine(if (ten) lines else lines.copy(alpha = 0.45f), Offset(x(yard.toFloat()), 0f), Offset(x(yard.toFloat()), h),
                        (if (yard == 50) 2f else 1f).dp.toPx())
                    if (ten && yard in 10..90) {
                        val label = measurer.measure("${if (yard <= 50) yard else 100 - yard}", numberStyle)
                        drawText(label, topLeft = Offset(x(yard.toFloat()) - label.size.width / 2f, h - label.size.height - 4.dp.toPx()))
                    }
                }
                marks.firstDown?.let { drawLine(gain, Offset(x(it), 0f), Offset(x(it), h), 3.dp.toPx()) }
                val bx = x(marks.ball); val cy = h / 2 - 6.dp.toPx(); val dir = if (marks.towardRight) 1f else -1f
                // the line of scrimmage, then the ball on it and an arrow the way its team is going
                drawLine(ball.copy(alpha = 0.6f), Offset(bx, 0f), Offset(bx, h), 2.dp.toPx())
                val start = bx + dir * 10.dp.toPx(); val tip = start + dir * 18.dp.toPx()
                drawLine(ball, Offset(start, cy), Offset(tip, cy), 3.dp.toPx())
                drawPath(Path().apply {
                    moveTo(tip + dir * 7.dp.toPx(), cy); lineTo(tip - dir * 1.dp.toPx(), cy - 6.dp.toPx()); lineTo(tip - dir * 1.dp.toPx(), cy + 6.dp.toPx()); close()
                }, ball)
                // a football: an oval along the field, with its laces
                val bw = 16.dp.toPx(); val bh = 10.dp.toPx()
                drawOval(ball, topLeft = Offset(bx - bw / 2, cy - bh / 2), size = Size(bw, bh))
                drawLine(turf, Offset(bx - bw * 0.22f, cy), Offset(bx + bw * 0.22f, cy), 1.5.dp.toPx())
            }
            // each end zone's logo in the middle of it
            Logo(g.away?.logo, g.away?.name ?: "", logo, Modifier.align(Alignment.CenterStart).offset(x = (zone - logo) / 2))
            Logo(g.home?.logo, g.home?.name ?: "", logo, Modifier.align(Alignment.CenterEnd).offset(x = -(zone - logo) / 2))
        }
        Row(Modifier.padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (holder != null) Logo(holder.logo, holder.name, 18.dp, Modifier.padding(end = 8.dp))
            Txt(spot.text, 14f, ui.cs.onSurface, ui.bold, maxLines = 1)
        }
    }
}

/** A baseball diamond: each base filled when a runner's on it, and beside it the count (balls, strikes) and the outs. */
@Composable
fun LiveDiamond(d: Diamond) {
    val ui = LocalUi.current
    val on = ui.cs.primary
    val off = ui.cs.outlineVariant
    val runners = listOfNotNull("first".takeIf { d.first }, "second".takeIf { d.second }, "third".takeIf { d.third })
    Row(Modifier.fillMaxWidth().listInset().padding(vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = (if (runners.isEmpty()) "Bases empty" else "Runners on " + runners.joinToString(" and ")) + ", ${d.balls}-${d.strikes}, ${d.outs} out" },
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(84.dp)) {
            val s = size.width; val b = s * 0.2f
            // second at the top, first on the right, third on the left: diamonds (squares turned 45°)
            fun base(cx: Float, cy: Float, filled: Boolean) = rotate(45f, Offset(cx, cy)) {
                val tl = Offset(cx - b / 2, cy - b / 2)
                if (filled) drawRect(on, tl, Size(b, b)) else drawRect(off, tl, Size(b, b), style = Stroke(2.dp.toPx()))
            }
            base(s / 2, s * 0.2f, d.second)
            base(s * 0.8f, s * 0.5f, d.first)
            base(s * 0.2f, s * 0.5f, d.third)
            drawCircle(off, 3.dp.toPx(), Offset(s / 2, s * 0.85f))
        }
        Column(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Dots("Balls", d.balls, 4, on, off)
            Dots("Strikes", d.strikes, 3, on, off)
            Dots("Outs", d.outs, 3, ui.cs.error, off)
        }
    }
}

@Composable
private fun Dots(label: String, n: Int, of: Int, on: Color, off: Color) {
    val ui = LocalUi.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 13f, ui.cs.onSurfaceVariant, ui.semibold, Modifier.width(64.dp), maxLines = 1)
        repeat(of - 1) { i -> Box(Modifier.padding(end = 6.dp).size(12.dp).clip(CircleShape).background(if (i < n) on else off)) }
    }
}

/**
 * A hockey rink with every shot on goal so far, each where it was taken, in its side's colour (a goal bigger, ringed): the
 * away side shooting at the left net, the home side at the right, as ESPN's coordinates are turned (EspnParse.rinkShots).
 * Under it, each side's shots and goals.
 */
@Composable
fun LiveRink(g: Game, shots: List<RinkShot>) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    val ice = ui.cs.surfaceContainerHighest
    val lines = ui.cs.outlineVariant
    val red = ui.cs.error.copy(alpha = 0.55f)
    val blue = ui.cs.tertiary.copy(alpha = 0.7f)
    val ring = ui.cs.onSurface
    fun tally(id: String?) = shots.filter { it.teamId == id }.let { s -> s.size to s.count { it.goal } }
    val away = tally(g.away?.id); val home = tally(g.home?.id)
    fun words(t: Pair<Int, Int>) = "${t.first} ${if (t.first == 1) "shot" else "shots"} · ${t.second} ${if (t.second == 1) "goal" else "goals"}"
    Column(Modifier.fillMaxWidth().listInset().padding(vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = "Shots on goal: ${g.away?.name ?: "Away"} ${words(away)}, ${g.home?.name ?: "Home"} ${words(home)}" }) {
        // the rink is 200 by 85 feet
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(maxWidth * (85f / 200f))) {
                // a little in from the edges, so a shot on the boards or a sideline shows whole
                inset(4.dp.toPx()) {
                    val w = size.width; val h = size.height
                    fun px(x: Float) = w * (x + 100f) / 200f
                    fun py(y: Float) = h * (42.5f - y) / 85f
                    val ft = w / 200f
                    val corner = androidx.compose.ui.geometry.CornerRadius(28 * ft)
                    drawRoundRect(ice, cornerRadius = corner)
                    // the blue lines, centre red line and goal lines
                    listOf(-25f, 25f).forEach { drawLine(blue, Offset(px(it), 0f), Offset(px(it), h), 2 * ft) }
                    drawLine(red, Offset(px(0f), 0f), Offset(px(0f), h), 2 * ft)
                    listOf(-89f, 89f).forEach { drawLine(red, Offset(px(it), py(36f)), Offset(px(it), py(-36f)), 1.dp.toPx()) }
                    // the faceoff circles: centre ice and two at each end
                    drawCircle(blue, 15 * ft, Offset(px(0f), py(0f)), style = Stroke(1.dp.toPx()))
                    for (x in listOf(-69f, 69f)) for (y in listOf(-22f, 22f)) drawCircle(red, 15 * ft, Offset(px(x), py(y)), style = Stroke(1.dp.toPx()))
                    // the creases and nets
                    for (side in listOf(-1f, 1f)) {
                        drawArc(blue.copy(alpha = 0.25f), if (side < 0) -90f else 90f, 180f, true,
                            topLeft = Offset(px(89f * side) - 6 * ft, py(6f)), size = Size(12 * ft, 12 * ft))
                        drawRect(lines, Offset(if (side < 0) px(-89f) - 4 * ft else px(89f), py(3f)), Size(4 * ft, 6 * ft), style = Stroke(1.dp.toPx()))
                    }
                    drawRoundRect(lines, cornerRadius = corner, style = Stroke(1.5.dp.toPx()))
                    // the shots, then the goals over them
                    for (s in shots.filter { !it.goal }) drawCircle((if (s.teamId == g.home?.id) hc else ac).copy(alpha = 0.75f), 3.dp.toPx(), Offset(px(s.x), py(s.y)))
                    for (s in shots.filter { it.goal }) {
                        val c = Offset(px(s.x), py(s.y))
                        drawCircle(if (s.teamId == g.home?.id) hc else ac, 6.dp.toPx(), c)
                        drawCircle(ring, 6.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
                    }
                }
            }
        }
        TallyRow(g, words(away), words(home))
    }
}

/** Under a board: each side's numbers under its end, the away side's on the left with its logo, the home side's on the right. */
@Composable
private fun TallyRow(g: Game, away: String, home: String) {
    val ui = LocalUi.current
    // each side half the width, wrapping to a second line rather than cutting the other's numbers off
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(g.away?.logo, g.away?.name ?: "", 18.dp, Modifier.padding(end = 8.dp))
        Txt(away, 13f, ui.cs.onSurface, ui.semibold, Modifier.weight(1f), maxLines = 2, lineHeight = 17f)
        Txt(home, 13f, ui.cs.onSurface, ui.semibold, Modifier.weight(1f).padding(start = 8.dp), maxLines = 2, align = androidx.compose.ui.text.style.TextAlign.End, lineHeight = 17f)
        Logo(g.home?.logo, g.home?.name ?: "", 18.dp, Modifier.padding(start = 8.dp))
    }
}

/**
 * A basketball court with every shot from the field so far, each where it was taken, in its side's colour: made shots
 * filled, misses hollow; the away side shooting at the left basket, the home side at the right (EspnParse.courtShots).
 * Under it, each side's field goals and threes.
 */
@Composable
fun LiveCourt(g: Game, shots: List<CourtShot>) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    val floor = ui.cs.surfaceContainerHighest
    val lines = ui.cs.outlineVariant
    fun tally(id: String?) = shots.filter { it.teamId == id }.let { s -> "FG ${s.count { it.made }}/${s.size} · 3PT ${s.count { it.made && it.three }}/${s.count { it.three }}" }
    val away = tally(g.away?.id); val home = tally(g.home?.id)
    Column(Modifier.fillMaxWidth().listInset().padding(vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = "Shots: ${g.away?.name ?: "Away"} $away, ${g.home?.name ?: "Home"} $home" }) {
        // the court is 94 by 50 feet
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(maxWidth * (50f / 94f))) {
                // a little in from the edges, so a shot on the boards or a sideline shows whole
                inset(4.dp.toPx()) {
                    val w = size.width; val h = size.height; val ft = w / 94f
                    fun at(along: Float, across: Float) = Offset(along * ft, across * ft)
                    val stroke = Stroke(1.dp.toPx())
                    drawRoundRect(floor, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                    drawLine(lines, at(47f, 0f), at(47f, 50f), 1.dp.toPx())
                    drawCircle(lines, 6 * ft, at(47f, 25f), style = stroke)
                    // each end: the lane, the free-throw circle, the arc with its corner lines, the backboard and rim
                    val theta = Math.toDegrees(kotlin.math.asin(22.0 / 23.75)).toFloat()
                    for (left in listOf(true, false)) {
                        fun a(d: Float) = if (left) d else 94f - d
                        drawRect(lines, at(minOf(a(0f), a(19f)), 17f), Size(19 * ft, 16 * ft), style = stroke)
                        drawCircle(lines, 6 * ft, at(a(19f), 25f), style = stroke)
                        val corner = 5.25f + 23.75f * kotlin.math.cos(Math.toRadians(theta.toDouble())).toFloat()
                        drawLine(lines, at(a(0f), 3f), at(a(corner), 3f), 1.dp.toPx())
                        drawLine(lines, at(a(0f), 47f), at(a(corner), 47f), 1.dp.toPx())
                        drawArc(lines, if (left) -theta else 180f - theta, 2 * theta, false,
                            topLeft = at(a(5.25f) - 23.75f, 25f - 23.75f), size = Size(47.5f * ft, 47.5f * ft), style = stroke)
                        drawLine(lines, at(a(4f), 22f), at(a(4f), 28f), 2.dp.toPx())
                        drawCircle(lines, 0.75f * ft, at(a(5.25f), 25f), style = stroke)
                    }
                    drawRoundRect(lines, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    // misses hollow, then the made shots filled over them
                    for (s in shots.filter { !it.made }) drawCircle((if (s.teamId == g.home?.id) hc else ac).copy(alpha = 0.7f), 3.dp.toPx(), at(s.along, s.across), style = Stroke(1.5.dp.toPx()))
                    for (s in shots.filter { it.made }) drawCircle(if (s.teamId == g.home?.id) hc else ac, 3.5.dp.toPx(), at(s.along, s.across))
                }
            }
        }
        TallyRow(g, away, home)
    }
}

/**
 * A soccer pitch with every shot so far, each where it was taken, in its side's colour: goals bigger and ringed, shots on
 * target filled, the rest (wide, blocked) hollow; the away side attacking the left goal, the home side the right
 * (EspnParse.pitchShots). Under it, each side's shots, shots on target and goals.
 */
@Composable
fun LivePitch(g: Game, shots: List<PitchShot>) {
    val ui = LocalUi.current
    val (ac, hc) = sideColors(g)
    val grass = ui.cs.surfaceContainerHighest
    val lines = ui.cs.outlineVariant
    val ring = ui.cs.onSurface
    fun tally(id: String?) = shots.filter { it.teamId == id }.let { s ->
        val goals = s.count { it.end == ShotEnd.GOAL }
        "${s.size} ${if (s.size == 1) "shot" else "shots"} · ${s.count { it.end != ShotEnd.OFF_TARGET }} on target · $goals ${if (goals == 1) "goal" else "goals"}"
    }
    val away = tally(g.away?.id); val home = tally(g.home?.id)
    Column(Modifier.fillMaxWidth().listInset().padding(vertical = 6.dp)
        .semantics(mergeDescendants = true) { contentDescription = "Shots: ${g.away?.name ?: "Away"} $away, ${g.home?.name ?: "Home"} $home" }) {
        // a pitch about 105 by 68 metres; ESPN's places are 0..100 each way
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Canvas(Modifier.fillMaxWidth().height(maxWidth * (68f / 105f))) {
                // a little in from the edges, so a shot on the boards or a sideline shows whole
                inset(4.dp.toPx()) {
                    val w = size.width; val h = size.height; val m = w / 105f
                    fun at(x: Float, y: Float) = Offset(w * x / 100f, h * y / 100f)
                    val stroke = Stroke(1.dp.toPx())
                    drawRoundRect(grass, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                    drawLine(lines, at(50f, 0f), at(50f, 100f), 1.dp.toPx())
                    drawCircle(lines, 9.15f * m, at(50f, 50f), style = stroke)
                    drawCircle(lines, 2.dp.toPx(), at(50f, 50f))
                    // each end: the penalty area, the goal area, the penalty spot and the goal (sizes in metres)
                    for (left in listOf(true, false)) {
                        fun box(depth: Float, width: Float) = drawRect(lines, Offset(if (left) 0f else w - depth * m, h / 2 - width * m / 2), Size(depth * m, width * m), style = stroke)
                        box(16.5f, 40.32f); box(5.5f, 18.32f)
                        drawCircle(lines, 2.dp.toPx(), Offset(if (left) 11f * m else w - 11f * m, h / 2))
                        drawLine(ring.copy(alpha = 0.6f), Offset(if (left) 0f else w, h / 2 - 3.66f * m), Offset(if (left) 0f else w, h / 2 + 3.66f * m), 3.dp.toPx())
                    }
                    drawRoundRect(lines, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    fun color(s: PitchShot) = if (s.teamId == g.home?.id) hc else ac
                    for (s in shots.filter { it.end == ShotEnd.OFF_TARGET }) drawCircle(color(s).copy(alpha = 0.7f), 3.dp.toPx(), at(s.x, s.y), style = Stroke(1.5.dp.toPx()))
                    for (s in shots.filter { it.end == ShotEnd.ON_TARGET }) drawCircle(color(s), 3.5.dp.toPx(), at(s.x, s.y))
                    for (s in shots.filter { it.end == ShotEnd.GOAL }) {
                        drawCircle(color(s), 6.dp.toPx(), at(s.x, s.y))
                        drawCircle(ring, 6.dp.toPx(), at(s.x, s.y), style = Stroke(1.5.dp.toPx()))
                    }
                }
            }
        }
        TallyRow(g, away, home)
    }
}

/**
 * A game's scoring by period (ScoresRules.lineScore): each side's logo and abbreviation, a column per period sharing
 * the width (so even extra innings fit without scrolling), then its total in bold.
 */
@Composable
fun LineScoreView(ls: LineScore, g: Game, onSide: (Side) -> Unit) {
    val ui = LocalUi.current
    val line = ui.cs.outlineVariant.copy(alpha = 0.6f)
    @Composable
    fun RowScope.cells(values: List<String>, color: Color, total: String, totalColor: Color, weight: androidx.compose.ui.text.font.FontWeight) {
        values.forEach { Txt(it, 13f, color, weight, Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, scaled = false) }
        Txt(total, 14f, totalColor, ui.extrabold, Modifier.width(36.dp), align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, scaled = false)
    }
    Column(Modifier.fillMaxWidth().listInset().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(84.dp))
            cells(ls.labels, ui.cs.onSurfaceVariant, "T", ui.cs.onSurfaceVariant, ui.bold)
        }
        ls.rows.forEachIndexed { i, (s, periods) ->
            // a side's row opens its page (the team's, or a tennis player's); a doubles pair's has none to open
            Row(Modifier.fillMaxWidth().height(40.dp).drawBehind { drawLine(line, Offset(0f, 0f), Offset(size.width, 0f), 1f) }
                .then(if (canOpen(g, s)) Modifier.touchable { onSide(s) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(84.dp), verticalAlignment = Alignment.CenterVertically) {
                    Logo(s.logo, s.name, 18.dp, Modifier.padding(end = 8.dp))
                    Txt(s.abbrev.ifEmpty { s.short }, 13f, ui.cs.onSurface, ui.semibold, maxLines = 1)
                }
                cells(periods, ui.cs.onSurface, ls.totals[i], ui.cs.onSurface, ui.regular)
            }
        }
    }
}
