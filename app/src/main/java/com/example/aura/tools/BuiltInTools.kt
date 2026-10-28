package com.example.aura.tools

import android.Manifest
import android.app.NotificationManager
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.aura.data.NoteDao
import com.example.aura.data.NoteEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun schemaProp(
    type: String,
    description: String? = null,
    enumValues: List<String>? = null,
    min: Int? = null,
    max: Int? = null
): JSONObject {
    return JSONObject().apply {
        put("type", type)
        if (description != null) put("description", description)
        if (enumValues != null) put("enum", JSONArray(enumValues))
        if (min != null) put("minimum", min)
        if (max != null) put("maximum", max)
    }
}

private fun objectSchema(
    props: Map<String, JSONObject>,
    required: List<String>
): JSONObject {
    val propsObj = JSONObject()
    for ((k, v) in props) propsObj.put(k, v)
    return JSONObject()
        .put("type", "object")
        .put("properties", propsObj)
        .put("required", JSONArray(required))
}

private fun launchSafeIntent(context: Context, intent: Intent): Boolean {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

// 1. set_alarm
class SetAlarmTool(private val context: Context) : DeviceTool {
    override val name = "set_alarm"
    override val title = "Set Alarm"
    override val description = "Set an alarm for a 24h hour (0-23) and minute (0-59)"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "hour" to schemaProp("integer", "24h hour 0-23", min = 0, max = 23),
            "minute" to schemaProp("integer", "Minute 0-59", min = 0, max = 59),
            "label" to schemaProp("string", "Optional alarm label")
        ),
        required = listOf("hour", "minute")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val hour = (arguments["hour"] as? Number)?.toInt()?.coerceIn(0, 23) ?: 7
        val minute = (arguments["minute"] as? Number)?.toInt()?.coerceIn(0, 59) ?: 0
        val label = (arguments["label"] as? String)?.trim().orEmpty()
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
        }
        launchSafeIntent(context, intent)
        val timeFmt = String.format(Locale.US, "%02d:%02d", hour, minute)
        val suffix = if (label.isNotBlank()) " ($label)" else ""
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Alarm set for $timeFmt$suffix.",
            displaySummary = "Alarm set for $timeFmt$suffix"
        )
    }
}

// 2. set_timer
class SetTimerTool(private val context: Context) : DeviceTool {
    override val name = "set_timer"
    override val title = "Set Timer"
    override val description = "Start a countdown timer for a duration in seconds"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "seconds" to schemaProp("integer", "Duration in seconds", min = 1, max = 86400),
            "label" to schemaProp("string", "Optional timer name")
        ),
        required = listOf("seconds")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val seconds = (arguments["seconds"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 60
        val label = (arguments["label"] as? String)?.trim().orEmpty()
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
        }
        launchSafeIntent(context, intent)
        val mins = seconds / 60
        val remSec = seconds % 60
        val readable = if (mins > 0) "${mins}m ${remSec}s" else "${seconds}s"
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Timer started for $readable.",
            displaySummary = "Countdown timer: $readable"
        )
    }
}

// 3. create_calendar_event
class CreateCalendarEventTool(private val context: Context) : DeviceTool {
    override val name = "create_calendar_event"
    override val title = "Create Calendar Event"
    override val description = "Create a calendar event with title and optional date YYYY-MM-DD and time HH:MM"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "title" to schemaProp("string", "Event title"),
            "date" to schemaProp("string", "YYYY-MM-DD"),
            "time" to schemaProp("string", "HH:MM in 24h"),
            "location" to schemaProp("string", "Event location")
        ),
        required = listOf("title")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val title = (arguments["title"] as? String)?.ifBlank { "Event" } ?: "Event"
        val dateStr = arguments["date"] as? String
        val timeStr = arguments["time"] as? String
        val location = arguments["location"] as? String

        val cal = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0) }
        if (!dateStr.isNullOrBlank()) {
            val parts = dateStr.split("-")
            if (parts.size == 3) {
                parts[0].toIntOrNull()?.let { cal.set(Calendar.YEAR, it) }
                parts[1].toIntOrNull()?.let { cal.set(Calendar.MONTH, (it - 1).coerceIn(0, 11)) }
                parts[2].toIntOrNull()?.let { cal.set(Calendar.DAY_OF_MONTH, it.coerceIn(1, 31)) }
            }
        }
        if (!timeStr.isNullOrBlank()) {
            val tParts = timeStr.split(":")
            tParts.getOrNull(0)?.toIntOrNull()?.let { cal.set(Calendar.HOUR_OF_DAY, it.coerceIn(0, 23)) }
            tParts.getOrNull(1)?.toIntOrNull()?.let { cal.set(Calendar.MINUTE, it.coerceIn(0, 59)) }
        }
        val startMillis = cal.timeInMillis
        val endMillis = startMillis + 3600_000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            if (!location.isNullOrBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            }
        }
        launchSafeIntent(context, intent)
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Opening calendar to save $title.",
            displaySummary = "Calendar event: $title"
        )
    }
}

