// The home-screen icon's look (Look & Feel › App Icon): the trophy on its near-black background (Dark) or a near-white
// one (Light). Android takes an app's home-screen icon from its launcher entry, so the manifest has one entry per look
// (AppIconDark, AppIconLight, both opening LaunchActivity), and the one picked is the one turned on. (mi-brand §2 "Light
// or dark", copied from mi-notes.)
package com.jlees.misports.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.jlees.misports.MainActivity
import com.jlees.misports.R
import com.jlees.misports.data.AppIconStyle

/** The launcher entry (manifest activity-alias) that shows [style]'s icon (named by the code's package, which the debug
 *  build's applicationId doesn't change). */
private fun entryOf(ctx: Context, style: AppIconStyle) = ComponentName(ctx.packageName, "com.jlees.misports." + when (style) {
    AppIconStyle.DARK -> "AppIconDark"
    AppIconStyle.LIGHT -> "AppIconLight"
})

/** The entry the launcher shows now: Dark until another has been turned on (the manifest's default). */
private fun shownEntry(ctx: Context): ComponentName {
    val light = entryOf(ctx, AppIconStyle.LIGHT)
    return if (ctx.packageManager.getComponentEnabledSetting(light) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) light else entryOf(ctx, AppIconStyle.DARK)
}

/**
 * Turns on [style]'s launcher entry and off the other's, the new one first so mi. Sports always has an icon. Run at
 * launch too (once settings are in, so a restored backup's pick applies), off the main thread.
 */
fun applyAppIcon(ctx: Context, style: AppIconStyle) {
    val pm = ctx.packageManager
    // Android ignores a setting that's already in place, so there's no need to read each one first
    AppIconStyle.entries.sortedBy { it != style }.forEach { s ->
        pm.setComponentEnabledSetting(entryOf(ctx, s), if (s == style) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
    // and the Follow a Team shortcut, under whichever entry is on (Android drops it with the entry it was under)
    ctx.addFollowShortcut()
}

/** [style]'s icon colours: its background, and its foreground drawable (the trophy, its cut-outs in that background). */
fun appIconLook(style: AppIconStyle): Pair<Color, Int> = when (style) {
    AppIconStyle.DARK -> Color(0xFF0D0D0F) to R.drawable.ic_launcher_foreground
    AppIconStyle.LIGHT -> Color(0xFFF5F5F7) to R.drawable.ic_launcher_foreground_light
}

/**
 * An app icon as the home screen shows it, [size] across: [foreground] (a 108dp adaptive-icon layer) on [background],
 * cut to a circle. The layer's 72dp visible part fills the circle, so it's drawn at 1.5 times [size].
 */
@Composable
fun AppIconPreview(foreground: Int, background: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Image(painterResource(foreground), null, Modifier.requiredSize(size * 1.5f))
    }
}

/** "Follow a Team" on the app icon (long-press it), opening what the + opens, under the entry the launcher shows. */
fun Context.addFollowShortcut() {
    val sm = getSystemService(ShortcutManager::class.java) ?: return
    val on = shownEntry(this)
    if (sm.dynamicShortcuts.any { it.id == "follow" && it.activity == on }) return
    sm.dynamicShortcuts = listOf(
        ShortcutInfo.Builder(this, "follow").setShortLabel("Follow a Team").setActivity(on)
            .setIcon(Icon.createWithResource(this, R.drawable.shortcut_follow))
            .setIntent(Intent(MainActivity.FOLLOW, null, this, MainActivity::class.java)).build(),
    )
}

/** Where the launcher entries lead: straight on to MainActivity, in mi. Sports' own task. Android removes the task an
 *  entry opened when that entry is turned off, which would close mi. Sports the moment its icon is changed; this one's
 *  task is its own (manifest: taskAffinity "") and is gone as soon as it has handed on. */
class LaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
