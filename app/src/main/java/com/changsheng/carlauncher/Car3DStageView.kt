package com.changsheng.carlauncher

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

class Car3DStageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var speedKmh: Float = 0f
        set(value) {
            field = value
            if (abs(value) > 0.2f) scheduleNextFrame() else invalidate()
        }
    var handbrakeOn: Boolean = true
        set(value) { field = value; invalidate() }
    var headlightOn: Boolean = true
        set(value) { field = value; invalidate() }
    var reverseOn: Boolean = false
        set(value) { field = value; if (value) scheduleNextFrame() else invalidate() }

    private val carBitmap: Bitmap? = try {
        BitmapFactory.decodeResource(resources, R.drawable.car_3d_arrizo)
    } catch (_: Exception) { null }

    private var yawOffset = 0f
    private var lastTouchX = 0f
    private var roadPhase = 0f
    private var lastFrameNs = 0L
    private var animRunning = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val frameRunnable = Runnable {
        animRunning = false
        val now = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.033f else ((now - lastFrameNs) / 1e9f).coerceAtMost(0.05f)
        lastFrameNs = now
        val activeSpd = if (handbrakeOn) 0f else if (reverseOn) -12f else speedKmh
        if (abs(activeSpd) > 0.2f) {
            roadPhase = (roadPhase + (activeSpd / 3.6f) * dt * 15f) % 100f
            if (roadPhase < 0f) roadPhase += 100f
            invalidate()
            scheduleNextFrame()
        } else {
            lastFrameNs = 0L
        }
    }

    private fun scheduleNextFrame() {
        if (!animRunning && isAttachedToWindow) {
            animRunning = true
            postDelayed(frameRunnable, 33L)
        }
    }

    fun pauseAnimation() { removeCallbacks(frameRunnable); animRunning = false; lastFrameNs = 0L }
    fun resumeAnimation() { if (!handbrakeOn && (speedKmh > 0.2f || reverseOn)) scheduleNextFrame() }
    fun resetCamera() { yawOffset = 0f; invalidate() }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { lastTouchX = event.x; return true }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                lastTouchX = event.x
                yawOffset = (yawOffset + dx * 0.25f).coerceIn(-24f, 24f)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f + yawOffset * 0.5f
        val horizonY = h * 0.16f

        // 1. Sleek Dark Matte Night Ground
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.parseColor("#060A13"), Color.parseColor("#0D1526"), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // Subtle ambient horizon studio glow
        paint.shader = RadialGradient(cx, h * 0.45f, w * 0.65f, Color.argb(46, 56, 189, 248), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, h * 0.45f, w * 0.65f, paint)
        paint.shader = null

        // 2. Dark Matte Perspective Asphalt Road
        val roadPath = Path().apply {
            moveTo(cx - w * 0.22f, horizonY)
            lineTo(cx + w * 0.22f, horizonY)
            lineTo(cx + w * 0.47f, h)
            lineTo(cx - w * 0.47f, h)
            close()
        }
        paint.color = Color.parseColor("#11192B")
        canvas.drawPath(roadPath, paint)

        // Crisp Outer Lane Lines
        paint.color = Color.parseColor("#7794A3B8")
        paint.strokeWidth = 3.5f
        canvas.drawLine(cx - w * 0.21f, horizonY, cx - w * 0.45f, h, paint)
        canvas.drawLine(cx + w * 0.21f, horizonY, cx + w * 0.45f, h, paint)

        // Animated Center Dashes + Subtle Far Roadside City Silhouettes
        paint.color = Color.parseColor("#7738BDF8")
        paint.strokeWidth = 4.5f
        for (i in 0..6) {
            val t = ((i * 14.2f + roadPhase) % 100f) / 100f
            val y1 = horizonY + (h - horizonY) * (t * t)
            val y2 = horizonY + (h - horizonY) * ((t + 0.055f).coerceAtMost(1f) * (t + 0.055f).coerceAtMost(1f))
            canvas.drawLine(cx, y1, cx, y2, paint)

            val s = 0.4f + t * 0.75f
            if (i % 2 == 0) {
                drawMinimalBuilding(canvas, cx - w * (0.40f + t * 0.16f), y1, s)
                drawMinimalBuilding(canvas, cx + w * (0.40f + t * 0.16f), y1, s)
            }
        }

        // 3. Soft Feathered Headlight Glow ahead of car
        val carCy = h * 0.48f
        val carDrawH = h * 0.56f
        val carDrawW = if (carBitmap != null && carBitmap.height > 0) carDrawH * (carBitmap.width.toFloat() / carBitmap.height.toFloat()) else w * 0.5f
        val carTop = carCy - carDrawH * 0.5f
        val carBottom = carCy + carDrawH * 0.5f

        if (headlightOn) {
            paint.shader = RadialGradient(
                cx + carDrawW * 0.15f, carTop + carDrawH * 0.12f, carDrawH * 0.65f,
                intArrayOf(Color.argb(145, 224, 242, 254), Color.argb(48, 56, 189, 248), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawOval(cx - carDrawW * 0.45f, carTop - carDrawH * 0.42f, cx + carDrawW * 0.85f, carTop + carDrawH * 0.25f, paint)
            paint.shader = null
        }

        // 4. Red Brake Tail Glow behind car when Handbrake ON
        if (handbrakeOn) {
            paint.shader = RadialGradient(
                cx - carDrawW * 0.16f, carBottom - carDrawH * 0.14f, carDrawW * 0.55f,
                intArrayOf(Color.argb(160, 255, 38, 38), Color.TRANSPARENT),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx - carDrawW * 0.16f, carBottom - carDrawH * 0.14f, carDrawW * 0.55f, paint)
            paint.shader = null
        }

        // 5. Photorealistic 3D Pearl-White Sedan Render
        if (carBitmap != null) {
            val dst = RectF(cx - carDrawW * 0.5f, carTop, cx + carDrawW * 0.5f, carBottom)
            canvas.drawBitmap(carBitmap, null, dst, paint)
        }

        // 6. Crisp Rear Badge Plate: "长生车机"
        val plateW = w * 0.25f
        val plateH = plateW * 0.31f
        val plateCx = cx - carDrawW * 0.14f
        val plateTop = carBottom - plateH * 0.55f
        val plateRect = RectF(plateCx - plateW * 0.5f, plateTop, plateCx + plateW * 0.5f, plateTop + plateH)
        paint.color = Color.parseColor("#1D4ED8")
        canvas.drawRoundRect(plateRect, 6f, 6f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        paint.color = Color.WHITE
        canvas.drawRoundRect(plateRect, 6f, 6f, paint)
        paint.style = Paint.Style.FILL
        textPaint.textSize = plateH * 0.62f
        canvas.drawText("长生车机", plateCx, plateTop + plateH * 0.72f, textPaint)
    }

    private fun drawMinimalBuilding(canvas: Canvas, x: Float, y: Float, s: Float) {
        paint.color = Color.parseColor("#162136")
        canvas.drawRoundRect(x - 18f * s, y - 54f * s, x + 18f * s, y, 4f, 4f, paint)
        paint.color = Color.parseColor("#4438BDF8")
        canvas.drawRect(x - 11f * s, y - 40f * s, x + 11f * s, y - 35f * s, paint)
        canvas.drawRect(x - 11f * s, y - 24f * s, x + 11f * s, y - 19f * s, paint)
    }
}
