package app.itsmesamey.myclock

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import kotlin.math.roundToInt

/** One time surface. The readout and picker never paint together. */
internal class TimeSlot(private val readout: View) : FrameLayout(readout.context) {
    private var fraction = 0f
    init { addView(readout, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL)) }

    fun attachPicker(picker: View, open: Boolean) {
        addView(picker, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        move(if (open) 1f else 0f)
    }

    fun move(amount: Float) {
        fraction = amount
        val picker = getChildAt(1)
        readout.visibility = if (amount < .5f) VISIBLE else INVISIBLE
        picker.visibility = if (amount < .5f) INVISIBLE else VISIBLE
        val shift = width * .32f
        readout.translationX = shift * amount
        picker.translationX = -shift * (1f - amount)
        requestLayout()
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        if (childCount == 2) {
            val start = readout.measuredHeight
            val end = getChildAt(1).measuredHeight
            setMeasuredDimension(measuredWidth, start + ((end - start) * fraction).roundToInt())
        }
    }
}
