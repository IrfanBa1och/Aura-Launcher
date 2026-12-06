package com.irfan.aura

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.BatteryManager
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

class SkyRenderer(private val context: Context) {

    data class Keyframe(
        val hour: Float,
        val sky: Int,
        val hill1: Int,
        val hill2: Int,
        val hill3: Int
    )

    private val keyframes = listOf(
        Keyframe(0f, Color.parseColor("#0b1026"), Color.parseColor("#151b3d"), Color.parseColor("#10163a"), Color.parseColor("#0b1029")),
        Keyframe(6f, Color.parseColor("#5b5a9a"), Color.parseColor("#6d6aa8"), Color.parseColor("#4f4c8a"), Color.parseColor("#37356b")),
        Keyframe(9f, Color.parseColor("#5aa9e6"), Color.parseColor("#4c8f9a"), Color.parseColor("#3b7a8a"), Color.parseColor("#2c6076")),
        Keyframe(13f, Color.parseColor("#3b82f6"), Color.parseColor("#2f8f9f"), Color.parseColor("#237a8f"), Color.parseColor("#1a6279")),
        Keyframe(17.5f, Color.parseColor("#e0875a"), Color.parseColor("#8a4a5a"), Color.parseColor("#6a3b55"), Color.parseColor("#4a2b4a")),
        Keyframe(19f, Color.parseColor("#1f2d5c"), Color.parseColor("#2c3e7a"), Color.parseColor("#1c2a58"), Color.parseColor("#121c3f")),
        Keyframe(24f, Color.parseColor("#0b1026"), Color.parseColor("#151b3d"), Color.parseColor("#10163a"), Color.parseColor("#0b1029"))
    )

