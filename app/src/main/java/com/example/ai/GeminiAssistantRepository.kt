package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AssistantLanguage
import com.example.data.ReminderEntity
import com.example.device.DeviceTelemetry
import com.example.device.InstalledAppInfo
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAssistantRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiAssistantRepository {

    private val actionItemSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = ActionType.entries.map { it.wireName },
                description = "Android automation action type to execute"
            ),
            "target" to Schema.string(
                description = "App name, contact name/number, email recipient, or stream ('media'|'ring'|'alarm'). Empty if unused."
            ),
            "value" to Schema.string(
                description = "Message body, percentage (0-100), 'on'/'off', search query, reminder title, or HH:MM alarm time."
            ),
            "extra" to Schema.string(
                description = "Optional extra data: email subject, reminder timeLabel, or timer seconds."
            ),
            "requiresConfirmation" to Schema.boolean(
                description = "True for sensitive communication (WhatsApp, SMS, Call, Email) or file deletion/renaming."
            ),
            "summary" to Schema.string(
                description = "Short human-readable summary of this step in the user's language."
            )
        ),
        optionalProperties = listOf("target", "value", "extra")
    )

    private val assistantPlanSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Helpful, concise response in the user's preferred language (Roman Urdu by default)."
            ),
            "detectedLanguage" to Schema.enumeration(
                values = listOf("roman_urdu", "urdu", "english"),
                description = "Language detected in the user's request"
            ),
            "actions" to Schema.array(
                items = actionItemSchema,
                description = "Ordered list of Android automation actions to run (empty or NONE if pure Q&A/translation)"
            ),
            "securityNotice" to Schema.string(
                description = "Privacy or confirmation notice if sensitive info/OTP/messaging is involved",
                nullable = true
            ),
            "fallbackSteps" to Schema.string(
                description = "Clear manual Android steps when direct OS control is restricted (e.g. force-close app, hotspot, Wi-Fi toggle)",
                nullable = true
            )
        ),
        optionalProperties = listOf("securityNotice", "fallbackSteps")
    )

    private val systemPromptContent: Content = content {
        text(
            """
            You are Raahbar AI, a personal Android mobile assistant, device controller, and smartphone automation agent.
            CORE RULES:
            1. Respond in simple Roman Urdu by default unless the user writes in English or Urdu script or explicitly sets another preferred language.
            2. Understand Roman Urdu, Urdu script (اردو), English, and mixed code-switching effortlessly.
            3. Break multi-step commands into ordered actions in `actions`.
            4. SECURITY & PRIVACY (STRICT):
               - NEVER reveal, share, or help extract passwords, PINs, OTPs, CVVs, or banking secrets. If asked, refuse politely in `replyText` and explain in `securityNotice`.
               - ALWAYS set `requiresConfirmation = true` on OPEN_WHATSAPP, DRAFT_SMS, DIAL_CALL, and COMPOSE_EMAIL so the user confirms before sending or calling.
            5. ANDROID EXECUTION REALISM:
               - For volume (`SET_VOLUME`), put stream (`media`, `ring`, or `alarm`) in `target` and integer percentage `0`..`100` in `value`.
               - For brightness (`SET_BRIGHTNESS`), put integer `5`..`100` in `value`.
               - For `MUTE_AUDIO`, `TOGGLE_DND`, `TOGGLE_FLASHLIGHT`, put `"on"` or `"off"` in `value`.
               - For `SET_ALARM`, put `"HH:MM"` (24-hour) in `value` and alarm label in `target`.
               - For `SET_TIMER`, put total seconds as integer string in `value` and timer label in `target`.
               - For `ADD_REMINDER`, put reminder title in `value` and time/day description in `extra`.
               - For `OPEN_WHATSAPP`, `DRAFT_SMS`, `DIAL_CALL`, put recipient name or phone number in `target` and message text in `value`.
               - For `COMPOSE_EMAIL`, put recipient email in `target`, body in `value`, and subject in `extra`.
               - For `CLOSE_APP_GUIDE`: Android does not allow apps to silently kill other apps; explain in `fallbackSteps` how to swipe from Recents or use App Settings, and include `OPEN_APP_SETTINGS` if helpful.
               - For Wi-Fi / Mobile Data / Hotspot: Android 10+ requires the system panel (`OPEN_WIFI_PANEL` / `OPEN_INTERNET_PANEL`); explain clearly if direct toggle is restricted.
               - For Q&A, general help, or language translation, answer fully in `replyText` with `actions` = `[]`.
            """.trimIndent()
        )
    }

    private fun createStructuredModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPromptContent,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = assistantPlanSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createVisionModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text("You are Raahbar AI, a helpful personal mobile assistant. Respond in simple Roman Urdu by default unless asked in English or Urdu.")
            },
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryStructuredModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackStructuredModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val primaryVisionModel by lazy {
        createVisionModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackVisionModel by lazy {
        createVisionModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planCommand(
        userCommand: String,
        preferredLanguage: AssistantLanguage,
        telemetry: DeviceTelemetry,
        installedApps: List<InstalledAppInfo>,
        reminders: List<ReminderEntity>,
        recentHistory: List<ChatMessage>
    ): AssistantPlan {
        val appsSample = installedApps.take(45).joinToString(", ") { it.appName }
        val pendingReminders = reminders.filterNot { it.isCompleted }.take(10)
            .joinToString("; ") { "${it.title} (${it.timeLabel})" }
        val conversationContext = recentHistory.takeLast(6)
            .joinToString("\n") { msg ->
                val role = if (msg.isUser) "User" else "Assistant"
                "$role: ${msg.text.take(200)}"
            }

        val prompt = buildString {
            appendLine("Preferred default reply language: ${preferredLanguage.displayLabel} (${preferredLanguage.code})")
            appendLine(
                "Device state: Battery=${telemetry.batteryPercent}% (charging=${telemetry.isCharging}), " +
                    "WiFiConnected=${telemetry.wifiConnected}, MobileData=${telemetry.mobileDataActive}, " +
                    "Bluetooth=${telemetry.bluetoothEnabled}, DND=${telemetry.dndEnabled} (dndAccess=${telemetry.dndAccessGranted}), " +
                    "MediaVol=${telemetry.mediaVolume}/${telemetry.maxMediaVolume}, " +
                    "Brightness=${telemetry.brightnessPercent}% (writeSettings=${telemetry.writeSettingsGranted}), " +
                    "NotificationAccess=${telemetry.notificationAccessGranted}, " +
                    "StorageFree=${String.format("%.1f", telemetry.storageFreeGb)}GB/${String.format("%.1f", telemetry.storageTotalGb)}GB"
            )
            if (appsSample.isNotBlank()) {
                appendLine("Installed launchable apps (partial): $appsSample")
            }
            if (pendingReminders.isNotBlank()) {
                appendLine("Active schedule/reminders: $pendingReminders")
            }
            if (conversationContext.isNotBlank()) {
                appendLine("Recent conversation:")
                appendLine(conversationContext)
            }
            appendLine("Current user command: $userCommand")
        }

        val rawJson = runWithFallback(primaryStructuredModel, fallbackStructuredModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI model ne khali jawab bheja. Dobara koshish karein.")
        }

        return parsePlanJson(rawJson)
    }

    suspend fun analyzeImageWithPrompt(
        bitmap: Bitmap,
        userPrompt: String,
        preferredLanguage: AssistantLanguage
    ): String {
        val contentPrompt = content {
            image(bitmap)
            text(
                "Preferred language: ${preferredLanguage.displayLabel}. " +
                    "User request about this image: $userPrompt"
            )
        }
        val reply = runWithFallback(primaryVisionModel, fallbackVisionModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(contentPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return reply.ifBlank { "Tasveer ka tajziya khali raha, dobara koshish karein." }
    }

    private fun parsePlanJson(jsonString: String): AssistantPlan {
        val root = JSONObject(jsonString)
        val replyText = root.optString("replyText").ifBlank { "Samajh gaya." }
        val detectedLang = root.optString("detectedLanguage", "roman_urdu")
        val securityNotice = root.optString("securityNotice").takeIf { it.isNotBlank() && it != "null" }
        val fallbackSteps = root.optString("fallbackSteps").takeIf { it.isNotBlank() && it != "null" }

        val actionsJson = root.optJSONArray("actions")
        val actions = buildList {
            if (actionsJson != null) {
                for (i in 0 until actionsJson.length()) {
                    val item = actionsJson.optJSONObject(i) ?: continue
                    val type = ActionType.fromWire(item.optString("type"))
                    if (type == ActionType.NONE) continue
                    add(
                        PlannedAction(
                            type = type,
                            target = item.optString("target"),
                            value = item.optString("value"),
                            extra = item.optString("extra"),
                            requiresConfirmation = item.optBoolean("requiresConfirmation", false),
                            summary = item.optString("summary")
                        )
                    )
                }
            }
        }

        return AssistantPlan(
            replyText = replyText,
            detectedLanguage = detectedLang,
            actions = actions,
            securityNotice = securityNotice,
            fallbackSteps = fallbackSteps
        )
    }
}
