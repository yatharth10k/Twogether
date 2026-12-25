package app.twogether.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.View
import android.widget.RemoteViews
import app.twogether.MainActivity
import app.twogether.R
import app.twogether.photo.PhotoCache
import app.twogether.ui.theme.ThemeSettings
import app.twogether.time.Day
import java.time.ZonedDateTime
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws the widget: the MOST RECENT photo from her today, filling the widget.
 *
 * Call [refresh] from anywhere whenever today's photos on this phone change.
 * All drawing happens on one background thread, one update at a time, in the
 * order requested, so the last request always wins.
 */
object WidgetUpdater {
    const val ACTION_MIDNIGHT = "app.twogether.widget.MIDNIGHT"

    private val worker = Executors.newSingleThreadExecutor()

    /** Redraw every Twogether widget on the home screen (in the background). */
    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute { refreshNow(app) }
    }

    /** For the widget provider: run [work] on the widget thread, then call [done]. */
    fun runInBackground(work: () -> Unit, done: () -> Unit) {
        worker.execute {
            try {
                work()
            } finally {
                done()
            }
        }
    }

    fun refreshNow(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, PhotoWidgetProvider::class.java))
        if (ids.isEmpty()) return
        update(context, manager, ids)
    }

    /** Must run on the widget thread (via [refresh] or [runInBackground]). */
    fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Newest first, straight from the private cache: the same list the app shows.
        val today = PhotoCache(context).list(Day.today(), PhotoCache.Kind.RECEIVED)
        ids.forEach { id -> manager.updateAppWidget(id, buildViews(context, manager, id, today)) }
        scheduleMidnight(context)
    }

    private fun buildViews(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        today: List<PhotoCache.Entry>,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_photos).apply {
        setOnClickPendingIntent(R.id.widget_root, openSendIntent(context))
        // Theme set to Light or Dark in the app: use those colours, not the phone's.
        ThemeSettings.forcedDark(context)?.let { dark -> applyTheme(this, dark) }

        val latest = today.firstOrNull()
        val bitmap = latest?.let { loadPhoto(context, it, widgetSizePx(context, manager, widgetId)) }
        if (latest == null || bitmap == null) {
            setViewVisibility(R.id.empty, View.VISIBLE)
            setViewVisibility(R.id.photo, View.GONE)
            setViewVisibility(R.id.scrim, View.GONE)
            setViewVisibility(R.id.label, View.GONE)
            setViewVisibility(R.id.more, View.GONE)
            return@apply
        }

        setViewVisibility(R.id.empty, View.GONE)
        setViewVisibility(R.id.photo, View.VISIBLE)
        setImageViewBitmap(R.id.photo, bitmap)
        setViewVisibility(R.id.scrim, View.VISIBLE)
        setViewVisibility(R.id.label, View.VISIBLE)
        setTextViewText(R.id.label, "sent ${Day.time(Date(latest.sentAtMillis))}")
        val others = today.size - 1
        setViewVisibility(R.id.more, if (others > 0) View.VISIBLE else View.GONE)
        setTextViewText(R.id.more, "+$others more today")
    }

    private fun openSendIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_SEND)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * The widget's size right now, in pixels. Launchers report a range; for the
     * current orientation, portrait = (min width × max height), landscape =
     * (max width × min height).
     */
    private fun widgetSizePx(context: Context, manager: AppWidgetManager, widgetId: Int): Pair<Int, Int> {
        val options = manager.getAppWidgetOptions(widgetId)
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val widthDp = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
        ).takeIf { it > 0 } ?: 160
        val heightDp = options.getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
        ).takeIf { it > 0 } ?: 160
        val density = context.resources.displayMetrics.density
        return (widthDp * density).roundToInt() to (heightDp * density).roundToInt()
    }

    /** Explicit light or dark colours (same as values/ and values-night/widget.xml). */
    private fun applyTheme(views: RemoteViews, dark: Boolean) = with(views) {
        setInt(
            R.id.widget_root,
            "setBackgroundResource",
            if (dark) R.drawable.widget_background_dark else R.drawable.widget_background_light,
        )
        setTextColor(R.id.empty_title, if (dark) 0xFFF2DEE1.toInt() else 0xFF3B2A2E.toInt())
        setTextColor(R.id.empty_subtitle, if (dark) 0xFFD8BFC4.toInt() else 0xFF6E5458.toInt())
        setInt(R.id.empty_heart, "setColorFilter", if (dark) 0xFFFFB0C8.toInt() else 0xFFB84A6E.toInt())
    }

    /**
     * The photo cropped to the widget's shape and kept small (≤ 400k pixels,
     * 2 bytes each, so well under the launcher's limits). The ImageView's
     * centerCrop then scales it to fill the widget exactly.
     */
    private fun loadPhoto(context: Context, photo: PhotoCache.Entry, size: Pair<Int, Int>): Bitmap? {
        val (targetW, targetH) = size
        val shrink = minOf(1f, sqrt(MAX_PIXELS / (targetW.toFloat() * targetH)))
        val w = (targetW * shrink).roundToInt().coerceAtLeast(1)
        val h = (targetH * shrink).roundToInt().coerceAtLeast(1)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photo.file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        val source = BitmapFactory.decodeFile(
            photo.file.path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null

        val scale = max(w / source.width.toFloat(), h / source.height.toFloat())
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - source.width * scale) / 2f, (h - source.height * scale) / 2f)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        source.recycle()
        return out
    }

    private const val MAX_PIXELS = 400_000f

    /**
     * At midnight (in AppConfig.DAY_TIME_ZONE) the widget must empty itself even
     * if the app isn't open. This sets a gentle alarm for just after midnight.
     * It may run a few minutes late to save battery, which is fine for this.
     */
    fun scheduleMidnight(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val nextMidnight = ZonedDateTime.now(Day.zone).toLocalDate().plusDays(1)
            .atStartOfDay(Day.zone).toInstant().toEpochMilli() + 5_000
        alarms.setWindow(AlarmManager.RTC, nextMidnight, 10 * 60 * 1000L, midnightIntent(context))
    }

    fun cancelMidnight(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(midnightIntent(context))
    }

    private fun midnightIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, PhotoWidgetProvider::class.java).setAction(ACTION_MIDNIGHT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
