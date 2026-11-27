// Home-screen widgets (RemoteViews only): Following (the games you follow), One Team, League Scoreboard and Standings.
// They draw from the saved scores, refreshed by the app while it's open and by the background check while it's not
// (live/Alerts); the refresh button asks for a check now. Tapping a game opens it; the heading opens the app.
package com.jlees.misports.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.jlees.misports.MainActivity
import com.jlees.misports.R
import com.jlees.misports.live.Alerts
import com.jlees.misports.live.Notify
import com.jlees.misports.sports.*
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

class MyTeamsWidget : Base()
class TeamWidget : Base()
class LeagueWidget : Base()
class StandingsWidget : Base()

/** Every widget redraws from saved data on any update; the work happens off the main thread. */
open class Base : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = Widgets.updateAll(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) = Widgets.updateAll(ctx)
    override fun onDeleted(ctx: Context, ids: IntArray) { Widgets.forget(ctx, ids); Widgets.placedChanged(ctx) }
    // the first widget of a kind placed, or the last removed: the background check starts or stops with them
    override fun onEnabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onDisabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Widgets.REFRESH) { Alerts.checkSoon(ctx); return }
        super.onReceive(ctx, intent)
    }
}

object Widgets {
    const val REFRESH = "com.jlees.misports.WIDGET_REFRESH"
    private val worker = Executors.newSingleThreadExecutor()
    /** Standings fetched for widgets: league → (when, tables). Refetched hourly at most. */
    private val standings = HashMap<League, Pair<Long, List<StandingsGroup>>>()

    // ---- what each configurable widget shows: widget id → a team's key ("NBA:13") or a league's name

    private val ser = MapSerializer(String.serializer(), String.serializer())
    fun choice(ctx: Context, id: Int): String? = SportsData.get(ctx).store.read("widgets", ser)?.get(id.toString())
    fun choose(ctx: Context, id: Int, value: String) {
        val store = SportsData.get(ctx).store
        store.write("widgets", ser, store.read("widgets", ser).orEmpty() + (id.toString() to value))
    }
    fun forget(ctx: Context, ids: IntArray) = worker.execute {
        val store = SportsData.get(ctx).store
        store.write("widgets", ser, store.read("widgets", ser).orEmpty() - ids.map { it.toString() }.toSet())
    }

    /** Whether any widget is on the home screen; worked out once and kept until one is added or removed. */
    @Volatile private var placed: Boolean? = null
    fun anyPlaced(ctx: Context): Boolean = placed ?: run {
        val mgr = AppWidgetManager.getInstance(ctx)
        listOf(MyTeamsWidget::class.java, TeamWidget::class.java, LeagueWidget::class.java, StandingsWidget::class.java)
            .any { mgr.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }.also { placed = it }
    }

    /** A widget was added or removed: count again, and start or stop the background check to match. */
    fun placedChanged(ctx: Context) {
        val app = ctx.applicationContext
        placed = null
        worker.execute { runCatching { Alerts.schedule(app, SportsData.get(app).settings) } }
    }

    /** Redraws every widget (off the main thread; safe to call from anywhere, as often as data changes; nothing when none are placed). */
    fun updateAll(ctx: Context) {
        val app = ctx.applicationContext
        if (placed == false) return
        worker.execute { runCatching { if (anyPlaced(app)) draw(app) } }
    }

