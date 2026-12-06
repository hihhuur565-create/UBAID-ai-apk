package com.example.device

import android.net.Uri

data class DeviceTelemetry(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val wifiEnabled: Boolean = false,
    val wifiConnected: Boolean = false,
    val mobileDataActive: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val dndEnabled: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val writeSettingsGranted: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val recordAudioGranted: Boolean = false,
    val readContactsGranted: Boolean = false,
    val mediaVolume: Int = 5,
    val maxMediaVolume: Int = 15,
    val ringVolume: Int = 5,
    val maxRingVolume: Int = 7,
    val alarmVolume: Int = 5,
    val maxAlarmVolume: Int = 7,
    val brightnessPercent: Int = 60,
    val flashlightOn: Boolean = false,
    val storageUsedGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val storageFreeGb: Float = 0f
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String,
    val isSystemApp: Boolean
)

data class ContactEntry(
    val id: String,
    val name: String,
    val phoneNumber: String
)

data class ManagedFileEntry(
    val documentId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val uri: Uri,
    val isDirectory: Boolean
)

data class ActionExecutionResult(
    val actionName: String,
    val succeeded: Boolean,
    val message: String
)
