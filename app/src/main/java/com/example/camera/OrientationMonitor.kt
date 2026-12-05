package com.example.camera

import android.content.Context
import android.hardware.SensorManager
import android.view.OrientationEventListener
import android.view.Surface
import com.example.network.ActiveOrientation
import com.example.network.OrientationLockMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ResolvedOrientationState(
    val lockMode: OrientationLockMode = OrientationLockMode.AUTO,
    val activeOrientation: ActiveOrientation = ActiveOrientation.PORTRAIT_9_16,
    val targetSurfaceRotation: Int = Surface.ROTATION_0
)

/**
 * Tracks the Camera Phone's physical orientation via OrientationEventListener with hysteresis,
 * overrides it when Orientation Lock (16:9 or 9:16) is active, and freezes updates while recording.
 */
class OrientationMonitor(
    context: Context,
    private val onEffectiveRotationChanged: (ResolvedOrientationState) -> Unit
) {
    private var physicalRotation: Int = Surface.ROTATION_0
    private var lockMode: OrientationLockMode = OrientationLockMode.AUTO
    private var recordingFrozen: Boolean = false

    private val _state = MutableStateFlow(ResolvedOrientationState())
    val state: StateFlow<ResolvedOrientationState> = _state.asStateFlow()

    private val listener = object : OrientationEventListener(
        context.applicationContext,
        SensorManager.SENSOR_DELAY_NORMAL
    ) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return
            val newPhysical = mapDegreesWithHysteresis(orientation, physicalRotation)
            if (newPhysical != physicalRotation) {
                physicalRotation = newPhysical
                if (!recordingFrozen && lockMode == OrientationLockMode.AUTO) {
                    recomputeAndEmit()
                }
            }
        }
    }

    fun start() {
        if (listener.canDetectOrientation()) {
            listener.enable()
        }
    }

    fun stop() {
        listener.disable()
    }

    fun setRecordingFrozen(isRecording: Boolean) {
        recordingFrozen = isRecording
        if (!isRecording) {
            // Re-sync with current physical/lock state once recording finishes
            recomputeAndEmit()
        }
    }

    fun setLockMode(mode: OrientationLockMode): Boolean {
        if (recordingFrozen) return false
        if (lockMode == mode) return true
        lockMode = mode
        recomputeAndEmit()
        return true
    }

    private fun recomputeAndEmit() {
        val targetRot = when (lockMode) {
            OrientationLockMode.AUTO -> physicalRotation
            OrientationLockMode.LOCK_LANDSCAPE_16_9 -> Surface.ROTATION_90
            OrientationLockMode.LOCK_PORTRAIT_9_16 -> Surface.ROTATION_0
        }
        val activeOrient = when (targetRot) {
            Surface.ROTATION_90, Surface.ROTATION_270 -> ActiveOrientation.LANDSCAPE_16_9
            else -> ActiveOrientation.PORTRAIT_9_16
        }
        val updated = ResolvedOrientationState(
            lockMode = lockMode,
            activeOrientation = activeOrient,
            targetSurfaceRotation = targetRot
        )
        if (updated != _state.value) {
            _state.value = updated
            onEffectiveRotationChanged(updated)
        }
    }

    private fun mapDegreesWithHysteresis(degrees: Int, current: Int): Int {
        val hysteresis = 15
        val normalized = ((degrees % 360) + 360) % 360
        return when (current) {
            Surface.ROTATION_0 -> when {
                normalized in (45 + hysteresis)..(135 - hysteresis) -> Surface.ROTATION_270
                normalized in (225 + hysteresis)..(315 - hysteresis) -> Surface.ROTATION_90
                else -> Surface.ROTATION_0
            }
            Surface.ROTATION_90 -> when {
                normalized in (315 + hysteresis)..359 || normalized in 0..(45 - hysteresis) -> Surface.ROTATION_0
                normalized in (45 + hysteresis)..(135 - hysteresis) -> Surface.ROTATION_270
                else -> Surface.ROTATION_90
            }
            Surface.ROTATION_270 -> when {
                normalized in (315 + hysteresis)..359 || normalized in 0..(45 - hysteresis) -> Surface.ROTATION_0
                normalized in (225 + hysteresis)..(315 - hysteresis) -> Surface.ROTATION_90
                else -> Surface.ROTATION_270
            }
            else -> Surface.ROTATION_0
        }
    }
}
