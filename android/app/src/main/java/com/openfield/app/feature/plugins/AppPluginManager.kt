package com.openfield.app.feature.plugins

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder
import java.util.UUID

data class AppPlugin(
    val id: String,
    val name: String,
    val description: String,
    val examplePrompt: String,
    val packageNames: List<String> = emptyList(),
    val isEnabled: Boolean = true,
    val isInstalledOnDevice: Boolean = true
)

data class PendingPluginAction(
    val id: String = UUID.randomUUID().toString(),
    val pluginId: String,
    val pluginName: String,
    val title: String,
    val summary: String,
    val intent: Intent? = null,
    val localTaskTitle: String? = null,
    val localTaskNotes: String? = null
)

/**
 * Local Android app plugin & tool-calling bridge.
 * All external app actions are staged as [PendingPluginAction] for explicit user confirmation
 * and executed strictly via local Android Intents (zero cloud APIs).
 */
class AppPluginManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE)

    companion object {
        const val PLUGIN_WHATSAPP = "whatsapp"
        const val PLUGIN_EMAIL = "email"
        const val PLUGIN_SMS = "sms"
        const val PLUGIN_CALENDAR = "calendar"
        const val PLUGIN_CLOCK = "clock"
        const val PLUGIN_BROWSER = "browser"
        const val PLUGIN_CRUX_TASKS = "crux_tasks"
        const val PLUGIN_PHONE = "phone"
        const val PLUGIN_MAPS = "maps"
        const val PLUGIN_YOUTUBE = "youtube"
        const val PLUGIN_TELEGRAM = "telegram"
        const val PLUGIN_SETTINGS = "settings"
        private const val PREF_PREFIX = "pref_plugin_enabled_"
    }

    private data class PluginSpec(
        val id: String,
        val name: String,
        val description: String,
        val examplePrompt: String,
        val packageNames: List<String>
    )

    private val specs = listOf(
        PluginSpec(
            id = PLUGIN_WHATSAPP,
            name = "WhatsApp",
            description = "Draft and open WhatsApp messages from Chat or Tasks.",
            examplePrompt = "Send message to +919876543210 on WhatsApp saying Hello!",
            packageNames = listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        PluginSpec(
            id = PLUGIN_EMAIL,
            name = "Email / Gmail",
            description = "Compose emails with recipient, subject, and body.",
            examplePrompt = "Send email to team@example.com about Project Update",
            packageNames = listOf("com.google.android.gm")
        ),
        PluginSpec(
            id = PLUGIN_SMS,
            name = "Messages (SMS)",
            description = "Draft SMS text messages in your default messaging app.",
            examplePrompt = "Send SMS to 9876543210 saying Running 10 mins late",
            packageNames = listOf("com.google.android.apps.messaging")
        ),
        PluginSpec(
            id = PLUGIN_CALENDAR,
            name = "Calendar",
            description = "Create calendar events and reminders.",
            examplePrompt = "Create calendar event Team Sync tomorrow",
            packageNames = listOf("com.google.android.calendar")
        ),
        PluginSpec(
            id = PLUGIN_CLOCK,
            name = "Clock & Alarms",
            description = "Set device alarms and countdown timers.",
            examplePrompt = "Set alarm for 7:30 AM labeled Morning Walk",
            packageNames = listOf("com.google.android.deskclock")
        ),
        PluginSpec(
            id = PLUGIN_BROWSER,
            name = "Web Browser",
            description = "Open links or web searches when online.",
            examplePrompt = "Search web for Android LiteRT-LM docs",
            packageNames = listOf("com.android.chrome")
        ),
        PluginSpec(
            id = PLUGIN_PHONE,
            name = "Phone Dialer",
            description = "Open the phone dialer with a number ready to call.",
            examplePrompt = "Call +919876543210",
            packageNames = listOf("com.google.android.dialer")
        ),
        PluginSpec(
            id = PLUGIN_MAPS,
            name = "Google Maps",
            description = "Search places or directions in Maps.",
            examplePrompt = "Open Chennai Central in Maps",
            packageNames = listOf("com.google.android.apps.maps")
        ),
        PluginSpec(
            id = PLUGIN_YOUTUBE,
            name = "YouTube",
            description = "Search or open videos on YouTube.",
            examplePrompt = "Search YouTube for lo-fi coding beats",
            packageNames = listOf("com.google.android.youtube")
        ),
        PluginSpec(
            id = PLUGIN_TELEGRAM,
            name = "Telegram",
            description = "Share or draft messages in Telegram.",
            examplePrompt = "Send Telegram message Hello from CRUX",
            packageNames = listOf("org.telegram.messenger")
        ),
        PluginSpec(
            id = PLUGIN_SETTINGS,
            name = "Device Settings",
            description = "Open Wi-Fi, Bluetooth, or Android System Settings.",
            examplePrompt = "Open Wi-Fi settings",
            packageNames = listOf("com.android.settings")
        ),
        PluginSpec(
            id = PLUGIN_CRUX_TASKS,
            name = "CRUX Local Tasks",
            description = "Create and manage local CRUX tasks directly from Chat.",
            examplePrompt = "Add task Buy groceries and milk",
            packageNames = emptyList()
        )
    )

    private val _plugins = MutableStateFlow(loadPlugins())
    val plugins: StateFlow<List<AppPlugin>> = _plugins.asStateFlow()

    private val _pendingAction = MutableStateFlow<PendingPluginAction?>(null)
    val pendingAction: StateFlow<PendingPluginAction?> = _pendingAction.asStateFlow()

    val mobileTools: CruxMobileTools = CruxMobileTools(this)

    private fun isAnyPackageInstalled(packageNames: List<String>): Boolean {
        if (packageNames.isEmpty()) return true
        val pm = context.packageManager
        return packageNames.any { pkg ->
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun loadPlugins(): List<AppPlugin> {
        return specs.map { spec ->
            AppPlugin(
                id = spec.id,
                name = spec.name,
                description = spec.description,
                examplePrompt = spec.examplePrompt,
                packageNames = spec.packageNames,
                isEnabled = prefs.getBoolean("$PREF_PREFIX${spec.id}", true),
                isInstalledOnDevice = isAnyPackageInstalled(spec.packageNames)
            )
        }
    }

    fun refreshPlugins() {
        _plugins.value = loadPlugins()
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        prefs.edit().putBoolean("$PREF_PREFIX$pluginId", enabled).apply()
        _plugins.value = _plugins.value.map {
            if (it.id == pluginId) it.copy(isEnabled = enabled) else it
        }
    }

    fun isPluginEnabled(pluginId: String): Boolean =
        _plugins.value.firstOrNull { it.id == pluginId }?.isEnabled == true

    fun dismissPendingAction() {
        _pendingAction.value = null
    }

    fun executePendingAction(onCreateLocalTask: ((String, String) -> Unit)? = null): Result<String> {
        val action = _pendingAction.value ?: return Result.failure(IllegalStateException("No pending action"))
        _pendingAction.value = null

        if (action.pluginId == PLUGIN_CRUX_TASKS && !action.localTaskTitle.isNullOrBlank()) {
            onCreateLocalTask?.invoke(action.localTaskTitle, action.localTaskNotes.orEmpty())
            return Result.success("Added task: ${action.localTaskTitle}")
        }

        val intent = action.intent ?: return Result.failure(IllegalStateException("No intent configured"))
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Result.success("Opened ${action.pluginName}")
        } catch (e: Throwable) {
            Result.failure(IllegalStateException("Could not open ${action.pluginName}: ${e.message}"))
        }
    }

    fun stageWhatsappMessage(recipient: String, message: String): String {
        if (!isPluginEnabled(PLUGIN_WHATSAPP)) return "WhatsApp plugin is disabled in Plugins."
        val cleanMsg = message.trim()
        val digits = recipient.filter { it.isDigit() || it == '+' }.trim()
        val installedPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            isAnyPackageInstalled(listOf(pkg))
        }
        val intent = if (digits.length >= 7) {
            val encoded = URLEncoder.encode(cleanMsg, "UTF-8")
            val phone = digits.removePrefix("+")
            Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=$encoded")).apply {
                if (installedPkg != null) setPackage(installedPkg)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, cleanMsg)
                if (installedPkg != null) setPackage(installedPkg)
            }
        }
        val targetLabel = if (recipient.isBlank()) "WhatsApp contact" else recipient.trim()
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_WHATSAPP,
            pluginName = "WhatsApp",
            title = "Send WhatsApp Message",
            summary = "To: $targetLabel\nMessage: $cleanMsg",
            intent = intent
        )
        return "Staged WhatsApp message to $targetLabel. User will confirm in the app card."
    }

    fun stageSmsMessage(recipient: String, message: String): String {
        if (!isPluginEnabled(PLUGIN_SMS)) return "SMS plugin is disabled in Plugins."
        val cleanRecipient = recipient.trim()
        val cleanMsg = message.trim()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(cleanRecipient)}")).apply {
            putExtra("sms_body", cleanMsg)
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_SMS,
            pluginName = "Messages (SMS)",
            title = "Send SMS",
            summary = "To: ${cleanRecipient.ifBlank { "Choose contact" }}\nMessage: $cleanMsg",
            intent = intent
        )
        return "Staged SMS draft. User will confirm in the app card."
    }

    fun stageEmail(to: String, subject: String, body: String): String {
        if (!isPluginEnabled(PLUGIN_EMAIL)) return "Email plugin is disabled in Plugins."
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(to.trim())}")).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject.trim())
            putExtra(Intent.EXTRA_TEXT, body.trim())
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_EMAIL,
            pluginName = "Email",
            title = "Compose Email",
            summary = "To: ${to.ifBlank { "Choose recipient" }}\nSubject: $subject\n${body.take(120)}",
            intent = intent
        )
        return "Staged email draft. User will confirm in the app card."
    }

    fun stageCalendarEvent(title: String, details: String): String {
        if (!isPluginEnabled(PLUGIN_CALENDAR)) return "Calendar plugin is disabled in Plugins."
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.trim())
            if (details.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, details.trim())
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_CALENDAR,
            pluginName = "Calendar",
            title = "Create Calendar Event",
            summary = title.trim() + if (details.isNotBlank()) "\n$details" else "",
            intent = intent
        )
        return "Staged calendar event '$title'. User will confirm in the app card."
    }

    fun stageAlarm(hour: Int, minute: Int, label: String): String {
        if (!isPluginEnabled(PLUGIN_CLOCK)) return "Clock plugin is disabled in Plugins."
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
        }
        val formatted = String.format("%02d:%02d", h, m)
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_CLOCK,
            pluginName = "Clock & Alarms",
            title = "Set Alarm ($formatted)",
            summary = if (label.isNotBlank()) "Alarm at $formatted · $label" else "Alarm at $formatted",
            intent = intent
        )
        return "Staged alarm for $formatted. User will confirm in the app card."
    }

    fun stageBrowserAction(queryOrUrl: String): String {
        if (!isPluginEnabled(PLUGIN_BROWSER)) return "Browser plugin is disabled in Plugins."
        val trimmed = queryOrUrl.trim()
        val uri = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            Uri.parse(trimmed)
        } else {
            Uri.parse("https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}")
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_BROWSER,
            pluginName = "Web Browser",
            title = "Open in Browser",
            summary = trimmed,
            intent = Intent(Intent.ACTION_VIEW, uri)
        )
        return "Staged browser action for '$trimmed'."
    }

    fun stageLocalTask(title: String, notes: String): String {
        if (!isPluginEnabled(PLUGIN_CRUX_TASKS)) return "CRUX Local Tasks plugin is disabled in Plugins."
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_CRUX_TASKS,
            pluginName = "CRUX Tasks",
            title = "Add CRUX Task",
            summary = title.trim() + if (notes.isNotBlank()) "\n$notes" else "",
            localTaskTitle = title.trim(),
            localTaskNotes = notes.trim()
        )
        return "Staged local CRUX task '$title'."
    }

    fun stagePhoneCall(phoneNumber: String): String {
        if (!isPluginEnabled(PLUGIN_PHONE)) return "Phone plugin is disabled in Plugins."
        val clean = phoneNumber.filter { it.isDigit() || it == '+' }.trim()
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_PHONE,
            pluginName = "Phone Dialer",
            title = "Dial Number",
            summary = "Number: ${clean.ifBlank { "Open dialer" }}",
            intent = intent
        )
        return "Staged phone dialer for $clean."
    }

    fun stageMapsSearch(query: String): String {
        if (!isPluginEnabled(PLUGIN_MAPS)) return "Maps plugin is disabled in Plugins."
        val clean = query.trim()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${URLEncoder.encode(clean, "UTF-8")}"))
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_MAPS,
            pluginName = "Google Maps",
            title = "Open in Maps",
            summary = "Location: $clean",
            intent = intent
        )
        return "Staged Maps search for '$clean'."
    }

    fun stageYoutubeSearch(query: String): String {
        if (!isPluginEnabled(PLUGIN_YOUTUBE)) return "YouTube plugin is disabled in Plugins."
        val clean = query.trim()
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=${URLEncoder.encode(clean, "UTF-8")}")
        )
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_YOUTUBE,
            pluginName = "YouTube",
            title = "Search YouTube",
            summary = "Query: $clean",
            intent = intent
        )
        return "Staged YouTube search for '$clean'."
    }

    fun stageTelegramMessage(message: String): String {
        if (!isPluginEnabled(PLUGIN_TELEGRAM)) return "Telegram plugin is disabled in Plugins."
        val clean = message.trim()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, clean)
            if (isAnyPackageInstalled(listOf("org.telegram.messenger"))) {
                setPackage("org.telegram.messenger")
            }
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_TELEGRAM,
            pluginName = "Telegram",
            title = "Send via Telegram",
            summary = clean,
            intent = intent
        )
        return "Staged Telegram message."
    }

    fun stageDeviceSettings(section: String): String {
        if (!isPluginEnabled(PLUGIN_SETTINGS)) return "Device Settings plugin is disabled in Plugins."
        val lower = section.lowercase()
        val action = when {
            lower.contains("wifi") || lower.contains("wi-fi") -> android.provider.Settings.ACTION_WIFI_SETTINGS
            lower.contains("bluetooth") -> android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
            lower.contains("display") -> android.provider.Settings.ACTION_DISPLAY_SETTINGS
            else -> android.provider.Settings.ACTION_SETTINGS
        }
        _pendingAction.value = PendingPluginAction(
            pluginId = PLUGIN_SETTINGS,
            pluginName = "Device Settings",
            title = "Open Settings",
            summary = "Section: ${section.ifBlank { "Main Settings" }}",
            intent = Intent(action)
        )
        return "Staged Android Settings ($section)."
    }

    /**
     * Stages a plugin action from natural-language chat prompts when a user explicitly asks
     * to interact with a connected app (e.g. WhatsApp, Email, Calendar, Alarm, SMS, Tasks).
     * Returns a short status note if an action was staged, or null otherwise.
     */
    fun tryStageActionFromPrompt(prompt: String): String? {
        val text = prompt.trim()
        val lower = text.lowercase()

        // WhatsApp: "send message to X on whatsapp saying Y" / "whatsapp X: Y"
        if (lower.contains("whatsapp") && isPluginEnabled(PLUGIN_WHATSAPP)) {
            val msgMatch = Regex("(?:saying|that|:)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
                ?: Regex("on\\s+whatsapp\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
            val toMatch = Regex("(?:to)\\s+([+@\\w\\s.-]{2,30}?)(?:\\s+(?:on whatsapp|saying|that|:)|$)", RegexOption.IGNORE_CASE).find(text)
            val recipient = toMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val message = msgMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } ?: text
            stageWhatsappMessage(recipient, message)
            return "Prepared a WhatsApp message card below — tap **Confirm & Open** to send it in WhatsApp."
        }

        // SMS
        if ((lower.contains("send sms") || lower.contains("text message to")) && isPluginEnabled(PLUGIN_SMS)) {
            val msgMatch = Regex("(?:saying|message|:)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
            val toMatch = Regex("(?:to)\\s+([+\\d\\w\\s.-]{2,25}?)(?:\\s+(?:saying|message|:)|$)", RegexOption.IGNORE_CASE).find(text)
            val recipient = toMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val message = msgMatch?.groupValues?.getOrNull(1)?.trim() ?: text
            stageSmsMessage(recipient, message)
            return "Prepared an SMS draft card below — tap **Confirm & Open** to review in Messages."
        }

        // Email
        if ((lower.contains("send email") || lower.contains("compose email") || lower.contains("mail to")) && isPluginEnabled(PLUGIN_EMAIL)) {
            val emailMatch = Regex("[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}").find(text)
            val to = emailMatch?.value.orEmpty()
            val subjectMatch = Regex("(?:about|subject)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)
            val subject = subjectMatch?.groupValues?.getOrNull(1)?.trim() ?: "Message from CRUX"
            stageEmail(to, subject, text)
            return "Prepared an Email draft card below — tap **Confirm & Open** to open your mail app."
        }

        // Alarm
        if ((lower.contains("set alarm") || lower.contains("set an alarm")) && isPluginEnabled(PLUGIN_CLOCK)) {
            val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE).find(text)
            if (timeMatch != null) {
                var hour = timeMatch.groupValues[1].toIntOrNull() ?: 7
                val min = timeMatch.groupValues[2].toIntOrNull() ?: 0
                val ampm = timeMatch.groupValues[3].lowercase()
                if (ampm == "pm" && hour < 12) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                val labelMatch = Regex("(?:for|labeled|called)\\s+([\\w\\s]{2,40})$", RegexOption.IGNORE_CASE).find(text)
                stageAlarm(hour, min, labelMatch?.groupValues?.getOrNull(1).orEmpty())
                return "Prepared an Alarm card below — tap **Confirm & Open** to set it in Clock."
            }
        }

        // Calendar
        if ((lower.contains("calendar event") || lower.contains("schedule meeting") || lower.contains("add to calendar")) && isPluginEnabled(PLUGIN_CALENDAR)) {
            val title = text
                .replace(Regex("^(create|add|schedule)\\s+(a\\s+)?(calendar event|meeting|to calendar)\\s*", RegexOption.IGNORE_CASE), "")
                .ifBlank { "CRUX Event" }
            stageCalendarEvent(title, "")
            return "Prepared a Calendar event card below — tap **Confirm & Open** to save it."
        }

        // CRUX Local Task
        if ((lower.startsWith("add task ") || lower.startsWith("create task ")) && isPluginEnabled(PLUGIN_CRUX_TASKS)) {
            val title = text.replace(Regex("^(add|create)\\s+task\\s+", RegexOption.IGNORE_CASE), "").trim()
            if (title.isNotBlank()) {
                stageLocalTask(title, "")
                return "Prepared a CRUX Task card below — tap **Confirm & Open** to save it."
            }
        }

        // Phone Call
        if ((lower.startsWith("call ") || lower.contains("dial ")) && isPluginEnabled(PLUGIN_PHONE)) {
            val number = text.replace(Regex("^(call|dial)\\s+", RegexOption.IGNORE_CASE), "").trim()
            if (number.isNotBlank()) {
                stagePhoneCall(number)
                return "Prepared a Phone Dialer card below — tap **Confirm & Open** to dial."
            }
        }

        // Google Maps
        if ((lower.contains("maps") || lower.startsWith("navigate to ") || lower.startsWith("directions to ")) && isPluginEnabled(PLUGIN_MAPS)) {
            val query = text.replace(Regex("^(open|search|navigate to|directions to)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+in\\s+maps$", RegexOption.IGNORE_CASE), "").trim()
            if (query.isNotBlank()) {
                stageMapsSearch(query)
                return "Prepared a Google Maps card below — tap **Confirm & Open** to view."
            }
        }

        // YouTube
        if (lower.contains("youtube") && isPluginEnabled(PLUGIN_YOUTUBE)) {
            val query = text.replace(Regex("^(open|search)\\s+youtube(\\s+for)?\\s*", RegexOption.IGNORE_CASE), "").trim()
            if (query.isNotBlank()) {
                stageYoutubeSearch(query)
                return "Prepared a YouTube card below — tap **Confirm & Open** to search."
            }
        }

        // Telegram
        if (lower.contains("telegram") && isPluginEnabled(PLUGIN_TELEGRAM)) {
            val msg = text.replace(Regex("^(send\\s+)?telegram(\\s+message)?\\s*", RegexOption.IGNORE_CASE), "").trim()
            stageTelegramMessage(msg.ifBlank { text })
            return "Prepared a Telegram card below — tap **Confirm & Open** to send."
        }

        // Device Settings
        if ((lower.contains("wifi settings") || lower.contains("wi-fi settings") || lower.contains("bluetooth settings") || lower.startsWith("open settings")) && isPluginEnabled(PLUGIN_SETTINGS)) {
            stageDeviceSettings(text)
            return "Prepared a Device Settings card below — tap **Confirm & Open** to open."
        }

        return null
    }
}

/**
 * LiteRT-LM ToolSet exposed to FunctionGemma 270M when tool calling is enabled.
 */
class CruxMobileTools(private val manager: AppPluginManager) : ToolSet {

    @Tool(description = "Draft and open a WhatsApp message to a recipient phone number or contact name")
    fun sendWhatsappMessage(
        @ToolParam(description = "Recipient phone number or contact name") recipient: String,
        @ToolParam(description = "The message text to send") message: String
    ): String = manager.stageWhatsappMessage(recipient, message)

    @Tool(description = "Draft an SMS text message to a phone number or contact")
    fun sendSmsMessage(
        @ToolParam(description = "Recipient phone number") recipient: String,
        @ToolParam(description = "SMS message text") message: String
    ): String = manager.stageSmsMessage(recipient, message)

    @Tool(description = "Compose an email with recipient, subject, and body")
    fun sendEmail(
        @ToolParam(description = "Recipient email address") to: String,
        @ToolParam(description = "Email subject") subject: String,
        @ToolParam(description = "Email body text") body: String
    ): String = manager.stageEmail(to, subject, body)

    @Tool(description = "Create a calendar event")
    fun createCalendarEvent(
        @ToolParam(description = "Event title") title: String,
        @ToolParam(description = "Optional event notes or description") details: String
    ): String = manager.stageCalendarEvent(title, details)

    @Tool(description = "Set an alarm on the device clock")
    fun setAlarm(
        @ToolParam(description = "Hour in 24-hour format (0-23)") hour: Int,
        @ToolParam(description = "Minute (0-59)") minute: Int,
        @ToolParam(description = "Alarm label") label: String
    ): String = manager.stageAlarm(hour, minute, label)

    @Tool(description = "Add a local task to CRUX Tasks")
    fun createTask(
        @ToolParam(description = "Task title") title: String,
        @ToolParam(description = "Optional task notes") notes: String
    ): String = manager.stageLocalTask(title, notes)

    @Tool(description = "Open a URL or web search in the device browser")
    fun openBrowser(
        @ToolParam(description = "URL or search query") queryOrUrl: String
    ): String = manager.stageBrowserAction(queryOrUrl)

    @Tool(description = "Open the phone dialer with a phone number")
    fun makePhoneCall(
        @ToolParam(description = "Phone number to dial") phoneNumber: String
    ): String = manager.stagePhoneCall(phoneNumber)

    @Tool(description = "Search for a location or directions in Google Maps")
    fun openMaps(
        @ToolParam(description = "Place name or address") query: String
    ): String = manager.stageMapsSearch(query)

    @Tool(description = "Search for videos on YouTube")
    fun searchYoutube(
        @ToolParam(description = "Video search query") query: String
    ): String = manager.stageYoutubeSearch(query)

    @Tool(description = "Draft a message in Telegram")
    fun sendTelegramMessage(
        @ToolParam(description = "Message text") message: String
    ): String = manager.stageTelegramMessage(message)

    @Tool(description = "Open Android device settings such as Wi-Fi or Bluetooth")
    fun openDeviceSettings(
        @ToolParam(description = "Settings section like wifi, bluetooth, display, or main") section: String
    ): String = manager.stageDeviceSettings(section)
}
