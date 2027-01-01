package app.itsmesamey.myclock

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.VelocityTracker
import android.os.Build
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.ColorUtils
import smallthingz.ui.components.NativeColorScheme
import java.time.ZonedDateTime
import kotlin.math.*

private const val DEG = PI / 180
private const val W = 1440
private const val H = W / 2
private data class Vec(val x: Double, val y: Double, val z: Double) {
    infix fun dot(v: Vec) = x*v.x + y*v.y + z*v.z
    operator fun times(f: Double) = Vec(x*f, y*f, z*f)
    operator fun plus(v: Vec) = Vec(x+v.x, y+v.y, z+v.z)
}
private fun point(lat: Double, lon: Double) = Vec(cos(lat)*sin(lon), sin(lat), cos(lat)*cos(lon))
private data class Pin(val id: String, val lat: Double, val lon: Double) {
    val position = point(lat, lon)
}

// Orthographic view with orbital north projected onto the screen's vertical axis.
private class Camera(latitude: Double, longitude: Double, pole: Vec, fixedTilt: Double? = null) {
    val front = point(latitude, longitude)
    private val east = point(0.0, longitude + PI/2)
    private val north = point(latitude + PI/2, longitude)
    val tilt = fixedTilt ?: atan2(-(pole dot east), pole dot north)
    val right = east * cos(tilt) + north * sin(tilt)
    val up = north * cos(tilt) + east * -sin(tilt)
}

private class Atlas(context: Context) {
    val locations = context.assets.open("cities.tsv").bufferedReader().useLines { lines ->
        lines.associate {
            val (id, lat, lon) = it.split('\t')
            id to Pin(id, lat.toDouble()*DEG, lon.toDouble()*DEG)
        }
    }
    val dots = context.assets.open("land.dots").use { stream ->
        val bytes = stream.readBytes()
        List(bytes.size / 2) { i -> point((88.5 - bytes[i*2+1]*3)*DEG, (bytes[i*2]*3 - 178.5)*DEG) }
    }
    val land = ByteArray(W*H).also { pixels ->
        java.io.DataInputStream(java.util.zip.InflaterInputStream(context.assets.open("earth.z"))).use { it.readFully(pixels) }
    }
}

// USNO approximate solar coordinates. Rotate the ecliptic basis into Earth-fixed
// space using Greenwich mean sidereal time, with UTC approximating UT1.
private class Orbit(now: ZonedDateTime) {
    val light: Vec
    val pole: Vec
    init {
        val days = now.toInstant().toEpochMilli()/86400000.0 - 10957.5 // J2000 noon
        val sidereal = (280.46061837 + 360.98564736629*days) % 360 * DEG
        val obliquity = (23.4393 - .0000003563*days)*DEG
        val anomaly = (357.529 + .98560028*days)*DEG
        val longitude = (280.459 + .98564736*days + 1.915*sin(anomaly) + .020*sin(2*anomaly))*DEG
        val equinox = point(0.0, -sidereal)
        val solstice = point(obliquity, PI/2-sidereal)
        light = equinox*cos(longitude) + solstice*sin(longitude)
        pole = point(PI/2-obliquity, -PI/2-sidereal)
    }
}

private fun tone(hue: Float, saturation: Float, lightness: Float) =
    ColorUtils.HSLToColor(floatArrayOf(hue,saturation,lightness))

// Shared by the shader and bitmap fallback. Solar altitude is represented by its
// sine, so the first diffuse light at -18 degrees starts near -0.31.
internal object Twilight {
    const val HALF = 512
    const val SIZE = 2*HALF+1
    private fun ramp(night: Int, day: Int) = IntArray(SIZE) { i ->
        val h = (i-HALF).toDouble()/HALF
        val t = ((h+.31)/.68).coerceIn(0.0,1.0)
        val diffuse = t*t*(3-2*t)
        val direct = sqrt((h+sqrt(h*h+.01))/(1+sqrt(1.01)))
        ColorUtils.blendARGB(night,day,(.43*diffuse+.57*direct).toFloat())
    }
    val ocean = ramp(tone(228f,.56f,.105f),tone(205f,.76f,.43f))
    val land = ramp(tone(211f,.42f,.24f),tone(161f,.43f,.69f))
}

