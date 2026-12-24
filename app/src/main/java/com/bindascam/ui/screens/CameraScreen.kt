package com.bindascam.ui.screens

import android.content.Intent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bindascam.camera.core.CameraEngine
import com.bindascam.data.CameraAppSettings
import com.bindascam.domain.model.CaptureMode
import com.bindascam.domain.model.FlashMode
import com.bindascam.domain.model.GridOverlayMode
import com.bindascam.domain.model.OpticalLensStyle
import com.bindascam.domain.model.StudioLightRig
import com.bindascam.domain.processing.ComputationalPhotoPipeline
import com.bindascam.domain.processing.LiveScopeTelemetry
import com.bindascam.ui.theme.HasselbladAmber
import com.bindascam.ui.theme.LeicaRed
import com.bindascam.ui.theme.ScopeEmerald
import com.bindascam.ui.theme.SonyCyan
import com.bindascam.ui.viewmodel.CameraUiState
import kotlinx.coroutines.delay

/**
 * Primary edge-to-edge Bindas Cam viewfinder screen with pro top bar, live scopes,
 * gesture controls, mode-specific HUDs, zoom selector, and scrollable mode carousel.
 */
@Composable
fun CameraScreen(
    uiState: CameraUiState,
    settings: CameraAppSettings,
    telemetry: LiveScopeTelemetry,
    isRecording: Boolean,
    cameraEngine: CameraEngine,
    hasAudioPermission: Boolean,
    onSelectMode: (CaptureMode) -> Unit,
    onSelectStyle: (OpticalLensStyle) -> Unit,
    onFlipCamera: () -> Unit,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onSetExposureEv: (Float) -> Unit,
    onToggleAeAfLock: () -> Unit,
    onUpdateProManual: ((CaptureMode.ProManual) -> CaptureMode.ProManual) -> Unit,
    onUpdatePortrait: ((CaptureMode.Portrait) -> CaptureMode.Portrait) -> Unit,
    onUpdateSettings: ((CameraAppSettings) -> CameraAppSettings) -> Unit,
    onTriggerCapture: () -> Unit,
    onOpenColorGrading: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var focusRingPoint by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusRingPoint) {
        if (focusRingPoint != null && !uiState.aeAfLocked) {
            delay(1800)
            focusRingPoint = null
        }
    }

    // Rebind CameraX whenever front/back or photo-vs-video mode changes
    LaunchedEffect(uiState.useFrontCamera, uiState.activeMode.isVideo, previewViewRef) {
        val pv = previewViewRef ?: return@LaunchedEffect
        cameraEngine.bindCamera(
            lifecycleOwner = lifecycleOwner,
            previewView = pv,
            useFrontCamera = uiState.useFrontCamera,
            enableVideo = uiState.activeMode.isVideo,
            flashMode = uiState.flashMode
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live CameraX PreviewView with tap-to-focus, long-press AE/AF lock, double-tap zoom, pinch zoom
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(uiState.zoomRatio) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            onSetZoom((uiState.zoomRatio * zoomChange).coerceIn(0.5f, 10f))
                        }
                    }
                }
                .pointerInput(uiState.aeAfLocked) {
                    detectTapGestures(
                        onTap = { offset ->
                            focusRingPoint = offset
                            previewViewRef?.let { pv -> cameraEngine.focusAt(pv, offset.x, offset.y, lockAeAf = false) }
                        },
                        onLongPress = { offset ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            focusRingPoint = offset
                            onToggleAeAfLock()
                            previewViewRef?.let { pv -> cameraEngine.focusAt(pv, offset.x, offset.y, lockAeAf = true) }
                        },
                        onDoubleTap = {
                            onSetZoom(if (uiState.zoomRatio < 1.8f) 2.0f else 1.0f)
                        }
                    )
                }
        )

        // 2. Viewfinder Overlays (Grid, Horizon Level, Cinema 2.39:1 letterbox, Focus Ring)
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Grid lines
            if (settings.gridOverlay != GridOverlayMode.NONE) {
                val lineColor = Color.White.copy(alpha = 0.28f)
                val step = if (settings.gridOverlay == GridOverlayMode.GOLDEN_RATIO) 0.382f else 0.333f
                drawLine(lineColor, Offset(size.width * step, 0f), Offset(size.width * step, size.height), 1.5f)
                drawLine(lineColor, Offset(size.width * (1f - step), 0f), Offset(size.width * (1f - step), size.height), 1.5f)
                drawLine(lineColor, Offset(0f, size.height * step), Offset(size.width, size.height * step), 1.5f)
                drawLine(lineColor, Offset(0f, size.height * (1f - step)), Offset(size.width, size.height * (1f - step)), 1.5f)
            }

            // Center Horizon Level
            if (settings.showHorizonLevel) {
                val cy = size.height * 0.5f
                val cx = size.width * 0.5f
                drawLine(ScopeEmerald.copy(alpha = 0.7f), Offset(cx - 48f, cy), Offset(cx - 12f, cy), 3f)
                drawLine(ScopeEmerald.copy(alpha = 0.7f), Offset(cx + 12f, cy), Offset(cx + 48f, cy), 3f)
            }

            // Cinema 2.39:1 letterbox mask
            if (uiState.activeMode is CaptureMode.Cinema && uiState.activeMode.aspect239) {
                val barH = size.height * 0.12f
                drawRect(Color.Black.copy(alpha = 0.85f), Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, barH))
                drawRect(Color.Black.copy(alpha = 0.85f), Offset(0f, size.height - barH), androidx.compose.ui.geometry.Size(size.width, barH))
            }

            // Tap-to-focus ring
            focusRingPoint?.let { pt ->
                val ringColor = if (uiState.aeAfLocked) HasselbladAmber else Color.White
                drawCircle(ringColor, radius = 44f, center = pt, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
            }
        }

        // 3. Top Control Bar + Live Scopes HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.52f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCycleFlash) {
                    val icon = when (uiState.flashMode) {
                        FlashMode.OFF -> Icons.Rounded.FlashOff
                        FlashMode.AUTO -> Icons.Rounded.FlashAuto
                        FlashMode.ON -> Icons.Rounded.FlashOn
                        FlashMode.TORCH -> Icons.Rounded.Highlight
                    }
                    Icon(icon, contentDescription = "Flash", tint = if (uiState.flashMode == FlashMode.OFF) Color.White else HasselbladAmber)
                }
                IconButton(onClick = onCycleTimer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Timer, contentDescription = "Timer", tint = if (uiState.timerSeconds > 0) SonyCyan else Color.White)
                        if (uiState.timerSeconds > 0) {
                            Text("${uiState.timerSeconds}s", color = SonyCyan, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                IconButton(onClick = {
                    val next = when (settings.gridOverlay) {
                        GridOverlayMode.NONE -> GridOverlayMode.RULE_OF_THIRDS
                        GridOverlayMode.RULE_OF_THIRDS -> GridOverlayMode.GOLDEN_RATIO
                        else -> GridOverlayMode.NONE
                    }
                    onUpdateSettings { it.copy(gridOverlay = next) }
                }) {
                    Icon(Icons.Rounded.GridOn, contentDescription = "Grid", tint = if (settings.gridOverlay != GridOverlayMode.NONE) SonyCyan else Color.White)
                }
                IconButton(onClick = onOpenColorGrading) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Color Grading", tint = Color.White)
                }
                IconButton(onClick = onOpenPresets) {
                    Icon(Icons.Rounded.Palette, contentDescription = "Presets", tint = Color.White)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White)
                }
            }

            // Live Scopes Strip (Histogram, Focus Peaking score, Zebra alert, Thermal warning, Astro 500-rule)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                if (settings.showHistogram) {
                    LiveHistogramWidget(telemetry = telemetry)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (settings.showFocusPeaking) {
                        HudBadge("FOCUS ${telemetry.focusSharpnessScore.toInt()}%", ScopeEmerald)
                    }
                    if (settings.showZebra && telemetry.overexposedFraction > 0.04f) {
                        HudBadge("ZEBRA ${(telemetry.overexposedFraction * 100).toInt()}%", HasselbladAmber)
                    }
                    if (uiState.aeAfLocked) {
                        HudBadge("AE/AF LOCK", HasselbladAmber)
                    }
                    if (uiState.thermalWarning) {
                        HudBadge("THERMAL GUARD", LeicaRed)
                    }
                    if (uiState.activeMode is CaptureMode.Astro) {
                        val maxSec = ComputationalPhotoPipeline.calculateAstro500RuleSeconds(uiState.activeMode.focalLengthMmEq)
                        HudBadge("500-RULE: ${String.format("%.1fs", maxSec)}", SonyCyan)
                    }
                    if (uiState.activeLutName.isNotBlank()) {
                        HudBadge("LUT: ${uiState.activeLutName}", SonyCyan)
                    }
                }
            }
        }

        // 4. Processing / Capturing Progress HUD
        if (uiState.isCapturing || uiState.captureProgressLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = LeicaRed, strokeWidth = 2.5.dp)
                    Text(uiState.captureProgressLabel ?: "Processing...", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // 5. Bottom Control Deck (Mode-Specific Strip + Zoom Pills + Mode Carousel + Shutter Dock)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Mode-specific quick controls
            when (val mode = uiState.activeMode) {
                is CaptureMode.LensStyle -> {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(OpticalLensStyle.entries) { st ->
                            FilterChip(
                                selected = uiState.activeStyle == st,
                                onClick = { onSelectStyle(st) },
                                label = { Text(st.label) }
                            )
                        }
                    }
                }
                is CaptureMode.Portrait -> {
                    Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Aperture f/${String.format("%.1f", mode.apertureFStop)}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Text("Relight: ${mode.relightRig.label}", color = HasselbladAmber, style = MaterialTheme.typography.labelMedium)
                        }
                        Slider(
                            value = mode.apertureFStop,
                            onValueChange = { f -> onUpdatePortrait { it.copy(apertureFStop = f) } },
                            valueRange = 1.4f..16f
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(StudioLightRig.entries) { rig ->
                                FilterChip(
                                    selected = mode.relightRig == rig,
                                    onClick = { onUpdatePortrait { it.copy(relightRig = rig) } },
                                    label = { Text(rig.label) }
                                )
                            }
                        }
                    }
                }
                is CaptureMode.ProManual -> {
                    Column(modifier = Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("ISO ${if (mode.autoExposure) "AUTO" else mode.iso}", color = SonyCyan, style = MaterialTheme.typography.labelSmall)
                            Text("EV ${String.format("%+.1f", uiState.exposureEv)}", color = HasselbladAmber, style = MaterialTheme.typography.labelSmall)
                            Text("MF ${if (mode.autoFocus) "AF" else String.format("%.1f", mode.manualFocusDistance)}", color = ScopeEmerald, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !mode.autoExposure,
                                onClick = { onUpdateProManual { it.copy(autoExposure = !it.autoExposure) } },
                                label = { Text(if (mode.autoExposure) "AE: Auto" else "AE: Manual") }
                            )
                            FilterChip(
                                selected = !mode.autoFocus,
                                onClick = { onUpdateProManual { it.copy(autoFocus = !it.autoFocus) } },
                                label = { Text(if (mode.autoFocus) "AF: Auto" else "MF: Manual") }
                            )
                        }
                        if (!mode.autoExposure) {
                            Slider(
                                value = mode.iso.toFloat(),
                                onValueChange = { v -> onUpdateProManual { it.copy(iso = v.toInt()) } },
                                valueRange = 100f..3200f
                            )
                        } else {
                            Slider(
                                value = uiState.exposureEv,
                                onValueChange = onSetExposureEv,
                                valueRange = -3f..3f
                            )
                        }
                    }
                }
                else -> {}
            }

            // Zoom Pills (0.5x, 1x, 2x, 3x, 5x, 10x)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.5f, 1f, 2f, 3f, 5f, 10f).forEach { z ->
                    val selected = kotlin.math.abs(uiState.zoomRatio - z) < 0.25f
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.16f))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetZoom(z)
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        val txt = if (z < 1f) ".5×" else "${z.toInt()}×"
                        Text(txt, color = if (selected) Color.Black else Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Scrollable Mode Carousel
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(CaptureMode.carouselModes, key = { it.id }) { m ->
                    val isSelected = uiState.activeMode.id == m.id
                    Text(
                        text = m.label.uppercase(),
                        color = if (isSelected) LeicaRed else Color.White.copy(alpha = 0.72f),
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                        modifier = Modifier
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectMode(m)
                            }
                            .padding(vertical = 4.dp)
                    )
                }
            }

            // Shutter & Gallery & Flip Camera Dock
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery button
                IconButton(
                    onClick = {
                        val uri = uiState.lastCapturedUri
                        val intent = if (uri != null) {
                            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } else {
                            Intent(Intent.ACTION_VIEW).setType("image/*")
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
                }

                // Tactile Shutter / Video Record Button
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTriggerCapture()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val innerColor = when {
                        isRecording -> LeicaRed
                        uiState.activeMode.isVideo -> LeicaRed
                        else -> Color.White
                    }
                    val innerShape = if (isRecording) RoundedCornerShape(8.dp) else CircleShape
                    val innerSize = if (isRecording) 30.dp else 60.dp
                    Box(
                        modifier = Modifier
                            .size(innerSize)
                            .clip(innerShape)
                            .background(innerColor)
                    )
                }

                // Switch Front/Back Camera
                IconButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Flip Camera", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun LiveHistogramWidget(telemetry: LiveScopeTelemetry) {
    Box(
        modifier = Modifier
            .width(108.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .padding(4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bins = telemetry.lumaBins
            val barW = size.width / bins.size.coerceAtLeast(1)
            for (i in bins.indices) {
                val h = bins[i].coerceIn(0f, 1f) * size.height
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(i * barW + barW * 0.5f, size.height),
                    end = Offset(i * barW + barW * 0.5f, size.height - h),
                    strokeWidth = barW.coerceAtLeast(1.5f)
                )
            }
        }
    }
}

@Composable
private fun HudBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}
