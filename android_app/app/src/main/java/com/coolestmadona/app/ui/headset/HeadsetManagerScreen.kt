package com.coolestmadona.app.ui.headset

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.coolestmadona.app.bluetooth.PhoneHeadsetConflict
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.ui.theme.CoolestmadonaTheme

@Composable
fun HeadsetManagerScreen(
    uiState: HeadsetUiState,
    isPreviewMode: Boolean,
    onSelectBondMode: (BondMode) -> Unit,
    onStartScan: () -> Unit,
    onPairHeadset: (String) -> Unit,
    onSaveCurrentBond: () -> Unit,
    onClearSavedBonds: () -> Unit,
    onRefreshPhoneConflicts: () -> Unit,
    onDismissPhoneConflictForSession: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onGoToDashboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val latestRefreshConflicts by rememberUpdatedState(onRefreshPhoneConflicts)

    var showClearConfirmDialog by remember { mutableStateOf(false) }

    // Re-check phone-side HEADSET/A2DP conflicts whenever the user returns from Bluetooth Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                latestRefreshConflicts()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (uiState.showPhoneConflictWarning) {
            PhoneConflictWarningBanner(
                conflict = uiState.phoneConflict,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onIgnoreForSession = onDismissPhoneConflictForSession,
            )
        }

        if (!uiState.isDongleConnected) {
            DongleOfflineNoticeCard(
                isPreviewMode = isPreviewMode,
                onGoToDashboard = onGoToDashboard,
            )
        }

        uiState.statusNotice?.let { notice ->
            HeadsetNoticeBanner(
                message = notice,
                isError = uiState.isNoticeError,
                onDismiss = onDismissNotice,
            )
        }

        ActiveHeadsetAndBondCard(
            uiState = uiState,
            isPreviewMode = isPreviewMode,
            onSelectBondMode = onSelectBondMode,
            onSaveCurrentBond = onSaveCurrentBond,
            onRequestClearBonds = { showClearConfirmDialog = true },
        )

        NearbyHeadsetsScannerCard(
            uiState = uiState,
            isPreviewMode = isPreviewMode,
            onStartScan = onStartScan,
            onPairHeadset = onPairHeadset,
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = { Text(text = "Clear Saved Headset Bonds?") },
            text = {
                Text(
                    text = "This sends BOND:CLEAR to erase the saved headset MAC from dongle NVS memory. The dongle will not auto-reconnect to a headset until you pair and save a new bond.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirmDialog = false
                        onClearSavedBonds()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = "Clear Bonds")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text(text = "Cancel")
                }
            },
        )
    }
}

@Composable
private fun PhoneConflictWarningBanner(
    conflict: PhoneHeadsetConflict,
    onOpenBluetoothSettings: () -> Unit,
    onIgnoreForSession: () -> Unit,
) {
    val deviceSummary = if (conflict.connectedDevices.isEmpty()) {
        "a Bluetooth audio headset"
    } else {
        conflict.connectedDevices.joinToString(", ") { "${it.name} (${it.address})" }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "PHONE AUDIO CONNECTED",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "Your phone is currently connected to $deviceSummary. If your headset does not support Multipoint, disconnect it in Bluetooth Settings so the dongle can pair.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onOpenBluetoothSettings) {
                    Text(text = "BT Settings")
                }
                TextButton(onClick = onIgnoreForSession) {
                    Text(
                        text = "Ignore",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun DongleOfflineNoticeCard(
    isPreviewMode: Boolean,
    onGoToDashboard: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isPreviewMode) {
                    "Preview mode — connect a physical phone to scan and pair headsets."
                } else {
                    "Connect to Coolest_Madona_Dongle on Dashboard to unlock headset controls."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!isPreviewMode) {
                TextButton(onClick = onGoToDashboard) {
                    Text(text = "Dashboard")
                }
            }
        }
    }
}

@Composable
private fun HeadsetNoticeBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val bgColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val fgColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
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
                color = fgColor,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(text = "Dismiss", color = fgColor)
            }
        }
    }
}