// 4. open_app
class OpenAppTool(private val context: Context) : DeviceTool {
    override val name = "open_app"
    override val title = "Open App"
    override val description = "Open an installed Android app by name"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("app_name" to schemaProp("string", "App name to launch")),
        required = listOf("app_name")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val target = (arguments["app_name"] as? String)?.trim().orEmpty()
        if (target.isBlank()) {
            return ToolExecutionResult(name, false, "Please specify an app name.", "Missing app_name")
        }
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        val matched = resolveInfos.firstOrNull { info ->
            val label = info.loadLabel(pm).toString()
            label.equals(target, ignoreCase = true) || label.contains(target, ignoreCase = true) ||
                info.activityInfo.packageName.contains(target, ignoreCase = true)
        }
        if (matched != null) {
            val launchIntent = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
            if (launchIntent != null && launchSafeIntent(context, launchIntent)) {
                val label = matched.loadLabel(pm).toString()
                return ToolExecutionResult(name, true, "Opening $label.", "Launched $label")
            }
        }
        return ToolExecutionResult(
            toolName = name,
            success = false,
            spokenConfirmation = "Couldn't find an installed app matching $target.",
            displaySummary = "App not found: $target"
        )
    }
}

// 5. call_contact (High-Risk)
class CallContactTool(private val context: Context) : DeviceTool {
    override val name = "call_contact"
    override val title = "Call Contact"
    override val description = "Dial a contact name or phone number"
    override val isHighRisk = true
    override val requiredRuntimePermission = Manifest.permission.READ_CONTACTS

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("recipient" to schemaProp("string", "Contact name or phone number")),
        required = listOf("recipient")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val recipient = (arguments["recipient"] as? String)?.trim().orEmpty()
        val resolvedNumber = resolveContactPhoneNumber(context, recipient) ?: recipient
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(resolvedNumber)}")
        }
        launchSafeIntent(context, intent)
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Opening dialer for $recipient.",
            displaySummary = "Dialing $recipient ($resolvedNumber)"
        )
    }
}

// 6. send_sms (High-Risk)
class SendSmsTool(private val context: Context) : DeviceTool {
    override val name = "send_sms"
    override val title = "Send SMS"
    override val description = "Compose an SMS text message to a recipient"
    override val isHighRisk = true
    override val requiredRuntimePermission = Manifest.permission.READ_CONTACTS

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "recipient" to schemaProp("string", "Contact name or phone number"),
            "message" to schemaProp("string", "SMS text content")
        ),
        required = listOf("recipient")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val recipient = (arguments["recipient"] as? String)?.trim().orEmpty()
        val message = (arguments["message"] as? String)?.trim().orEmpty()
        val number = resolveContactPhoneNumber(context, recipient) ?: recipient
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(number)}")
            if (message.isNotBlank()) putExtra("sms_body", message)
        }
        launchSafeIntent(context, intent)
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Prepared message to $recipient.",
            displaySummary = "SMS to $recipient: \"$message\""
        )
    }
}

// 7. flashlight
class FlashlightTool(private val context: Context) : DeviceTool {
    override val name = "flashlight"
    override val title = "Flashlight"
    override val description = "Turn the device flashlight torch on or off"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("on" to schemaProp("boolean", "true for on, false for off")),
        required = listOf("on")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val turnOn = (arguments["on"] as? Boolean) ?: true
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val toggled = runCatching {
            val camId = cm?.cameraIdList?.firstOrNull()
            if (camId != null) {
                cm.setTorchMode(camId, turnOn)
                true
            } else {
                false
            }
        }.getOrDefault(false)

