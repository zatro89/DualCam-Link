package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.network.CameraLensId
import com.example.network.CameraTelemetry
import com.example.network.OrientationLockMode
import com.example.network.VideoProfile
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
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TungstenWhite
import kotlin.math.roundToInt

/**
 * One-handed ergonomic bottom control deck for the Controller Phone:
 * - Orientation Lock 3-state selector (disabled while recording)
 * - Hardware-verified Resolution & FPS chips
 * - Multi-lens selector
 * - Precision Smooth Zoom & Exposure Compensation (EV) sliders
 * - Prominent Cinema Shutter button + Timer / Torch / Grid / Dim quick actions
 */
@Composable
fun ControllerBottomDeck(
    telemetry: CameraTelemetry,
    prefs: ControllerUiPreferences,
    displayedZoom: Float,
    displayedEv: Int,
    onSetOrientationLock: (OrientationLockMode) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectLens: (CameraLensId) -> Unit,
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
    val isRecording = telemetry.isRecording

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = CarbonSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, GraphiteBorder),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Orientation Lock 3-State Selector + Resolution/FPS Scroll Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrientationLockControl(
                    currentLock = telemetry.orientationLock,
                    enabled = !isRecording,
                    onSelect = onSetOrientationLock
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    telemetry.supportedProfiles.forEach { profile ->
                        ProfileChip(
                            profile = profile,
                            selected = profile.id == telemetry.activeProfileId,
                            enabled = !isRecording,
                            onClick = { onSelectProfile(profile.id) }
                        )
                    }
                }
            }

            // Row 2: Precision Slider Drawer (Zoom OR Exposure Compensation)
            AnimatedVisibility(visible = prefs.activeSliderTool != ActiveSliderTool.NONE) {
                when (prefs.activeSliderTool) {
                    ActiveSliderTool.ZOOM -> {
                        ZoomSliderPanel(
                            zoomRatio = displayedZoom,
                            minZoom = telemetry.minZoomRatio,
                            maxZoom = telemetry.maxZoomRatio,
                            onZoomChange = onZoomChange,
                            onZoomFinish = onZoomFinish
                        )
                    }
                    ActiveSliderTool.EXPOSURE -> {
                        ExposureSliderPanel(
                            evIndex = displayedEv,
                            evMin = telemetry.evMin,
                            evMax = telemetry.evMax,
                            evStep = telemetry.evStep,
                            onEvChange = onEvChange,
                            onEvFinish = onEvFinish
                        )
                    }
                    ActiveSliderTool.NONE -> Unit
                }
            }

            // Row 3: Lens Switcher + Quick Tool Toggles (Zoom / EV / Torch / Grid / Dim)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                telemetry.supportedLenses.forEach { lens ->
                    val selected = lens.id == telemetry.activeLens
                    Surface(
                        onClick = { if (!isRecording) onSelectLens(lens.id) },
                        enabled = !isRecording,
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) LinkEmeraldSoft else SlateSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (selected) LinkEmerald else GraphiteBorder
                        ),
                        modifier = Modifier
                            .alpha(if (isRecording && !selected) 0.45f else 1f)
                            .testTag("lens_${lens.id.wireValue.lowercase()}")
                    ) {
                        Text(
                            text = lens.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = if (selected) LinkEmerald else TungstenWhite,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                Spacer(Modifier.width(4.dp))

                ToolChip(
                    icon = Icons.Filled.ZoomIn,
                    label = UiFormatters.formatZoom(displayedZoom),
                    active = prefs.activeSliderTool == ActiveSliderTool.ZOOM,
                    accent = LinkEmerald,
                    testTag = "tool_zoom_button",
                    onClick = { onSelectSliderTool(ActiveSliderTool.ZOOM) }
                )

                ToolChip(
                    icon = Icons.Filled.Exposure,
                    label = UiFormatters.formatEv(displayedEv, telemetry.evStep),
                    active = prefs.activeSliderTool == ActiveSliderTool.EXPOSURE,
                    accent = MonitorAmber,
                    testTag = "tool_ev_button",
                    onClick = { onSelectSliderTool(ActiveSliderTool.EXPOSURE) }
                )

                if (telemetry.torchSupported) {
                    ToolChip(
                        icon = if (telemetry.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        label = stringResource(R.string.monitor_torch),
                        active = telemetry.torchEnabled,
                        accent = MonitorAmber,
                        testTag = "tool_torch_button",
                        onClick = onToggleTorch
                    )
                }

                ToolChip(
                    icon = if (prefs.showRuleOfThirds) Icons.Filled.GridOn else Icons.Filled.GridOff,
                    label = stringResource(R.string.monitor_grid),
                    active = prefs.showRuleOfThirds,
                    accent = LinkEmerald,
                    testTag = "tool_grid_button",
                    onClick = onToggleGrid
                )

                ToolChip(
                    icon = Icons.Filled.BrightnessLow,
                    label = stringResource(R.string.monitor_dim_remote),
                    active = telemetry.screenDimmed,
                    accent = MonitorAmber,
                    testTag = "tool_dim_cam_button",
                    onClick = onToggleDimCam
                )
            }

            // Row 4: Primary One-Handed Shutter Bar (Timer | Cinema Shutter | Duration)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Synchronized Countdown Timer Selector
                Surface(
                    onClick = { if (!isRecording) onCycleTimer() },
                    enabled = !isRecording,
                    shape = RoundedCornerShape(14.dp),
                    color = if (prefs.countdownSeconds > 0) MonitorAmberSoft else SlateSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (prefs.countdownSeconds > 0) MonitorAmber else GraphiteBorder
                    ),
                    modifier = Modifier
                        .alpha(if (isRecording) 0.45f else 1f)
                        .testTag("timer_selector_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Timer,
                            contentDescription = null,
                            tint = if (prefs.countdownSeconds > 0) MonitorAmber else CoolSilver,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (prefs.countdownSeconds == 0) {
                                stringResource(R.string.monitor_timer_off)
                            } else {
                                "${prefs.countdownSeconds}s"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = MonoFontFamily,
                            color = if (prefs.countdownSeconds > 0) MonitorAmber else TungstenWhite
                        )
                    }
                }

                // Prominent Cinema Record / Stop Shutter Button
                CinemaShutterButton(
                    isRecording = isRecording,
                    isCountingDown = telemetry.countdownRemainingSec > 0,
                    onClick = onRecordPressed
                )

                // Live Recording Duration Readout
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (isRecording) RecordCrimson.copy(alpha = 0.7f) else GraphiteBorder
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = if (isRecording) "REC TIME" else "READY",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = if (isRecording) RecordCrimson else LinkEmerald
                        )
                        Text(
                            text = UiFormatters.formatTimecode(telemetry.recordingDurationMs),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = TungstenWhite
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrientationLockControl(
    currentLock: OrientationLockMode,
    enabled: Boolean,
    onSelect: (OrientationLockMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (!enabled) MonitorAmber.copy(alpha = 0.45f) else GraphiteBorder
        ),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.6f)
            .testTag("orientation_lock_group")
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OrientationSegment(
                label = stringResource(R.string.monitor_orientation_auto),
                icon = Icons.Filled.ScreenRotation,
                selected = currentLock == OrientationLockMode.AUTO,
                enabled = enabled,
                testTag = "orientation_auto",
                onClick = { onSelect(OrientationLockMode.AUTO) }
            )
            OrientationSegment(
                label = stringResource(R.string.monitor_orientation_16_9),
                icon = Icons.Filled.StayCurrentLandscape,
                selected = currentLock == OrientationLockMode.LOCK_LANDSCAPE_16_9,
                enabled = enabled,
                testTag = "orientation_16_9",
                onClick = { onSelect(OrientationLockMode.LOCK_LANDSCAPE_16_9) }
            )
            OrientationSegment(
                label = stringResource(R.string.monitor_orientation_9_16),
                icon = Icons.Filled.StayCurrentPortrait,
                selected = currentLock == OrientationLockMode.LOCK_PORTRAIT_9_16,
                enabled = enabled,
                testTag = "orientation_9_16",
                onClick = { onSelect(OrientationLockMode.LOCK_PORTRAIT_9_16) }
            )
            if (!enabled) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = stringResource(R.string.monitor_orientation_locked_rec),
                    tint = MonitorAmber,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun OrientationSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = if (selected && label != "Auto") MonitorAmber else LinkEmerald
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accent.copy(alpha = 0.2f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else CoolSilver,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonoFontFamily,
                color = if (selected) accent else CoolSilver
            )
        }
    }
}

