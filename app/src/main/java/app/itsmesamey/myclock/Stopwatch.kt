package app.itsmesamey.myclock

import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.OvalShape
import android.os.SystemClock.elapsedRealtime
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import smallthingz.ui.components.NativeThemedToolbarAction
import smallthingz.ui.components.NativeToolbarActionTone
import smallthingz.ui.icons.MaterialRoundedIcon

internal data class Stopwatch(
    val accumulated: Long = 0,
    val started: Long = -1,
    val laps: List<Long> = emptyList()
) {
    val running get() = started >= 0
    fun elapsed(now: Long) = accumulated + if (running) now - started else 0L
    fun toggle(now: Long) = if (running) copy(accumulated = elapsed(now), started = -1)
        else copy(started = now)
    fun lap(now: Long) = if (running) copy(laps = laps + elapsed(now)) else this
    fun split(i: Int) = laps[i] - laps.getOrElse(i - 1) { 0L }
    fun reboot(now: Long, offline: Long) = if (running)
        copy(accumulated = maxOf(accumulated + offline, accumulated, laps.lastOrNull() ?: 0L), started = now) else this

}

internal fun watchTime(ms: Long) = buildString {
    fun pair(n: Long) {
        if (n < 10) append('0')
        append(n)
    }
    if (ms >= 3600000) {
        pair(ms / 3600000)
        append(':')
    }
    pair(ms / 60000 % 60)
    append(':')
    pair(ms / 1000 % 60)
    append('.')
    pair(ms / 10 % 100)
}

internal fun watchPhase(ms: Long) = (if (ms >= 60000) 1f else 0f) + (ms % 60000) / 60000f

internal fun ClockActivity.roundControl(
    label: String, icon: MaterialRoundedIcon, primary: Boolean = false, enabled: Boolean = true,
    size: Int = if (primary) 80 else 56, click: () -> Unit
): NativeThemedToolbarAction {
    val control = if (primary) ui.primaryNavigationAction(icon, label, click)
        else ui.action(icon, label, enabled, click)
    return control.apply {
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        bindStyle(ui.appearance.toolbars.action.copy(sizeDp = size.toFloat(), glyphDp = if (primary) size / 2f else 24f))
        if (!primary) background = ShapeDrawable(OvalShape()).apply { paint.color = ui.colors.surfaceContainerHigh }
        if (primary && !enabled) {
            bindToolbarAction(resources.displayMetrics.density, ui.colors, false, NativeToolbarActionTone.NEUTRAL, click)
            alpha = .38f
        }
        clipToOutline = true
        accessibilityAction.tag = if (primary) "Playback" else label
        accessibilityAction.tooltipText = label
    }
}

fun ClockActivity.stopwatch(): android.view.View {
    val prefs = getSharedPreferences("stopwatch", 0)
    val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    fun save(state: Stopwatch) {
        prefs.edit().putLong("time", state.accumulated).putLong("start", state.started)
            .putInt("boot", boot).putLong("wall", System.currentTimeMillis() - (elapsedRealtime() - state.started))
            .putString("laps", state.laps.joinToString(",")).apply()
    }
    val saved = Stopwatch(prefs.getLong("time", 0), prefs.getLong("start", -1),
        prefs.getString("laps", null).orEmpty().split(',').mapNotNull { it.toLongOrNull() })
    // Use wall time only when reboot has reset the monotonic clock.
    val now = elapsedRealtime()
    val watch = if (saved.running && (prefs.getInt("boot", boot) != boot || saved.started > now))
        saved.reboot(now, System.currentTimeMillis() - prefs.getLong("wall", 0)).also(::save)
    else saved

    fun update(next: Stopwatch) {
        save(next)
        render()
    }
    body.gravity = Gravity.CENTER_VERTICAL
    body.setPadding(dp(16),controlInset(),dp(16),0)
    val total = digits("", 50).apply { gravity = Gravity.CENTER }
    val current = if (watch.laps.isEmpty()) null else digits("", 16, true).apply { gravity = Gravity.CENTER }
    val paused = !watch.running && watch.accumulated > 0
    val primary = if (watch.running) "Pause" else if (paused) "Resume" else "Start"
    val controls = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        addView(roundControl("Reset", MaterialRoundedIcon.RestartAlt, enabled = paused) { update(Stopwatch()) })
        val glyph = if (watch.running) MaterialRoundedIcon.Pause else MaterialRoundedIcon.PlayArrow
        addView(roundControl(primary, glyph, primary = true) { update(watch.toggle(elapsedRealtime())) }.apply {
            val gap = dp(((resources.configuration.screenWidthDp - 224) / 2).coerceIn(0, 24))
            (layoutParams as LinearLayout.LayoutParams).setMargins(gap, 0, gap, 0)
        })
        addView(roundControl("Lap", MaterialRoundedIcon.Add, enabled = watch.running) {
            update(watch.lap(elapsedRealtime()))
        }.apply {
            val tint = ui.colors.ink
            setGlyph(getDrawable(R.drawable.ic_lap)!!.mutate().apply { setTint(tint) }, tint)
        })
    }
    val dial = Dial(ui.colors).apply { sweep = 0f }
    val size = minOf(resources.configuration.screenWidthDp - 52,340,
        (resources.configuration.screenHeightDp * .45f).toInt()).coerceAtLeast(190)
    val face = android.widget.FrameLayout(this).apply {
        background = dial
        addView(if (current == null) total else stack(total,current,gap=0),android.widget.FrameLayout.LayoutParams(dp(size * 7 / 10),-2,Gravity.CENTER))
    }
    add(android.widget.FrameLayout(this).apply {
        addView(face,android.widget.FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER))
    },0)
    fun display() {
        val time = watch.elapsed(elapsedRealtime())
        dial.sweep = watchPhase(time)
        total.text = watchTime(time)
        current?.text = "Lap ${watch.laps.size + 1}   ${watchTime(time - watch.laps.last())}"
    }
    if (watch.running) tick(32, ::display) else display()

    val laps = watch.laps
    if (laps.isEmpty()) return controls
    val splits = laps.indices.map(watch::split)
    val best = splits.min()
    val worst = splits.max()
    fun rows(count: Int) {
        fun cell(value: String, muted: Boolean = false) =
            digits(value, if (muted) 15 else 19, muted).apply { gravity = Gravity.END }
        val header = line(digits("Lap", 15, true), cell("Split", true), cell("Total", true))
        val entries = laps.indices.reversed().take(count).map { i ->
            val tag = when {
                best == worst -> ""
                splits[i] == best -> " · Fastest"
                splits[i] == worst -> " · Slowest"
                else -> ""
            }
            line(digits("${i + 1}$tag", 16), cell(watchTime(splits[i])), cell(watchTime(laps[i]), true))
        }
        add(outlinedSection(stack(header,*entries.toTypedArray(),gap=10).apply {
            setPadding(dp(16),dp(12),dp(16),dp(12))
        }))
    }
    rows(5)
    if (laps.size > 5) add(ui.command("All ${laps.size} laps") { page("Lap times") { rows(laps.size) } })
    return controls
}
