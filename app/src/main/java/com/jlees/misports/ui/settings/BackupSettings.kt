// Settings › Backup & Reset: your teams and settings to one .misportsdata file and back; resetting and wiping.
package com.jlees.misports.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jlees.misports.Ask
import com.jlees.misports.SportsViewModel
import com.jlees.misports.data.DataTransfer
import com.jlees.misports.data.ImportError
import com.jlees.misports.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

fun backupSection(vm: SportsViewModel) = SettingsSection("data", "Backup & Reset", "save", "Back up, restore, reset", listOf(
    SettingsHeading("Backup"),
    SettingsRow("Back Up", "backup export save file teams players leagues follows settings") { BackupItem(vm) },
    SettingsRow("Restore", "restore import load backup file") { RestoreItem(vm) },
    SettingsHeading("Storage"),
    SettingsRow("Refresh Images", "images logos photos headshots cache storage space refresh clear") { RefreshImagesItem() },
    SettingsHeading("Reset"),
    SettingsRow("Reset All Settings", "defaults reset settings") {
        Item("restart_alt", "Reset All Settings", "Back to defaults; what you follow is kept", danger = true, onClick = {
            vm.ask = Ask("Reset All Settings?", "Every setting goes back to its default. What you follow stays as it is. This can't be undone.", "Reset", destructive = true) { vm.resetSettings() }
        })
    },
    SettingsRow("Wipe All Data", "erase delete everything wipe") { WipeItem(vm) },
))

@Composable
private fun WipeItem(vm: SportsViewModel) {
    Item("delete", "Wipe All Data", "Delete everything you follow, saved scores and settings", danger = true, onClick = {
        vm.ask = Ask("Wipe mi. Sports?", "Everything you follow, every saved score and setting will be deleted for good, and mi. Sports will start again as if just installed. This can't be undone.", "Wipe App", destructive = true) { vm.wipeAll() }
    })
}

/**
 * Every logo and photo shown is kept on the phone (sports/Logos.kt); this says how much space that takes, and fetches
 * them all again (a team changing its logo).
 */
@Composable
private fun RefreshImagesItem() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { bytes = withContext(Dispatchers.IO) { com.jlees.misports.sports.Logos.cachedBytes(ctx) } }
    // nothing kept (just refreshed): no size to give
    val size = bytes?.takeIf { it > 0 }?.let { b -> if (b < 1024 * 1024) "${maxOf(1, b / 1024)} KB" else "%.1f MB".format(b / (1024.0 * 1024.0)) }
    Item("image", "Refresh Images", listOfNotNull("Fetch every logo and photo again", size?.let { "$it kept now" }).joinToString(" · "), onClick = {
        scope.launch {
            withContext(Dispatchers.IO) { com.jlees.misports.sports.Logos.clear(ctx) }
            bytes = 0L
            Notices.show("Refreshed images", done = true)
        }
    })
}

@Composable
private fun BackupItem(vm: SportsViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val b = vm.backup()
        scope.launch {
            val err = withContext(Dispatchers.IO) { runCatching { DataTransfer.exportTo(ctx, uri, b) }.exceptionOrNull() }
            Notices.show(if (err == null) "Saved backup" else "Couldn't save the backup", done = err == null)
        }
    }
    Item("upload", "Back Up", "Save what you follow and your settings to a file", onClick = { saver.launch("mi-sports-${LocalDate.now()}.misportsdata") })
}

@Composable
private fun RestoreItem(vm: SportsViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { DataTransfer.import(ctx, uri) } }
                .onSuccess { b ->
                    val n = b.follows.size + b.players.size + b.leagues.size
                    vm.ask = Ask("Restore Backup?", "This replaces your settings and adds ${if (n == 1) "1 follow" else "$n follows"}. What you already follow stays. This can't be undone.", "Restore") { vm.restore(b) }
                }
                .onFailure { e -> vm.ask = Ask((e as? ImportError)?.title ?: "Couldn't Import", (e as? ImportError)?.message ?: "This file couldn't be read.") }
        }
    }
    Item("download", "Restore", "Bring back everything from a backup file", onClick = { opener.launch(arrayOf("*/*")) })
}

