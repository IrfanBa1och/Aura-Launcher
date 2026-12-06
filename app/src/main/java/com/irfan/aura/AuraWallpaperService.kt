package com.irfan.aura

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder

class AuraWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine {
        return AuraSkyEngine()
    }

    inner class AuraSkyEngine : Engine() {
        private var renderer: SkyRenderer? = null
        private var isReceiverRegistered = false
        private var isVisibleEngine = false
        private var isCallbackPosted = false
        private var lastFrameNanos = 0L
        private var startTimeNanos = 0L

        private val timeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                drawFrame()
            }
        }

        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                isCallbackPosted = false
                val sky = renderer ?: return
                if (!shouldAnimate(sky)) return

                if (startTimeNanos == 0L) {
                    startTimeNanos = frameTimeNanos
                    lastFrameNanos = frameTimeNanos
                }

                val elapsedMs = (frameTimeNanos - lastFrameNanos) / 1_000_000L
                val minIntervalMs = when (sky.getEffectiveAnimMode()) {
                    SkyRenderer.AnimMode.FULL -> 33L
                    SkyRenderer.AnimMode.ECO -> 67L
                    SkyRenderer.AnimMode.OFF -> Long.MAX_VALUE
                }

                if (elapsedMs >= minIntervalMs) {
                    val dtSec = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat()
                    lastFrameNanos = frameTimeNanos
                    sky.stepSimulation(dtSec)
                    drawFrame()
                }

                scheduleNextFrame(sky)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            renderer = SkyRenderer(this@AuraWallpaperService)
            setTouchEventsEnabled(true)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            isVisibleEngine = visible
            val sky = renderer
            if (visible) {
                registerTickReceiver()
                drawFrame()
                if (sky != null && shouldAnimate(sky)) {
                    lastFrameNanos = 0L
                    scheduleNextFrame(sky)
                }
            } else {
                unregisterTickReceiver()
                stopAnimation()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (event == null || !isVisibleEngine) return
            val sky = renderer ?: return
            sky.onTouchEvent(event, allowTouchEffect = true)
            if (shouldAnimate(sky)) {
                scheduleNextFrame(sky)
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            unregisterTickReceiver()
            stopAnimation()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            unregisterTickReceiver()
            stopAnimation()
            super.onDestroy()
        }

        private fun isScreenInteractive(): Boolean {
            return try {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isInteractive != false
            } catch (_: Exception) {
                true
            }
        }

        private fun shouldAnimate(sky: SkyRenderer): Boolean {
            if (!isVisibleEngine || !isScreenInteractive()) return false
            return sky.getEffectiveAnimMode() != SkyRenderer.AnimMode.OFF
        }

        private fun scheduleNextFrame(sky: SkyRenderer) {
            if (!shouldAnimate(sky) || isCallbackPosted) return
            isCallbackPosted = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }

        private fun stopAnimation() {
            isCallbackPosted = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }

        private fun registerTickReceiver() {
            if (isReceiverRegistered) return
            try {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_TIME_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(timeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    registerReceiver(timeReceiver, filter)
                }
                isReceiverRegistered = true
            } catch (_: Exception) {
            }
        }

        private fun unregisterTickReceiver() {
            if (!isReceiverRegistered) return
            try {
                unregisterReceiver(timeReceiver)
            } catch (_: Exception) {
            } finally {
                isReceiverRegistered = false
            }
        }

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            val skyRenderer = renderer ?: return
            var canvas = null as android.graphics.Canvas?
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val elapsedSec = if (startTimeNanos == 0L) {
                        0f
                    } else {
                        ((System.nanoTime() - startTimeNanos) / 1_000_000_000.0).toFloat()
                    }
                    skyRenderer.draw(canvas, canvas.width, canvas.height, elapsedSec)
                }
            } catch (_: Exception) {
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
}
