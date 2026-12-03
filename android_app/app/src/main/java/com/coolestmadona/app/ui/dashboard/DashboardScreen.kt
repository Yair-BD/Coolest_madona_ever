package com.coolestmadona.app.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.coolestmadona.app.bluetooth.SppConnectionState
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.permissions.PermissionHelper
import com.coolestmadona.app.protocol.SerialLogDirection
import com.coolestmadona.app.protocol.SerialLogEntry
import com.coolestmadona.app.ui.theme.CoolestmadonaTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    isPreviewMode: Boolean,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRequestStatus: () -> Unit,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
    onLifecycleStopFailSafe: () -> Unit,
    onClearLogs: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onExitPreviewMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val latestStopFailSafe by rememberUpdatedState(onLifecycleStopFailSafe)
    val latestRelease by rememberUpdatedState(onPttRelease)

    var showDevicePicker by remember { mutableStateOf(false) }
    var isLogExpanded by remember { mutableStateOf(false) }

    // Hardening rule: trigger PTT:0 fail-safe on Lifecycle.Event.ON_STOP and composable disposal.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                latestStopFailSafe()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            latestRelease()
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (isPreviewMode) {
            PreviewModeBanner(onExitPreviewMode = onExitPreviewMode)
        }

        uiState.lastNotice?.let { notice ->
            NoticeBanner(
                message = notice,
                onDismiss = onDismissNotice,
            )
        }

        ConnectionHeaderCard(
            uiState = uiState,
            isPreviewMode = isPreviewMode,
            onOpenDevicePicker = {
                onRefreshDevices()
                showDevicePicker = true
            },
            onConnect = onConnect,
            onDisconnect = onDisconnect,
            onRequestStatus = onRequestStatus,
            onRefreshDevices = onRefreshDevices,
        )

        LiveTelemetryCard(uiState = uiState)

        HoldProtectedPttCard(
            canTransmit = uiState.canTransmit && !isPreviewMode,
            pttActive = uiState.pttActive,
            localPttHeld = uiState.localPttHeld,
            onPttPress = onPttPress,
            onPttRelease = onPttRelease,
        )

        SerialLogConsoleCard(
            logs = uiState.serialLogs,
            expanded = isLogExpanded,
            onToggleExpanded = { isLogExpanded = !isLogExpanded },
            onClear = onClearLogs,
        )
    }

    if (showDevicePicker) {
        BondedDevicePickerDialog(
            devices = uiState.bondedDevices,
            selectedAddress = uiState.selectedDeviceAddress,
            onSelect = { address ->
                onSelectDevice(address)
                showDevicePicker = false
            },
            onOpenBluetoothSettings = {
                showDevicePicker = false
                onOpenBluetoothSettings()
            },
            onDismiss = { showDevicePicker = false },
        )
    }
}

