package com.irfan.aura

import android.content.Context
import android.graphics.Canvas
import android.os.PowerManager
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View

class SkyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    val renderer = SkyRenderer(context)

    private var isActive = false
    private var isDrawerClosed = true
    private var isCallbackPosted = false
    private var lastFrameNanos = 0L
    private var startTimeNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            isCallbackPosted = false
            if (!shouldAnimate()) return

            if (startTimeNanos == 0L) {
                startTimeNanos = frameTimeNanos
                lastFrameNanos = frameTimeNanos
            }

            val elapsedSinceLastMs = (frameTimeNanos - lastFrameNanos) / 1_000_000L
            val mode = renderer.getEffectiveAnimMode()
            val minIntervalMs = when (mode) {
                SkyRenderer.AnimMode.FULL -> 33L // ~30 fps cap
                SkyRenderer.AnimMode.ECO -> 67L  // ~15 fps
                SkyRenderer.AnimMode.OFF -> Long.MAX_VALUE
            }

            if (elapsedSinceLastMs >= minIntervalMs) {
                val dtSec = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat()
                lastFrameNanos = frameTimeNanos
                renderer.stepSimulation(dtSec)
                invalidate()
            }

            scheduleNextFrameIfNeeded()
        }
    }

    fun setActiveState(visibleAndResumed: Boolean, drawerClosed: Boolean) {
        isActive = visibleAndResumed
        isDrawerClosed = drawerClosed
        if (shouldAnimate()) {
            lastFrameNanos = 0L
            scheduleNextFrameIfNeeded()
        } else {
            stopAnimation()
            invalidate()
        }
    }

    fun handleForwardedTouch(event: MotionEvent) {
        renderer.onTouchEvent(event, allowTouchEffect = isActive && isDrawerClosed)
        if (shouldAnimate()) {
            scheduleNextFrameIfNeeded()
        }
    }

    private fun isScreenInteractive(): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive != false
        } catch (_: Exception) {
            true
        }
    }

    private fun shouldAnimate(): Boolean {
        if (!isActive || !isDrawerClosed || !isScreenInteractive()) return false
        return renderer.getEffectiveAnimMode() != SkyRenderer.AnimMode.OFF
    }

    private fun scheduleNextFrameIfNeeded() {
        if (!shouldAnimate() || isCallbackPosted) return
        isCallbackPosted = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnimation() {
        isCallbackPosted = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (shouldAnimate()) {
            scheduleNextFrameIfNeeded()
        }
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = if (startTimeNanos == 0L) System.nanoTime() else System.nanoTime() - startTimeNanos
        val elapsedSec = (now / 1_000_000_000.0).toFloat()
        renderer.draw(canvas, width, height, elapsedSec)
    }
}
