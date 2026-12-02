package com.changsheng.carlauncher

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator

class RunningOrangeBorderDrawable(
    private val cornerRadiusPx: Float = 40f,
    private var interiorColor: Int = Color.parseColor("#191E29")
) : Drawable() {

    private var angle = 0f
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = interiorColor
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 2400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidateSelf()
        }
    }

    fun setInteriorColor(color: Int) {
        interiorColor = color
        fillPaint.color = color
        invalidateSelf()
    }

    fun start() {
        if (!animator.isStarted) animator.start()
    }

    fun stop() {
        if (animator.isRunning) animator.cancel()
    }

    override fun draw(canvas: Canvas) {
        val r = RectF(bounds)
        val inset = 3.5f
        r.inset(inset, inset)
        canvas.drawRoundRect(r, cornerRadiusPx, cornerRadiusPx, fillPaint)

        val sweep = SweepGradient(
            r.centerX(), r.centerY(),
            intArrayOf(
                Color.argb(38, 255, 107, 43),
                Color.argb(38, 255, 107, 43),
                Color.parseColor("#FF6B2B"),
                Color.parseColor("#FBBF24"),
                Color.argb(38, 255, 107, 43)
            ),
            floatArrayOf(0f, 0.56f, 0.80f, 0.94f, 1f)
        )
        val matrix = Matrix()
        matrix.postRotate(angle, r.centerX(), r.centerY())
        sweep.setLocalMatrix(matrix)
        borderPaint.shader = sweep
        canvas.drawRoundRect(r, cornerRadiusPx, cornerRadiusPx, borderPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        borderPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        borderPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
