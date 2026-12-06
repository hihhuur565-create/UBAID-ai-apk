package com.example.device

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import kotlin.math.roundToInt

class DeviceController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private var torchEnabled = false

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val activeNet = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(activeNet)
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobileActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val wifiEnabled = try {
            wifiManager?.isWifiEnabled ?: wifiConnected
        } catch (_: Exception) {
            wifiConnected
        }

        val btEnabled = try {
            bluetoothManager?.adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }

        val dndGranted = notificationManager.isNotificationPolicyAccessGranted
        val dndOn = notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL

        val rawBrightness = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }
        val brightnessPct = ((rawBrightness / 255f) * 100f).roundToInt().coerceIn(0, 100)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.totalBytes.toDouble()
        val freeBytes = stat.availableBytes.toDouble()
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0.0)
        val gb = 1024.0 * 1024.0 * 1024.0

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            wifiEnabled = wifiEnabled,
            wifiConnected = wifiConnected,
            mobileDataActive = mobileActive,
            bluetoothEnabled = btEnabled,
            dndEnabled = dndOn,
            dndAccessGranted = dndGranted,
            writeSettingsGranted = Settings.System.canWrite(context),
            notificationAccessGranted = isNotificationListenerEnabled(),
            recordAudioGranted = hasPermission(Manifest.permission.RECORD_AUDIO),
            readContactsGranted = hasPermission(Manifest.permission.READ_CONTACTS),
            mediaVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC),
            maxMediaVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
            ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            maxRingVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1),
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM),
            maxAlarmVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1),
            brightnessPercent = brightnessPct,
            flashlightOn = torchEnabled,
            storageUsedGb = (usedBytes / gb).toFloat(),
            storageTotalGb = (totalBytes / gb).toFloat(),
            storageFreeGb = (freeBytes / gb).toFloat()
        )
    }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val flat = ComponentName(context, RaahbarNotificationListener::class.java).flattenToString()
        return enabled.split(':').any { it.equals(flat, ignoreCase = true) }
    }

    fun getLaunchableApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isBlank()) return@mapNotNull null
                val isSystem = (info.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                InstalledAppInfo(label, pkg, isSystem)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
    }

    fun findMatchingApp(query: String): InstalledAppInfo? {
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return null
        val apps = getLaunchableApps()
        return apps.firstOrNull { it.packageName.equals(clean, ignoreCase = true) }
            ?: apps.firstOrNull { it.appName.equals(clean, ignoreCase = true) }
            ?: apps.firstOrNull { it.appName.lowercase().contains(clean) }
            ?: apps.firstOrNull { clean.contains(it.appName.lowercase()) }
    }

    fun launchApp(queryOrPackage: String): ActionExecutionResult {
        val match = findMatchingApp(queryOrPackage)
        val pkg = match?.packageName ?: queryOrPackage.trim()
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            ActionExecutionResult(
                actionName = "Open App",
                succeeded = true,
                message = "${match?.appName ?: pkg} khol diya gaya hai."
            )
        } else {
            ActionExecutionResult(
                actionName = "Open App",
                succeeded = false,
                message = "'$queryOrPackage' app is device par install nahi mili."
            )
        }
    }

    fun openAppSettings(queryOrPackage: String): ActionExecutionResult {
        val match = findMatchingApp(queryOrPackage)
        val pkg = match?.packageName ?: context.packageName
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", pkg, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(
            intent = intent,
            actionName = "App Settings",
            successMsg = "${match?.appName ?: "App"} ki settings khol di gayi hain."
        )
    }

    fun setVolumePercent(streamType: Int, percent: Int): ActionExecutionResult {
        val clamped = percent.coerceIn(0, 100)
        val maxVol = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val target = ((clamped / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        return try {
            audioManager.setStreamVolume(streamType, target, AudioManager.FLAG_SHOW_UI)
            val label = when (streamType) {
                AudioManager.STREAM_RING -> "Ring"
                AudioManager.STREAM_ALARM -> "Alarm"
                else -> "Media"
            }
            ActionExecutionResult("Volume Control", true, "$label volume $clamped% par set kar diya gaya hai.")
        } catch (e: SecurityException) {
            openSystemSettings(Settings.ACTION_SOUND_SETTINGS, "Sound Settings")
        }
    }

    fun toggleMute(mute: Boolean): ActionExecutionResult {
        return try {
            val direction = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            ActionExecutionResult(
                "Mute Audio",
                true,
                if (mute) "Media audio mute kar diya gaya hai." else "Media audio unmute kar diya gaya hai."
            )
        } catch (e: Exception) {
            ActionExecutionResult("Mute Audio", false, e.localizedMessage ?: "Audio mute nahi ho saka.")
        }
    }

    fun setBrightnessPercent(percent: Int): ActionExecutionResult {
        val clamped = percent.coerceIn(5, 100)
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return ActionExecutionResult(
                actionName = "Brightness",
                succeeded = false,
                message = "Brightness badalne ke liye 'Modify system settings' ki ijazat zaroori hai — settings page khol diya hai."
            )
        }
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val value = ((clamped / 100f) * 255f).roundToInt().coerceIn(10, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            ActionExecutionResult("Brightness", true, "Screen brightness $clamped% par set ho gayi hai.")
        } catch (e: Exception) {
            ActionExecutionResult("Brightness", false, e.localizedMessage ?: "Brightness set nahi ho saki.")
        }
    }

    fun setDoNotDisturb(enable: Boolean): ActionExecutionResult {
        if (!notificationManager.isNotificationPolicyAccessGranted) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return ActionExecutionResult(
                actionName = "Do Not Disturb",
                succeeded = false,
                message = "Do Not Disturb control ke liye DND Access ijazat dein — settings khol di gayi hain."
            )
        }
        return try {
            val filter = if (enable) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            notificationManager.setInterruptionFilter(filter)
            ActionExecutionResult(
                "Do Not Disturb",
                true,
                if (enable) "Do Not Disturb ON kar diya gaya hai." else "Do Not Disturb OFF kar diya gaya hai."
            )
        } catch (e: Exception) {
            ActionExecutionResult("Do Not Disturb", false, e.localizedMessage ?: "DND tabdeel nahi ho saka.")
        }
    }

    fun toggleFlashlight(enable: Boolean? = null): ActionExecutionResult {
        val targetState = enable ?: !torchEnabled
        return try {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                ActionExecutionResult(
                    "Flashlight",
                    false,
                    "Is device par flashlight hardware maujood nahi hai."
                )
            } else {
                cameraManager.setTorchMode(cameraId, targetState)
                torchEnabled = targetState
                ActionExecutionResult(
                    "Flashlight",
                    true,
                    if (targetState) "Flashlight ON kar di gayi hai." else "Flashlight OFF kar di gayi hai."
                )
            }
        } catch (e: Exception) {
            ActionExecutionResult("Flashlight", false, "Flashlight control available nahi: ${e.localizedMessage ?: "error"}")
        }
    }

    fun openWifiPanel(): ActionExecutionResult {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        return runIntent(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "Wi-Fi Panel",
            "Wi-Fi control panel khol diya gaya hai — aap yahan se Wi-Fi ON/OFF ya network badal sakte hain."
        )
    }

    fun openInternetDataPanel(): ActionExecutionResult {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        }
        return runIntent(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "Mobile Data & Internet",
            "Internet aur Mobile Data settings panel khol diya gaya hai."
        )
    }

    fun openBluetoothSettings(): ActionExecutionResult =
        openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth Settings")

    fun openBatterySettings(): ActionExecutionResult =
        openSystemSettings(Intent.ACTION_POWER_USAGE_SUMMARY, "Battery & Power Settings")
            .let { result ->
                if (result.succeeded) result else openSystemSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery Saver")
            }

    fun openDisplaySettings(): ActionExecutionResult =
        openSystemSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display Settings")

    fun openStorageSettings(): ActionExecutionResult =
        openSystemSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage Settings")

    fun openNotificationListenerSettings(): ActionExecutionResult =
        openSystemSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "Notification Access")

    fun openSystemSettings(action: String = Settings.ACTION_SETTINGS, label: String = "Android Settings"): ActionExecutionResult {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runIntent(intent, label, "$label khol di gayi hain.")
    }

    fun searchContacts(query: String): List<ContactEntry> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val results = mutableListOf<ContactEntry>()
        val clean = query.trim()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = if (clean.isNotBlank()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
        } else null
        val selectionArgs = if (clean.isNotBlank()) arrayOf("%$clean%", "%$clean%") else null

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext() && results.size < 40) {
                val id = cursor.getString(idIdx).orEmpty()
                val name = cursor.getString(nameIdx).orEmpty()
                val num = cursor.getString(numIdx).orEmpty()
                if (name.isNotBlank() && num.isNotBlank()) {
                    results.add(ContactEntry(id, name, num))
                }
            }
        }
        return results.distinctBy { it.phoneNumber.replace(" ", "") }
    }

    fun resolveContactNumber(nameOrNumber: String): String {
        val trimmed = nameOrNumber.trim()
        if (trimmed.any { it.isDigit() } && trimmed.count { it.isDigit() } >= 4) {
            return trimmed
        }
        return searchContacts(trimmed).firstOrNull()?.phoneNumber ?: trimmed
    }

    fun openDialer(target: String): ActionExecutionResult {
        val resolved = resolveContactNumber(target)
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(resolved)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(intent, "Phone Dialer", "$resolved ke liye phone dialer khol diya gaya hai.")
    }

    fun openSmsComposer(target: String, message: String): ActionExecutionResult {
        val resolved = resolveContactNumber(target)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(resolved)}")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(intent, "SMS Draft", "$resolved ke liye SMS draft tayyar kar diya gaya hai.")
    }

    fun openWhatsApp(target: String, message: String): ActionExecutionResult {
        val resolved = resolveContactNumber(target)
        val digitsOnly = resolved.filter { it.isDigit() || it == '+' }.removePrefix("+")
        val intent = if (digitsOnly.length >= 7) {
            val encodedText = URLEncoder.encode(message, "UTF-8")
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digitsOnly?text=$encodedText")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage("com.whatsapp")
                putExtra(Intent.EXTRA_TEXT, message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runIntent(intent, "WhatsApp", "WhatsApp message tayyar karke khol diya gaya hai.")
    }

    fun openEmailComposer(to: String, subject: String, body: String): ActionExecutionResult {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(to)}")).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(intent, "Email Composer", "Email composer khol diya gaya hai.")
    }

    fun openAddContact(): ActionExecutionResult {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(intent, "Add Contact", "Naya contact add karne ki screen khol di gayi hai.")
    }

    fun listTreeFiles(treeUri: Uri, searchQuery: String = ""): List<ManagedFileEntry> {
        val results = mutableListOf<ManagedFileEntry>()
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val cDocId = cursor.getString(idIdx).orEmpty()
                    val name = cursor.getString(nameIdx).orEmpty()
                    val mime = cursor.getString(mimeIdx).orEmpty()
                    val size = if (cursor.isNull(sizeIdx)) 0L else cursor.getLong(sizeIdx)
                    val mod = if (cursor.isNull(modIdx)) 0L else cursor.getLong(modIdx)
                    if (searchQuery.isBlank() || name.contains(searchQuery, ignoreCase = true)) {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cDocId)
                        results.add(
                            ManagedFileEntry(
                                documentId = cDocId,
                                name = name,
                                mimeType = mime,
                                sizeBytes = size,
                                lastModified = mod,
                                uri = fileUri,
                                isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                            )
                        )
                    }
                }
            }
            results.sortedWith(compareByDescending<ManagedFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun renameTreeFile(fileUri: Uri, newName: String): ActionExecutionResult {
        return try {
            val renamed = DocumentsContract.renameDocument(context.contentResolver, fileUri, newName.trim())
            if (renamed != null) {
                ActionExecutionResult("Rename File", true, "File ka naam '$newName' rakh diya gaya hai.")
            } else {
                ActionExecutionResult("Rename File", false, "File rename nahi ho saki.")
            }
        } catch (e: Exception) {
            ActionExecutionResult("Rename File", false, e.localizedMessage ?: "Rename error.")
        }
    }

    fun createTreeFolder(treeUri: Uri, folderName: String): ActionExecutionResult {
        return try {
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folderName.trim()
            )
            if (created != null) {
                ActionExecutionResult("Create Folder", true, "'$folderName' folder bana diya gaya hai.")
            } else {
                ActionExecutionResult("Create Folder", false, "Folder nahi ban saka.")
            }
        } catch (e: Exception) {
            ActionExecutionResult("Create Folder", false, e.localizedMessage ?: "Folder error.")
        }
    }

    fun deleteTreeFile(fileUri: Uri): ActionExecutionResult {
        return try {
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, fileUri)
            if (deleted) {
                ActionExecutionResult("Delete File", true, "File delete kar di gayi hai.")
            } else {
                ActionExecutionResult("Delete File", false, "File delete nahi ho saki.")
            }
        } catch (e: Exception) {
            ActionExecutionResult("Delete File", false, e.localizedMessage ?: "Delete error.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formattedTime = String.format("%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return runIntent(intent, "Set Alarm", "$formattedTime ka alarm Clock app mein set karne ke liye khol diya hai.")
    }

    fun setTimer(seconds: Int, label: String): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runIntent(intent, "Set Timer", "${seconds}s ka timer Clock app mein khol diya hai.")
    }

    private fun runIntent(intent: Intent, actionName: String, successMsg: String): ActionExecutionResult {
        return try {
            context.startActivity(intent)
            ActionExecutionResult(actionName, true, successMsg)
        } catch (e: Exception) {
            ActionExecutionResult(
                actionName,
                false,
                "$actionName kholne ke liye koi compatible app nahi mili (${e.localizedMessage ?: "unavailable"})."
            )
        }
    }
}