@Composable
private fun PreviewModeBanner(onExitPreviewMode: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Emulator Preview Mode — No Bluetooth hardware",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onExitPreviewMode) {
                Text(text = "Exit")
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Dismiss",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun ConnectionHeaderCard(
    uiState: DashboardUiState,
    isPreviewMode: Boolean,
    onOpenDevicePicker: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRequestStatus: () -> Unit,
    onRefreshDevices: () -> Unit,
) {
    val badgeText: String
    val badgeColor: Color
    val statusDetail: String?

    when (val conn = uiState.connectionState) {
        is SppConnectionState.Connected -> {
            badgeText = "CONNECTED"
            badgeColor = MaterialTheme.colorScheme.secondary
            statusDetail = "${conn.deviceName} (${conn.deviceAddress})"
        }
        is SppConnectionState.Handshaking -> {
            badgeText = "VERIFYING HANDSHAKE"
            badgeColor = MaterialTheme.colorScheme.primary
            statusDetail = "Awaiting HELLO from ${conn.deviceName}..."
        }
        is SppConnectionState.Connecting -> {
            badgeText = "CONNECTING"
            badgeColor = MaterialTheme.colorScheme.primary
            statusDetail = "Opening encrypted RFCOMM to ${conn.deviceName}..."
        }
        is SppConnectionState.Error -> {
            badgeText = "LINK ERROR"
            badgeColor = MaterialTheme.colorScheme.error
            statusDetail = conn.message
        }
        is SppConnectionState.Disconnected -> {
            badgeText = "DISCONNECTED"
            badgeColor = MaterialTheme.colorScheme.onSurfaceVariant
            statusDetail = conn.reason
        }
    }

    val isBusyLinking = uiState.connectionState is SppConnectionState.Connecting ||
        uiState.connectionState is SppConnectionState.Handshaking
    val isConnected = uiState.connectionState is SppConnectionState.Connected

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DashboardStatusPill(text = badgeText, dotColor = badgeColor)
                Text(
                    text = "FW: ${uiState.firmwareStage ?: "--"}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!statusDetail.isNullOrBlank()) {
                Text(
                    text = statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (uiState.connectionState is SppConnectionState.Error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            // Target Dongle Selector
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isConnected && !isBusyLinking && !isPreviewMode) {
                        onOpenDevicePicker()
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TARGET HUB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val selected = uiState.selectedDevice
                        Text(
                            text = selected?.name ?: "No paired Bluetooth device selected",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = selected?.address ?: "Pair ${PermissionHelper.TARGET_DONGLE_NAME} in Android Settings",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!isConnected && !isBusyLinking && !isPreviewMode) {
                        TextButton(onClick = onOpenDevicePicker) {
                            Text(text = "Select")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active Headset",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = uiState.connectedHeadsetMac ?: "Not reported",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    isConnected -> {
                        FilledTonalButton(
                            onClick = onRequestStatus,
                            enabled = !uiState.isCommandInFlight,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Poll STATUS?")
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Disconnect")
                        }
                    }

                    isBusyLinking -> {
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "Cancel Connection")
                        }
                    }

                    else -> {
                        Button(
                            onClick = onConnect,
                            enabled = uiState.selectedDevice != null && !isPreviewMode,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Connect")
                        }
                        OutlinedButton(
                            onClick = onRefreshDevices,
                            enabled = !isPreviewMode,
                        ) {
                            Text(text = "Refresh")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTelemetryCard(uiState: DashboardUiState) {
    val containerColor: Color
    val contentColor: Color
    val dotColor: Color
    val headline: String
    val subtitle: String

    when {
        uiState.pttActive -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            dotColor = MaterialTheme.colorScheme.error
            headline = "TX ACTIVE"
            subtitle = "Radio PTT line is keyed (EVENT:PTT=1)"
        }
        uiState.canTransmit && uiState.localPttHeld -> {
            containerColor = MaterialTheme.colorScheme.primaryContainer
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            dotColor = MaterialTheme.colorScheme.primary
            headline = "KEYING TX..."
            subtitle = "Sent PTT:1 — awaiting dongle telemetry confirmation"
        }
        uiState.canTransmit -> {
            containerColor = MaterialTheme.colorScheme.secondaryContainer
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            dotColor = MaterialTheme.colorScheme.secondary
            headline = "RX / STANDBY"
            subtitle = "Listening — Radio PTT idle (EVENT:PTT=0)"
        }
        else -> {
            containerColor = MaterialTheme.colorScheme.surface
            contentColor = MaterialTheme.colorScheme.onSurface
            dotColor = MaterialTheme.colorScheme.onSurfaceVariant
            headline = "TELEMETRY OFFLINE"
            subtitle = "Connect and verify HELLO handshake for live RX/TX status"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LIVE RADIO STATE",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f),
                )
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun HoldProtectedPttCard(
    canTransmit: Boolean,
    pttActive: Boolean,
    localPttHeld: Boolean,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
) {
    val latestPress by rememberUpdatedState(onPttPress)
    val latestRelease by rememberUpdatedState(onPttRelease)

    val isPressedVisual = canTransmit && (localPttHeld || pttActive)

    val padColor = when {
        !canTransmit -> MaterialTheme.colorScheme.surfaceVariant
        isPressedVisual -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val padContentColor = when {
        !canTransmit -> MaterialTheme.colorScheme.onSurfaceVariant
        isPressedVisual -> MaterialTheme.colorScheme.onError
        else -> MaterialTheme.colorScheme.onPrimary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Momentary Test PTT",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Press and hold to test transmit. Releases automatically (PTT:0) on lift, finger drag-off, gesture cancel, or app background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = padColor,
                border = BorderStroke(
                    width = 2.dp,
                    color = if (isPressedVisual) {
                        MaterialTheme.colorScheme.onError.copy(alpha = 0.4f)
                    } else {
                        Color.Transparent
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .pointerInput(canTransmit) {
                        if (!canTransmit) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            latestPress()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    val outOfBounds = change.position.x < 0f ||
                                        change.position.y < 0f ||
                                        change.position.x > size.width.toFloat() ||
                                        change.position.y > size.height.toFloat()
                                    if (!change.pressed || change.isConsumed || outOfBounds) {
                                        break
                                    }
                                    change.consume()
                                }
                            } finally {
                                // Guaranteed PTT:0 on ACTION_UP, ACTION_CANCEL, drag-off, or cancellation.
                                latestRelease()
                            }
                        }
                    },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                !canTransmit -> "LOCKED — CONNECT TO ENABLE"
                                isPressedVisual -> "TRANSMITTING — RELEASE TO STOP"
                                else -> "HOLD TO TEST PTT"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = padContentColor,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                !canTransmit -> "Requires verified HELLO handshake"
                                isPressedVisual -> "PTT:1 active"
                                else -> "Sends PTT:1 on press • PTT:0 on release"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = padContentColor.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            if (canTransmit && (pttActive || localPttHeld)) {
                Button(
                    onClick = onPttRelease,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Force Release (Send PTT:0)")
                }
            }
        }
    }
}

@Composable
private fun SerialLogConsoleCard(
    logs: List<SerialLogEntry>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onClear: () -> Unit,
) {
    val listState = rememberLazyListState()
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    LaunchedEffect(logs.size, expanded) {
        if (expanded && logs.isNotEmpty()) {
            listState.scrollToItem(logs.lastIndex)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Raw Serial Log (${logs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Live SPP ASCII traffic for diagnostics & simulator testing",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (expanded && logs.isNotEmpty()) {
                        TextButton(onClick = onClear) {
                            Text(text = "Clear")
                        }
                    }
                    TextButton(onClick = onToggleExpanded) {
                        Text(text = if (expanded) "Hide" else "Show")
                    }
                }
            }

            if (expanded) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (logs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No serial traffic yet.",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(logs) { entry ->
                                val prefix: String
                                val lineColor: Color
                                when (entry.direction) {
                                    SerialLogDirection.TX -> {
                                        prefix = "TX >"
                                        lineColor = MaterialTheme.colorScheme.primary
                                    }
                                    SerialLogDirection.RX -> {
                                        prefix = "RX <"
                                        lineColor = MaterialTheme.colorScheme.secondary
                                    }
                                    SerialLogDirection.SYSTEM -> {
                                        prefix = "SYS*"
                                        lineColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                }
                                val ts = timeFormatter.format(Date(entry.timestampMs))
                                Text(
                                    text = "$ts  $prefix  ${entry.message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = lineColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BondedDevicePickerDialog(
    devices: List<BondedDeviceSummary>,
    selectedAddress: String?,
    onSelect: (String) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Select Paired Classic Device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose ${PermissionHelper.TARGET_DONGLE_NAME} (or a paired SPP simulator for testing). Commands unlock only after HELLO verification.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (devices.isEmpty()) {
                    Text(
                        text = "No paired Classic Bluetooth devices found. Pair your dongle in Android Bluetooth Settings first.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    devices.forEach { device ->
                        val isSelected = device.address.equals(selectedAddress, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                device.isTargetDongle -> MaterialTheme.colorScheme.secondaryContainer
                                isSelected -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(device.address) },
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
                                        fontWeight = if (device.isTargetDongle || isSelected) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Medium
                                        },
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
        },
        confirmButton = {
            TextButton(onClick = onOpenBluetoothSettings) {
                Text(text = "BT Settings")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Close")
            }
        },
    )
}

@Composable
private fun DashboardStatusPill(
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

@Preview(showBackground = true)
@Composable
private fun DashboardScreenConnectedPreview() {
    CoolestmadonaTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            DashboardScreen(
                uiState = DashboardUiState(
                    connectionState = SppConnectionState.Connected(
                        deviceName = PermissionHelper.TARGET_DONGLE_NAME,
                        deviceAddress = "AA:BB:CC:11:22:33",
                    ),
                    handshakeVerified = true,
                    pttActive = false,
                    firmwareStage = "v0.2.0",
                    connectedHeadsetMac = "12:34:56:78:9A:BC",
                    bondedDevices = listOf(
                        BondedDeviceSummary(
                            name = PermissionHelper.TARGET_DONGLE_NAME,
                            address = "AA:BB:CC:11:22:33",
                            isTargetDongle = true,
                        ),
                    ),
                    selectedDeviceAddress = "AA:BB:CC:11:22:33",
                    serialLogs = listOf(
                        SerialLogEntry(1700000000000L, SerialLogDirection.RX, "HELLO:COOLEST_MADONA_DONGLE"),
                        SerialLogEntry(1700000000100L, SerialLogDirection.TX, "STATUS?"),
                        SerialLogEntry(1700000000200L, SerialLogDirection.RX, "STATUS:PTT=0,FW=v0.2.0"),
                    ),
                ),
                isPreviewMode = false,
                onRefreshDevices = {},
                onSelectDevice = {},
                onConnect = {},
                onDisconnect = {},
                onRequestStatus = {},
                onPttPress = {},
                onPttRelease = {},
                onLifecycleStopFailSafe = {},
                onClearLogs = {},
                onDismissNotice = {},
                onOpenBluetoothSettings = {},
                onExitPreviewMode = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
