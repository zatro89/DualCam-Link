package com.example.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.network.ActiveOrientation
import com.example.network.OrientationLockMode
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoolSilver
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.LinkEmeraldSoft
import com.example.ui.theme.MonitorAmber
import com.example.ui.theme.MonitorAmberSoft
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RecordCrimson
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TungstenWhite

@Composable
fun CameraPhoneScreen(
    onNavigateBack: () -> Unit,
    viewModel: CameraPhoneViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val hostInfo by viewModel.hostInfo.collectAsStateWithLifecycle()
    val toastBanner by viewModel.toastBanner.collectAsStateWithLifecycle()

    var showExitConfirm by remember { mutableStateOf(false) }
    var activePicker by remember { mutableStateOf(CameraQuickPicker.NONE) }
    var showZoomSlider by remember { mutableStateOf(false) }
    var dragZoom by remember { mutableStateOf<Float?>(null) }

    // Keep screen awake during active Camera Phone session and manage Battery Saver Dim brightness
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.let { w ->
                val params = w.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = params
            }
        }
    }

    LaunchedEffect(telemetry.screenDimmed) {
        if (telemetry.screenDimmed) {
            activePicker = CameraQuickPicker.NONE
            showZoomSlider = false
        }
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val params = window.attributes
        params.screenBrightness = if (telemetry.screenDimmed) {
            0.01f
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = params
    }

    LaunchedEffect(telemetry.isRecording) {
        if (telemetry.isRecording) {
            activePicker = CameraQuickPicker.NONE
        }
    }

    val handleExit = {
        when {
            activePicker != CameraQuickPicker.NONE -> activePicker = CameraQuickPicker.NONE
            telemetry.isRecording -> showExitConfirm = true
            else -> onNavigateBack()
        }
    }

    BackHandler(onBack = handleExit)

    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val recDotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "rec_dot_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // Full-bleed CameraX PreviewView with clean lifecycle-aligned surface teardown
        val previewView = remember(context) {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FIT_CENTER
                implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            }
        }

        DisposableEffect(lifecycleOwner, previewView) {
            viewModel.attachCamera(lifecycleOwner, previewView.surfaceProvider)
            onDispose {
                viewModel.detachCamera()
            }
        }

        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(activePicker) {
                    if (activePicker != CameraQuickPicker.NONE) {
                        detectTapGestures(onTap = { activePicker = CameraQuickPicker.NONE })
                    }
                }
        )

        // Subtle top & bottom gradient scrims for legible HUD
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xD8080A0D), Color.Transparent)
                    )
                )
                .padding(bottom = 48.dp)
        )

        // Camera Phone HUD Overlay
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP HUD: Back + Pairing Code + Local Address + Telemetry
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = CarbonSurface.copy(alpha = 0.82f),
                        border = BorderStroke(1.dp, GraphiteBorder)
                    ) {
                        IconButton(
                            onClick = handleExit,
                            modifier = Modifier.testTag("camera_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                tint = TungstenWhite
                            )
                        }
                    }

                    // Active Recording / Connection Status Pill
                    if (telemetry.isRecording) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = RecordCrimson.copy(alpha = 0.2f),
                            border = BorderStroke(1.dp, RecordCrimson)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .alpha(recDotAlpha)
                                        .background(RecordCrimson, CircleShape)
                                )
                                Text(
                                    text = "REC ${UiFormatters.formatTimecode(telemetry.recordingDurationMs)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = MonoFontFamily,
                                    color = TungstenWhite
                                )
                            }
                        }
                    } else {
                        val connected = telemetry.connectedControllers > 0
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = CarbonSurface.copy(alpha = 0.85f),
                            border = BorderStroke(
                                1.dp,
                                if (connected) LinkEmerald else GraphiteBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            if (connected) LinkEmerald else MonitorAmber,
                                            CircleShape
                                        )
                                )
                                Text(
                                    text = when (telemetry.connectedControllers) {
                                        0 -> stringResource(R.string.camera_waiting_controller)
                                        1 -> stringResource(R.string.camera_controller_connected)
                                        else -> stringResource(R.string.camera_controllers_connected, telemetry.connectedControllers)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TungstenWhite
                                )
                            }
                        }
                    }

                    // Battery & Storage mini pill
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CarbonSurface.copy(alpha = 0.82f),
                        border = BorderStroke(1.dp, GraphiteBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.BatteryStd,
                                    contentDescription = null,
                                    tint = if (telemetry.batteryPercent <= 15) RecordCrimson else LinkEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${telemetry.batteryPercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = TungstenWhite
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
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = CoolSilver
                                )
                            }
                        }
                    }
                }

                // Prominent 4-Digit Pairing Code + Local IP Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = CarbonSurface.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, GraphiteBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.camera_pairing_code_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = LinkEmerald,
                                fontFamily = MonoFontFamily
                            )
                            Text(
                                text = hostInfo.pairingCode.chunked(1).joinToString(" "),
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = TungstenWhite,
                                modifier = Modifier.testTag("camera_pairing_code")
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.camera_local_address_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = CoolSilver,
                                fontFamily = MonoFontFamily
                            )
                            Text(
                                text = "${hostInfo.ipAddress}:${hostInfo.port}",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = MonoFontFamily,
                                color = TungstenWhite,
                                modifier = Modifier.testTag("camera_ip_address")
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val activeProfileLabel = telemetry.supportedProfiles
                                    .firstOrNull { it.id == telemetry.activeProfileId }?.label ?: "1080p 60fps"
                                InteractiveHudPill(
                                    text = activeProfileLabel,
                                    accent = if (activePicker == CameraQuickPicker.RESOLUTION_FPS) LinkEmerald else TungstenWhite,
                                    leadingIcon = Icons.Filled.Tune,
                                    enabled = !telemetry.isRecording,
                                    selected = activePicker == CameraQuickPicker.RESOLUTION_FPS,
                                    testTag = "camera_resolution_pill",
                                    contentDesc = stringResource(R.string.cd_resolution_picker),
                                    onClick = {
                                        activePicker = if (activePicker == CameraQuickPicker.RESOLUTION_FPS) {
                                            CameraQuickPicker.NONE
                                        } else {
                                            CameraQuickPicker.RESOLUTION_FPS
                                        }
                                    }
                                )
                                val orientText = if (telemetry.activeOrientation == ActiveOrientation.LANDSCAPE_16_9) "16:9" else "9:16"
                                val isLocked = telemetry.orientationLock != OrientationLockMode.AUTO
                                InteractiveHudPill(
                                    text = if (isLocked) "$orientText LOCK" else "$orientText AUTO",
                                    accent = if (isLocked) MonitorAmber else LinkEmerald,
                                    leadingIcon = if (isLocked) Icons.Filled.Lock else Icons.Filled.ScreenRotation,
                                    enabled = !telemetry.isRecording,
                                    selected = activePicker == CameraQuickPicker.ORIENTATION_LOCK,
                                    testTag = "camera_orientation_pill",
                                    contentDesc = stringResource(R.string.cd_orientation_picker),
                                    onClick = {
                                        activePicker = if (activePicker == CameraQuickPicker.ORIENTATION_LOCK) {
                                            CameraQuickPicker.NONE
                                        } else {
                                            CameraQuickPicker.ORIENTATION_LOCK
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // Floating Quick Picker Panels (Resolution/FPS or Orientation Lock)
                AnimatedVisibility(
                    visible = activePicker == CameraQuickPicker.RESOLUTION_FPS,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    ResolutionQuickPickerPanel(
                        profiles = telemetry.supportedProfiles,
                        activeProfileId = telemetry.activeProfileId,
                        isRecording = telemetry.isRecording,
                        onSelectProfile = { profileId -> viewModel.selectVideoProfile(profileId) },
                        onDismiss = { activePicker = CameraQuickPicker.NONE }
                    )
                }

                AnimatedVisibility(
                    visible = activePicker == CameraQuickPicker.ORIENTATION_LOCK,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    OrientationQuickPickerPanel(
                        currentLock = telemetry.orientationLock,
                        isRecording = telemetry.isRecording,
                        onSelectMode = { mode -> viewModel.setOrientationLock(mode) },
                        onDismiss = { activePicker = CameraQuickPicker.NONE }
                    )
                }

                // Disconnect Failsafe Banner
                AnimatedVisibility(visible = hostInfo.wifiDroppedDuringRecording) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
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
                                text = stringResource(R.string.camera_failsafe_banner),
                                style = MaterialTheme.typography.labelLarge,
                                color = TungstenWhite
                            )
                        }
                    }
                }

                // Non-blocking Saved Toast Banner
                AnimatedVisibility(
                    visible = toastBanner != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    toastBanner?.let { msg ->
                        Surface(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            shape = RoundedCornerShape(999.dp),
                            color = LinkEmeraldSoft,
                            border = BorderStroke(1.dp, LinkEmerald)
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
            }

            // BOTTOM CONTROLS: Local Lens / Zoom / Torch Strip + Dim & Local Record Bar
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CameraLocalControlStrip(
                    telemetry = telemetry,
                    displayedZoom = dragZoom ?: telemetry.zoomRatio,
                    showZoomSlider = showZoomSlider,
                    onSelectLens = { lensId ->
                        dragZoom = null
                        viewModel.selectLens(lensId)
                    },
                    onToggleZoomSlider = { showZoomSlider = !showZoomSlider },
                    onZoomChange = { ratio ->
                        dragZoom = ratio
                        viewModel.setZoomRatio(ratio)
                    },
                    onZoomFinish = { ratio ->
                        viewModel.setZoomRatio(ratio)
                        dragZoom = null
                    },
                    onToggleTorch = { viewModel.toggleTorch() }
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = CarbonSurface.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, GraphiteBorder)
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Battery Saver Dim Button
                    Surface(
                        onClick = { viewModel.setScreenDimmed(true) },
                        shape = RoundedCornerShape(14.dp),
                        color = SlateSurfaceElevated,
                        border = BorderStroke(1.dp, GraphiteBorder),
                        modifier = Modifier.testTag("camera_dim_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BrightnessLow,
                                contentDescription = stringResource(R.string.cd_dim_toggle),
                                tint = MonitorAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.camera_dim_screen),
                                style = MaterialTheme.typography.labelLarge,
                                color = TungstenWhite
                            )
                        }
                    }

                    // Local Record / Stop Failsafe Button
                    Button(
                        onClick = { viewModel.toggleLocalRecording() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (telemetry.isRecording) RecordCrimson else SlateSurfaceElevated,
                            contentColor = TungstenWhite
                        ),
                        border = BorderStroke(1.dp, RecordCrimson),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("camera_local_record_button")
                    ) {
                        Icon(
                            imageVector = if (telemetry.isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                            contentDescription = stringResource(R.string.cd_record_toggle),
                            tint = if (telemetry.isRecording) TungstenWhite else RecordCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (telemetry.isRecording) R.string.camera_stop_recording else R.string.camera_start_recording
                            ),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                }
            }
        }

        // Synchronized Countdown Overlay
        AnimatedVisibility(
            visible = telemetry.countdownRemainingSec > 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = ObsidianBlack.copy(alpha = 0.72f),
                border = BorderStroke(2.dp, MonitorAmber)
            ) {
                Box(
                    modifier = Modifier.size(132.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = telemetry.countdownRemainingSec.toString(),
                        fontFamily = MonoFontFamily,
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = MonitorAmber
                    )
                }
            }
        }

        // Near-Black OLED Battery Saver Curtain
        AnimatedVisibility(
            visible = telemetry.screenDimmed,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(200))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFA000000))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { viewModel.setScreenDimmed(false) }
                        )
                    }
                    .testTag("camera_dim_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    if (telemetry.isRecording) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .alpha(recDotAlpha)
                                    .background(RecordCrimson.copy(alpha = 0.65f), CircleShape)
                            )
                            Text(
                                text = UiFormatters.formatTimecode(telemetry.recordingDurationMs),
                                fontFamily = MonoFontFamily,
                                fontSize = 20.sp,
                                color = RecordCrimson.copy(alpha = 0.65f)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.camera_dim_wake_hint),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = Color(0xFF475166),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            containerColor = SlateSurfaceElevated,
            titleContentColor = TungstenWhite,
            textContentColor = CoolSilver,
            title = { Text(stringResource(R.string.camera_exit_confirm_title)) },
            text = { Text(stringResource(R.string.camera_exit_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirm = false
                        viewModel.stopRecordingIfActive()
                        onNavigateBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RecordCrimson)
                ) {
                    Text(stringResource(R.string.camera_exit_stop_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text(stringResource(R.string.camera_stay), color = LinkEmerald)
                }
            }
        )
    }
}

@Composable
private fun InteractiveHudPill(
    text: String,
    accent: Color,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    selected: Boolean,
    testTag: String,
    contentDesc: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) accent.copy(alpha = 0.2f) else SlateSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (selected) accent else accent.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.65f)
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (!enabled) Icons.Filled.Lock else leadingIcon,
                contentDescription = null,
                tint = if (!enabled) MonitorAmber else accent,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = accent
            )
            if (enabled) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
