package com.example.camera

import android.hardware.camera2.CameraCharacteristics
import android.media.CamcorderProfile
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
import com.example.network.CameraLensId
import com.example.network.LensInfo
import com.example.network.VideoProfile
import kotlin.math.abs

data class ResolvedLensBinding(
    val lensInfo: LensInfo,
    val cameraSelector: CameraSelector,
    val cameraInfo: CameraInfo,
    val initialZoomOverride: Float? = null
)

data class VideoCapabilityProbeResult(
    val profiles: List<VideoProfile>,
    val capabilitiesSource: Int,
    val supportsVideoCapture: Boolean
)

/**
 * Dynamically inspects CameraX / Camera2 / MediaCodec hardware capabilities so the Controller
 * only ever sees resolutions, frame rates, and lenses actually supported by this phone,
 * without invoking noisy missing-profile queries on emulators or virtual cameras.
 */
object CameraCapabilitiesHelper {

    @OptIn(ExperimentalCamera2Interop::class)
    fun querySupportedLenses(cameraProvider: ProcessCameraProvider): Map<CameraLensId, ResolvedLensBinding> {
        val available = cameraProvider.availableCameraInfos
        val result = linkedMapOf<CameraLensId, ResolvedLensBinding>()

        val backCandidates = mutableListOf<Triple<CameraInfo, String, Float>>()
        var frontCandidate: Pair<CameraInfo, String>? = null

        for (info in available) {
            val c2 = runCatching { Camera2CameraInfo.from(info) }.getOrNull() ?: continue
            val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING) ?: continue
            val focalLengths = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val minFocal = focalLengths?.minOrNull() ?: 4.0f

            when (facing) {
                CameraCharacteristics.LENS_FACING_BACK -> {
                    backCandidates.add(Triple(info, c2.cameraId, minFocal))
                }
                CameraCharacteristics.LENS_FACING_FRONT -> {
                    if (frontCandidate == null) {
                        frontCandidate = info to c2.cameraId
                    }
                }
            }
        }

