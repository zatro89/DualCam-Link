package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.network.CameraLensId
import com.example.network.CameraTelemetry
import com.example.network.DecodedPreviewFrame
import com.example.network.DiscoveredCamera
import com.example.network.LinkStatus
import com.example.network.LocalCameraServer
import com.example.network.NsdDiscoveryManager
import com.example.network.OrientationLockMode
import com.example.network.RemoteCameraClient
import com.example.network.RemoteCommand
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ActiveSliderTool {
    NONE,
    ZOOM,
    EXPOSURE
}

data class FocusReticleState(
    val normX: Float,
    val normY: Float,
    val confirmed: Boolean = false,
    val locked: Boolean = false
)

data class ControllerUiPreferences(
    val showRuleOfThirds: Boolean = true,
    val countdownSeconds: Int = 0,
    val activeSliderTool: ActiveSliderTool = ActiveSliderTool.ZOOM,
    val manualIp: String = "",
    val manualPort: String = LocalCameraServer.DEFAULT_PORT.toString(),
    val manualCode: String = ""
)

class ControllerViewModel(application: Application) : AndroidViewModel(application) {

    private val nsdManager = NsdDiscoveryManager(application.applicationContext)
    private val client = RemoteCameraClient()

    val discoveredCameras: StateFlow<List<DiscoveredCamera>> = nsdManager.discoveredCameras
    val isScanning: StateFlow<Boolean> = nsdManager.isScanning
    val linkStatus: StateFlow<LinkStatus> = client.linkStatus
    val authError: StateFlow<String?> = client.authError
    val telemetry: StateFlow<CameraTelemetry> = client.telemetry
    val latestFrame: StateFlow<DecodedPreviewFrame?> = client.latestFrame

    private val _prefs = MutableStateFlow(ControllerUiPreferences())
    val prefs: StateFlow<ControllerUiPreferences> = _prefs.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _focusReticle = MutableStateFlow<FocusReticleState?>(null)
    val focusReticle: StateFlow<FocusReticleState?> = _focusReticle.asStateFlow()

    // Optimistic zoom & EV values so sliders feel buttery smooth while dragging
    private val _localZoom = MutableStateFlow<Float?>(null)
    val localZoom: StateFlow<Float?> = _localZoom.asStateFlow()

    private val _localEv = MutableStateFlow<Int?>(null)
    val localEv: StateFlow<Int?> = _localEv.asStateFlow()

    private var lastZoomSentMs = 0L

    init {
        startDiscovery()
        observeClientEvents()
    }

    fun startDiscovery() {
        nsdManager.startDiscovery()
    }

    fun updateManualIp(ip: String) {
        _prefs.update { it.copy(manualIp = ip) }
        client.clearAuthError()
    }

    fun updateManualPort(port: String) {
        _prefs.update { it.copy(manualPort = port.filter { ch -> ch.isDigit() }.take(5)) }
        client.clearAuthError()
    }

    fun updateManualCode(code: String) {
        _prefs.update { it.copy(manualCode = code.filter { ch -> ch.isDigit() }.take(4)) }
        client.clearAuthError()
    }

    fun connectToCamera(host: String, port: Int, pairingCode: String) {
        if (host.isBlank() || pairingCode.length != 4) return
        nsdManager.stopDiscovery()
        client.connect(host, port, pairingCode)
    }

    fun reconnect() {
        client.reconnect()
    }

    fun disconnect() {
        client.disconnect()
        _localZoom.value = null
        _localEv.value = null
        startDiscovery()
    }

    fun toggleRuleOfThirds() {
        _prefs.update { it.copy(showRuleOfThirds = !it.showRuleOfThirds) }
    }

    fun cycleCountdownTimer() {
        val next = when (_prefs.value.countdownSeconds) {
            0 -> 3
            3 -> 5
            5 -> 10
            else -> 0
        }
        _prefs.update { it.copy(countdownSeconds = next) }
    }

    fun selectSliderTool(tool: ActiveSliderTool) {
        _prefs.update {
            it.copy(
                activeSliderTool = if (it.activeSliderTool == tool) ActiveSliderTool.NONE else tool
            )
        }
    }

    fun onRecordButtonPressed() {
        val state = telemetry.value
        when {
            state.isRecording -> client.sendCommand(RemoteCommand.StopRecord)
            state.countdownRemainingSec > 0 -> client.sendCommand(RemoteCommand.CancelCountdown)
            else -> client.sendCommand(RemoteCommand.StartRecord(_prefs.value.countdownSeconds))
        }
    }

    fun setOrientationLock(mode: OrientationLockMode) {
        if (telemetry.value.isRecording) return
        client.sendCommand(RemoteCommand.SetOrientationLock(mode))
    }

    fun selectVideoProfile(profileId: String) {
        if (telemetry.value.isRecording) return
        client.sendCommand(RemoteCommand.SetVideoProfile(profileId))
    }

    fun selectLens(lensId: CameraLensId) {
        if (telemetry.value.isRecording) return
        _localZoom.value = null
        client.sendCommand(RemoteCommand.SetLens(lensId))
    }

    fun setZoomRatio(ratio: Float, forceSend: Boolean = false) {
        _localZoom.value = ratio
        val now = System.currentTimeMillis()
        if (forceSend || now - lastZoomSentMs >= 32L) {
            lastZoomSentMs = now
            client.sendCommand(RemoteCommand.SetZoom(ratio))
        }
    }

    fun finishZoomGesture(ratio: Float) {
        setZoomRatio(ratio, forceSend = true)
        viewModelScope.launch {
            delay(300L)
            _localZoom.value = null
        }
    }

    fun setExposure(evIndex: Int) {
        _localEv.value = evIndex
        client.sendCommand(RemoteCommand.SetExposure(evIndex))
    }

    fun finishExposureGesture() {
        viewModelScope.launch {
            delay(300L)
            _localEv.value = null
        }
    }

    fun toggleTorch() {
        val state = telemetry.value
        if (!state.torchSupported) return
        client.sendCommand(RemoteCommand.SetTorch(!state.torchEnabled))
    }

    fun toggleRemoteDim() {
        client.sendCommand(RemoteCommand.SetDimScreen(!telemetry.value.screenDimmed))
    }

    fun tapToFocus(normX: Float, normY: Float) {
        val x = normX.coerceIn(0f, 1f)
        val y = normY.coerceIn(0f, 1f)
        _focusReticle.value = FocusReticleState(x, y, confirmed = false)
        client.sendCommand(RemoteCommand.TapFocus(x, y))
        viewModelScope.launch {
            delay(1800L)
            val current = _focusReticle.value
            if (current != null && current.normX == x && current.normY == y) {
                _focusReticle.value = null
            }
        }
    }

    private fun observeClientEvents() {
        viewModelScope.launch {
            client.savedNotifications.collect { message ->
                showToast(message)
            }
        }

        viewModelScope.launch {
            client.errorNotices.collect { err ->
                showToast(err)
            }
        }

        viewModelScope.launch {
            client.focusFeedback.collect { ack ->
                _focusReticle.value = FocusReticleState(
                    normX = ack.normX,
                    normY = ack.normY,
                    confirmed = true,
                    locked = ack.locked
                )
            }
        }
    }

    private fun showToast(message: String) {
        viewModelScope.launch {
            _toastMessage.value = message
            delay(2800L)
            if (_toastMessage.value == message) {
                _toastMessage.value = null
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        nsdManager.stopDiscovery()
        client.release()
    }
}
