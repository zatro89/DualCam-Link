package com.example.network

import org.json.JSONArray
import org.json.JSONObject

/**
 * 3-state orientation lock controllable from the Controller Phone.
 */
enum class OrientationLockMode(val wireValue: String) {
    AUTO("AUTO"),
    LOCK_LANDSCAPE_16_9("LOCK_16_9"),
    LOCK_PORTRAIT_9_16("LOCK_9_16");

    companion object {
        fun fromWire(value: String?): OrientationLockMode =
            entries.firstOrNull { it.wireValue == value } ?: AUTO
    }
}

/**
 * Resolved recording/preview orientation currently active on the Camera Phone.
 */
enum class ActiveOrientation(val wireValue: String, val aspectRatio: Float) {
    LANDSCAPE_16_9("16_9", 16f / 9f),
    PORTRAIT_9_16("9_16", 9f / 16f);

    companion object {
        fun fromWire(value: String?): ActiveOrientation =
            entries.firstOrNull { it.wireValue == value } ?: PORTRAIT_9_16
    }
}

enum class CameraLensId(val wireValue: String, val defaultLabel: String) {
    BACK_MAIN("BACK_MAIN", "1x Main"),
    BACK_ULTRAWIDE("BACK_UW", "0.5x UW"),
    BACK_TELEPHOTO("BACK_TELE", "Tele"),
    FRONT("FRONT", "Front");

    companion object {
        fun fromWire(value: String?): CameraLensId =
            entries.firstOrNull { it.wireValue == value } ?: BACK_MAIN
    }
}

data class VideoProfile(
    val id: String,
    val label: String,
    val resolutionTag: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val isMaxFpsPreset: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("resolutionTag", resolutionTag)
        put("width", width)
        put("height", height)
        put("fps", fps)
        put("isMaxFpsPreset", isMaxFpsPreset)
    }

    companion object {
        fun fromJson(obj: JSONObject): VideoProfile = VideoProfile(
            id = obj.optString("id", "1080p_30"),
            label = obj.optString("label", "1080p 30fps"),
            resolutionTag = obj.optString("resolutionTag", "1080p"),
            width = obj.optInt("width", 1920),
            height = obj.optInt("height", 1080),
            fps = obj.optInt("fps", 30),
            isMaxFpsPreset = obj.optBoolean("isMaxFpsPreset", false)
        )
    }
}

data class LensInfo(
    val id: CameraLensId,
    val label: String,
    val camera2Id: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id.wireValue)
        put("label", label)
    }

    companion object {
        fun fromJson(obj: JSONObject): LensInfo {
            val id = CameraLensId.fromWire(obj.optString("id"))
            return LensInfo(
                id = id,
                label = obj.optString("label", id.defaultLabel)
            )
        }
    }
}

