package jp.nuits.echomuse.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import jp.nuits.echomuse.board.WeatherKind
import kotlin.math.cos
import kotlin.math.sin

/**
 * Small canvas-drawn weather icon for the weekly forecast panel.
 * Drawn programmatically so it does not depend on emoji/symbol font
 * coverage of the ROM.
 */
class WeatherIconView(context: Context) : View(context) {
    var kind: WeatherKind = WeatherKind.CLOUD
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = 0xFFFFCA28.toInt()
        paint.strokeWidth = r * 0.28f
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 8) {
            val a = Math.PI / 4 * i
            canvas.drawLine(
                cx + cos(a).toFloat() * r * 1.35f, cy + sin(a).toFloat() * r * 1.35f,
                cx + cos(a).toFloat() * r * 1.85f, cy + sin(a).toFloat() * r * 1.85f, paint,
            )
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFD54F.toInt()
        canvas.drawCircle(cx, cy, r, paint)
    }

    /** Cloud blob centered at (cx, cy) with the given width. */
    private fun drawCloud(canvas: Canvas, cx: Float, cy: Float, w: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        val h = w * 0.34f
        canvas.drawCircle(cx - w * 0.26f, cy + h * 0.18f, w * 0.20f, paint)
        canvas.drawCircle(cx - w * 0.02f, cy - h * 0.22f, w * 0.27f, paint)
        canvas.drawCircle(cx + w * 0.24f, cy + h * 0.16f, w * 0.21f, paint)
        val base = RectF(cx - w * 0.46f, cy - h * 0.05f, cx + w * 0.45f, cy + h * 0.52f)
        canvas.drawRoundRect(base, h * 0.5f, h * 0.5f, paint)
    }

    private fun drawRain(canvas: Canvas, cx: Float, top: Float, w: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = 0xFF4FC3F7.toInt()
        paint.strokeWidth = w * 0.07f
        paint.strokeCap = Paint.Cap.ROUND
        for (i in -1..1) {
            val x = cx + i * w * 0.26f
            canvas.drawLine(x, top, x - w * 0.07f, top + w * 0.24f, paint)
        }
    }

    private fun drawSnow(canvas: Canvas, cx: Float, top: Float, w: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        for (i in -1..1) {
            val x = cx + i * w * 0.26f
            canvas.drawCircle(x, top + w * 0.10f, w * 0.055f, paint)
            canvas.drawCircle(x, top + w * 0.28f, w * 0.055f, paint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        when (kind) {
            WeatherKind.SUN -> drawSun(canvas, cx, cy, minOf(w, h) * 0.26f)
            WeatherKind.SUN_CLOUD -> {
                drawSun(canvas, cx - w * 0.16f, cy - h * 0.18f, minOf(w, h) * 0.17f)
                drawCloud(canvas, cx + w * 0.06f, cy + h * 0.14f, w * 0.72f, 0xFFECEFF1.toInt())
            }
            WeatherKind.CLOUD_SUN -> {
                drawSun(canvas, cx + w * 0.20f, cy - h * 0.20f, minOf(w, h) * 0.15f)
                drawCloud(canvas, cx - w * 0.05f, cy + h * 0.12f, w * 0.76f, 0xFFECEFF1.toInt())
            }
            WeatherKind.CLOUD -> drawCloud(canvas, cx, cy - h * 0.05f, w * 0.84f, 0xFFECEFF1.toInt())
            WeatherKind.RAIN -> {
                drawCloud(canvas, cx, cy - h * 0.20f, w * 0.80f, 0xFFCFD8DC.toInt())
                drawRain(canvas, cx, cy + h * 0.14f, w * 0.7f)
            }
            WeatherKind.SNOW -> {
                drawCloud(canvas, cx, cy - h * 0.20f, w * 0.80f, 0xFFECEFF1.toInt())
                drawSnow(canvas, cx, cy + h * 0.12f, w * 0.7f)
            }
            WeatherKind.MIXED -> {
                drawCloud(canvas, cx, cy - h * 0.20f, w * 0.80f, 0xFFCFD8DC.toInt())
                paint.style = Paint.Style.STROKE
                paint.color = 0xFF4FC3F7.toInt()
                paint.strokeWidth = w * 0.05f
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(cx - w * 0.18f, cy + h * 0.14f, cx - w * 0.23f, cy + h * 0.36f, paint)
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                canvas.drawCircle(cx + w * 0.12f, cy + h * 0.22f, w * 0.05f, paint)
                canvas.drawCircle(cx + w * 0.26f, cy + h * 0.30f, w * 0.05f, paint)
            }
        }
    }
}

/**
 * The bottom information band: weather advisories/warnings as a
 * horizontal marquee. The band is hidden entirely when there is
 * nothing to show. Marquee driving lives in MainActivity; this view
 * only owns styling and text placement.
 */
class InfoBandView(context: Context) : FrameLayout(context) {
    val label: TextView = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 24f)
        typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
        isSingleLine = true
        gravity = Gravity.CENTER
    }

    init {
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        visibility = View.GONE
    }

    /** warning=true: red bg / white text. false: amber bg / black text. */
    fun setBandStyle(warning: Boolean) {
        if (warning) {
            setBackgroundColor(0xFFC62828.toInt())
            label.setTextColor(Color.WHITE)
        } else {
            setBackgroundColor(0xFFF59E0B.toInt())
            label.setTextColor(0xFF1A1A1A.toInt())
        }
    }

    fun setSegmentText(text: String) {
        if (label.text.toString() != text) {
            label.text = text
            label.translationX = 0f
        }
    }

    fun textWidthPx(): Float = label.paint.measureText(label.text.toString())

    fun setScrollOffset(px: Float) {
        label.translationX = px
    }

    fun setCentered(centered: Boolean) {
        label.gravity = if (centered) Gravity.CENTER else Gravity.CENTER_VERTICAL or Gravity.START
        if (centered) label.translationX = 0f
    }
}
