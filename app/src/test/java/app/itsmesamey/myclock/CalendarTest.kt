package app.itsmesamey.myclock

import android.database.MatrixCursor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalendarTest {
    @Test fun absentCalendarIsNotTrusted() {
        assertFalse(RuntimeEnvironment.getApplication().trustedCalendar())
    }

    @Test fun trimsEndedEventsAndShowsThreeIncludingOngoing() {
        val cursor = MatrixCursor(arrayOf("title", "id", "reminder", "end", "start", "color"))
        for (i in 0..4) cursor.addRow(arrayOf<Any>("Event $i", "id$i", 15, 100L + i * 10, 80L + i * 10, 0))
        val events = cursor.use { it.upcomingEntries(100L) }
        assertEquals(listOf("id1", "id2", "id3"), events.map { it.id })
        assertEquals("Event 1", events.first().title)
        assertEquals(90L, events.first().start)
        assertEquals("15 min before", events.first().reminderText())
        val open = events.first().intent()
        assertEquals("app.itsmesamey.mycal.MainActivity", open.component?.className)
        assertEquals("id1", open.getStringExtra("eventId"))
        assertEquals(90L,open.getLongExtra("occurrenceStart",-1))
    }

    @Test fun reminderLabelsDistinguishSilentFromAtStart() {
        fun label(minutes: Int) = CalendarEntry("id", "Appointment", 0, 1, minutes).reminderText()
        assertEquals("No reminder", label(-1))
        assertEquals("At start", label(0))
        assertEquals("1h before", label(60))
        assertEquals("1d before", label(1440))
    }
}
