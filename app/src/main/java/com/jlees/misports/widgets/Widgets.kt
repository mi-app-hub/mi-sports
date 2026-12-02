// Home-screen widgets (RemoteViews only): Following, Team, Player and League scroll through days of games, past and
// future, as the home timeline does (WidgetRules, WidgetData, their rows from WidgetListService); Standings shows a
// league's table. They draw from saved scores, refreshed by the app while it's open and by the background check while
// it's not (live/Alerts), fetching what they need beyond those (a team's season); the refresh button asks for all of it
// again now. Tapping a game opens it; the heading opens the app.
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
import com.jlees.misports.sports.*
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

class MyTeamsWidget : Base()
class TeamWidget : Base()
class LeagueWidget : Base()
class PlayerWidget : Base()
class StandingsWidget : Base()

/** Every widget redraws from saved data on any update; the work happens off the main thread. */
open class Base : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { Widgets.updateAll(ctx) }
    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) { Widgets.updateAll(ctx) }
    override fun onDeleted(ctx: Context, ids: IntArray) { Widgets.forget(ctx, ids); Widgets.placedChanged(ctx) }
    // the first widget of a kind placed, or the last removed: the background check starts or stops with them
    override fun onEnabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onDisabled(ctx: Context) = Widgets.placedChanged(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        // refresh: the seasons kept fetched again, the lists redrawn, and a check for the latest scores
        if (intent.action == Widgets.REFRESH) { com.jlees.misports.catalog.Catalog.forgetSeasons(); Widgets.updateAll(ctx); Alerts.checkSoon(ctx); return }
        if (intent.action == Widgets.TODAY) { Widgets.goToday(ctx, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)); return }
        super.onReceive(ctx, intent)
    }
}

object Widgets {
    const val REFRESH = "com.jlees.misports.WIDGET_REFRESH"
    const val TODAY = "com.jlees.misports.WIDGET_TODAY"
    private val worker = Executors.newSingleThreadExecutor()
    /** For a scroll sent once a widget's list has loaded. */
    private val later = Executors.newSingleThreadScheduledExecutor()
    /** Standings fetched for widgets, hourly at most. */
    private val standings = Expiring<League, List<StandingsGroup>>(3_600_000L)

    // ---- what each configurable widget shows: widget id → a team's key ("NBA:13") or a league's name

    private val ser = MapSerializer(String.serializer(), String.serializer())
    fun choice(ctx: Context, id: Int): String? = SportsData.get(ctx).store.read("widgets", ser)?.get(id.toString())
    fun choose(ctx: Context, id: Int, value: String) {
        val store = SportsData.get(ctx).store
        store.write("widgets", ser, store.read("widgets", ser).orEmpty() + (id.toString() to value))
        opened.remove(id) // a new widget is drawn once before its setup is done, so it opens at today again with its pick
    }
    fun forget(ctx: Context, ids: IntArray) = worker.execute {
        ids.forEach { rows.remove(it); opened.remove(it); anchorDue.remove(it); drawn.remove(it) } // what was kept for drawing it goes too
        val store = SportsData.get(ctx).store
        store.write("widgets", ser, store.read("widgets", ser).orEmpty() - ids.map { it.toString() }.toSet())
    }

    /** The league a League or Standings widget shows (the NFL until one is chosen). */
    private fun leagueOf(ctx: Context, id: Int) = choice(ctx, id)?.let { runCatching { League.valueOf(it) }.getOrNull() } ?: League.NFL

