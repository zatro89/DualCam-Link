package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.network.ActiveOrientation
import com.example.network.DecodedPreviewFrame
import com.example.network.DiscoveredCamera
import com.example.network.LinkStatus
import com.example.network.OrientationLockMode
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoolSilver
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.LinkEmeraldSoft
import com.example.ui.theme.MonitorAmber
import com.example.ui.theme.MonitorAmberSoft
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RecordCrimson
import com.example.ui.theme.RecordCrimsonSoft
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TungstenWhite

@Composable
fun ControllerScreen(
    onNavigateBack: () -> Unit,
    viewModel: ControllerViewModel = viewModel()
) {
    val linkStatus by viewModel.linkStatus.collectAsStateWithLifecycle()
    val discoveredCameras by viewModel.discoveredCameras.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val latestFrame by viewModel.latestFrame.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val focusReticle by viewModel.focusReticle.collectAsStateWithLifecycle()
    val localZoom by viewModel.localZoom.collectAsStateWithLifecycle()
    val localEv by viewModel.localEv.collectAsStateWithLifecycle()

    BackHandler {
        if (linkStatus == LinkStatus.CONNECTED || linkStatus == LinkStatus.LINK_LOST) {
            viewModel.disconnect()
        } else {
            onNavigateBack()
        }
    }

    if (linkStatus == LinkStatus.CONNECTED || linkStatus == LinkStatus.LINK_LOST) {
        RemoteMonitorStage(
            linkStatus = linkStatus,
            telemetry = telemetry,
            latestFrame = latestFrame,
            prefs = prefs,
            displayedZoom = localZoom ?: telemetry.zoomRatio,
            displayedEv = localEv ?: telemetry.evIndex,
            toastMessage = toastMessage,
            focusReticle = focusReticle,
            onDisconnect = { viewModel.disconnect() },
            onReconnect = { viewModel.reconnect() },
            onTapFocus = { x, y -> viewModel.tapToFocus(x, y) },
            onSetOrientationLock = { viewModel.setOrientationLock(it) },
            onSelectProfile = { viewModel.selectVideoProfile(it) },
            onSelectLens = { viewModel.selectLens(it) },
            onZoomChange = { viewModel.setZoomRatio(it) },
            onZoomFinish = { viewModel.finishZoomGesture(it) },
            onEvChange = { viewModel.setExposure(it) },
            onEvFinish = { viewModel.finishExposureGesture() },
            onSelectSliderTool = { viewModel.selectSliderTool(it) },
            onRecordPressed = { viewModel.onRecordButtonPressed() },
            onCycleTimer = { viewModel.cycleCountdownTimer() },
            onToggleTorch = { viewModel.toggleTorch() },
            onToggleGrid = { viewModel.toggleRuleOfThirds() },
            onToggleDimCam = { viewModel.toggleRemoteDim() }
        )
    } else {
        DiscoveryAndPairingScreen(
            discoveredCameras = discoveredCameras,
            isScanning = isScanning,
            isConnecting = linkStatus == LinkStatus.CONNECTING,
            authError = authError,
            prefs = prefs,
            onBack = onNavigateBack,
            onRescan = { viewModel.startDiscovery() },
            onManualIpChange = { viewModel.updateManualIp(it) },
            onManualPortChange = { viewModel.updateManualPort(it) },
            onManualCodeChange = { viewModel.updateManualCode(it) },
            onConnect = { host, port, code -> viewModel.connectToCamera(host, port, code) }
        )
    }
}

