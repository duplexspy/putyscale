package com.putyscale.app.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.putyscale.app.PutyScaleApp
import com.putyscale.app.R
import com.putyscale.app.domain.model.ProcessingJobRequest
import com.putyscale.app.domain.model.ProcessingProgress
import com.putyscale.app.domain.model.ProcessingStage
import com.putyscale.app.domain.model.ThermalLevel
import com.putyscale.app.media.SpeedRampMath
import com.putyscale.app.media.VideoProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.roundToInt

/**
 * Foreground [LifecycleService] executing queued upscaling and Twixtor interpolation jobs
 * with API 26–35 compatible foreground types, partial WakeLock, thermal throttling,
 * and Pause/Resume/Cancel notification controls.
 */
class ProcessingService : LifecycleService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var thermalGuard: ThermalGuard
    private var workerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var activeJobJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        thermalGuard = ThermalGuard(this)
        thermalGuard.start()
        serviceScope.launch {
            thermalGuard.level.collect { level ->
                val current = _progressFlow.value
                if (current.isActive && current.thermalLevel != level) {
                    _progressFlow.value = current.copy(thermalLevel = level)
                    updateNotification(_progressFlow.value)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_TOGGLE_PAUSE -> {
                togglePauseInternal()
                return START_NOT_STICKY
            }
            ACTION_CANCEL -> {
                cancelInternal()
                return START_NOT_STICKY
            }
            else -> {
                startForegroundSafely(buildNotification(_progressFlow.value))
                ensureWorkerRunning()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activeJobJob?.cancel()
        workerJob?.cancel()
        releaseWakeLock()
        thermalGuard.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely(notification: Notification) {
        val fgsType = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (t: Throwable) {
            Log.w(TAG, "Primary foreground start failed (type=$fgsType), retrying with dataSync", t)
            val fallbackType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fallbackType)
            } catch (inner: Throwable) {
                Log.e(TAG, "Fallback startForeground failed", inner)
            }
        }
    }

    private fun ensureWorkerRunning() {
        if (workerJob?.isActive == true) return
        workerJob = serviceScope.launch {
            acquireWakeLock()
            try {
                while (true) {
                    val nextRequest = jobQueue.poll() ?: break
                    runSingleJob(nextRequest)
                }
            } finally {
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
            }
        }
    }

    private suspend fun runSingleJob(request: ProcessingJobRequest) {
        val host = application as? ProcessingHost
        if (host == null) {
            val failedState = ProcessingProgress(
                jobId = request.jobId,
                isActive = false,
                stage = ProcessingStage.FAILED,
                inputLabel = request.input.displayName,
                errorMessage = "Processing host is not configured on Application."
            )
            _progressFlow.value = failedState
            updateNotification(failedState)
            return
        }

        _isPausedFlow.value = false
        cancelRequested = false
        val estimate = SpeedRampMath.estimateOutput(
            input = request.input,
            mode = request.mode,
            upscaleConfig = request.upscaleConfig,
            twixtorConfig = request.twixtorConfig
        )
        val initialProgress = ProcessingProgress(
            jobId = request.jobId,
            isActive = true,
            isPaused = false,
            stage = ProcessingStage.PREPARING,
            progress = 0f,
            thermalLevel = thermalGuard.refresh(),
            inputLabel = request.input.displayName,
            outputLabel = estimate.summaryLabel
        )
        _progressFlow.value = initialProgress
        updateNotification(initialProgress)

        val processor = VideoProcessor(applicationContext, host.modelRepository)
        var lastNotifyMs = 0L

        val job = serviceScope.launch {
            try {
                val clip = processor.process(
                    request = request,
                    onUpdate = { update ->
                        val paused = _isPausedFlow.value
                        val state = _progressFlow.value.copy(
                            isActive = true,
                            isPaused = paused,
                            stage = if (paused) ProcessingStage.PAUSED else update.stage,
                            progress = update.progress,
                            processedFrames = update.processedFrames,
                            totalFrames = update.totalFrames,
                            currentFps = update.currentFps,
                            etaSeconds = update.etaSeconds,
                            thermalLevel = thermalGuard.level.value,
                            outputLabel = update.outputLabel.ifBlank { estimate.summaryLabel },
                            errorMessage = null
                        )
                        _progressFlow.value = state
                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= NOTIFY_INTERVAL_MS || update.stage == ProcessingStage.COMPLETED) {
                            lastNotifyMs = now
                            updateNotification(state)
                        }
                    },
                    waitIfPaused = {
                        while (true) {
                            if (_isPausedFlow.value) {
                                val pausedState = _progressFlow.value.copy(
                                    isPaused = true,
                                    stage = ProcessingStage.PAUSED
                                )
                                _progressFlow.value = pausedState
                                updateNotification(pausedState)
                                _isPausedFlow.first { !it }
                            } else if (request.engineSettings.thermalGuardEnabled && thermalGuard.shouldAutoPause()) {
                                val hotState = _progressFlow.value.copy(
                                    isPaused = true,
                                    stage = ProcessingStage.PAUSED,
                                    thermalLevel = ThermalLevel.CRITICAL
                                )
                                _progressFlow.value = hotState
                                updateNotification(hotState)
                                delay(2_000L)
                                thermalGuard.refresh()
                            } else {
                                break
                            }
                        }
                    },
                    throttleDelayMs = {
                        if (request.engineSettings.thermalGuardEnabled) {
                            thermalGuard.throttleDelayMs()
                        } else {
                            0L
                        }
                    }
                )

                host.clipRepository.insertClip(clip)
                val completedState = ProcessingProgress(
                    jobId = request.jobId,
                    isActive = false,
                    isPaused = false,
                    stage = ProcessingStage.COMPLETED,
                    progress = 1f,
                    processedFrames = _progressFlow.value.totalFrames,
                    totalFrames = _progressFlow.value.totalFrames,
                    currentFps = _progressFlow.value.currentFps,
                    etaSeconds = 0L,
                    thermalLevel = thermalGuard.level.value,
                    inputLabel = request.input.displayName,
                    outputLabel = clip.afterBadge
                )
                _progressFlow.value = completedState
                updateNotification(completedState)
            } catch (ce: CancellationException) {
                val cancelledState = ProcessingProgress(
                    jobId = request.jobId,
                    isActive = false,
                    isPaused = false,
                    stage = ProcessingStage.CANCELLED,
                    progress = _progressFlow.value.progress,
                    processedFrames = _progressFlow.value.processedFrames,
                    totalFrames = _progressFlow.value.totalFrames,
                    thermalLevel = thermalGuard.level.value,
                    inputLabel = request.input.displayName,
                    outputLabel = estimate.summaryLabel
                )
                _progressFlow.value = cancelledState
                updateNotification(cancelledState)
                if (!cancelRequested) throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Processing job ${request.jobId} failed", t)
                val failedState = ProcessingProgress(
                    jobId = request.jobId,
                    isActive = false,
                    isPaused = false,
                    stage = ProcessingStage.FAILED,
                    progress = _progressFlow.value.progress,
                    thermalLevel = thermalGuard.level.value,
                    inputLabel = request.input.displayName,
                    outputLabel = estimate.summaryLabel,
                    errorMessage = t.message ?: "Unexpected processing error"
                )
                _progressFlow.value = failedState
                updateNotification(failedState)
            }
        }
        activeJobJob = job
        activeJobRef = job
        job.join()
        activeJobJob = null
        if (activeJobRef === job) {
            activeJobRef = null
        }
    }

    private fun togglePauseInternal() {
        val current = _progressFlow.value
        if (!current.isActive) return
        val nextPaused = !_isPausedFlow.value
        _isPausedFlow.value = nextPaused
        val updated = current.copy(
            isPaused = nextPaused,
            stage = if (nextPaused) ProcessingStage.PAUSED else ProcessingStage.UPSCALE
        )
        _progressFlow.value = updated
        updateNotification(updated)
    }

    private fun cancelInternal() {
        cancelRequested = true
        jobQueue.clear()
        _isPausedFlow.value = false
        activeJobJob?.cancel()
        activeJobRef?.cancel()
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:ProcessingLock")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed acquiring WakeLock", t)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Throwable) {
        }
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        } catch (_: Throwable) {
        }
    }

    private fun updateNotification(state: ProcessingProgress) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
        } catch (se: SecurityException) {
            Log.w(TAG, "Notification permission missing", se)
        }
    }

    private fun buildNotification(state: ProcessingProgress): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                REQ_OPEN_APP,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val percent = (state.progress.coerceIn(0f, 1f) * 100f).roundToInt()
        val title = when (state.stage) {
            ProcessingStage.COMPLETED -> "PutyScale · Complete"
            ProcessingStage.FAILED -> "PutyScale · Failed"
            ProcessingStage.CANCELLED -> "PutyScale · Cancelled"
            ProcessingStage.PAUSED -> "PutyScale · Paused ($percent%)"
            else -> "PutyScale · ${state.stage.label} ($percent%)"
        }

        val detail = when (state.stage) {
            ProcessingStage.COMPLETED -> "${state.inputLabel} -> ${state.outputLabel}".trim()
            ProcessingStage.FAILED -> state.errorMessage ?: "Processing failed"
            ProcessingStage.CANCELLED -> "Job cancelled"
            else -> {
                val fpsPart = if (state.currentFps > 0.05f) String.format("%.1f fps", state.currentFps) else "starting"
                val etaPart = if (state.etaSeconds > 0L) "ETA ${formatEta(state.etaSeconds)}" else ""
                val framePart = if (state.totalFrames > 0) "${state.processedFrames}/${state.totalFrames}" else ""
                listOf(framePart, fpsPart, etaPart).filter { it.isNotBlank() }.joinToString(" · ")
            }
        }

        val builder = NotificationCompat.Builder(this, PutyScaleApp.CHANNEL_PROCESSING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(detail.ifBlank { state.inputLabel })
            .setOnlyAlertOnce(true)
            .setOngoing(state.isActive)
            .setAutoCancel(!state.isActive)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)

        if (state.isActive) {
            builder.setProgress(1000, (state.progress.coerceIn(0f, 1f) * 1000f).roundToInt(), false)

            val pauseIntent = Intent(this, ProcessingService::class.java).apply {
                action = ACTION_TOGGLE_PAUSE
            }
            val pausePending = PendingIntent.getService(
                this,
                REQ_PAUSE,
                pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val pauseLabel = if (state.isPaused) "Resume" else "Pause"
            builder.addAction(0, pauseLabel, pausePending)

            val cancelIntent = Intent(this, ProcessingService::class.java).apply {
                action = ACTION_CANCEL
            }
            val cancelPending = PendingIntent.getService(
                this,
                REQ_CANCEL,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Cancel", cancelPending)
        }

        return builder.build()
    }

    private fun formatEta(seconds: Long): String {
        val m = seconds / 60L
        val s = seconds % 60L
        return if (m > 0L) "${m}m ${s}s" else "${s}s"
    }

    companion object {
        private const val TAG = "ProcessingService"
        private const val NOTIFICATION_ID = 4041
        private const val NOTIFY_INTERVAL_MS = 350L
        private const val WAKELOCK_TIMEOUT_MS = 30L * 60L * 1000L

        private const val ACTION_START = "com.putyscale.app.action.START_PROCESSING"
        private const val ACTION_TOGGLE_PAUSE = "com.putyscale.app.action.TOGGLE_PAUSE"
        private const val ACTION_CANCEL = "com.putyscale.app.action.CANCEL_PROCESSING"

        private const val REQ_OPEN_APP = 100
        private const val REQ_PAUSE = 101
        private const val REQ_CANCEL = 102

        private val _progressFlow = MutableStateFlow(ProcessingProgress())
        val progressFlow: StateFlow<ProcessingProgress> = _progressFlow.asStateFlow()

        private val _isPausedFlow = MutableStateFlow(false)
        private val jobQueue = ConcurrentLinkedQueue<ProcessingJobRequest>()

        @Volatile
        private var cancelRequested = false

        @Volatile
        private var activeJobRef: Job? = null

        fun enqueue(context: Context, request: ProcessingJobRequest) {
            jobQueue.add(request)
            val intent = Intent(context.applicationContext, ProcessingService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }

        fun togglePause() {
            val current = _progressFlow.value
            if (!current.isActive) return
            val nextPaused = !_isPausedFlow.value
            _isPausedFlow.value = nextPaused
            _progressFlow.value = current.copy(
                isPaused = nextPaused,
                stage = if (nextPaused) ProcessingStage.PAUSED else ProcessingStage.UPSCALE
            )
        }

        fun cancel(context: Context? = null) {
            cancelRequested = true
            jobQueue.clear()
            _isPausedFlow.value = false
            activeJobRef?.cancel()
            if (context != null && _progressFlow.value.isActive) {
                val intent = Intent(context.applicationContext, ProcessingService::class.java).apply {
                    action = ACTION_CANCEL
                }
                try {
                    context.applicationContext.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }
    }
}
