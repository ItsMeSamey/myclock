package app.itsmesamey.myclock

import android.graphics.*
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.zip.DeflaterOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AtlasTest {
    @Test fun rasterize() {
        val W=1440
        val H=W/2
        val land=ByteArray(W*H)
        val features = requireNotNull(javaClass.getResourceAsStream("/land.geojson")).bufferedReader().use {
            JSONObject(it.readText()).getJSONArray("features")
        }
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        for (i in 0 until features.length()) {
            val rings = features.getJSONObject(i).getJSONObject("geometry").getJSONArray("coordinates")
            path.rewind()
            for (j in 0 until rings.length()) {
                val ring = rings.getJSONArray(j)
                for (k in 0 until ring.length()) {
                    val p = ring.getJSONArray(k)
                    val x = ((180+p.getDouble(0))*W/360).toFloat()
                    val y = ((90-p.getDouble(1))*H/180).toFloat()
                    if (k == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close()
            }
            canvas.drawPath(path, brush)
        }
        val scan = IntArray(W)
        for (y in 0 until H) {
            bitmap.getPixels(scan, 0, W, 0, y, W, 1)
            for (x in 0 until W) land[y*W+x] = (scan[x] ushr 24).toByte()
        }
        bitmap.recycle()
        check(land.count { it.toInt()!=0 } in 200000..500000)
        DeflaterOutputStream(File("build/earth.z").outputStream()).use { it.write(land) }
    }
}
