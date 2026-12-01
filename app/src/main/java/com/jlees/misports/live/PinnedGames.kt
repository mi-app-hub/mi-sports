// Which games are pinned to the notifications right now, for the app to show (a game page's Pin says "Pinned"): those
// the live notification holds (pinned by hand, or up by themselves), those waiting for their start, and those unpinned
// from it. One copy per process: the live notification and the alarms write it, the app reads it.
package com.jlees.misports.live

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object PinnedGames {
    /** Games ("NFL:401…") the live notification has now: pinned by hand, or up by themselves. */
    var now by mutableStateOf(emptySet<String>()); internal set
    /** Games pinned ahead of their start, waiting (later_pins.json). */
    var later by mutableStateOf(emptySet<String>()); internal set
    /** Games unpinned from the notification (unpinned.json, kept a day): not shown again, even when something pins them by itself. */
    var dismissed by mutableStateOf(emptySet<String>()); internal set

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /**
     * Sets them from any thread (the alarms and the background check run on threads of their own): the change is made
     * on the main thread, as state the screen reads should be.
     */
    fun post(later: Set<String>? = null, dismissed: Set<String>? = null) = main.post {
        later?.let { this.later = it }
        dismissed?.let { this.dismissed = it }
    }
}
