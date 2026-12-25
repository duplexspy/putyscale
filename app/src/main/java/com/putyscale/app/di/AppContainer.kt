package com.putyscale.app.di

import android.content.Context
import com.putyscale.app.data.local.PutyScaleDatabase
import com.putyscale.app.data.local.RoomClipRepository
import com.putyscale.app.data.models.ModelRepositoryImpl
import com.putyscale.app.data.settings.DataStoreSettingsRepository
import com.putyscale.app.domain.repository.ClipRepository
import com.putyscale.app.domain.repository.ModelRepository
import com.putyscale.app.domain.repository.ProcessingController
import com.putyscale.app.domain.repository.SettingsRepository
import com.putyscale.app.service.ServiceProcessingController

/**
 * Manual lightweight dependency container for PutyScale.
 * Keeps startup fast and avoids annotation-processor/DI version friction.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: PutyScaleDatabase by lazy {
        PutyScaleDatabase.getInstance(appContext)
    }

    val modelRepository: ModelRepository by lazy {
        ModelRepositoryImpl(appContext)
    }

    val clipRepository: ClipRepository by lazy {
        RoomClipRepository(database.clipDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(appContext)
    }

    val processingController: ProcessingController by lazy {
        ServiceProcessingController(appContext)
    }
}
