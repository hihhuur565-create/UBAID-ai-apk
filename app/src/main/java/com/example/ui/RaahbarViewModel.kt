package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ActionType
import com.example.ai.AiRunState
import com.example.ai.ChatMessage
import com.example.ai.GeminiAssistantRepository
import com.example.ai.PlannedAction
import com.example.data.AppShortcutEntity
import com.example.data.AssistantDatabase
import com.example.data.AssistantLanguage
import com.example.data.CommandLogEntity
import com.example.data.ReminderEntity
import com.example.data.UserPreferences
import com.example.data.UserPreferencesRepository
import com.example.device.ActionExecutionResult
import com.example.device.CapturedNotification
import com.example.device.ContactEntry
import com.example.device.DeviceController
import com.example.device.DeviceTelemetry
import com.example.device.InstalledAppInfo
import com.example.device.ManagedFileEntry
import com.example.device.RaahbarNotificationListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val TAG = "RaahbarViewModel"

sealed interface AssistantUiEvent {
    data object LaunchPhotoPicker : AssistantUiEvent
    data class NavigateToTab(val route: String) : AssistantUiEvent
    data class ShowSnackbar(val message: String) : AssistantUiEvent
}

class RaahbarViewModel(application: Application) : AndroidViewModel(application), TextToSpeech.OnInitListener {