        if (backCandidates.isNotEmpty()) {
            val sortedBack = backCandidates.sortedBy { it.third }
            val defaultBackInfo = available.firstOrNull { info ->
                val c2 = runCatching { Camera2CameraInfo.from(info) }.getOrNull()
                c2?.getCameraCharacteristic(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            val mainTriple = sortedBack.firstOrNull { it.first == defaultBackInfo }
                ?: sortedBack[sortedBack.size / 2]

            result[CameraLensId.BACK_MAIN] = ResolvedLensBinding(
                lensInfo = LensInfo(CameraLensId.BACK_MAIN, "1x Main", mainTriple.second),
                cameraSelector = selectorForCameraId(mainTriple.second, CameraSelector.LENS_FACING_BACK),
                cameraInfo = mainTriple.first,
                initialZoomOverride = 1.0f
            )

            // Separate physical ultra-wide if exposed
            val uwTriple = sortedBack.firstOrNull {
                it.second != mainTriple.second && it.third < mainTriple.third * 0.85f
            }
            if (uwTriple != null) {
                result[CameraLensId.BACK_ULTRAWIDE] = ResolvedLensBinding(
                    lensInfo = LensInfo(CameraLensId.BACK_ULTRAWIDE, "0.5x UW", uwTriple.second),
                    cameraSelector = selectorForCameraId(uwTriple.second, CameraSelector.LENS_FACING_BACK),
                    cameraInfo = uwTriple.first
                )
            } else {
                val minZoom = mainTriple.first.zoomState.value?.minZoomRatio ?: 1.0f
                if (minZoom <= 0.8f) {
                    val label = if (minZoom <= 0.55f) "0.5x UW" else "${"%.1f".format(minZoom)}x UW"
                    result[CameraLensId.BACK_ULTRAWIDE] = ResolvedLensBinding(
                        lensInfo = LensInfo(CameraLensId.BACK_ULTRAWIDE, label, mainTriple.second),
                        cameraSelector = selectorForCameraId(mainTriple.second, CameraSelector.LENS_FACING_BACK),
                        cameraInfo = mainTriple.first,
                        initialZoomOverride = minZoom
                    )
                }
            }

            // Separate physical telephoto if exposed
            val teleTriple = sortedBack.lastOrNull {
                it.second != mainTriple.second && it.third > mainTriple.third * 1.35f
            }
            if (teleTriple != null) {
                result[CameraLensId.BACK_TELEPHOTO] = ResolvedLensBinding(
                    lensInfo = LensInfo(CameraLensId.BACK_TELEPHOTO, "Tele", teleTriple.second),
                    cameraSelector = selectorForCameraId(teleTriple.second, CameraSelector.LENS_FACING_BACK),
                    cameraInfo = teleTriple.first
                )
            } else {
                val maxZoom = mainTriple.first.zoomState.value?.maxZoomRatio ?: 1.0f
                if (maxZoom >= 3.0f) {
                    val teleZoom = if (maxZoom >= 5.0f) 3.0f else 2.0f
                    result[CameraLensId.BACK_TELEPHOTO] = ResolvedLensBinding(
                        lensInfo = LensInfo(CameraLensId.BACK_TELEPHOTO, "${teleZoom.toInt()}x Tele", mainTriple.second),
                        cameraSelector = selectorForCameraId(mainTriple.second, CameraSelector.LENS_FACING_BACK),
                        cameraInfo = mainTriple.first,
                        initialZoomOverride = teleZoom
                    )
                }
            }
        }

        frontCandidate?.let { (info, camId) ->
            result[CameraLensId.FRONT] = ResolvedLensBinding(
                lensInfo = LensInfo(CameraLensId.FRONT, "Front", camId),
                cameraSelector = selectorForCameraId(camId, CameraSelector.LENS_FACING_FRONT),
                cameraInfo = info
            )
        }

        return result
    }

    /**
     * Queries supported 4K / 1080p / 720p / 480p and 60fps / 30fps profiles directly from
     * Camera2 StreamConfigurationMap + CamcorderProfile.hasProfile + MediaCodecList so we
     * never trigger CameraX's noisy CapabilitiesByQuality / MediaProfiles error logs on
     * emulators or cameras missing hardware EncoderProfiles.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    fun probeVideoCapabilities(cameraInfo: CameraInfo): VideoCapabilityProbeResult {
        val c2 = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
        val cameraId = c2?.cameraId
        val camInt = cameraId?.toIntOrNull()
        val streamMap = c2?.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val aeRanges = c2?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.toList().orEmpty()
        val recorderSizes = runCatching {
            streamMap?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        }.getOrDefault(emptyList())

        fun hasSize(width: Int, height: Int): Boolean {
            return recorderSizes.any {
                (it.width == width && it.height == height) || (it.width == height && it.height == width)
            }
        }

        fun hasProfileSafe(quality: Int): Boolean {
            if (camInt == null) return false
            return runCatching { CamcorderProfile.hasProfile(camInt, quality) }.getOrDefault(false)
        }

        val hasUhdProfile = hasProfileSafe(CamcorderProfile.QUALITY_2160P)
        val hasFhdProfile = hasProfileSafe(CamcorderProfile.QUALITY_1080P)
        val hasHdProfile = hasProfileSafe(CamcorderProfile.QUALITY_720P)
        val hasSdProfile = hasProfileSafe(CamcorderProfile.QUALITY_480P)

        val supportsUhd = hasSize(3840, 2160) && (hasUhdProfile || hasVideoEncoderFor(3840, 2160, 30))
        val supportsFhd = hasSize(1920, 1080) && (hasFhdProfile || hasVideoEncoderFor(1920, 1080, 30))
        val supportsHd = hasSize(1280, 720) && (hasHdProfile || hasVideoEncoderFor(1280, 720, 30))
        val supportsSd = hasSize(720, 480) && (hasSdProfile || hasVideoEncoderFor(720, 480, 30))

        val aeAllows60 = aeRanges.any { it.upper >= 60 }

        fun supports60At(width: Int, height: Int): Boolean {
            if (!aeAllows60 || streamMap == null) return false
            val targetSize = Size(width, height)
            val highSpeed = runCatching {
                streamMap.getHighSpeedVideoFpsRangesFor(targetSize)?.any { it.upper >= 60 } == true
            }.getOrDefault(false)
            if (highSpeed) return true

            val minFrameNs = runCatching {
                streamMap.getOutputMinFrameDuration(MediaRecorder::class.java, targetSize)
            }.getOrDefault(0L)
            if (minFrameNs > 0L) {
                val maxFps = 1_000_000_000.0 / minFrameNs.toDouble()
                return maxFps >= 58.0 && hasVideoEncoderFor(width, height, 60)
            }
            return false
        }

        val profiles = mutableListOf<VideoProfile>()

        if (supportsUhd) {
            if (supports60At(3840, 2160)) {
                profiles.add(
                    VideoProfile(
                        id = "uhd_60",
                        label = "4K 60fps (Max)",
                        resolutionTag = "4K",
                        width = 3840,
                        height = 2160,
                        fps = 60,
                        isMaxFpsPreset = true
                    )
                )
                profiles.add(
                    VideoProfile(
                        id = "uhd_30",
                        label = "4K 30fps",
                        resolutionTag = "4K",
                        width = 3840,
                        height = 2160,
                        fps = 30
                    )
                )
            } else {
                profiles.add(
                    VideoProfile(
                        id = "uhd_30",
                        label = "4K 30fps (Max)",
                        resolutionTag = "4K",
                        width = 3840,
                        height = 2160,
                        fps = 30,
                        isMaxFpsPreset = true
                    )
                )
            }
        }

        if (supportsFhd) {
            if (supports60At(1920, 1080)) {
                profiles.add(
                    VideoProfile(
                        id = "fhd_60",
                        label = "1080p 60fps",
                        resolutionTag = "1080p",
                        width = 1920,
                        height = 1080,
                        fps = 60
                    )
                )
            }
            profiles.add(
                VideoProfile(
                    id = "fhd_30",
                    label = "1080p 30fps",
                    resolutionTag = "1080p",
                    width = 1920,
                    height = 1080,
                    fps = 30
                )
            )
        }

        if (profiles.isEmpty() && supportsHd) {
            profiles.add(
                VideoProfile(
                    id = "hd_30",
                    label = "720p 30fps",
                    resolutionTag = "720p",
                    width = 1280,
                    height = 720,
                    fps = 30
                )
            )
        }

        if (profiles.isEmpty() && supportsSd) {
            profiles.add(
                VideoProfile(
                    id = "sd_30",
                    label = "480p 30fps",
                    resolutionTag = "480p",
                    width = 720,
                    height = 480,
                    fps = 30
                )
            )
        }

        val hasUsableCamcorderProfiles = hasUhdProfile || hasFhdProfile || hasHdProfile || hasSdProfile
        val canBindVideoCapture = !isEmulatorWithoutHardwareProfiles() &&
            hasUsableCamcorderProfiles &&
            hasMp4CompatibleEncoderProfile(cameraId, camInt)

        if (profiles.isEmpty()) {
            profiles.add(
                VideoProfile(
                    id = "hd_30",
                    label = "720p 30fps",
                    resolutionTag = "720p",
                    width = 1280,
                    height = 720,
                    fps = 30
                )
            )
        }

        return VideoCapabilityProbeResult(
            profiles = profiles,
            capabilitiesSource = Recorder.VIDEO_CAPABILITIES_SOURCE_CAMCORDER_PROFILE,
            supportsVideoCapture = canBindVideoCapture
        )
    }

    private fun isEmulatorWithoutHardwareProfiles(): Boolean {
        val hw = Build.HARDWARE.lowercase()
        val fp = Build.FINGERPRINT.lowercase()
        val product = Build.PRODUCT.lowercase()
        return hw.contains("ranchu") ||
            hw.contains("goldfish") ||
            fp.contains("generic") ||
            product.contains("sdk_gphone") ||
            product.contains("emulator")
    }

    @Suppress("DEPRECATION")
    private fun hasMp4CompatibleEncoderProfile(cameraId: String?, camInt: Int?): Boolean {
        if (cameraId.isNullOrBlank() || camInt == null) return false
        val qualities = intArrayOf(
            CamcorderProfile.QUALITY_2160P,
            CamcorderProfile.QUALITY_1080P,
            CamcorderProfile.QUALITY_720P,
            CamcorderProfile.QUALITY_480P
        )
        for (q in qualities) {
            if (!runCatching { CamcorderProfile.hasProfile(camInt, q) }.getOrDefault(false)) continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val all = runCatching { CamcorderProfile.getAll(cameraId, q) }.getOrNull() ?: continue
                val hasValidVideo = all.videoProfiles.any { vp ->
                    val mime = vp.mediaType
                    (mime == MediaFormat.MIMETYPE_VIDEO_AVC || mime == MediaFormat.MIMETYPE_VIDEO_HEVC) &&
                        hasVideoEncoderFor(vp.width, vp.height, vp.frameRate)
                }
                if (hasValidVideo) return true
            } else {
                return true
            }
        }
        return false
    }

    private fun hasVideoEncoderFor(width: Int, height: Int, fps: Int): Boolean {
        return runCatching {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            codecList.codecInfos.any { info ->
                if (!info.isEncoder) return@any false
                info.supportedTypes.any { mime ->
                    if (!mime.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) &&
                        !mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
                    ) {
                        return@any false
                    }
                    val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
                    val videoCaps: MediaCodecInfo.VideoCapabilities = caps?.videoCapabilities ?: return@any false
                    videoCaps.areSizeAndRateSupported(width, height, fps.toDouble())
                }
            }
        }.getOrDefault(false)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun bestFpsRangeFor(cameraInfo: CameraInfo, targetFps: Int): Range<Int> {
        val c2 = runCatching { Camera2CameraInfo.from(cameraInfo) }.getOrNull()
        val ranges = c2?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.toList().orEmpty()
        if (ranges.isEmpty()) return Range(targetFps, targetFps)

        ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }?.let { return it }

        ranges.filter { it.upper == targetFps }
            .maxByOrNull { it.lower }
            ?.let { return it }

        return ranges.minByOrNull { abs(it.upper - targetFps) } ?: Range(30, 30)
    }

    fun qualityForProfile(profile: VideoProfile): Quality = when (profile.resolutionTag) {
        "4K" -> Quality.UHD
        "1080p" -> Quality.FHD
        "720p" -> Quality.HD
        "480p" -> Quality.SD
        else -> Quality.FHD
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun selectorForCameraId(cameraId: String, lensFacing: Int): CameraSelector {
        return CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .addCameraFilter { infos ->
                val matched = infos.filter { info ->
                    runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }.getOrDefault(false)
                }
                matched.ifEmpty { infos }
            }
            .build()
    }
}