    private fun draw(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        fun ids(c: Class<*>) = mgr.getAppWidgetIds(ComponentName(ctx, c))
        val all = ids(MyTeamsWidget::class.java).size + ids(TeamWidget::class.java).size + ids(LeagueWidget::class.java).size + ids(StandingsWidget::class.java).size
        if (all == 0) return
        val d = SportsData.get(ctx)
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val h24 = android.text.format.DateFormat.is24HourFormat(ctx)
        fun gamesOf(l: League) = (listOf(today.minusDays(1), today, today.plusDays(1))).flatMap { d.scores[l, it]?.games.orEmpty() }
        fun updated(boards: List<Scoreboard?>) = boards.filterNotNull().minOfOrNull { it.fetchedAt }?.let { updatedAgo(it, System.currentTimeMillis()).removePrefix("Updated ") }

        for (id in ids(MyTeamsWidget::class.java)) {
            val follows = d.follows.all
            // today's games you follow, and for each team and player with none today their most relevant game: on
            // now, else the next, else the latest
            val todays = follows.leagueSet().flatMap { l -> onDay(d.scores[l, today]?.games.orEmpty(), today, zone) }.filter { follows.shows(it) }
            val picks = follows.teams.mapNotNull { t -> pick(gamesOf(t.league).filter { it.involves(t) }, today, zone) } +
                follows.players.mapNotNull { p -> pick(gamesOf(p.league).filter { playerIn(p, it) }, today, zone) }
            val games = homeOrder((todays + picks).distinctBy { "${it.league}:${it.id}" }, follows)
            val v = list(ctx, mgr, id, "Following", "star", updated(follows.leagueSet().map { d.scores[it, today] }))
            fill(ctx, v, mgr, id, games, zone, h24, if (follows.isEmpty) "Nothing Followed Yet" else "No Games")
            mgr.updateAppWidget(id, v)
        }
        for (id in ids(LeagueWidget::class.java)) {
            val league = choice(ctx, id)?.let { runCatching { League.valueOf(it) }.getOrNull() } ?: League.NFL
            val games = homeOrder(onDay(d.scores[league, today]?.games.orEmpty(), today, zone), d.follows.all)
            val v = list(ctx, mgr, id, league.title, league.icon, updated(listOf(d.scores[league, today])))
            fill(ctx, v, mgr, id, games, zone, h24, "No Games Today")
            mgr.updateAppWidget(id, v)
        }
        for (id in ids(StandingsWidget::class.java)) {
            val league = choice(ctx, id)?.let { runCatching { League.valueOf(it) }.getOrNull() } ?: League.NFL
            val held = standings[league]
            val tables = if (held != null && System.currentTimeMillis() - held.first < 3_600_000) held.second
                else runCatching { Espn.standings(league) }.getOrNull()?.also { standings[league] = System.currentTimeMillis() to it } ?: held?.second.orEmpty()
            val v = list(ctx, mgr, id, "${league.short} Standings", "leaderboard", null)
            v.removeAllViews(R.id.rows)
            // the table holding one of your teams, else the first
            val table = tables.firstOrNull { t -> t.rows.any { r -> d.follows.isFollowed(r.team) } } ?: tables.firstOrNull()
            val wins = table?.labels?.indexOf("W") ?: -1; val losses = table?.labels?.indexOf("L") ?: -1
            val extraCol = table?.labels?.indexOfFirst { it == "PTS" || it == "P" || it == "PCT" } ?: -1
            table?.rows?.take(rowsFor(mgr, id, 28)).orEmpty().forEachIndexed { i, r ->
                val row = RemoteViews(ctx.packageName, R.layout.widget_standing_row)
                row.setTextViewText(R.id.rank, "${i + 1}")
                row.setTextViewText(R.id.name, r.team.short.ifEmpty { r.team.name })
                row.setTextViewText(R.id.record, if (wins >= 0 && losses >= 0) "${r.values[wins]}-${r.values[losses]}" else "")
                row.setTextViewText(R.id.extra, if (extraCol >= 0) r.values[extraCol] else "")
                Logos.load(ctx, r.team.logo, 48)?.let { row.setImageViewBitmap(R.id.logo, it) }
                v.addView(R.id.rows, row)
            }
            empty(v, table == null, "No Standings")
            mgr.updateAppWidget(id, v)
        }
        for (id in ids(TeamWidget::class.java)) {
            val key = choice(ctx, id)
            val team = d.follows.teams.firstOrNull { it.key == key } ?: d.follows.teams.firstOrNull()
            val v = RemoteViews(ctx.packageName, R.layout.widget_team)
            v.setOnClickPendingIntent(R.id.root, openApp(ctx))
            if (team == null) { v.setTextViewText(R.id.team, "No Teams Yet"); v.setTextViewText(R.id.score, ""); v.setTextViewText(R.id.status, "Follow a team in mi. Sports") }
            else {
                v.setTextViewText(R.id.team, team.name)
                Logos.load(ctx, team.logo, 96)?.let { v.setImageViewBitmap(R.id.logo, it) }
                val g = pick(gamesOf(team.league).filter { it.involves(team) }, today, zone)
                if (g == null) { v.setTextViewText(R.id.score, ""); v.setTextViewText(R.id.status, "No game soon") }
                else {
                    v.setTextViewText(R.id.score, if (g.state == GameState.PRE) matchup(g, abbrev = true) else scoreText(g))
                    v.setTextViewText(R.id.status, if (g.state == GameState.PRE) "${dayTitle(java.time.Instant.ofEpochMilli(g.start).atZone(zone).toLocalDate(), today)} · ${statusLine(g, zone, h24)}" else g.status)
                    v.setOnClickPendingIntent(R.id.root, Notify.openGame(ctx, g))
                }
            }
            mgr.updateAppWidget(id, v)
        }
    }

