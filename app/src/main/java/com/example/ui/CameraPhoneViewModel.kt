package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.camera.core.Preview
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraEngineController
import com.example.network.CameraTelemetry
import com.example.network.LocalCameraServer
import com.example.network.NsdDiscoveryManager
import com.example.network.RemoteCommand
import com.example.network.ServerEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CameraHostInfo(
    val ipAddress: String = "0.0.0.0",
    val port: Int = LocalCameraServer.DEFAULT_PORT,
    val pairingCode: String = "0000",
    val wifiAvailable: Boolean = true,
    val wifiDroppedDuringRecording: Boolean = false
)

class CameraPhoneViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val nsdManager = NsdDiscoveryManager(appContext)

    private lateinit var server: LocalCameraServer
    private lateinit var cameraEngine: CameraEngineController

    private val _hostInfo = MutableStateFlow(CameraHostInfo())
    val hostInfo: StateFlow<CameraHostInfo> = _hostInfo.asStateFlow()

    val telemetry: StateFlow<CameraTelemetry>
        get() = cameraEngine.telemetry

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var previousControllerCount = 0

    init {
        server = LocalCameraServer(
            onCommand = { cmd -> handleRemoteCommand(cmd) },
            getCurrentTelemetry = { cameraEngine.telemetry.value },
            onClientCountChanged = { count ->
                viewModelScope.launch {
                    val droppedDuringRec = count == 0 && previousControllerCount > 0 && cameraEngine.telemetry.value.isRecording
                    previousControllerCount = count
                    cameraEngine.updateConnectedControllerCount(count)
                    if (droppedDuringRec) {
                        _hostInfo.value = _hostInfo.value.copy(wifiDroppedDuringRecording = true)
                    } else if (count > 0) {
                        _hostInfo.value = _hostInfo.value.copy(wifiDroppedDuringRecording = false)
                    }
                }
            }
        )

        cameraEngine = CameraEngineController(
            context = appContext,
            onPreviewFrameReady = { frame ->
                server.updatePreviewFrame(frame)
            }
        )

        val port = server.start(LocalCameraServer.DEFAULT_PORT)
        nsdManager.registerCameraService(port)

        _hostInfo.value = CameraHostInfo(
            ipAddress = LocalCameraServer.getLocalIpv4Address(),
            port = port,
            pairingCode = server.pairingCode,
            wifiAvailable = true
        )

        observeCameraEvents()
        registerWifiMonitor()
        startIpRefreshLoop()
    }

    fun attachCamera(owner: LifecycleOwner, surfaceProvider: Preview.SurfaceProvider) {
        cameraEngine.attach(owner, surfaceProvider)
    }

    fun detachCamera() {
        cameraEngine.detach()
    }

    fun toggleLocalRecording() {
        val state = cameraEngine.telemetry.value
        if (state.isRecording) {
            cameraEngine.stopRecording()
        } else if (state.countdownRemainingSec > 0) {
            cameraEngine.cancelCountdown()
        } else {
            cameraEngine.startRecording(0)
        }
    }

    fun stopRecordingIfActive() {
        if (cameraEngine.telemetry.value.isRecording) {
            cameraEngine.stopRecording()
        }
    }

    fun setScreenDimmed(dimmed: Boolean) {
        cameraEngine.setScreenDimmed(dimmed)
    }

    fun selectVideoProfile(profileId: String) {
        cameraEngine.selectVideoProfile(profileId)
    }

    fun setOrientationLock(mode: com.example.network.OrientationLockMode) {
        cameraEngine.setOrientationLock(mode)
    }

    fun selectLens(lensId: com.example.network.CameraLensId) {
        cameraEngine.selectLens(lensId)
    }

    fun setZoomRatio(ratio: Float) {
        cameraEngine.setZoomRatio(ratio)
    }

    fun toggleTorch() {
        val state = cameraEngine.telemetry.value
        if (!state.torchSupported) return
        cameraEngine.setTorchEnabled(!state.torchEnabled)
    }

    private fun handleRemoteCommand(command: RemoteCommand) {
        viewModelScope.launch {
            when (command) {
                is RemoteCommand.StartRecord -> cameraEngine.startRecording(command.countdownSec)
                RemoteCommand.StopRecord -> cameraEngine.stopRecording()
                RemoteCommand.CancelCountdown -> cameraEngine.cancelCountdown()
                is RemoteCommand.SetOrientationLock -> cameraEngine.setOrientationLock(command.mode)
                is RemoteCommand.SetVideoProfile -> cameraEngine.selectVideoProfile(command.profileId)
                is RemoteCommand.SetLens -> cameraEngine.selectLens(command.lensId)
                is RemoteCommand.SetZoom -> cameraEngine.setZoomRatio(command.ratio)
                is RemoteCommand.TapFocus -> cameraEngine.tapToFocus(command.normX, command.normY)
                is RemoteCommand.SetExposure -> cameraEngine.setExposureCompensation(command.evIndex)
                is RemoteCommand.SetTorch -> cameraEngine.setTorchEnabled(command.enabled)
                is RemoteCommand.SetDimScreen -> cameraEngine.setScreenDimmed(command.enabled)
                is RemoteCommand.Auth, RemoteCommand.Ping -> Unit
            }
        }
    }

    private fun observeCameraEvents() {
        viewModelScope.launch {
            cameraEngine.telemetry.collectLatest { state ->
                if (!state.isRecording && _hostInfo.value.wifiDroppedDuringRecording) {
                    _hostInfo.value = _hostInfo.value.copy(wifiDroppedDuringRecording = false)
                }
                server.broadcastEvent(ServerEvent.Telemetry(state))
            }
        }

        viewModelScope.launch {
            cameraEngine.savedEvent.collect { msg ->
                server.broadcastEvent(ServerEvent.RecordingSaved(msg, ""))
                showTransientBanner(msg)
            }
        }

        viewModelScope.launch {
            cameraEngine.errorEvent.collect { err ->
                server.broadcastEvent(ServerEvent.ErrorNotice(err))
                showTransientBanner(err)
            }
        }

        viewModelScope.launch {
            cameraEngine.focusResult.collect { result ->
                server.broadcastEvent(ServerEvent.FocusAck(result.normX, result.normY, result.locked))
            }
        }
    }

    private fun showTransientBanner(message: String) {
        viewModelScope.launch {
            _toastBanner.value = message
            delay(2800L)
            if (_toastBanner.value == message) {
                _toastBanner.value = null
            }
        }
    }

    private fun registerWifiMonitor() {
        val cm = connectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val ip = LocalCameraServer.getLocalIpv4Address()
                _hostInfo.value = _hostInfo.value.copy(
                    ipAddress = ip,
                    wifiAvailable = true,
                    wifiDroppedDuringRecording = false
                )
            }

            override fun onLost(network: Network) {
                // Failsafe: NEVER stop recording if Wi-Fi drops!
                val isRec = cameraEngine.telemetry.value.isRecording
                _hostInfo.value = _hostInfo.value.copy(
                    wifiAvailable = false,
                    wifiDroppedDuringRecording = isRec
                )
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun startIpRefreshLoop() {
        viewModelScope.launch {
            while (isActive) {
                val ip = LocalCameraServer.getLocalIpv4Address()
                if (ip != _hostInfo.value.ipAddress) {
                    _hostInfo.value = _hostInfo.value.copy(ipAddress = ip)
                }
                delay(5000L)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkCallback?.let { cb ->
            runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
        }
        nsdManager.unregisterCameraService()
        server.stop()
        cameraEngine.release()
    }
}