@Composable
private fun DiscoveryAndPairingScreen(
    discoveredCameras: List<DiscoveredCamera>,
    isScanning: Boolean,
    isConnecting: Boolean,
    authError: String?,
    prefs: ControllerUiPreferences,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onManualIpChange: (String) -> Unit,
    onManualPortChange: (String) -> Unit,
    onManualCodeChange: (String) -> Unit,
    onConnect: (String, Int, String) -> Unit
) {
    var selectedCameraForPin by remember { mutableStateOf<DiscoveredCamera?>(null) }
    var dialogPin by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = CarbonSurface,
                            border = BorderStroke(1.dp, GraphiteBorder)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("discovery_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = TungstenWhite
                                )
                            }
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.controller_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = TungstenWhite
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(11.dp),
                                        strokeWidth = 1.8.dp,
                                        color = LinkEmerald
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.controller_scanning),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = LinkEmerald
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onRescan,
                        shape = RoundedCornerShape(12.dp),
                        color = SlateSurfaceElevated,
                        border = BorderStroke(1.dp, GraphiteBorder),
                        modifier = Modifier.testTag("rescan_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = LinkEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.controller_rescan),
                                style = MaterialTheme.typography.labelMedium,
                                color = TungstenWhite
                            )
                        }
                    }
                }
            }

            // Auth / Connection Error Banner
            if (!authError.isNullOrBlank()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = RecordCrimsonSoft,
                        border = BorderStroke(1.dp, RecordCrimson)
                    ) {
                        Text(
                            text = authError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TungstenWhite,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // Discovered Cameras List or Empty State
            if (discoveredCameras.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = CarbonSurface,
                        border = BorderStroke(1.dp, GraphiteBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = MutedSteel,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = stringResource(R.string.controller_no_devices),
                                style = MaterialTheme.typography.bodyMedium,
                                color = CoolSilver,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(discoveredCameras, key = { "${it.host}:${it.port}" }) { camera ->
                    Surface(
                        onClick = {
                            dialogPin = ""
                            selectedCameraForPin = camera
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discovered_camera_${camera.host}"),
                        shape = RoundedCornerShape(18.dp),
                        color = CarbonSurface,
                        border = BorderStroke(1.dp, LinkEmerald.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = LinkEmeraldSoft
                                ) {
                                    Box(
                                        modifier = Modifier.size(44.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Videocam,
                                            contentDescription = null,
                                            tint = LinkEmerald
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = camera.deviceLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TungstenWhite
                                    )
                                    Text(
                                        text = "${camera.host}:${camera.port}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = CoolSilver
                                    )
                                }
                            }
                            Text(
                                text = "PAIR",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = MonoFontFamily,
                                color = LinkEmerald
                            )
                        }
                    }
                }
            }

            // Manual IP + Port Fallback Card
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = CarbonSurface,
                    border = BorderStroke(1.dp, GraphiteBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.controller_manual_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TungstenWhite
                            )
                            Text(
                                text = stringResource(R.string.controller_manual_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = CoolSilver
                            )
                        }

                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LinkEmerald,
                            unfocusedBorderColor = GraphiteBorder,
                            focusedTextColor = TungstenWhite,
                            unfocusedTextColor = TungstenWhite,
                            focusedLabelColor = LinkEmerald,
                            unfocusedLabelColor = CoolSilver,
                            cursorColor = LinkEmerald
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = prefs.manualIp,
                                onValueChange = onManualIpChange,
                                label = { Text(stringResource(R.string.controller_ip_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(1.7f)
                                    .testTag("manual_ip_input")
                            )
                            OutlinedTextField(
                                value = prefs.manualPort,
                                onValueChange = onManualPortChange,
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .testTag("manual_port_input")
                            )
                        }

                        OutlinedTextField(
                            value = prefs.manualCode,
                            onValueChange = onManualCodeChange,
                            label = { Text(stringResource(R.string.controller_code_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_code_input")
                        )

                        val canManualConnect = !isConnecting &&
                            prefs.manualIp.isNotBlank() &&
                            (prefs.manualPort.toIntOrNull() ?: 0) in 1..65535 &&
                            prefs.manualCode.length == 4

                        Button(
                            onClick = {
                                val port = prefs.manualPort.toIntOrNull() ?: 8765
                                onConnect(prefs.manualIp, port, prefs.manualCode)
                            },
                            enabled = canManualConnect,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LinkEmerald,
                                contentColor = ObsidianBlack,
                                disabledContainerColor = SlateSurfaceElevated,
                                disabledContentColor = MutedSteel
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("manual_connect_button")
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = ObsidianBlack
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.controller_connecting))
                            } else {
                                Text(
                                    text = stringResource(R.string.controller_connect),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 4-Digit Pairing Code Dialog for mDNS-discovered cameras
    selectedCameraForPin?.let { cam ->
        AlertDialog(
            onDismissRequest = { selectedCameraForPin = null },
            containerColor = SlateSurfaceElevated,
            titleContentColor = TungstenWhite,
            textContentColor = CoolSilver,
            title = { Text(stringResource(R.string.controller_pair_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(
                            R.string.controller_pair_dialog_subtitle,
                            cam.deviceLabel,
                            cam.host,
                            cam.port
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = dialogPin,
                        onValueChange = { dialogPin = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(stringResource(R.string.controller_code_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pair_dialog_code_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val code = dialogPin
                        selectedCameraForPin = null
                        onConnect(cam.host, cam.port, code)
                    },
                    enabled = dialogPin.length == 4,
                    colors = ButtonDefaults.buttonColors(containerColor = LinkEmerald, contentColor = ObsidianBlack),
                    modifier = Modifier.testTag("pair_dialog_connect_button")
                ) {
                    Text(stringResource(R.string.controller_connect))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedCameraForPin = null }) {
                    Text(stringResource(R.string.perm_cancel), color = CoolSilver)
                }
            }
        )
    }
}

@Composable
private fun RemoteMonitorStage(
    linkStatus: LinkStatus,
    telemetry: com.example.network.CameraTelemetry,
    latestFrame: DecodedPreviewFrame?,
    prefs: ControllerUiPreferences,
    displayedZoom: Float,
    displayedEv: Int,
    toastMessage: String?,
    focusReticle: FocusReticleState?,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onSetOrientationLock: (OrientationLockMode) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectLens: (com.example.network.CameraLensId) -> Unit,
    onZoomChange: (Float) -> Unit,
    onZoomFinish: (Float) -> Unit,
    onEvChange: (Int) -> Unit,
    onEvFinish: () -> Unit,
    onSelectSliderTool: (ActiveSliderTool) -> Unit,
    onRecordPressed: () -> Unit,
    onCycleTimer: () -> Unit,
    onToggleTorch: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleDimCam: () -> Unit
) {
    val activeOrientation = latestFrame?.orientation ?: telemetry.activeOrientation
    val targetAspect = if (latestFrame != null && latestFrame.height > 0) {
        (latestFrame.width.toFloat() / latestFrame.height.toFloat()).coerceIn(0.45f, 2.2f)
    } else {
        activeOrientation.aspectRatio
    }
    val animatedAspect by animateFloatAsState(
        targetValue = targetAspect,
        animationSpec = tween(220),
        label = "preview_aspect"
    )

    val pulseTransition = rememberInfiniteTransition(label = "monitor_pulse")
    val recAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "monitor_rec_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // TOP TELEMETRY BAR
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = CarbonSurface,
            border = BorderStroke(1.dp, GraphiteBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Connection + REC Tally Status
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isLive = linkStatus == LinkStatus.CONNECTED
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(if (telemetry.isRecording) recAlpha else 1f)
                            .background(
                                when {
                                    !isLive -> MonitorAmber
                                    telemetry.isRecording -> RecordCrimson
                                    else -> LinkEmerald
                                },
                                CircleShape
                            )
                    )
                    Text(
                        text = when {
                            !isLive -> "OFFLINE"
                            telemetry.isRecording -> "REC"
                            else -> stringResource(R.string.monitor_live_badge)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = MonoFontFamily,
                        color = when {
                            !isLive -> MonitorAmber
                            telemetry.isRecording -> RecordCrimson
                            else -> LinkEmerald
                        }
                    )

                    // Active Orientation State Pill
                    val orientLabel = if (activeOrientation == ActiveOrientation.LANDSCAPE_16_9) "16:9" else "9:16"
                    val isLocked = telemetry.orientationLock != OrientationLockMode.AUTO
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SlateSurfaceElevated,
                        border = BorderStroke(1.dp, if (isLocked) MonitorAmber.copy(alpha = 0.55f) else GraphiteBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (isLocked) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MonitorAmber,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                            Text(
                                text = if (isLocked) "$orientLabel LOCK" else "$orientLabel AUTO",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = if (isLocked) MonitorAmber else CoolSilver
                            )
                        }
                    }
                }

                // Battery %, Free Storage GB, and Disconnect Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (telemetry.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                            contentDescription = null,
                            tint = if (telemetry.batteryPercent <= 15) RecordCrimson else LinkEmerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${telemetry.batteryPercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = TungstenWhite,
                            modifier = Modifier.testTag("telemetry_battery")
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.SdStorage,
                            contentDescription = null,
                            tint = CoolSilver,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = UiFormatters.formatStorageGb(telemetry.freeStorageGb),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = CoolSilver,
                            modifier = Modifier.testTag("telemetry_storage")
                        )
                    }

                    IconButton(
                        onClick = onDisconnect,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("disconnect_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.monitor_disconnect),
                            tint = CoolSilver,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // LIVE PREVIEW VIEWPORT STAGE (adapts dynamically to 16:9 or 9:16)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ObsidianBlack)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(animatedAspect, matchHeightConstraintsFirst = activeOrientation == ActiveOrientation.PORTRAIT_9_16)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CarbonSurface)
                    .pointerInput(linkStatus) {
                        if (linkStatus == LinkStatus.CONNECTED) {
                            detectTapGestures { offset ->
                                if (size.width > 0 && size.height > 0) {
                                    val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    onTapFocus(nx, ny)
                                }
                            }
                        }
                    }
                    .testTag("live_preview_surface"),
                contentAlignment = Alignment.Center
            ) {
                if (latestFrame != null) {
                    Image(
                        bitmap = latestFrame.bitmap,
                        contentDescription = stringResource(R.string.cd_live_preview),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        CircularProgressIndicator(
                            color = LinkEmerald,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = stringResource(R.string.monitor_waiting_stream),
                            style = MaterialTheme.typography.bodySmall,
                            color = CoolSilver,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Rule of Thirds Grid Overlay + Active Recording Tally Border + Tap-to-Focus Reticle
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (prefs.showRuleOfThirds) {
                        val gridColor = Color.White.copy(alpha = 0.28f)
                        val stroke = 1.dp.toPx()
                        val thirdW = size.width / 3f
                        val thirdH = size.height / 3f
                        drawLine(gridColor, Offset(thirdW, 0f), Offset(thirdW, size.height), stroke)
                        drawLine(gridColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), stroke)
                        drawLine(gridColor, Offset(0f, thirdH), Offset(size.width, thirdH), stroke)
                        drawLine(gridColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), stroke)
                    }

                    if (telemetry.isRecording) {
                        drawRect(
                            color = RecordCrimson.copy(alpha = 0.85f),
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }

                    focusReticle?.let { reticle ->
                        val cx = reticle.normX * size.width
                        val cy = reticle.normY * size.height
                        val boxSize = 56.dp.toPx()
                        val half = boxSize / 2f
                        val color = if (reticle.confirmed && reticle.locked) LinkEmerald else MonitorAmber
                        drawRect(
                            color = color,
                            topLeft = Offset(cx - half, cy - half),
                            size = Size(boxSize, boxSize),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = color,
                            radius = 3.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }
                }
            }

            // Synchronized Countdown Overlay on Controller
            androidx.compose.animation.AnimatedVisibility(
                visible = telemetry.countdownRemainingSec > 0,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianBlack.copy(alpha = 0.78f),
                    border = BorderStroke(2.dp, MonitorAmber)
                ) {
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = telemetry.countdownRemainingSec.toString(),
                            fontFamily = MonoFontFamily,
                            fontSize = 56.sp,
                            fontWeight = FontWeight.Bold,
                            color = MonitorAmber
                        )
                    }
                }
            }

            // Non-blocking "Saved to DCIM/Camera" Toast Pill (No Post-Recording Review Screen)
            androidx.compose.animation.AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            ) {
                toastMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianBlack.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, LinkEmerald),
                        modifier = Modifier.testTag("saved_toast_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = LinkEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelLarge,
                                color = TungstenWhite
                            )
                        }
                    }
                }
            }

            // Link Lost Reconnect Overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = linkStatus == LinkStatus.LINK_LOST,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MonitorAmberSoft,
                    border = BorderStroke(1.dp, MonitorAmber)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiOff,
                            contentDescription = null,
                            tint = MonitorAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.monitor_reconnecting),
                            style = MaterialTheme.typography.labelMedium,
                            color = TungstenWhite,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        OutlinedButton(
                            onClick = onReconnect,
                            border = BorderStroke(1.dp, MonitorAmber),
                            modifier = Modifier.testTag("reconnect_button")
                        ) {
                            Text(
                                text = stringResource(R.string.monitor_reconnect_action),
                                color = MonitorAmber
                            )
                        }
                    }
                }
            }
        }

        // ONE-HANDED BOTTOM CONTROL DECK
        ControllerBottomDeck(
            telemetry = telemetry,
            prefs = prefs,
            displayedZoom = displayedZoom,
            displayedEv = displayedEv,
            onSetOrientationLock = onSetOrientationLock,
            onSelectProfile = onSelectProfile,
            onSelectLens = onSelectLens,
            onZoomChange = onZoomChange,
            onZoomFinish = onZoomFinish,
            onEvChange = onEvChange,
            onEvFinish = onEvFinish,
            onSelectSliderTool = onSelectSliderTool,
            onRecordPressed = onRecordPressed,
            onCycleTimer = onCycleTimer,
            onToggleTorch = onToggleTorch,
            onToggleGrid = onToggleGrid,
            onToggleDimCam = onToggleDimCam
        )
    }
}
