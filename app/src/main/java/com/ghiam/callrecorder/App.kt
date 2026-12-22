package com.ghiam.callrecorder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Conscrypt cho TLS của ADB không dây
        java.security.Security.insertProviderAt(org.conscrypt.Conscrypt.newProvider(), 1)
        com.ghiam.callrecorder.adb.AdbShell.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RECORDING, "Đang ghi âm", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Thông báo", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        const val CH_RECORDING = "recording"
        const val CH_ALERT = "alert"
    }
}
