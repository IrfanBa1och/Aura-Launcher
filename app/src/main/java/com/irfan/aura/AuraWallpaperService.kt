package com.irfan.aura

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class AuraWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine {
        return AuraSkyEngine()
    }

    inner class AuraSkyEngine : Engine() {
        private var renderer: SkyRenderer? = null
        private var isReceiverRegistered = false

        private val timeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                drawFrame()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            renderer = SkyRenderer(this@AuraWallpaperService)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) {
                registerTickReceiver()
                drawFrame()
            } else {
                unregisterTickReceiver()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            unregisterTickReceiver()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            unregisterTickReceiver()
            super.onDestroy()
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
                    skyRenderer.draw(canvas, canvas.width, canvas.height)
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
