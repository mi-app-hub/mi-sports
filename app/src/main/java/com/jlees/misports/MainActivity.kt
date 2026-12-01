package com.jlees.misports

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.jlees.misports.live.Notify
import com.jlees.misports.sports.League
import com.jlees.misports.ui.App

class MainActivity : ComponentActivity() {
    private val vm: SportsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !vm.ready }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Notify.channels(this)
        vm.start()
        if (savedInstanceState == null) handle(intent)
        setContent { if (vm.ready) App(vm, this) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    /** A notification or widget opening a game, or the Follow a Team shortcut. */
    private fun handle(i: Intent?) {
        when (i?.action) {
            OPEN_GAME -> {
                val league = runCatching { League.valueOf(i.getStringExtra("league") ?: "") }.getOrNull() ?: return
                // any app can send this: an id is letters and digits only, as it goes into ESPN's address
                val id = i.getStringExtra("id")?.takeIf { it.isNotEmpty() && it.all(Char::isLetterOrDigit) } ?: return
                vm.sheet = Sheet.NONE
                vm.open(Page.GamePage(league, id))
            }
            FOLLOW -> vm.searchAll()
        }
    }

    override fun onStart() { super.onStart(); vm.visible = true }
    override fun onStop() { vm.visible = false; vm.saveNow(); super.onStop() }

    companion object {
        const val OPEN_GAME = "com.jlees.misports.OPEN_GAME"
        const val FOLLOW = "com.jlees.misports.FOLLOW"
    }
}