@Composable
private fun ProfileChip(
    profile: VideoProfile,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) LinkEmeraldSoft else SlateSurfaceElevated,
        border = BorderStroke(1.dp, if (selected) LinkEmerald else GraphiteBorder),
        modifier = Modifier
            .alpha(if (enabled || selected) 1f else 0.45f)
            .testTag("profile_${profile.id}")
    ) {
        Text(
            text = "${profile.resolutionTag} ${profile.fps}p",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = MonoFontFamily,
            color = if (selected) LinkEmerald else TungstenWhite,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ZoomSliderPanel(
    zoomRatio: Float,
    minZoom: Float,
    maxZoom: Float,
    onZoomChange: (Float) -> Unit,
    onZoomFinish: (Float) -> Unit
) {
    val safeMax = maxZoom.coerceAtLeast(minZoom + 0.1f)
    val clamped = zoomRatio.coerceIn(minZoom, safeMax)
    val presets = buildList {
        if (minZoom <= 0.75f) add(minZoom)
        add(1.0f)
        if (safeMax >= 2.0f) add(2.0f)
        if (safeMax >= 5.0f) add(5.0f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurfaceElevated,
        border = BorderStroke(1.dp, GraphiteBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ZOOM ${UiFormatters.formatZoom(clamped)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonoFontFamily,
                    color = LinkEmerald
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        Surface(
                            onClick = {
                                onZoomChange(preset)
                                onZoomFinish(preset)
                            },
                            shape = RoundedCornerShape(6.dp),
                            color = ObsidianBlack,
                            border = BorderStroke(1.dp, GraphiteBorder)
                        ) {
                            Text(
                                text = UiFormatters.formatZoom(preset),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = CoolSilver,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            Slider(
                value = clamped,
                onValueChange = onZoomChange,
                onValueChangeFinished = { onZoomFinish(clamped) },
                valueRange = minZoom..safeMax,
                colors = SliderDefaults.colors(
                    thumbColor = LinkEmerald,
                    activeTrackColor = LinkEmerald,
                    inactiveTrackColor = GraphiteBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("zoom_slider")
            )
        }
    }
}

@Composable
private fun ExposureSliderPanel(
    evIndex: Int,
    evMin: Int,
    evMax: Int,
    evStep: Float,
    onEvChange: (Int) -> Unit,
    onEvFinish: () -> Unit
) {
    val safeMax = evMax.coerceAtLeast(evMin + 1)
    val clamped = evIndex.coerceIn(evMin, safeMax)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurfaceElevated,
        border = BorderStroke(1.dp, GraphiteBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "EXPOSURE ${UiFormatters.formatEv(clamped, evStep)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonoFontFamily,
                    color = MonitorAmber
                )
                Surface(
                    onClick = {
                        onEvChange(0)
                        onEvFinish()
                    },
                    shape = RoundedCornerShape(6.dp),
                    color = ObsidianBlack,
                    border = BorderStroke(1.dp, GraphiteBorder)
                ) {
                    Text(
                        text = "RESET 0.0",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFontFamily,
                        color = CoolSilver,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Slider(
                value = clamped.toFloat(),
                onValueChange = { onEvChange(it.roundToInt()) },
                onValueChangeFinished = onEvFinish,
                valueRange = evMin.toFloat()..safeMax.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MonitorAmber,
                    activeTrackColor = MonitorAmber,
                    inactiveTrackColor = GraphiteBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("exposure_slider")
            )
        }
    }
}

@Composable
private fun ToolChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (active) accent.copy(alpha = 0.18f) else SlateSurfaceElevated,
        border = BorderStroke(1.dp, if (active) accent else GraphiteBorder),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) accent else CoolSilver,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonoFontFamily,
                color = if (active) accent else TungstenWhite
            )
        }
    }
}

@Composable
private fun CinemaShutterButton(
    isRecording: Boolean,
    isCountingDown: Boolean,
    onClick: () -> Unit
) {
    val recordDesc = stringResource(R.string.cd_record_toggle)
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(ObsidianBlack)
            .clickable(onClick = onClick)
            .testTag("controller_record_button")
            .semantics { contentDescription = recordDesc },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(70.dp),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(
                3.dp,
                when {
                    isRecording -> RecordCrimson
                    isCountingDown -> MonitorAmber
                    else -> TungstenWhite
                }
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(if (isRecording) 28.dp else 54.dp)
                        .clip(if (isRecording) RoundedCornerShape(7.dp) else CircleShape)
                        .background(
                            if (isCountingDown) MonitorAmber else RecordCrimson
                        )
                )
            }
        }
    }
}
