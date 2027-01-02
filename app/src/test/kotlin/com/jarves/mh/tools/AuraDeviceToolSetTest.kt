package com.jarves.mh.tools

import com.jarves.mh.data.AuraNotesStore
import com.jarves.mh.model.DeviceActionType
import com.jarves.mh.model.LocalNoteItem
import com.jarves.mh.model.PendingDeviceAction
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraDeviceToolSetTest {

    private class FakeNotesStore : AuraNotesStore {
        val items = mutableListOf<LocalNoteItem>()

        override fun listNotes(query: String, onlyOpenTasks: Boolean): List<LocalNoteItem> {
            return items.filter { n ->
                (!onlyOpenTasks || (n.isTask && !n.completed)) &&
                    (query.isBlank() || n.title.contains(query, true) || n.body.contains(query, true))
            }
        }

        override fun upsertNote(note: LocalNoteItem) {
            items.removeAll { it.id == note.id }
            items.add(0, note)
        }

        override fun completeTaskByIdOrTitle(idOrTitle: String): LocalNoteItem? {
            val found = items.firstOrNull { it.isTask && !it.completed && (it.id == idOrTitle || it.title.contains(idOrTitle, true)) }
                ?: return null
            val done = found.copy(completed = true)
            upsertNote(done)
            return done
        }

        override fun toggleNoteCompleted(noteId: String) {
            items.firstOrNull { it.id == noteId }?.let { upsertNote(it.copy(completed = !it.completed)) }
        }

        override fun deleteNote(noteId: String) {
            items.removeAll { it.id == noteId }
        }
    }

    private val fixedClock = {
        ZonedDateTime.of(2027, 1, 2, 16, 30, 0, 0, ZoneId.of("Asia/Kolkata"))
    }

    @Test
    fun savesListsAndCompletesLocalTasks() {
        val store = FakeNotesStore()
        val tools = AuraDeviceToolSet(store, fixedClock)

        assertTrue(tools.save_note("Revise Real Analysis", "Cauchy theorems", isTask = true).contains("Saved task"))
        assertTrue(tools.consumeNotesMutated())
        assertFalse(tools.consumeNotesMutated())

        val listed = tools.list_notes(onlyOpenTasks = true)
        assertTrue(listed.contains("[todo] Revise Real Analysis"))

        val doneMsg = tools.complete_task("Real Analysis")
        assertTrue(doneMsg.contains("Marked task done"))
        assertTrue(tools.list_notes(onlyOpenTasks = true).contains("No matching"))
    }

    @Test
    fun validatesAlarmTimerCalendarAndDraftActions() {
        val tools = AuraDeviceToolSet(FakeNotesStore(), fixedClock)

        assertTrue(tools.set_alarm(25, 0).contains("Invalid"))
        assertTrue(tools.set_timer(0).contains("Invalid"))
        assertTrue(tools.add_calendar_event("Lab", "bad-date").contains("Invalid"))
        assertTrue(tools.drainActions().isEmpty())

        tools.set_alarm(6, 30, "Morning Study")
        tools.set_timer(1500, "Pomodoro")
        tools.add_calendar_event("Physics Lab", "2027-01-03T10:00", 90, "Bring record file")
        tools.draft_message("Running 10 mins late!", "Anupam")

        val actions = tools.drainActions()
        assertEquals(4, actions.size)
        assertEquals(DeviceActionType.SET_ALARM, actions[0].type)
        assertEquals("Alarm · 6:30 AM", actions[0].subtitle)
        assertEquals(DeviceActionType.SET_TIMER, actions[1].type)
        assertEquals(1500, actions[1].seconds)
        assertEquals(DeviceActionType.ADD_CALENDAR_EVENT, actions[2].type)
        assertNotNull(actions[2].startMillis)
        assertEquals(DeviceActionType.DRAFT_MESSAGE, actions[3].type)
        assertEquals("Anupam", actions[3].recipientHint)

        // Round-trip JSON persistence for AuraDatabase v2
        val encoded = PendingDeviceAction.encodeList(actions)
        val decoded = PendingDeviceAction.decodeList(encoded)
        assertEquals(actions.size, decoded.size)
        assertEquals(actions[0].hour, decoded[0].hour)
        assertEquals(actions[2].startMillis, decoded[2].startMillis)
        assertEquals(actions[3].textPayload, decoded[3].textPayload)
    }

    @Test
    fun detectsFallbackQuickActionsAndInstantMath() {
        val timer = AuraDeviceToolSet.detectFallbackAction("set a 25 min timer for study")
        assertNotNull(timer)
        assertEquals(DeviceActionType.SET_TIMER, timer!!.type)
        assertEquals(1500, timer.seconds)

        val alarm = AuraDeviceToolSet.detectFallbackAction("wake me up at 6:30 am")
        assertNotNull(alarm)
        assertEquals(DeviceActionType.SET_ALARM, alarm!!.type)
        assertEquals(6, alarm.hour)
        assertEquals(30, alarm.minute)

        assertNull(AuraDeviceToolSet.detectFallbackAction("tell me a joke"))
        assertEquals("(485 * 1.18) + 50 = **622.3**", AuraDeviceToolSet.tryInstantMath("= (485 * 1.18) + 50"))
        assertEquals("sqrt(144) = **12**", AuraDeviceToolSet.tryInstantMath("calc sqrt(144)"))
    }

    @Test
    fun formatsCurrentTimeFromClock() {
        val tools = AuraDeviceToolSet(FakeNotesStore(), fixedClock)
        val nowStr = tools.get_current_time()
        assertTrue(nowStr.contains("2027-01-02"))
        assertTrue(nowStr.contains("16:30"))
    }
}
