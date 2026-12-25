package com.putyscale.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.putyscale.app.di.AppContainer
import com.putyscale.app.domain.repository.ClipRepository
import com.putyscale.app.domain.repository.ModelRepository
import com.putyscale.app.service.ProcessingHost

open class PutyScaleApp : Application(), ProcessingHost {

    lateinit var container: AppContainer
        private set

    override val modelRepository: ModelRepository
        get() = container.modelRepository

    override val clipRepository: ClipRepository
        get() = container.clipRepository

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val processingChannel = NotificationChannel(
                CHANNEL_PROCESSING,
                getString(R.string.notification_channel_processing),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_processing_desc)
                setShowBadge(false)
            }
            val downloadChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                getString(R.string.notification_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_downloads_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(processingChannel)
            nm.createNotificationChannel(downloadChannel)
        }
    }

    companion object {
        const val CHANNEL_PROCESSING = "putyscale_processing"
        const val CHANNEL_DOWNLOADS = "putyscale_downloads"
    }
}
