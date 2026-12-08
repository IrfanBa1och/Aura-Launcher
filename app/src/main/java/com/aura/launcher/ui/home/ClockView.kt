package com.aura.launcher.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.format.DateFormat
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import com.aura.launcher.R
import com.aura.launcher.model.ClockStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class ClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var clockStyle: ClockStyle = ClockStyle.DIGITAL_CLEAN
    private var use24Hour: Boolean = false
    private var scaleMultiplier: Float = 1.0f
    @ColorInt private var primaryColor: Int = Color.WHITE
    @ColorInt private var accentColor: Int = Color.CYAN

    private val digitalTextView = TextView(context).apply {
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        setPadding(4, 2, 8, 2)
        includeFontPadding = true
        maxLines = 1
        setTextColor(Color.WHITE)
    }

    private val analogFaceView = AnalogFaceView(context).apply {
        val sizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            132f,
            resources.displayMetrics
        ).toInt()
        layoutParams = LayoutParams(sizePx, sizePx)
        visibility = View.GONE
    }

    init {
        addView(digitalTextView)
        addView(analogFaceView)
        refreshTime()
    }

    fun configure(
        style: ClockStyle,
        use24Hour: Boolean,
        scaleMultiplier: Float,
        @ColorInt primaryColor: Int,
        @ColorInt accentColor: Int
    ) {
        this.clockStyle = style
        this.use24Hour = use24Hour
        this.scaleMultiplier = scaleMultiplier.coerceIn(0.75f, 1.4f)
        this.primaryColor = primaryColor
        this.accentColor = accentColor

        val baseSp = resources.getDimension(R.dimen.clock_size_medium) / resources.displayMetrics.scaledDensity
        val finalSp = (baseSp * this.scaleMultiplier).coerceIn(28f, 84f)

        digitalTextView.setTextSize(TypedValue.COMPLEX_UNIT_SP, finalSp)
        digitalTextView.setTextColor(primaryColor)
        digitalTextView.typeface = when (style) {
            ClockStyle.DIGITAL_BOLD -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            ClockStyle.DIGITAL_CLEAN,
            ClockStyle.ANALOG -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        val isAnalog = style == ClockStyle.ANALOG
        digitalTextView.visibility = if (isAnalog) View.GONE else View.VISIBLE
        analogFaceView.visibility = if (isAnalog) View.VISIBLE else View.GONE
        analogFaceView.setColors(primaryColor, accentColor)

        refreshTime()
    }

    fun refreshTime() {
        val now = Date()
        val pattern = if (use24Hour) {
            "HH:mm"
        } else {
            if (DateFormat.is24HourFormat(context) && !use24Hour) "hh:mm" else "hh:mm"
        }
        val formatter = SimpleDateFormat(pattern, Locale.getDefault())
        digitalTextView.text = formatter.format(now)
        analogFaceView.invalidate()
    }

    private class AnalogFaceView(context: Context) : View(context) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.WHITE
        }
        private val hourHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            color = Color.WHITE
        }
        private val minuteHandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            color = Color.CYAN
        }

        fun setColors(@ColorInt primary: Int, @ColorInt accent: Int) {
            ringPaint.color = primary
            hourHandPaint.color = primary
            minuteHandPaint.color = accent
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val cx = w * 0.5f
            val cy = h * 0.5f
            val radius = (min(w, h) * 0.5f) - 8f

            canvas.drawCircle(cx, cy, radius, ringPaint)

            val cal = Calendar.getInstance()
            val hour = cal.get(Calendar.HOUR)
            val minute = cal.get(Calendar.MINUTE)

            val minuteAngle = Math.toRadians((minute * 6.0) - 90.0)
            val hourAngle = Math.toRadians(((hour + minute / 60.0) * 30.0) - 90.0)

            val hourLen = radius * 0.55f
            val minLen = radius * 0.78f

            canvas.drawLine(
                cx,
                cy,
                cx + (cos(hourAngle) * hourLen).toFloat(),
                cy + (sin(hourAngle) * hourLen).toFloat(),
                hourHandPaint
            )
            canvas.drawLine(
                cx,
                cy,
                cx + (cos(minuteAngle) * minLen).toFloat(),
                cy + (sin(minuteAngle) * minLen).toFloat(),
                minuteHandPaint
            )
        }
    }
}
