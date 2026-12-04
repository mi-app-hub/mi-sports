// Settings › Alerts › Score Delay: how many minutes scores are held back in notifications (Big Moments, Final Scores, the
// live notification), so they don't spoil a stream that runs behind; and Specific Delays, a page of every team, player
// and league you follow, each using the global delay or one of its own (the longer of two teams' wins in their game:
// scoreDelayFor in ScoresRules).
package com.jlees.misports.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jlees.misports.SportsViewModel
import com.jlees.misports.data.MAX_SCORE_DELAY
import com.jlees.misports.sports.*
import com.jlees.misports.ui.common.*

/** "Off", "1 min", "5 min". */
internal fun minutes(n: Int) = if (n <= 0) "Off" else "$n min"

@Composable
internal fun ScoreDelayItem(vm: SportsViewModel) =
    StepSliderItem("timer", "Score Delay", "Hold scores back in notifications so they don't spoil a stream", vm.settings.scoreDelay, 0..MAX_SCORE_DELAY, ::minutes) {
        vm.updateSettings { copy(scoreDelay = it) }
    }

@Composable
internal fun SpecificDelaysItem(vm: SportsViewModel) {
    val ui = LocalUi.current
    val open = LocalSettingsNav.current
    val count = delayEntries(vm.follows.all).count { it.key in vm.settings.scoreDelays }
    Item("groups", "Specific Delays", if (count == 0) "None yet" else if (count == 1) "1 with its own delay" else "$count with their own delay",
        onClick = { open(SettingsSubPage("delays", "Specific Delays", "timer") { SpecificDelays(vm) }) },
        trailing = { Sym("chevron_right", 22f, ui.cs.onSurfaceVariant) })
}

/** Something that can have a delay of its own: its key ([delayKey]), name, what it is, and its picture or symbol. */
private class DelayEntry(val key: String, val name: String, val detail: String?, val image: String?, val round: Boolean, val icon: String)

/** Every team, player and league you follow (a team's or player's league too), in that order. */
private fun delayEntries(f: Follows): List<DelayEntry> =
    f.teams.map { DelayEntry(delayKey(it), it.short.ifEmpty { it.name }, it.league.short, it.logo, false, it.league.icon) } +
        f.players.map { DelayEntry(delayKey(it), it.name, it.teamName ?: it.league.short, it.photo ?: headshotUrl(it.league, it.id), true, it.league.icon) } +
        f.leagueSet().map { DelayEntry(delayKey(it), it.title, null, null, false, it.icon) }

@Composable
private fun SpecificDelays(vm: SportsViewModel) {
    val entries = delayEntries(vm.follows.all)
    val own = vm.settings.scoreDelays
    var open by remember { mutableStateOf<String?>(null) }
    // which have their own delay, as it stood when the open row was opened: a row being set doesn't jump to the other
    // list under the finger (they're sorted again once it closes)
    val frozen = remember(open) { own.keys.toSet() }
    val ownKeys = if (open == null) own.keys else frozen
    if (entries.isEmpty()) { EmptyState("star", "Nothing Followed Yet"); return }
    fun set(key: String, n: Int?) = vm.updateSettings { copy(scoreDelays = if (n == null) scoreDelays - key else scoreDelays + (key to n)) }
    val (mine, rest) = entries.partition { it.key in ownKeys }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = sheetPillSpace())) {
        listOf("Own Delay" to mine, "Following" to rest).forEach { (heading, list) ->
            if (list.isEmpty()) return@forEach
            item(key = "h:$heading") { SectionHeader(null, heading) }
            items(list, key = { it.key }) { e ->
                val i = list.indexOf(e)
                Box(Modifier.segment(i, list.size)) {
                    val row = @Composable { DelayRow(e, own[e.key], vm.settings.scoreDelay, open == e.key, { open = if (open == e.key) null else e.key }) { n -> set(e.key, n) } }
                    // one of its own: swiping it back to the global delay, with Undo
                    if (e.key in own) SwipeActionRow(onDelete = {
                        val was = own[e.key]
                        set(e.key, null)
                        Notices.current = Undo("${e.name} set to Global") { set(e.key, was) }
                    }, label = "Use Global") { row() } else row()
                }
            }
        }
    }
}

@Composable
private fun DelayRow(e: DelayEntry, own: Int?, global: Int, open: Boolean, onClick: () -> Unit, onSet: (Int?) -> Unit) {
    val ui = LocalUi.current
    Item(
        e.icon, e.name, e.detail, onClick = onClick,
        leading = e.image?.let { img -> { Logo(img, e.name, 40.dp, round = e.round) } },
        trailing = { Txt(own?.let(::minutes) ?: "Global (${minutes(global)})", 14f, if (own != null) ui.cs.primary else ui.cs.onSurfaceVariant, ui.bold, scaled = false) },
        below = if (!open) null else {
            {
                Column {
                    StepSlider(own ?: global, 0..MAX_SCORE_DELAY, ::minutes) { onSet(it) }
                    if (own != null) TextButton(onClick = { onSet(null) }) { Txt("Use Global", 14f, ui.cs.primary, ui.bold) }
                }
            }
        },
    )
}
