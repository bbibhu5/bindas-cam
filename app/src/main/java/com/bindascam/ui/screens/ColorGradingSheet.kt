package com.bindascam.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bindascam.domain.model.ColorGradeConfig
import com.bindascam.domain.model.OpticalLensStyle

/**
 * Studio Color Grading & Optical Lens-Style bottom sheet supporting:
 * - Leica Summilux / Hasselblad Natural / Sony Computational quick profiles
 * - `.cube` 3D LUT file import and master `.cube` LUT export
 * - Exposure, Contrast, Highlights, Shadows, Whites, Blacks, Temp, Tint, Vibrance, Saturation
 * - Optical Grain, Vignette, Halation, Chromatic Aberration
 * - Save current grade as a reusable JSON preset
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorGradingSheet(
    grade: ColorGradeConfig,
    activeStyle: OpticalLensStyle,
    activeLutName: String,
    splitPreview: Boolean,
    onSelectStyle: (OpticalLensStyle) -> Unit,
    onUpdateGrade: ((ColorGradeConfig) -> ColorGradeConfig) -> Unit,
    onImportCubeLut: (Uri) -> Unit,
    onExportCubeLut: () -> Unit,
    onToggleSplitPreview: () -> Unit,
    onSavePreset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var presetName by remember { mutableStateOf("") }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportCubeLut(uri)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Studio Color Grading", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { onUpdateGrade { ColorGradeConfig() } }) {
                        Text("Reset")
                    }
                }
            }

            item {
                Text("Optical Lens Character", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(OpticalLensStyle.entries) { style ->
                        FilterChip(
                            selected = activeStyle == style,
                            onClick = { onSelectStyle(style) },
                            label = { Text(style.label) }
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { lutPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (activeLutName.isBlank()) "Import .cube LUT" else "LUT: $activeLutName")
                    }
                    OutlinedButton(onClick = onExportCubeLut, modifier = Modifier.weight(1f)) {
                        Text("Export .cube")
                    }
                }
            }

            item {
                FilterChip(
                    selected = splitPreview,
                    onClick = onToggleSplitPreview,
                    label = { Text(if (splitPreview) "Split Before/After: ON" else "Split Before/After: OFF") }
                )
            }

            item { GradeSlider("Exposure (EV)", grade.exposureEv, -3f..3f) { v -> onUpdateGrade { it.copy(exposureEv = v) } } }
            item { GradeSlider("Contrast", grade.contrast, -1f..1f) { v -> onUpdateGrade { it.copy(contrast = v) } } }
            item { GradeSlider("Highlights", grade.highlights, -1f..1f) { v -> onUpdateGrade { it.copy(highlights = v) } } }
            item { GradeSlider("Shadows", grade.shadows, -1f..1f) { v -> onUpdateGrade { it.copy(shadows = v) } } }
            item { GradeSlider("Temperature", grade.temperature, -1f..1f) { v -> onUpdateGrade { it.copy(temperature = v) } } }
            item { GradeSlider("Tint", grade.tint, -1f..1f) { v -> onUpdateGrade { it.copy(tint = v) } } }
            item { GradeSlider("Vibrance", grade.vibrance, -1f..1f) { v -> onUpdateGrade { it.copy(vibrance = v) } } }
            item { GradeSlider("Saturation", grade.saturation, -1f..1f) { v -> onUpdateGrade { it.copy(saturation = v) } } }
            item { GradeSlider("Film Grain", grade.grainAmount, 0f..1f) { v -> onUpdateGrade { it.copy(grainAmount = v) } } }
            item { GradeSlider("Optical Vignette", grade.vignetteAmount, 0f..1f) { v -> onUpdateGrade { it.copy(vignetteAmount = v) } } }
            item { GradeSlider("Halation Glow", grade.halationAmount, 0f..1f) { v -> onUpdateGrade { it.copy(halationAmount = v) } } }
            item { GradeSlider("Chromatic Aberration", grade.chromaticAberration, 0f..1f) { v -> onUpdateGrade { it.copy(chromaticAberration = v) } } }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = presetName,
                        onValueChange = { presetName = it },
                        label = { Text("Save as Preset Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        onSavePreset(presetName)
                        presetName = ""
                    }) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(String.format("%.2f", value), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
