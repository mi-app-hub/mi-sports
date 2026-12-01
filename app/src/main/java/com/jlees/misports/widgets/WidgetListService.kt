// The rows of a scrolling widget's list (Following, Team, Player, League): Android asks for them as the list scrolls.
// They're worked out once per draw (Widgets.rowsOf), here only drawn: a day's heading, or a game that opens its page.
package com.jlees.misports.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.jlees.misports.R
import com.jlees.misports.sports.dayHeading
import java.time.LocalDate
import java.time.ZoneId

class WidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Factory(applicationContext, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID))

    private class Factory(private val ctx: Context, private val id: Int) : RemoteViewsFactory {
        private var rows: List<WidgetRow> = emptyList()
        override fun onCreate() {}
        override fun onDestroy() {}
        // on a binder thread: fetching here (when the draw's rows aren't kept, after the app was closed) is allowed
        override fun onDataSetChanged() {
            rows = runCatching { Widgets.rowsOf(ctx, id) }.getOrDefault(emptyList())
            Widgets.rowsLoaded(ctx, id, rows) // the list is on screen and has its rows: the moment a scroll to today holds
        }
        override fun getCount() = rows.size
        override fun hasStableIds() = true
        override fun getViewTypeCount() = 3
        override fun getItemId(position: Int): Long = when (val r = rows.getOrNull(position)) {
            is WidgetRow.Day -> r.day.toEpochDay()
            is WidgetRow.Match -> r.game.key.hashCode().toLong() shl 20
            is WidgetRow.Nothing -> -r.day.toEpochDay() - 1
            null -> position.toLong()
        }
        override fun getLoadingView(): RemoteViews? = null

        override fun getViewAt(position: Int): RemoteViews {
            val today = LocalDate.now()
            val theme = Widgets.theme(ctx)
            val v = when (val r = rows.getOrNull(position)) {
                is WidgetRow.Day -> RemoteViews(ctx.packageName, R.layout.widget_day_row).apply {
                    setTextViewText(R.id.day, dayHeading(r.day, today))
                    theme.text(this, R.id.day) { it.accent }
                }
                is WidgetRow.Match -> Widgets.gameRow(ctx, r.game, ZoneId.systemDefault(), android.text.format.DateFormat.is24HourFormat(ctx)).apply {
                    // the list's tap opens the game: its league and id filled into the list's template (Widgets.draw)
                    setOnClickFillInIntent(R.id.row, Intent().putExtra("league", r.game.league.name).putExtra("id", r.game.id))
                }
                is WidgetRow.Nothing -> RemoteViews(ctx.packageName, R.layout.widget_nothing_row).apply { theme.text(this, R.id.nothing) { it.subtext } }
                null -> RemoteViews(ctx.packageName, R.layout.widget_day_row)
            }
            // today's rows on one tinted, rounded section, as the home timeline's today card; set either way on every
            // row, since the list reuses a row's view for another as it scrolls (a today row's tint would stay on)
            val part = todayPart(rows, position, today)
            v.setViewVisibility(R.id.today_bg, if (part == null) android.view.View.GONE else android.view.View.VISIBLE)
            if (part != null) {
                v.setImageViewResource(R.id.today_bg, when (part) {
                    TodayPart.TOP -> R.drawable.widget_today_top; TodayPart.MIDDLE -> R.drawable.widget_today_middle
                    TodayPart.BOTTOM -> R.drawable.widget_today_bottom; TodayPart.ALONE -> R.drawable.widget_today_alone
                })
                theme.tint(v, R.id.today_bg) { it.today }
            }
            return v
        }
    }
}
