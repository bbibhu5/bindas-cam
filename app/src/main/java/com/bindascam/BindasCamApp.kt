package com.bindascam

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.Process
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraXConfig
import com.bindascam.camera.core.CameraEngine
import com.bindascam.camera.core.DeviceCapabilityProber
import com.bindascam.data.MediaStoreRepository
import com.bindascam.data.SettingsRepository
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Lightweight zero-codegen dependency container (AGC Camera style — zero Hilt/KSP reflection).
 */
class AppContainer(app: Application) {
    val cameraEngine: CameraEngine by lazy { CameraEngine(app) }
    val capabilityProber: DeviceCapabilityProber by lazy { DeviceCapabilityProber(app) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(app) }
    val mediaStoreRepository: MediaStoreRepository by lazy { MediaStoreRepository(app) }
}

/**
 * Bindas Cam Application entrypoint.
 * - Uses zero-codegen manual DI ([AppContainer]) so release builds never crash from Hilt/R8 stripping.
 * - Implements [CameraXConfig.Provider] directly for deterministic Camera2 initialization on Android 12–18.
 * - Installs an AGC-inspired failsafe crash catcher that logs to storage and opens [CrashActivity].
 */
class BindasCamApp : Application(), CameraXConfig.Provider {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        installFailsafeCrashHandler()
    }

    override fun getCameraXConfig(): CameraXConfig = Camera2Config.defaultConfig()

    private fun installFailsafeCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val trace = buildString {
                appendLine("Bindas Cam v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                appendLine("Thread: ${thread.name}")
                appendLine()
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                append(sw.toString())
            }
            runCatching {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
                dir.mkdirs()
                File(dir, "bindascam_last_crash.txt").writeText(trace)
            }
            val launched = runCatching {
                val intent = Intent(this, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(CrashActivity.EXTRA_TRACE, trace)
                }
                startActivity(intent)
                true
            }.getOrDefault(false)

            if (launched) {
                Process.killProcess(Process.myPid())
            } else {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}
