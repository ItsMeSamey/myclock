package dev.dayclock

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import smallthingz.ui.components.NativeColorScheme
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.*

private data class Pin(val id: String, val x: Float, val y: Float)
private class Atlas(context: Context) {
    val land = context.assets.open("land.dots").use { it.readBytes() }
    val locations = context.assets.open("cities.tsv").bufferedReader().useLines { lines ->
        lines.associate {
            val (id, lat, lon) = it.split('\t')
            id to Pin(id, 180f + lon.toFloat(), 90f - lat.toFloat())
        }
    }
}

internal class WorldMap(context: Context, colors: NativeColorScheme, zones: List<String>) : View(context) {
    companion object { private var atlas: Atlas? = null }
    private val geography = atlas ?: Atlas(context).also { atlas = it }
    private val pins = zones.distinct().mapNotNull { id ->
        geography.locations[id.substringAfter('|')]?.copy(id = id)
    }
    private var current = 0
    val selected get() = pins.getOrNull(current)?.id
    var onSelect: (String) -> Unit = {}
    private val primary = colors.primary
    private val rim = colors.surfaceContainerHigh
    private val accent = colors.tertiary
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val shades = IntArray(9) {
        ColorUtils.blendARGB(rim, if (it < 4) colors.outline else primary, .31f + it * .045f)
    }
    private val dots = Array(shades.size) { FloatArray(geography.land.size) }
    private val counts = IntArray(shades.size)
    private val routes = mutableListOf<PathMeasure>()
    private val trace = Path()
    private var progress = 1f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 950
        addUpdateListener { progress = it.animatedValue as Float; invalidate() }
    }

    init {
        tag = "World map"
        isFocusable = pins.size > 1
        isClickable = pins.size > 1
        routes()
    }

    // Approximate solar altitude from the season and UTC hour.
    fun illuminate(now: ZonedDateTime) {
        val utc = now.withZoneSameInstant(ZoneOffset.UTC)
        val declination = .409 * sin(2 * PI * (utc.dayOfYear - 81) / 365.25)
        val noon = 180 - utc.toLocalTime().toSecondOfDay() / 240.0
        counts.fill(0)
        val land = geography.land
        for (i in land.indices step 2) {
            val x = land[i] * 3 + 1.5f
            val y = land[i + 1] * 3 + 1.5f
            val lat = (90 - y) * PI / 180
            val altitude = sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos((x - 180 - noon) * PI / 180)
            val shade = (4 + altitude * 12).roundToInt().coerceIn(shades.indices)
            dots[shade][counts[shade]++] = x
            dots[shade][counts[shade]++] = y
        }
        invalidate()
    }

    private fun routes() {
        routes.clear()
        val start = pins.getOrNull(current) ?: return
        pins.asSequence().filter { it != start }.take(5).forEach { end ->
            val dx = (end.x - start.x + 540f) % 360f - 180f
            val top = (min(start.y, end.y) - abs(dx) * .32f).coerceAtLeast(-6f)
            val path = Path().apply {
                moveTo(start.x, start.y)
                quadTo(start.x + dx / 2, top, start.x + dx, end.y)
            }
            routes.add(PathMeasure(path, false))
        }
    }

    fun select(id: String) {
        val index = pins.indexOfFirst { it.id == id }
        if (index < 0 || index == current) return
        current = index
        routes()
        onSelect(id)
        if (ValueAnimator.areAnimatorsEnabled()) animator.start() else invalidate()
    }

    private val scale get() = width / 386f
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        setMeasuredDimension(w, resolveSize((w * 183f / 386f).roundToInt(), heightSpec))
    }

    private var tapped = -1
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val x = event.x / scale - 13f
            val y = event.y / scale - 11f
            fun distance(i: Int) = hypot(pins[i].x - x, pins[i].y - y)
            val closest = pins.indices.minBy { distance(it) }
            if (distance(closest) > 24 * resources.displayMetrics.density / scale) return false
            tapped = closest
        }
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) tapped = -1
        return handled
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (pins.isNotEmpty()) {
            val index = if (tapped < 0 || tapped == current) (current + 1) % pins.size else tapped
            select(pins[index].id)
        }
        tapped = -1
        return true
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        progress = 1f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(13f, 11f)
        paint.strokeWidth = 2.15f
        for (i in shades.indices) {
            paint.color = shades[i]
            if (counts[i] > 0) canvas.drawPoints(dots[i], 0, counts[i], paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.45f
        paint.color = primary
        paint.alpha = 192
        trace.rewind()
        for (route in routes) route.getSegment(0f, route.length * progress, trace, true)
        canvas.save()
        canvas.clipRect(0f, -10f, 360f, 172f)
        canvas.drawPath(trace, paint)
        // Split trans-Pacific connections at the date line.
        canvas.translate(360f, 0f)
        canvas.drawPath(trace, paint)
        canvas.translate(-720f, 0f)
        canvas.drawPath(trace, paint)
        canvas.restore()
        paint.style = Paint.Style.FILL
        for (i in pins.indices) if (i != current) marker(canvas, pins[i], 4f, accent)
        pins.getOrNull(current)?.let {
            paint.color = primary
            paint.alpha = 48
            canvas.drawCircle(it.x, it.y, 13f + 6f * sin(progress * PI).toFloat(), paint)
            marker(canvas, it, 6f, primary)
        }
        canvas.restore()
    }

    private fun marker(canvas: Canvas, pin: Pin, radius: Float, color: Int) {
        paint.color = rim
        canvas.drawCircle(pin.x, pin.y, radius + 2f, paint)
        paint.color = color
        canvas.drawCircle(pin.x, pin.y, radius, paint)
    }
}
