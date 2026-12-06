package com.irfan.aura

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class ClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = context.resources.displayMetrics.density
    private val clockTextSizePx = 86f * context.resources.displayMetrics.scaledDensity
    private val amPmTextSizePx = 14f * context.resources.displayMetrics.scaledDensity

    private val clockTypeface: Typeface = createThinTypeface()
    private val amPmTypeface: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = clockTypeface
        textSize = clockTextSizePx
        textAlign = Paint.Align.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            letterSpacing = -0.04f
        }
        setShadowLayer(10f * density, 0f, 3f * density, Color.argb(46, 0, 0, 0))
    }

    private val grainBitmap: Bitmap = createClockGrainBitmap()
    private val grainShader: BitmapShader = BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = clockTypeface
        textSize = clockTextSizePx
        textAlign = Paint.Align.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            letterSpacing = -0.04f
        }
        alpha = 64 // ~25% alpha
        shader = grainShader
    }

    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = clockTypeface
        textSize = clockTextSizePx
        textAlign = Paint.Align.LEFT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            letterSpacing = -0.04f
        }
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 1f * density)
        color = Color.argb(128, 255, 255, 255) // 50% white edge
    }

    private val mistMaskPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    private val amPmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = amPmTypeface
        textSize = amPmTextSizePx
        textAlign = Paint.Align.LEFT
        color = Color.argb(230, 255, 255, 255)
        setShadowLayer(6f * density, 0f, 2f * density, Color.argb(55, 0, 0, 0))
    }

    private var timeText: String = "2:16"
    private var amPmText: String? = "PM"
    private var horizonColor: Int = Color.parseColor("#a9d4fa")

    private var cachedWidth = 0
    private var cachedHeight = 0
    private var cachedHorizonColor = Int.MIN_VALUE
    private var cachedTextKey = ""
    private var cachedClockX = 0f
    private var cachedBaselineY = 0f
    private var cachedAmPmX = 0f
    private var cachedAmPmBaselineY = 0f
    private var cachedTopY = 0f
    private var cachedBottomY = 0f

    fun updateTime(now: Date, use24Hour: Boolean, currentHorizonColor: Int) {
        val newTime: String
        val newAmPm: String?
        if (use24Hour) {
            newTime = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            newAmPm = null
        } else {
            newTime = SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
            newAmPm = SimpleDateFormat("a", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        }

        val changed = newTime != timeText || newAmPm != amPmText || currentHorizonColor != horizonColor
        timeText = newTime
        amPmText = newAmPm
        horizonColor = currentHorizonColor
        if (changed) {
            requestLayout()
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availWidth = MeasureSpec.getSize(widthMeasureSpec)
        val fm = fillPaint.fontMetrics
        val mainWidth = fillPaint.measureText(timeText)
        val amPmWidth = if (amPmText != null) (8f * density) + amPmPaint.measureText(amPmText) else 0f
        val totalNeededWidth = (mainWidth + amPmWidth + 24f * density).toInt()
        val finalWidth = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY && availWidth > 0) {
            availWidth
        } else {
            minOf(max(availWidth, totalNeededWidth), if (availWidth > 0) availWidth else totalNeededWidth)
        }
        val textHeight = (fm.descent - fm.ascent + 16f * density).toInt()
        val desiredHeight = resolveSize(textHeight, heightMeasureSpec)
        setMeasuredDimension(finalWidth, desiredHeight)
    }

    private fun rebuildPassShadersIfNeeded(w: Int, h: Int) {
        val key = "$timeText|${amPmText ?: ""}"
        if (w == cachedWidth && h == cachedHeight && horizonColor == cachedHorizonColor && key == cachedTextKey) {
            return
        }
        cachedWidth = w
        cachedHeight = h
        cachedHorizonColor = horizonColor
        cachedTextKey = key

        val fm = fillPaint.fontMetrics
        val mainWidth = fillPaint.measureText(timeText)
        val amPmWidth = if (amPmText != null) (8f * density) + amPmPaint.measureText(amPmText) else 0f
        val blockWidth = mainWidth + amPmWidth

        cachedClockX = max(8f * density, (w - blockWidth) * 0.5f)
        val textSpan = max(1f, fm.descent - fm.ascent)
        cachedTopY = max(4f * density, (h - textSpan) * 0.5f)
        cachedBottomY = min(h.toFloat() - 2f * density, cachedTopY + textSpan)
        cachedBaselineY = cachedTopY - fm.ascent

        cachedAmPmX = cachedClockX + mainWidth + 8f * density
        cachedAmPmBaselineY = cachedBaselineY - (8f * density)

        val bottomTint = blendTowardHorizon(Color.argb(56, 255, 255, 255), horizonColor, 0.42f)
        fillPaint.shader = LinearGradient(
            0f,
            cachedTopY,
            0f,
            cachedBottomY,
            intArrayOf(
                Color.argb(247, 255, 255, 255), // 97% white at top
                Color.argb(140, 255, 255, 255), // 55% white at 70% height
                bottomTint                      // ~22% white tinted toward horizon at bottom
            ),
            floatArrayOf(0f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )

        val span = max(1f, cachedBottomY - cachedTopY)
        val stop45 = (span * 0.45f) / h.toFloat()
        mistMaskPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            intArrayOf(
                Color.WHITE,
                Color.WHITE,
                Color.argb(64, 255, 255, 255) // 25% visible at bottom
            ),
            floatArrayOf(0f, stop45.coerceIn(0.05f, 0.95f), 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        rebuildPassShadersIfNeeded(width, height)

        val saveLayerCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        try {
            // a. Fill pass with vertical gradient + soft drop shadow
            canvas.drawText(timeText, cachedClockX, cachedBaselineY, fillPaint)

            // b. Grain pass (~25% alpha via 64x64 BitmapShader)
            canvas.drawText(timeText, cachedClockX, cachedBaselineY, grainPaint)

            // c. Edge pass (1dp stroke in 50% white)
            canvas.drawText(timeText, cachedClockX, cachedBaselineY, edgePaint)

            // Optional 12-hour AM/PM label
            val ap = amPmText
            if (ap != null) {
                canvas.drawText(ap, cachedAmPmX, cachedAmPmBaselineY, amPmPaint)
            }

            // e. Mist fade (DST_IN mask: 100% down to 45% of text height, fading to 25% at bottom)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), mistMaskPaint)
        } finally {
            canvas.restoreToCount(saveLayerCount)
        }
    }

    private fun blendTowardHorizon(baseColor: Int, horizon: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val a = (Color.alpha(baseColor) * inv + Color.alpha(horizon) * t).toInt().coerceIn(0, 255)
        val r = (Color.red(baseColor) * inv + Color.red(horizon) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(baseColor) * inv + Color.green(horizon) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(baseColor) * inv + Color.blue(horizon) * t).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun createThinTypeface(): Typeface {
        val thin = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        if (thin != null && thin != Typeface.DEFAULT) {
            return thin
        }
        return Typeface.create("sans-serif-light", Typeface.NORMAL)
    }

    private fun createClockGrainBitmap(): Bitmap {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var seed = 551099L
        for (y in 0 until size) {
            for (x in 0 until size) {
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                val v = ((seed ushr 56) and 0xFFL).toInt()
                val pixel = if (v and 1 == 0) {
                    Color.argb(255, 255, 255, 255)
                } else {
                    Color.argb(140, 220, 232, 255)
                }
                bmp.setPixel(x, y, pixel)
            }
        }
        return bmp
    }
}
