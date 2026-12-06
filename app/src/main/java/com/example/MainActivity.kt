package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.data.AssistantLanguage
import com.example.ui.AssistantUiEvent
import com.example.ui.RaahbarViewModel
import com.example.ui.screens.AppsFilesScreen
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.ScheduleScreen
import com.example.ui.theme.RaahbarTheme
import kotlinx.coroutines.launch

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val APP_DESTINATIONS = listOf(
    NavDestination("assistant", R.string.nav_assistant, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavDestination("controls", R.string.nav_controls, Icons.Filled.Tune, Icons.Outlined.Tune),
    NavDestination("apps_files", R.string.nav_apps_files, Icons.Filled.Apps, Icons.Outlined.Apps),
    NavDestination("schedule", R.string.nav_schedule, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    NavDestination("privacy", R.string.nav_privacy, Icons.Filled.Security, Icons.Outlined.Security)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            RaahbarAppRoot()
        }
    }
}

@Composable
fun RaahbarAppRoot(viewModel: RaahbarViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val messages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val aiRunState by viewModel.aiRunState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val appSearchQuery by viewModel.appSearchQuery.collectAsStateWithLifecycle()
    val managedFiles by viewModel.managedFiles.collectAsStateWithLifecycle()
    val fileSearchQuery by viewModel.fileSearchQuery.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()

    var isListeningVoice by remember { mutableStateOf(false) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isListeningVoice = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isListeningVoice = false }
            override fun onError(error: Int) {
                isListeningVoice = false
                scope.launch {
                    snackbarHostState.showSnackbar("Voice input nahi suna ja saka (code $error). Dobara koshish karein ya type karein.")
                }
            }
            override fun onResults(results: Bundle?) {
                isListeningVoice = false
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!spoken.isNullOrBlank()) {
                    viewModel.submitUserCommand(spoken)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            speechRecognizer?.destroy()
        }
    }

    val startSpeechListening: () -> Unit = {
        if (speechRecognizer == null) {
            scope.launch {
                snackbarHostState.showSnackbar("Is device par Speech Recognition service maujood nahi hai. Text command likhein.")
            }
        } else if (isListeningVoice) {
            speechRecognizer.stopListening()
            isListeningVoice = false
        } else {
            val langTag = when (preferences.language) {
                AssistantLanguage.URDU -> "ur-PK"
                AssistantLanguage.ENGLISH -> "en-US"
                AssistantLanguage.ROMAN_URDU -> "en-PK"
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            speechRecognizer.startListening(intent)
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshDeviceState()
        if (granted) {
            startSpeechListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Voice commands ke liye Microphone ki ijazat zaroori hai.")
            }
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshDeviceState()
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Contacts dekhne ke liye READ_CONTACTS permission zaroori hai.")
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedPhotoUri = uri
        }
    }

    val folderTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.onFolderTreeSelected(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is AssistantUiEvent.LaunchPhotoPicker -> {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                is AssistantUiEvent.NavigateToTab -> {
                    navController.navigate(event.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                is AssistantUiEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    RaahbarTheme(darkTheme = preferences.darkTheme) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route ?: "assistant"

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 640.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar {
                            APP_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier.windowInsetsPadding(WindowInsets(0))
                        ) {
                            APP_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag("rail_${dest.route}")
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = "assistant"
                        ) {
                            composable("assistant") {
                                AssistantScreen(
                                    messages = messages,
                                    runState = aiRunState,
                                    telemetry = telemetry,
                                    preferences = preferences,
                                    isListeningVoice = isListeningVoice,
                                    onSendCommand = viewModel::submitUserCommand,
                                    onToggleVoiceMic = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) startSpeechListening()
                                        else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onLaunchPhotoPicker = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onSelectLanguage = viewModel::setLanguage,
                                    onToggleVoiceReply = viewModel::setVoiceReplyEnabled,
                                    onConfirmActions = viewModel::confirmPendingActions,
                                    onRejectActions = viewModel::rejectPendingActions
                                )
                            }

                            composable("controls") {
                                ControlsScreen(
                                    telemetry = telemetry,
                                    onRefresh = viewModel::refreshDeviceState,
                                    onSetMediaVolume = viewModel::setMediaVolumePercent,
                                    onSetRingVolume = viewModel::setRingVolumePercent,
                                    onSetBrightness = viewModel::setBrightnessPercent,
                                    onToggleFlashlight = viewModel::toggleFlashlight,
                                    onToggleDnd = viewModel::toggleDnd,
                                    onOpenWifi = viewModel::openWifiPanel,
                                    onOpenBluetooth = viewModel::openBluetoothSettings,
                                    onOpenInternet = viewModel::openInternetPanel,
                                    onOpenBattery = viewModel::openBatterySettings,
                                    onOpenDisplay = viewModel::openDisplaySettings,
                                    onOpenSystemSettings = viewModel::openSystemSettings
                                )
                            }

                            composable("apps_files") {
                                AppsFilesScreen(
                                    installedApps = installedApps,
                                    appSearchQuery = appSearchQuery,
                                    managedFiles = managedFiles,
                                    fileSearchQuery = fileSearchQuery,
                                    hasSavedFolder = preferences.savedFolderUri != null,
                                    contacts = contacts,
                                    contactsGranted = telemetry.readContactsGranted,
                                    telemetry = telemetry,
                                    onAppSearchChange = viewModel::updateAppSearchQuery,
                                    onLaunchApp = viewModel::launchApp,
                                    onOpenAppDetails = viewModel::openAppDetails,
                                    onPickFolderTree = { folderTreeLauncher.launch(null) },
                                    onLaunchPhotoPicker = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onOpenStorageSettings = viewModel::openStorageSettings,
                                    onFileSearchChange = viewModel::updateFileSearchQuery,
                                    onCreateFolder = viewModel::createFolderInTree,
                                    onRenameFile = viewModel::renameFileInTree,
                                    onDeleteFile = viewModel::deleteFileInTree,
                                    onRequestContactsPermission = {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    },
                                    onDialContact = viewModel::dialContact,
                                    onSmsContact = viewModel::smsContact,
                                    onWhatsAppContact = viewModel::whatsappContact,
                                    onOpenAddContact = viewModel::openAddContact
                                )
                            }

                            composable("schedule") {
                                ScheduleScreen(
                                    reminders = reminders,
                                    shortcuts = shortcuts,
                                    onAddReminder = viewModel::addReminder,
                                    onToggleReminder = viewModel::toggleReminderDone,
                                    onDeleteReminder = viewModel::deleteReminder,
                                    onSetAlarmQuick = viewModel::setAlarmQuick,
                                    onSetTimerQuick = viewModel::setTimerQuick,
                                    onAddShortcut = viewModel::addShortcut,
                                    onRunShortcut = { prompt ->
                                        viewModel.submitUserCommand(prompt)
                                        navController.navigate("assistant") {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    onDeleteShortcut = viewModel::deleteShortcut
                                )
                            }

                            composable("privacy") {
                                PrivacyScreen(
                                    telemetry = telemetry,
                                    preferences = preferences,
                                    notifications = notifications,
                                    commandLogs = commandLogs,
                                    onToggleConfirmSensitive = viewModel::setConfirmSensitiveActions,
                                    onToggleDarkTheme = viewModel::setDarkTheme,
                                    onRequestMicPermission = {
                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onRequestContactsPermission = {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    },
                                    onOpenWriteSettings = {
                                        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        context.startActivity(intent)
                                    },
                                    onOpenDndSettings = {
                                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                                    },
                                    onOpenNotificationSettings = viewModel::openNotificationSettings,
                                    onClearLogs = viewModel::clearCommandLogs
                                )
                            }
                        }
                    }
                }
            }
        }

        pickedPhotoUri?.let { uri ->
            var photoQuestion by remember {
                mutableStateOf("Is tasveer ya document ka khulasa karein aur ahem baatein Roman Urdu mein batayein.")
            }
            AlertDialog(
                onDismissRequest = { pickedPhotoUri = null },
                title = { Text("Photo Analyze Karein") },
                text = {
                    Column {
                        Text(
                            "Aap is tasveer ke baare mein kya poochna ya translate karwana chahte hain?",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = photoQuestion,
                            onValueChange = { photoQuestion = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.analyzePickedPhoto(uri, photoQuestion)
                        pickedPhotoUri = null
                        navController.navigate("assistant") {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }) {
                        Text("Analyze")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pickedPhotoUri = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
