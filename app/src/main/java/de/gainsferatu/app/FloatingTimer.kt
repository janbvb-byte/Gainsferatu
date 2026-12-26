package de.gainsferatu.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.content.edit
import androidx.core.content.res.ResourcesCompat
import androidx.core.net.toUri
import de.gainsferatu.app.ui.clock
import de.gainsferatu.app.ui.restSeconds
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Restzeit der Pause als kleine Kapsel über anderen Apps und auf dem Homescreen.
 * Solange sie zu sehen ist, hält Android die App wach, ein eigener Dienst ist dafür nicht nötig.
 */
object FloatingTimer {
    private const val PREFS = "schwebender_timer"
    private const val OFF = "aus"
    private const val EXPLAINED = "erklaert"
    private const val X = "x"
    private const val Y = "y"

    @SuppressLint("StaticFieldLeak") // Hängt am Application-Context und verschwindet spätestens mit dem Pausenende.
    private var view: TimerView? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wanted(context: Context): Boolean = !prefs(context).getBoolean(OFF, false)

    fun want(context: Context, on: Boolean) = prefs(context).edit { putBoolean(OFF, !on) }

    fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Gefragt wird nur einmal, danach steht der Timer in den Einstellungen. */
    fun shouldExplain(context: Context): Boolean = wanted(context) && !allowed(context) && !prefs(context).getBoolean(EXPLAINED, false)

    fun explained(context: Context) = prefs(context).edit { putBoolean(EXPLAINED, true) }

    /** Android-Seite mit dem Schalter "Über anderen Apps einblenden". */
    fun permissionPage(context: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())

    /** App-Info. Dort gibt man seit Android 15 frei, was für selbst installierte Apps gesperrt ist. */
    fun appInfoPage(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

    fun show(context: Context, startedAt: Long, endsAt: Long) {
        hide()
        val app = context.applicationContext
        if (!wanted(app) || !allowed(app) || endsAt <= System.currentTimeMillis()) return
        val manager = app.getSystemService(WindowManager::class.java)
        val timer = TimerView(app, startedAt, endsAt)
        val saved = prefs(app)
        val params = WindowManager.LayoutParams(
            timer.px(108f).roundToInt(), timer.px(56f).roundToInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val screen = app.resources.displayMetrics
            x = saved.getInt(X, screen.widthPixels - width - timer.px(24f).roundToInt())
            y = saved.getInt(Y, timer.px(150f).roundToInt())
            keepOnScreen(app)
        }
        try {
            manager.addView(timer, params)
            view = timer
        } catch (_: WindowManager.BadTokenException) {
            // Die Erlaubnis kann zwischen Prüfung und Anzeige entzogen werden.
        } catch (_: SecurityException) {
            // Dasselbe auf manchen Geräten.
        }
    }

    fun hide() {
        val shown = view ?: return
        view = null
        shown.context.getSystemService(WindowManager::class.java).removeView(shown)
    }

    internal fun savePosition(context: Context, params: WindowManager.LayoutParams) = prefs(context).edit {
        putInt(X, params.x)
        putInt(Y, params.y)
    }

    /** Nach dem Drehen oder auf einem anderen Bildschirm könnte die gemerkte Stelle außerhalb liegen. */
    internal fun WindowManager.LayoutParams.keepOnScreen(context: Context) {
        val screen = context.resources.displayMetrics
        x = x.coerceIn(0, (screen.widthPixels - width).coerceAtLeast(0))
        y = y.coerceIn(0, (screen.heightPixels - height).coerceAtLeast(0))
    }
}

/** Zeichnet die Kapsel mit dem Ring, der im Uhrzeigersinn abläuft. Auch die Pause im Training sieht so aus. */
class TimerCapsule {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B0A09.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val part = Path()

    fun draw(canvas: Canvas, width: Float, height: Float, stroke: Float, left: Float) {
        rect.set(stroke / 2, stroke / 2, width - stroke / 2, height - stroke / 2)
        val r = rect.height() / 2
        canvas.drawRoundRect(rect, r, r, fill)
        line.strokeWidth = stroke
        line.color = 0xFF443F39.toInt()
        canvas.drawRoundRect(rect, r, r, line)
        // Beginnt oben in der Mitte.
        val ring = Path().apply {
            moveTo(rect.centerX(), rect.top)
            lineTo(rect.right - r, rect.top)
            arcTo(rect.right - 2 * r, rect.top, rect.right, rect.bottom, -90f, 180f, false)
            lineTo(rect.left + r, rect.bottom)
            arcTo(rect.left, rect.top, rect.left + 2 * r, rect.bottom, 90f, 180f, false)
            close()
        }
        val measure = PathMeasure(ring, false)
        part.reset()
        measure.getSegment(0f, measure.length * left.coerceIn(0f, 1f), part, true)
        line.color = 0xFFFF8A7E.toInt()
        canvas.drawPath(part, line)
    }
}

/** Anteil der Pause, der noch übrig ist. */
fun restLeft(startedAt: Long, endsAt: Long, now: Long): Float =
    if (endsAt > startedAt) ((endsAt - now).toFloat() / (endsAt - startedAt)).coerceIn(0f, 1f) else 0f

@SuppressLint("ViewConstructor")
internal class TimerView(context: Context, private val startedAt: Long, private val endsAt: Long) : View(context) {
    private val capsule = TimerCapsule()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EEE3.toInt()
        textAlign = Paint.Align.CENTER
        textSize = px(28f)
        typeface = ResourcesCompat.getFont(context, R.font.barlow_condensed_semibold)
    }
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false

    private val tick = object : Runnable {
        override fun run() {
            if (System.currentTimeMillis() >= endsAt) return FloatingTimer.hide()
            invalidate()
            postDelayed(this, 250)
        }
    }

    init {
        contentDescription = "Restzeit der Pause, öffnet das Training"
    }

    fun px(dp: Float) = dp * resources.displayMetrics.density

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.currentTimeMillis()
        capsule.draw(canvas, width.toFloat(), height.toFloat(), px(3f), restLeft(startedAt, endsAt, now))
        canvas.drawText(clock(restSeconds(endsAt, now)), width / 2f, height / 2f - (text.ascent() + text.descent()) / 2, text)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val params = layoutParams as WindowManager.LayoutParams
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                startX = params.x
                startY = params.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && hypot(dx, dy) < ViewConfiguration.get(context).scaledTouchSlop) return true
                dragging = true
                params.x = startX + dx.roundToInt()
                params.y = startY + dy.roundToInt()
                with(FloatingTimer) { params.keepOnScreen(context) }
                context.getSystemService(WindowManager::class.java).updateViewLayout(this, params)
            }
            MotionEvent.ACTION_UP -> if (dragging) FloatingTimer.savePosition(context, params) else performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
