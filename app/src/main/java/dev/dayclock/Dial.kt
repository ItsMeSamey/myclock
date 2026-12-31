package dev.dayclock

import android.graphics.*
import android.graphics.drawable.Drawable
import smallthingz.ui.components.NativeColorScheme
import java.time.LocalTime

class Dial(private val colors: NativeColorScheme) : Drawable() {
    var time: LocalTime = LocalTime.now()
        set(value) { field = value; invalidateSelf() }
    var sweep: Float? = null
        set(value) { field = value; invalidateSelf() }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    override fun draw(canvas: Canvas) = with(canvas) {
        val factor = minOf(bounds.width(),bounds.height()) / 120f
        save()
        translate(bounds.exactCenterX(),bounds.exactCenterY())
        scale(factor,factor)
        val arc = sweep
        if (arc != null) {
            drawScale(this,arc)
            restore()
            return@with
        }
        pen.color = colors.surfaceContainerLowest
        drawCircle(0f,0f,59f,pen)
        repeat(60) {
            val hour = it % 5 == 0
            pen.color = if (hour) colors.onSurface else colors.outlineVariant
            pen.strokeWidth = if (hour) 2.8f else 1.3f
            drawLine(0f,-53f,0f,if (hour) -46f else -50f,pen)
            rotate(6f)
        }
        fun hand(degrees: Float, width: Float, length: Float, tail: Float = 0f) {
            save()
            rotate(degrees)
            pen.strokeWidth = width
            drawLine(0f,tail,0f,-length,pen)
            restore()
        }
        pen.color = colors.onSurface
        hand(time.hour * 30f + time.minute / 2f, 6.5f,27f)
        hand(time.minute * 6f + time.second / 10f, 4f,40f)
        pen.color = colors.primary
        hand(time.second * 6f,1.8f,47f,11f)
        drawCircle(0f,0f,4.5f,pen)
        restore()
    }
    private fun drawScale(canvas: Canvas, fraction: Float) = with(canvas) {
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 1.8f
        pen.color = colors.outlineVariant
        drawCircle(0f,0f,57f,pen)
        pen.color = colors.primary
        drawArc(-57f,-57f,57f,57f,-90f,360f * fraction,false,pen)
        pen.style = Paint.Style.FILL
        repeat(120) { index ->
            val major = index % 10 == 0
            pen.color = when {
                index < fraction * 120 -> colors.primary
                major -> colors.onSurface
                else -> colors.outline
            }
            pen.strokeWidth = if (major) 1.15f else .48f
            drawLine(0f,-52f,0f,if (major) -46f else -49.5f,pen)
            rotate(3f)
        }
        rotate(360f * fraction)
        pen.color = colors.primary
        drawCircle(0f,-57f,2.8f,pen)
    }

    override fun setAlpha(alpha: Int) { pen.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { pen.colorFilter = filter }
    @Deprecated("Drawable API") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
