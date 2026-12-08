package com.aura.launcher.ui.wallpaper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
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

    private var snapshot: WeatherSnapshot? = null
    private var windEnabled: Boolean = true
    private var animationIntensity: Float = 0.7f
    private var isActive: Boolean = false

    private var tickPhase: Float = 0f
    private var lastFrameTimeMs: Long = 0L
    private var lightningAlpha: Int = 0

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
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

    private val rng = Random(42)
    private val particles: List<Particle> = List(36) {
        Particle(
            xNorm = rng.nextFloat(),
            yNorm = rng.nextFloat(),
            size = 4f + rng.nextFloat() * 8f,
            speedFactor = 0.6f + rng.nextFloat() * 0.8f
        )
    }

    private val cloudRect = RectF()

    fun applyState(
        baseColor: Int,
        weather: WeatherSnapshot?,
        windEnabled: Boolean,
        intensityPercent: Int
    ) {
        skyPaint.color = baseColor
        this.snapshot = weather
        this.windEnabled = windEnabled
        this.animationIntensity = (intensityPercent / 100f).coerceIn(0f, 1f)
        configureVisualsForWeather()
        invalidate()
    }

    fun setActive(active: Boolean) {
        if (this.isActive == active) return
        this.isActive = active
        if (active && animationIntensity > 0.02f) {
            lastFrameTimeMs = System.nanoTime() / 1_000_000L
            postOnAnimation(frameRunnable)
        } else {
            removeCallbacks(frameRunnable)
        }
    }

    private fun configureVisualsForWeather() {
        val cat = snapshot?.category ?: WeatherConditionCategory.CLEAR
        when (cat) {
            WeatherConditionCategory.CLEAR -> {
                cloudPaint.color = Color.argb(18, 255, 255, 255)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.PARTLY_CLOUDY -> {
                cloudPaint.color = Color.argb(46, 241, 245, 249)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.CLOUDY -> {
                cloudPaint.color = Color.argb(82, 203, 213, 225)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.OVERCAST -> {
                cloudPaint.color = Color.argb(115, 148, 163, 184)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.FOG_MIST -> {
                cloudPaint.color = Color.argb(55, 226, 232, 240)
                particlePaint.strokeWidth = 0f
                fogPaint.color = Color.argb(68, 203, 213, 225)
            }
            WeatherConditionCategory.RAIN_LIGHT -> {
                cloudPaint.color = Color.argb(95, 148, 163, 184)
                particlePaint.color = Color.argb(120, 186, 230, 253)
                particlePaint.strokeWidth = 2f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.RAIN_MODERATE -> {
                cloudPaint.color = Color.argb(115, 100, 116, 139)
                particlePaint.color = Color.argb(155, 186, 230, 253)
                particlePaint.strokeWidth = 2.6f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.RAIN_HEAVY -> {
                cloudPaint.color = Color.argb(135, 71, 85, 105)
                particlePaint.color = Color.argb(185, 224, 242, 254)
                particlePaint.strokeWidth = 3.2f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.SNOW -> {
                cloudPaint.color = Color.argb(90, 226, 232, 240)
                particlePaint.color = Color.argb(210, 255, 255, 255)
                particlePaint.strokeWidth = 5f
                fogPaint.color = Color.TRANSPARENT
            }
            WeatherConditionCategory.THUNDERSTORM -> {
                cloudPaint.color = Color.argb(145, 51, 65, 85)
                particlePaint.color = Color.argb(180, 186, 230, 253)
                particlePaint.strokeWidth = 3f
                fogPaint.color = Color.TRANSPARENT
            }
        }
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!isActive || animationIntensity <= 0.02f) return
            val nowMs = System.nanoTime() / 1_000_000L
            val dtSec = ((nowMs - lastFrameTimeMs).coerceIn(8L, 60L)) / 1000f
            lastFrameTimeMs = nowMs

            advanceSimulation(dtSec)
            invalidate()

            // ~30 FPS target to keep CPU and battery usage gentle on 2 GB RAM devices
            postDelayed(this, 33L)
        }
    }

    private fun advanceSimulation(dtSec: Float) {
        val speedMultiplier = resolveWindMultiplier() * animationIntensity
        tickPhase += dtSec * (0.25f + speedMultiplier * 1.4f)

        val cat = snapshot?.category ?: WeatherConditionCategory.CLEAR
        val isPrecip = cat == WeatherConditionCategory.RAIN_LIGHT ||
            cat == WeatherConditionCategory.RAIN_MODERATE ||
            cat == WeatherConditionCategory.RAIN_HEAVY ||
            cat == WeatherConditionCategory.THUNDERSTORM ||
            cat == WeatherConditionCategory.SNOW

        val windAngleRad = Math.toRadians(snapshot?.windDirectionDeg ?: 90.0)
        val dirX = cos(windAngleRad).toFloat()

        if (isPrecip) {
            val fallSpeed = when (cat) {
                WeatherConditionCategory.SNOW -> 0.16f
                WeatherConditionCategory.RAIN_LIGHT -> 0.55f
                WeatherConditionCategory.RAIN_MODERATE -> 0.85f
                WeatherConditionCategory.RAIN_HEAVY,
                WeatherConditionCategory.THUNDERSTORM -> 1.15f
                else -> 0.5f
            } * (0.5f + animationIntensity * 0.7f)

            val driftX = if (windEnabled) dirX * (0.08f + speedMultiplier * 0.25f) else 0f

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
                lightningAlpha = (lightningAlpha - (dtSec * 220f).toInt()).coerceAtLeast(0)
            } else if (rng.nextFloat() < dtSec * 0.12f) {
                lightningAlpha = 26
            }
        } else {
            lightningAlpha = 0
        }
    }

    private fun resolveWindMultiplier(): Float {
        if (!windEnabled) return 0f
        val strength = snapshot?.windStrength ?: WindStrength.CALM
        return when (strength) {
            WindStrength.CALM -> 0.12f
            WindStrength.LIGHT -> 0.45f
            WindStrength.MODERATE -> 0.85f
            WindStrength.STRONG -> 1.35f
            WindStrength.STORM -> 1.85f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, skyPaint)

        val cat = snapshot?.category ?: WeatherConditionCategory.CLEAR
        val cloudCount = when (cat) {
            WeatherConditionCategory.CLEAR -> 1
            WeatherConditionCategory.PARTLY_CLOUDY -> 3
            WeatherConditionCategory.CLOUDY -> 5
            WeatherConditionCategory.OVERCAST,
            WeatherConditionCategory.RAIN_LIGHT,
            WeatherConditionCategory.RAIN_MODERATE,
            WeatherConditionCategory.RAIN_HEAVY,
            WeatherConditionCategory.THUNDERSTORM -> 6
            WeatherConditionCategory.FOG_MIST,
            WeatherConditionCategory.SNOW -> 3
        }

        val windMultiplier = resolveWindMultiplier() * animationIntensity
        val windAngleRad = Math.toRadians(snapshot?.windDirectionDeg ?: 90.0)
        val windSign = if (cos(windAngleRad) >= 0.0) 1f else -1f

        for (i in 0 until cloudCount) {
            val baseY = h * (0.10f + (i % 3) * 0.09f)
            val cloudW = w * (0.42f + (i % 2) * 0.18f)
            val cloudH = h * 0.065f
            val rawX = ((i * 0.31f + tickPhase * (0.04f + windMultiplier * 0.06f) * windSign) % 1.4f + 1.4f) % 1.4f
            val left = (rawX - 0.25f) * w
            cloudRect.set(left, baseY, left + cloudW, baseY + cloudH)
            canvas.drawRoundRect(cloudRect, cloudH * 0.5f, cloudH * 0.5f, cloudPaint)
        }

        if (cat == WeatherConditionCategory.FOG_MIST && fogPaint.color != Color.TRANSPARENT) {
            val mistShift = sin(tickPhase.toDouble()).toFloat() * 18f * windMultiplier
            canvas.drawRect(0f, h * 0.35f + mistShift, w, h * 0.72f + mistShift, fogPaint)
        }

        val isPrecip = cat == WeatherConditionCategory.RAIN_LIGHT ||
            cat == WeatherConditionCategory.RAIN_MODERATE ||
            cat == WeatherConditionCategory.RAIN_HEAVY ||
            cat == WeatherConditionCategory.THUNDERSTORM ||
            cat == WeatherConditionCategory.SNOW

        if (isPrecip && particlePaint.strokeWidth > 0f) {
            val activeCount = when (cat) {
                WeatherConditionCategory.RAIN_LIGHT -> 14
                WeatherConditionCategory.RAIN_MODERATE -> 24
                WeatherConditionCategory.RAIN_HEAVY,
                WeatherConditionCategory.THUNDERSTORM -> 36
                WeatherConditionCategory.SNOW -> 22
                else -> 12
            }
            val leanX = if (windEnabled) windSign * (4f + windMultiplier * 10f) else 0f

            for (i in 0 until activeCount) {
                val p = particles[i]
                val px = p.xNorm * w
                val py = p.yNorm * h
                if (cat == WeatherConditionCategory.SNOW) {
                    canvas.drawPoint(px, py, particlePaint)
                } else {
                    canvas.drawLine(px, py, px + leanX, py + p.size * 2.2f, particlePaint)
                }
            }
        }

        if (lightningAlpha > 0) {
            flashPaint.alpha = lightningAlpha
            canvas.drawRect(0f, 0f, w, h, flashPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        setActive(false)
    }
}
