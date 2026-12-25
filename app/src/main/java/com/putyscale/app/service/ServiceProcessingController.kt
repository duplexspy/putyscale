package com.putyscale.app.service

import android.content.Context
import com.putyscale.app.domain.model.ProcessingJobRequest
import com.putyscale.app.domain.model.ProcessingProgress
import com.putyscale.app.domain.repository.ProcessingController
import kotlinx.coroutines.flow.StateFlow

/**
 * [ProcessingController] implementation delegating lifecycle work to [ProcessingService].
 */
class ServiceProcessingController(
    context: Context
) : ProcessingController {
    private val appContext: Context = context.applicationContext

    override val progress: StateFlow<ProcessingProgress> = ProcessingService.progressFlow

    override fun enqueueJob(request: ProcessingJobRequest) {
        ProcessingService.enqueue(appContext, request)
    }

    override fun pauseOrResume() {
        ProcessingService.togglePause()
    }

    override fun cancel() {
        ProcessingService.cancel(appContext)
    }
}