    /** A team's game worth showing: one on now, else today's, else the next to come, else the latest. */
    private fun pick(games: List<Game>, today: LocalDate, zone: ZoneId): Game? =
        games.firstOrNull { it.state == GameState.LIVE }
            ?: games.firstOrNull { java.time.Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == today }
            ?: games.filter { it.state == GameState.PRE }.minByOrNull { it.start }
            ?: games.maxByOrNull { it.start }

    /** A list widget's frame: heading (symbol, title, how old, refresh), and taps. */
    private fun list(ctx: Context, mgr: AppWidgetManager, id: Int, title: String, icon: String, updated: String?): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_list)
        v.setTextViewText(R.id.title, title)
        v.setTextViewText(R.id.updated, updated ?: "")
        com.jlees.misports.ui.common.SymbolRes[icon]?.let { v.setImageViewResource(R.id.icon, it) }
        v.setOnClickPendingIntent(R.id.header, openApp(ctx))
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(ctx, id, Intent(ctx, MyTeamsWidget::class.java).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE))
        return v
    }

    private fun fill(ctx: Context, v: RemoteViews, mgr: AppWidgetManager, id: Int, games: List<Game>, zone: ZoneId, h24: Boolean, emptyText: String) {
        v.removeAllViews(R.id.rows)
        games.take(rowsFor(mgr, id, 54)).forEach { g ->
            val row = RemoteViews(ctx.packageName, R.layout.widget_game_row)
            val a = g.away; val h = g.home
            row.setTextViewText(R.id.name1, a?.short ?: g.title ?: "")
            row.setTextViewText(R.id.name2, h?.short ?: "")
            row.setTextViewText(R.id.score1, if (g.state == GameState.PRE) "" else a?.score ?: "")
            row.setTextViewText(R.id.score2, if (g.state == GameState.PRE) "" else h?.score ?: "")
            Logos.load(ctx, a?.logo, 48)?.let { row.setImageViewBitmap(R.id.logo1, it) }
            Logos.load(ctx, h?.logo, 48)?.let { row.setImageViewBitmap(R.id.logo2, it) }
            row.setTextViewText(R.id.status, statusLine(g, zone, h24))
            row.setTextColor(R.id.status, ctx.getColor(if (g.state == GameState.LIVE) R.color.widget_accent else R.color.widget_subtext))
            row.setOnClickPendingIntent(R.id.row, Notify.openGame(ctx, g))
            v.addView(R.id.rows, row)
        }
        empty(v, games.isEmpty(), emptyText)
    }

    private fun empty(v: RemoteViews, isEmpty: Boolean, text: String) {
        v.setViewVisibility(R.id.empty, if (isEmpty) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.rows, if (isEmpty) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.empty_text, text)
    }

    /** How many rows of [rowDp] fit the widget's current height (under its 60dp heading). */
    private fun rowsFor(mgr: AppWidgetManager, id: Int, rowDp: Int): Int {
        val h = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
        return ((h - 60) / rowDp).coerceIn(1, 12)
    }

    private fun openApp(ctx: Context) = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
