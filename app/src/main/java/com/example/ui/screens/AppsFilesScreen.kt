package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.device.ContactEntry
import com.example.device.DeviceTelemetry
import com.example.device.InstalledAppInfo
import com.example.device.ManagedFileEntry

@Composable
fun AppsFilesScreen(
    installedApps: List<InstalledAppInfo>,
    appSearchQuery: String,
    managedFiles: List<ManagedFileEntry>,
    fileSearchQuery: String,
    hasSavedFolder: Boolean,
    contacts: List<ContactEntry>,
    contactsGranted: Boolean,
    telemetry: DeviceTelemetry,
    onAppSearchChange: (String) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onOpenAppDetails: (InstalledAppInfo) -> Unit,
    onPickFolderTree: () -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onFileSearchChange: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (ManagedFileEntry, String) -> Unit,
    onDeleteFile: (ManagedFileEntry) -> Unit,
    onRequestContactsPermission: () -> Unit,
    onDialContact: (ContactEntry) -> Unit,
    onSmsContact: (ContactEntry) -> Unit,
    onWhatsAppContact: (ContactEntry) -> Unit,
    onOpenAddContact: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    val sections = listOf("Apps", "Files", "Contacts")

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Apps, Files & Contacts",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            sections.forEachIndexed { index, title ->
                SegmentedButton(
                    selected = selectedSection == index,
                    onClick = { selectedSection = index },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = sections.size),
                    modifier = Modifier.testTag("section_tab_${title.lowercase()}")
                ) {
                    Text(title)
                }
            }
        }

        when (selectedSection) {
            0 -> AppsSection(
                apps = installedApps,
                query = appSearchQuery,
                onQueryChange = onAppSearchChange,
                onLaunchApp = onLaunchApp,
                onOpenAppDetails = onOpenAppDetails
            )
            1 -> FilesSection(
                files = managedFiles,
                query = fileSearchQuery,
                hasSavedFolder = hasSavedFolder,
                telemetry = telemetry,
                onQueryChange = onFileSearchChange,
                onPickFolderTree = onPickFolderTree,
                onLaunchPhotoPicker = onLaunchPhotoPicker,
                onOpenStorageSettings = onOpenStorageSettings,
                onCreateFolder = onCreateFolder,
                onRenameFile = onRenameFile,
                onDeleteFile = onDeleteFile
            )
            else -> ContactsSection(
                contacts = contacts,
                contactsGranted = contactsGranted,
                onRequestPermission = onRequestContactsPermission,
                onDial = onDialContact,
                onSms = onSmsContact,
                onWhatsApp = onWhatsAppContact,
                onAddContact = onOpenAddContact
            )
        }
    }
}

