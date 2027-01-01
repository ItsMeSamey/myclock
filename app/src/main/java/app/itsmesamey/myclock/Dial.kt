package app.itsmesamey.myclock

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
    private val trailColors = IntArray(33)
    private val stops = FloatArray(trailColors.size)
    private var span = 0
    private var trail: Shader? = null

    private fun trailFor(angle: Float): Shader? {
        val degrees = angle.toInt()
        if (degrees != span) {
            span = degrees
            val length = span / 360f
            // Start bright and grow the fade behind the hand as the trail builds.
            val fade = .15f + .85f * (span / 306f)
            for (i in stops.indices) {
                val t = i.toFloat() / stops.lastIndex
                stops[i] = 1f - length * (1f - t)
                val progress = (t / fade).coerceAtMost(1f)
                val tail = (progress * 8f).coerceAtMost(1f)
                val opacity = progress * tail * (2f - tail)
                trailColors[i] = androidx.core.graphics.ColorUtils.setAlphaComponent(colors.primary, (255f * opacity + .5f).toInt())
            }
            trail = if (span == 0) null else SweepGradient(0f,0f,trailColors,stops)
        }
        return trail
    }

    private fun drawScale(canvas: Canvas, fraction: Float) = with(canvas) {
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = .65f
        pen.color = colors.border
        drawCircle(0f,0f,57f,pen)
        save()
        rotate(360f * fraction - 90f)
        val angle = 360f * fraction.coerceAtMost(.85f)
        pen.strokeWidth = 1.85f
        pen.color = colors.primary
        if (angle >= 1f) {
            pen.strokeCap = Paint.Cap.BUTT
            pen.shader = trailFor(angle)
            drawArc(-57f,-57f,57f,57f,-angle,angle,false,pen)
            pen.shader = null
            pen.strokeCap = Paint.Cap.ROUND
        }
        restore()
        pen.style = Paint.Style.FILL
        repeat(120) { index ->
            val major = index % 10 == 0
            val age = (fraction - index / 120f + 1f) % 1f
            val base = if (major) colors.onSurfaceVariant else colors.border
            val strength = if (age <= fraction) (1f - age * 2f).coerceAtLeast(0f) else 0f
            pen.color = androidx.core.graphics.ColorUtils.blendARGB(base, colors.primary, strength * strength)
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
