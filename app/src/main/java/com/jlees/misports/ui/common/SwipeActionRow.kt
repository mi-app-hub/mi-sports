package com.jlees.misports.ui.common

import androidx.compose.ui.semantics.CustomAccessibilityAction

import androidx.compose.ui.semantics.customActions

import androidx.compose.ui.semantics.semantics

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A list row that acts on a swipe left: past a quarter of its width (or a quick fling) the row slides away and
 * [onDelete] runs. Behind it, a red panel with a trash can grows as the row moves, its icon popping once the swipe has
 * gone far enough to act. [label] is what screen readers offer instead of the swipe ("Delete", "Unfollow").
 */
@Composable
fun SwipeActionRow(
    onDelete: () -> Unit, modifier: Modifier = Modifier, label: String = "Delete",
    content: @Composable () -> Unit,
) {
    val ui = LocalUi.current
    val corner = ui.radius.dp // the Library rows' shape (libraryRowShape); a table row's red is rounded the same
    var tx by remember { mutableFloatStateOf(0f) }
    var deleting by remember { mutableStateOf(false) }
    val haptics = LocalHaptics.current
    var armed by remember { mutableStateOf(false) } // past the point where releasing acts: a tick when this changes
    // the spring back runs on its own, not in the drag handler (which would hold the next drag until it ended): grabbing
    // the row again stops it, and the new drag carries on from wherever the row is
    val settleScope = rememberCoroutineScope()
    val settling = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    fun springBack(v: Float) { settling[0] = settleScope.launch { settle(tx, v) { tx = it } } }
    val deleteBg = ui.cs.errorContainer
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wPx = constraints.maxWidth.toFloat()
        val reach = { abs(tx) / (wPx * 0.25f) } // 1 = far enough to act
        Box(Modifier.fillMaxWidth()) {
            // the panel behind the row, uncovered as it slides left
            Box(
                Modifier.matchParentSize().drawBehind {
                    if (tx == 0f) return@drawBehind
                    drawRoundRect(deleteBg.copy(alpha = interp(reach(), listOf(0f, 0.3f), listOf(0.4f, 1f))), cornerRadius = CornerRadius(corner.toPx()))
                },
            ) {
                ActionIcon("delete", ui.cs.onErrorContainer, Modifier.align(Alignment.CenterEnd).padding(end = 24.dp)) {
                    if (tx >= 0) 0f else interp(reach(), listOf(0f, 0.35f, 1f, 1.15f), listOf(0.4f, 1f, 1f, 1.25f))
                }
            }
            Box(
                // screen readers can't swipe: the same action, as an accessibility action on the row
                Modifier.semantics { customActions = listOf(CustomAccessibilityAction(label) { onDelete(); true }) }.offset { IntOffset(tx.roundToInt(), 0) }.draggable(
                    rememberDraggableState { d ->
                        if (deleting) return@rememberDraggableState
                        tx = (tx + d).coerceAtMost(0f)
                        val now = abs(tx) > wPx * 0.25f
                        if (now != armed) { armed = now; haptics?.tick() }
                    },
                    Orientation.Horizontal, enabled = !deleting,
                    onDragStarted = { settling[0]?.cancel() },
                    onDragStopped = { v ->
                        armed = false
                        when {
                            tx < -wPx * 0.25f || (v < -1200f && tx < -wPx * 0.08f) -> {
                                deleting = true
                                animate(tx, -wPx, animationSpec = Motion.exit(200)) { value, _ -> tx = value }
                                onDelete()
                            }
                            else -> springBack(v)
                        }
                    },
                ),
            ) { content() }
        }
    }
}

/**
 * Springs the row back to rest without crossing it: an overshoot would flash the other side's panel (or move a row
 * toward a side that has no action, like history's right).
 */
private suspend fun settle(from: Float, velocity: Float, set: (Float) -> Unit) {
    if (from == 0f) return
    val v = if ((velocity < 0) == (from < 0)) 0f else velocity // a fling away from rest isn't carried into the return
    // no bounce: a table row is see-through, so any wobble would flicker the red behind it
    animate(from, 0f, v, Motion.noBounce()) { value, _ -> set(if (from < 0) value.coerceAtMost(0f) else value.coerceAtLeast(0f)) }
}

/** A swipe action's icon on its panel; [scale] is read at draw time, so swiping never recomposes the row. */
@Composable
private fun ActionIcon(name: String, color: Color, modifier: Modifier, scale: () -> Float) {
    Box(modifier.graphicsLayer { val s = scale(); scaleX = s; scaleY = s; alpha = if (s == 0f) 0f else 1f }, contentAlignment = Alignment.Center) {
        Sym(name, 24f, color)
    }
}

/** Piecewise-linear map of [v] from [input] stops to [output] stops, clamped at both ends. */
fun interp(v: Float, input: List<Float>, output: List<Float>): Float {
    if (v <= input.first()) return output.first()
    if (v >= input.last()) return output.last()
    for (i in 0 until input.size - 1) if (v <= input[i + 1]) {
        val t = (v - input[i]) / (input[i + 1] - input[i])
        return output[i] + (output[i + 1] - output[i]) * t
    }
    return output.last()
}
