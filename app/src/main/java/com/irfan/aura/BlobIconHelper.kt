package com.irfan.aura

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors

object BlobIconHelper {

    private val cache = object : LruCache<String, Drawable>(64) {}
    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun clearCache() {
        cache.evictAll()
    }

    fun loadBlobIcon(
        context: Context,
        packageName: String,
        variantIndex: Int,
        sizePx: Int,
        innerGlyphRatio: Float = 0.70f,
        onLoaded: (Drawable) -> Unit
    ) {
        val clampedRatio = innerGlyphRatio.coerceIn(0.45f, 0.85f)
        val ratioBucket = (clampedRatio * 100f).toInt()
        val key = "$packageName#$variantIndex#$sizePx#$ratioBucket"
        val cached = cache.get(key)
        if (cached != null) {
            onLoaded(cached)
            return
        }

        val appContext = context.applicationContext
        executor.execute {
            val drawable = buildBlobDrawable(appContext, packageName, variantIndex, sizePx, clampedRatio)
            if (drawable != null) {
                cache.put(key, drawable)
                mainHandler.post {
                    onLoaded(drawable)
                }
            }
        }
    }

    private fun buildBlobDrawable(
        context: Context,
        packageName: String,
        variantIndex: Int,
        sizePx: Int,
        innerGlyphRatio: Float
    ): Drawable? {
        return try {
            val pm = context.packageManager
            val rawIcon = pm.getApplicationIcon(packageName)
            val dominantColor = extractDominantColor(rawIcon)
            val blobColor = Color.argb(
                230, // ~90% alpha
                Color.red(dominantColor),
                Color.green(dominantColor),
                Color.blue(dominantColor)
            )

            val rBig = sizePx * 0.44f
            val rMed = sizePx * 0.34f
            val rSmall = sizePx * 0.24f

            val radii = when (variantIndex % 4) {
                0 -> floatArrayOf(rBig, rBig, rSmall, rSmall, rMed, rMed, rBig, rBig)
                1 -> floatArrayOf(rSmall, rSmall, rBig, rBig, rBig, rBig, rMed, rMed)
                2 -> floatArrayOf(rMed, rMed, rBig, rBig, rSmall, rSmall, rBig, rBig)
                else -> floatArrayOf(rBig, rBig, rMed, rMed, rBig, rBig, rSmall, rSmall)
            }

            val blobShape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(blobColor)
                cornerRadii = radii
                setStroke(
                    (1f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1),
                    Color.argb(65, 255, 255, 255)
                )
            }

            val insetFraction = ((1f - innerGlyphRatio) * 0.5f).coerceIn(0.05f, 0.35f)
            val iconInset = (sizePx * insetFraction).toInt()
            val layerDrawable = LayerDrawable(arrayOf(blobShape, rawIcon))
            layerDrawable.setLayerInset(1, iconInset, iconInset, iconInset, iconInset)
            layerDrawable.setBounds(0, 0, sizePx, sizePx)
            layerDrawable
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractDominantColor(drawable: Drawable): Int {
        val sampleSize = 24
        val bitmap = Bitmap.createBitmap(sampleSize, sampleSize, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, sampleSize, sampleSize)
            drawable.draw(canvas)

            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L

            for (y in 0 until sampleSize) {
                for (x in 0 until sampleSize) {
                    val pixel = bitmap.getPixel(x, y)
                    val alpha = Color.alpha(pixel)
                    if (alpha > 128) {
                        rSum += Color.red(pixel)
                        gSum += Color.green(pixel)
                        bSum += Color.blue(pixel)
                        count++
                    }
                }
            }

            if (count == 0L) {
                Color.parseColor("#4A6FA5")
            } else {
                val avgR = (rSum / count).toInt()
                val avgG = (gSum / count).toInt()
                val avgB = (bSum / count).toInt()
                val hsv = FloatArray(3)
                Color.RGBToHSV(avgR, avgG, avgB, hsv)
                hsv[1] = (hsv[1] * 1.25f).coerceIn(0.22f, 0.92f)
                hsv[2] = hsv[2].coerceIn(0.32f, 0.85f)
                Color.HSVToColor(hsv)
            }
        } catch (_: Exception) {
            Color.parseColor("#4A6FA5")
        } finally {
            bitmap.recycle()
        }
    }
}
