package app.itsmesamey.myclock

import android.widget.LinearLayout
import smallthingz.ui.components.*
import smallthingz.ui.icons.MaterialRoundedIcon

val destinations = listOf("Alarms", "World clock", "Timers", "Stopwatch")
private val symbols = intArrayOf(R.drawable.ic_alarm,R.drawable.ic_public,R.drawable.ic_hourglass_empty,R.drawable.ic_timer)

fun ClockActivity.navigation(tab: Int, navigate: (Int) -> Unit) = LinearLayout(this).apply {
    background = NativeForeground.foregroundDrawable(ui.colors.surfaceContainerHigh, ui.colors.pageControls)
    setPadding(dp(4),dp(4),dp(4),dp(8))
    destinations.forEachIndexed { index, title ->
        val selected = index == tab
        val item = ui.navigationItem(MaterialRoundedIcon.RadioButtonUnchecked,title,selected) { navigate(index) }
        val tone = if (selected) NativeToolbarActionTone.SELECTED else NativeToolbarActionTone.MUTED
        val color = ui.appearance.toolbars.actionTint(ui.colors,tone)
        item.setGlyph(getDrawable(symbols[index])!!.mutate().apply { setTint(color) },color)
        addView(item,LinearLayout.LayoutParams(0,dp(56),1f))
    }
}

fun ClockActivity.settings() = page("Alarm settings") {
    add(ui.themeSelector({ themeMode }) {
        themeMode = it
        body.post { render() }
    }, 4)
    warnings(true)
    add(ui.command("Test sound in 15 seconds") {
        store.start(15000,"Alarm test")
        back()
        switchTab(2)
    }, 8)
}
