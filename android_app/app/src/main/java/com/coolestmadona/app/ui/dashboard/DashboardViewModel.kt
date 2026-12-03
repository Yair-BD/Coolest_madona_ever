package com.coolestmadona.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.coolestmadona.app.bluetooth.CommandResult
import com.coolestmadona.app.bluetooth.SppBluetoothManager
import com.coolestmadona.app.bluetooth.SppConnectionState
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.protocol.IncomingMessage
import com.coolestmadona.app.protocol.OutgoingCommand
import com.coolestmadona.app.protocol.SerialLogEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val connectionState: SppConnectionState = SppConnectionState.Disconnected(),
    val handshakeVerified: Boolean = false,
    val isCommandInFlight: Boolean = false,
    val pttActive: Boolean = false,
    val localPttHeld: Boolean = false,
    val firmwareStage: String? = null,
    val connectedHeadsetMac: String? = null,
    val bondedDevices: List<BondedDeviceSummary> = emptyList(),
    val selectedDeviceAddress: String? = null,
    val serialLogs: List<SerialLogEntry> = emptyList(),
    val lastNotice: String? = null,
) {
    val selectedDevice: BondedDeviceSummary?
        get() = bondedDevices.firstOrNull { it.address.equals(selectedDeviceAddress, ignoreCase = true) }

    val canTransmit: Boolean
        get() = handshakeVerified && connectionState is SppConnectionState.Connected
}

private data class LocalDashboardFields(
    val bondedDevices: List<BondedDeviceSummary> = emptyList(),
    val selectedDeviceAddress: String? = null,
    val localPttHeld: Boolean = false,
    val lastNotice: String? = null,
)

private data class CoreSppFields(
    val connectionState: SppConnectionState,
    val handshakeVerified: Boolean,
    val isCommandInFlight: Boolean,
    val pttActive: Boolean,
    val firmwareStage: String?,
)

class DashboardViewModel(
    private val sppManager: SppBluetoothManager,
) : ViewModel() {

    private val localFields = MutableStateFlow(LocalDashboardFields())

    private val coreSppFlow = combine(
        sppManager.connectionState,
        sppManager.handshakeVerified,
        sppManager.isCommandInFlight,
        sppManager.pttActive,
        sppManager.firmwareStage,
    ) { conn, verified, inFlight, ptt, fw ->
        CoreSppFields(
            connectionState = conn,
            handshakeVerified = verified,
            isCommandInFlight = inFlight,
            pttActive = ptt,
            firmwareStage = fw,
        )
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        coreSppFlow,
        sppManager.connectedHeadsetMac,
        sppManager.serialLogs,
        localFields,
    ) { core, headsetMac, logs, local ->
        val stillConnected = core.handshakeVerified && core.connectionState is SppConnectionState.Connected
        DashboardUiState(
            connectionState = core.connectionState,
            handshakeVerified = core.handshakeVerified,
            isCommandInFlight = core.isCommandInFlight,
            pttActive = core.pttActive,
            localPttHeld = if (stillConnected) local.localPttHeld else false,
            firmwareStage = core.firmwareStage,
            connectedHeadsetMac = headsetMac,
            bondedDevices = local.bondedDevices,
            selectedDeviceAddress = local.selectedDeviceAddress,
            serialLogs = logs,
            lastNotice = local.lastNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(),
    )

    init {
        refreshBondedDevices()
        viewModelScope.launch {
            sppManager.incomingMessages.collect { message ->
                if (message is IncomingMessage.Error) {
                    setNotice("Dongle error: ${message.reason}")
                }
            }
        }
    }

    fun refreshBondedDevices() {
        val devices = sppManager.getAllBondedDevices()
        val currentSelected = localFields.value.selectedDeviceAddress
        val nextSelected = when {
            currentSelected != null && devices.any { it.address.equals(currentSelected, ignoreCase = true) } -> {
                currentSelected
            }
            devices.any { it.isTargetDongle } -> {
                devices.first { it.isTargetDongle }.address
            }
            else -> devices.firstOrNull()?.address
        }
        localFields.value = localFields.value.copy(
            bondedDevices = devices,
            selectedDeviceAddress = nextSelected,
        )
    }

    fun selectDevice(address: String) {
        localFields.value = localFields.value.copy(
            selectedDeviceAddress = address,
            lastNotice = null,
        )
    }

    fun connectSelected() {
        val address = localFields.value.selectedDeviceAddress
        if (address.isNullOrBlank()) {
            setNotice("Select a paired Bluetooth device first.")
            return
        }
        localFields.value = localFields.value.copy(lastNotice = null)
        sppManager.connect(address)
    }

    fun disconnect() {
        if (localFields.value.localPttHeld) {
            localFields.value = localFields.value.copy(localPttHeld = false)
            sppManager.sendEmergencyPttOff()
        }
        sppManager.disconnect(reason = "Disconnected by user")
    }

    fun requestStatus() {
        viewModelScope.launch {
            when (val result = sppManager.sendCommand(OutgoingCommand.StatusQuery)) {
                is CommandResult.Failed -> setNotice(result.reason)
                is CommandResult.Timeout -> setNotice("Timed out waiting for STATUS response")
                else -> Unit
            }
        }
    }

    fun onPttPress() {
        val current = uiState.value
        if (!current.canTransmit) return
        if (localFields.value.localPttHeld) return

        localFields.value = localFields.value.copy(localPttHeld = true, lastNotice = null)
        viewModelScope.launch {
            val result = sppManager.sendCommand(OutgoingCommand.PttOn)
            if (result is CommandResult.Failed) {
                localFields.value = localFields.value.copy(localPttHeld = false)
                setNotice(result.reason)
            }
        }
    }

    /**
     * Fail-safe PTT release called on ACTION_UP, ACTION_CANCEL, finger drag-off, or ON_STOP.
     * Always routes through sendEmergencyPttOff() to bypass any queued mutating command.
     */
    fun onPttRelease() {
        val wasHeld = localFields.value.localPttHeld
        val radioTransmitting = sppManager.pttActive.value
        if (!wasHeld && !radioTransmitting) return

        localFields.value = localFields.value.copy(localPttHeld = false)
        sppManager.sendEmergencyPttOff()
    }

    fun onLifecycleStopFailSafe() {
        if (localFields.value.localPttHeld) {
            localFields.value = localFields.value.copy(localPttHeld = false)
            sppManager.sendEmergencyPttOff()
        }
    }

    fun clearLogs() {
        sppManager.clearSerialLogs()
    }

    fun dismissNotice() {
        localFields.value = localFields.value.copy(lastNotice = null)
    }

    private fun setNotice(message: String) {
        localFields.value = localFields.value.copy(lastNotice = message)
    }

    override fun onCleared() {
        onLifecycleStopFailSafe()
        super.onCleared()
    }

    class Factory(
        private val sppManager: SppBluetoothManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return DashboardViewModel(sppManager) as T
        }
    }
}
