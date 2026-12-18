package com.copiloto.sena

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class CopilotoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        VoiceIO.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Copiloto activo", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        const val CHANNEL_ID = "copiloto"
    }
}
