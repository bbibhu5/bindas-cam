package com.bindascam

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entrypoint enabling Hilt dependency injection across Bindas Cam.
 */
@HiltAndroidApp
class BindasCamApp : Application()
