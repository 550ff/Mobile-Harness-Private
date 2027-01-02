package com.jarves.mh.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.jarves.mh.model.DeviceActionType
import com.jarves.mh.model.PendingDeviceAction

/**
 * Safely executes confirmed 1-tap Action Cards via standard Android Intents.
 * Never sends messages blindly or mutates calendar without user confirmation.
 */
object AndroidActionLauncher {

    fun execute(context: Context, action: PendingDeviceAction): Result<String> = runCatching {
        val intent = when (action.type) {
            DeviceActionType.SET_ALARM -> {
                val h = action.hour ?: error("Missing alarm hour")
                val m = action.minute ?: 0
                Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, h)
                    putExtra(AlarmClock.EXTRA_MINUTES, m)
                    putExtra(AlarmClock.EXTRA_MESSAGE, action.title.ifBlank { "Aura Alarm" })
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
            }
            DeviceActionType.SET_TIMER -> {
                val secs = action.seconds ?: error("Missing timer duration")
                Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    putExtra(AlarmClock.EXTRA_MESSAGE, action.title.ifBlank { "Aura Timer" })
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
            }
            DeviceActionType.ADD_CALENDAR_EVENT -> {
                val startMs = action.startMillis ?: System.currentTimeMillis()
                val endMs = action.endMillis ?: (startMs + 60L * 60L * 1000L)
                Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, action.title)
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                    action.textPayload?.takeIf { it.isNotBlank() }?.let {
                        putExtra(CalendarContract.Events.DESCRIPTION, it)
                    }
                }
            }
            DeviceActionType.DRAFT_MESSAGE -> {
                val body = action.textPayload.orEmpty()
                val recipient = action.recipientHint.orEmpty().trim()
                if (recipient.matches(Regex("""^\+?[0-9\s-]{7,18}$"""))) {
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${recipient.replace(" ", "")}")).apply {
                        putExtra("sms_body", body)
                    }
                } else {
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, body)
                        },
                        "Share draft",
                    )
                }
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        when (action.type) {
            DeviceActionType.SET_ALARM -> "Opened Clock to confirm alarm"
            DeviceActionType.SET_TIMER -> "Opened Clock timer"
            DeviceActionType.ADD_CALENDAR_EVENT -> "Opened Calendar event draft"
            DeviceActionType.DRAFT_MESSAGE -> "Opened message draft"
        }
    }
}
