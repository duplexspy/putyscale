package com.putyscale.app.service

import com.putyscale.app.domain.repository.ClipRepository
import com.putyscale.app.domain.repository.ModelRepository

/**
 * Dependency bridge implemented by `PutyScaleApp` so [ProcessingService] can access
 * repositories cleanly without circular imports or third-party DI overhead.
 */
interface ProcessingHost {
    val modelRepository: ModelRepository
    val clipRepository: ClipRepository
}
