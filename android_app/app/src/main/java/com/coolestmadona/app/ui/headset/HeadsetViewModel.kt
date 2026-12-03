package com.coolestmadona.app.ui.headset

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.coolestmadona.app.bluetooth.CommandResult
import com.coolestmadona.app.bluetooth.PhoneHeadsetConflict
import com.coolestmadona.app.bluetooth.PhoneHeadsetConflictChecker
import com.coolestmadona.app.bluetooth.SppBluetoothManager
import com.coolestmadona.app.bluetooth.SppConnectionState
import com.coolestmadona.app.protocol.IncomingMessage
import com.coolestmadona.app.protocol.OutgoingCommand
import com.coolestmadona.app.protocol.ProtocolConstants
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BondMode {
    PERSISTENT,
    ONE_TIME,
}

data class ScannedHeadset(
    val name: String,
    val macAddress: String,
    val isActiveOnDongle: Boolean = false,
    val isConnectedToPhone: Boolean = false,
)

data class HeadsetUiState(
    val isDongleConnected: Boolean = false,
    val isCommandInFlight: Boolean = false,
    val isScanning: Boolean = false,
    val activeHeadsetMac: String? = null,
    val bondMode: BondMode = BondMode.PERSISTENT,
    val scannedHeadsets: List<ScannedHeadset> = emptyList(),
    val phoneConflict: PhoneHeadsetConflict = PhoneHeadsetConflict(),
    val isConflictWarningDismissed: Boolean = false,
    val statusNotice: String? = null,
    val isNoticeError: Boolean = false,
) {
    val canIssueCommands: Boolean
        get() = isDongleConnected && !isCommandInFlight

    val showPhoneConflictWarning: Boolean
        get() = phoneConflict.hasActiveAudioProfile && !isConflictWarningDismissed
}

private data class LocalHeadsetFields(
    val isScanning: Boolean = false,
    val bondMode: BondMode = BondMode.PERSISTENT,
    val rawScannedDevices: Map<String, String> = emptyMap(), // MAC -> sanitized name
    val phoneConflict: PhoneHeadsetConflict = PhoneHeadsetConflict(),
    val isConflictWarningDismissed: Boolean = false,
    val statusNotice: String? = null,
    val isNoticeError: Boolean = false,
)

