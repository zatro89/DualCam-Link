package com.example.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CaptureRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.network.ActiveOrientation
import com.example.network.CameraLensId
import com.example.network.CameraTelemetry
import com.example.network.OrientationLockMode
import com.example.network.PreviewFrame
import com.example.network.VideoProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

data class FocusResult(
    val normX: Float,
    val normY: Float,
    val locked: Boolean
)

/**
 * Core CameraX engine for the Camera Phone:
 * - Preview + VideoCapture (up to 4K/60fps & 1080p/60fps via Camera2Interop) + ImageAnalysis MJPEG feed
 * - Orientation lock (Auto / 16:9 / 9:16) with mid-recording freeze
 * - Direct MediaStore saving to DCIM/Camera (no post-recording review screen)
 * - Disconnect-independent recording failsafe
 */
class CameraEngineController(
    context: Context,
    private val onPreviewFrameReady: (PreviewFrame) -> Unit
) {
    companion object {
        private const val TAG = "CameraEngineController"
        private const val STREAM_TARGET_LONG_EDGE = 640
        private const val STREAM_JPEG_QUALITY = 66
        private const val MIN_FRAME_INTERVAL_MS = 48L // ~20 fps low-latency stream
    }

    private val appContext = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var cameraProvider: ProcessCameraProvider? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var surfaceProvider: Preview.SurfaceProvider? = null
    private var activeCamera: Camera? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var activeRecording: Recording? = null

    private var lensMap: Map<CameraLensId, ResolvedLensBinding> = emptyMap()
    private var activeLensId: CameraLensId = CameraLensId.BACK_MAIN
    private var activeProfile: VideoProfile? = null
    private var lastFrameEncodedMs: Long = 0L
    @Volatile
    private var lastAnalyzerRotationDeg: Int = 0

    private var countdownJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var recordingStartWallMs: Long = 0L
    private var telemetryPollJob: Job? = null

    private val orientationMonitor = OrientationMonitor(appContext) { resolved ->
        applyTargetRotation(resolved)
    }

    private val _telemetry = MutableStateFlow(
        CameraTelemetry(deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim())
    )
    val telemetry: StateFlow<CameraTelemetry> = _telemetry.asStateFlow()

    private val _savedEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val savedEvent: SharedFlow<String> = _savedEvent.asSharedFlow()

    private val _errorEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorEvent: SharedFlow<String> = _errorEvent.asSharedFlow()

    private val _focusResult = MutableSharedFlow<FocusResult>(extraBufferCapacity = 4)
    val focusResult: SharedFlow<FocusResult> = _focusResult.asSharedFlow()

    fun attach(owner: LifecycleOwner, previewSurfaceProvider: Preview.SurfaceProvider) {
        lifecycleOwner = owner
        surfaceProvider = previewSurfaceProvider
        orientationMonitor.start()
        startTelemetryPolling()

        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider
                lensMap = CameraCapabilitiesHelper.querySupportedLenses(provider)
                if (!lensMap.containsKey(activeLensId)) {
                    activeLensId = lensMap.keys.firstOrNull() ?: CameraLensId.BACK_MAIN
                }
                if (lifecycleOwner == null || surfaceProvider == null) return@addListener
                bindActiveCamera()
            }.onFailure { err ->
                Log.e(TAG, "Camera initialization failed", err)
                _errorEvent.tryEmit("Camera unavailable: ${err.localizedMessage ?: "unknown error"}")
            }
        }, mainExecutor)
    }

    /**
     * Unbinds CameraX use cases cleanly before PreviewView tears down its Surface,
     * preventing Surface freeAllBuffers / unknown buffer errors when navigating away.
     */
    fun detach() {
        orientationMonitor.stop()
        imageAnalysis?.clearAnalyzer()
        if (!_telemetry.value.isRecording) {
            runCatching { cameraProvider?.unbindAll() }
            activeCamera = null
            videoCapture = null
            imageAnalysis = null
        }
        surfaceProvider = null
        lifecycleOwner = null
    }

    fun updateConnectedControllerCount(count: Int) {
        _telemetry.update { it.copy(connectedControllers = count) }
    }

    fun setScreenDimmed(dimmed: Boolean) {
        _telemetry.update { it.copy(screenDimmed = dimmed) }
    }

    fun setOrientationLock(mode: OrientationLockMode) {
        if (_telemetry.value.isRecording) {
            _errorEvent.tryEmit("Orientation lock is frozen while recording")
            return
        }
        orientationMonitor.setLockMode(mode)
    }

    fun selectVideoProfile(profileId: String) {
        if (_telemetry.value.isRecording) {
            _errorEvent.tryEmit("Stop recording before changing resolution or FPS")
            return
        }
        val match = _telemetry.value.supportedProfiles.firstOrNull { it.id == profileId } ?: return
        if (activeProfile?.id == match.id) return
        activeProfile = match
        bindActiveCamera()
    }

    fun selectLens(lensId: CameraLensId) {
        if (_telemetry.value.isRecording) {
            _errorEvent.tryEmit("Stop recording before switching lenses")
            return
        }
        val targetBinding = lensMap[lensId] ?: return
        val previousBinding = lensMap[activeLensId]
        activeLensId = lensId

        // If switching between virtual zoom lenses on the same physical camera, smooth-zoom immediately
        if (previousBinding != null &&
            previousBinding.lensInfo.camera2Id == targetBinding.lensInfo.camera2Id &&
            targetBinding.initialZoomOverride != null &&
            activeCamera != null
        ) {
            setZoomRatio(targetBinding.initialZoomOverride)
            _telemetry.update { it.copy(activeLens = lensId) }
        } else {
            bindActiveCamera()
        }
    }

    fun setZoomRatio(ratio: Float) {
        val cam = activeCamera ?: return
        val zoomState = cam.cameraInfo.zoomState.value
        val minZ = zoomState?.minZoomRatio ?: 1.0f
        val maxZ = zoomState?.maxZoomRatio ?: 1.0f
        val clamped = ratio.coerceIn(minZ, maxZ)
        cam.cameraControl.setZoomRatio(clamped)
        _telemetry.update { it.copy(zoomRatio = clamped) }
    }

    fun setExposureCompensation(evIndex: Int) {
        val cam = activeCamera ?: return
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        val clamped = evIndex.coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(clamped)
        _telemetry.update { it.copy(evIndex = clamped) }
    }

    fun setTorchEnabled(enabled: Boolean) {
        val cam = activeCamera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        cam.cameraControl.enableTorch(enabled)
        _telemetry.update { it.copy(torchEnabled = enabled) }
    }

    /**
     * Translates normalized (0..1, 0..1) tap coordinates from the Controller's oriented live
     * preview into CameraX sensor-space MeteringPoint coordinates.
     */
    fun tapToFocus(normX: Float, normY: Float) {
        val cam = activeCamera ?: return
        val clampedX = normX.coerceIn(0.02f, 0.98f)
        val clampedY = normY.coerceIn(0.02f, 0.98f)
        val isFront = activeLensId == CameraLensId.FRONT
        val xAdjusted = if (isFront) 1f - clampedX else clampedX

        val (sensorX, sensorY) = when (lastAnalyzerRotationDeg) {
            90 -> clampedY to (1f - xAdjusted)
            180 -> (1f - xAdjusted) to (1f - clampedY)
            270 -> (1f - clampedY) to xAdjusted
            else -> xAdjusted to clampedY
        }

        val factory = SurfaceOrientedMeteringPointFactory(1f, 1f)
        val point = factory.createPoint(sensorX, sensorY)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()

        val future = cam.cameraControl.startFocusAndMetering(action)
        future.addListener({
            val locked = runCatching { future.get().isFocusSuccessful }.getOrDefault(true)
            _focusResult.tryEmit(FocusResult(clampedX, clampedY, locked))
        }, mainExecutor)
    }

    fun startRecording(countdownSec: Int = 0) {
        if (_telemetry.value.isRecording) return
        countdownJob?.cancel()

        if (countdownSec > 0) {
            countdownJob = scope.launch {
                for (sec in countdownSec downTo 1) {
                    _telemetry.update { it.copy(countdownRemainingSec = sec) }
                    delay(1000L)
                }
                _telemetry.update { it.copy(countdownRemainingSec = 0) }
                beginActualRecording()
            }
        } else {
            beginActualRecording()
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _telemetry.update { it.copy(countdownRemainingSec = 0) }
    }

    fun stopRecording() {
        cancelCountdown()
        activeRecording?.stop()
    }

    @SuppressLint("MissingPermission")
    private fun beginActualRecording() {
        val vc = videoCapture ?: run {
            _errorEvent.tryEmit("Video capture pipeline is not ready")
            return
        }
        if (activeRecording != null) return

        // Freeze orientation immediately so orientation cannot shift mid-recording
        orientationMonitor.setRecordingFrozen(true)
        val currentOrientation = orientationMonitor.state.value
        vc.targetRotation = currentOrientation.targetSurfaceRotation

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = "DualCam_$timestamp"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Camera")
            }
        }

        val outputOptions = MediaStoreOutputOptions.Builder(
            appContext.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
            .setContentValues(contentValues)
            .build()

        val hasAudioPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val pending = vc.output.prepareRecording(appContext, outputOptions).apply {
            if (hasAudioPermission) {
                withAudioEnabled()
            }
        }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    recordingStartWallMs = System.currentTimeMillis()
                    _telemetry.update {
                        it.copy(
                            isRecording = true,
                            recordingDurationMs = 0L,
                            countdownRemainingSec = 0
                        )
                    }
                    startRecordingTicker()
                }
                is VideoRecordEvent.Status -> {
                    val durMs = TimeUnit.NANOSECONDS.toMillis(event.recordingStats.recordedDurationNanos)
                    _telemetry.update { it.copy(recordingDurationMs = durMs) }
                }
                is VideoRecordEvent.Finalize -> {
                    stopRecordingTicker()
                    activeRecording = null
                    orientationMonitor.setRecordingFrozen(false)
                    _telemetry.update {
                        it.copy(
                            isRecording = false,
                            recordingDurationMs = 0L
                        )
                    }
                    if (event.hasError()) {
                        Log.e(TAG, "Video recording error ${event.error}: ${event.cause?.message}")
                        _errorEvent.tryEmit("Recording stopped with error (${event.error})")
                    } else {
                        _savedEvent.tryEmit("Saved to DCIM/Camera")
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun bindActiveCamera() {
        val provider = cameraProvider ?: return
        val owner = lifecycleOwner ?: return
        val providerSurface = surfaceProvider ?: return
        val binding = lensMap[activeLensId] ?: lensMap.values.firstOrNull() ?: return

        val capabilityProbe = CameraCapabilitiesHelper.probeVideoCapabilities(binding.cameraInfo)
        val supportedProfiles = capabilityProbe.profiles
        val chosenProfile = supportedProfiles.firstOrNull { it.id == activeProfile?.id }
            ?: supportedProfiles.firstOrNull { it.id == "fhd_60" }
            ?: supportedProfiles.firstOrNull { it.id == "fhd_30" }
            ?: supportedProfiles.first()
        activeProfile = chosenProfile

        val fpsRange = CameraCapabilitiesHelper.bestFpsRangeFor(binding.cameraInfo, chosenProfile.fps)
        val currentOrientation = orientationMonitor.state.value

        val previewBuilder = Preview.Builder()
        Camera2Interop.Extender(previewBuilder)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
        val preview = previewBuilder.build().apply {
            surfaceProvider = providerSurface
        }

        val newVideoCapture: VideoCapture<Recorder>? = if (capabilityProbe.supportsVideoCapture) {
            val quality = CameraCapabilitiesHelper.qualityForProfile(chosenProfile)
            val qualitySelector = QualitySelector.from(
                quality,
                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
            )
            val recorder = Recorder.Builder()
                .setVideoCapabilitiesSource(capabilityProbe.capabilitiesSource)
                .setQualitySelector(qualitySelector)
                .build()

            val videoBuilder = VideoCapture.Builder(recorder)
                .setDynamicRange(DynamicRange.SDR)
                .setTargetRotation(currentOrientation.targetSurfaceRotation)
                .setTargetFrameRate(fpsRange)
            Camera2Interop.Extender(videoBuilder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
            videoBuilder.build()
        } else {
            null
        }

        val analysisResolution = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(960, 540),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()
        val newAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisResolution)
            .setTargetRotation(currentOrientation.targetSurfaceRotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        newAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
            processAnalysisFrame(imageProxy)
        }

        runCatching {
            provider.unbindAll()
            val cam = if (newVideoCapture != null) {
                runCatching {
                    provider.bindToLifecycle(
                        owner,
                        binding.cameraSelector,
                        preview,
                        newVideoCapture,
                        newAnalysis
                    )
                }.getOrElse {
                    // Fallback to Preview + ImageAnalysis if hardware cannot bind 3 concurrent streams
                    provider.unbindAll()
                    videoCapture = null
                    provider.bindToLifecycle(
                        owner,
                        binding.cameraSelector,
                        preview,
                        newAnalysis
                    )
                }
            } else {
                provider.bindToLifecycle(
                    owner,
                    binding.cameraSelector,
                    preview,
                    newAnalysis
                )
            }
            activeCamera = cam
            videoCapture = if (newVideoCapture != null && provider.isBound(newVideoCapture)) {
                newVideoCapture
            } else {
                null
            }
            imageAnalysis = newAnalysis

            binding.initialZoomOverride?.let { targetZoom ->
                val zs = cam.cameraInfo.zoomState.value
                val clamped = targetZoom.coerceIn(zs?.minZoomRatio ?: 1f, zs?.maxZoomRatio ?: 1f)
                cam.cameraControl.setZoomRatio(clamped)
            }

            val zoomState = cam.cameraInfo.zoomState.value
            val expState = cam.cameraInfo.exposureState
            val step = expState.exposureCompensationStep.toFloat().takeIf { it > 0f } ?: 0.25f

            _telemetry.update { state ->
                state.copy(
                    activeOrientation = currentOrientation.activeOrientation,
                    orientationLock = currentOrientation.lockMode,
                    activeProfileId = chosenProfile.id,
                    supportedProfiles = supportedProfiles,
                    activeLens = binding.lensInfo.id,
                    supportedLenses = lensMap.values.map { it.lensInfo },
                    zoomRatio = binding.initialZoomOverride ?: zoomState?.zoomRatio ?: 1.0f,
                    minZoomRatio = zoomState?.minZoomRatio ?: 1.0f,
                    maxZoomRatio = zoomState?.maxZoomRatio ?: 5.0f,
                    evIndex = expState.exposureCompensationIndex,
                    evMin = expState.exposureCompensationRange.lower,
                    evMax = expState.exposureCompensationRange.upper,
                    evStep = step,
                    torchSupported = cam.cameraInfo.hasFlashUnit(),
                    torchEnabled = false
                )
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to bind CameraX use cases", err)
            _errorEvent.tryEmit("Could not configure ${chosenProfile.label}: ${err.localizedMessage}")
        }
    }

    private fun applyTargetRotation(resolved: ResolvedOrientationState) {
        if (!_telemetry.value.isRecording) {
            videoCapture?.targetRotation = resolved.targetSurfaceRotation
            imageAnalysis?.targetRotation = resolved.targetSurfaceRotation
        }
        _telemetry.update {
            it.copy(
                activeOrientation = resolved.activeOrientation,
                orientationLock = resolved.lockMode
            )
        }
    }

    private fun processAnalysisFrame(imageProxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastFrameEncodedMs < MIN_FRAME_INTERVAL_MS) return
            lastFrameEncodedMs = now

            val rotationDeg = imageProxy.imageInfo.rotationDegrees
            lastAnalyzerRotationDeg = rotationDeg

            val rawBitmap = imageProxy.toBitmap()
            val longEdge = max(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
            val scale = (STREAM_TARGET_LONG_EDGE.toFloat() / longEdge.toFloat()).coerceAtMost(1.0f)

            val matrix = Matrix().apply {
                if (rotationDeg != 0) postRotate(rotationDeg.toFloat())
                if (activeLensId == CameraLensId.FRONT) {
                    postScale(-scale, scale)
                } else if (scale < 0.99f) {
                    postScale(scale, scale)
                }
            }

            val orientedBitmap = Bitmap.createBitmap(
                rawBitmap,
                0,
                0,
                rawBitmap.width,
                rawBitmap.height,
                matrix,
                true
            )
            if (orientedBitmap !== rawBitmap) {
                rawBitmap.recycle()
            }

            val outStream = ByteArrayOutputStream(32 * 1024)
            orientedBitmap.compress(Bitmap.CompressFormat.JPEG, STREAM_JPEG_QUALITY, outStream)
            val outW = orientedBitmap.width
            val outH = orientedBitmap.height
            orientedBitmap.recycle()

            val frameOrientation = if (outW >= outH) {
                ActiveOrientation.LANDSCAPE_16_9
            } else {
                ActiveOrientation.PORTRAIT_9_16
            }

            onPreviewFrameReady(
                PreviewFrame(
                    jpegBytes = outStream.toByteArray(),
                    width = outW,
                    height = outH,
                    orientation = frameOrientation,
                    timestampMs = now
                )
            )
        } catch (e: Exception) {
            Log.d(TAG, "Frame encode skipped: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun startRecordingTicker() {
        recordingTickerJob?.cancel()
        recordingTickerJob = scope.launch {
            while (isActive && _telemetry.value.isRecording) {
                val elapsed = (System.currentTimeMillis() - recordingStartWallMs).coerceAtLeast(0L)
                _telemetry.update { it.copy(recordingDurationMs = elapsed) }
                delay(250L)
            }
        }
    }

    private fun stopRecordingTicker() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
    }

    private fun startTelemetryPolling() {
        telemetryPollJob?.cancel()
        telemetryPollJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val (batteryPct, charging) = readBatteryStatus()
                val freeGb = readFreeStorageGb()
                _telemetry.update {
                    it.copy(
                        batteryPercent = batteryPct,
                        isCharging = charging,
                        freeStorageGb = freeGb
                    )
                }
                delay(4000L)
            }
        }
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        return runCatching {
            val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct.coerceIn(0, 100) to charging
        }.getOrDefault(100 to false)
    }

    private fun readFreeStorageGb(): Double {
        return runCatching {
            val path = Environment.getExternalStorageDirectory()
            val stat = StatFs(path.path)
            val bytes = stat.availableBytes
            val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
            (gb * 10.0).roundToInt() / 10.0
        }.getOrDefault(0.0)
    }

    fun release() {
        cancelCountdown()
        stopRecordingTicker()
        telemetryPollJob?.cancel()
        orientationMonitor.stop()
        runCatching { activeRecording?.stop() }
        activeRecording = null
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
        scope.cancel()
    }
}
