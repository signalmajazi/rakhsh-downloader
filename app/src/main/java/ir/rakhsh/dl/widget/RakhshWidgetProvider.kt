package ir.rakhsh.dl.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.widget.RemoteViews
import ir.rakhsh.dl.MainActivity
import ir.rakhsh.dl.R
import ir.rakhsh.dl.RakhshApp
import ir.rakhsh.dl.util.formatResource
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * A small status tile for the home screen: how many files are moving and how fast.
 *
 * It reads the same live flow the UI uses, so it never needs a separate sync path.
 */
class RakhshWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> render(context, appWidgetManager, id) }
        observe(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        observe(context)
    }

    companion object {
        private var observing = false

        private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_rakhsh)

            views.setOnClickPendingIntent(R.id.widget_root, openApp(context))

            val container = (context.applicationContext as? RakhshApp)?.container
            val live = container?.manager?.live?.value.orEmpty()

            val active = live.size
            val speed = live.values.sumOf { it.speedBps }
            val downloaded = live.values.sumOf { it.downloaded }
            val total = live.values.sumOf { it.total.coerceAtLeast(0) }

            views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
            views.setTextViewText(
                R.id.widget_status,
                when {
                    active == 0 -> context.getString(R.string.widget_idle)
                    else -> formatResource(context, R.string.widget_active, active, ltr(formatSpeed(speed)))
                },
            )

            val percent = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
            val paused = container?.manager?.pausedAll?.value == true
            views.setImageViewBitmap(
                R.id.widget_ring,
                ringBitmap(context, percent, active > 0, paused),
            )

            manager.updateAppWidget(widgetId, views)
        }

        /**
         * Draws the same round dial as the in-app header card: fine tick marks, a teal-to-blue
         * sweep with a dot at its tip, and the percentage sitting inside the ring.
         */
        private fun ringBitmap(context: Context, percent: Int, active: Boolean, paused: Boolean): Bitmap {
            val size = (66 * context.resources.displayMetrics.density).toInt().coerceAtLeast(64)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val center = size / 2f
            val stroke = size * 0.075f
            val tickInset = size * 0.085f
            val radius = center - tickInset - stroke
            val teal = if (paused || !active) Color.parseColor("#9AA9BC") else Color.parseColor("#2DD4BF")
            val blue = if (paused || !active) Color.parseColor("#9AA9BC") else Color.parseColor("#4D8DFF")
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#40FFFFFF")
                style = Paint.Style.STROKE
                strokeWidth = stroke
            }
            val ticks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#59FFFFFF")
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
            for (i in 0 until 72) {
                val major = i % 6 == 0
                val angle = Math.toRadians(i * 5.0 - 90.0)
                val dirX = Math.cos(angle).toFloat()
                val dirY = Math.sin(angle).toFloat()
                val inner = radius + stroke / 2f + size * 0.022f
                val outer = inner + if (major) size * 0.045f else size * 0.022f
                ticks.strokeWidth = if (major) size * 0.012f else size * 0.008f
                ticks.alpha = if (major) 150 else 80
                canvas.drawLine(
                    center + dirX * inner,
                    center + dirY * inner,
                    center + dirX * outer,
                    center + dirY * outer,
                    ticks,
                )
            }
            canvas.drawCircle(center, center, radius, track)

            if (percent > 0) {
                val rect = RectF(center - radius, center - radius, center + radius, center + radius)
                val sweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeCap = Paint.Cap.ROUND
                    shader = SweepGradient(center, center, intArrayOf(teal, blue, teal), floatArrayOf(0f, 0.5f, 1f))
                }
                canvas.drawArc(rect, -90f, percent * 3.6f, false, sweep)
                val tip = Math.toRadians(-90.0 + percent * 3.6)
                val tipX = center + radius * Math.cos(tip).toFloat()
                val tipY = center + radius * Math.sin(tip).toFloat()
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                canvas.drawCircle(tipX, tipY, stroke * 0.9f, dot)
                dot.color = blue
                canvas.drawCircle(tipX, tipY, stroke * 0.65f, dot)
            }

            // Soft inner wash and hairline so the centre reads as glass.
            val inner = radius * 0.72f
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(
                    center, center, inner,
                    intArrayOf(Color.argb(64, 45, 212, 191), Color.argb(12, 45, 212, 191), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.7f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(center, center, inner, glow)
            val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(80, 45, 212, 191)
                style = Paint.Style.STROKE
                strokeWidth = size * 0.014f
            }
            canvas.drawCircle(center, center, inner, hairline)

            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = size * 0.22f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val baseline = center - (label.descent() + label.ascent()) / 2f
            canvas.drawText("$percent%", center, baseline, label)
            return bitmap
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** One collector for all widget instances, started the first time a widget appears. */
        private fun observe(context: Context) {
            if (observing) return
            val app = context.applicationContext as? RakhshApp ?: return
            observing = true

            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                combine(app.container.manager.live, app.container.manager.pausedAll) { _, _ -> Unit }
                    .collect { refreshAll(app) }
            }
        }

        private fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, RakhshWidgetProvider::class.java),
            )
            ids.forEach { id -> render(context, manager, id) }
        }
    }
}
