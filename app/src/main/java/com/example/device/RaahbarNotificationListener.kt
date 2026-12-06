package com.example.device

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CapturedNotification(
    val key: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val body: String,
    val timestamp: Long,
    val isRedacted: Boolean
)

class RaahbarNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || sbn.packageName == packageName) return
        val entry = toCaptured(sbn) ?: return
        _notifications.update { current ->
            (listOf(entry) + current.filterNot { it.key == entry.key }).take(30)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        _notifications.update { current -> current.filterNot { it.key == sbn.key } }
    }

    private fun refreshActiveNotifications() {
        try {
            val active = activeNotifications ?: return
            val items = active
                .filter { it.packageName != packageName }
                .mapNotNull(::toCaptured)
                .sortedByDescending { it.timestamp }
                .take(30)
            _notifications.value = items
        } catch (_: Exception) {
        }
    }

    private fun toCaptured(sbn: StatusBarNotification): CapturedNotification? {
        val extras = sbn.notification?.extras ?: return null
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (rawTitle.isBlank() && rawText.isBlank()) return null

        val combined = "$rawTitle $rawText"
        val containsSecret = SENSITIVE_PATTERN.containsMatchIn(combined)
        val appLabel = try {
            val appInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            sbn.packageName.substringAfterLast('.')
        }

        return CapturedNotification(
            key = sbn.key,
            appName = appLabel,
            packageName = sbn.packageName,
            title = if (containsSecret) "[Protected Notification]" else rawTitle.ifBlank { appLabel },
            body = if (containsSecret) {
                "Security Shield: OTP, PIN, ya password details privacy ki wajah se chupaye gaye hain."
            } else {
                rawText.take(180)
            },
            timestamp = sbn.postTime,
            isRedacted = containsSecret
        )
    }

    companion object {
        private val SENSITIVE_PATTERN = Regex(
            "(?i)\\b(otp|one[- ]?time|pin|passcode|password|cvv|secret|verification code|2fa|auth code)\\b|\\b\\d{4,8}\\b"
        )

        private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