    private val density = context.resources.displayMetrics.density

    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(46, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 6f * density), 0f)
    }

    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = Color.argb(36, 255, 255, 255)
    }

    private val auraTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        color = Color.argb(55, 255, 255, 255)
    }

    private val auraProgressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(230, 255, 255, 255)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arcPath = Path()
    private val ovalRect = RectF()
    private val auraRect = RectF()

    // Fixed normalized star coordinates (x in 0..1, y in 0..0.44, radius in dp)
    private val stars = arrayOf(
        floatArrayOf(0.14f, 0.11f, 1.5f),
        floatArrayOf(0.28f, 0.07f, 1.1f),
        floatArrayOf(0.45f, 0.14f, 1.7f),
        floatArrayOf(0.62f, 0.08f, 1.2f),
        floatArrayOf(0.79f, 0.13f, 1.6f),
        floatArrayOf(0.88f, 0.21f, 1.1f),
        floatArrayOf(0.21f, 0.24f, 1.3f),
        floatArrayOf(0.71f, 0.26f, 1.4f)
    )

    data class SkyPalette(val sky: Int, val hill1: Int, val hill2: Int, val hill3: Int)

    fun getCurrentPalette(): SkyPalette {
        val cal = Calendar.getInstance()
        val hourFloat = cal.get(Calendar.HOUR_OF_DAY) +
            (cal.get(Calendar.MINUTE) / 60f) +
            (cal.get(Calendar.SECOND) / 3600f)
        return interpolatePalette(hourFloat)
    }

    private fun interpolatePalette(hour: Float): SkyPalette {
        val h = ((hour % 24f) + 24f) % 24f
        for (i in 0 until keyframes.size - 1) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            if (h >= a.hour && h <= b.hour) {
                val span = (b.hour - a.hour).coerceAtLeast(0.001f)
                val t = (h - a.hour) / span
                return SkyPalette(
                    sky = blendColor(a.sky, b.sky, t),
                    hill1 = blendColor(a.hill1, b.hill1, t),
                    hill2 = blendColor(a.hill2, b.hill2, t),
                    hill3 = blendColor(a.hill3, b.hill3, t)
                )
            }
        }
        val first = keyframes.first()
        return SkyPalette(first.sky, first.hill1, first.hill2, first.hill3)
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val inv = 1f - clamped
        val a = (Color.alpha(c1) * inv + Color.alpha(c2) * clamped).toInt()
        val r = (Color.red(c1) * inv + Color.red(c2) * clamped).toInt()
        val g = (Color.green(c1) * inv + Color.green(c2) * clamped).toInt()
        val b = (Color.blue(c1) * inv + Color.blue(c2) * clamped).toInt()
        return Color.argb(a, r, g, b)
    }

    fun draw(canvas: Canvas, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return

        val prefs = context.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val sunriseHour = prefs.getFloat("sunrise_hour", 6.0f)
        val sunsetHour = prefs.getFloat("sunset_hour", 18.0f)
        val showAuraRing = prefs.getBoolean("aura_ring_enabled", true)

        val cal = Calendar.getInstance()
        val currentHour = cal.get(Calendar.HOUR_OF_DAY) + (cal.get(Calendar.MINUTE) / 60f)
        val palette = interpolatePalette(currentHour)

        // 1. Sky Background
        canvas.drawColor(palette.sky)

        // 2. Stars (fade in after sunset, out before sunrise)
        val starAlpha = computeStarAlpha(currentHour, sunriseHour, sunsetHour)
        if (starAlpha > 0) {
            paintFill.color = Color.argb(starAlpha, 245, 248, 255)
            for (star in stars) {
                val sx = star[0] * width
                val sy = star[1] * height
                val sr = star[2] * density
                canvas.drawCircle(sx, sy, sr, paintFill)
            }
        }

        // 3. Quadratic Bezier Arc & Horizon Line
        val startX = width * 0.10f
        val endX = width * 0.90f
        val horizonY = height * 0.30f
        val ctrlX = width * 0.50f
        val ctrlY = height * 0.08f

        canvas.drawLine(width * 0.06f, horizonY, width * 0.94f, horizonY, horizonPaint)

        arcPath.reset()
        arcPath.moveTo(startX, horizonY)
        arcPath.quadTo(ctrlX, ctrlY, endX, horizonY)
        canvas.drawPath(arcPath, arcPaint)

        // 4. Celestial Body Position along Quadratic Bezier
        val isDay = currentHour in sunriseHour..sunsetHour
        val progress = if (isDay) {
            val dayDuration = (sunsetHour - sunriseHour).coerceAtLeast(0.5f)
            ((currentHour - sunriseHour) / dayDuration).coerceIn(0f, 1f)
        } else {
            val nightDuration = ((24f - sunsetHour) + sunriseHour).coerceAtLeast(0.5f)
            val elapsedNight = if (currentHour >= sunsetHour) {
                currentHour - sunsetHour
            } else {
                (24f - sunsetHour) + currentHour
            }
            (elapsedNight / nightDuration).coerceIn(0f, 1f)
        }

        val oneMinusT = 1f - progress
        val bx = oneMinusT * oneMinusT * startX + 2f * oneMinusT * progress * ctrlX + progress * progress * endX
        val by = oneMinusT * oneMinusT * horizonY + 2f * oneMinusT * progress * ctrlY + progress * progress * horizonY

        val bodyRadius = 17f * density // 34dp diameter

        // Subtle atmospheric halo (lightweight Apple-inspired soft glow, no blur mask)
        glowPaint.color = if (isDay) {
            Color.argb(42, 245, 185, 59)
        } else {
            Color.argb(32, 232, 236, 247)
        }
        canvas.drawCircle(bx, by, bodyRadius * 1.65f, glowPaint)

        if (isDay) {
            paintFill.color = Color.parseColor("#F5B93B")
            canvas.drawCircle(bx, by, bodyRadius, paintFill)
        } else {
            // Full moon disc
            paintFill.color = Color.parseColor("#e8ecf7")
            canvas.drawCircle(bx, by, bodyRadius, paintFill)

            // Crescent cutout using current sky color based on lunar phase
            val phase = computeMoonPhase() // 0..1 (0 = new, 0.5 = full)
            // Offset shadow disc horizontally; near 0.5 (full moon) offset is large so moon stays full
            val illumination = 1f - kotlin.math.abs(phase - 0.5f) * 2f // 0 at new, 1 at full
            if (illumination < 0.92f) {
                val direction = if (phase < 0.5f) -1f else 1f
                val shadowOffset = direction * bodyRadius * (0.28f + illumination * 1.35f)
                paintFill.color = palette.sky
                canvas.drawCircle(bx + shadowOffset, by - bodyRadius * 0.08f, bodyRadius * 0.96f, paintFill)
            }
        }

        // 5. Aura Battery Ring around Sun/Moon
        if (showAuraRing) {
            val batteryPct = getBatteryPercentage()
            val ringRadius = bodyRadius + 6f * density
            auraRect.set(bx - ringRadius, by - ringRadius, bx + ringRadius, by + ringRadius)
            canvas.drawOval(auraRect, auraTrackPaint)
            val sweepAngle = 360f * (batteryPct / 100f)
            canvas.drawArc(auraRect, -90f, sweepAngle, false, auraProgressPaint)
        }

        // 6. Three Layered Rounded Hills at the Bottom (wide ovals)
        // Back hill (hill1)
        paintFill.color = palette.hill1
        ovalRect.set(-width * 0.35f, height * 0.69f, width * 1.05f, height * 1.18f)
        canvas.drawOval(ovalRect, paintFill)

        // Middle hill (hill2)
        paintFill.color = palette.hill2
        ovalRect.set(-width * 0.05f, height * 0.74f, width * 1.35f, height * 1.22f)
        canvas.drawOval(ovalRect, paintFill)

        // Foreground hill (hill3)
        paintFill.color = palette.hill3
        ovalRect.set(-width * 0.25f, height * 0.80f, width * 1.25f, height * 1.28f)
        canvas.drawOval(ovalRect, paintFill)
    }

    private fun computeStarAlpha(hour: Float, sunrise: Float, sunset: Float): Int {
        val fadeSpan = 1.0f
        return when {
            hour >= sunset + fadeSpan || hour <= sunrise - fadeSpan -> 210
            hour > sunset && hour < sunset + fadeSpan -> (((hour - sunset) / fadeSpan) * 210).toInt()
            hour > sunrise - fadeSpan && hour < sunrise -> (((sunrise - hour) / fadeSpan) * 210).toInt()
            else -> 0
        }
    }

    private fun computeMoonPhase(): Float {
        // Epoch: 2000-01-06 18:14 UTC
        val epochCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2000, Calendar.JANUARY, 6, 18, 14, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = System.currentTimeMillis()
        val diffDays = (nowMillis - epochCal.timeInMillis) / (1000.0 * 60.0 * 60.0 * 24.0)
        val synodicMonth = 29.53
        val modDays = ((diffDays % synodicMonth) + synodicMonth) % synodicMonth
        return (modDays / synodicMonth).toFloat()
    }

    private fun getBatteryPercentage(): Float {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                (level * 100f / scale).coerceIn(0f, 100f)
            } else {
                80f
            }
        } catch (_: Exception) {
            80f
        }
    }
}
