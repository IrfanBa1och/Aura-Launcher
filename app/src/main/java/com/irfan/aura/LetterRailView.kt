package com.irfan.aura

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

class LetterRailView(context: Context) : View(context) {

    var letters: List<Char> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    var onLetterSelected: ((Char, Boolean) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#85B7EB")
        textSize = 11f * density
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private var lastSelectedChar: Char? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (letters.isEmpty() || height <= 0) return

        val slotHeight = height.toFloat() / letters.size
        val centerX = width / 2f
        val fontMetrics = textPaint.fontMetrics
        val baselineOffset = -(fontMetrics.ascent + fontMetrics.descent) / 2f

        for (i in letters.indices) {
            val centerY = slotHeight * i + slotHeight / 2f + baselineOffset
            canvas.drawText(letters[i].toString(), centerX, centerY, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (letters.isEmpty() || height <= 0) return false

        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val index = ((event.y / height) * letters.size).toInt().coerceIn(0, letters.lastIndex)
                val chosen = letters[index]
                if (chosen != lastSelectedChar) {
                    lastSelectedChar = chosen
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onLetterSelected?.invoke(chosen, true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val chosen = lastSelectedChar
                lastSelectedChar = null
                if (chosen != null) {
                    onLetterSelected?.invoke(chosen, false)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
