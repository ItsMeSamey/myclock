package app.itsmesamey.myclock

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

internal const val DEFAULT_SNOOZE = 15
internal const val RING_LIMIT = 10 * 60_000L
private fun Long.localDay(zone: ZoneId) = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

data class Alarm(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7, val minute: Int = 0, val days: Int = 0,
    val label: String = "", val enabled: Boolean = true,
    val sound: String = "",
    val next: Long = 0, val snoozed: Boolean = false,
    val skipDate: String = "",
    val lastDate: String = "", val snoozeEnd: Long = 0
) : java.io.Serializable {
    fun scheduled(now: Long, zone: ZoneId = ZoneId.systemDefault()): Alarm {
        if (!enabled) return copy(next = 0, snoozed = false, skipDate = "", snoozeEnd = 0)
        val today = now.localDay(zone)
        val time = LocalTime.of(hour, minute)
        var skip = skipDate.takeIf { days != 0 && it >= today.toString() }.orEmpty()
        // A weekly alarm can skip the next week.
        for (offset in 0L..14L) {
            val date = today.plusDays(offset)
            if (days != 0 && days and (1 shl (date.dayOfWeek.value - 1)) == 0) continue
            if (date.toString() == lastDate) continue
            val first = date.atTime(time).atZone(zone)
            // A new alarm can use the second DST fold. Existing ones ring only once.
            val early = first.toInstant().toEpochMilli()
            val target = if (early > now) early else first.withLaterOffsetAtOverlap().toInstant().toEpochMilli()
            if (date.toString() == skip) {
                if (target <= now) skip = ""
                continue
            }
            if (target <= now) continue
            return copy(next = target, snoozed = false, skipDate = skip, snoozeEnd = 0)
        }
        error("Invalid weekday mask: $days")
    }

    fun skipping(now: Long, zone: ZoneId = ZoneId.systemDefault()): Alarm {
        if (days == 0 || !enabled || snoozed || skipDate.isNotEmpty() || next <= now) return this
        return copy(skipDate = next.localDay(zone).toString()).scheduled(now, zone)
    }

    fun snooze(now: Long, elapsed: Long, minutes: Int = DEFAULT_SNOOZE): Alarm {
        require(minutes in 1..60)
        val delay = minutes * 60_000L
        return copy(enabled = true, snoozed = true, next = now + delay, snoozeEnd = elapsed + delay)
    }

    // After a long shutdown a recent repeat can be due even if the stored one is stale.
    fun due(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!enabled || next <= 0 || next > now) return null
        if (now - next < RING_LIMIT) return next
        if (days == 0) return null
        return scheduled(now - RING_LIMIT, zone).next.takeIf { it <= now }
    }

    fun fired(now: Long, zone: ZoneId = ZoneId.systemDefault()): Alarm {
        val occurrence = due(now, zone) ?: next.takeIf { it > 0 } ?: now
        val date = if (snoozed && occurrence == next) lastDate else occurrence.localDay(zone).toString()
        return copy(enabled = days != 0, lastDate = date).scheduled(now, zone)
    }
}

data class Countdown(
    val id: String = UUID.randomUUID().toString(),
    val duration: Long, val label: String = "",
    val end: Long = 0, val left: Long = duration, val wallEnd: Long = 0
) : java.io.Serializable {
    val running get() = end != 0L
    fun remaining(now: Long = android.os.SystemClock.elapsedRealtime()) =
        if (running) (end - now).coerceAtLeast(0) else left
    fun runFor(ms: Long, elapsed: Long, wall: Long) =
        copy(end = elapsed + ms, wallEnd = wall + ms, left = ms)
    fun edited(ms: Long?, name: String, elapsed: Long, wall: Long): Countdown {
        val renamed = copy(label = name)
        return when {
            ms == null -> renamed
            running -> renamed.runFor(ms, elapsed, wall)
            left == duration || left == 0L -> renamed.copy(duration = ms, left = ms)
            else -> renamed.copy(left = ms)
        }
    }
    fun extended() = if (running) copy(end = end + 60000, wallEnd = wallEnd + 60000, left = left + 60000)
        else copy(left = left + 60000)
    fun restored(reboot: Boolean, elapsed: Long, wall: Long) = when {
        !running -> this
        reboot -> copy(end = elapsed + (wallEnd - wall).coerceIn(0L, left))
        else -> copy(wallEnd = wall + end - elapsed)
    }
}
