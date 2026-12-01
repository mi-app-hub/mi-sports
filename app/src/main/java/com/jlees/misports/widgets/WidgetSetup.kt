// Setting up a Team, Player, League or Standings widget: which team, player or league it shows (Android opens this when
// the widget is added, and again from the widget's own "reconfigure").
package com.jlees.misports.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jlees.misports.data.Settings
import com.jlees.misports.sports.League
import com.jlees.misports.sports.Logo
import com.jlees.misports.sports.SportsData
import com.jlees.misports.sports.Team
import com.jlees.misports.ui.MiTheme
import com.jlees.misports.ui.common.*
import com.jlees.misports.ui.settings.Item
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WidgetSetup : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className.orEmpty()
        val teamWidget = provider.endsWith(".TeamWidget")
        val playerWidget = provider.endsWith(".PlayerWidget")
        fun done(value: String) {
            Thread { Widgets.choose(this, id, value); Widgets.updateAll(this) }.start()
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
        setContent {
            var settings by remember { mutableStateOf<Settings?>(null) }
            var teams by remember { mutableStateOf<List<Team>>(emptyList()) }
            var players by remember { mutableStateOf<List<com.jlees.misports.sports.Player>>(emptyList()) }
            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) { SportsData.get(this@WidgetSetup).let { teams = it.follows.teams; players = it.follows.players; settings = it.settings } }
            }
            val s = settings ?: return@setContent
            MiTheme(s, this) {
                val ui = LocalUi.current
                Column(Modifier.fillMaxSize().background(ui.cs.surfaceContainerLow).windowInsetsPadding(WindowInsets.systemBars)) {
                    Txt(if (teamWidget) "Choose a Team" else if (playerWidget) "Choose a Player" else "Choose a League", 28f, ui.cs.onSurface, ui.extrabold, Modifier.padding(start = 24.dp, top = 16.dp, bottom = 16.dp))
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (teamWidget) {
                            if (teams.isEmpty()) item { EmptyState("star", "No Teams Yet") }
                            items(teams, key = { it.key }) { t ->
                                Row(Modifier.fillMaxWidth().listRow().touchable { done(t.key) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Logo(t.logo, t.name, 36.dp)
                                    Txt(t.name, 16f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 15.dp), maxLines = 1)
                                }
                            }
                        } else if (playerWidget) {
                            // the players you follow (a widget for one is picked from them)
                            if (players.isEmpty()) item { EmptyState("person", "No Players Yet") }
                            items(players, key = { it.key }) { p ->
                                Row(Modifier.fillMaxWidth().listRow().touchable { done(p.key) }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Logo(p.photo ?: com.jlees.misports.sports.headshotUrl(p.league, p.id), p.name, 36.dp, round = true)
                                    Txt(p.name, 16f, ui.cs.onSurface, ui.bold, Modifier.padding(start = 15.dp), maxLines = 1)
                                }
                            }
                        } else {
                            // as the Leagues page shows them: a heading per sport, and who plays where the name doesn't say
                            val standings = provider.endsWith("StandingsWidget")
                            League.groups.forEach { (sport, leagues) ->
                                val shown = leagues.filter { it.hasTeams || !standings }
                                if (shown.isNotEmpty()) {
                                    item(key = "h:$sport") { com.jlees.misports.ui.settings.SectionHeader(null, sport) }
                                    items(shown, key = { it.name }) { l -> Box(Modifier.listRow()) { Item(l.icon, l.title, l.gender, onClick = { done(l.name) }) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
