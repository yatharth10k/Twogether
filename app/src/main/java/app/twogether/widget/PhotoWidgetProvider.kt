package app.twogether.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * The launcher talks to this when a widget is added, resized, or needs redrawing
 * (also after a reboot), and our midnight alarm lands here too.
 *
 * Drawing decodes a photo, so it runs on a background thread; goAsync() keeps
 * the app alive until it's done.
 */
class PhotoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        inBackground { WidgetUpdater.update(context, manager, ids) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetUpdater.ACTION_MIDNIGHT) inBackground { WidgetUpdater.refreshNow(context) }
    }

    // Resized: re-crop the photo to the new shape.
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle,
    ) {
        inBackground { WidgetUpdater.update(context, manager, intArrayOf(widgetId)) }
    }

    // Last widget removed: no need for the midnight alarm any more.
    override fun onDisabled(context: Context) {
        WidgetUpdater.cancelMidnight(context)
    }

    private fun inBackground(work: () -> Unit) {
        val pending = goAsync()
        WidgetUpdater.runInBackground(work, done = pending::finish)
    }
}
