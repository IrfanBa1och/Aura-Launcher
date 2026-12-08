package com.aura.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.aura.launcher.model.LauncherStyle
import com.aura.launcher.model.TimeOfDayPhase
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.model.WindStrength
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class DynamicWeatherWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var launcherStyle: LauncherStyle = LauncherStyle.DYNAMIC_WEATHER
    private var snapshot: WeatherSnapshot? = null
    private var windEnabled: Boolean = true
    private var animationIntensity: Float = 0.75f
    private var isActive: Boolean = false

    private var tickPhase: Float = 0f
    private var lastFrameTimeMs: Long = 0L
    private var lightningAlpha: Int = 0
    private var cachedWidth: Int = 0
    private var cachedHeight: Int = 0
    private var lastTopColor: Int = 0
    private var lastBottomColor: Int = 0

    private val skyPaint = Paint()
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val cloudBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val cloudFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val windStreakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2f
    }
    private val fogPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val flashPaint = Paint().apply {
        color = Color.WHITE
        alpha = 0
    }

    private data class Particle(
        var xNorm: Float,
        var yNorm: Float,
        val size: Float,
        val speedFactor: Float
    )

    private data class Star(
        val xNorm: Float,
        val yNorm: Float,
        val radius: Float,
        val phaseOffset: Float
    )

    private val rng = Random(42)
    private val particles: List<Particle> = List(42) {
        Particle(
            xNorm = rng.nextFloat(),
            yNorm = rng.nextFloat(),
            size = 5f + rng.nextFloat() * 9f,
            speedFactor = 0.65f + rng.nextFloat() * 0.75f
        )
    }

    private val stars: List<Star> = List(28) {
        Star(
            xNorm = rng.nextFloat(),
            yNorm = rng.nextFloat() * 0.52f,
            radius = 1.2f + rng.nextFloat() * 1.8f,
            phaseOffset = rng.nextFloat() * 6.28f
        )
    }

    fun applyState(
        style: LauncherStyle,
        weather: WeatherSnapshot?,
        windEnabled: Boolean,
        intensityPercent: Int
    ) {
        this.launcherStyle = style
        this.snapshot = weather
        this.windEnabled = windEnabled
        this.animationIntensity = (intensityPercent / 100f).coerceIn(0f, 1f)
        rebuildSkyShaderIfNeeded(force = true)
        configureVisualsForWeather()
        invalidate()
        if (isActive && animationIntensity > 0.02f) {
            removeCallbacks(frameRunnable)
            lastFrameTimeMs = System.nanoTime() / 1_000_000L
            post(frameRunnable)
        }
    }

    fun setActive(active: Boolean) {
        this.isActive = active
        removeCallbacks(frameRunnable)
        if (active && animationIntensity > 0.02f) {
            lastFrameTimeMs = System.nanoTime() / 1_000_000L
            post(frameRunnable)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cachedWidth = w
        cachedHeight = h
        rebuildSkyShaderIfNeeded(force = true)
    }

    private fun rebuildSkyShaderIfNeeded(force: Boolean) {
        val w = if (width > 0) width else cachedWidth
        val h = if (height > 0) height else cachedHeight
        if (w <= 0 || h <= 0) return

        val phase = WeatherVisualMapper.currentTimePhase()
        val colors = WeatherVisualMapper.resolveSkyGradient(launcherStyle, phase, snapshot?.category)
        if (!force && colors[0] == lastTopColor && colors[1] == lastBottomColor) return

        lastTopColor = colors[0]
        lastBottomColor = colors[1]
        skyPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            colors[0],
            colors[1],
            Shader.TileMode.CLAMP
        )

        val orbColor = when (phase) {
            TimeOfDayPhase.MORNING -> Color.argb(85, 253, 224, 71)
            TimeOfDayPhase.AFTERNOON -> Color.argb(95, 254, 240, 138)
            TimeOfDayPhase.EVENING -> Color.argb(105, 251, 146, 60)
            TimeOfDayPhase.NIGHT -> Color.argb(75, 186, 230, 253)
        }
        val orbX = w * 0.78f
        val orbY = h * 0.18f
        val orbRadius = w * 0.34f
        orbPaint.shader = RadialGradient(
            orbX,
            orbY,
            orbRadius,
            orbColor,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    private fun configureVisualsForWeather() {
        val cat = snapshot?.category ?: WeatherConditionCategory.PARTLY_CLOUDY
        when (cat) {
            WeatherConditionCategory.CLEAR -> {
                cloudBackPaint.color = Color.argb(28, 255, 255, 255)
                cloudFrontPaint.color = Color.argb(42, 255, 255, 255)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.PARTLY_CLOUDY -> {
                cloudBackPaint.color = Color.argb(48, 226, 232, 240)
                cloudFrontPaint.color = Color.argb(76, 248, 250, 252)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.CLOUDY -> {
                cloudBackPaint.color = Color.argb(72, 148, 163, 184)
                cloudFrontPaint.color = Color.argb(105, 203, 213, 225)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.OVERCAST -> {
                cloudBackPaint.color = Color.argb(95, 100, 116, 139)
                cloudFrontPaint.color = Color.argb(130, 148, 163, 184)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.FOG_MIST -> {
                cloudBackPaint.color = Color.argb(55, 203, 213, 225)
                cloudFrontPaint.color = Color.argb(80, 226, 232, 240)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.argb(85, 203, 213, 225)
            }
            WeatherConditionCategory.RAIN_LIGHT -> {
                cloudBackPaint.color = Color.argb(85, 100, 116, 139)
                cloudFrontPaint.color = Color.argb(115, 148, 163, 184)
                particlePaint.color = Color.argb(145, 186, 230, 253)
                particlePaint.strokeWidth = 2.2f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.RAIN_MODERATE -> {
                cloudBackPaint.color = Color.argb(105, 71, 85, 105)
                cloudFrontPaint.color = Color.argb(138, 100, 116, 139)
                particlePaint.color = Color.argb(175, 186, 230, 253)
                particlePaint.strokeWidth = 2.8f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.RAIN_HEAVY -> {
                cloudBackPaint.color = Color.argb(125, 51, 65, 85)
                cloudFrontPaint.color = Color.argb(155, 71, 85, 105)
                particlePaint.color = Color.argb(205, 224, 242, 254)
                particlePaint.strokeWidth = 3.4f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.SNOW -> {
                cloudBackPaint.color = Color.argb(80, 203, 213, 225)
                cloudFrontPaint.color = Color.argb(115, 241, 245, 249)
                particlePaint.color = Color.argb(225, 255, 255, 255)
                particlePaint.strokeWidth = 5.5f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.THUNDERSTORM -> {
                cloudBackPaint.color = Color.argb(135, 30, 41, 59)
                cloudFrontPaint.color = Color.argb(165, 51, 65, 85)
                particlePaint.color = Color.argb(200, 186, 230, 253)
                particlePaint.strokeWidth = 3.2f
                fogPaint.color = Color.TRANSPARENT
            }
        }
        windStreakPaint.color = Color.argb(55, 226, 232, 240)
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isActive || animationIntensity <= 0.02f) return
            val nowMs = System.nanoTime() / 1_000_000L
            val dtSec = ((nowMs - lastFrameTimeMs).coerceIn(10L, 65L)) / 1000f
            lastFrameTimeMs = nowMs

            advanceSimulation(dtSec)
            invalidate()
            postDelayed(this, 33L)
        }
    }

    private fun advanceSimulation(dtSec: Float) {
        val speedMultiplier = resolveWindMultiplier() * animationIntensity
        tickPhase += dtSec * (0.45f + speedMultiplier * 1.9f)

        val cat = snapshot?.category ?: WeatherConditionCategory.PARTLY_CLOUDY
        val isPrecip = cat == WeatherConditionCategory.RAIN_LIGHT ||
            cat == WeatherConditionCategory.RAIN_MODERATE ||
            cat == WeatherConditionCategory.RAIN_HEAVY ||
            cat == WeatherConditionCategory.THUNDERSTORM ||
            cat == WeatherConditionCategory.SNOW

        val windAngleRad = Math.toRadians(snapshot?.windDirectionDeg ?: 90.0)
        val dirX = cos(windAngleRad).toFloat()

        if (isPrecip) {
            val fallSpeed = when (cat) {
                WeatherConditionCategory.SNOW -> 0.18f
                WeatherConditionCategory.RAIN_LIGHT -> 0.65f
                WeatherConditionCategory.RAIN_MODERATE -> 0.95f
                WeatherConditionCategory.RAIN_HEAVY,
                WeatherConditionCategory.THUNDERSTORM -> 1.28f
                else -> 0.6f
            } * (0.55f + animationIntensity * 0.75f)

            val driftX = if (windEnabled) dirX * (0.10f + speedMultiplier * 0.30f) else 0f

            for (p in particles) {
                p.yNorm += fallSpeed * p.speedFactor * dtSec
                p.xNorm += driftX * p.speedFactor * dtSec
                if (p.yNorm > 1.05f) {
                    p.yNorm = -0.05f
                    p.xNorm = rng.nextFloat()
                }
                if (p.xNorm > 1.05f) p.xNorm = -0.05f
                if (p.xNorm < -0.05f) p.xNorm = 1.05f
            }
        }

        if (cat == WeatherConditionCategory.THUNDERSTORM && animationIntensity > 0.15f) {
            if (lightningAlpha > 0) {
                lightningAlpha = (lightningAlpha - (dtSec * 240f).toInt()).coerceAtLeast(0)
            } else if (rng.nextFloat() < dtSec * 0.14f) {
                lightningAlpha = 32
            }
        } else {
            lightningAlpha = 0
        }
    }

    private fun resolveWindMultiplier(): Float {
        if (!windEnabled) return 0.15f
        val strength = snapshot?.windStrength ?: WindStrength.LIGHT
        return when (strength) {
            WindStrength.CALM -> 0.25f
            WindStrength.LIGHT -> 0.65f
            WindStrength.MODERATE -> 1.15f
            WindStrength.STRONG -> 1.65f
            WindStrength.STORM -> 2.20f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (skyPaint.shader == null) {
            rebuildSkyShaderIfNeeded(force = true)
        }
        canvas.drawRect(0f, 0f, w, h, skyPaint)

        val phase = WeatherVisualMapper.currentTimePhase()
        val cat = snapshot?.category ?: WeatherConditionCategory.PARTLY_CLOUDY

        // Draw subtle twinkling stars on clear/partly cloudy nights
        if (phase == TimeOfDayPhase.NIGHT &&
            (cat == WeatherConditionCategory.CLEAR || cat == WeatherConditionCategory.PARTLY_CLOUDY)
        ) {
            for (s in stars) {
                val twinkle = 0.55f + 0.45f * sin((tickPhase * 1.4f + s.phaseOffset).toDouble()).toFloat()
                starPaint.alpha = (160 * twinkle).toInt().coerceIn(40, 210)
                canvas.drawCircle(s.xNorm * w, s.yNorm * h, s.radius, starPaint)
            }
        }

        // Draw ambient sun/moon glow when sky isn't completely storm-blocked
        if (cat != WeatherConditionCategory.THUNDERSTORM && cat != WeatherConditionCategory.OVERCAST) {
            canvas.drawCircle(w * 0.78f, h * 0.18f, w * 0.34f, orbPaint)
        }

        // Draw multi-puff volumetric clouds
        val cloudClusters = when (cat) {
            WeatherConditionCategory.CLEAR -> 2
            WeatherConditionCategory.PARTLY_CLOUDY -> 4
            WeatherConditionCategory.CLOUDY -> 5
            WeatherConditionCategory.OVERCAST,
            WeatherConditionCategory.RAIN_LIGHT,
            WeatherConditionCategory.RAIN_MODERATE,
            WeatherConditionCategory.RAIN_HEAVY,
            WeatherConditionCategory.THUNDERSTORM -> 6
            WeatherConditionCategory.FOG_MIST,
            WeatherConditionCategory.SNOW -> 4
        }

        val windMultiplier = resolveWindMultiplier() * animationIntensity
        val windAngleRad = Math.toRadians(snapshot?.windDirectionDeg ?: 90.0)
        val windSign = if (cos(windAngleRad) >= 0.0) 1f else -1f

        for (i in 0 until cloudClusters) {
            val layerY = h * (0.11f + (i % 3) * 0.085f)
            val span = w * (0.48f + (i % 2) * 0.18f)
            val speed = (0.045f + (i % 3) * 0.018f) * (0.35f + windMultiplier)
            val progress = ((i * 0.27f + tickPhase * speed * windSign) % 1.5f + 1.5f) % 1.5f
            val centerX = (progress - 0.25f) * w

            drawCloudCluster(canvas, centerX, layerY, span)
        }

        // Draw wind breeze lines when wind is enabled and at least light/moderate
        if (windEnabled && animationIntensity > 0.1f &&
            (snapshot?.windStrength ?: WindStrength.LIGHT) != WindStrength.CALM
        ) {
            val streakCount = when (snapshot?.windStrength) {
                WindStrength.STORM, WindStrength.STRONG -> 6
                WindStrength.MODERATE -> 4
                else -> 2
            }
            for (i in 0 until streakCount) {
                val sy = h * (0.38f + i * 0.07f)
                val progress = ((i * 0.33f + tickPhase * (0.22f + windMultiplier * 0.18f) * windSign) % 1.3f + 1.3f) % 1.3f
                val sx = (progress - 0.15f) * w
                val len = w * (0.12f + windMultiplier * 0.06f) * windSign
                canvas.drawLine(sx, sy, sx + len, sy + sin((tickPhase + i).toDouble()).toFloat() * 4f, windStreakPaint)
            }
        }

        if (cat == WeatherConditionCategory.FOG_MIST && fogPaint.color != Color.TRANSPARENT) {
            val mistShift = sin(tickPhase.toDouble()).toFloat() * 24f * (0.4f + windMultiplier)
            canvas.drawRect(0f, h * 0.32f + mistShift, w, h * 0.68f + mistShift, fogPaint)
        }

        val isPrecip = cat == WeatherConditionCategory.RAIN_LIGHT ||
            cat == WeatherConditionCategory.RAIN_MODERATE ||
            cat == WeatherConditionCategory.RAIN_HEAVY ||
            cat == WeatherConditionCategory.THUNDERSTORM ||
            cat == WeatherConditionCategory.SNOW

        if (isPrecip && particlePaint.strokeWidth > 0f) {
            val activeCount = when (cat) {
                WeatherConditionCategory.RAIN_LIGHT -> 18
                WeatherConditionCategory.RAIN_MODERATE -> 28
                WeatherConditionCategory.RAIN_HEAVY,
                WeatherConditionCategory.THUNDERSTORM -> 42
                WeatherConditionCategory.SNOW -> 26
                else -> 14
            }
            val leanX = if (windEnabled) windSign * (5f + windMultiplier * 12f) else 0f

            for (i in 0 until activeCount) {
                val p = particles[i]
                val px = p.xNorm * w
                val py = p.yNorm * h
                if (cat == WeatherConditionCategory.SNOW) {
                    canvas.drawCircle(px, py, p.size * 0.45f, particlePaint)
                } else {
                    canvas.drawLine(px, py, px + leanX, py + p.size * 2.4f, particlePaint)
                }
            }
        }

        if (lightningAlpha > 0) {
            flashPaint.alpha = lightningAlpha
            canvas.drawRect(0f, 0f, w, h, flashPaint)
        }
    }

    private fun drawCloudCluster(canvas: Canvas, cx: Float, cy: Float, widthSpan: Float) {
        val rMain = widthSpan * 0.24f
        val rLeft = widthSpan * 0.18f
        val rRight = widthSpan * 0.20f

        canvas.drawCircle(cx - rMain * 0.85f, cy + rMain * 0.18f, rLeft, cloudBackPaint)
        canvas.drawCircle(cx + rMain * 0.85f, cy + rMain * 0.15f, rRight, cloudBackPaint)
        canvas.drawCircle(cx, cy, rMain, cloudFrontPaint)
        canvas.drawCircle(cx - rMain * 0.45f, cy + rMain * 0.10f, rLeft * 0.92f, cloudFrontPaint)
        canvas.drawCircle(cx + rMain * 0.45f, cy + rMain * 0.12f, rRight * 0.90f, cloudFrontPaint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        setActive(false)
    }
}