data class CameraTelemetry(
    val deviceName: String = "Camera Phone",
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val freeStorageGb: Double = 0.0,
    val activeOrientation: ActiveOrientation = ActiveOrientation.PORTRAIT_9_16,
    val orientationLock: OrientationLockMode = OrientationLockMode.AUTO,
    val isRecording: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val countdownRemainingSec: Int = 0,
    val activeProfileId: String = "1080p_30",
    val supportedProfiles: List<VideoProfile> = emptyList(),
    val activeLens: CameraLensId = CameraLensId.BACK_MAIN,
    val supportedLenses: List<LensInfo> = listOf(LensInfo(CameraLensId.BACK_MAIN, "1x Main")),
    val zoomRatio: Float = 1.0f,
    val minZoomRatio: Float = 1.0f,
    val maxZoomRatio: Float = 5.0f,
    val evIndex: Int = 0,
    val evMin: Int = -12,
    val evMax: Int = 12,
    val evStep: Float = 0.25f,
    val torchEnabled: Boolean = false,
    val torchSupported: Boolean = false,
    val screenDimmed: Boolean = false,
    val streamWidth: Int = 640,
    val streamHeight: Int = 360,
    val connectedControllers: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("type", "telemetry")
        put("deviceName", deviceName)
        put("batteryPercent", batteryPercent)
        put("isCharging", isCharging)
        put("freeStorageGb", freeStorageGb)
        put("activeOrientation", activeOrientation.wireValue)
        put("orientationLock", orientationLock.wireValue)
        put("isRecording", isRecording)
        put("recordingDurationMs", recordingDurationMs)
        put("countdownRemainingSec", countdownRemainingSec)
        put("activeProfileId", activeProfileId)
        put("supportedProfiles", JSONArray().apply {
            supportedProfiles.forEach { put(it.toJson()) }
        })
        put("activeLens", activeLens.wireValue)
        put("supportedLenses", JSONArray().apply {
            supportedLenses.forEach { put(it.toJson()) }
        })
        put("zoomRatio", zoomRatio.toDouble())
        put("minZoomRatio", minZoomRatio.toDouble())
        put("maxZoomRatio", maxZoomRatio.toDouble())
        put("evIndex", evIndex)
        put("evMin", evMin)
        put("evMax", evMax)
        put("evStep", evStep.toDouble())
        put("torchEnabled", torchEnabled)
        put("torchSupported", torchSupported)
        put("screenDimmed", screenDimmed)
        put("streamWidth", streamWidth)
        put("streamHeight", streamHeight)
        put("connectedControllers", connectedControllers)
    }

    companion object {
        fun fromJson(obj: JSONObject): CameraTelemetry {
            val profilesArr = obj.optJSONArray("supportedProfiles")
            val profiles = buildList {
                if (profilesArr != null) {
                    for (i in 0 until profilesArr.length()) {
                        profilesArr.optJSONObject(i)?.let { add(VideoProfile.fromJson(it)) }
                    }
                }
            }
            val lensesArr = obj.optJSONArray("supportedLenses")
            val lenses = buildList {
                if (lensesArr != null) {
                    for (i in 0 until lensesArr.length()) {
                        lensesArr.optJSONObject(i)?.let { add(LensInfo.fromJson(it)) }
                    }
                }
            }
            return CameraTelemetry(
                deviceName = obj.optString("deviceName", "Camera Phone"),
                batteryPercent = obj.optInt("batteryPercent", 100),
                isCharging = obj.optBoolean("isCharging", false),
                freeStorageGb = obj.optDouble("freeStorageGb", 0.0),
                activeOrientation = ActiveOrientation.fromWire(obj.optString("activeOrientation")),
                orientationLock = OrientationLockMode.fromWire(obj.optString("orientationLock")),
                isRecording = obj.optBoolean("isRecording", false),
                recordingDurationMs = obj.optLong("recordingDurationMs", 0L),
                countdownRemainingSec = obj.optInt("countdownRemainingSec", 0),
                activeProfileId = obj.optString("activeProfileId", "1080p_30"),
                supportedProfiles = profiles,
                activeLens = CameraLensId.fromWire(obj.optString("activeLens")),
                supportedLenses = lenses.ifEmpty { listOf(LensInfo(CameraLensId.BACK_MAIN, "1x Main")) },
                zoomRatio = obj.optDouble("zoomRatio", 1.0).toFloat(),
                minZoomRatio = obj.optDouble("minZoomRatio", 1.0).toFloat(),
                maxZoomRatio = obj.optDouble("maxZoomRatio", 5.0).toFloat(),
                evIndex = obj.optInt("evIndex", 0),
                evMin = obj.optInt("evMin", -12),
                evMax = obj.optInt("evMax", 12),
                evStep = obj.optDouble("evStep", 0.25).toFloat(),
                torchEnabled = obj.optBoolean("torchEnabled", false),
                torchSupported = obj.optBoolean("torchSupported", false),
                screenDimmed = obj.optBoolean("screenDimmed", false),
                streamWidth = obj.optInt("streamWidth", 640),
                streamHeight = obj.optInt("streamHeight", 360),
                connectedControllers = obj.optInt("connectedControllers", 0)
            )
        }
    }
}

