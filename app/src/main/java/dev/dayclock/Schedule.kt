package dev.dayclock

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class Alarm(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7, val minute: Int = 0, val days: Int = 0,
    val label: String = "", val enabled: Boolean = true,
    val vibrate: Boolean = true, val sound: String = "",
    val next: Long = 0, val snoozed: Boolean = false
) {
    fun scheduled(now: Long, zone: ZoneId = ZoneId.systemDefault()): Alarm {
        if (!enabled) return copy(next = 0, snoozed = false)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = LocalTime.of(hour, minute)
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (days != 0 && days and (1 shl (date.dayOfWeek.value - 1)) == 0) continue
            // Shift gaps forward and use the first occurrence of an overlapping hour.
            val target = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            if (target > now) return copy(next = target, snoozed = false)
        }
        error("Invalid weekday mask: $days")
    }

    fun fired(now: Long, zone: ZoneId = ZoneId.systemDefault()) =
        copy(enabled = days != 0).scheduled(now, zone)
}

data class Countdown(
    val id: String = UUID.randomUUID().toString(),
    val duration: Long, val label: String = "",
    val end: Long = 0, val left: Long = duration, val wallEnd: Long = 0
) {
    val running get() = end != 0L
    fun remaining(now: Long = android.os.SystemClock.elapsedRealtime()) =
        if (running) (end - now).coerceAtLeast(0) else left
    fun runFor(ms: Long, elapsed: Long, wall: Long) =
        copy(end = elapsed + ms, wallEnd = wall + ms, left = ms)
    fun restored(reboot: Boolean, elapsed: Long, wall: Long) = when {
        !running -> this
        reboot -> copy(end = elapsed + (wallEnd - wall).coerceIn(0L, left))
        else -> copy(wallEnd = wall + end - elapsed)
    }
}
