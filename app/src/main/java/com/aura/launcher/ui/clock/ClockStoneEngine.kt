package com.aura.launcher.ui.clock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.aura.launcher.model.WeatherConditionCategory
import com.aura.launcher.model.WeatherSnapshot
import com.aura.launcher.model.WindStrength
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class ClockStoneEngine(context: Context) {

    private val prefs = context.getSharedPreferences("aura_clock_state", Context.MODE_PRIVATE)

    // Cleaning mode: 0 = Window cleaner, 1 = Clearing gust
    var cleaningMode: Int = 0
    var use24Hour: Boolean = false
    var digitRollEnabled: Boolean = true
    var autoHazeCycle: Boolean = true
    var windEffectsEnabled: Boolean = true
    var animationIntensity: Float = 0.85f

    // 1.5 to 2 hours (105 minutes = 6300 seconds) full haze cycle
    private val hazeCycleDurationSec = 6300f

    // Cleaning state: 0 = accumulating over 1.5-2h, 1 = cleaner descending, 2 = cleaning across, 3 = ascending
    private var cleanStage: Int = 0
    private var cleanStageElapsed: Float = 0f
    private var cleanProgress: Float = 0f
    private var preCleanFog: Float = 0f

    private var fogLevel: Float = 0f
    private var cycleStartEpochMs: Long = 0L

    // Stepping stone geometry (in 240x480 logical space, scaled to screen)
    private val cx = 120f
    private val cyy = 192f
    private val ws = floatArrayOf(50f, 44f, 40f, 36f)
    private val hs = floatArrayOf(66f, 58f, 52f, 46f)
    private val yo = floatArrayOf(-7f, 5f, -5f, 7f)
    private val gp = floatArrayOf(0f, 7f, 13f, 7f)
    private val xl = cx - 98.5f
    private val xr = cx + 98.5f
    private val xs = FloatArray(4).also { arr ->
        var x = xl
        for (i in 0 until 4) {
            x += gp[i]
            arr[i] = x + ws[i] / 2f
            x += ws[i]
        }
    }

    private var shapes = arrayOf(
        floatArrayOf(18f, 11f, 18f, 11f),
        floatArrayOf(11f, 18f, 11f, 18f),
        floatArrayOf(16f, 16f, 9f, 16f),
        floatArrayOf(9f, 16f, 16f, 16f)
    )

    private data class DigitSlot(var cur: String = "", var prev: String = "", var t0: Float = -9f)
    private val digits = Array(4) { DigitSlot() }

    data class WindGust(
        val type: String,
        val startSec: Float,
        val durationSec: Float,
        val y: Float,
        val strength: Float
    )

    private val activeGusts = mutableListOf<WindGust>()
    private var nextAutoGustSec: Float = 4f
    private val rng = Random(108)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    private val radii = FloatArray(8)

    init {
        cycleStartEpochMs = prefs.getLong("haze_cycle_start_ms", 0L)
        if (cycleStartEpochMs == 0L) {
            cycleStartEpochMs = System.currentTimeMillis()
            prefs.edit().putLong("haze_cycle_start_ms", cycleStartEpochMs).apply()
        }
    }

    fun shuffleShapes() {
        shapes = Array(4) {
            FloatArray(4) { 8f + rng.nextInt(12) }
        }
    }

    fun triggerCleanNow() {
        preCleanFog = max(fogLevel, 0.85f)
        cleanStage = 1
        cleanStageElapsed = 0f
        cleanProgress = 0f
    }

    fun triggerManualGust(type: String, nowSec: Float) {
        val dur = gustDuration(type)
        activeGusts.add(WindGust(type, nowSec, dur, 192f, gustStrength(type)))
    }

    fun update(dtSec: Float, nowSec: Float, weather: WeatherSnapshot?) {
        // 1. Update slow 1.5 - 2 hour haze buildup
        if (!autoHazeCycle) {
            fogLevel = 0f
            cleanStage = 0
        } else if (cleanStage == 0) {
            val elapsedSec = ((System.currentTimeMillis() - cycleStartEpochMs).coerceAtLeast(0L)) / 1000f
            fogLevel = (elapsedSec / hazeCycleDurationSec).coerceIn(0f, 1f)
            if (fogLevel >= 1f) {
                preCleanFog = 1f
                cleanStage = 1
                cleanStageElapsed = 0f
            }
        } else {
            cleanStageElapsed += dtSec
            when (cleanStage) {
                1 -> { // Cleaner descends (1.8s)
                    fogLevel = preCleanFog
                    if (cleanStageElapsed >= 1.8f) {
                        cleanStage = 2
                        cleanStageElapsed = 0f
                    }
                }
                2 -> { // Cleaning across stones (5.5s)
                    cleanProgress = (cleanStageElapsed / 5.5f).coerceIn(0f, 1f)
                    fogLevel = preCleanFog
                    if (cleanStageElapsed >= 5.5f) {
                        cleanStage = 3
                        cleanStageElapsed = 0f
                        cleanProgress = 1f
                    }
                }
                3 -> { // Cleaner ascends & resets 1.5-2h timer (2.0s)
                    fogLevel = 0f
                    if (cleanStageElapsed >= 2.0f) {
                        cleanStage = 0
                        cleanStageElapsed = 0f
                        cleanProgress = 0f
                        cycleStartEpochMs = System.currentTimeMillis()
                        prefs.edit().putLong("haze_cycle_start_ms", cycleStartEpochMs).apply()
                    }
                }
            }
        }

        // 2. Spawn weather-appropriate wind gusts (never random unrelated storms on calm days)
        activeGusts.removeAll { (nowSec - it.startSec) >= it.durationSec }
        if (windEffectsEnabled && animationIntensity > 0.05f && nowSec >= nextAutoGustSec) {
            val chosenType = pickWeatherAlignedGust(weather)
            if (chosenType != null) {
                activeGusts.add(
                    WindGust(
                        type = chosenType,
                        startSec = nowSec,
                        durationSec = gustDuration(chosenType),
                        y = 185f + (rng.nextFloat() - 0.5f) * 24f,
                        strength = gustStrength(chosenType) * animationIntensity
                    )
                )
            }
            val interval = when (weather?.windStrength ?: WindStrength.LIGHT) {
                WindStrength.CALM -> 18f
                WindStrength.LIGHT -> 11f
                WindStrength.MODERATE -> 7f
                WindStrength.STRONG -> 4.5f
                WindStrength.STORM -> 3.2f
            }
            nextAutoGustSec = nowSec + interval
        }
    }

    private fun pickWeatherAlignedGust(weather: WeatherSnapshot?): String? {
        val cat = weather?.category ?: WeatherConditionCategory.PARTLY_CLOUDY
        val wind = weather?.windStrength ?: WindStrength.LIGHT
        if (wind == WindStrength.CALM && cat == WeatherConditionCategory.CLEAR) {
            return if (rng.nextFloat() < 0.35f) "breeze" else null
        }
        return when (wind) {
            WindStrength.CALM -> "breeze"
            WindStrength.LIGHT -> listOf("breeze", "small", "leaves")[rng.nextInt(3)]
            WindStrength.MODERATE -> listOf("straight", "wave", "diagonal", "leaves")[rng.nextInt(4)]
            WindStrength.STRONG -> listOf("straight", "loop", "updraft", "whirl")[rng.nextInt(4)]
            WindStrength.STORM -> listOf("big", "whirl", "diagonal")[rng.nextInt(3)]
        }
    }

    private fun currentWindAmp(nowSec: Float): Float {
        var m = 0f
        for (g in activeGusts) {
            val gp = (nowSec - g.startSec) / g.durationSec
            if (gp in 0f..1f) {
                m = max(m, sin(PI.toFloat() * gp) * g.strength)
            }
        }
        if (cleanStage == 2 && cleaningMode == 1) {
            m = max(m, 0.9f)
        }
        return m
    }

    fun drawClockAndWinds(canvas: Canvas, nowSec: Float, horizonColor: Int) {
        val cal = Calendar.getInstance()
        val hh24 = cal.get(Calendar.HOUR_OF_DAY)
        val mm = cal.get(Calendar.MINUTE)
        val h12 = if (hh24 % 12 == 0) 12 else hh24 % 12
        val hp = if (use24Hour) hh24.toString().padStart(2, '0') else h12.toString().padStart(2, '0')
        val mp = mm.toString().padStart(2, '0')
        val ap = if (hh24 >= 12) "PM" else "AM"

        val currentDigits = arrayOf(hp[0].toString(), hp[1].toString(), mp[0].toString(), mp[1].toString())
        for (i in 0 until 4) {
            val slot = digits[i]
            if (slot.cur.isEmpty()) {
                slot.cur = currentDigits[i]
            } else if (slot.cur != currentDigits[i]) {
                slot.prev = slot.cur
                slot.cur = currentDigits[i]
                slot.t0 = if (digitRollEnabled) nowSec else -9f
            }
        }

        val amp = currentWindAmp(nowSec)
        val off = floatArrayOf(0.06f, -0.05f, 0.04f, -0.07f)
        val m = min(fogLevel, 1f - fogLevel) * 2f
        val front = if (cleaningMode == 1) -30f + 330f * cleanProgress else (xl - 4f) + (xr - xl + 8f) * cleanProgress

        for (i in 0 until 4) {
            var fi = (fogLevel + off[i] * m).coerceIn(0f, 1f)
            if (cleanStage == 2) {
                fi *= smoothStep(0f, 1f, (xs[i] - front + 12f) / 28f)
            }
            val bob = sin(nowSec * 1.3f + i * 1.2f) * 1.3f * animationIntensity
            val rot = amp * 0.05f + sin(nowSec * 1.1f + i * 1.3f) * 0.02f * animationIntensity
            drawStone(
                canvas = canvas,
                index = i,
                cx = xs[i] + amp * (2.2f + i * 0.5f),
                cy = cyy - 2f + yo[i] + bob,
                w = ws[i],
                h = hs[i],
                rotRad = rot,
                fog = fi,
                nowSec = nowSec,
                horizonColor = horizonColor
            )
        }

        // AM/PM Pill below stepping-stone clock
        if (!use24Hour) {
            drawPill(canvas, cx, cyy + 52f, ap)
        }

        // Tiny window cleaner on a rope (when cleaningMode == 0 and cleaning)
        if (cleaningMode == 0 && cleanStage >= 1) {
            var x = xl - 13f
            var y = 193f
            var al = 1f
            when (cleanStage) {
                1 -> {
                    val u = 1f - (1f - (cleanStageElapsed / 1.8f).coerceIn(0f, 1f)).pow(2)
                    y = 127f + 66f * u
                    al = (u * 4f).coerceIn(0f, 1f)
                }
                2 -> {
                    x = front - 9f
                    y = 193f + 3f * sin(nowSec * 9f)
                }
                else -> {
                    val u = (cleanStageElapsed / 2.0f).coerceIn(0f, 1f)
                    x = xr + 4f - 9f
                    y = 193f - 66f * u
                    al = 1f - ((u - 0.4f) / 0.6f).coerceIn(0f, 1f)
                }
            }
            drawCleanerPerson(canvas, x, y + 11f, al, nowSec, cleanStage == 2)
        }

        // Active wind gusts sweeping across clock
        if (windEffectsEnabled) {
            for (g in activeGusts) {
                val gp = (nowSec - g.startSec) / g.durationSec
                drawGust(canvas, g.type, gp, g.y, nowSec)
            }
            if (cleaningMode == 1) {
                if (cleanStage == 1) drawGust(canvas, "small", cleanStageElapsed / 1.8f, 190f, nowSec)
                else if (cleanStage == 2) drawGust(canvas, "big", cleanProgress, 190f, nowSec)
            }
        }
    }

    private fun drawStone(
        canvas: Canvas,
        index: Int,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        rotRad: Float,
        fog: Float,
        nowSec: Float,
        horizonColor: Int
    ) {
        val s = smoothStep(0.12f, 0.92f, fog)
        val scale = min(w, h) / 40f
        val sh = shapes[index % 4]
        radii[0] = sh[0] * scale; radii[1] = sh[0] * scale
        radii[2] = sh[1] * scale; radii[3] = sh[1] * scale
        radii[4] = sh[2] * scale; radii[5] = sh[2] * scale
        radii[6] = sh[3] * scale; radii[7] = sh[3] * scale

        val acR = ((Color.red(horizonColor) * 0.8f) + 51f).toInt().coerceIn(0, 255)
        val acG = ((Color.green(horizonColor) * 0.8f) + 51f).toInt().coerceIn(0, 255)
        val acB = ((Color.blue(horizonColor) * 0.8f) + 51f).toInt().coerceIn(0, 255)

        val baseColor = if (index < 2) {
            Color.argb(48, 255, 255, 255)
        } else {
            Color.argb(88, acR, acG, acB)
        }
        val frostedColor = Color.argb(242, 216, 223, 234)
        val fillColor = blendArgb(baseColor, frostedColor, s)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(Math.toDegrees(rotRad.toDouble()).toFloat())

        rect.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)

        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = fillColor
        canvas.drawPath(path, paint)

        // Top glass sheen
        paint.shader = LinearGradient(
            0f, rect.top, 0f, rect.top + h * 0.55f,
            Color.argb((60 * (1f - s)).toInt(), 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // Crisp rim border
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paint.color = Color.argb(((0.36f * (1f - 0.6f * s) + 0.12f * s) * 255).toInt(), 255, 255, 255)
        canvas.drawPath(path, paint)

        // Clipped digit inside stepping stone
        canvas.save()
        canvas.clipPath(path)

        val digitColor = blendArgb(Color.WHITE, Color.rgb(38, 48, 80), smoothStep(0.2f, 0.7f, fog))
        val blurAmount = smoothStep(0.38f, 0.9f, fog)
        val digitAlpha = 1f - 0.68f * smoothStep(0.62f, 1f, fog)
        val sz = h * 0.62f

        if (blurAmount < 0.06f) {
            drawRollingDigit(canvas, index, nowSec, 0f, 0f, sz, digitColor, digitAlpha)
        } else {
            val r = blurAmount * 3.0f
            for (k in 0 until 8) {
                val a = k * 0.785398f
                drawRollingDigit(canvas, index, nowSec, cos(a) * r, sin(a) * r, sz, digitColor, digitAlpha * 0.18f)
            }
            drawRollingDigit(canvas, index, nowSec, 0f, 0f, sz, digitColor, digitAlpha * (1f - blurAmount * 0.82f))
        }

        canvas.restore()
        canvas.restore()
    }

    private fun drawRollingDigit(
        canvas: Canvas,
        index: Int,
        nowSec: Float,
        ox: Float,
        oy: Float,
        sz: Float,
        color: Int,
        alphaMul: Float
    ) {
        val g = digits[index]
        val u = ((nowSec - g.t0) / 0.5f).coerceIn(0f, 1f)
        textPaint.textSize = sz
        val fm = textPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f

        if (u >= 1f || g.prev.isEmpty()) {
            textPaint.color = withAlpha(color, alphaMul)
            canvas.drawText(g.cur, ox, oy + baselineOffset, textPaint)
            return
        }

        val e = 1f - (1f - u).pow(3)
        val d = sz * 0.9f
        textPaint.color = withAlpha(color, alphaMul * (1f - e))
        canvas.drawText(g.prev, ox, oy + baselineOffset - e * d, textPaint)

        textPaint.color = withAlpha(color, alphaMul * e)
        canvas.drawText(g.cur, ox, oy + baselineOffset + (1f - e) * d, textPaint)
    }

    private fun drawPill(canvas: Canvas, x: Float, y: Float, txt: String) {
        rect.set(x - 16f, y - 9f, x + 16f, y + 9f)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(42, 255, 255, 255)
        canvas.drawRoundRect(rect, 9f, 9f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paint.color = Color.argb(78, 255, 255, 255)
        canvas.drawRoundRect(rect, 9f, 9f, paint)

        textPaint.textSize = 9.5f
        textPaint.color = Color.argb(230, 255, 255, 255)
        val fm = textPaint.fontMetrics
        canvas.drawText(txt, x, y - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawCleanerPerson(canvas: Canvas, x: Float, y: Float, alpha: Float, nowSec: Float, scrubbing: Boolean) {
        val a = (alpha * 255).toInt().coerceIn(0, 255)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f
        paint.color = Color.argb((a * 0.85f).toInt(), 40, 45, 60)
        canvas.drawLine(x, 115f, x, y - 20f, paint)

        canvas.save()
        canvas.translate(x, y)
        canvas.scale(0.9f, 0.9f)
        paint.style = Paint.Style.FILL

        // Legs
        paint.color = Color.argb(a, 53, 80, 127)
        canvas.drawRect(-3.4f, -8f, -0.5f, 0f, paint)
        canvas.drawRect(0.5f, -8f, 3.4f, 0f, paint)

        // Jacket
        paint.color = Color.argb(a, 255, 138, 61)
        rect.set(-4.4f, -17f, 4.4f, -7f)
        canvas.drawRoundRect(rect, 2.5f, 2.5f, paint)

        // Head & helmet
        paint.color = Color.argb(a, 242, 201, 160)
        canvas.drawCircle(0f, -21f, 3.6f, paint)
        paint.color = Color.argb(a, 255, 210, 63)
        canvas.drawCircle(0f, -22f, 3.8f, paint)

        // Arm & squeegee
        val toolY = if (scrubbing) -12f + 9f * sin(nowSec * 12f) else -12f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.argb(a, 255, 138, 61)
        canvas.drawLine(3f, -15f, 9f, toolY, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(a, 158, 196, 230)
        rect.set(7.8f, toolY - 6f, 10.4f, toolY + 6f)
        canvas.drawRoundRect(rect, 1f, 1f, paint)

        canvas.restore()
    }

    private fun drawGust(canvas: Canvas, type: String, gp: Float, y: Float, t: Float) {
        if (gp <= 0f || gp >= 1f) return
        val al = sin(PI.toFloat() * gp)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        when (type) {
            "straight" -> {
                for (j in 0 until 5) {
                    drawStreak(canvas, -100f + 440f * gp - j * 9f, y - 34f + j * 17f, 100f, 1.4f, 0.55f * al)
                }
            }
            "small" -> {
                for (j in 0 until 2) {
                    drawStreak(canvas, -40f + 320f * gp - j * 6f, y - 6f + j * 12f, 34f, 1.2f, 0.5f * al)
                }
            }
            "breeze" -> {
                for (j in 0 until 3) {
                    drawWavy(canvas, -60f + 480f * gp - j * 14f, y - 26f + j * 26f, 160f, 4f, 14f, 1f, 0.4f * al, t * 2f + j)
                }
            }
            "wave" -> {
                for (j in 0 until 3) {
                    drawWavy(canvas, -90f + 500f * gp - j * 18f, y - 24f + j * 24f, 120f, 9f, 11f, 1.5f, 0.55f * al, t * 6f + j * 2f)
                }
            }
            "diagonal" -> {
                for (j in 0 until 6) {
                    val x0 = -60f + 400f * gp - j * 22f
                    val y0 = y - 60f + j * 16f + gp * 60f
                    val dx = cos(0.42f) * 70f
                    val dy = sin(0.42f) * 70f
                    paint.strokeWidth = 1.3f
                    paint.shader = LinearGradient(x0 - dx, y0 - dy, x0, y0, Color.TRANSPARENT, Color.argb((140 * al).toInt(), 255, 255, 255), Shader.TileMode.CLAMP)
                    canvas.drawLine(x0 - dx, y0 - dy, x0, y0, paint)
                    paint.shader = null
                }
            }
            "leaves" -> {
                val cols = intArrayOf(Color.parseColor("#E8A33D"), Color.parseColor("#D86A5A"), Color.parseColor("#8FBF6A"))
                paint.style = Paint.Style.FILL
                for (k in 0 until 9) {
                    val x = -30f + 320f * gp - k * 13f
                    val yy = y - 30f + ((k * 23) % 60) + 12f * sin(t * 3f + k * 1.3f)
                    canvas.save()
                    canvas.translate(x, yy)
                    canvas.rotate(Math.toDegrees((t * 4f + k).toDouble()).toFloat())
                    paint.color = withAlpha(cols[k % 3], 0.85f * al)
                    rect.set(-4.2f, -2.2f, 4.2f, 2.2f)
                    canvas.drawOval(rect, paint)
                    canvas.restore()
                }
            }
            "loop", "big" -> {
                val a = if (type == "big") 24f else 19f
                val b = if (type == "big") 44f else 34f
                val maxTh = 5f * PI.toFloat()
                val te = gp * (maxTh + 2.2f * PI.toFloat())
                val ts = max(0f, te - 2.2f * PI.toFloat())
                val tf = min(te, maxTh)
                if (tf > ts) {
                    paint.strokeWidth = if (type == "big") 2.8f else 1.7f
                    paint.color = Color.argb(((if (type == "big") 90 else 150) * al).toInt(), 255, 255, 255)
                    path.reset()
                    var first = true
                    var th = ts
                    while (th <= tf) {
                        val px = -40f + a * th - b * sin(th)
                        val py = y - b * cos(th)
                        if (first) { path.moveTo(px, py); first = false } else path.lineTo(px, py)
                        th += 0.22f
                    }
                    canvas.drawPath(path, paint)
                }
            }
            "updraft" -> {
                for (j in 0 until 5) {
                    val xx = 30f + j * 42f
                    val head = 240f - 110f * gp - j * 8f
                    val tail = head + 60f
                    paint.strokeWidth = 1.4f
                    paint.color = Color.argb((140 * al).toInt(), 255, 255, 255)
                    path.reset()
                    var yv = tail
                    var first = true
                    while (yv >= head) {
                        val xv = xx + 5f * sin(yv * 0.12f + t * 4f + j)
                        if (first) { path.moveTo(xv, yv); first = false } else path.lineTo(xv, yv)
                        yv -= 5f
                    }
                    canvas.drawPath(path, paint)
                }
            }
            "whirl" -> {
                val cxW = -30f + 300f * gp
                paint.strokeWidth = 1.2f
                paint.color = Color.argb((125 * al).toInt(), 255, 255, 255)
                for (k in 0 until 9) {
                    val yk = y - 44f + k * 10f
                    val w = 5f + (8 - k) * 2.6f
                    val ox = 5f * sin(t * 8f + k * 0.8f)
                    rect.set(cxW + ox - w, yk - 2.6f, cxW + ox + w, yk + 2.6f)
                    canvas.drawOval(rect, paint)
                }
            }
        }
    }

    private fun drawStreak(canvas: Canvas, x0: Float, yy: Float, len: Float, lw: Float, alpha: Float) {
        paint.strokeWidth = lw
        paint.shader = LinearGradient(
            x0 - len, 0f, x0, 0f,
            Color.TRANSPARENT,
            Color.argb((alpha * 255).toInt().coerceIn(0, 255), 255, 255, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawLine(x0 - len, yy, x0, yy, paint)
        paint.shader = null
    }

    private fun drawWavy(
        canvas: Canvas,
        x0: Float,
        yy: Float,
        len: Float,
        amp: Float,
        wl: Float,
        lw: Float,
        alpha: Float,
        phase: Float
    ) {
        paint.strokeWidth = lw
        paint.shader = LinearGradient(
            x0 - len, 0f, x0, 0f,
            Color.TRANSPARENT,
            Color.argb((alpha * 255).toInt().coerceIn(0, 255), 255, 255, 255),
            Shader.TileMode.CLAMP
        )
        path.reset()
        var x = x0 - len
        var first = true
        while (x <= x0) {
            val y2 = yy + amp * sin(x / wl + phase)
            if (first) { path.moveTo(x, y2); first = false } else path.lineTo(x, y2)
            x += 5f
        }
        canvas.drawPath(path, paint)
        paint.shader = null
    }

    private fun gustDuration(type: String): Float = when (type) {
        "straight" -> 2.4f
        "small" -> 1.1f
        "breeze" -> 3.4f
        "diagonal" -> 2.4f
        "wave" -> 2.8f
        "loop" -> 3.2f
        "big" -> 4.4f
        "leaves" -> 3.4f
        "updraft" -> 2.4f
        "whirl" -> 3.4f
        else -> 2.5f
    }

    private fun gustStrength(type: String): Float = when (type) {
        "straight" -> 0.6f
        "small" -> 0.3f
        "breeze" -> 0.25f
        "diagonal" -> 0.6f
        "wave" -> 0.5f
        "loop" -> 0.6f
        "big" -> 1.0f
        "leaves" -> 0.4f
        "updraft" -> 0.2f
        "whirl" -> 0.8f
        else -> 0.4f
    }

    private fun smoothStep(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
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

    private fun withAlpha(color: Int, alphaMul: Float): Int {
        val a = (Color.alpha(color) * alphaMul).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
