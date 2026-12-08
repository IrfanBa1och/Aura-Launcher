package com.aura.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.aura.launcher.model.LauncherStyle
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.model.WindStrength
import com.aura.launcher.ui.clock.ClockStoneEngine
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class DynamicWeatherWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    val clockEngine = ClockStoneEngine(context)

    private var launcherStyle: LauncherStyle = LauncherStyle.DYNAMIC_WEATHER
    private var snapshot: WeatherSnapshot? = null
    private var windEnabled: Boolean = true
    private var animationIntensity: Float = 0.85f
    private var isActive: Boolean = false

    // Night extra mode: 0 = Aurora, 1 = Mist, 2 = Lake
    var nightLandscapeMode: Int = 0

    private var nowSec: Float = 0f
    private var lastFrameTimeMs: Long = 0L
    private var lightningAlpha: Int = 0

    private val logicW = 240f
    private val logicH = 480f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.argb(76, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(2f, 5f), 0f)
    }
    private val path = Path()
    private val rect = RectF()

    private data class Keyframe(
        val h: Float,
        val top: Int,
        val mid: Int,
        val hor: Int,
        val r0: Int,
        val r1: Int,
        val r2: Int,
        val cl: Int
    )

    private val keyframes = listOf(
        Keyframe(0f, Color.parseColor("#050816"), Color.parseColor("#0B1026"), Color.parseColor("#1B2350"), Color.parseColor("#1B2552"), Color.parseColor("#131A3F"), Color.parseColor("#0B1029"), Color.argb(46, 120, 130, 190)),
        Keyframe(6f, Color.parseColor("#2B2A63"), Color.parseColor("#7A5FA8"), Color.parseColor("#F0A07C"), Color.parseColor("#7D5F9E"), Color.parseColor("#563F7E"), Color.parseColor("#33274F"), Color.argb(153, 255, 190, 170)),
        Keyframe(9f, Color.parseColor("#3F86D8"), Color.parseColor("#6FB4EA"), Color.parseColor("#BFE3F5"), Color.parseColor("#5FA8A0"), Color.parseColor("#3F8A86"), Color.parseColor("#2B6A6A"), Color.argb(224, 255, 255, 255)),
        Keyframe(13f, Color.parseColor("#2B6FE0"), Color.parseColor("#4F9CF0"), Color.parseColor("#A9D4FA"), Color.parseColor("#4A9F94"), Color.parseColor("#2F8077"), Color.parseColor("#1F6159"), Color.argb(235, 255, 255, 255)),
        Keyframe(17.5f, Color.parseColor("#3A3F8F"), Color.parseColor("#D9705F"), Color.parseColor("#FFC27A"), Color.parseColor("#8A4A6A"), Color.parseColor("#62345B"), Color.parseColor("#3D2347"), Color.argb(178, 255, 170, 140)),
        Keyframe(19f, Color.parseColor("#141A45"), Color.parseColor("#2F3A7C"), Color.parseColor("#7A5A9C"), Color.parseColor("#2C3E7A"), Color.parseColor("#1C2A58"), Color.parseColor("#121C3F"), Color.argb(76, 150, 140, 200)),
        Keyframe(24f, Color.parseColor("#050816"), Color.parseColor("#0B1026"), Color.parseColor("#1B2350"), Color.parseColor("#1B2552"), Color.parseColor("#131A3F"), Color.parseColor("#0B1029"), Color.argb(46, 120, 130, 190))
    )

    private data class Star(val x: Float, val y: Float, val r: Float, val phase: Float)
    private data class Cloud(val x: Float, val y: Float, val s: Float, val v: Float)
    private data class Firefly(val x: Float, val y: Float, val p: Float)
    private data class RainDrop(var x: Float, var y: Float, val len: Float, val speed: Float)

    private val rng = Random(77)
    private val stars = List(38) {
        Star(rng.nextFloat() * logicW, rng.nextFloat() * logicH * 0.48f, 0.5f + rng.nextFloat() * 1.1f, rng.nextFloat() * 6.28f)
    }
    private val clouds = listOf(
        Cloud(20f, 142f, 1.0f, 8f),
        Cloud(130f, 198f, 0.72f, 12f),
        Cloud(200f, 112f, 0.82f, 6f),
        Cloud(60f, 228f, 0.62f, 14f)
    )
    private val fireflies = List(16) {
        Firefly(rng.nextFloat() * logicW, rng.nextFloat(), rng.nextFloat() * 6.28f)
    }
    private val rainDrops = List(40) {
        RainDrop(rng.nextFloat() * logicW, rng.nextFloat() * logicH, 8f + rng.nextFloat() * 10f, 140f + rng.nextFloat() * 90f)
    }

    fun applyState(
        style: LauncherStyle,
        weather: WeatherSnapshot?,
        windEnabled: Boolean,
        intensityPercent: Int,
        use24Hour: Boolean
    ) {
        this.launcherStyle = style
        this.snapshot = weather
        this.windEnabled = windEnabled
        this.animationIntensity = (intensityPercent / 100f).coerceIn(0f, 1f)

        clockEngine.windEffectsEnabled = windEnabled
        clockEngine.animationIntensity = this.animationIntensity
        clockEngine.use24Hour = use24Hour

        nightLandscapeMode = when (style) {
            LauncherStyle.NATURAL -> 2 // Lake reflection
            LauncherStyle.SOFT_GLASS -> 1 // Mist banks
            else -> 0 // Aurora ribbons
        }

        invalidate()
        if (isActive) {
            removeCallbacks(frameRunnable)
            lastFrameTimeMs = System.nanoTime() / 1_000_000L
            post(frameRunnable)
        }
    }

    fun setActive(active: Boolean) {
        this.isActive = active
        removeCallbacks(frameRunnable)
        if (active) {
            lastFrameTimeMs = System.nanoTime() / 1_000_000L
            post(frameRunnable)
        }
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isActive) return
            val nowMs = System.nanoTime() / 1_000_000L
            val dtSec = ((nowMs - lastFrameTimeMs).coerceIn(10L, 65L)) / 1000f
            lastFrameTimeMs = nowMs
            nowSec += dtSec

            clockEngine.update(dtSec, nowSec, snapshot)
            advancePrecipitation(dtSec)
            invalidate()
            postDelayed(this, 33L)
        }
    }

    private fun advancePrecipitation(dtSec: Float) {
        val cat = snapshot?.category ?: return
        val isPrecip = cat == WeatherConditionCategory.RAIN_LIGHT ||
            cat == WeatherConditionCategory.RAIN_MODERATE ||
            cat == WeatherConditionCategory.RAIN_HEAVY ||
            cat == WeatherConditionCategory.THUNDERSTORM ||
            cat == WeatherConditionCategory.SNOW
        if (!isPrecip) {
            lightningAlpha = 0
            return
        }

        val speedScale = if (cat == WeatherConditionCategory.SNOW) 0.28f else 1.0f
        for (d in rainDrops) {
            d.y += d.speed * speedScale * dtSec
            d.x += (if (windEnabled) 22f else 0f) * dtSec
            if (d.y > logicH + 12f) {
                d.y = -12f
                d.x = rng.nextFloat() * logicW
            }
            if (d.x > logicW + 12f) d.x = -12f
        }

        if (cat == WeatherConditionCategory.THUNDERSTORM && animationIntensity > 0.15f) {
            if (lightningAlpha > 0) {
                lightningAlpha = (lightningAlpha - (dtSec * 240f).toInt()).coerceAtLeast(0)
            } else if (rng.nextFloat() < dtSec * 0.14f) {
                lightningAlpha = 35
            }
        } else {
            lightningAlpha = 0
        }
    }

    private fun currentHourFloat(): Float {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60f
    }

    private fun interpolatePalette(hr: Float): Keyframe {
        var i = 0
        while (i < keyframes.size - 2 && hr > keyframes[i + 1].h) i++
        val a = keyframes[i]
        val b = keyframes[i + 1]
        val tt = ((hr - a.h) / (b.h - a.h)).coerceIn(0f, 1f)

        var top = blendArgb(a.top, b.top, tt)
        var mid = blendArgb(a.mid, b.mid, tt)
        var hor = blendArgb(a.hor, b.hor, tt)
        var r0 = blendArgb(a.r0, b.r0, tt)
        var r1 = blendArgb(a.r1, b.r1, tt)
        var r2 = blendArgb(a.r2, b.r2, tt)
        val cl = blendArgb(a.cl, b.cl, tt)

        // Mute daylight palette when real weather is overcast, rainy, or stormy
        when (snapshot?.category) {
            WeatherConditionCategory.OVERCAST,
            WeatherConditionCategory.FOG_MIST -> {
                top = blendArgb(top, Color.parseColor("#2A3542"), 0.55f)
                mid = blendArgb(mid, Color.parseColor("#475569"), 0.55f)
                hor = blendArgb(hor, Color.parseColor("#64748B"), 0.55f)
            }
            WeatherConditionCategory.RAIN_LIGHT,
            WeatherConditionCategory.RAIN_MODERATE,
            WeatherConditionCategory.RAIN_HEAVY -> {
                top = blendArgb(top, Color.parseColor("#182232"), 0.68f)
                mid = blendArgb(mid, Color.parseColor("#2C3E50"), 0.68f)
                hor = blendArgb(hor, Color.parseColor("#465C71"), 0.68f)
            }
            WeatherConditionCategory.THUNDERSTORM -> {
                top = blendArgb(top, Color.parseColor("#0B0F17"), 0.82f)
                mid = blendArgb(mid, Color.parseColor("#1E293B"), 0.82f)
                hor = blendArgb(hor, Color.parseColor("#334155"), 0.82f)
            }
            else -> Unit
        }

        if (launcherStyle == LauncherStyle.MINIMAL) {
            top = Color.parseColor("#050811")
            mid = Color.parseColor("#0B101B")
            hor = Color.parseColor("#121A29")
            r0 = Color.parseColor("#111827")
            r1 = Color.parseColor("#0B111E")
            r2 = Color.parseColor("#070B14")
        }

        return Keyframe(hr, top, mid, hor, r0, r1, r2, cl)
    }

    private fun bezierArc(u: Float): Pair<Float, Float> {
        val a = (1f - u) * (1f - u)
        val b = 2f * (1f - u) * u
        val d = u * u
        return Pair(a * 12f + b * 120f + d * 228f, a * 202f + b * 55f + d * 202f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return

        canvas.save()
        canvas.scale(vw / logicW, vh / logicH)

        val hr = currentHourFloat()
        val pal = interpolatePalette(hr)
        val starAlpha = when {
            hr < 4.5f || hr > 20.5f -> 1f
            hr in 6.5f..18.5f -> 0f
            hr <= 6.5f -> (6.5f - hr) / 2f
            else -> (hr - 18.5f) / 2f
        }
        val sunAlpha = (min((hr - 5.4f) / 0.6f, (18.6f - hr) / 0.6f)).coerceIn(0f, 1f)
        val mh = if (hr < 12f) hr + 24f else hr
        val moonAlpha = (min((mh - 17.4f) / 0.6f, (30.6f - mh) / 0.6f)).coerceIn(0f, 1f)

        val sunPos = bezierArc(((hr - 6f) / 12f).coerceIn(0f, 1f))
        val moonPos = bezierArc(if (hr >= 18f || hr < 6f) ((mh - 18f) / 12f).coerceIn(0f, 1f) else 0.4f)

        // 1. Multi-stop Sky Gradient
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 0f, logicH,
            intArrayOf(pal.top, pal.mid, pal.hor, pal.hor),
            floatArrayOf(0f, 0.42f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, logicW, logicH, paint)
        paint.shader = null

        // 2. Stars
        if (starAlpha > 0.02f) {
            for (s in stars) {
                val a = starAlpha * (0.5f + 0.5f * sin(nowSec * 2f + s.phase))
                paint.color = Color.argb((a * 255).toInt().coerceIn(0, 255), 255, 255, 255)
                canvas.drawCircle(s.x, s.y, s.r, paint)
            }
        }

        // 3. Dotted Sun/Moon Trajectory Arc
        path.reset()
        path.moveTo(12f, 202f)
        path.quadTo(120f, 55f, 228f, 202f)
        canvas.drawPath(path, arcPaint)

        // 4. Sun Orb
        if (sunAlpha > 0.02f && snapshot?.category != WeatherConditionCategory.THUNDERSTORM) {
            val sx = sunPos.first
            val sy = sunPos.second
            paint.shader = RadialGradient(
                sx, sy, 75f + 4f * sin(nowSec * 1.2f),
                Color.argb((140 * sunAlpha).toInt(), 255, 214, 130),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(sx, sy, 82f, paint)
            paint.shader = RadialGradient(
                sx - 3f, sy - 3f, 19f,
                intArrayOf(Color.parseColor("#FFFBE0"), Color.parseColor("#FFD66B"), Color.parseColor("#F5A623")),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(sx, sy, 18f, paint)
            paint.shader = null
        }

        // 5. Crescent Moon Orb
        if (moonAlpha > 0.02f) {
            val mx = moonPos.first
            val my = moonPos.second
            paint.shader = RadialGradient(
                mx, my, 58f,
                Color.argb((75 * moonAlpha).toInt(), 200, 215, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(mx, my, 60f, paint)
            paint.shader = null

            paint.color = Color.argb((240 * moonAlpha).toInt(), 223, 229, 247)
            canvas.drawCircle(mx, my, 16f, paint)
            paint.color = Color.argb((145 * moonAlpha).toInt(), 20, 26, 60)
            canvas.drawCircle(mx + 6f, my - 2f, 14f, paint)
        }

        // 6. Drifting Volumetric Clouds (scaled by wind speed)
        val windSpeedMul = if (!windEnabled) 0.2f else when (snapshot?.windStrength ?: WindStrength.LIGHT) {
            WindStrength.CALM -> 0.45f
            WindStrength.LIGHT -> 0.9f
            WindStrength.MODERATE -> 1.5f
            WindStrength.STRONG -> 2.1f
            WindStrength.STORM -> 2.8f
        } * (0.4f + animationIntensity * 0.8f)

        val activeCloudCount = when (snapshot?.category) {
            WeatherConditionCategory.CLEAR -> 2
            WeatherConditionCategory.PARTLY_CLOUDY, null -> 3
            else -> 4
        }
        paint.color = pal.cl
        for (i in 0 until activeCloudCount) {
            val q = clouds[i]
            val cx = ((q.x + nowSec * q.v * windSpeedMul) % (logicW + 160f)) - 80f
            val s = q.s
            drawEllipse(canvas, cx, q.y, 34f * s, 10f * s)
            drawEllipse(canvas, cx - 22f * s, q.y + 4f * s, 22f * s, 8f * s)
            drawEllipse(canvas, cx + 24f * s, q.y + 3f * s, 26f * s, 8f * s)
        }

        // 7. Layered Mountain Ridges + Night Extras (Aurora / Mist / Lake)
        drawRidge(canvas, 0, pal.r0, nowSec)
        drawRidge(canvas, 1, pal.r1, nowSec)
        if (nightLandscapeMode == 0) drawAurora(canvas, nowSec, starAlpha)
        drawRidge(canvas, 2, pal.r2, nowSec)
        if (nightLandscapeMode == 2) drawLake(canvas, nowSec, pal, sunPos, sunAlpha, moonPos, moonAlpha)
        if (nightLandscapeMode == 1) drawMist(canvas, nowSec, starAlpha)

        // 8. Fireflies / Floating Pollen + Sun Rays
        drawParticles(canvas, nowSec, hr, starAlpha)
        drawSunRays(canvas, nowSec, sunPos, sunAlpha * (1f - starAlpha))

        // 9. Rain / Snow if active in real weather
        drawPrecipitation(canvas)

        // 10. Stepping-Stone Glass Clock + Wind Gusts + Window Cleaner
        clockEngine.drawClockAndWinds(canvas, nowSec, pal.hor)

        if (lightningAlpha > 0) {
            paint.color = Color.argb(lightningAlpha, 255, 255, 255)
            canvas.drawRect(0f, 0f, logicW, logicH, paint)
        }

        canvas.restore()
    }

    private fun drawRidge(canvas: Canvas, index: Int, color: Int, t: Float) {
        val baseY = when (index) {
            0 -> logicH * 0.46f
            1 -> logicH * 0.56f
            else -> logicH * 0.69f
        }
        val amp = 10f + index * 2f
        val phase = 0.5f + index * 1.8f
        val speed = 0.3f + index * 0.1f

        path.reset()
        path.moveTo(0f, logicH)
        var x = 0f
        while (x <= logicW) {
            val y = baseY + amp * sin(x * 0.021f + phase) + amp * 0.45f * sin(x * 0.047f + phase * 2f + t * speed)
            path.lineTo(x, y)
            x += 6f
        }
        path.lineTo(logicW, logicH)
        path.close()

        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun drawAurora(canvas: Canvas, t: Float, nightFactor: Float) {
        val m = 0.12f + 0.65f * nightFactor
        for (k in 0 until 3) {
            val y0 = logicH * 0.58f + k * 24f
            val h = 100f - k * 14f
            val hue = (((1f - nightFactor) * (330f + k * 30f + 30f * sin(t * 0.4f + k)) +
                nightFactor * (140f + k * 50f + 25f * sin(t * 0.4f + k))) % 360f + 360f) % 360f
            val midColor = Color.HSVToColor((125 * m).toInt().coerceIn(0, 255), floatArrayOf(hue, 0.82f, 0.72f))

            paint.shader = LinearGradient(
                0f, y0 - 16f, 0f, y0 + h,
                intArrayOf(Color.TRANSPARENT, midColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            path.reset()
            path.moveTo(0f, y0)
            var x = 0f
            while (x <= logicW) {
                path.lineTo(x, y0 + 18f * sin(x * 0.02f + t * 0.7f + k * 2f))
                x += 8f
            }
            x = logicW
            while (x >= 0f) {
                path.lineTo(x, y0 + h + 12f * sin(x * 0.025f - t * 0.5f + k))
                x -= 8f
            }
            path.close()
            canvas.drawPath(path, paint)
            paint.shader = null
        }
    }

    private fun drawMist(canvas: Canvas, t: Float, nightFactor: Float) {
        val alpha = ((0.05f + 0.03f * (1f - nightFactor)) * 255).toInt()
        paint.color = Color.argb(alpha, 255, 255, 255)
        for (k in 0 until 3) {
            val cx = ((t * (6f + k * 4f) + k * 110f) % (logicW + 240f)) - 120f
            val cy = logicH * (0.66f + k * 0.07f)
            for (j in 0 until 3) {
                drawEllipse(canvas, cx, cy, 110f - j * 28f, 16f - j * 3f)
            }
        }
    }

    private fun drawLake(
        canvas: Canvas,
        t: Float,
        pal: Keyframe,
        sunPos: Pair<Float, Float>,
        sunAlpha: Float,
        moonPos: Pair<Float, Float>,
        moonAlpha: Float
    ) {
        val y0 = logicH * 0.77f
        paint.shader = LinearGradient(0f, y0, 0f, logicH, blendArgb(pal.hor, pal.mid, 0.35f), pal.mid, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, y0, logicW, logicH, paint)
        paint.shader = null

        paint.color = Color.argb(52, 255, 255, 255)
        canvas.drawRect(0f, y0, logicW, y0 + 1f, paint)

        if (sunAlpha > 0.05f) {
            drawWaterReflection(canvas, sunPos.first, y0, sunAlpha, Color.rgb(255, 214, 130), t)
        }
        if (moonAlpha > 0.05f) {
            drawWaterReflection(canvas, moonPos.first, y0, moonAlpha, Color.rgb(220, 230, 255), t)
        }
    }

    private fun drawWaterReflection(canvas: Canvas, rx: Float, y0: Float, alpha: Float, baseRgb: Int, t: Float) {
        for (j in 0 until 12) {
            val yy = y0 + 6f + j * (logicH - y0 - 8f) / 12f
            val w = (26f - j * 1.6f) + 5f * sin(t * 2f + j)
            val o = 3f * sin(t * 1.4f + j)
            val a = (0.55f * alpha * (1f - j / 12f) * 255).toInt().coerceIn(0, 255)
            paint.color = Color.argb(a, Color.red(baseRgb), Color.green(baseRgb), Color.blue(baseRgb))
            canvas.drawRect(rx + o - w / 2f, yy, rx + o + w / 2f, yy + 1.6f, paint)
        }
    }

    private fun drawParticles(canvas: Canvas, t: Float, hr: Float, nightFactor: Float) {
        val dusk = (1f - abs(hr - 18f) / 2f).coerceIn(0f, 1f)
        val ff = (nightFactor + (1f - nightFactor) * 0.5f * dusk).coerceIn(0f, 1f)
        val pa = (1f - nightFactor) * 0.85f

        for (f in fireflies) {
            val a = 0.5f + 0.5f * sin(t * 2f + f.p * 3f)
            if (ff > 0.03f) {
                val px = f.x + 14f * sin(t * 0.5f + f.p)
                val py = logicH * 0.52f + f.y * logicH * 0.34f + 6f * sin(t * 0.9f + f.p * 2f)
                paint.color = Color.argb((0.18f * a * ff * 255).toInt(), 215, 255, 110)
                canvas.drawCircle(px, py, 6f, paint)
                paint.color = Color.argb(((0.25f + 0.75f * a) * ff * 255).toInt(), 225, 255, 150)
                canvas.drawCircle(px, py, 1.6f, paint)
            }
            if (pa > 0.03f) {
                val qx = ((f.x + t * (4f + f.p)) % (logicW + 20f)) - 10f
                val qy = logicH * 0.92f - ((t * (5f + f.p) + f.p * 50f) % (logicH * 0.45f))
                paint.color = Color.argb((0.55f * a * pa * 255).toInt(), 255, 255, 235)
                canvas.drawCircle(qx, qy, 1.2f, paint)
            }
        }
    }

    private fun drawSunRays(canvas: Canvas, t: Float, sunPos: Pair<Float, Float>, alpha: Float) {
        if (alpha < 0.05f) return
        for (k in 0 until 6) {
            val ang = 1.57f - 0.5f + k * 0.2f + sin(t * 0.3f + k * 1.3f) * 0.06f
            val len = 320f
            val a = (0.08f * alpha * (0.6f + 0.4f * sin(t * 0.8f + k)) * 255).toInt().coerceIn(0, 255)
            paint.color = Color.argb(a, 255, 244, 200)
            path.reset()
            path.moveTo(sunPos.first, sunPos.second)
            path.lineTo(sunPos.first + cos(ang - 0.05f) * len, sunPos.second + sin(ang - 0.05f) * len)
            path.lineTo(sunPos.first + cos(ang + 0.05f) * len, sunPos.second + sin(ang + 0.05f) * len)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun drawPrecipitation(canvas: Canvas) {
        val cat = snapshot?.category ?: return
        val count = when (cat) {
            WeatherConditionCategory.RAIN_LIGHT -> 16
            WeatherConditionCategory.RAIN_MODERATE -> 28
            WeatherConditionCategory.RAIN_HEAVY,
            WeatherConditionCategory.THUNDERSTORM -> 40
            WeatherConditionCategory.SNOW -> 24
            else -> return
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (cat == WeatherConditionCategory.SNOW) 2.5f else 1.1f
        paint.color = Color.argb(175, 224, 242, 254)
        for (i in 0 until count) {
            val d = rainDrops[i]
            if (cat == WeatherConditionCategory.SNOW) {
                canvas.drawCircle(d.x, d.y, 1.6f, paint)
            } else {
                canvas.drawLine(d.x, d.y, d.x + 2.5f, d.y + d.len, paint)
            }
        }
    }

    private fun drawEllipse(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float) {
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        canvas.drawOval(rect, paint)
    }

    private fun blendArgb(c1: Int, c2: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(c1) * inv + Color.alpha(c2) * t).roundToInt(),
            (Color.red(c1) * inv + Color.red(c2) * t).roundToInt(),
            (Color.green(c1) * inv + Color.green(c2) * t).roundToInt(),
            (Color.blue(c1) * inv + Color.blue(c2) * t).roundToInt()
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        setActive(false)
    }
}