    private val context = application.applicationContext
    private val controller = DeviceController(context)
    private val database = AssistantDatabase.getInstance(context)
    private val dao = database.assistantDao()
    private val prefsRepo = UserPreferencesRepository(context)
    private val aiRepo = GeminiAssistantRepository()

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPreferences()
    )

    val reminders: StateFlow<List<ReminderEntity>> = dao.getAllReminders().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val commandLogs: StateFlow<List<CommandLogEntity>> = dao.getRecentCommandLogs().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val shortcuts: StateFlow<List<AppShortcutEntity>> = dao.getAllShortcuts().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val notifications: StateFlow<List<CapturedNotification>> = RaahbarNotificationListener.notifications

    private val _telemetry = MutableStateFlow(DeviceTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appSearchQuery = MutableStateFlow("")
    val appSearchQuery: StateFlow<String> = _appSearchQuery.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactEntry>>(emptyList())
    val contacts: StateFlow<List<ContactEntry>> = _contacts.asStateFlow()

    private val _managedFiles = MutableStateFlow<List<ManagedFileEntry>>(emptyList())
    val managedFiles: StateFlow<List<ManagedFileEntry>> = _managedFiles.asStateFlow()

    private val _fileSearchQuery = MutableStateFlow("")
    val fileSearchQuery: StateFlow<String> = _fileSearchQuery.asStateFlow()

    private val _aiRunState = MutableStateFlow<AiRunState>(AiRunState.Idle)
    val aiRunState: StateFlow<AiRunState> = _aiRunState.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                isUser = false,
                text = "Assalam-o-Alaikum! Samajh gaya. Main aapka personal AI mobile assistant hoon — aap Roman Urdu, Urdu, ya English mein voice ya text se phone control kar sakte hain. Main aapke liye kya kar sakta hoon?"
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _events = MutableSharedFlow<AssistantUiEvent>()
    val events: SharedFlow<AssistantUiEvent> = _events.asSharedFlow()

    init {
        tts = TextToSpeech(context, this)
        refreshDeviceState()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.language = Locale("ur", "PK")
        }
    }

    override fun onCleared() {
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }

    fun refreshDeviceState() {
        viewModelScope.launch {
            val currentTelemetry = withContext(Dispatchers.IO) { controller.readTelemetry() }
            _telemetry.value = currentTelemetry
            val apps = withContext(Dispatchers.IO) { controller.getLaunchableApps() }
            _installedApps.value = apps
            if (currentTelemetry.readContactsGranted) {
                _contacts.value = withContext(Dispatchers.IO) { controller.searchContacts("") }
            }
            preferences.value.savedFolderUri?.let { uriStr ->
                refreshManagedFiles(Uri.parse(uriStr))
            }
        }
    }

    fun submitUserCommand(rawInput: String) {
        val command = rawInput.trim()
        if (command.isBlank() || _aiRunState.value is AiRunState.Thinking) return

        _chatMessages.update { it + ChatMessage(isUser = true, text = command) }
        _aiRunState.value = AiRunState.Thinking

        viewModelScope.launch {
            try {
                val currentTelemetry = withContext(Dispatchers.IO) { controller.readTelemetry() }
                _telemetry.value = currentTelemetry
                val apps = _installedApps.value.ifEmpty {
                    withContext(Dispatchers.IO) { controller.getLaunchableApps() }
                }

                val plan = aiRepo.planCommand(
                    userCommand = command,
                    preferredLanguage = preferences.value.language,
                    telemetry = currentTelemetry,
                    installedApps = apps,
                    reminders = reminders.value,
                    recentHistory = _chatMessages.value
                )

                val requireConfirm = preferences.value.confirmSensitiveActions
                val immediateActions = mutableListOf<PlannedAction>()
                val confirmActions = mutableListOf<PlannedAction>()

                plan.actions.forEach { action ->
                    if (requireConfirm && action.isSensitiveCommunicationOrDestructive) {
                        confirmActions.add(action)
                    } else {
                        immediateActions.add(action)
                    }
                }

                val results = mutableListOf<ActionExecutionResult>()
                for (action in immediateActions) {
                    results.add(executePlannedAction(action))
                }

                val assistantMsg = ChatMessage(
                    isUser = false,
                    text = plan.replyText,
                    executionResults = results,
                    pendingActions = confirmActions,
                    securityNotice = plan.securityNotice,
                    fallbackSteps = plan.fallbackSteps
                )
                _chatMessages.update { it + assistantMsg }
                _aiRunState.value = AiRunState.Idle
                refreshDeviceState()

                val summary = (results.map { "${it.actionName}: ${if (it.succeeded) "OK" else "Info"}" } +
                    confirmActions.map { "Pending confirm: ${it.type.wireName}" })
                    .joinToString(" • ")
                    .ifBlank { "AI Reply" }

                dao.insertCommandLog(
                    CommandLogEntity(
                        userCommand = command,
                        assistantReply = plan.replyText,
                        actionSummary = summary,
                        succeeded = results.none { !it.succeeded }
                    )
                )

                speakIfEnabled(plan.replyText)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI command timed out", e)
                val msg = "Request timeout ho gaya. Internet check karke dobara koshish karein."
                _aiRunState.value = AiRunState.Error(msg)
                _chatMessages.update { it + ChatMessage(isUser = false, text = msg, isError = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI command failed", e)
                val msg = e.localizedMessage ?: "AI service se rabta nahi ho saka."
                _aiRunState.value = AiRunState.Error(msg)
                _chatMessages.update {
                    it + ChatMessage(
                        isUser = false,
                        text = "Masla aaya: $msg",
                        isError = true
                    )
                }
            }
        }
    }

    fun confirmPendingActions(messageId: Long) {
        val message = _chatMessages.value.firstOrNull { it.id == messageId } ?: return
        if (message.pendingActions.isEmpty()) return

        viewModelScope.launch {
            val newResults = mutableListOf<ActionExecutionResult>()
            for (action in message.pendingActions) {
                newResults.add(executePlannedAction(action))
            }
            _chatMessages.update { list ->
                list.map { item ->
                    if (item.id == messageId) {
                        item.copy(
                            executionResults = item.executionResults + newResults,
                            pendingActions = emptyList()
                        )
                    } else item
                }
            }
            refreshDeviceState()
        }
    }

    fun rejectPendingActions(messageId: Long) {
        _chatMessages.update { list ->
            list.map { item ->
                if (item.id == messageId) {
                    item.copy(
                        pendingActions = emptyList(),
                        executionResults = item.executionResults + ActionExecutionResult(
                            actionName = "Security Gate",
                            succeeded = false,
                            message = "User ne sensitive action cancel kar diya."
                        )
                    )
                } else item
            }
        }
    }

    fun analyzePickedPhoto(uri: Uri, prompt: String = "Is tasveer ya document ka khulasa karein aur ahem maloomat batayein.") {
        _chatMessages.update { it + ChatMessage(isUser = true, text = "📷 Photo Analyze: $prompt") }
        _aiRunState.value = AiRunState.Thinking
        viewModelScope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(uri) }
                if (bitmap == null) {
                    val err = "Tasveer load nahi ho saki."
                    _aiRunState.value = AiRunState.Error(err)
                    _chatMessages.update { it + ChatMessage(isUser = false, text = err, isError = true) }
                    return@launch
                }
                val answer = aiRepo.analyzeImageWithPrompt(bitmap, prompt, preferences.value.language)
                _chatMessages.update { it + ChatMessage(isUser = false, text = answer) }
                _aiRunState.value = AiRunState.Idle
                speakIfEnabled(answer)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                val msg = e.localizedMessage ?: "Photo analysis nakam rahi."
                _aiRunState.value = AiRunState.Error(msg)
                _chatMessages.update { it + ChatMessage(isUser = false, text = "Error: $msg", isError = true) }
            }
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                decoder.isMutableRequired = false
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1280
        val w = raw.width
        val h = raw.height
        if (w <= maxDim && h <= maxDim) return raw
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        return Bitmap.createScaledBitmap(raw, (w * ratio).toInt(), (h * ratio).toInt(), true)
    }

    private suspend fun executePlannedAction(action: PlannedAction): ActionExecutionResult {
        return when (action.type) {
            ActionType.OPEN_APP -> controller.launchApp(action.target.ifBlank { action.value })
            ActionType.OPEN_APP_SETTINGS -> controller.openAppSettings(action.target.ifBlank { action.value })
            ActionType.CLOSE_APP_GUIDE -> {
                if (action.target.isNotBlank()) {
                    controller.openAppSettings(action.target)
                } else {
                    ActionExecutionResult(
                        "Close App",
                        false,
                        "Android security ki wajah se background apps sirf Recents ya App Info se band ki ja sakti hain."
                    )
                }
            }
            ActionType.SEARCH_APPS -> {
                _appSearchQuery.value = action.value.ifBlank { action.target }
                _events.emit(AssistantUiEvent.NavigateToTab("apps_files"))
                ActionExecutionResult("Search Apps", true, "Apps list '${_appSearchQuery.value}' ke liye filter kar di gayi.")
            }
            ActionType.OPEN_WIFI_PANEL -> controller.openWifiPanel()
            ActionType.OPEN_BLUETOOTH_SETTINGS -> controller.openBluetoothSettings()
            ActionType.OPEN_INTERNET_PANEL -> controller.openInternetDataPanel()
            ActionType.OPEN_BATTERY_SETTINGS -> controller.openBatterySettings()
            ActionType.OPEN_DISPLAY_SETTINGS -> controller.openDisplaySettings()
            ActionType.SET_BRIGHTNESS -> {
                val pct = action.value.filter { it.isDigit() }.toIntOrNull() ?: 60
                controller.setBrightnessPercent(pct)
            }
            ActionType.SET_VOLUME -> {
                val pct = action.value.filter { it.isDigit() }.toIntOrNull() ?: 60
                val stream = when (action.target.lowercase()) {
                    "ring", "ringer", "call" -> AudioManager.STREAM_RING
                    "alarm" -> AudioManager.STREAM_ALARM
                    else -> AudioManager.STREAM_MUSIC
                }
                controller.setVolumePercent(stream, pct)
            }
            ActionType.MUTE_AUDIO -> {
                val mute = !action.value.equals("off", ignoreCase = true)
                controller.toggleMute(mute)
            }
            ActionType.TOGGLE_DND -> {
                val enable = !action.value.equals("off", ignoreCase = true)
                controller.setDoNotDisturb(enable)
            }
            ActionType.TOGGLE_FLASHLIGHT -> {
                val enable = when {
                    action.value.equals("on", ignoreCase = true) -> true
                    action.value.equals("off", ignoreCase = true) -> false
                    else -> null
                }
                controller.toggleFlashlight(enable)
            }
            ActionType.OPEN_WHATSAPP -> controller.openWhatsApp(action.target, action.value)
            ActionType.DRAFT_SMS -> controller.openSmsComposer(action.target, action.value)
            ActionType.DIAL_CALL -> controller.openDialer(action.target)
            ActionType.SEARCH_CONTACTS -> {
                if (controller.hasPermission(android.Manifest.permission.READ_CONTACTS)) {
                    val found = withContext(Dispatchers.IO) {
                        controller.searchContacts(action.target.ifBlank { action.value })
                    }
                    _contacts.value = found
                    ActionExecutionResult("Contacts", true, "${found.size} matching contacts mil gaye.")
                } else {
                    _events.emit(AssistantUiEvent.NavigateToTab("privacy"))
                    ActionExecutionResult("Contacts", false, "Contacts dekhne ke liye READ_CONTACTS permission dein.")
                }
            }
            ActionType.READ_NOTIFICATIONS -> {
                if (controller.isNotificationListenerEnabled()) {
                    val count = notifications.value.size
                    _events.emit(AssistantUiEvent.NavigateToTab("privacy"))
                    ActionExecutionResult("Notifications", true, "$count recent safe notifications maujood hain.")
                } else {
                    controller.openNotificationListenerSettings()
                }
            }
            ActionType.COMPOSE_EMAIL -> controller.openEmailComposer(
                to = action.target,
                subject = action.extra.ifBlank { "Message via Raahbar AI" },
                body = action.value
            )
            ActionType.OPEN_PHOTO_PICKER -> {
                _events.emit(AssistantUiEvent.LaunchPhotoPicker)
                ActionExecutionResult("Photo Picker", true, "Android Photo Picker khol diya gaya hai.")
            }
            ActionType.SEARCH_FILES -> {
                _fileSearchQuery.value = action.value.ifBlank { action.target }
                _events.emit(AssistantUiEvent.NavigateToTab("apps_files"))
                ActionExecutionResult("Search Files", true, "Files tab khol diya gaya hai.")
            }
            ActionType.OPEN_STORAGE_SETTINGS -> controller.openStorageSettings()
            ActionType.SET_ALARM -> {
                val parts = action.value.split(":")
                val hr = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                controller.setAlarm(hr, min, action.target)
            }
            ActionType.SET_TIMER -> {
                val secs = action.value.filter { it.isDigit() }.toIntOrNull()
                    ?: action.extra.filter { it.isDigit() }.toIntOrNull()
                    ?: 60
                controller.setTimer(secs, action.target)
            }
            ActionType.ADD_REMINDER -> {
                val title = action.value.ifBlank { action.summary.ifBlank { "Reminder" } }
                val timeLabel = action.extra.ifBlank { action.target.ifBlank { "Aaj" } }
                dao.insertReminder(ReminderEntity(title = title, timeLabel = timeLabel))
                ActionExecutionResult("Reminder Added", true, "'$title' ($timeLabel) schedule mein save ho gaya.")
            }
            ActionType.SHOW_SCHEDULE -> {
                _events.emit(AssistantUiEvent.NavigateToTab("schedule"))
                ActionExecutionResult("Daily Schedule", true, "Aapka schedule khol diya gaya hai.")
            }
            ActionType.NONE -> ActionExecutionResult("Info", true, "Jawab de diya gaya.")
        }
    }

    fun setMediaVolumePercent(percent: Int) {
        val res = controller.setVolumePercent(AudioManager.STREAM_MUSIC, percent)
        refreshDeviceState()
        emitSnackbarIfFailed(res)
    }

    fun setRingVolumePercent(percent: Int) {
        val res = controller.setVolumePercent(AudioManager.STREAM_RING, percent)
        refreshDeviceState()
        emitSnackbarIfFailed(res)
    }

    fun setBrightnessPercent(percent: Int) {
        val res = controller.setBrightnessPercent(percent)
        refreshDeviceState()
        emitSnackbarIfFailed(res)
    }

    fun toggleFlashlight() {
        val res = controller.toggleFlashlight()
        refreshDeviceState()
        emitSnackbarIfFailed(res)
    }

    fun toggleDnd() {
        val target = !_telemetry.value.dndEnabled
        val res = controller.setDoNotDisturb(target)
        refreshDeviceState()
        emitSnackbarIfFailed(res)
    }

    fun openWifiPanel() { controller.openWifiPanel() }
    fun openBluetoothSettings() { controller.openBluetoothSettings() }
    fun openInternetPanel() { controller.openInternetDataPanel() }
    fun openBatterySettings() { controller.openBatterySettings() }
    fun openDisplaySettings() { controller.openDisplaySettings() }
    fun openStorageSettings() { controller.openStorageSettings() }
    fun openNotificationSettings() { controller.openNotificationListenerSettings() }
    fun openSystemSettings() { controller.openSystemSettings() }
    fun openAddContact() { controller.openAddContact() }

    fun launchApp(app: InstalledAppInfo) {
        val res = controller.launchApp(app.packageName)
        emitSnackbar(res.message)
    }

    fun openAppDetails(app: InstalledAppInfo) {
        controller.openAppSettings(app.packageName)
    }

    fun updateAppSearchQuery(query: String) {
        _appSearchQuery.value = query
    }

    fun updateFileSearchQuery(query: String) {
        _fileSearchQuery.value = query
        preferences.value.savedFolderUri?.let { refreshManagedFiles(Uri.parse(it)) }
    }

    fun onFolderTreeSelected(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
        }
        viewModelScope.launch {
            prefsRepo.setSavedFolderUri(uri.toString())
            refreshManagedFiles(uri)
        }
    }

    private fun refreshManagedFiles(treeUri: Uri) {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                controller.listTreeFiles(treeUri, _fileSearchQuery.value)
            }
            _managedFiles.value = files
        }
    }

    fun createFolderInTree(folderName: String) {
        val uriStr = preferences.value.savedFolderUri ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                controller.createTreeFolder(Uri.parse(uriStr), folderName)
            }
            emitSnackbar(res.message)
            refreshManagedFiles(Uri.parse(uriStr))
        }
    }

    fun renameFileInTree(entry: ManagedFileEntry, newName: String) {
        val uriStr = preferences.value.savedFolderUri ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                controller.renameTreeFile(entry.uri, newName)
            }
            emitSnackbar(res.message)
            refreshManagedFiles(Uri.parse(uriStr))
        }
    }

    fun deleteFileInTree(entry: ManagedFileEntry) {
        val uriStr = preferences.value.savedFolderUri ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                controller.deleteTreeFile(entry.uri)
            }
            emitSnackbar(res.message)
            refreshManagedFiles(Uri.parse(uriStr))
        }
    }

    fun addReminder(title: String, timeLabel: String, category: String = "Schedule") {
        if (title.isBlank()) return
        viewModelScope.launch {
            dao.insertReminder(ReminderEntity(title = title.trim(), timeLabel = timeLabel.ifBlank { "Aaj" }, category = category))
        }
    }

    fun toggleReminderDone(reminder: ReminderEntity) {
        viewModelScope.launch {
            dao.updateReminder(reminder.copy(isCompleted = !reminder.isCompleted))
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch { dao.deleteReminderById(id) }
    }

    fun addShortcut(label: String, prompt: String) {
        if (label.isBlank() || prompt.isBlank()) return
        viewModelScope.launch {
            dao.insertShortcut(AppShortcutEntity(label = label.trim(), commandPrompt = prompt.trim()))
        }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch { dao.deleteShortcutById(id) }
    }

    fun clearCommandLogs() {
        viewModelScope.launch { dao.clearCommandLogs() }
    }

    fun setAlarmQuick(hour: Int, minute: Int, label: String) {
        val res = controller.setAlarm(hour, minute, label)
        emitSnackbar(res.message)
    }

    fun setTimerQuick(seconds: Int, label: String) {
        val res = controller.setTimer(seconds, label)
        emitSnackbar(res.message)
    }

    fun dialContact(entry: ContactEntry) {
        controller.openDialer(entry.phoneNumber)
    }

    fun whatsappContact(entry: ContactEntry) {
        controller.openWhatsApp(entry.phoneNumber, "Assalam-o-Alaikum ${entry.name}")
    }

    fun smsContact(entry: ContactEntry) {
        controller.openSmsComposer(entry.phoneNumber, "")
    }

    fun setLanguage(language: AssistantLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun setVoiceReplyEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setVoiceReplyEnabled(enabled) }
        if (!enabled) tts?.stop()
    }

    fun setConfirmSensitiveActions(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setConfirmSensitiveActions(enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDarkTheme(enabled) }
    }

    private fun speakIfEnabled(text: String) {
        if (preferences.value.voiceReplyEnabled && ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "raahbar_reply")
        }
    }

    private fun emitSnackbar(message: String) {
        viewModelScope.launch { _events.emit(AssistantUiEvent.ShowSnackbar(message)) }
    }

    private fun emitSnackbarIfFailed(result: ActionExecutionResult) {
        if (!result.succeeded) emitSnackbar(result.message)
    }
}
