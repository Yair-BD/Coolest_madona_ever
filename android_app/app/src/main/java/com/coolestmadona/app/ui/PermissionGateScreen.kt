package com.coolestmadona.app.ui

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.coolestmadona.app.BuildConfig
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.permissions.PermissionHelper
import com.coolestmadona.app.ui.theme.CoolestmadonaTheme

sealed interface BluetoothGateState {
    data object Unsupported : BluetoothGateState
    data class PermissionsRequired(
        val missingPermissions: List<String>,
        val showSettingsFallback: Boolean,
    ) : BluetoothGateState

    data object BluetoothDisabled : BluetoothGateState
    data class Ready(
        val bondedDevices: List<BondedDeviceSummary>,
        val isPreviewMode: Boolean = false,
    ) : BluetoothGateState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGateHost() {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = context as? LifecycleOwner

    var hasRequestedOnce by remember { mutableStateOf(false) }
    var emulatorPreviewMode by remember { mutableStateOf(false) }
    var gateState by remember {
        mutableStateOf(
            evaluateGateState(
                context = context,
                activity = activity,
                hasRequestedOnce = false,
                emulatorPreviewMode = false,
            )
        )
    }

    fun refreshState() {
        gateState = evaluateGateState(
            context = context,
            activity = activity,
            hasRequestedOnce = hasRequestedOnce,
            emulatorPreviewMode = emulatorPreviewMode,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasRequestedOnce = true
        refreshState()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        refreshState()
    }

    // Re-evaluate permissions & adapter state every time the user returns to the app (ON_RESUME).
    DisposableEffect(lifecycleOwner, hasRequestedOnce, emulatorPreviewMode) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshState()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }

    // React immediately if Bluetooth is toggled ON/OFF via Quick Settings or system controls.
    DisposableEffect(context, hasRequestedOnce, emulatorPreviewMode) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                    refreshState()
                }
            }
        }
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Coolest Madona",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "100% Offline • Bluetooth Classic SPP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        PermissionGateContent(
            state = gateState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            onRequestPermissions = {
                val missing = PermissionHelper.missingBluetoothPermissions(context)
                if (missing.isNotEmpty()) {
                    permissionLauncher.launch(missing.toTypedArray())
                } else {
                    refreshState()
                }
            },
            onOpenAppSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                context.startActivity(intent)
            },
            onEnableBluetooth = {
                try {
                    val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    enableBluetoothLauncher.launch(enableIntent)
                } catch (_: SecurityException) {
                    refreshState()
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            },
            onOpenBluetoothSettings = {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            },
            onRefresh = { refreshState() },
            onEnterPreviewMode = {
                emulatorPreviewMode = true
                refreshState()
            },
            onExitPreviewMode = {
                emulatorPreviewMode = false
                refreshState()
            },
        )
    }
}

private fun evaluateGateState(
    context: Context,
    activity: Activity?,
    hasRequestedOnce: Boolean,
    emulatorPreviewMode: Boolean,
): BluetoothGateState {
    if (!PermissionHelper.isBluetoothSupported(context)) {
        return if (emulatorPreviewMode) {
            BluetoothGateState.Ready(bondedDevices = emptyList(), isPreviewMode = true)
        } else {
            BluetoothGateState.Unsupported
        }
    }

    val missing = PermissionHelper.missingBluetoothPermissions(context)
    if (missing.isNotEmpty()) {
        val showSettingsFallback = hasRequestedOnce &&
            !PermissionHelper.shouldShowRationaleForAny(activity, missing)
        return BluetoothGateState.PermissionsRequired(
            missingPermissions = missing,
            showSettingsFallback = showSettingsFallback,
        )
    }

    if (!PermissionHelper.isBluetoothEnabled(context)) {
        return BluetoothGateState.BluetoothDisabled
    }

    val bonded = PermissionHelper.getBondedClassicDevices(context)
    return BluetoothGateState.Ready(bondedDevices = bonded, isPreviewMode = false)
}