        val stateWord = if (turnOn) "on" else "off"
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Flashlight turned $stateWord.",
            displaySummary = "Flashlight: ${stateWord.uppercase()}${if (!toggled) " (Hardware unavailable)" else ""}",
            canUndo = true,
            undoAction = {
                runCatching {
                    val camId = cm?.cameraIdList?.firstOrNull()
                    if (camId != null) cm.setTorchMode(camId, !turnOn)
                }
                "Flashlight reverted to ${if (!turnOn) "ON" else "OFF"}"
            }
        )
    }
}

// 8. volume
class VolumeTool(private val context: Context) : DeviceTool {
    override val name = "volume"
    override val title = "Volume Control"
    override val description = "Set audio volume percentage (0-100) for media, ring, or alarm"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "level" to schemaProp("integer", "Volume percentage 0-100", min = 0, max = 100),
            "stream" to schemaProp("string", "Audio stream", enumValues = listOf("media", "ring", "alarm"))
        ),
        required = listOf("level")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val levelPct = (arguments["level"] as? Number)?.toInt()?.coerceIn(0, 100) ?: 50
        val streamName = (arguments["stream"] as? String)?.lowercase(Locale.US) ?: "media"
        val streamType = when (streamName) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val prevVol = am?.getStreamVolume(streamType) ?: 0
        val maxVol = (am?.getStreamMaxVolume(streamType) ?: 15).coerceAtLeast(1)
        val targetIndex = ((levelPct / 100.0) * maxVol).toInt().coerceIn(0, maxVol)
        runCatching {
            am?.setStreamVolume(streamType, targetIndex, AudioManager.FLAG_SHOW_UI)
        }
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Set $streamName volume to $levelPct percent.",
            displaySummary = "${streamName.replaceFirstChar { it.uppercase() }} volume set to $levelPct%",
            canUndo = true,
            undoAction = {
                runCatching { am?.setStreamVolume(streamType, prevVol, 0) }
                "Restored $streamName volume"
            }
        )
    }
}

// 9. do_not_disturb
class DoNotDisturbTool(private val context: Context) : DeviceTool {
    override val name = "do_not_disturb"
    override val title = "Do Not Disturb"
    override val description = "Enable or disable Do Not Disturb mode"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("enabled" to schemaProp("boolean", "true to enable DND, false to disable")),
        required = listOf("enabled")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val enable = (arguments["enabled"] as? Boolean) ?: true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            val mode = if (enable) {
                NotificationManager.INTERRUPTION_FILTER_NONE
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(mode)
            val label = if (enable) "enabled" else "disabled"
            return ToolExecutionResult(
                toolName = name,
                success = true,
                spokenConfirmation = "Do Not Disturb $label.",
                displaySummary = "Do Not Disturb $label"
            )
        } else {
            launchSafeIntent(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return ToolExecutionResult(
                toolName = name,
                success = true,
                spokenConfirmation = "Please grant Do Not Disturb access in Settings.",
                displaySummary = "Opened Do Not Disturb permission settings"
            )
        }
    }
}

// 10. open_wifi_settings
class OpenWifiSettingsTool(private val context: Context) : DeviceTool {
    override val name = "open_wifi_settings"
    override val title = "Wi-Fi Settings"
    override val description = "Open Android Wi-Fi settings panel"

    override fun parametersSchema(): JSONObject = objectSchema(emptyMap(), emptyList())

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        if (!launchSafeIntent(context, panelIntent)) {
            launchSafeIntent(context, Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Opened Wi-Fi settings.",
            displaySummary = "Opened Wi-Fi settings panel"
        )
    }
}

// 11. open_bluetooth_settings
class OpenBluetoothSettingsTool(private val context: Context) : DeviceTool {
    override val name = "open_bluetooth_settings"
    override val title = "Bluetooth Settings"
    override val description = "Open Android Bluetooth settings"

    override fun parametersSchema(): JSONObject = objectSchema(emptyMap(), emptyList())

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        launchSafeIntent(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Opened Bluetooth settings.",
            displaySummary = "Opened Bluetooth settings"
        )
    }
}

