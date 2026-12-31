package dev.dayclock

import android.content.Intent
import android.os.SystemClock.elapsedRealtime
import android.provider.Settings
import android.view.Gravity
import smallthingz.ui.text.NativeTypographyRole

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
    val total = digits("", 50).apply { gravity = Gravity.CENTER }
    val current = digits("", 16, true).apply { gravity = Gravity.CENTER }
    val paused = !watch.running && watch.accumulated > 0
    val primary = if (watch.running) "Pause" else if (paused) "Resume" else "Start"
    val controls = line(
        ui.command(if (paused) "Reset" else "Lap", enabled = paused || watch.running) {
            update(if (paused) Stopwatch() else watch.lap(elapsedRealtime()))
        },
        ui.command(primary, filled = true) { update(watch.toggle(elapsedRealtime())) },
        ui.command("Share", enabled = paused) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, watch.results())
            startActivity(Intent.createChooser(send, "Share results"))
        }
    )
    val dial = Dial(ui.colors).apply { sweep = 0f }
    val size = minOf(resources.configuration.screenWidthDp - 52,340,
        (resources.configuration.screenHeightDp * .45f).toInt()).coerceAtLeast(190)
    val face = android.widget.FrameLayout(this).apply {
        background = dial
        addView(stack(total,current,gap=0),android.widget.FrameLayout.LayoutParams(dp(size * 7 / 10),-2,Gravity.CENTER))
    }
    add(android.widget.FrameLayout(this).apply {
        addView(face,android.widget.FrameLayout.LayoutParams(dp(size),dp(size),Gravity.CENTER))
    },24)
    add(controls,28)
    fun display() {
        val time = watch.elapsed(elapsedRealtime())
        dial.sweep = (time % 60000) / 60000f
        total.text = watchTime(time)
        current.text = when {
            watch.laps.isNotEmpty() -> "Lap ${watch.laps.size + 1}   ${watchTime(time - watch.laps.last())}"
            watch.running -> "Running"
            paused -> "Paused"
            else -> "Ready"
        }
    }
    if (watch.running) tick(32, ::display) else display()

    val laps = watch.laps
    if (laps.isEmpty()) return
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
        add(panel(header, *entries.toTypedArray()))
    }
    add(ui.text("Completed laps", NativeTypographyRole.TITLE_MEDIUM), 24)
    if (laps.size > 5 && best != worst) {
        fun summary(title: String, split: Long) = stack(
            ui.text("$title · Lap ${splits.indexOf(split) + 1}", NativeTypographyRole.LABEL_LARGE, muted = true),
            digits(watchTime(split), 24))
        add(line(summary("Fastest", best), summary("Slowest", worst)))
    }
    rows(5)
    if (laps.size > 5) add(ui.command("All ${laps.size} laps") { page("Lap times") { rows(laps.size) } })
}