@Composable
fun PermissionGateContent(
    state: BluetoothGateState,
    modifier: Modifier = Modifier,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onRefresh: () -> Unit,
    onEnterPreviewMode: () -> Unit,
    onExitPreviewMode: () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (state) {
            is BluetoothGateState.Unsupported -> {
                GateStatusCard(
                    badgeText = "NO BLUETOOTH ADAPTER",
                    badgeColor = MaterialTheme.colorScheme.error,
                    title = "Bluetooth Hardware Not Detected",
                    description = "This device or emulator does not expose a Classic Bluetooth adapter. Connect a physical Android phone to link with ${PermissionHelper.TARGET_DONGLE_NAME}.",
                    primaryLabel = "Open UI Preview",
                    onPrimaryClick = onEnterPreviewMode,
                    secondaryLabel = "Retry Check",
                    onSecondaryClick = onRefresh,
                )
            }

            is BluetoothGateState.PermissionsRequired -> {
                GateStatusCard(
                    badgeText = "PERMISSIONS NEEDED",
                    badgeColor = MaterialTheme.colorScheme.primary,
                    title = "Allow Offline Bluetooth Access",
                    description = "Coolest Madona communicates directly with ${PermissionHelper.TARGET_DONGLE_NAME} over Bluetooth Classic SPP. It never uses internet or tracks your location.",
                    extraContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Missing permissions:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            state.missingPermissions.forEach { permission ->
                                Text(
                                    text = "• ${PermissionHelper.humanReadablePermissionLabel(permission)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    primaryLabel = if (state.showSettingsFallback) {
                        "Open App Settings"
                    } else {
                        "Grant Bluetooth Permissions"
                    },
                    onPrimaryClick = if (state.showSettingsFallback) {
                        onOpenAppSettings
                    } else {
                        onRequestPermissions
                    },
                    secondaryLabel = if (state.showSettingsFallback) "Re-Check" else "Open App Settings",
                    onSecondaryClick = if (state.showSettingsFallback) onRefresh else onOpenAppSettings,
                )
            }

            is BluetoothGateState.BluetoothDisabled -> {
                GateStatusCard(
                    badgeText = "BLUETOOTH OFF",
                    badgeColor = MaterialTheme.colorScheme.primary,
                    title = "Turn On Bluetooth",
                    description = "Enable Bluetooth on your phone so the app can discover and connect to ${PermissionHelper.TARGET_DONGLE_NAME}.",
                    primaryLabel = "Enable Bluetooth",
                    onPrimaryClick = onEnableBluetooth,
                    secondaryLabel = "Bluetooth Settings",
                    onSecondaryClick = onOpenBluetoothSettings,
                )
            }

            is BluetoothGateState.Ready -> {
                ReadyAppShell(
                    state = state,
                    onRefresh = onRefresh,
                    onOpenBluetoothSettings = onOpenBluetoothSettings,
                    onExitPreviewMode = onExitPreviewMode,
                )
            }
        }
    }
}

@Composable
private fun GateStatusCard(
    badgeText: String,
    badgeColor: Color,
    title: String,
    description: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusPill(text = badgeText, dotColor = badgeColor)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (extraContent != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                extraContent()
            }
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onPrimaryClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = primaryLabel)
            }
            if (secondaryLabel != null && onSecondaryClick != null) {
                OutlinedButton(
                    onClick = onSecondaryClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = secondaryLabel)
                }
            }
        }
    }
}

@Composable
private fun ReadyAppShell(
    state: BluetoothGateState.Ready,
    onRefresh: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onExitPreviewMode: () -> Unit,
) {
    val targetDongle = state.bondedDevices.firstOrNull { it.isTargetDongle }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusPill(
                text = if (state.isPreviewMode) "EMULATOR PREVIEW" else "READY FOR SPP LINK",
                dotColor = if (state.isPreviewMode) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
            )
            Text(
                text = "System Check Passed",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "App scaffold, offline policy, and Bluetooth Classic permissions are active.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            InfoRow(label = "App Version", value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            InfoRow(label = "Network Policy", value = "100% Offline (Zero INTERNET)")
            InfoRow(
                label = "Bluetooth Adapter",
                value = if (state.isPreviewMode) "Simulated Preview" else "ON • Permissions Granted",
            )
            InfoRow(label = "Target Hub", value = PermissionHelper.TARGET_DONGLE_NAME)
            InfoRow(
                label = "Paired Hub Status",
                value = when {
                    state.isPreviewMode -> "Unavailable on emulator"
                    targetDongle != null -> "Paired (${targetDongle.address})"
                    else -> "Not paired yet (${state.bondedDevices.size} paired BT devices)"
                },
            )

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onRefresh,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Refresh")
                }
                OutlinedButton(
                    onClick = if (state.isPreviewMode) onExitPreviewMode else onOpenBluetoothSettings,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = if (state.isPreviewMode) "Exit Preview" else "BT Settings")
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Paired Classic Bluetooth Devices",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (state.bondedDevices.isEmpty()) {
                Text(
                    text = if (state.isPreviewMode) {
                        "Preview mode active. Connect a physical Android device to view paired Classic Bluetooth devices."
                    } else {
                        "No paired Bluetooth devices found yet. Pair ${PermissionHelper.TARGET_DONGLE_NAME} in Android Bluetooth Settings once the dongle is powered on."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.bondedDevices.take(6).forEach { device ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (device.isTargetDongle) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (device.isTargetDongle) FontWeight.Bold else FontWeight.Medium,
                                )
                                Text(
                                    text = device.address,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (device.isTargetDongle) {
                                Text(
                                    text = "HUB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Next Up: Milestone 5.3",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Classic SPP RFCOMM socket manager, ASCII line parser, live RX/TX telemetry dashboard, and Headset Manager.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    dotColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ReadyShellPreview() {
    CoolestmadonaTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            PermissionGateContent(
                state = BluetoothGateState.Ready(
                    bondedDevices = listOf(
                        BondedDeviceSummary(
                            name = PermissionHelper.TARGET_DONGLE_NAME,
                            address = "AA:BB:CC:11:22:33",
                            isTargetDongle = true,
                        ),
                    ),
                ),
                modifier = Modifier.padding(16.dp),
                onRequestPermissions = {},
                onOpenAppSettings = {},
                onEnableBluetooth = {},
                onOpenBluetoothSettings = {},
                onRefresh = {},
                onEnterPreviewMode = {},
                onExitPreviewMode = {},
            )
        }
    }
}