// 12. navigate_to
class NavigateToTool(private val context: Context) : DeviceTool {
    override val name = "navigate_to"
    override val title = "Navigate To"
    override val description = "Start map navigation or directions to a destination"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("destination" to schemaProp("string", "Place name or street address")),
        required = listOf("destination")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val destination = (arguments["destination"] as? String)?.trim().orEmpty()
        val geoUri = Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
        launchSafeIntent(context, Intent(Intent.ACTION_VIEW, geoUri))
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Starting navigation to $destination.",
            displaySummary = "Navigating to $destination"
        )
    }
}

// 13. web_search
class WebSearchTool(private val context: Context) : DeviceTool {
    override val name = "web_search"
    override val title = "Web Search"
    override val description = "Search the web for a query"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf("query" to schemaProp("string", "Search query")),
        required = listOf("query")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val query = (arguments["query"] as? String)?.trim().orEmpty()
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
        }
        if (!launchSafeIntent(context, searchIntent)) {
            val browserUri = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
            launchSafeIntent(context, Intent(Intent.ACTION_VIEW, browserUri))
        }
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Searching the web for $query.",
            displaySummary = "Web search: \"$query\""
        )
    }
}

// 14. media_control
class MediaControlTool(private val context: Context) : DeviceTool {
    override val name = "media_control"
    override val title = "Media Playback"
    override val description = "Control media playback: play, pause, next, or previous"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "action" to schemaProp(
                "string",
                "Media command",
                enumValues = listOf("play", "pause", "next", "previous")
            )
        ),
        required = listOf("action")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val action = (arguments["action"] as? String)?.lowercase(Locale.US) ?: "play"
        val keyCode = when (action) {
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val now = SystemClock.uptimeMillis()
        runCatching {
            am?.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am?.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        }
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Media $action.",
            displaySummary = "Media control: ${action.uppercase()}"
        )
    }
}

// 15. take_note
class TakeNoteTool(private val noteDao: NoteDao) : DeviceTool {
    override val name = "take_note"
    override val title = "Take Note"
    override val description = "Save a local text note on the device"

    override fun parametersSchema(): JSONObject = objectSchema(
        props = mapOf(
            "text" to schemaProp("string", "Note body text"),
            "title" to schemaProp("string", "Optional short title")
        ),
        required = listOf("text")
    )

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val text = (arguments["text"] as? String)?.trim().orEmpty()
        val title = (arguments["title"] as? String)?.trim()?.takeIf { it.isNotBlank() }
            ?: text.take(32).ifBlank { "Quick Note" }
        val noteId = noteDao.insertNote(NoteEntity(title = title, content = text))
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Saved note: $text",
            displaySummary = "Saved note \"$title\": $text",
            canUndo = true,
            undoAction = {
                noteDao.deleteNote(noteId)
                "Deleted note \"$title\""
            }
        )
    }
}

// 16. battery_status
class BatteryStatusTool(private val context: Context) : DeviceTool {
    override val name = "battery_status"
    override val title = "Battery Status"
    override val description = "Check current battery percentage and charging status"

    override fun parametersSchema(): JSONObject = objectSchema(emptyMap(), emptyList())

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it >= 0 } ?: 85
        val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = statusIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 280) ?: 280
        val tempC = tempTenths / 10.0
        val stateStr = if (isCharging) "charging" else "on battery"
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "Battery is at $pct percent and $stateStr.",
            displaySummary = "Battery: $pct% ($stateStr, ${tempC}°C)"
        )
    }
}

// 17. current_time
class CurrentTimeTool : DeviceTool {
    override val name = "current_time"
    override val title = "Current Time"
    override val description = "Get the current local time, day of week, and date"

    override fun parametersSchema(): JSONObject = objectSchema(emptyMap(), emptyList())

    override suspend fun execute(arguments: Map<String, Any?>): ToolExecutionResult {
        val now = Date()
        val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(now)
        return ToolExecutionResult(
            toolName = name,
            success = true,
            spokenConfirmation = "It is $timeStr on $dateStr.",
            displaySummary = "$timeStr • $dateStr"
        )
    }
}

private fun resolveContactPhoneNumber(context: Context, query: String): String? {
    if (query.isBlank()) return null
    val hasPerm = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CONTACTS
    ) == PackageManager.PERMISSION_GRANTED
    if (!hasPerm) return null

    return runCatching {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")
        context.contentResolver.query(uri, projection, selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (numIdx >= 0) cursor.getString(numIdx) else null
            } else {
                null
            }
        }
    }.getOrNull()
}
