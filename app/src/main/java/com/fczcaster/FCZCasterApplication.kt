package com.fczcaster

import android.app.Application
import com.fczcaster.core.common.AppLogger
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FCZCasterApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AppLogger.e("FCZCaster", "Uncaught exception in ${thread.name}", throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
        AppLogger.i("FCZCaster", "Application started")
    }
}
