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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.device.DeviceTelemetry
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlin.math.roundToInt

@Composable
fun ControlsScreen(
    telemetry: DeviceTelemetry,
    onRefresh: () -> Unit,
    onSetMediaVolume: (Int) -> Unit,
    onSetRingVolume: (Int) -> Unit,
    onSetBrightness: (Int) -> Unit,
    onToggleFlashlight: () -> Unit,
    onToggleDnd: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onOpenInternet: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Device Control Center",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Direct phone controls aur Android settings panels",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_telemetry_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh telemetry",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TelemetryCard(
                    title = "Battery",
                    value = "${telemetry.batteryPercent}%",
                    subtitle = if (telemetry.isCharging) "Charging" else "Discharging",
                    icon = Icons.Filled.BatteryChargingFull,
                    accentActive = telemetry.batteryPercent > 20,
                    onClick = onOpenBattery,
                    modifier = Modifier.weight(1f)
                )
                TelemetryCard(
                    title = "Storage",
                    value = "${String.format("%.1f", telemetry.storageFreeGb)} GB",
                    subtitle = "Free / ${String.format("%.0f", telemetry.storageTotalGb)} GB",
                    icon = Icons.Filled.SdStorage,
                    accentActive = telemetry.storageFreeGb > 2f,
                    onClick = onOpenSystemSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val mediaPct = (telemetry.mediaVolume * 100f / telemetry.maxMediaVolume)
                    VolumeSliderRow(
                        label = "Media Volume",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        initialPercent = mediaPct,
                        testTag = "media_volume_slider",
                        onChangeFinished = onSetMediaVolume
                    )

                    val ringPct = (telemetry.ringVolume * 100f / telemetry.maxRingVolume)
                    VolumeSliderRow(
                        label = "Ring Volume",
                        icon = Icons.Filled.NotificationsActive,
                        initialPercent = ringPct,
                        testTag = "ring_volume_slider",
                        onChangeFinished = onSetRingVolume
                    )

                    VolumeSliderRow(
                        label = if (telemetry.writeSettingsGranted) {
                            "Screen Brightness"
                        } else {
                            "Brightness (Tap to grant write access)"
                        },
                        icon = Icons.Filled.Brightness6,
                        initialPercent = telemetry.brightnessPercent.toFloat(),
                        testTag = "brightness_slider",
                        onChangeFinished = onSetBrightness
                    )
                }
            }
        }

        item {
            Text(
                text = "Connectivity & Quick Toggles",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingActionTile(
                        title = "Wi-Fi Panel",
                        status = if (telemetry.wifiConnected) "Connected" else if (telemetry.wifiEnabled) "Enabled" else "Open Panel",
                        icon = Icons.Filled.Wifi,
                        highlighted = telemetry.wifiConnected,
                        onClick = onOpenWifi,
                        testTag = "tile_wifi",
                        modifier = Modifier.weight(1f)
                    )
                    SettingActionTile(
                        title = "Bluetooth",
                        status = if (telemetry.bluetoothEnabled) "ON" else "Settings",
                        icon = Icons.Filled.Bluetooth,
                        highlighted = telemetry.bluetoothEnabled,
                        onClick = onOpenBluetooth,
                        testTag = "tile_bluetooth",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingActionTile(
                        title = "Flashlight",
                        status = if (telemetry.flashlightOn) "ON" else "OFF",
                        icon = Icons.Filled.FlashlightOn,
                        highlighted = telemetry.flashlightOn,
                        onClick = onToggleFlashlight,
                        testTag = "tile_flashlight",
                        modifier = Modifier.weight(1f)
                    )
                    SettingActionTile(
                        title = "Do Not Disturb",
                        status = if (telemetry.dndEnabled) "Active" else if (telemetry.dndAccessGranted) "OFF" else "Grant Access",
                        icon = Icons.Filled.DoNotDisturbOn,
                        highlighted = telemetry.dndEnabled,
                        onClick = onToggleDnd,
                        testTag = "tile_dnd",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingActionTile(
                        title = "Mobile Data / Net",
                        status = if (telemetry.mobileDataActive) "Active" else "Panel",
                        icon = Icons.Filled.CellTower,
                        highlighted = telemetry.mobileDataActive,
                        onClick = onOpenInternet,
                        testTag = "tile_mobile_data",
                        modifier = Modifier.weight(1f)
                    )
                    SettingActionTile(
                        title = "Display Settings",
                        status = "${telemetry.brightnessPercent}%",
                        icon = Icons.Filled.Brightness6,
                        highlighted = false,
                        onClick = onOpenDisplay,
                        testTag = "tile_display",
                        modifier = Modifier.weight(1f)
                    )
                }
                SettingActionTile(
                    title = "All Android System Settings",
                    status = "Open Settings",
                    icon = Icons.Filled.Settings,
                    highlighted = false,
                    onClick = onOpenSystemSettings,
                    testTag = "tile_all_settings",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TelemetryCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (accentActive) StatusSuccess else StatusWarning,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    icon: ImageVector,
    initialPercent: Float,
    testTag: String,
    onChangeFinished: (Int) -> Unit
) {
    var sliderValue by remember(initialPercent) { mutableFloatStateOf(initialPercent.coerceIn(0f, 100f)) }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "${sliderValue.roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = { onChangeFinished(sliderValue.roundToInt()) },
            valueRange = 0f..100f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingActionTile(
    title: String,
    status: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
