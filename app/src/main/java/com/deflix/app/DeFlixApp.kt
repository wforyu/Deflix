package com.deflix.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class DeFlixApp : Application() {
    companion object {
        lateinit var instance: DeFlixApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "deflix_player",
            "DeFlix Player",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Player notification"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }
}
