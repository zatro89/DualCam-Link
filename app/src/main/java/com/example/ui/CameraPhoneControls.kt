package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TungstenWhite

enum class CameraQuickPicker {
    NONE,
    RESOLUTION_FPS,
    ORIENTATION_LOCK
}

@Composable
fun ResolutionQuickPickerPanel(
    profiles: List<VideoProfile>,
    activeProfileId: String,
    isRecording: Boolean,
    onSelectProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("camera_resolution_picker_panel"),
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, LinkEmerald.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.camera_picker_resolution_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TungstenWhite,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.perm_cancel),
                        tint = CoolSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            profiles.forEach { profile ->
                val selected = profile.id == activeProfileId
                Surface(
                    onClick = {
                        if (!isRecording) {
                            onSelectProfile(profile.id)
                            onDismiss()
                        }
                    },
                    enabled = !isRecording,
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) LinkEmeraldSoft else SlateSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (selected) LinkEmerald else GraphiteBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("camera_profile_option_${profile.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = profile.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = MonoFontFamily,
                                color = if (selected) LinkEmerald else TungstenWhite
                            )
                            Text(
                                text = "${profile.width} × ${profile.height} • ${profile.fps} fps",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = CoolSilver
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = LinkEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OrientationQuickPickerPanel(
    currentLock: OrientationLockMode,
    isRecording: Boolean,
    onSelectMode: (OrientationLockMode) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("camera_orientation_picker_panel"),
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MonitorAmber.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.camera_picker_orientation_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TungstenWhite,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.perm_cancel),
                        tint = CoolSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            OrientationPickerRow(
                title = stringResource(R.string.monitor_orientation_auto),
                subtitle = stringResource(R.string.camera_picker_orientation_auto_desc),
                icon = Icons.Filled.ScreenRotation,
                selected = currentLock == OrientationLockMode.AUTO,
                enabled = !isRecording,
                testTag = "camera_orientation_option_auto",
                onClick = {
                    onSelectMode(OrientationLockMode.AUTO)
                    onDismiss()
                }
            )
            OrientationPickerRow(
                title = "Lock 16:9 Landscape",
                subtitle = stringResource(R.string.camera_picker_orientation_16_9_desc),
                icon = Icons.Filled.StayCurrentLandscape,
                selected = currentLock == OrientationLockMode.LOCK_LANDSCAPE_16_9,
                enabled = !isRecording,
                testTag = "camera_orientation_option_16_9",
                onClick = {
                    onSelectMode(OrientationLockMode.LOCK_LANDSCAPE_16_9)
                    onDismiss()
                }
            )
            OrientationPickerRow(
                title = "Lock 9:16 Portrait",
                subtitle = stringResource(R.string.camera_picker_orientation_9_16_desc),
                icon = Icons.Filled.StayCurrentPortrait,
                selected = currentLock == OrientationLockMode.LOCK_PORTRAIT_9_16,
                enabled = !isRecording,
                testTag = "camera_orientation_option_9_16",
                onClick = {
                    onSelectMode(OrientationLockMode.LOCK_PORTRAIT_9_16)
                    onDismiss()
                }
            )
        }
    }
}