// Keep the land mask on the GPU. Only the camera and sun change between frames.
@androidx.annotation.RequiresApi(33)
private class GlobeShader(mask: ByteArray) {
    private val shader = RuntimeShader("""
        uniform shader earth;
        uniform shader twilight;
        uniform float3 east;
        uniform float3 north;
        uniform float3 front;
        uniform float3 sun;
        uniform float2 origin;
        uniform float radius;
        half4 main(float2 xy) {
            float2 p = (xy-origin)/radius;
            float depth = sqrt(max(0.0, 1.0-dot(p,p)));
            float3 pos = east*p.x - north*p.y + front*depth;
            float2 uv = float2(atan(pos.x,pos.z)+3.14159265,acos(clamp(pos.y,-1.0,1.0)));
            float land = earth.eval(uv*229.183118).a;
            float h = dot(pos,sun);
            float3 rgb = twilight.eval(float2(${Twilight.HALF}.5 + h*${Twilight.HALF}.0,0.5+land)).rgb;
            float edge = 1.0-depth;
            return half4(mix(rgb,float3(0.61,0.895,0.99),edge*edge*edge*0.24),1.0);
        }
    """.trimIndent())
    init {
        val bitmap = Bitmap.createBitmap(W,H,Bitmap.Config.ALPHA_8)
        bitmap.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(mask))
        val earth = BitmapShader(bitmap,Shader.TileMode.REPEAT,Shader.TileMode.CLAMP)
        earth.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        shader.setInputShader("earth",earth)
        val colors = Bitmap.createBitmap(Twilight.ocean + Twilight.land,Twilight.SIZE,2,Bitmap.Config.ARGB_8888)
        val twilight = BitmapShader(colors,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        twilight.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        shader.setInputShader("twilight",twilight)
    }

    fun bind(camera: Camera, light: Vec, x: Float, y: Float, r: Float): Shader {
        fun axis(name: String, v: Vec) = shader.setFloatUniform(name,v.x.toFloat(),v.y.toFloat(),v.z.toFloat())
        axis("east",camera.right)
        axis("north",camera.up)
        axis("front",camera.front)
        axis("sun",light)
        shader.setFloatUniform("origin",x,y)
        shader.setFloatUniform("radius",r)
        return shader
    }
}
private class GlobeTexture(val size: Int) {
    val bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(size*size)
    private val ocean = Twilight.ocean
    private val land = Twilight.land
    private val air = tone(195f,.95f,.8f)
    // Invert the camera at each visible texel. No trigonometry in the inner loop.
    private val lat = IntArray(8193) { (acos((it-4096)/4096.0)*H/PI).toInt().coerceAtMost(H-1)*W }
    private val angle = IntArray(2049) { (atan(it/2048.0)*H/PI).roundToInt() }
    private fun longitude(x: Double, z: Double): Int {
        val a = abs(x)
        val b = abs(z)
        val theta = if (a>b) W/4-angle[(2048*b/a).toInt()] else angle[(2048*a/b).toInt()]
        val offset = if (z<0) H-theta else theta
        return (if (x<0) H-offset else H+offset).coerceAtMost(W-1)
    }

    fun render(camera: Camera, light: Vec, mask: ByteArray) {
        val f = camera.front
        val r = camera.right
        val u = camera.up
        for (j in 0 until size) {
            val v = 1-(2*j+1.0)/size
            for (i in 0 until size) {
                val h = (2*i+1.0)/size-1
                val d = 1-v*v-h*h
                if (d<=0) continue
                val depth = sqrt(d)
                val x = r.x*h + u.x*v + f.x*depth
                val y = r.y*h + u.y*v + f.y*depth
                val z = r.z*h + u.z*v + f.z*depth
                val coverage = mask[lat[(4096+4096*y).roundToInt()] + longitude(x,z)].toInt() and 255
                val altitude = x*light.x + y*light.y + z*light.z
                val shade = (Twilight.HALF+.5+Twilight.HALF*altitude).toInt().coerceIn(0,Twilight.SIZE-1)
                val base = when (coverage) {
                    0 -> ocean[shade]
                    255 -> land[shade]
                    else -> ColorUtils.blendARGB(ocean[shade],land[shade],coverage/255f)
                }
                val rim = (1-depth).toFloat()
                pixels[j*size+i] = ColorUtils.blendARGB(base,air,rim*rim*rim*.24f)
            }
        }
        bitmap.setPixels(pixels,0,size,0,0,size,size)
    }
}

