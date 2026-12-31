package dev.dayclock

import android.content.Intent
import android.os.SystemClock.elapsedRealtime
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import smallthingz.ui.components.NativeText
import smallthingz.ui.components.NativeTextStyle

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

    fun results() = buildString {
        append("Total ${watchTime(accumulated)}")
        laps.forEachIndexed { i, total ->
            append("\nLap ${i + 1}   ${watchTime(split(i))}   Total ${watchTime(total)}")
        }
    }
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

fun ClockActivity.stopwatch() {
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
    fun readout(size: Int) = NativeText(this, ui.colors.pageControls, NativeTextStyle(weight = 500)).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        fontFeatureSettings = "tnum"
        minimumHeight = (size * 1.35f * resources.displayMetrics.density).toInt()
        setAutoSizeTextTypeUniformWithConfiguration(12, size, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    val total = readout(68)
    add(total, 32)
    val current = readout(21)
    add(current, 0)
    fun display() {
        val time = watch.elapsed(elapsedRealtime())
        total.text = watchTime(time)
        current.text = when {
            watch.laps.isNotEmpty() -> "Lap ${watch.laps.size + 1}   ${watchTime(time - watch.laps.last())}"
            watch.running -> "Running"
            time > 0 -> "Paused"
            else -> "Ready"
        }
    }
    display()
    if (watch.running) tick(32, ::display)

    val paused = !watch.running && watch.accumulated > 0
    val primary = if (watch.running) "Pause" else if (paused) "Resume" else "Start"
    val controls = LinearLayout(this)
    fun addCommand(label: String, filled: Boolean = false, click: () -> Unit) {
        controls.addView(ui.command(label, filled, click = click), LinearLayout.LayoutParams(0, -2, 1f))
    }
    if (watch.running) addCommand("Lap") { update(watch.lap(elapsedRealtime())) }
    if (paused) addCommand("Reset") { update(Stopwatch()) }
    addCommand(primary, true) { update(watch.toggle(elapsedRealtime())) }
    if (paused) addCommand("Share") {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, watch.results())
        startActivity(Intent.createChooser(send, "Share results"))
    }
    add(controls, 24)
    if (watch.laps.isNotEmpty()) {
        add(ui.group(*watch.laps.indices.reversed().map { i ->
            ui.row("Lap ${i + 1}", "Total ${watchTime(watch.laps[i])}", ui.text(watchTime(watch.split(i))))
        }.toTypedArray()), 24)
    }
}