data class PreviewFrame(
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
    val orientation: ActiveOrientation,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DiscoveredCamera(
    val serviceName: String,
    val host: String,
    val port: Int,
    val deviceLabel: String
)

sealed interface RemoteCommand {
    data class Auth(val code: String) : RemoteCommand
    data class StartRecord(val countdownSec: Int) : RemoteCommand
    data object StopRecord : RemoteCommand
    data object CancelCountdown : RemoteCommand
    data class SetOrientationLock(val mode: OrientationLockMode) : RemoteCommand
    data class SetVideoProfile(val profileId: String) : RemoteCommand
    data class SetLens(val lensId: CameraLensId) : RemoteCommand
    data class SetZoom(val ratio: Float) : RemoteCommand
    data class TapFocus(val normX: Float, val normY: Float) : RemoteCommand
    data class SetExposure(val evIndex: Int) : RemoteCommand
    data class SetTorch(val enabled: Boolean) : RemoteCommand
    data class SetDimScreen(val enabled: Boolean) : RemoteCommand
    data object Ping : RemoteCommand

    fun toJsonString(): String = JSONObject().apply {
        when (this@RemoteCommand) {
            is Auth -> {
                put("type", "auth")
                put("code", code)
            }
            is StartRecord -> {
                put("type", "start_record")
                put("countdownSec", countdownSec)
            }
            StopRecord -> put("type", "stop_record")
            CancelCountdown -> put("type", "cancel_countdown")
            is SetOrientationLock -> {
                put("type", "set_orientation_lock")
                put("mode", mode.wireValue)
            }
            is SetVideoProfile -> {
                put("type", "set_video_profile")
                put("profileId", profileId)
            }
            is SetLens -> {
                put("type", "set_lens")
                put("lensId", lensId.wireValue)
            }
            is SetZoom -> {
                put("type", "set_zoom")
                put("ratio", ratio.toDouble())
            }
            is TapFocus -> {
                put("type", "tap_focus")
                put("x", normX.toDouble())
                put("y", normY.toDouble())
            }
            is SetExposure -> {
                put("type", "set_exposure")
                put("evIndex", evIndex)
            }
            is SetTorch -> {
                put("type", "set_torch")
                put("enabled", enabled)
            }
            is SetDimScreen -> {
                put("type", "set_dim_screen")
                put("enabled", enabled)
            }
            Ping -> put("type", "ping")
        }
    }.toString()

    companion object {
        fun fromJsonString(raw: String): RemoteCommand? {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            return when (obj.optString("type")) {
                "auth" -> Auth(obj.optString("code", ""))
                "start_record" -> StartRecord(obj.optInt("countdownSec", 0).coerceIn(0, 15))
                "stop_record" -> StopRecord
                "cancel_countdown" -> CancelCountdown
                "set_orientation_lock" -> SetOrientationLock(
                    OrientationLockMode.fromWire(obj.optString("mode"))
                )
                "set_video_profile" -> SetVideoProfile(obj.optString("profileId", ""))
                "set_lens" -> SetLens(CameraLensId.fromWire(obj.optString("lensId")))
                "set_zoom" -> SetZoom(obj.optDouble("ratio", 1.0).toFloat())
                "tap_focus" -> TapFocus(
                    normX = obj.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                    normY = obj.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f)
                )
                "set_exposure" -> SetExposure(obj.optInt("evIndex", 0))
                "set_torch" -> SetTorch(obj.optBoolean("enabled", false))
                "set_dim_screen" -> SetDimScreen(obj.optBoolean("enabled", false))
                "ping" -> Ping
                else -> null
            }
        }
    }
}

sealed interface ServerEvent {
    data class AuthResult(
        val accepted: Boolean,
        val reason: String = "",
        val sessionToken: String = ""
    ) : ServerEvent

    data class Telemetry(val state: CameraTelemetry) : ServerEvent
    data class RecordingSaved(val message: String, val displayName: String) : ServerEvent
    data class FocusAck(val normX: Float, val normY: Float, val locked: Boolean) : ServerEvent
    data class ErrorNotice(val message: String) : ServerEvent
    data object Pong : ServerEvent

    fun toJsonString(): String = when (this) {
        is AuthResult -> JSONObject().apply {
            put("type", "auth_result")
            put("accepted", accepted)
            put("reason", reason)
            put("sessionToken", sessionToken)
        }.toString()
        is Telemetry -> state.toJson().toString()
        is RecordingSaved -> JSONObject().apply {
            put("type", "recording_saved")
            put("message", message)
            put("displayName", displayName)
        }.toString()
        is FocusAck -> JSONObject().apply {
            put("type", "focus_ack")
            put("x", normX.toDouble())
            put("y", normY.toDouble())
            put("locked", locked)
        }.toString()
        is ErrorNotice -> JSONObject().apply {
            put("type", "error")
            put("message", message)
        }.toString()
        Pong -> JSONObject().apply { put("type", "pong") }.toString()
    }

    companion object {
        fun fromJsonString(raw: String): ServerEvent? {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            return when (obj.optString("type")) {
                "auth_result" -> AuthResult(
                    accepted = obj.optBoolean("accepted", false),
                    reason = obj.optString("reason", ""),
                    sessionToken = obj.optString("sessionToken", "")
                )
                "telemetry" -> Telemetry(CameraTelemetry.fromJson(obj))
                "recording_saved" -> RecordingSaved(
                    message = obj.optString("message", "Saved to DCIM/Camera"),
                    displayName = obj.optString("displayName", "")
                )
                "focus_ack" -> FocusAck(
                    normX = obj.optDouble("x", 0.5).toFloat(),
                    normY = obj.optDouble("y", 0.5).toFloat(),
                    locked = obj.optBoolean("locked", true)
                )
                "error" -> ErrorNotice(obj.optString("message", "Camera error"))
                "pong" -> Pong
                else -> null
            }
        }
    }
}
