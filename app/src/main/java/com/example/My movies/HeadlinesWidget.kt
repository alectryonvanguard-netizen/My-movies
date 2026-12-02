package com.mymovie.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.mymovie.app.MainActivity
import com.mymovie.app.R
import com.mymovie.app.appContainer

/** Home-screen widget with the latest three headlines (from the cached news; refreshed with the alert checks). */
class HeadlinesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { render(context, appWidgetManager, it) }
    }

    companion object {
        fun refreshAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            mgr.getAppWidgetIds(ComponentName(ctx, HeadlinesWidget::class.java)).forEach { render(ctx, mgr, it) }
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_headlines)
            val items = runCatching { ctx.appContainer.news.cached("All").take(3) }.getOrDefault(emptyList())
            listOf(R.id.w_h1, R.id.w_h2, R.id.w_h3).forEachIndexed { i, viewId ->
                rv.setTextViewText(viewId, items.getOrNull(i)?.let { "• ${it.title}" } ?: if (i == 0) "Open My Movie to load headlines" else "")
            }
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            rv.setOnClickPendingIntent(R.id.w_root, open)
            mgr.updateAppWidget(id, rv)
        }
    }
}
