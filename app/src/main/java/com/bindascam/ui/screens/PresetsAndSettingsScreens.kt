package com.bindascam.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.bindascam.camera.core.DeviceCameraCapabilities
import com.bindascam.data.CameraAppSettings
import com.bindascam.domain.model.ColorGradeConfig

/**
 * Clean, transparent onboarding & permission education screen with zero dark patterns.
 */
@Composable
fun OnboardingScreen(
    onGrantPermissionsAndStart: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.CameraAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.height(64.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text("Bindas Cam", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Open-source computational camera with Leica/Hasselblad/Sony optical styles, studio .cube LUT grading, Night, Astro, Portrait depth bokeh, and Cinema video — 100% offline with zero telemetry.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Permissions We Request", style = MaterialTheme.typography.titleMedium)
                    Text("• Camera — capture photos, RAW/DNG, and video.", style = MaterialTheme.typography.bodySmall)
                    Text("• Microphone — record audio during video modes.", style = MaterialTheme.typography.bodySmall)
                    Text("• Notifications — show long Astro/Time-Lapse progress.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(onClick = onGrantPermissionsAndStart, modifier = Modifier.fillMaxWidth()) {
                Text("Continue & Allow Camera")
            }
        }
    }
}

/**
 * Aesthetic Presets gallery supporting built-in optical presets, user-saved presets,
 * clipboard JSON export, and JSON preset import.
 */
@Composable
fun PresetsScreen(
    userPresets: List<ColorGradeConfig>,
    onApplyPreset: (ColorGradeConfig) -> Unit,
    onDeletePreset: (String) -> Unit,
    onImportJson: (String) -> Unit,
    onBack: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var importText by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Aesthetic Presets", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { Text("Built-in Optical Profiles", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary) }
                items(ColorGradeConfig.builtinPresets, key = { it.id }) { preset ->
                    PresetRowCard(
                        preset = preset,
                        canDelete = false,
                        onApply = { onApplyPreset(preset); onBack() },
                        onCopyJson = { clipboard.setText(AnnotatedString(preset.toJson())) },
                        onDelete = {}
                    )
                }

                if (userPresets.isNotEmpty()) {
                    item { Text("Your Saved Presets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary) }
                    items(userPresets, key = { it.id }) { preset ->
                        PresetRowCard(
                            preset = preset,
                            canDelete = true,
                            onApply = { onApplyPreset(preset); onBack() },
                            onCopyJson = { clipboard.setText(AnnotatedString(preset.toJson())) },
                            onDelete = { onDeletePreset(preset.id) }
                        )
                    }
                }

                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Import Shareable Preset JSON", style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                value = importText,
                                onValueChange = { importText = it },
                                label = { Text("Paste Preset JSON") },
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    if (importText.isNotBlank()) {
                                        onImportJson(importText)
                                        importText = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Import & Apply JSON")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetRowCard(
    preset: ColorGradeConfig,
    canDelete: Boolean,
    onApply: () -> Unit,
    onCopyJson: () -> Unit,
    onDelete: () -> Unit
) {
    Card(onClick = onApply, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(preset.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Contrast ${String.format("%.2f", preset.contrast)} · Grain ${(preset.grainAmount * 100).toInt()}% · Vignette ${(preset.vignetteAmount * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onCopyJson) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy JSON")
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                }
            }
        }
    }
}

/**
 * Bindas Cam Settings & Hardware Capability Inspector screen.
 */
@Composable
fun SettingsScreen(
    settings: CameraAppSettings,
    cameras: List<DeviceCameraCapabilities>,
    onUpdateSettings: ((CameraAppSettings) -> CameraAppSettings) -> Unit,
    onBack: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Bindas Cam Settings", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { SettingToggle("Dark Pro Theme", "OLED-friendly dark camera interface", settings.darkProTheme) { v -> onUpdateSettings { it.copy(darkProTheme = v) } } }
                item { SettingToggle("Live Histogram", "Real-time luma histogram in viewfinder", settings.showHistogram) { v -> onUpdateSettings { it.copy(showHistogram = v) } } }
                item { SettingToggle("Focus Peaking Meter", "Real-time sharpness readout for manual focus", settings.showFocusPeaking) { v -> onUpdateSettings { it.copy(showFocusPeaking = v) } } }
                item { SettingToggle("Zebra Overexposure Alert", "Highlight clipping indicator (>95% IRE)", settings.showZebra) { v -> onUpdateSettings { it.copy(showZebra = v) } } }
                item { SettingToggle("Horizon Level Guide", "Center level indicator in viewfinder", settings.showHorizonLevel) { v -> onUpdateSettings { it.copy(showHorizonLevel = v) } } }
                item { SettingToggle("Bindas Cam Watermark", "Stamp camera & optical style on saved photos", settings.watermarkEnabled) { v -> onUpdateSettings { it.copy(watermarkEnabled = v) } } }
                item { SettingToggle("Analog Film Date Stamp", "Classic orange 'YY MM DD corner stamp", settings.dateStampEnabled) { v -> onUpdateSettings { it.copy(dateStampEnabled = v) } } }
                item { SettingToggle("Save Non-Destructive Recipe", "Write .bindas.json edit recipe sidecar", settings.saveEditRecipeSidecar) { v -> onUpdateSettings { it.copy(saveEditRecipeSidecar = v) } } }
                item { SettingToggle("Thermal Guard", "Protect device from overheating during 4K/high-fps", settings.thermalGuardEnabled) { v -> onUpdateSettings { it.copy(thermalGuardEnabled = v) } } }

                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Probed Camera Hardware", style = MaterialTheme.typography.titleMedium)
                }
                items(cameras, key = { it.cameraId }) { cam ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Camera #${cam.cameraId} (${if (cam.isFrontFacing) "Front" else "Back"})",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "RAW16: ${cam.supportsRaw16} · Manual: ${cam.supportsManualSensor} · 10-bit HDR: ${cam.supports10BitHdr}",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                "OIS: ${cam.supportsOis} · Multi-Cam: ${cam.isLogicalMultiCamera} · Zoom: ${String.format("%.1f", cam.minZoomRatio)}×–${String.format("%.1f", cam.maxZoomRatio)}× · Max FPS: ${cam.maxHighSpeedFps}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