@Composable
private fun OrientationPickerRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = if (title == "Auto") LinkEmerald else MonitorAmber
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else SlateSurfaceElevated,
        border = BorderStroke(1.dp, if (selected) accent else GraphiteBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) accent else CoolSilver,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = MonoFontFamily,
                        color = if (selected) accent else TungstenWhite
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoolSilver
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun CameraLocalControlStrip(
    telemetry: CameraTelemetry,
    displayedZoom: Float,
    showZoomSlider: Boolean,
    onSelectLens: (CameraLensId) -> Unit,
    onToggleZoomSlider: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onZoomFinish: (Float) -> Unit,
    onToggleTorch: () -> Unit
) {
    val isRecording = telemetry.isRecording
    val safeMaxZoom = telemetry.maxZoomRatio.coerceAtLeast(telemetry.minZoomRatio + 0.1f)
    val clampedZoom = displayedZoom.coerceIn(telemetry.minZoomRatio, safeMaxZoom)
    val zoomPresets = buildList {
        if (telemetry.minZoomRatio <= 0.75f) add(telemetry.minZoomRatio)
        add(1.0f)
        if (safeMaxZoom >= 2.0f) add(2.0f)
        if (safeMaxZoom >= 5.0f) add(5.0f)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Collapsible Smooth Zoom Slider (works live even while recording)
        AnimatedVisibility(
            visible = showZoomSlider,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CarbonSurface.copy(alpha = 0.9f),
                border = BorderStroke(1.dp, LinkEmerald.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ZOOM ${UiFormatters.formatZoom(clampedZoom)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = LinkEmerald
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            zoomPresets.forEach { preset ->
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
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    Slider(
                        value = clampedZoom,
                        onValueChange = onZoomChange,
                        onValueChangeFinished = { onZoomFinish(clampedZoom) },
                        valueRange = telemetry.minZoomRatio..safeMaxZoom,
                        colors = SliderDefaults.colors(
                            thumbColor = LinkEmerald,
                            activeTrackColor = LinkEmerald,
                            inactiveTrackColor = GraphiteBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .testTag("camera_local_zoom_slider")
                    )
                }
            }
        }

        // Translucent Lens + Zoom + Torch Control Strip
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = CarbonSurface.copy(alpha = 0.84f),
            border = BorderStroke(1.dp, GraphiteBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hardware-supported Lenses
                telemetry.supportedLenses.forEach { lens ->
                    val selected = lens.id == telemetry.activeLens
                    Surface(
                        onClick = { if (!isRecording) onSelectLens(lens.id) },
                        enabled = !isRecording,
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) LinkEmeraldSoft else SlateSurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) LinkEmerald else GraphiteBorder),
                        modifier = Modifier
                            .alpha(if (isRecording && !selected) 0.45f else 1f)
                            .testTag("camera_lens_${lens.id.wireValue.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isRecording && selected) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = MonitorAmber,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                            Text(
                                text = lens.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = if (selected) LinkEmerald else TungstenWhite
                            )
                        }
                    }
                }

                Spacer(Modifier.width(2.dp))

                // Zoom Toggle Pill
                val zoomCd = stringResource(R.string.cd_zoom_controls)
                Surface(
                    onClick = onToggleZoomSlider,
                    shape = RoundedCornerShape(10.dp),
                    color = if (showZoomSlider) LinkEmeraldSoft else SlateSurfaceElevated,
                    border = BorderStroke(1.dp, if (showZoomSlider) LinkEmerald else GraphiteBorder),
                    modifier = Modifier
                        .testTag("camera_local_zoom_button")
                        .semantics { contentDescription = zoomCd }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ZoomIn,
                            contentDescription = null,
                            tint = if (showZoomSlider) LinkEmerald else CoolSilver,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = UiFormatters.formatZoom(clampedZoom),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = if (showZoomSlider) LinkEmerald else TungstenWhite
                        )
                    }
                }

                // Torch Toggle Pill (only when active camera has flash)
                if (telemetry.torchSupported) {
                    val torchCd = stringResource(R.string.cd_torch_toggle)
                    Surface(
                        onClick = onToggleTorch,
                        shape = RoundedCornerShape(10.dp),
                        color = if (telemetry.torchEnabled) MonitorAmberSoft else SlateSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (telemetry.torchEnabled) MonitorAmber else GraphiteBorder
                        ),
                        modifier = Modifier
                            .testTag("camera_local_torch_button")
                            .semantics { contentDescription = torchCd }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (telemetry.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                contentDescription = null,
                                tint = if (telemetry.torchEnabled) MonitorAmber else CoolSilver,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.monitor_torch),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = if (telemetry.torchEnabled) MonitorAmber else TungstenWhite
                            )
                        }
                    }
                }
            }
        }
    }
}
