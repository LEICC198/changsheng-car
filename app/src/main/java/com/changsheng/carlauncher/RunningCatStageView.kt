package com.changsheng.carlauncher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

class RunningCatStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var speedKmh: Int = 0
    var handbrakeOn: Boolean = false
    var headlightOn: Boolean = false
    var reverseOn: Boolean = false
    var lightMode: Boolean = false

    private var catHop: Float = 0f
    private var phase: Float = 0f
    private var blinkTimer: Float = 0f
    private var lastFrameMs: Long = SystemClock.uptimeMillis()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rectF = RectF()

    fun triggerHop() {
        catHop = 1f
        invalidate()
    }

    private fun drawLeg(canvas: Canvas, x: Float, y: Float, angleDeg: Float, len: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angleDeg)
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 0f, len,
            intArrayOf(
                Color.parseColor("#EA8234"),
                Color.parseColor("#F49D4E"),
                Color.WHITE,
                Color.parseColor("#F8FAFC")
            ),
            floatArrayOf(0f, 0.66f, 0.70f, 1f),
            Shader.TileMode.CLAMP
        )
        rectF.set(-9f, -4f, 9f, len - 4f)
        canvas.drawRoundRect(rectF, 9f, 9f, paint)
        paint.shader = null
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 1f || h <= 1f) return

        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
        lastFrameMs = now

        val activeSpd = when {
            handbrakeOn -> 0
            reverseOn -> -12
            else -> speedKmh
        }
        val absSpd = abs(activeSpd)
        val strideRate = if (absSpd > 0) (6.2f + absSpd * 0.09f) else 2.0f
        phase += dt * strideRate
        blinkTimer = (blinkTimer + dt) % 4.2f
        if (catHop > 0f) catHop = (catHop - dt * 3.0f).coerceAtLeast(0f)

        // 1. Tilted Matte Runway
        path.reset()
        path.moveTo(0f, h * 0.86f)
        path.lineTo(w, h * 0.56f)
        path.lineTo(w, h * 0.78f)
        path.lineTo(0f, h * 1.06f)
        path.close()
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, h * 0.56f, w, h,
            if (lightMode) Color.argb(18, 15, 23, 42) else Color.argb(10, 255, 255, 255),
            if (lightMode) Color.argb(38, 15, 23, 42) else Color.argb(24, 255, 255, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = when {
            handbrakeOn -> Color.argb(175, 239, 68, 68)
            reverseOn -> Color.argb(195, 251, 191, 36)
            else -> Color.argb(115, 255, 107, 43)
        }
        canvas.drawLine(0f, h * 0.86f, w, h * 0.56f, paint)

        val cx = w * 0.50f
        val baseY = h * 0.70f
        val hopY = (sin(catHop * Math.PI) * 28.0).toFloat()
        val bounceY = if (absSpd > 0) {
            abs(sin(phase.toDouble())).toFloat() * (9f + min(11f, absSpd * 0.09f))
        } else {
            sin(phase.toDouble()).toFloat() * 2.2f
        }
        val pitchDeg = if (absSpd > 0) (sin(phase.toDouble()).toFloat() * 7f - 4f) else 0f

        // 2. Headlight Volumetric Beam (when ILL 大灯 ON)
        if (headlightOn) {
            path.reset()
            path.moveTo(cx - 42f, baseY - 26f)
            path.lineTo(0f, baseY + 10f)
            path.lineTo(0f, baseY + 95f)
            path.lineTo(cx - 30f, baseY + 18f)
            path.close()
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(
                cx - 25f, baseY - 24f, 0f, baseY + 60f,
                intArrayOf(
                    Color.argb(82, 254, 240, 138),
                    Color.argb(32, 251, 191, 36),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, paint)
            paint.shader = null
        }

        // 3. Handbrake Red Aura
        if (handbrakeOn) {
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                cx, baseY + 26f, w * 0.34f,
                Color.argb(72, 239, 68, 68),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.save()
            canvas.rotate(-14f, cx, baseY + 26f)
            rectF.set(cx - w * 0.34f, baseY + 10f, cx + w * 0.34f, baseY + 46f)
            canvas.drawOval(rectF, paint)
            canvas.restore()
            paint.shader = null
        }

        // 4. Reverse Ultrasonic Radar Arcs
        if (reverseOn) {
            paint.style = Paint.Style.STROKE
            val pulse = ((now % 650L) / 650f)
            for (r in 0..2) {
                val prog = (pulse + r / 3f) % 1f
                val rad = 26f + prog * 74f
                paint.strokeWidth = (4.2f - prog * 2.0f).coerceAtLeast(1.4f)
                paint.color = Color.argb(((1f - prog) * 195).toInt(), 251, 191, 36)
                rectF.set(cx + 42f - rad, baseY - 12f - rad, cx + 42f + rad, baseY - 12f + rad)
                canvas.drawArc(rectF, -32f, 58f, false, paint)
            }
        }

        // 5. Amber Speed Trails when running forward
        if (activeSpd > 0) {
            val trailCount = if (absSpd > 60) 5 else 3
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            for (i in 0 until trailCount) {
                val offset = ((phase * 28f + i * 44f) % 130f)
                val ty = baseY - 24f + i * 15f - bounceY * 0.4f
                val tx = cx + 28f + offset * 0.5f
                paint.shader = LinearGradient(
                    cx + 15f, ty, tx + 72f, ty - 22f,
                    Color.argb(138, 255, 107, 43),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                paint.strokeWidth = (5.2f - i * 0.6f).coerceAtLeast(1.8f)
                canvas.drawLine(cx + 18f, ty, tx + 72f, ty - 22f, paint)
            }
            paint.shader = null
        }

        // 6. Ground Shadow
        val scale = min(w / 320f, h / 370f) * 1.05f
        val shadowScale = (1f - (bounceY + hopY) * 0.008f).coerceAtLeast(0.65f)
        canvas.save()
        canvas.translate(cx, baseY + 42f * scale)
        canvas.rotate(-14f)
        paint.style = Paint.Style.FILL
        paint.color = if (lightMode) Color.argb(42, 15, 23, 42) else Color.argb(122, 0, 0, 0)
        rectF.set(-66f * scale * shadowScale, -14f * scale * shadowScale, 66f * scale * shadowScale, 14f * scale * shadowScale)
        canvas.drawOval(rectF, paint)
        canvas.restore()

        // 7. 3D-Shaded Running Ginger-and-White Cat
        canvas.save()
        canvas.translate(cx, baseY - bounceY - hopY)
        canvas.scale(scale, scale)
        canvas.rotate(-10f + pitchDeg)

        val legFrontA = if (absSpd > 0) sin(phase.toDouble()).toFloat() * 44f else 8f
        val legFrontB = if (absSpd > 0) sin((phase + 0.75f).toDouble()).toFloat() * 44f else -5f
        val legBackA = if (absSpd > 0) sin((phase + Math.PI).toDouble()).toFloat() * 44f else -8f
        val legBackB = if (absSpd > 0) sin((phase + Math.PI + 0.7f).toDouble()).toFloat() * 44f else 6f

        // Far legs
        drawLeg(canvas, -36f, 14f, legFrontB, 42f)
        drawLeg(canvas, 34f, 16f, legBackB, 42f)

        // Fluffy Tail
        canvas.save()
        canvas.translate(54f, -4f)
        val tailWag = sin((phase * 1.2f).toDouble()).toFloat() * (if (absSpd > 0) 20f else 12f)
        canvas.rotate(tailWag)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 17f
        paint.strokeCap = Paint.Cap.ROUND
        paint.shader = LinearGradient(
            0f, 0f, 42f, -30f,
            intArrayOf(Color.parseColor("#EA8234"), Color.parseColor("#F6A85A"), Color.WHITE),
            floatArrayOf(0f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )
        path.reset()
        path.moveTo(0f, 0f)
        path.quadTo(28f, -4f, 42f, -30f)
        canvas.drawPath(path, paint)
        paint.shader = null
        canvas.restore()

        // Ginger Body
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            -10f, -20f, 74f,
            intArrayOf(Color.parseColor("#FDB76B"), Color.parseColor("#EF8938"), Color.parseColor("#C9621D")),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        rectF.set(-58f, -34f, 62f, 34f)
        canvas.drawOval(rectF, paint)
        paint.shader = null

        // White Belly
        paint.color = Color.parseColor("#FFF9F2")
        rectF.set(-46f, 0f, 38f, 32f)
        canvas.drawOval(rectF, paint)

        // Tabby Stripes
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6.5f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(115, 154, 62, 14)
        for (sx in floatArrayOf(-6f, 12f, 28f)) {
            path.reset()
            path.moveTo(sx, -29f)
            path.quadTo(sx + 2f, -16f, sx - 2f, -6f)
            canvas.drawPath(path, paint)
        }

        // Near legs
        drawLeg(canvas, -30f, 16f, legFrontA, 44f)
        drawLeg(canvas, 40f, 16f, legBackA, 44f)

        // Oversized Cute Head
        canvas.save()
        canvas.translate(-56f, -24f)
        canvas.rotate(sin(phase.toDouble()).toFloat() * (if (absSpd > 0) 3.5f else 1.8f))

        // Ears
        for (ear in arrayOf(floatArrayOf(-16f, -24f, -16f), floatArrayOf(16f, -24f, 15f))) {
            canvas.save()
            canvas.translate(ear[0], ear[1])
            canvas.rotate(ear[2])
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#E77D2F")
            path.reset()
            path.moveTo(-13f, 8f)
            path.quadTo(0f, -24f, 13f, 8f)
            path.close()
            canvas.drawPath(path, paint)
            paint.color = Color.parseColor("#FBCFE8")
            path.reset()
            path.moveTo(-7f, 5f)
            path.quadTo(0f, -12f, 7f, 5f)
            path.close()
            canvas.drawPath(path, paint)
            canvas.restore()
        }

        // Head Sphere
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            -10f, -12f, 44f,
            intArrayOf(Color.parseColor("#FFC47C"), Color.parseColor("#F08A38"), Color.parseColor("#C8601C")),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        rectF.set(-38f, -33f, 38f, 33f)
        canvas.drawOval(rectF, paint)
        paint.shader = null

        // White Muzzle
        paint.color = Color.WHITE
        rectF.set(-30f, -5f, 18f, 27f)
        canvas.drawOval(rectF, paint)

        // Forehead "M" Stripes
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.5f
        paint.color = Color.argb(128, 154, 62, 14)
        for (fx in floatArrayOf(-8f, 0f, 8f)) {
            canvas.drawLine(fx, -28f, fx, -17f, paint)
        }

        // Eyes (Blink or Open)
        val isBlinking = blinkTimer > 4.02f || (absSpd == 0 && blinkTimer > 3.65f)
        if (isBlinking) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.2f
            paint.color = Color.parseColor("#1F2937")
            for (ex in floatArrayOf(-17f, 5f)) {
                rectF.set(ex - 6f, -8f, ex + 6f, 4f)
                canvas.drawArc(rectF, 25f, 130f, false, paint)
            }
        } else {
            paint.style = Paint.Style.FILL
            for (ex in floatArrayOf(-17f, 5f)) {
                paint.color = Color.parseColor("#18181B")
                rectF.set(ex - 5.5f, -8.5f, ex + 5.5f, 4.5f)
                canvas.drawOval(rectF, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(ex - 2f, -4.5f, 2.2f, paint)
            }
        }

        // Pink Nose & Smile
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#FB7185")
        rectF.set(-11.2f, 4f, -2.8f, 10f)
        canvas.drawOval(rectF, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        paint.color = Color.parseColor("#78350F")
        rectF.set(-15f, 7f, -7f, 15f)
        canvas.drawArc(rectF, 10f, 145f, false, paint)
        rectF.set(-7f, 7f, 1f, 15f)
        canvas.drawArc(rectF, 25f, 145f, false, paint)

        // Blush
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(72, 251, 113, 133)
        rectF.set(-31f, 5.5f, -19f, 12.5f)
        canvas.drawOval(rectF, paint)
        rectF.set(6f, 5.5f, 18f, 12.5f)
        canvas.drawOval(rectF, paint)

        canvas.restore() // head
        canvas.restore() // cat

        postInvalidateOnAnimation()
    }
}
