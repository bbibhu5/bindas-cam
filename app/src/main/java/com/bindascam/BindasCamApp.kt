package com.bindascam

import android.app.Application
import android.os.Environment
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraXConfig
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Application entrypoint enabling Hilt DI and explicit CameraX Camera2Config
 * (avoids R8 reflection failures on release builds across Android 12–18).
 */
@HiltAndroidApp
class BindasCamApp : Application(), CameraXConfig.Provider {

    override fun onCreate() {
        super.onCreate()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
                dir.mkdirs()
                File(dir, "bindascam_last_crash.txt").writeText(sw.toString())
            }
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun getCameraXConfig(): CameraXConfig = Camera2Config.defaultConfig()
}