class HeadsetViewModel(
    appContext: Context,
    private val sppManager: SppBluetoothManager,
    private val conflictChecker: PhoneHeadsetConflictChecker,
) : ViewModel() {

    // Storage hygiene: MODE_PRIVATE SharedPreferences strictly for local UI preferences.
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val localFields = MutableStateFlow(
        LocalHeadsetFields(
            bondMode = loadSavedBondMode(),
        )
    )

    private var scanWindowJob: Job? = null

    val uiState: StateFlow<HeadsetUiState> = combine(
        sppManager.connectionState,
        sppManager.handshakeVerified,
        sppManager.isCommandInFlight,
        sppManager.connectedHeadsetMac,
        localFields,
    ) { connState, verified, inFlight, activeMac, local ->
        val connected = verified && connState is SppConnectionState.Connected
        val headsets = local.rawScannedDevices.entries
            .map { (mac, name) ->
                ScannedHeadset(
                    name = name,
                    macAddress = mac,
                    isActiveOnDongle = activeMac != null && mac.equals(activeMac, ignoreCase = true),
                    isConnectedToPhone = local.phoneConflict.matchesMac(mac),
                )
            }
            .sortedWith(
                compareByDescending<ScannedHeadset> { it.isActiveOnDongle }
                    .thenBy { it.name.lowercase() }
            )

        HeadsetUiState(
            isDongleConnected = connected,
            isCommandInFlight = inFlight,
            isScanning = connected && local.isScanning,
            activeHeadsetMac = activeMac,
            bondMode = local.bondMode,
            scannedHeadsets = headsets,
            phoneConflict = local.phoneConflict,
            isConflictWarningDismissed = local.isConflictWarningDismissed,
            statusNotice = local.statusNotice,
            isNoticeError = local.isNoticeError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HeadsetUiState(bondMode = loadSavedBondMode()),
    )

    init {
        refreshPhoneConflicts()
        viewModelScope.launch {
            sppManager.incomingMessages.collect { message ->
                when (message) {
                    is IncomingMessage.ScanResult -> {
                        val mac = message.macAddress.uppercase()
                        val updated = localFields.value.rawScannedDevices.toMutableMap()
                        updated[mac] = message.name
                        localFields.value = localFields.value.copy(rawScannedDevices = updated)
                    }
                    is IncomingMessage.Error -> {
                        stopScanWindow()
                        setNotice("Dongle error: ${message.reason}", isError = true)
                    }
                    else -> Unit
                }
            }
        }
    }

    fun refreshPhoneConflicts() {
        viewModelScope.launch {
            val conflict = conflictChecker.checkConflicts()
            localFields.value = localFields.value.copy(phoneConflict = conflict)
        }
    }

    fun dismissPhoneConflictForSession() {
        localFields.value = localFields.value.copy(isConflictWarningDismissed = true)
    }

    fun setBondMode(mode: BondMode) {
        prefs.edit().putString(KEY_BOND_MODE, mode.name).apply()
        localFields.value = localFields.value.copy(bondMode = mode)
    }

    fun startScan() {
        if (!uiState.value.canIssueCommands) return
        refreshPhoneConflicts()
        stopScanWindow()

        localFields.value = localFields.value.copy(
            isScanning = true,
            rawScannedDevices = emptyMap(),
            statusNotice = "Scanning nearby Bluetooth Classic headsets...",
            isNoticeError = false,
        )

        viewModelScope.launch {
            when (val result = sppManager.sendCommand(OutgoingCommand.ScanStart)) {
                is CommandResult.Acknowledged, CommandResult.Sent -> {
                    scanWindowJob = viewModelScope.launch {
                        delay(SCAN_WINDOW_MS)
                        localFields.value = localFields.value.copy(
                            isScanning = false,
                            statusNotice = if (localFields.value.rawScannedDevices.isEmpty()) {
                                "Scan finished. No headsets found — ensure headset is in Pairing Mode."
                            } else {
                                "Scan finished. Found ${localFields.value.rawScannedDevices.size} headset(s)."
                            },
                            isNoticeError = false,
                        )
                    }
                }
                is CommandResult.Rejected -> {
                    stopScanWindow()
                    setNotice("Scan rejected: ${result.error.reason}", isError = true)
                }
                is CommandResult.Timeout -> {
                    stopScanWindow()
                    setNotice("Timed out waiting for SCAN:START acknowledgement.", isError = true)
                }
                is CommandResult.Failed -> {
                    stopScanWindow()
                    setNotice(result.reason, isError = true)
                }
            }
        }
    }

    fun pairHeadset(macAddress: String) {
        if (!uiState.value.canIssueCommands) return
        val normalizedMac = macAddress.trim().uppercase()
        if (!ProtocolConstants.isValidMacAddress(normalizedMac)) {
            setNotice("Invalid Bluetooth MAC address: $macAddress", isError = true)
            return
        }

        stopScanWindow()
        val chosenMode = localFields.value.bondMode
        setNotice("Linking dongle to $normalizedMac...", isError = false)

        viewModelScope.launch {
            when (val pairResult = sppManager.sendCommand(OutgoingCommand.Pair(normalizedMac))) {
                is CommandResult.Acknowledged, CommandResult.Sent -> {
                    if (chosenMode == BondMode.PERSISTENT) {
                        when (val bondResult = sppManager.sendCommand(OutgoingCommand.BondSave)) {
                            is CommandResult.Acknowledged, CommandResult.Sent -> {
                                setNotice(
                                    "Paired & saved persistent bond ($normalizedMac).",
                                    isError = false,
                                )
                            }
                            is CommandResult.Rejected -> {
                                setNotice(
                                    "Paired $normalizedMac, but BOND:SAVE rejected: ${bondResult.error.reason}",
                                    isError = true,
                                )
                            }
                            is CommandResult.Timeout -> {
                                setNotice(
                                    "Paired $normalizedMac, but timed out waiting for BOND:SAVE ACK.",
                                    isError = true,
                                )
                            }
                            is CommandResult.Failed -> {
                                setNotice(
                                    "Paired $normalizedMac, but BOND:SAVE failed: ${bondResult.reason}",
                                    isError = true,
                                )
                            }
                        }
                    } else {
                        setNotice(
                            "Paired $normalizedMac for one-time session (NVS unchanged).",
                            isError = false,
                        )
                    }
                    // Hydrate updated headset MAC directly from dongle status.
                    sppManager.sendCommand(OutgoingCommand.StatusQuery)
                }
                is CommandResult.Rejected -> {
                    setNotice("Pairing rejected: ${pairResult.error.reason}", isError = true)
                }
                is CommandResult.Timeout -> {
                    setNotice("Timed out waiting for PAIR acknowledgement.", isError = true)
                }
                is CommandResult.Failed -> {
                    setNotice(pairResult.reason, isError = true)
                }
            }
        }
    }

    fun saveCurrentBond() {
        if (!uiState.value.canIssueCommands) return
        viewModelScope.launch {
            when (val result = sppManager.sendCommand(OutgoingCommand.BondSave)) {
                is CommandResult.Acknowledged, CommandResult.Sent -> {
                    setNotice("Current headset saved to dongle NVS (persistent bond).", isError = false)
                }
                is CommandResult.Rejected -> {
                    setNotice("BOND:SAVE rejected: ${result.error.reason}", isError = true)
                }
                is CommandResult.Timeout -> {
                    setNotice("Timed out waiting for BOND:SAVE acknowledgement.", isError = true)
                }
                is CommandResult.Failed -> {
                    setNotice(result.reason, isError = true)
                }
            }
        }
    }

    fun clearSavedBonds() {
        if (!uiState.value.canIssueCommands) return
        stopScanWindow()
        viewModelScope.launch {
            when (val result = sppManager.sendCommand(OutgoingCommand.BondClear)) {
                is CommandResult.Acknowledged, CommandResult.Sent -> {
                    setNotice("Saved headset bonds cleared from dongle memory.", isError = false)
                    sppManager.sendCommand(OutgoingCommand.StatusQuery)
                }
                is CommandResult.Rejected -> {
                    setNotice("BOND:CLEAR rejected: ${result.error.reason}", isError = true)
                }
                is CommandResult.Timeout -> {
                    setNotice("Timed out waiting for BOND:CLEAR acknowledgement.", isError = true)
                }
                is CommandResult.Failed -> {
                    setNotice(result.reason, isError = true)
                }
            }
        }
    }

    fun dismissNotice() {
        localFields.value = localFields.value.copy(statusNotice = null, isNoticeError = false)
    }

    private fun stopScanWindow() {
        scanWindowJob?.cancel()
        scanWindowJob = null
        if (localFields.value.isScanning) {
            localFields.value = localFields.value.copy(isScanning = false)
        }
    }

    private fun setNotice(message: String, isError: Boolean) {
        localFields.value = localFields.value.copy(
            statusNotice = message,
            isNoticeError = isError,
        )
    }

    private fun loadSavedBondMode(): BondMode {
        val raw = prefs.getString(KEY_BOND_MODE, BondMode.PERSISTENT.name)
        return runCatching { BondMode.valueOf(raw ?: BondMode.PERSISTENT.name) }
            .getOrDefault(BondMode.PERSISTENT)
    }

    class Factory(
        private val appContext: Context,
        private val sppManager: SppBluetoothManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(HeadsetViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return HeadsetViewModel(
                appContext = appContext.applicationContext,
                sppManager = sppManager,
                conflictChecker = PhoneHeadsetConflictChecker(appContext.applicationContext),
            ) as T
        }
    }

    companion object {
        private const val PREFS_NAME = "coolest_madona_prefs"
        private const val KEY_BOND_MODE = "headset_bond_mode"
        private const val SCAN_WINDOW_MS = 12_000L
    }
}
