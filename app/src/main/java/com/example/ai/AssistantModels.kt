package com.example.ai

import com.example.device.ActionExecutionResult

enum class ActionType(val wireName: String) {
    OPEN_APP("OPEN_APP"),
    OPEN_APP_SETTINGS("OPEN_APP_SETTINGS"),
    CLOSE_APP_GUIDE("CLOSE_APP_GUIDE"),
    SEARCH_APPS("SEARCH_APPS"),
    OPEN_WIFI_PANEL("OPEN_WIFI_PANEL"),
    OPEN_BLUETOOTH_SETTINGS("OPEN_BLUETOOTH_SETTINGS"),
    OPEN_INTERNET_PANEL("OPEN_INTERNET_PANEL"),
    OPEN_BATTERY_SETTINGS("OPEN_BATTERY_SETTINGS"),
    OPEN_DISPLAY_SETTINGS("OPEN_DISPLAY_SETTINGS"),
    SET_BRIGHTNESS("SET_BRIGHTNESS"),
    SET_VOLUME("SET_VOLUME"),
    MUTE_AUDIO("MUTE_AUDIO"),
    TOGGLE_DND("TOGGLE_DND"),
    TOGGLE_FLASHLIGHT("TOGGLE_FLASHLIGHT"),
    OPEN_WHATSAPP("OPEN_WHATSAPP"),
    DRAFT_SMS("DRAFT_SMS"),
    DIAL_CALL("DIAL_CALL"),
    SEARCH_CONTACTS("SEARCH_CONTACTS"),
    READ_NOTIFICATIONS("READ_NOTIFICATIONS"),
    COMPOSE_EMAIL("COMPOSE_EMAIL"),
    OPEN_PHOTO_PICKER("OPEN_PHOTO_PICKER"),
    SEARCH_FILES("SEARCH_FILES"),
    OPEN_STORAGE_SETTINGS("OPEN_STORAGE_SETTINGS"),
    SET_ALARM("SET_ALARM"),
    SET_TIMER("SET_TIMER"),
    ADD_REMINDER("ADD_REMINDER"),
    SHOW_SCHEDULE("SHOW_SCHEDULE"),
    NONE("NONE");

    companion object {
        fun fromWire(value: String?): ActionType =
            entries.firstOrNull { it.wireName.equals(value?.trim(), ignoreCase = true) } ?: NONE
    }
}

data class PlannedAction(
    val type: ActionType,
    val target: String = "",
    val value: String = "",
    val extra: String = "",
    val requiresConfirmation: Boolean = false,
    val summary: String = ""
) {
    val isSensitiveCommunicationOrDestructive: Boolean
        get() = requiresConfirmation ||
            type == ActionType.OPEN_WHATSAPP ||
            type == ActionType.DRAFT_SMS ||
            type == ActionType.DIAL_CALL ||
            type == ActionType.COMPOSE_EMAIL
}

data class AssistantPlan(
    val replyText: String,
    val detectedLanguage: String,
    val actions: List<PlannedAction>,
    val securityNotice: String? = null,
    val fallbackSteps: String? = null
)

data class ChatMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val executionResults: List<ActionExecutionResult> = emptyList(),
    val pendingActions: List<PlannedAction> = emptyList(),
    val securityNotice: String? = null,
    val fallbackSteps: String? = null,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

sealed interface AiRunState {
    data object Idle : AiRunState
    data object Thinking : AiRunState
    data class Error(val message: String) : AiRunState
}
