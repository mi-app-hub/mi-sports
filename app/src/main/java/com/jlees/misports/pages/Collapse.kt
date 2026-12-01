// A page's big header folding into a slim bar as its list scrolls (a game's score, a player's profile), following the
// finger, and opening again back at the top: the fold's state and its nested scroll ([Collapse]), and the simple
// crossfading header ([CollapsingHeader]). Pages that morph piece by piece (GamePage, PlayerPage) lay out their own.
package com.jlees.misports.pages

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import com.jlees.misports.ui.common.Motion

/**
 * How far the big score has folded away: [offset] px of the [range] between its full height and the slim bar's
 * (measured by CollapsingHeader). Read only in layout and drawing, so following the finger never recomposes.
 */
internal class Collapse {
    companion object {
        /** Kept with its page (folded or not), so going back to it finds the header as it was left. */
        val Saver = androidx.compose.runtime.saveable.Saver<Collapse, Float>(save = { it.offset }, restore = { Collapse().apply { offset = it } })
    }
    var offset by mutableFloatStateOf(0f)
    var range = 0f
    /** 0 open … 1 folded. */
    val progress get() = if (range <= 0f) 0f else (offset / range).coerceIn(0f, 1f)

    /** Settles at [target] (open 0, folded [range]) on a firm spring, from wherever it is. */
    suspend fun settle(target: Float) = androidx.compose.animation.core.animate(offset, target, animationSpec = Motion.noBounce()) { v, _ -> offset = v }

    /**
     * The fold follows the list's scrolling: scrolling up folds it first (1:1 with the finger) and the list scrolls
     * once it's a bar; scrolling down past the list's top opens it again. Let go partway, it settles the way the
     * finger was going (or to the nearer end).
     */
    fun connection() = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            val dy = available.y
            if (dy >= 0f || range == 0f) return Offset.Zero
            val before = offset
            offset = (before - dy).coerceAtMost(range)
            return Offset(0f, before - offset)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
            val dy = available.y
            if (dy <= 0f) return Offset.Zero
            val before = offset
            offset = (before - dy).coerceAtLeast(0f)
            return Offset(0f, before - offset)
        }
        override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
            if (offset > 0f && offset < range) {
                val v = consumed.y + available.y
                settle(when { v < -300f -> range; v > 300f -> 0f; offset > range / 2 -> range; else -> 0f })
            }
            return androidx.compose.ui.unit.Velocity.Zero
        }
    }
}

/**
 * The big score over the slim bar, as tall as the fold leaves it: the big one shrinks a little toward the top and fades
 * out over the first part of the fold, the bar fades in over the rest, sitting at the bottom of what's left.
 */
@Composable
internal fun CollapsingHeader(state: Collapse, full: @Composable () -> Unit, compact: @Composable (tappable: Boolean) -> Unit) {
    // the bar takes taps only once it's mostly there (the big score's buttons are under it until then)
    val barShown by remember { derivedStateOf { state.progress > 0.5f } }
    androidx.compose.ui.layout.Layout(
        content = {
            Box(Modifier.graphicsLayer {
                val p = state.progress
                alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                scaleX = 1f - 0.1f * p; scaleY = scaleX
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }) { full() }
            Box(Modifier.graphicsLayer { alpha = ((state.progress - 0.45f) / 0.55f).coerceIn(0f, 1f) }) { compact(barShown) }
        },
        modifier = Modifier.fillMaxWidth().clipToBounds(),
    ) { parts, c ->
        val loose = c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
        val big = parts[0].measure(loose)
        val bar = parts[1].measure(loose)
        state.range = (big.height - bar.height).coerceAtLeast(0).toFloat()
        val h = (big.height - state.offset.coerceIn(0f, state.range)).toInt()
        layout(c.maxWidth, h) { big.place(0, 0); bar.place(0, h - bar.height) }
    }
}

