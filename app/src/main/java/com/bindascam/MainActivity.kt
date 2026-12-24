package com.bindascam

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.bindascam.ui.screens.CameraScreen
import com.bindascam.ui.screens.ColorGradingSheet
import com.bindascam.ui.screens.OnboardingScreen
import com.bindascam.ui.screens.PresetsScreen
import com.bindascam.ui.screens.SettingsScreen
import com.bindascam.ui.theme.BindasCamTheme
import com.bindascam.ui.viewmodel.CameraViewModel
import com.bindascam.ui.viewmodel.CameraViewModelFactory

private enum class ActiveScreen { CAMERA, PRESETS, SETTINGS }

/**
 * Single-activity Compose entrypoint for Bindas Cam (zero Hilt, AGC-inspired stability).
 * Uses explicit [CameraViewModelFactory] backed by [BindasCamApp.container].
 */
class MainActivity : ComponentActivity() {

    private val vm: CameraViewModel by lazy {
        val factory = CameraViewModelFactory(application as BindasCamApp)
        ViewModelProvider(this, factory)[CameraViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        setContent {
            val uiState by vm.uiState.collectAsState()
            val settings by vm.settings.collectAsState()
            val userPresets by vm.userPresets.collectAsState()
            val telemetry by vm.scopeTelemetry.collectAsState()
            val isRecording by vm.isRecording.collectAsState()
            val context = LocalContext.current

            val snackbarHostState = remember { SnackbarHostState() }
            var activeScreen by remember { mutableStateOf(ActiveScreen.CAMERA) }
            var showColorSheet by remember { mutableStateOf(false) }

            var hasCameraPerm by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                )
            }
            var hasAudioPerm by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                )
            }

            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { grants ->
                hasCameraPerm = grants[Manifest.permission.CAMERA] == true ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                hasAudioPerm = grants[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                vm.updateSettings { it.copy(onboardingCompleted = true) }
            }

            fun requestAllPermissions() {
                val list = mutableListOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO
                )
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                    list.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    list.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                permLauncher.launch(list.toTypedArray())
            }

            LaunchedEffect(uiState.statusMessage) {
                val msg = uiState.statusMessage ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg)
                vm.clearStatusMessage()
            }

            BindasCamTheme(darkProTheme = settings.darkProTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!hasCameraPerm) {
                        OnboardingScreen(onGrantPermissionsAndStart = ::requestAllPermissions)
                    } else {
                        when (activeScreen) {
                            ActiveScreen.CAMERA -> CameraScreen(
                                uiState = uiState,
                                settings = settings,
                                telemetry = telemetry,
                                isRecording = isRecording,
                                cameraEngine = vm.cameraEngine,
                                hasAudioPermission = hasAudioPerm,
                                onSelectMode = vm::selectMode,
                                onSelectStyle = vm::selectOpticalStyle,
                                onToggleLutStrip = vm::toggleLutStrip,
                                onApplyQuickLook = vm::applyQuickLook,
                                onFlipCamera = vm::flipCamera,
                                onCycleFlash = vm::cycleFlash,
                                onCycleTimer = vm::cycleTimer,
                                onSetZoom = vm::setZoom,
                                onSetExposureEv = vm::setExposureEv,
                                onToggleAeAfLock = vm::toggleAeAfLock,
                                onUpdateProManual = vm::updateProManual,
                                onUpdatePortrait = vm::updatePortrait,
                                onUpdateSettings = vm::updateSettings,
                                onTriggerCapture = { vm.triggerCapture(hasAudioPerm) },
                                onCameraError = vm::reportError,
                                onOpenColorGrading = { showColorSheet = true },
                                onOpenPresets = { activeScreen = ActiveScreen.PRESETS },
                                onOpenSettings = { activeScreen = ActiveScreen.SETTINGS }
                            )

                            ActiveScreen.PRESETS -> PresetsScreen(
                                userPresets = userPresets,
                                onApplyPreset = vm::applyPreset,
                                onDeletePreset = vm::deletePreset,
                                onImportJson = vm::importPresetJson,
                                onBack = { activeScreen = ActiveScreen.CAMERA }
                            )

                            ActiveScreen.SETTINGS -> SettingsScreen(
                                settings = settings,
                                cameras = uiState.cameras,
                                onUpdateSettings = vm::updateSettings,
                                onBack = { activeScreen = ActiveScreen.CAMERA }
                            )
                        }

                        if (showColorSheet) {
                            ColorGradingSheet(
                                grade = uiState.colorGrade,
                                activeStyle = uiState.activeStyle,
                                activeLutName = uiState.activeLutName,
                                splitPreview = uiState.splitPreviewEnabled,
                                onSelectStyle = vm::selectOpticalStyle,
                                onUpdateGrade = vm::updateColorGrade,
                                onImportCubeLut = vm::importCubeLutFromUri,
                                onExportCubeLut = vm::exportMasterLut,
                                onToggleSplitPreview = vm::toggleSplitPreview,
                                onSavePreset = vm::saveCurrentAsPreset,
                                onDismiss = { showColorSheet = false }
                            )
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 110.dp)
                    )
                }
            }
        }
    }
}