@Composable
private fun AppsSection(
    apps: List<InstalledAppInfo>,
    query: String,
    onQueryChange: (String) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onOpenAppDetails: (InstalledAppInfo) -> Unit
) {
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.appName.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search apps") },
        placeholder = { Text("Installed apps talash karein (${apps.size})...") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_search_input")
    )

    if (filtered.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Filled.Apps,
            title = "Koi matching app nahi mili",
            subtitle = "Doosra naam likh kar talash karein."
        )
    } else {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { onLaunchApp(app) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apps,
                            contentDescription = app.appName,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onOpenAppDetails(app) },
                            modifier = Modifier.testTag("app_settings_${app.appName}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "App settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onLaunchApp(app) },
                            modifier = Modifier.testTag("launch_app_${app.appName}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open ${app.appName}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilesSection(
    files: List<ManagedFileEntry>,
    query: String,
    hasSavedFolder: Boolean,
    telemetry: DeviceTelemetry,
    onQueryChange: (String) -> Unit,
    onPickFolderTree: () -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFile: (ManagedFileEntry, String) -> Unit,
    onDeleteFile: (ManagedFileEntry) -> Unit
) {
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ManagedFileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<ManagedFileEntry?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.SdStorage, contentDescription = "Storage", tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Internal Storage", style = MaterialTheme.typography.titleSmall)
                        }
                        TextButton(onClick = onOpenStorageSettings) {
                            Text("Manage")
                        }
                    }
                    val progress = if (telemetry.storageTotalGb > 0f) {
                        (telemetry.storageUsedGb / telemetry.storageTotalGb).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                    )
                    Text(
                        text = "${String.format("%.1f", telemetry.storageUsedGb)} GB used • ${String.format("%.1f", telemetry.storageFreeGb)} GB free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onLaunchPhotoPicker,
                    modifier = Modifier.weight(1f).testTag("pick_photos_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Photos & AI", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onPickFolderTree,
                    modifier = Modifier.weight(1f).testTag("pick_folder_button")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (hasSavedFolder) "Change Folder" else "Choose Folder", maxLines = 1)
                }
            }
        }

        if (!hasSavedFolder) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.FolderOpen,
                    title = "Downloads ya Documents folder chunein",
                    subtitle = "Safe Storage Access Framework (SAF) ke zariye files talash, rename, ya organize karne ke liye folder select karein."
                )
            }
        } else {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search files") },
                        placeholder = { Text("Files filter karein...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("file_search_input")
                    )
                    IconButton(
                        onClick = { showCreateFolderDialog = true },
                        modifier = Modifier.size(48.dp).testTag("create_folder_button")
                    ) {
                        Icon(
                            Icons.Filled.CreateNewFolder,
                            contentDescription = "New folder",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (files.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.InsertDriveFile,
                        title = "Folder khali hai ya koi file match nahi hui",
                        subtitle = "Naya folder banayein ya search filter saaf karein."
                    )
                }
            } else {
                items(files, key = { it.documentId }) { file ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (file.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                contentDescription = file.name,
                                tint = if (file.isDirectory) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sizeLabel = if (file.isDirectory) "Folder" else "${(file.sizeBytes / 1024).coerceAtLeast(1)} KB"
                                Text(sizeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { renameTarget = file }) {
                                Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = "Rename ${file.name}")
                            }
                            IconButton(onClick = { deleteTarget = file }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete ${file.name}", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        TextInputDialog(
            title = "Naya Folder Banayein",
            label = "Folder ka naam",
            initialValue = "",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = {
                onCreateFolder(it)
                showCreateFolderDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        TextInputDialog(
            title = "File Rename Karein",
            label = "Naya naam",
            initialValue = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameFile(target, newName)
                renameTarget = null
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Confirm Karein") },
            text = { Text("Kya aap waqai '${target.name}' delete karna chahte hain? Ye amal wapas nahi ho sakta.") },
            confirmButton = {
                Button(onClick = {
                    onDeleteFile(target)
                    deleteTarget = null
                }) {
                    Text("Delete Karein")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ContactsSection(
    contacts: List<ContactEntry>,
    contactsGranted: Boolean,
    onRequestPermission: () -> Unit,
    onDial: (ContactEntry) -> Unit,
    onSms: (ContactEntry) -> Unit,
    onWhatsApp: (ContactEntry) -> Unit,
    onAddContact: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }

    if (!contactsGranted) {
        EmptyStateCard(
            icon = Icons.Filled.PersonAdd,
            title = "Contacts ki ijazat dein",
            subtitle = "Naam se call, SMS, ya WhatsApp tayyar karne ke liye Contacts permission zaroori hai.",
            actionLabel = "Contacts Ijazat Dein",
            onAction = onRequestPermission
        )
        return
    }

    val filtered = remember(contacts, query) {
        if (query.isBlank()) contacts
        else contacts.filter {
            it.name.contains(query, ignoreCase = true) || it.phoneNumber.contains(query)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search contacts") },
            placeholder = { Text("Contact talash karein...") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).testTag("contact_search_input")
        )
        IconButton(onClick = onAddContact, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.PersonAdd, contentDescription = "Add contact", tint = MaterialTheme.colorScheme.primary)
        }
    }

    if (filtered.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Filled.PersonAdd,
            title = "Koi contact nahi mila",
            subtitle = "Naya contact add karein ya search badlein."
        )
    } else {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { "${it.id}_${it.phoneNumber}" }) { c ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(c.phoneNumber, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDial(c) }) {
                            Icon(Icons.Filled.Call, contentDescription = "Call ${c.name}", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onSms(c) }) {
                            Icon(Icons.Filled.Sms, contentDescription = "SMS ${c.name}", tint = MaterialTheme.colorScheme.tertiary)
                        }
                        OutlinedButton(onClick = { onWhatsApp(c) }) {
                            Text("WA")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (value.isNotBlank()) onConfirm(value) },
                enabled = value.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
