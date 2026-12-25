package com.bindascam.ui.screens

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bindascam.camera.core.CameraEngine
import com.bindascam.data.CameraAppSettings
import com.bindascam.domain.lut.XmpPresetParser
import com.bindascam.domain.model.CaptureMode
import com.bindascam.domain.model.ColorGradeConfig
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
import kotlin.math.abs
import kotlin.math.atan2

/**
 * AGC Camera-inspired edge-to-edge Bindas Cam viewfinder screen.
 * Features TextureView-backed CameraX preview (crash-proof on Android 12–18),
 * live accelerometer horizon level coach, quick LUT strip, quick settings sheet,
 * countdown overlay, compact EV slider, pro manual controls, and mode carousel.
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
    onToggleLutStrip: () -> Unit,
    onApplyQuickLook: (ColorGradeConfig) -> Unit,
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
    onCameraError: (String) -> Unit,
    onOpenColorGrading: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var focusRingPoint by remember { mutableStateOf<Offset?>(null) }
    var showQuickSheet by remember { mutableStateOf(false) }
    var rollDegrees by remember { mutableFloatStateOf(0f) }

    // AGC-inspired live accelerometer horizon level sensor (cleanly unregistered on dispose)
    DisposableEffect(settings.showHorizonLevel) {
        if (!settings.showHorizonLevel) {
            rollDegrees = 0f
            return@DisposableEffect onDispose {}
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val ax = event.values[0]
                val ay = event.values[1]
                val angle = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
                rollDegrees = rollDegrees * 0.8f + angle * 0.2f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (accel != null) {
            runCatching { sm.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI) }
        }
        onDispose {
            runCatching { sm?.unregisterListener(listener) }
        }
    }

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
            flashMode = uiState.flashMode,
            onError = onCameraError
        )
    }

    val activeCap = uiState.cameras.firstOrNull { it.isFrontFacing == uiState.useFrontCamera }
        ?: uiState.cameras.firstOrNull()
    val minZoom = activeCap?.minZoomRatio ?: 1.0f
    val maxZoom = (activeCap?.maxZoomRatio ?: 8.0f).coerceAtLeast(2.0f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Apply live LUT / color grading GPU RenderEffect whenever colorGrade changes
        LaunchedEffect(uiState.colorGrade, previewViewRef) {
            previewViewRef?.let { pv ->
                LiveViewfinderEffect.applyToPreviewView(pv, uiState.colorGrade)
            }
        }

        // 1. Live CameraX PreviewView (4:3 framing for Photo modes, full-bleed 16:9 for Video modes)
        val viewfinderModifier = if (uiState.activeMode.isVideo) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .align(Alignment.Center)
        }

        Box(modifier = viewfinderModifier) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewRef = this
                }
            },
            update = { pv ->
                LiveViewfinderEffect.applyToPreviewView(pv, uiState.colorGrade)
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(uiState.zoomRatio, minZoom, maxZoom) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            onSetZoom((uiState.zoomRatio * zoomChange).coerceIn(minZoom, maxZoom))
                        }
                    }
                }
                .pointerInput(uiState.aeAfLocked) {
                    detectTapGestures(
                        onTap = { offset ->
                            if (showQuickSheet) {
                                showQuickSheet = false
                            } else {
                                focusRingPoint = offset
                                previewViewRef?.let { pv -> cameraEngine.focusAt(pv, offset.x, offset.y, lockAeAf = false) }
                            }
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

        // 2. Composition Grid, Live Horizon Level Coach & Focus Ring Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val gridColor = Color.White.copy(alpha = 0.28f)
            when (settings.gridOverlay) {
                GridOverlayMode.RULE_OF_THIRDS -> {
                    drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
                }
                GridOverlayMode.GOLDEN_RATIO -> {
                    val g1 = 0.382f
                    val g2 = 0.618f
                    drawLine(gridColor, Offset(w * g1, 0f), Offset(w * g1, h), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(w * g2, 0f), Offset(w * g2, h), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(0f, h * g1), Offset(w, h * g1), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(0f, h * g2), Offset(w, h * g2), strokeWidth = 1.5f)
                }
                GridOverlayMode.DIAGONAL -> {
                    drawLine(gridColor, Offset(0f, 0f), Offset(w, h), strokeWidth = 1.5f)
                    drawLine(gridColor, Offset(w, 0f), Offset(0f, h), strokeWidth = 1.5f)
                }
                GridOverlayMode.NONE -> Unit
            }

            // AGC-inspired live tilting horizon level indicator
            if (settings.showHorizonLevel) {
                val isLevel = abs(rollDegrees) <= 1.5f
                val levelColor = if (isLevel) ScopeEmerald else Color.White.copy(alpha = 0.72f)
                val cx = w / 2f
                val cy = h / 2f
                // Fixed center reference ticks
                drawLine(Color.White.copy(alpha = 0.45f), Offset(cx - 56f, cy), Offset(cx - 34f, cy), strokeWidth = 2f)
                drawLine(Color.White.copy(alpha = 0.45f), Offset(cx + 34f, cy), Offset(cx + 56f, cy), strokeWidth = 2f)
                // Dynamic horizon bar
                rotate(degrees = -rollDegrees.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
                    drawLine(levelColor, Offset(cx - 30f, cy), Offset(cx + 30f, cy), strokeWidth = if (isLevel) 3.5f else 2.2f)
                }
            }

            // Live optical vignette preview inside the 4:3 viewfinder
            if (uiState.colorGrade.vignetteAmount > 0.02f) {
                val vigAlpha = (uiState.colorGrade.vignetteAmount * 0.72f).coerceIn(0f, 0.75f)
                drawRect(
                    brush = Brush.radialGradient(
                        0.55f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = vigAlpha),
                        center = Offset(w / 2f, h / 2f),
                        radius = maxOf(w, h) * 0.75f
                    )
                )
            }

            // Focus ring
            focusRingPoint?.let { pt ->
                val ringColor = if (uiState.aeAfLocked) HasselbladAmber else SonyCyan
                drawCircle(
                    color = ringColor,
                    radius = 44f,
                    center = pt,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
                )
            }
        }
        } // end 4:3 / 16:9 viewfinder Box

        // 3. Cinema 2.39:1 Anamorphic Letterbox Bars
        if (uiState.activeMode is CaptureMode.Cinema && uiState.activeMode.aspect239) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(Color.Black)
                    .align(Alignment.TopCenter)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(Color.Black)
                    .align(Alignment.BottomCenter)
            )
        }

        // 4. AGC-Style Top Quick Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .background(Color.Black.copy(alpha = 0.50f), RoundedCornerShape(24.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .align(Alignment.TopCenter),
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

            // AGC Quick Settings Drawer Toggle
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (showQuickSheet) SonyCyan.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f))
                    .clickable { showQuickSheet = !showQuickSheet }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Quick", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Quick Settings", tint = Color.White, modifier = Modifier.size(16.dp))
            }

            // AGC Quick LUT Toggle Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (uiState.showLutStrip || uiState.activeLutName.isNotBlank()) LeicaRed.copy(alpha = 0.35f)
                        else Color.White.copy(alpha = 0.12f)
                    )
                    .clickable(onClick = onToggleLutStrip)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = "LUT Strip", tint = Color.White, modifier = Modifier.size(15.dp))
                Text(
                    text = uiState.activeLutName.ifBlank { "LUT" }.take(10),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            IconButton(onClick = onOpenColorGrading) {
                Icon(Icons.Rounded.Tune, contentDescription = "Studio Color Grading", tint = SonyCyan)
            }

            IconButton(onClick = onOpenPresets) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Presets", tint = HasselbladAmber)
            }

            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White)
            }
        }

        // 5. Live Scopes HUD (Histogram, Peaking, Zebra, AE/AF Lock, Thermal Warning)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 66.dp, end = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (settings.showHistogram) {
                LiveHistogramMiniCard(telemetry = telemetry)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (settings.aiUpscaleFactor > 1) ScopeEmerald.copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.60f))
                    .clickable {
                        val next = when (settings.aiUpscaleFactor) {
                            8 -> 1
                            1 -> 2
                            2 -> 4
                            else -> 8
                        }
                        onUpdateSettings { it.copy(aiUpscaleFactor = next) }
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (settings.aiUpscaleFactor > 1) "AI ${settings.aiUpscaleFactor}× SR" else "AI SR: OFF",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (uiState.aeAfLocked) {
                HudBadge(text = "AE/AF LOCK", color = HasselbladAmber)
            }
            if (settings.showZebra && telemetry.overexposedFraction > 0.01f) {
                HudBadge(text = "ZEBRA ${(telemetry.overexposedFraction * 100).toInt()}%", color = LeicaRed)
            }
            if (settings.showFocusPeaking) {
                HudBadge(text = "PEAK ${telemetry.focusSharpnessScore.toInt()}%", color = ScopeEmerald)
            }
            if (uiState.thermalWarning) {
                HudBadge(text = "THERMAL GUARD", color = LeicaRed)
            }
        }

        // 6. AGC-Style Quick Settings Overlay Sheet
        if (showQuickSheet) {
            QuickSettingsCard(
                uiState = uiState,
                settings = settings,
                onCycleFlash = onCycleFlash,
                onCycleTimer = onCycleTimer,
                onUpdateSettings = onUpdateSettings,
                onDismiss = { showQuickSheet = false },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 66.dp, start = 14.dp, end = 14.dp)
            )
        }

        // 7. AGC-Style Countdown Overlay (3 · 2 · 1)
        if (uiState.countdownRemaining > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(120.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(2.dp, HasselbladAmber, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${uiState.countdownRemaining}",
                    color = Color.White,
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 8. Non-blocking Processing Indicator Pill
        if (uiState.isCapturing && uiState.countdownRemaining == 0) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = LeicaRed, strokeWidth = 2.5.dp)
                Text(
                    text = uiState.captureProgressLabel ?: "Processing...",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 9. Bottom Controls Stack (Mode HUDs, Quick LUT Strip, Lens Zoom Pills, Shutter Row, Mode Carousel)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.58f))
                .navigationBarsPadding()
                .padding(top = 8.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Mode-specific interactive HUDs
            when (val mode = uiState.activeMode) {
                is CaptureMode.Portrait -> PortraitHud(mode = mode, onUpdate = onUpdatePortrait)
                is CaptureMode.LensStyle -> OpticalStyleHud(active = uiState.activeStyle, onSelect = onSelectStyle)
                is CaptureMode.ProManual -> ProManualHud(mode = mode, ev = uiState.exposureEv, onEvChange = onSetExposureEv, onUpdate = onUpdateProManual)
                is CaptureMode.Astro -> Astro500RuleHud(mode = mode)
                else -> {
                    // Compact EV Exposure Compensation slider pill
                    if (uiState.exposureEv != 0f || focusRingPoint != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "EV ${String.format("%+.1f", uiState.exposureEv)}",
                                color = HasselbladAmber,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(60.dp)
                            )
                            Slider(
                                value = uiState.exposureEv,
                                onValueChange = onSetExposureEv,
                                valueRange = -3f..3f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // AGC-Style Quick LUT Selector Strip
            if (uiState.showLutStrip) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(XmpPresetParser.agcQuickLooks) { look ->
                        val selected = uiState.colorGrade.name == look.name
                        FilterChip(
                            selected = selected,
                            onClick = { onApplyQuickLook(look) },
                            label = { Text(look.name, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }

            // AGC-Style Dynamic Lens / Zoom Selector Pills
            val zoomStops = remember(minZoom, maxZoom) {
                buildList {
                    if (minZoom <= 0.7f) add(0.6f)
                    add(1.0f)
                    if (maxZoom >= 2.0f) add(2.0f)
                    if (maxZoom >= 5.0f) add(5.0f)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                zoomStops.forEach { stop ->
                    val selected = abs(uiState.zoomRatio - stop) < 0.25f
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.16f))
                            .clickable { onSetZoom(stop) }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (stop < 1f) "${stop}x" else "${stop.toInt()}x",
                            color = if (selected) Color.Black else Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Shutter Row (Gallery, Shutter, Flip Camera)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                type = "image/*"
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Gallery", tint = Color.White)
                }

                // Pro Tactile Shutter Button
                val isVideoMode = uiState.activeMode.isVideo
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(if (isRecording) RoundedCornerShape(12.dp) else CircleShape)
                        .background(if (isVideoMode) LeicaRed else Color.White)
                        .clickable(enabled = !uiState.isCapturing) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTriggerCapture()
                        }
                )

                IconButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                }
            }

            // Scrollable Mode Carousel
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(CaptureMode.carouselModes) { mode ->
                    val selected = uiState.activeMode.id == mode.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) LeicaRed else Color.Transparent)
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (mode.experimental) "${mode.label} β" else mode.label,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingsCard(
    uiState: CameraUiState,
    settings: CameraAppSettings,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onUpdateSettings: ((CameraAppSettings) -> CameraAppSettings) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xEE12151C),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Quick Controls", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = uiState.flashMode != FlashMode.OFF,
                        onClick = onCycleFlash,
                        label = { Text("Flash: ${uiState.flashMode.label}") }
                    )
                }
                item {
                    FilterChip(
                        selected = uiState.timerSeconds > 0,
                        onClick = onCycleTimer,
                        label = { Text(if (uiState.timerSeconds == 0) "Timer: Off" else "Timer: ${uiState.timerSeconds}s") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.gridOverlay != GridOverlayMode.NONE,
                        onClick = {
                            val next = when (settings.gridOverlay) {
                                GridOverlayMode.NONE -> GridOverlayMode.RULE_OF_THIRDS
                                GridOverlayMode.RULE_OF_THIRDS -> GridOverlayMode.GOLDEN_RATIO
                                GridOverlayMode.GOLDEN_RATIO -> GridOverlayMode.DIAGONAL
                                GridOverlayMode.DIAGONAL -> GridOverlayMode.NONE
                            }
                            onUpdateSettings { it.copy(gridOverlay = next) }
                        },
                        label = { Text("Grid: ${settings.gridOverlay.label}") }
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = settings.showHistogram,
                        onClick = { onUpdateSettings { it.copy(showHistogram = !it.showHistogram) } },
                        label = { Text("Histogram") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.showHorizonLevel,
                        onClick = { onUpdateSettings { it.copy(showHorizonLevel = !it.showHorizonLevel) } },
                        label = { Text("Level Coach") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.aiUpscaleFactor > 1,
                        onClick = {
                            val next = when (settings.aiUpscaleFactor) {
                                1 -> 2
                                2 -> 4
                                4 -> 8
                                else -> 1
                            }
                            onUpdateSettings { it.copy(aiUpscaleFactor = next) }
                        },
                        label = { Text(if (settings.aiUpscaleFactor <= 1) "AI SR: Off" else "AI SR: ${settings.aiUpscaleFactor}×") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.watermarkEnabled,
                        onClick = { onUpdateSettings { it.copy(watermarkEnabled = !it.watermarkEnabled) } },
                        label = { Text("Watermark") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.showFocusPeaking,
                        onClick = { onUpdateSettings { it.copy(showFocusPeaking = !it.showFocusPeaking) } },
                        label = { Text("Peaking") }
                    )
                }
                item {
                    FilterChip(
                        selected = settings.showZebra,
                        onClick = { onUpdateSettings { it.copy(showZebra = !it.showZebra) } },
                        label = { Text("Zebra") }
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveHistogramMiniCard(telemetry: LiveScopeTelemetry) {
    Box(
        modifier = Modifier
            .width(104.dp)
            .height(42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
            .padding(4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bins = telemetry.lumaBins
            if (bins.isNotEmpty()) {
                val barW = size.width / bins.size
                bins.forEachIndexed { idx, v ->
                    val barH = size.height * v.coerceIn(0f, 1f)
                    drawLine(
                        color = SonyCyan.copy(alpha = 0.85f),
                        start = Offset(idx * barW, size.height),
                        end = Offset(idx * barW, size.height - barH),
                        strokeWidth = barW.coerceAtLeast(1.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HudBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.88f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PortraitHud(
    mode: CaptureMode.Portrait,
    onUpdate: ((CaptureMode.Portrait) -> CaptureMode.Portrait) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "f/${String.format("%.1f", mode.apertureFStop)}",
                color = HasselbladAmber,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.width(52.dp)
            )
            Slider(
                value = mode.apertureFStop,
                onValueChange = { v -> onUpdate { it.copy(apertureFStop = v) } },
                valueRange = 1.4f..16f,
                modifier = Modifier.weight(1f)
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(StudioLightRig.entries) { rig ->
                FilterChip(
                    selected = mode.relightRig == rig,
                    onClick = { onUpdate { it.copy(relightRig = rig) } },
                    label = { Text(rig.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@Composable
private fun OpticalStyleHud(
    active: OpticalLensStyle,
    onSelect: (OpticalLensStyle) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(OpticalLensStyle.entries) { style ->
            FilterChip(
                selected = active == style,
                onClick = { onSelect(style) },
                label = { Text(style.label) }
            )
        }
    }
}

@Composable
private fun ProManualHud(
    mode: CaptureMode.ProManual,
    ev: Float,
    onEvChange: (Float) -> Unit,
    onUpdate: ((CaptureMode.ProManual) -> CaptureMode.ProManual) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("ISO ${if (mode.autoExposure) "AUTO" else mode.iso}", color = SonyCyan, style = MaterialTheme.typography.labelMedium)
            val shutterDenom = (1_000_000_000L / mode.shutterNs.coerceAtLeast(1L)).coerceAtLeast(1L)
            Text("S ${if (mode.autoExposure) "AUTO" else "1/${shutterDenom}s"}", color = HasselbladAmber, style = MaterialTheme.typography.labelMedium)
            Text("WB ${mode.whiteBalanceKelvin}K", color = Color.White, style = MaterialTheme.typography.labelMedium)
            Text("EV ${String.format("%+.1f", ev)}", color = ScopeEmerald, style = MaterialTheme.typography.labelMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ISO", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
            Slider(
                value = mode.iso.toFloat(),
                onValueChange = { v -> onUpdate { it.copy(autoExposure = false, iso = v.toInt()) } },
                valueRange = 100f..6400f,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text("MF", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(26.dp))
            Slider(
                value = mode.manualFocusDistance,
                onValueChange = { v -> onUpdate { it.copy(autoFocus = v <= 0.05f, manualFocusDistance = v) } },
                valueRange = 0f..10f,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun Astro500RuleHud(mode: CaptureMode.Astro) {
    val maxSec = ComputationalPhotoPipeline.calculateAstro500RuleSeconds(mode.focalLengthMmEq)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("500-Rule Max: ${String.format("%.1fs", maxSec)} (${mode.focalLengthMmEq.toInt()}mm)", color = SonyCyan, style = MaterialTheme.typography.labelMedium)
        Text("Stack: ${mode.totalFrames}f ${mode.stackMode.name}", color = HasselbladAmber, style = MaterialTheme.typography.labelMedium)
    }
}