internal class WorldMap(context: Context, colors: NativeColorScheme, zones: List<String>,
                        private val homeZone: String? = null) : View(context) {
    companion object { private var atlas: Atlas? = null }
    private val geography = atlas ?: Atlas(context).also { atlas = it }
    private val byCity = (listOfNotNull(homeZone) + zones).distinct().mapNotNull { id ->
        geography.locations[id.substringAfter('|')]?.copy(id = id)
    }.associateBy { it.id }
    // IANA aliases can name the same city. Draw and hit-test its location only once.
    private val pins = byCity.values.distinctBy { it.position }
    private val home = homeZone?.let(byCity::get)
    fun daylight(id: String) = byCity[id]?.let { (it.position dot light) > 0 }

    private var current = 0
    private var arcs = buildArcs()
    var selected = pins.firstOrNull()?.id
        private set
    var onSelect: (String) -> Unit = {}
    private val density = resources.displayMetrics.density
    private var radius = 0f
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val nearRoute = Path()
    private val farRoute = Path()
    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = .011f
        color = Color.WHITE
        alpha = 194
    }
    private val dots=FloatArray(geography.dots.size*2)
    private val selectedColor=tone(18f,.94f,.54f)
    private val pinColor=tone(214f,.8f,.32f)
    private val bounds = RectF()
    private var still: GlobeTexture? = null
    private val gpu by lazy { if (Build.VERSION.SDK_INT>=33) runCatching { GlobeShader(geography.land) }.getOrNull() else null }
    private val fade=Paint().apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val viewport = Rect()
    private val scrollListener = android.view.ViewTreeObserver.OnScrollChangedListener { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(scrollListener)
    }

    private val maskBounds = Rect()
    private fun edgeMask() {
        if (maskBounds == viewport) return
        maskBounds.set(viewport)
        fun gradient(horizontal: Boolean, length: Float, depth: Float): Shader {
            val f = min(.49f, depth / length)
            val stops = floatArrayOf(0f,.25f*f,.75f*f,f,1-f,1-.75f*f,1-.25f*f,1f)
            val soft = ColorUtils.setAlphaComponent(Color.BLACK,40)
            val strong = ColorUtils.setAlphaComponent(Color.BLACK,215)
            val colors = intArrayOf(Color.TRANSPARENT,soft,strong,Color.BLACK,Color.BLACK,strong,soft,Color.TRANSPARENT)
            val x = viewport.left.toFloat()
            val y = viewport.top.toFloat()
            return LinearGradient(x,y,if (horizontal) x+length else x,if (horizontal) y else y+length,
                colors,stops,Shader.TileMode.CLAMP)
        }
        fade.shader = ComposeShader(
            gradient(true,viewport.width().toFloat(),min(28f*density,radius*.13f)),
            gradient(false,viewport.height().toFloat(),radius*.12f),PorterDuff.Mode.DST_IN)
    }

    private var dirty = true
    private var orbit = Orbit(ZonedDateTime.now())
    private val light get() = orbit.light
    private var longitude = pins.firstOrNull()?.lon ?: 0.0
    private var latitude = (pins.firstOrNull()?.lat ?: .42)*.68
    private var camera = Camera(latitude,longitude,orbit.pole)
    private var dragging = false
    private var manual = false
    private val recenter = Runnable {
        val pin = pins.getOrNull(current)
        glide((pin?.lat ?: .42)*.68, pin?.lon ?: 0.0, 6000L)
    }
    private val animator = ValueAnimator.ofFloat(0f,1f).apply {
        duration = 720
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { refresh() }
        })
    }
    init {
        tag = "World map"
        isFocusable = pins.isNotEmpty()
        isClickable = true
    }

    fun illuminate(now: ZonedDateTime) {
        orbit = Orbit(now)
        if (animator.isRunning) refresh() else rotate(latitude,longitude)
    }

    private fun refresh() {
        dirty = true
        invalidate()
    }

    private fun rotate(lat: Double, lon: Double) {
        latitude = lat.coerceIn(-PI/2,PI/2)
        longitude = lon
        camera = Camera(latitude,longitude,orbit.pole,if (manual) camera.tilt else null)
        refresh()
    }

    fun select(id: String) {
        val target = byCity[id] ?: return
        val index = pins.indexOfFirst { it.position == target.position }
        selected = id
        animator.cancel()
        if (index != current) {
            current = index
            arcs = buildArcs()
        }
        onSelect(id)
        glide(target.lat*.68, target.lon, 680L)
    }

    private fun glide(lat: Double, lon: Double, durationMs: Long) {
        removeCallbacks(recenter)
        animator.cancel()
        manual = false
        if (!ValueAnimator.areAnimatorsEnabled()) return rotate(lat, lon)
        val fromLat = latitude
        val fromLon = longitude
        val fromTilt = camera.tilt
        val delta = Math.IEEEremainder(lon-fromLon,2*PI)
        val roll = Math.IEEEremainder(Camera(lat,lon,orbit.pole).tilt-fromTilt,2*PI)
        animator.duration = durationMs
        animator.interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        animator.removeAllUpdateListeners()
        animator.addUpdateListener {
            val f = it.animatedFraction
            latitude = fromLat+(lat-fromLat)*f
            longitude = fromLon+delta*f
            camera = Camera(latitude,longitude,orbit.pole,fromTilt+roll*f)
            refresh()
        }
        animator.start()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        // Preserve the original globe size independently of the larger drawing surface.
        val contentWidth = w - 2 * (16f*density).roundToInt()
        val limit = (resources.configuration.screenHeightDp-390).coerceIn(240,420)
        val originalRadius = min(contentWidth, (density*limit).roundToInt()) * .489f
        // Routes rise 9.5% above the sphere. Leave 12% at each pole for their fade.
        val diameter = originalRadius * 2
        setMeasuredDimension(w,resolveSize((diameter*1.12f).roundToInt(),heightSpec))
        radius = min(originalRadius, measuredHeight / 2.24f)
    }

    internal fun projectedPin(id: String): PointF? {
        val p = byCity[id]?.position ?: return null
        if ((p dot camera.front)<0) return null
        return PointF(width/2f+radius*(p dot camera.right).toFloat(),
            height/2f-radius*(p dot camera.up).toFloat())
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var startLon = 0.0
    private var startLat = 0.0
    private var tapped = -1
    private var velocity: VelocityTracker? = null

    private fun dragTo(dx: Double, dy: Double) {
        val c = cos(camera.tilt)
        val s = sin(camera.tilt)
        rotate(startLat + dy*c - dx*s, startLon - dx*c - dy*s)
    }

    private fun coast(vx: Float, vy: Float) {
        if (!ValueAnimator.areAnimatorsEnabled() || hypot(vx,vy)<density*75) return
        startLon = longitude
        startLat = latitude
        val scale = .14 / radius
        animator.duration = 650
        animator.interpolator = android.view.animation.LinearInterpolator()
        animator.removeAllUpdateListeners()
        animator.addUpdateListener {
            val dt = (1.0-exp(-4.0*it.animatedFraction))*scale
            dragTo(vx*dt,vy*dt)
        }
        animator.start()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x-width/2f
        val y = event.y-height/2f
        if (event.actionMasked==MotionEvent.ACTION_DOWN) {
            if (hypot(x,y)>radius+12*density) return false
            removeCallbacks(recenter)
            animator.cancel()
            manual = true
            velocity?.recycle()
            velocity=VelocityTracker.obtain()
            parent?.requestDisallowInterceptTouchEvent(true)
            downX=x; downY=y
            startLon=longitude; startLat=latitude
            dragging=false
        }
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (velocity==null) return true
                val dx = x-downX
                val dy = y-downY
                if (!dragging && hypot(dx,dy)>slop) dragging=true
                if (dragging) dragTo(dx.toDouble()/radius,dy.toDouble()/radius)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val tracker = velocity ?: return true
                velocity=null
                val release=event.actionMasked==MotionEvent.ACTION_UP
                if (release && dragging) {
                    tracker.computeCurrentVelocity(1000,radius*6)
                    coast(tracker.xVelocity,tracker.yVelocity)
                } else if (release) {
                    var distance = 24*density
                    for ((i,pin) in pins.withIndex()) {
                        val p = projectedPin(pin.id) ?: continue
                        val d = hypot(event.x-p.x,event.y-p.y)
                        if (d<distance) { distance=d; tapped=i }
                    }
                    if (tapped >= 0) performClick()
                }
                if (manual) postDelayed(recenter, 5000L)
                tracker.recycle()
                dragging=false
            }
        }
        return true
    }


    override fun performClick(): Boolean {
        super.performClick()
        if (pins.isNotEmpty()) select(pins[if (tapped<0) (current+1)%pins.size else tapped].id)
        tapped = -1
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(recenter)
        viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        animator.cancel()
        dragging=false
        velocity?.recycle()
        velocity=null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val r = radius
        if (r<=0) return
        if (!getLocalVisibleRect(viewport) || viewport.isEmpty) return
        // The page slides horizontally on entry. Only scrolling should move the fade.
        viewport.left = 0
        viewport.right = width
        edgeMask()
        val layer = canvas.saveLayer(0f,0f,width.toFloat(),height.toFloat(),null)
        val cx=width/2f
        val cy=height/2f
        canvas.save()
        canvas.translate(cx,cy)
        canvas.scale(r,r)
        projectRoutes()
        canvas.drawPath(farRoute, routePaint)
        brush.style=Paint.Style.FILL
        brush.alpha=255
        brush.shader=null
        if (Build.VERSION.SDK_INT>=33 && canvas.isHardwareAccelerated && gpu!=null) {
            canvas.restore()
            brush.shader=gpu!!.bind(camera,light,cx,cy,r)
            canvas.drawCircle(cx,cy,r,brush)
            brush.shader=null
            canvas.save()
            canvas.translate(cx,cy)
            canvas.scale(r,r)
        } else {
            val size=(r*2).roundToInt().coerceIn(240,512)
            val texture=still?.takeIf { it.size==size } ?: GlobeTexture(size).also { still=it; dirty=true }
            if (dirty) {
                texture.render(camera,light,geography.land)
                dirty=false
            }
            bounds.set(-1f,-1f,1f,1f)
            canvas.drawBitmap(texture.bitmap,null,bounds,brush)
        }
        var count=0
        for (p in geography.dots) {
            if ((p dot camera.front)<.15) continue
            val x=(p dot camera.right).toFloat()
            val y=-(p dot camera.up).toFloat()
            dots[count++]=x
            dots[count++]=y
        }
        brush.color=Color.WHITE
        brush.strokeWidth=.009f
        brush.strokeCap=Paint.Cap.ROUND
        brush.alpha=58
        canvas.drawPoints(dots,0,count,brush)
        pins.getOrNull(current)?.let { active ->
            canvas.drawPath(nearRoute, routePaint)
            for (pin in pins) if (pin!=active && pin!=home) marker(canvas,pin,false)
            if (active!=home) marker(canvas,active,true)
            home?.let { marker(canvas,it,it==active) }
        }
        canvas.restore()
        canvas.drawRect(viewport,fade)
        canvas.restoreToCount(layer)
    }

    // Great circles only change when the selected city changes.
    private fun buildArcs(): List<Array<Vec>> = buildList {
        val origin = pins.getOrNull(current)?.position ?: return@buildList
        for (pin in pins) {
            val target = pin.position
            val angle = acos((origin dot target).coerceIn(-1.0,1.0))
            if (angle<.025 || angle>PI-.001) continue
            val scale = 1/sin(angle)
            add(Array(49) { i ->
                val f = i/48.0
                val lift = (1+.095*sin(f*PI))*scale
                origin*(lift*sin((1-f)*angle)) + target*(lift*sin(f*angle))
            })
            if (size==5) break
        }
    }

    // Split at the camera plane. The opaque globe masks the entire rear stroke,
    // including the portions between samples that cross its silhouette.
    private fun projectRoutes() {
        nearRoute.rewind()
        farRoute.rewind()
        for (arc in arcs) {
            var px = 0f
            var py = 0f
            var pz = 0f
            var path: Path? = null
            for (p in arc) {
                val x = (p dot camera.right).toFloat()
                val y = -(p dot camera.up).toFloat()
                val z = (p dot camera.front).toFloat()
                val next = if (z < 0f) farRoute else nearRoute
                if (path == null) next.moveTo(x,y)
                else {
                    if (path !== next) {
                        val t = pz / (pz - z)
                        val sx = px + t*(x-px)
                        val sy = py + t*(y-py)
                        path.lineTo(sx,sy)
                        next.moveTo(sx,sy)
                    }
                    next.lineTo(x,y)
                }
                path = next
                px = x
                py = y
                pz = z
            }
        }
    }

    private fun marker(canvas: Canvas, pin: Pin, active: Boolean) {
        val p = pin.position
        if ((p dot camera.front)<0) return
        val x=(p dot camera.right).toFloat()
        val y=-(p dot camera.up).toFloat()
        val local = pin == home
        val size = when { local -> .076f; active -> .064f; else -> .043f }
        if (active || local) {
            brush.color=Color.WHITE
            brush.alpha=if (active) 76 else 48
            canvas.drawCircle(x,y,size*1.6f,brush)
        }
        brush.color=Color.WHITE
        canvas.drawCircle(x,y,size,brush)
        brush.color=if(local || (active && home==null)) selectedColor else pinColor
        canvas.drawCircle(x,y,size*.67f,brush)
    }
}
