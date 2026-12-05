package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhonelinkSetup
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoolSilver
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.LinkEmeraldSoft
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedSteel
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RecordCrimson
import com.example.ui.theme.RecordCrimsonSoft
import com.example.ui.theme.SlateSurfaceElevated
import com.example.ui.theme.TungstenWhite

private enum class PendingRole {
    NONE, CAMERA, CONTROLLER
}

@Composable
fun HomeScreen(
    onEnterCameraMode: () -> Unit,
    onEnterControllerMode: () -> Unit
) {
    val context = LocalContext.current
    var pendingRole by remember { mutableStateOf(PendingRole.NONE) }
    var permissionDeniedError by remember { mutableStateOf(false) }

    val cameraPermissions = remember {
        buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val controllerPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val cameraGranted = results[Manifest.permission.CAMERA] == true ||
            hasPermission(context, Manifest.permission.CAMERA)
        if (cameraGranted) {
            pendingRole = PendingRole.NONE
            permissionDeniedError = false
            onEnterCameraMode()
        } else {
            permissionDeniedError = true
        }
    }

    val controllerPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Controller can still connect via Manual IP even if Nearby Wi-Fi is declined
        pendingRole = PendingRole.NONE
        onEnterControllerMode()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // Subtle cinema monitor ambient lighting & viewfinder corner marks
        ViewfinderBackdropCanvas(modifier = Modifier.fillMaxSize())

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWide = maxWidth >= 600.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Header Section
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(LinkEmerald, CircleShape)
                        )
                        Text(
                            text = stringResource(R.string.home_tagline),
                            style = MaterialTheme.typography.labelMedium,
                            color = LinkEmerald,
                            fontFamily = MonoFontFamily,
                            letterSpacing = 1.6.sp
                        )
                    }

                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = TungstenWhite
                    )

                    Text(
                        text = stringResource(R.string.home_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = CoolSilver
                    )
                }

                // Role Picker Cards (side-by-side on wide screens, stacked on phones)
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RoleSelectionCard(
                            title = stringResource(R.string.role_camera_title),
                            badge = stringResource(R.string.role_camera_badge),
                            description = stringResource(R.string.role_camera_desc),
                            accentColor = RecordCrimson,
                            accentGlow = RecordCrimsonSoft,
                            icon = Icons.Filled.Videocam,
                            testTag = "role_camera_button",
                            accessibilityLabel = stringResource(R.string.cd_camera_role),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (hasAllPermissions(context, cameraPermissions)) {
                                    onEnterCameraMode()
                                } else {
                                    permissionDeniedError = false
                                    pendingRole = PendingRole.CAMERA
                                }
                            }
                        )
                        RoleSelectionCard(
                            title = stringResource(R.string.role_controller_title),
                            badge = stringResource(R.string.role_controller_badge),
                            description = stringResource(R.string.role_controller_desc),
                            accentColor = LinkEmerald,
                            accentGlow = LinkEmeraldSoft,
                            icon = Icons.Filled.PhonelinkSetup,
                            testTag = "role_controller_button",
                            accessibilityLabel = stringResource(R.string.cd_controller_role),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (controllerPermissions.isEmpty() || hasAllPermissions(context, controllerPermissions)) {
                                    onEnterControllerMode()
                                } else {
                                    pendingRole = PendingRole.CONTROLLER
                                }
                            }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RoleSelectionCard(
                            title = stringResource(R.string.role_camera_title),
                            badge = stringResource(R.string.role_camera_badge),
                            description = stringResource(R.string.role_camera_desc),
                            accentColor = RecordCrimson,
                            accentGlow = RecordCrimsonSoft,
                            icon = Icons.Filled.Videocam,
                            testTag = "role_camera_button",
                            accessibilityLabel = stringResource(R.string.cd_camera_role),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (hasAllPermissions(context, cameraPermissions)) {
                                    onEnterCameraMode()
                                } else {
                                    permissionDeniedError = false
                                    pendingRole = PendingRole.CAMERA
                                }
                            }
                        )
                        RoleSelectionCard(
                            title = stringResource(R.string.role_controller_title),
                            badge = stringResource(R.string.role_controller_badge),
                            description = stringResource(R.string.role_controller_desc),
                            accentColor = LinkEmerald,
                            accentGlow = LinkEmeraldSoft,
                            icon = Icons.Filled.PhonelinkSetup,
                            testTag = "role_controller_button",
                            accessibilityLabel = stringResource(R.string.cd_controller_role),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (controllerPermissions.isEmpty() || hasAllPermissions(context, controllerPermissions)) {
                                    onEnterControllerMode()
                                } else {
                                    pendingRole = PendingRole.CONTROLLER
                                }
                            }
                        )
                    }
                }

                // Offline Local Wi-Fi Assurance Pill
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = CarbonSurface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, GraphiteBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WifiTethering,
                            contentDescription = null,
                            tint = LinkEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.home_wifi_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = CoolSilver
                        )
                    }
                }
            }
        }
    }

    // Clear Permission Explanation Dialog before launching system prompts
    if (pendingRole != PendingRole.NONE) {
        val isCameraRole = pendingRole == PendingRole.CAMERA
        AlertDialog(
            onDismissRequest = { pendingRole = PendingRole.NONE },
            containerColor = SlateSurfaceElevated,
            titleContentColor = TungstenWhite,
            textContentColor = CoolSilver,
            title = {
                Text(
                    text = stringResource(R.string.perm_dialog_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(
                            if (isCameraRole) R.string.perm_camera_rationale else R.string.perm_controller_rationale
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (isCameraRole) {
                        PermissionBulletRow(
                            icon = Icons.Filled.CameraAlt,
                            title = stringResource(R.string.perm_camera_label),
                            detail = stringResource(R.string.perm_camera_detail)
                        )
                        PermissionBulletRow(
                            icon = Icons.Filled.Mic,
                            title = stringResource(R.string.perm_mic_label),
                            detail = stringResource(R.string.perm_mic_detail)
                        )
                    }
                    PermissionBulletRow(
                        icon = Icons.Filled.Wifi,
                        title = stringResource(R.string.perm_nearby_label),
                        detail = stringResource(R.string.perm_nearby_detail)
                    )
                    if (permissionDeniedError) {
                        Surface(
                            color = RecordCrimsonSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, RecordCrimson.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = stringResource(R.string.perm_denied_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = TungstenWhite,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (permissionDeniedError) {
                    Button(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LinkEmerald, contentColor = ObsidianBlack),
                        modifier = Modifier.testTag("open_settings_button")
                    ) {
                        Text(stringResource(R.string.perm_settings_action))
                    }
                } else {
                    Button(
                        onClick = {
                            if (isCameraRole) {
                                cameraPermLauncher.launch(cameraPermissions)
                            } else {
                                controllerPermLauncher.launch(controllerPermissions)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LinkEmerald, contentColor = ObsidianBlack),
                        modifier = Modifier.testTag("grant_permissions_button")
                    ) {
                        Text(stringResource(R.string.perm_grant_action))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRole = PendingRole.NONE },
                    modifier = Modifier.testTag("cancel_permissions_button")
                ) {
                    Text(stringResource(R.string.perm_cancel), color = CoolSilver)
                }
            }
        )
    }
}

@Composable
private fun RoleSelectionCard(
    title: String,
    badge: String,
    description: String,
    accentColor: Color,
    accentGlow: Color,
    icon: ImageVector,
    testTag: String,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .testTag(testTag)
            .semantics { contentDescription = accessibilityLabel },
        shape = RoundedCornerShape(22.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, GraphiteBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(accentGlow, Color.Transparent),
                        center = Offset(80f, 80f),
                        radius = 420f
                    )
                )
                .padding(22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accentGlow,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier.size(52.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SlateSurfaceElevated,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            fontFamily = MonoFontFamily,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = TungstenWhite,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CoolSilver
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Enter mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionBulletRow(
    icon: ImageVector,
    title: String,
    detail: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LinkEmerald,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TungstenWhite
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = CoolSilver
            )
        }
    }
}

@Composable
private fun ViewfinderBackdropCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        // Subtle atmospheric cinema top gradient
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x1E00E5A3),
                    Color(0x0EFF2D3A),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.85f, size.height * 0.12f),
                radius = size.maxDimension * 0.65f
            )
        )

        // Technical viewfinder corner crop brackets
        val stroke = 2.dp.toPx()
        val inset = 18.dp.toPx()
        val arm = 22.dp.toPx()
        val bracketColor = MutedSteel.copy(alpha = 0.25f)

        // Top-left
        drawLine(bracketColor, Offset(inset, inset), Offset(inset + arm, inset), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(inset, inset), Offset(inset, inset + arm), stroke, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(size.width - inset, inset), Offset(size.width - inset - arm, inset), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(size.width - inset, inset), Offset(size.width - inset, inset + arm), stroke, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(inset, size.height - inset), Offset(inset + arm, size.height - inset), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(inset, size.height - inset), Offset(inset, size.height - inset - arm), stroke, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - arm, size.height - inset), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - arm), stroke, StrokeCap.Round)
    }
}

private fun hasPermission(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private fun hasAllPermissions(context: Context, permissions: Array<String>): Boolean {
    return permissions.all { hasPermission(context, it) }
}
