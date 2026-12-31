package dev.dayclock

import android.view.Gravity
import android.widget.LinearLayout
import smallthingz.ui.components.*
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole

val destinations = listOf("Alarms", "World clock", "Timers", "Stopwatch")
private val symbols = intArrayOf(R.drawable.ic_alarm,R.drawable.ic_public,R.drawable.ic_hourglass_empty,R.drawable.ic_timer)

fun ClockActivity.navigation(tab: Int, navigate: (Int) -> Unit) = LinearLayout(this).apply {
    setPadding(dp(4),dp(4),dp(4),dp(8))
    destinations.forEachIndexed { index, title ->
        val selected = index == tab
        val item = ui.navigationItem(MaterialRoundedIcon.RadioButtonUnchecked,title,selected) { navigate(index) }
        val color = if (selected) ui.colors.onPrimaryContainer else ui.colors.muted
        item.setGlyph(getDrawable(symbols[index])!!.mutate().apply { setTint(color) },color)
        val label = NativeText(context,ui.colors.pageControls,NativeTextStyle(sizeSp=12f,weight=if(selected) 650 else 450),
            if (selected) NativeTextRole.ACCENT else NativeTextRole.MUTED).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            text = if (index == 1) "Clocks" else title
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { navigate(index) }
            minimumHeight = dp(22)
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(item,-1,dp(46))
            addView(label,-1,-2)
        },LinearLayout.LayoutParams(0,-2,1f))
    }
}

fun ClockActivity.settings() = page("Alarm settings") {
    add(ui.text("Appearance",NativeTypographyRole.TITLE_MEDIUM))
    add(ui.themeSelector({ themeMode }) {
        themeMode = it
        body.post { render() }
    })
    add(ui.text("Sound and alerts",NativeTypographyRole.TITLE_MEDIUM),24)
    warnings(true)
    add(ui.group(ui.row("Alarm volume","Open system sound settings") {
        startActivity(android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS))
    }))
    add(ui.text("Test on this phone",NativeTypographyRole.TITLE_MEDIUM),24)
    add(ui.text("Start a 15-second timer, then lock your screen to check sound, vibration and lock screen controls.",
        singleLine = false, muted = true))
    add(ui.command("Start test",true) {
        store.start(15000,"Alarm test")
        back()
        switchTab(2)
    })
}