    /** The leagues League widgets show: the background check fetches them, followed or not. */
    fun scoreboardLeagues(ctx: Context): List<League> =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, LeagueWidget::class.java)).map { leagueOf(ctx, it) }.distinct()

    /** Whether any widget is on the home screen; worked out once and kept until one is added or removed. */
    @Volatile private var placed: Boolean? = null
    fun anyPlaced(ctx: Context): Boolean = placed ?: run {
        val mgr = AppWidgetManager.getInstance(ctx)
        listOf(MyTeamsWidget::class.java, TeamWidget::class.java, PlayerWidget::class.java, LeagueWidget::class.java, StandingsWidget::class.java)
            .any { mgr.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }.also { placed = it }
    }

    /** A widget was added or removed: count again, and start or stop the background check to match. */
    fun placedChanged(ctx: Context) {
        val app = ctx.applicationContext
        placed = null
        worker.execute { runCatching { Alerts.schedule(app, SportsData.get(app).settings) } }
    }

    /**
     * Redraws every widget (off the main thread; safe to call from anywhere, as often as data changes; nothing when none
     * are placed). The returned [java.util.concurrent.Future] lets background work wait for it before it ends.
     */
    fun updateAll(ctx: Context): java.util.concurrent.Future<*>? {
        val app = ctx.applicationContext
        if (placed == false) return null
        return worker.submit { runCatching { if (anyPlaced(app)) draw(app) } }
    }

    private fun draw(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        fun ids(c: Class<*>) = mgr.getAppWidgetIds(ComponentName(ctx, c))
        val d = SportsData.get(ctx)
        // worked out again on each draw: a changed Theme or accent shows at once. The phone switching light or dark has
        // the launcher build the lists again, at their tops: back to today with this draw
        val th = WidgetTheme.of(ctx, d.settings)
        if (theme?.phoneDark != th.phoneDark) opened.clear()
        theme = th
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()

        for (c in listOf(MyTeamsWidget::class.java, TeamWidget::class.java, PlayerWidget::class.java, LeagueWidget::class.java)) for (id in ids(c)) {
            val t = timelineOf(ctx, d, c, id, today, zone)
            rows[id] = t.rows
            val v = list(ctx, mgr, id, t.title, t.icon, t.updated)
            v.setRemoteAdapter(R.id.list, Intent(ctx, WidgetListService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .also { it.data = android.net.Uri.parse(it.toUri(Intent.URI_INTENT_SCHEME)) }) // one list per widget, not shared
            v.setEmptyView(R.id.list, R.id.empty)
            // the Today pill: back to today's heading, from wherever it's been scrolled
            v.setViewVisibility(R.id.today, if (t.rows.isEmpty()) View.GONE else View.VISIBLE)
            theme(ctx).run { tint(v, R.id.today_chip) { it.today }; text(v, R.id.today_text) { it.accent } }
            v.setOnClickPendingIntent(R.id.today, PendingIntent.getBroadcast(ctx, id, Intent(ctx, MyTeamsWidget::class.java).setAction(TODAY)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            v.setTextViewText(R.id.empty_text, t.empty)
            v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java).setAction(MainActivity.OPEN_GAME),
                PendingIntent.FLAG_UPDATE_CURRENT or (if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))) // mutable: each row fills in its game
            // starts on Today, as the feed does (widgetReanchors: placed, set up, a new day, or left alone a while; a redraw
            // otherwise leaves it where it was scrolled): sent when its list loads these rows ([rowsLoaded]), so marked first
            val now = System.currentTimeMillis()
            val anchor = widgetReanchors(opened[id], now)
            if (anchor) { opened[id] = now; anchorDue += id }
            drawn[id] = v
            mgr.updateAppWidget(id, v)
            mgr.notifyAppWidgetViewDataChanged(id, R.id.list)
            if (anchor) toToday(ctx, id, t.rows, 800)
        }
        for (id in ids(StandingsWidget::class.java)) {
            val league = leagueOf(ctx, id)
            val tables = runCatching { standings.get(league) { com.jlees.misports.catalog.Catalog.standings(league) } }.getOrDefault(emptyList())
            val v = list(ctx, mgr, id, "${league.short} Standings", "leaderboard", null)
            v.setViewVisibility(R.id.list, View.GONE) // its rows are added here, not scrolled
            v.removeAllViews(R.id.rows)
            // the table holding one of your teams, else the first
            val table = tables.firstOrNull { t -> t.rows.any { r -> d.follows.isFollowed(r.team) } } ?: tables.firstOrNull()
            val wins = table?.labels?.indexOf("W") ?: -1; val losses = table?.labels?.indexOf("L") ?: -1
            val extraCol = table?.labels?.indexOfFirst { it == "PTS" || it == "P" || it == "PCT" } ?: -1
            table?.rows?.take((listDp(mgr, id) / 28).coerceIn(1, 12)).orEmpty().forEachIndexed { i, r ->
                val row = RemoteViews(ctx.packageName, R.layout.widget_standing_row)
                row.setTextViewText(R.id.rank, "${i + 1}")
                row.setTextViewText(R.id.name, r.team.short.ifEmpty { r.team.name })
                row.setTextViewText(R.id.record, if (wins >= 0 && losses >= 0) "${r.values[wins]}-${r.values[losses]}" else "")
                row.setTextViewText(R.id.extra, if (extraCol >= 0) r.values[extraCol] else "")
                theme(ctx).run { text(row, R.id.name, R.id.record) { it.text }; text(row, R.id.rank, R.id.extra) { it.subtext } }
                Logos.load(ctx, r.team.logo, 48)?.let { row.setImageViewBitmap(R.id.logo, it) }
                v.addView(R.id.rows, row)
            }
            v.setViewVisibility(R.id.empty, if (table == null) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.rows, if (table == null) View.GONE else View.VISIBLE)
            v.setTextViewText(R.id.empty_text, "No Standings")
            mgr.updateAppWidget(id, v)
        }
    }

    /** A widget's frame: heading (symbol, title, how old, refresh), and taps. */
    private fun list(ctx: Context, mgr: AppWidgetManager, id: Int, title: String, icon: String, updated: String?): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_list)
        v.setTextViewText(R.id.title, title)
        v.setTextViewText(R.id.updated, updated ?: "")
        com.jlees.misports.ui.common.SymbolRes[icon]?.let { v.setImageViewResource(R.id.icon, it) }
        theme(ctx).run {
            tint(v, R.id.bg) { it.surface }; tint(v, R.id.icon) { it.accent }; tint(v, R.id.refresh, R.id.empty_icon) { it.subtext }
            text(v, R.id.title) { it.text }; text(v, R.id.updated, R.id.empty_text) { it.subtext }
        }
        v.setOnClickPendingIntent(R.id.header, openApp(ctx))
        v.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(ctx, id, Intent(ctx, MyTeamsWidget::class.java).setAction(REFRESH), PendingIntent.FLAG_IMMUTABLE))
        return v
    }

    /** One game's row: each side's logo, name and score, and the status (live in the accent). */
    fun gameRow(ctx: Context, g: Game, zone: ZoneId, h24: Boolean): RemoteViews {
        val row = RemoteViews(ctx.packageName, R.layout.widget_game_row)
        val a = g.away; val h = g.home
        row.setTextViewText(R.id.name1, a?.short ?: g.title ?: "")
        row.setTextViewText(R.id.name2, h?.short ?: "")
        row.setTextViewText(R.id.score1, if (g.state == GameState.PRE) "" else a?.score ?: "")
        row.setTextViewText(R.id.score2, if (g.state == GameState.PRE) "" else h?.score ?: "")
        // set either way: the list reuses rows' views, and a missing logo would show the last team's
        Logos.load(ctx, a?.logo, 48)?.let { row.setImageViewBitmap(R.id.logo1, it) } ?: row.setImageViewResource(R.id.logo1, 0)
        Logos.load(ctx, h?.logo, 48)?.let { row.setImageViewBitmap(R.id.logo2, it) } ?: row.setImageViewResource(R.id.logo2, 0)
        row.setTextViewText(R.id.status, statusLine(g, zone, h24))
        theme(ctx).run {
            text(row, R.id.name1, R.id.name2, R.id.score1, R.id.score2) { it.text }
            text(row, R.id.status) { if (g.state == GameState.LIVE) it.accent else it.subtext }
        }
        return row
    }

    @Volatile private var theme: WidgetTheme? = null
    /** The colours widgets wear: the app's theme, as of the last draw. */
    internal fun theme(ctx: Context): WidgetTheme = theme ?: WidgetTheme.of(ctx, SportsData.get(ctx).settings).also { theme = it }

    // ---- the scrolling widgets

    /** Each scrolling widget's rows as last drawn, for its list (WidgetListService); worked out again on each draw. */
    private val rows = java.util.concurrent.ConcurrentHashMap<Int, List<WidgetRow>>()
    /** Scrolling widgets to be sent to today when their list next loads its rows. */
    private val anchorDue = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    /**
     * Widget [id]'s list has loaded [rows] (WidgetListService): sends it to today again if that's due. A scroll sent
     * before the list has its rows is lost, and Android holds a widget's updates while the home screen isn't showing,
     * so it's sent both after the draw and here; the same scroll twice is harmless (a row already in view stays put).
     */
    fun rowsLoaded(ctx: Context, id: Int, rows: List<WidgetRow>) { if (anchorDue.remove(id)) toToday(ctx, id, rows, 1200) }

    /** The Today pill: [id]'s list back to today (off the main thread). */
    fun goToday(ctx: Context, id: Int) { val app = ctx.applicationContext; worker.execute { runCatching { toToday(app, id, rowsOf(app, id), 0) } } }

    /**
     * Scrolls [id]'s list, starting in [ms], so today's heading is at its top, from either side. Android scrolls only
     * until the row it's given shows: first to today's heading (from below, that leaves it at the top; from above, at
     * the bottom), then to the last row that fits under it ([anchorRow]: already in view if today's at the top, else
     * scrolled up to the bottom, which brings today to the top). If the first is lost, the second still does it from
     * the top, where a list starts.
     */
    private fun toToday(ctx: Context, id: Int, rows: List<WidgetRow>, ms: Long) {
        val mgr = AppWidgetManager.getInstance(ctx)
        // (8dp to spare, so a row's height being a little off never lifts today's heading out of sight)
        val today = anchorRow(rows, LocalDate.now(), listDp(mgr, id) - 8) ?: return
        fun scroll(to: Int, after: Long) = later.schedule({ runCatching {
            mgr.partiallyUpdateAppWidget(id, RemoteViews(ctx.packageName, R.layout.widget_list).apply { setScrollPosition(R.id.list, to) })
        } }, after, java.util.concurrent.TimeUnit.MILLISECONDS)
        scroll(today.first, ms)
        scroll(today.last, ms + 1000)
        // then the widget as drawn, without the scrolls: Android keeps a widget's partial updates and replays them all
        // whenever the launcher builds it again (holding it to move, resize or set it up), which would scroll it to
        // today each time. Sent whole, the drawing replaces them; the list stays where it is. None kept (the app was
        // closed since it was drawn, and the Today pill started it): drawn again, which replaces them the same way
        later.schedule({ runCatching { drawn[id]?.let { mgr.updateAppWidget(id, it) } ?: updateAll(ctx) } }, ms + 2500, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    /** Each scrolling widget's drawing as last sent whole, to send again in place of the scrolls Android keeps. */
    private val drawn = java.util.concurrent.ConcurrentHashMap<Int, RemoteViews>()

    /** When each scrolling widget last went to today (forgotten when its setup picks again: [choose]). */
    private val opened = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    /** [id]'s rows: as last drawn, else worked out now (the list asking before a draw, after the app was closed). */
    fun rowsOf(ctx: Context, id: Int): List<WidgetRow> = rows[id] ?: run {
        val c = AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className ?: return emptyList()
        val kind = listOf(MyTeamsWidget::class.java, TeamWidget::class.java, PlayerWidget::class.java, LeagueWidget::class.java).firstOrNull { it.name == c } ?: return emptyList()
        timelineOf(ctx, SportsData.get(ctx), kind, id, LocalDate.now(), ZoneId.systemDefault()).rows.also { rows[id] = it }
    }

    private class Timeline(val title: String, val icon: String, val rows: List<WidgetRow>, val empty: String, val updated: String?)

    /** What scrolling widget [id] (of [kind]) shows: its title and symbol, and its days of games. */
    private fun timelineOf(ctx: Context, d: SportsData.Loaded, kind: Class<*>, id: Int, today: LocalDate, zone: ZoneId): Timeline {
        // no games at all (nothing chosen, or none to be had): the empty state, not a lone "No games today"
        fun of(title: String, icon: String, games: List<Game>, empty: String, updated: String? = null): Timeline {
            val r = if (games.isEmpty()) emptyList() else widgetTimeline(games, today, zone)
            return Timeline(title, icon, r, empty, updated)
        }
        fun updated(boards: List<Scoreboard?>) = boards.filterNotNull().minOfOrNull { it.fetchedAt }?.let { updatedAgo(it, System.currentTimeMillis()).removePrefix("Updated ") }
        val follows = d.follows.all
        return when (kind) {
            TeamWidget::class.java -> {
                val team = d.follows.teams.firstOrNull { it.key == choice(ctx, id) } ?: d.follows.teams.firstOrNull()
                if (team == null) of("Team", "groups", emptyList(), "No Teams Yet")
                else of(team.name, team.league.icon, WidgetData.team(team), "No Games Scheduled")
            }
            PlayerWidget::class.java -> {
                val player = d.follows.players.firstOrNull { it.key == choice(ctx, id) } ?: d.follows.players.firstOrNull()
                if (player == null) of("Player", "person", emptyList(), "No Players Yet")
                else of(player.name, player.league.icon, WidgetData.player(d, player), "No Games Scheduled")
            }
            LeagueWidget::class.java -> leagueOf(ctx, id).let { l -> of(l.title, l.icon, WidgetData.league(d, l), "No Games This Week", updated(listOf(d.scores[l, today]))) }
            // Following: a month ahead (a season of every team you follow would be months long; of the past, the list keeps 3 days with games)
            else -> of("Following", "star", inWindow(WidgetData.following(d), today, zone, 14, 30), if (follows.isEmpty) "Nothing Followed Yet" else "No Games Soon",
                updated(follows.leagueSet().map { d.scores[it, today] }))
        }
    }

    /** The height a widget's list or rows have, in dp: the widget's, less its heading (48dp) and padding (20dp). */
    private fun listDp(mgr: AppWidgetManager, id: Int) = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180) - 68

    private fun openApp(ctx: Context) = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
