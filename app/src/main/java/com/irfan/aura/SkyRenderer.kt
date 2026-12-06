package com.irfan.aura

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.BatteryManager
import android.os.PowerManager
import android.view.MotionEvent
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class SkyRenderer(private val context: Context) {

    enum class AnimMode {
        FULL,
        ECO,
        OFF
    }

    data class Keyframe(
        val hour: Float,
        val top: Int,
        val mid: Int,
        val horizon: Int,
        val ridge1: Int,
        val ridge2: Int,
        val ridge3: Int,
        val cloud: Int
    )

    data class SkyPalette(
        val top: Int,
        val mid: Int,
        val horizon: Int,
        val ridge1: Int,
        val ridge2: Int,
        val ridge3: Int,
        val cloud: Int
    )

    private class CloudItem(
        val baseNormX: Float,
        val baseNormY: Float,
        val scale: Float,
        val speedDpPerSec: Float,
        var offsetPx: Float = 0f,
        var pushX: Float = 0f,
        var pushY: Float = 0f
    )

    private class StarItem(
        val normX: Float,
        val normY: Float,
        val sizeDp: Float,
        val phase: Float,
        var pushX: Float = 0f,
        var pushY: Float = 0f
    )

    private class RippleItem(
        var x: Float = 0f,
        var y: Float = 0f,
        var ageSec: Float = 999f,
        val maxAgeSec: Float = 0.8f
    ) {
        val active: Boolean
            get() = ageSec < maxAgeSec
    }

    private val keyframes = listOf(
        Keyframe(
            0f,
            Color.parseColor("#050816"),
            Color.parseColor("#0b1026"),
            Color.parseColor("#1b2350"),
            Color.parseColor("#1b2552"),
            Color.parseColor("#131a3f"),
            Color.parseColor("#0b1029"),
            Color.argb(46, 120, 130, 190)
        ),
        Keyframe(
            6f,
            Color.parseColor("#2b2a63"),
            Color.parseColor("#7a5fa8"),
            Color.parseColor("#f0a07c"),
            Color.parseColor("#7d5f9e"),
            Color.parseColor("#563f7e"),
            Color.parseColor("#33274f"),
            Color.argb(153, 255, 190, 170)
        ),
        Keyframe(
            9f,
            Color.parseColor("#3f86d8"),
            Color.parseColor("#6fb4ea"),
            Color.parseColor("#bfe3f5"),
            Color.parseColor("#5fa8a0"),
            Color.parseColor("#3f8a86"),
            Color.parseColor("#2b6a6a"),
            Color.argb(224, 255, 255, 255)
        ),
        Keyframe(
            13f,
            Color.parseColor("#2b6fe0"),
            Color.parseColor("#4f9cf0"),
            Color.parseColor("#a9d4fa"),
            Color.parseColor("#4a9f94"),
            Color.parseColor("#2f8077"),
            Color.parseColor("#1f6159"),
            Color.argb(235, 255, 255, 255)
        ),
        Keyframe(
            17.5f,
            Color.parseColor("#3a3f8f"),
            Color.parseColor("#d9705f"),
            Color.parseColor("#ffc27a"),
            Color.parseColor("#8a4a6a"),
            Color.parseColor("#62345b"),
            Color.parseColor("#3d2347"),
            Color.argb(179, 255, 170, 140)
        ),
        Keyframe(
            19f,
            Color.parseColor("#141a45"),
            Color.parseColor("#2f3a7c"),
            Color.parseColor("#7a5a9c"),
            Color.parseColor("#2c3e7a"),
            Color.parseColor("#1c2a58"),
            Color.parseColor("#121c3f"),
            Color.argb(77, 150, 140, 200)
        ),
        Keyframe(
            24f,
            Color.parseColor("#050816"),
            Color.parseColor("#0b1026"),
            Color.parseColor("#1b2350"),
            Color.parseColor("#1b2552"),
            Color.parseColor("#131a3f"),
            Color.parseColor("#0b1029"),
            Color.argb(46, 120, 130, 190)
        )
    )

    private val density = context.resources.displayMetrics.density

    // Preallocated Paints (zero allocations in draw)
    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sunGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sunHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Color.argb(72, 255, 232, 165)
    }
    private val sunBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val moonGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val moonBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val moonShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val moonCraterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(38, 120, 135, 175)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = Color.argb(46, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 6f * density), 0f)
    }
    private val horizonLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val grainPaint = Paint().apply {
        alpha = 20 // ~8% opacity
    }

    // Preallocated Paths & Rects
    private val ridge1Path = Path()
    private val ridge2Path = Path()
    private val ridge3Path = Path()
    private val arcPath = Path()
    private val ovalRect = RectF()
    private val auraRect = RectF()

    private val clouds = arrayOf(
        CloudItem(0.12f, 0.23f, 0.85f, 7.5f),
        CloudItem(0.46f, 0.27f, 1.05f, 10.5f),
        CloudItem(0.78f, 0.21f, 0.78f, 6.5f),
        CloudItem(0.28f, 0.30f, 0.95f, 13.5f),
        CloudItem(0.64f, 0.25f, 0.88f, 9.0f)
    )

    private val stars = buildDeterministicStars()
    private val ripples = Array(12) { RippleItem() }
    private var rippleCursor = 0
    private var lastTouchSpawnX = -10000f
    private var lastTouchSpawnY = -10000f

    private var cachedWidth = 0
    private var cachedHeight = 0
    private var cachedBucketMinute = -1
    private var cachedPalette = interpolatePalette(12f)
    private var cachedSunGlowRadius = 0f
    private var cachedSunBodyRadius = 0f
    private var cachedMoonGlowRadius = 0f
    private var cachedMoonBodyRadius = 0f

    private val grainBitmap: Bitmap = createGrainBitmap()
    private val grainShader: BitmapShader = BitmapShader(grainBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)

    init {
        grainPaint.shader = grainShader
    }

    fun getCurrentPalette(): SkyPalette {
        val cal = Calendar.getInstance()
        val hourFloat = cal.get(Calendar.HOUR_OF_DAY) +
            (cal.get(Calendar.MINUTE) / 60f) +
            (cal.get(Calendar.SECOND) / 3600f)
        return interpolatePalette(hourFloat)
    }

    fun getEffectiveAnimMode(): AnimMode {
        val prefs = context.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("anim_mode", "full") ?: "full"
        val requested = when (raw) {
            "eco" -> AnimMode.ECO
            "off" -> AnimMode.OFF
            else -> AnimMode.FULL
        }
        if (requested == AnimMode.OFF) return AnimMode.OFF

        val batteryPct = getBatteryPercentage()
        val powerSave = isBatterySaverActive()
        if (requested == AnimMode.FULL && (batteryPct < 20f || powerSave)) {
            return AnimMode.ECO
        }
        return requested
    }

    fun onTouchEvent(event: MotionEvent, allowTouchEffect: Boolean) {
        if (!allowTouchEffect || getEffectiveAnimMode() != AnimMode.FULL) return
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            val x = event.x
            val y = event.y
            val distFromLast = hypot((x - lastTouchSpawnX).toDouble(), (y - lastTouchSpawnY).toDouble())
            if (action == MotionEvent.ACTION_DOWN || distFromLast >= 14f * density) {
                spawnRipple(x, y)
                lastTouchSpawnX = x
                lastTouchSpawnY = y
            }
            nudgeElementsAwayFrom(x, y)
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            lastTouchSpawnX = -10000f
            lastTouchSpawnY = -10000f
        }
    }

    private fun spawnRipple(x: Float, y: Float) {
        val item = ripples[rippleCursor]
        item.x = x
        item.y = y
        item.ageSec = 0f
        rippleCursor = (rippleCursor + 1) % ripples.size
    }

    private fun nudgeElementsAwayFrom(tx: Float, ty: Float) {
        val w = max(1, cachedWidth).toFloat()
        val h = max(1, cachedHeight).toFloat()
        val radiusPx = 120f * density
        val maxOffsetPx = 22f * density

        for (c in clouds) {
            val cx = (((c.baseNormX * w + c.offsetPx) % w) + w) % w + c.pushX
            val cy = c.baseNormY * h + c.pushY
            val dx = cx - tx
            val dy = cy - ty
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist < radiusPx) {
                val strength = (1f - (dist / radiusPx))
                val nx = if (dist > 0.001f) dx / dist else 0f
                val ny = if (dist > 0.001f) dy / dist else -1f
                c.pushX = (c.pushX + nx * strength * 4.5f * density).coerceIn(-maxOffsetPx, maxOffsetPx)
                c.pushY = (c.pushY + ny * strength * 3.0f * density).coerceIn(-maxOffsetPx, maxOffsetPx)
            }
        }

        for (s in stars) {
            val sx = s.normX * w + s.pushX
            val sy = s.normY * h + s.pushY
            val dx = sx - tx
            val dy = sy - ty
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist < radiusPx) {
                val strength = (1f - (dist / radiusPx))
                val nx = if (dist > 0.001f) dx / dist else 0f
                val ny = if (dist > 0.001f) dy / dist else -1f
                s.pushX = (s.pushX + nx * strength * 5.0f * density).coerceIn(-maxOffsetPx, maxOffsetPx)
                s.pushY = (s.pushY + ny * strength * 4.0f * density).coerceIn(-maxOffsetPx, maxOffsetPx)
            }
        }
    }

    fun stepSimulation(dtSec: Float) {
        val clampedDt = dtSec.coerceIn(0f, 0.1f)
        val mode = getEffectiveAnimMode()
        if (mode == AnimMode.OFF || clampedDt <= 0f) return

        val w = max(1, cachedWidth).toFloat()
        for (c in clouds) {
            c.offsetPx += c.speedDpPerSec * density * clampedDt
            if (c.offsetPx > w * 1.5f) {
                c.offsetPx -= w * 1.5f
            }
            if (mode == AnimMode.FULL) {
                val spring = min(1f, clampedDt * 5.5f)
                c.pushX += (0f - c.pushX) * spring
                c.pushY += (0f - c.pushY) * spring
            } else {
                c.pushX = 0f
                c.pushY = 0f
            }
        }

        if (mode == AnimMode.FULL) {
            val spring = min(1f, clampedDt * 6.0f)
            for (s in stars) {
                s.pushX += (0f - s.pushX) * spring
                s.pushY += (0f - s.pushY) * spring
            }
            for (r in ripples) {
                if (r.active) {
                    r.ageSec += clampedDt
                }
            }
        }
    }

    fun draw(canvas: Canvas, width: Int, height: Int, elapsedSec: Float = 0f) {
        if (width <= 0 || height <= 0) return

        val cal = Calendar.getInstance()
        val hourOfDay = cal.get(Calendar.HOUR_OF_DAY)
        val minuteOfHour = cal.get(Calendar.MINUTE)
        val currentHour = hourOfDay + (minuteOfHour / 60f)
        val bucketMinute = hourOfDay * 60 + minuteOfHour

        val sizeChanged = width != cachedWidth || height != cachedHeight
        val minuteChanged = bucketMinute != cachedBucketMinute

        if (sizeChanged || minuteChanged) {
            cachedWidth = width
            cachedHeight = height
            cachedBucketMinute = bucketMinute
            cachedPalette = interpolatePalette(currentHour)
            rebuildGeometryAndShaders(width.toFloat(), height.toFloat(), cachedPalette)
        }

        val palette = cachedPalette
        val w = width.toFloat()
        val h = height.toFloat()
        val mode = getEffectiveAnimMode()

        val prefs = context.getSharedPreferences(AuraApplication.PREFS_NAME, Context.MODE_PRIVATE)
        val sunriseHour = prefs.getFloat("sunrise_hour", 6.0f)
        val sunsetHour = prefs.getFloat("sunset_hour", 18.0f)
        val showAuraRing = prefs.getBoolean("aura_ring_enabled", true)

        // 1. Sky Vertical Gradient (3 stops: top @ 0%, mid @ 42%, horizon @ 68%..100%)
        canvas.drawRect(0f, 0f, w, h, skyPaint)

        // 2. Stars (twinkle in Full mode; fade by time window)
        val starWindowAlpha = computeStarWindowAlpha(currentHour)
        if (starWindowAlpha > 0f) {
            for (i in stars.indices) {
                val star = stars[i]
                val twinkle = if (mode == AnimMode.FULL) {
                    0.55f + 0.45f * sin(elapsedSec * 2.1f + star.phase)
                } else {
                    0.85f
                }
                val alpha = (starWindowAlpha * twinkle * 235f).toInt().coerceIn(0, 255)
                if (alpha > 0) {
                    starPaint.color = Color.argb(alpha, 245, 248, 255)
                    val sx = star.normX * w + star.pushX
                    val sy = star.normY * h + star.pushY
                    canvas.drawCircle(sx, sy, star.sizeDp * density, starPaint)
                }
            }
        }

        // 3. Arc & Horizon Line
        val startX = w * 0.12f
        val endX = w * 0.88f
        val horizonY = h * 0.34f
        val ctrlX = w * 0.50f
        val ctrlY = h * 0.11f

        canvas.drawLine(w * 0.06f, horizonY, w * 0.94f, horizonY, horizonLinePaint)
        canvas.drawPath(arcPath, arcPaint)

        // 4. Clouds between sun arc and horizon (3 overlapping ovals per cloud)
        cloudPaint.color = palette.cloud
        if (Color.alpha(palette.cloud) > 2) {
            for (c in clouds) {
                val cx = (((c.baseNormX * w + c.offsetPx) % (w + 180f * density)) + (w + 180f * density)) % (w + 180f * density) - 90f * density + c.pushX
                val cy = c.baseNormY * h + c.pushY
                val baseW = 42f * density * c.scale
                val baseH = 16f * density * c.scale

                ovalRect.set(cx - baseW * 0.75f, cy - baseH * 0.35f, cx + baseW * 0.25f, cy + baseH * 0.65f)
                canvas.drawOval(ovalRect, cloudPaint)

                ovalRect.set(cx - baseW * 0.45f, cy - baseH * 0.75f, cx + baseW * 0.55f, cy + baseH * 0.55f)
                canvas.drawOval(ovalRect, cloudPaint)

                ovalRect.set(cx - baseW * 0.10f, cy - baseH * 0.40f, cx + baseW * 0.85f, cy + baseH * 0.65f)
                canvas.drawOval(ovalRect, cloudPaint)
            }
        }

        // 5. Sun or Moon along Quadratic Bezier Arc
        val isDay = currentHour in sunriseHour..sunsetHour
        val progress = if (isDay) {
            val daySpan = (sunsetHour - sunriseHour).coerceAtLeast(0.5f)
            ((currentHour - sunriseHour) / daySpan).coerceIn(0f, 1f)
        } else {
            val nightSpan = ((24f - sunsetHour) + sunriseHour).coerceAtLeast(0.5f)
            val elapsedNight = if (currentHour >= sunsetHour) {
                currentHour - sunsetHour
            } else {
                (24f - sunsetHour) + currentHour
            }
            (elapsedNight / nightSpan).coerceIn(0f, 1f)
        }

        val oneMinusT = 1f - progress
        val bx = oneMinusT * oneMinusT * startX + 2f * oneMinusT * progress * ctrlX + progress * progress * endX
        val by = oneMinusT * oneMinusT * horizonY + 2f * oneMinusT * progress * ctrlY + progress * progress * horizonY

        if (isDay) {
            canvas.drawCircle(bx, by, cachedSunGlowRadius, sunGlowPaint)
            canvas.drawCircle(bx, by, cachedSunBodyRadius * 1.32f, sunHaloPaint)
            canvas.drawCircle(bx, by, cachedSunBodyRadius, sunBodyPaint)
        } else {
            canvas.drawCircle(bx, by, cachedMoonGlowRadius, moonGlowPaint)
            canvas.drawCircle(bx, by, cachedMoonBodyRadius, moonBodyPaint)

            // Phase shading using a semi-transparent dark circle on one side
            val phase = computeMoonPhase() // 0..1 (0 = new, 0.5 = full)
            val illumination = 1f - kotlin.math.abs(phase - 0.5f) * 2f // 0 new, 1 full
            if (illumination < 0.96f) {
                val side = if (phase < 0.5f) -1f else 1f
                val shadowShift = side * cachedMoonBodyRadius * (0.25f + illumination * 1.15f)
                val shadeAlpha = ((1f - illumination) * 185f).toInt().coerceIn(45, 195)
                moonShadePaint.color = Color.argb(shadeAlpha, 10, 14, 34)
                canvas.drawCircle(bx + shadowShift, by, cachedMoonBodyRadius * 0.98f, moonShadePaint)
            }

            // Three small lunar craters
            val r = cachedMoonBodyRadius
            canvas.drawCircle(bx - r * 0.30f, by - r * 0.22f, r * 0.14f, moonCraterPaint)
            canvas.drawCircle(bx + r * 0.24f, by - r * 0.08f, r * 0.10f, moonCraterPaint)
            canvas.drawCircle(bx - r * 0.06f, by + r * 0.28f, r * 0.12f, moonCraterPaint)
        }

        // 6. Aura Battery Ring around Sun/Moon
        if (showAuraRing) {
            val batteryPct = getBatteryPercentage()
            val ringRadius = (19f * density) + (6f * density)
            auraRect.set(bx - ringRadius, by - ringRadius, bx + ringRadius, by + ringRadius)
            canvas.drawOval(auraRect, auraTrackPaint)
            canvas.drawArc(auraRect, -90f, 360f * (batteryPct / 100f), false, auraProgressPaint)
        }

        // 7. Three Layered Rolling Ridge Silhouettes (far -> mid -> near, filling down to bottom)
        ridgePaint.color = palette.ridge1
        canvas.drawPath(ridge1Path, ridgePaint)

        ridgePaint.color = palette.ridge2
        canvas.drawPath(ridge2Path, ridgePaint)

        ridgePaint.color = palette.ridge3
        canvas.drawPath(ridge3Path, ridgePaint)

        // 8. Touch Ripples (expanding to ~80dp over 0.8s, white 70% alpha fading out)
        if (mode == AnimMode.FULL) {
            val maxRadiusPx = 80f * density
            for (item in ripples) {
                if (item.active) {
                    val t = (item.ageSec / item.maxAgeSec).coerceIn(0f, 1f)
                    val radius = max(2f * density, maxRadiusPx * t)
                    val alpha = ((1f - t) * 178f).toInt().coerceIn(0, 178) // 70% of 255 = ~178
                    ripplePaint.color = Color.argb(alpha, 255, 255, 255)
                    canvas.drawCircle(item.x, item.y, radius, ripplePaint)
                }
            }
        }

        // 9. Faint 64x64 Tiled Film-Grain Overlay (~8% opacity)
        canvas.drawRect(0f, 0f, w, h, grainPaint)
    }

    private fun rebuildGeometryAndShaders(w: Float, h: Float, palette: SkyPalette) {
        skyPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h,
            intArrayOf(palette.top, palette.mid, palette.horizon, palette.horizon),
            floatArrayOf(0f, 0.42f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        val startX = w * 0.12f
        val endX = w * 0.88f
        val horizonY = h * 0.34f
        arcPath.reset()
        arcPath.moveTo(startX, horizonY)
        arcPath.quadTo(w * 0.50f, h * 0.11f, endX, horizonY)

        // Far ridge (~45% height peak)
        buildRollingRidge(
            path = ridge1Path,
            w = w,
            h = h,
            peakY = h * 0.45f,
            valleyY = h * 0.53f,
            phase = 0f
        )

        // Middle ridge (~55% height peak)
        buildRollingRidge(
            path = ridge2Path,
            w = w,
            h = h,
            peakY = h * 0.55f,
            valleyY = h * 0.64f,
            phase = 1.6f
        )

        // Near ridge (~68% height peak)
        buildRollingRidge(
            path = ridge3Path,
            w = w,
            h = h,
            peakY = h * 0.68f,
            valleyY = h * 0.77f,
            phase = 3.1f
        )

        cachedSunGlowRadius = 75f * density
        cachedSunBodyRadius = 19f * density // 38dp body
        cachedMoonGlowRadius = 64f * density
        cachedMoonBodyRadius = 19f * density // 38dp body

        sunGlowPaint.shader = RadialGradient(
            0f,
            0f,
            cachedSunGlowRadius,
            intArrayOf(Color.argb(140, 255, 214, 130), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        // Shift shader to draw centered at (0,0) via translation or recreate per position if needed;
        // using a centered shader at (0,0) with canvas.translate avoids allocations in onDraw.
        sunGlowPaint.shader = null
        sunGlowPaint.color = Color.argb(58, 255, 214, 130)

        sunBodyPaint.shader = LinearGradient(
            0f,
            -cachedSunBodyRadius,
            0f,
            cachedSunBodyRadius,
            intArrayOf(
                Color.parseColor("#fffbe0"),
                Color.parseColor("#ffd66b"),
                Color.parseColor("#f5a623")
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )

        moonGlowPaint.color = Color.argb(71, 200, 215, 255)
        moonBodyPaint.shader = LinearGradient(
            0f,
            -cachedMoonBodyRadius,
            0f,
            cachedMoonBodyRadius,
            intArrayOf(
                Color.parseColor("#ffffff"),
                Color.parseColor("#dfe5f7"),
                Color.parseColor("#bcc6e6")
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun buildRollingRidge(
        path: Path,
        w: Float,
        h: Float,
        peakY: Float,
        valleyY: Float,
        phase: Float
    ) {
        path.reset()
        path.moveTo(-0.05f * w, h)
        path.lineTo(-0.05f * w, valleyY + (peakY - valleyY) * 0.4f * sin(phase))

        val s1 = sin(phase + 1.1f)
        val y1 = peakY + ((valleyY - peakY) * (0.5f + 0.5f * s1))
        path.cubicTo(w * 0.15f, peakY, w * 0.30f, valleyY, w * 0.48f, y1)

        val s2 = sin(phase + 2.4f)
        val y2 = peakY + ((valleyY - peakY) * (0.5f + 0.5f * s2))
        path.cubicTo(w * 0.66f, peakY * 0.96f, w * 0.82f, valleyY * 1.02f, w * 1.05f, y2)

        path.lineTo(w * 1.05f, h)
        path.close()
    }

    private fun computeStarWindowAlpha(hour: Float): Float {
        // 1 when before 4:30 or after 20:30; 0 between 6:30 and 18:30; linear in between
        return when {
            hour <= 4.5f || hour >= 20.5f -> 1f
            hour > 4.5f && hour < 6.5f -> 1f - ((hour - 4.5f) / 2.0f)
            hour > 18.5f && hour < 20.5f -> (hour - 18.5f) / 2.0f
            else -> 0f
        }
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
                    top = blendColor(a.top, b.top, t),
                    mid = blendColor(a.mid, b.mid, t),
                    horizon = blendColor(a.horizon, b.horizon, t),
                    ridge1 = blendColor(a.ridge1, b.ridge1, t),
                    ridge2 = blendColor(a.ridge2, b.ridge2, t),
                    ridge3 = blendColor(a.ridge3, b.ridge3, t),
                    cloud = blendColor(a.cloud, b.cloud, t)
                )
            }
        }
        val first = keyframes.first()
        return SkyPalette(first.top, first.mid, first.horizon, first.ridge1, first.ridge2, first.ridge3, first.cloud)
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        val inv = 1f - clamped
        val a = (Color.alpha(c1) * inv + Color.alpha(c2) * clamped).toInt().coerceIn(0, 255)
        val r = (Color.red(c1) * inv + Color.red(c2) * clamped).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * inv + Color.green(c2) * clamped).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * inv + Color.blue(c2) * clamped).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun computeMoonPhase(): Float {
        val epochCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2000, Calendar.JANUARY, 6, 18, 14, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffDays = (System.currentTimeMillis() - epochCal.timeInMillis) / (1000.0 * 60.0 * 60.0 * 24.0)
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

    private fun isBatterySaverActive(): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
    }

    private fun createGrainBitmap(): Bitmap {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        var seed = 133742L
        for (y in 0 until size) {
            for (x in 0 until size) {
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                val v = ((seed ushr 56) and 0xFFL).toInt()
                val pixel = if (v and 1 == 0) {
                    Color.argb(24, 255, 255, 255)
                } else {
                    Color.argb(24, 0, 0, 0)
                }
                bmp.setPixel(x, y, pixel)
            }
        }
        return bmp
    }

    private fun buildDeterministicStars(): Array<StarItem> {
        val list = ArrayList<StarItem>(40)
        var seed = 987654321L
        for (i in 0 until 40) {
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val rx = (((seed ushr 33) and 0x7FFFFFFFL).toFloat() / Int.MAX_VALUE.toFloat())
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val ry = (((seed ushr 33) and 0x7FFFFFFFL).toFloat() / Int.MAX_VALUE.toFloat())
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val rSize = (((seed ushr 33) and 0x7FFFFFFFL).toFloat() / Int.MAX_VALUE.toFloat())
            seed = (seed * 6364136223846793005L + 1442695040888963407L)
            val rPhase = (((seed ushr 33) and 0x7FFFFFFFL).toFloat() / Int.MAX_VALUE.toFloat())

            list.add(
                StarItem(
                    normX = 0.04f + rx * 0.92f,
                    normY = 0.04f + ry * 0.36f,
                    sizeDp = 1.0f + rSize * 1.5f, // 1.0 to 2.5 dp
                    phase = rPhase * 6.2831855f
                )
            )
        }
        return list.toTypedArray()
    }
}