@Composable
private fun ActiveHeadsetAndBondCard(
    uiState: HeadsetUiState,
    isPreviewMode: Boolean,
    onSelectBondMode: (BondMode) -> Unit,
    onSaveCurrentBond: () -> Unit,
    onRequestClearBonds: () -> Unit,
) {
    val controlsEnabled = uiState.canIssueCommands && !isPreviewMode

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Headset Pairing & Bond Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                HeadsetStatusDotPill(
                    text = if (uiState.activeHeadsetMac != null) "LINKED" else "NO HEADSET",
                    dotColor = if (uiState.activeHeadsetMac != null) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active Headset MAC",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = uiState.activeHeadsetMac ?: "Not connected",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pairing Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BondModeOption(
                        title = "Persistent Bond",
                        subtitle = "Saves MAC to dongle NVS (BOND:SAVE)",
                        selected = uiState.bondMode == BondMode.PERSISTENT,
                        onClick = { onSelectBondMode(BondMode.PERSISTENT) },
                        modifier = Modifier.weight(1f),
                    )
                    BondModeOption(
                        title = "One-Time Session",
                        subtitle = "Temporary PAIR only (NVS unchanged)",
                        selected = uiState.bondMode == BondMode.ONE_TIME,
                        onClick = { onSelectBondMode(BondMode.ONE_TIME) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.activeHeadsetMac != null) {
                    FilledTonalButton(
                        onClick = onSaveCurrentBond,
                        enabled = controlsEnabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(text = "Save Bond")
                    }
                }
                OutlinedButton(
                    onClick = onRequestClearBonds,
                    enabled = controlsEnabled,
                    border = BorderStroke(
                        1.dp,
                        if (controlsEnabled) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Clear Saved Bonds")
                }
            }
        }
    }
}

@Composable
private fun BondModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.Transparent
            },
        ),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun NearbyHeadsetsScannerCard(
    uiState: HeadsetUiState,
    isPreviewMode: Boolean,
    onStartScan: () -> Unit,
    onPairHeadset: (String) -> Unit,
) {
    val canScan = uiState.canIssueCommands && !isPreviewMode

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
                text = "Nearby Classic Headsets",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Put your Bluetooth headset into Pairing Mode, then trigger a Classic inquiry scan on the dongle.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onStartScan,
                enabled = canScan && !uiState.isScanning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "Scanning Nearby Headsets...")
                } else {
                    Text(text = "Scan Nearby Headsets (SCAN:START)")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

            if (uiState.scannedHeadsets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isScanning) {
                            "Listening for nearby headsets from dongle..."
                        } else {
                            "No scanned headsets yet."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.scannedHeadsets.forEach { headset ->
                        ScannedHeadsetRow(
                            headset = headset,
                            showPhoneBadge = headset.isConnectedToPhone && !uiState.isConflictWarningDismissed,
                            canPair = uiState.canIssueCommands && !isPreviewMode,
                            onPair = { onPairHeadset(headset.macAddress) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedHeadsetRow(
    headset: ScannedHeadset,
    showPhoneBadge: Boolean,
    canPair: Boolean,
    onPair: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (headset.isActiveOnDongle) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headset.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = headset.macAddress,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showPhoneBadge) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Also connected to phone (Multipoint required)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (headset.isActiveOnDongle) {
                Text(
                    text = "ACTIVE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else {
                FilledTonalButton(
                    onClick = onPair,
                    enabled = canPair,
                ) {
                    Text(text = "Pair")
                }
            }
        }
    }
}

@Composable
private fun HeadsetStatusDotPill(
    text: String,
    dotColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(6.dp))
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
private fun HeadsetManagerScreenPreview() {
    CoolestmadonaTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            HeadsetManagerScreen(
                uiState = HeadsetUiState(
                    isDongleConnected = true,
                    activeHeadsetMac = "12:34:56:78:9A:BC",
                    bondMode = BondMode.PERSISTENT,
                    phoneConflict = PhoneHeadsetConflict(
                        hasActiveAudioProfile = true,
                        connectedDevices = listOf(
                            BondedDeviceSummary("Sony WH-1000XM5", "AA:BB:CC:DD:EE:FF", false),
                        ),
                    ),
                    scannedHeadsets = listOf(
                        ScannedHeadset("Field Comms Headset", "12:34:56:78:9A:BC", isActiveOnDongle = true),
                        ScannedHeadset("Sony WH-1000XM5", "AA:BB:CC:DD:EE:FF", isConnectedToPhone = true),
                    ),
                ),
                isPreviewMode = false,
                onSelectBondMode = {},
                onStartScan = {},
                onPairHeadset = {},
                onSaveCurrentBond = {},
                onClearSavedBonds = {},
                onRefreshPhoneConflicts = {},
                onDismissPhoneConflictForSession = {},
                onDismissNotice = {},
                onOpenBluetoothSettings = {},
                onGoToDashboard = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
