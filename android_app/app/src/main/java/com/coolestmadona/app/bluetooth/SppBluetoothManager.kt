package com.coolestmadona.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.coolestmadona.app.BuildConfig
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.permissions.PermissionHelper
import com.coolestmadona.app.protocol.BoundedLineAccumulator
import com.coolestmadona.app.protocol.IncomingMessage
import com.coolestmadona.app.protocol.LineProtocolParser
import com.coolestmadona.app.protocol.OutgoingCommand
import com.coolestmadona.app.protocol.ProtocolConstants
import com.coolestmadona.app.protocol.SerialLogDirection
import com.coolestmadona.app.protocol.SerialLogEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

sealed interface SppConnectionState {
    data class Disconnected(val reason: String? = null) : SppConnectionState
    data class Connecting(val deviceName: String, val deviceAddress: String) : SppConnectionState
    data class Handshaking(val deviceName: String, val deviceAddress: String) : SppConnectionState
    data class Connected(val deviceName: String, val deviceAddress: String) : SppConnectionState
    data class Error(val message: String) : SppConnectionState
}

sealed interface CommandResult {
    data object Sent : CommandResult
    data class Acknowledged(val ack: IncomingMessage.Ack) : CommandResult
    data class Rejected(val error: IncomingMessage.Error) : CommandResult
    data class Timeout(val command: String) : CommandResult
    data class Failed(val reason: String) : CommandResult
}

/**
 * Application-scoped Bluetooth Classic RFCOMM / SPP manager for Coolest_Madona_Dongle.
 *
 * Security & Resilience invariants:
 * - Encrypted RFCOMM sockets only via createRfcommSocketToServiceRecord(SPP_UUID).
 * - Locks outgoing commands until HELLO:COOLEST_MADONA_DONGLE handshake succeeds.
 * - Hydrates live state immediately via STATUS? upon handshake.
 * - Enforces strict 256-byte bounded line framing in the background reader.
 * - Serializes mutating commands with a 3-second response timeout while bypassing for emergency PTT:0.
 * - Listens to ACTION_ACL_DISCONNECTED and ACTION_STATE_CHANGED to detect silent power-off immediately.
 */
class SppBluetoothManager(
    context: Context,
) {
    private val appContext: Context = context.applicationContext
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val connectionMutex = Mutex()
    private val writeMutex = Mutex()
    private val mutatingCommandMutex = Mutex()

    @Volatile
    private var activeSocket: BluetoothSocket? = null

    @Volatile
    private var activeOutputStream: OutputStream? = null

    @Volatile
    private var activeDeviceAddress: String? = null

    @Volatile
    private var activeDeviceName: String? = null

    private var connectJob: Job? = null
    private var readerJob: Job? = null
    private var handshakeTimeoutJob: Job? = null

    private val pendingCommandResponse = AtomicReference<CompletableDeferred<IncomingMessage>?>(null)

    private val _connectionState = MutableStateFlow<SppConnectionState>(SppConnectionState.Disconnected())
    val connectionState: StateFlow<SppConnectionState> = _connectionState.asStateFlow()

    private val _handshakeVerified = MutableStateFlow(false)
    val handshakeVerified: StateFlow<Boolean> = _handshakeVerified.asStateFlow()

    private val _isCommandInFlight = MutableStateFlow(false)
    val isCommandInFlight: StateFlow<Boolean> = _isCommandInFlight.asStateFlow()

    private val _pttActive = MutableStateFlow(false)
    val pttActive: StateFlow<Boolean> = _pttActive.asStateFlow()

    private val _firmwareStage = MutableStateFlow<String?>(null)
    val firmwareStage: StateFlow<String?> = _firmwareStage.asStateFlow()

    private val _connectedHeadsetMac = MutableStateFlow<String?>(null)
    val connectedHeadsetMac: StateFlow<String?> = _connectedHeadsetMac.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<IncomingMessage>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<IncomingMessage> = _incomingMessages.asSharedFlow()

    private val _serialLogs = MutableStateFlow<List<SerialLogEntry>>(emptyList())
    val serialLogs: StateFlow<List<SerialLogEntry>> = _serialLogs.asStateFlow()

    private var receiverRegistered = false

    private val bluetoothSystemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val disconnectedDevice = extractBluetoothDevice(intent)
                    val disconnectedMac = disconnectedDevice?.address
                    val currentMac = activeDeviceAddress
                    if (currentMac != null &&
                        (disconnectedMac == null || disconnectedMac.equals(currentMac, ignoreCase = true))
                    ) {
                        logDebug("ACL disconnect received for active dongle $currentMac")
                        appendLog(SerialLogDirection.SYSTEM, "ACL link lost — dongle powered off or out of range")
                        disconnect(reason = "Dongle disconnected (ACL link lost)")
                    }
                }

                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (btState == BluetoothAdapter.STATE_TURNING_OFF || btState == BluetoothAdapter.STATE_OFF) {
                        if (activeSocket != null || _connectionState.value !is SppConnectionState.Disconnected) {
                            appendLog(SerialLogDirection.SYSTEM, "Bluetooth adapter turned off")
                            disconnect(reason = "Bluetooth turned off")
                        }
                    }
                }
            }
        }
    }

    init {
        registerSystemReceiver()
    }

    fun getBondedDongles(): List<BondedDeviceSummary> {
        return PermissionHelper.getBondedClassicDevices(appContext)
            .filter { it.isTargetDongle }
    }

    fun getAllBondedDevices(): List<BondedDeviceSummary> {
        return PermissionHelper.getBondedClassicDevices(appContext)
    }

    fun clearSerialLogs() {
        _serialLogs.value = emptyList()
    }

    /**
     * Initiates an encrypted RFCOMM SPP connection to the specified bonded Bluetooth MAC address.
     */
    @SuppressLint("MissingPermission")
    fun connect(deviceAddress: String) {
        val normalizedMac = deviceAddress.trim().uppercase()
        if (!ProtocolConstants.isValidMacAddress(normalizedMac)) {
            _connectionState.value = SppConnectionState.Error("Invalid Bluetooth MAC address")
            return
        }

        if (!PermissionHelper.hasAllBluetoothPermissions(appContext)) {
            _connectionState.value = SppConnectionState.Error("Bluetooth permissions not granted")
            return
        }

        val adapter = PermissionHelper.getBluetoothAdapter(appContext)
        if (adapter == null || !PermissionHelper.isBluetoothEnabled(appContext)) {
            _connectionState.value = SppConnectionState.Error("Bluetooth adapter is disabled")
            return
        }

        connectJob?.cancel()
        connectJob = managerScope.launch {
            connectionMutex.withLock {
                closeSocketInternal(resetState = false)

                val remoteDevice: BluetoothDevice = try {
                    adapter.getRemoteDevice(normalizedMac)
                } catch (e: Exception) {
                    logDebug("Failed to get remote device $normalizedMac: ${e.message}")
                    _connectionState.value = SppConnectionState.Error("Unable to resolve Bluetooth device")
                    return@withLock
                }

                val safeName = try {
                    PermissionHelper.sanitizeDeviceName(remoteDevice.name)
                } catch (_: SecurityException) {
                    normalizedMac
                }

                activeDeviceAddress = normalizedMac
                activeDeviceName = safeName
                _handshakeVerified.value = false
                _connectionState.value = SppConnectionState.Connecting(safeName, normalizedMac)
                appendLog(SerialLogDirection.SYSTEM, "Connecting to $safeName ($normalizedMac)...")

                try {
                    if (adapter.isDiscovering) {
                        adapter.cancelDiscovery()
                    }
                } catch (se: SecurityException) {
                    logDebug("Unable to cancel discovery: ${se.message}")
                }

                val socket: BluetoothSocket = try {
                    // Security invariant: encrypted RFCOMM SPP socket ONLY (never insecure).
                    remoteDevice.createRfcommSocketToServiceRecord(SPP_UUID)
                } catch (se: SecurityException) {
                    logDebug("SecurityException creating RFCOMM socket: ${se.message}")
                    _connectionState.value = SppConnectionState.Error("Bluetooth permission denied")
                    return@withLock
                } catch (ioe: IOException) {
                    logDebug("IOException creating RFCOMM socket: ${ioe.message}")
                    _connectionState.value = SppConnectionState.Error("Failed to create SPP socket")
                    return@withLock
                }

                try {
                    socket.connect()
                } catch (se: SecurityException) {
                    runCatching { socket.close() }
                    _connectionState.value = SppConnectionState.Error("Bluetooth permission denied during connect")
                    return@withLock
                } catch (ioe: IOException) {
                    runCatching { socket.close() }
                    logDebug("SPP connect failed: ${ioe.message}")
                    appendLog(SerialLogDirection.SYSTEM, "Connection failed: ${ioe.message ?: "unreachable"}")
                    _connectionState.value = SppConnectionState.Error("Could not connect to $safeName")
                    return@withLock
                }

                activeSocket = socket
                activeOutputStream = socket.outputStream
                _connectionState.value = SppConnectionState.Handshaking(safeName, normalizedMac)
                appendLog(SerialLogDirection.SYSTEM, "RFCOMM open — awaiting HELLO handshake")

                startHandshakeWatchdog(safeName)
                startReaderLoop(socket.inputStream, safeName, normalizedMac)
            }
        }
    }

    /**
     * Thread-safe outgoing command API enforcing handshake verification, sequential execution for
     * mutating commands (with 3-second timeout), and immediate bypass for emergency PTT:0.
     */
    suspend fun sendCommand(command: OutgoingCommand): CommandResult {
        if (command.isEmergencyBypass) {
            return writeLineDirect(command.toWireLine(), command.wireCommand)
        }

        if (!_handshakeVerified.value || _connectionState.value !is SppConnectionState.Connected) {
            return CommandResult.Failed("Dongle handshake not verified")
        }

        if (!command.isMutating) {
            return writeLineDirect(command.toWireLine(), command.wireCommand)
        }

        return mutatingCommandMutex.withLock {
            if (!_handshakeVerified.value || _connectionState.value !is SppConnectionState.Connected) {
                return@withLock CommandResult.Failed("Dongle disconnected")
            }

            val deferred = CompletableDeferred<IncomingMessage>()
            pendingCommandResponse.set(deferred)
            _isCommandInFlight.value = true

            try {
                val writeResult = writeLineDirect(command.toWireLine(), command.wireCommand)
                if (writeResult is CommandResult.Failed) {
                    return@withLock writeResult
                }

                val response = withTimeoutOrNull(ProtocolConstants.COMMAND_TIMEOUT_MS) {
                    deferred.await()
                }

                when (response) {
                    is IncomingMessage.Ack -> CommandResult.Acknowledged(response)
                    is IncomingMessage.Error -> CommandResult.Rejected(response)
                    null -> {
                        appendLog(
                            SerialLogDirection.SYSTEM,
                            "Timeout (${ProtocolConstants.COMMAND_TIMEOUT_MS}ms) waiting for ACK: ${command.wireCommand}",
                        )
                        CommandResult.Timeout(command.wireCommand)
                    }
                    else -> CommandResult.Sent
                }
            } finally {
                pendingCommandResponse.compareAndSet(deferred, null)
                _isCommandInFlight.value = false
            }
        }
    }

    /**
     * Raw string convenience wrapper that sanitizes line breaks and enforces protocol safety.
     */
    suspend fun sendCommand(rawCommand: String): CommandResult {
        val sanitized = rawCommand.replace("\r", "").replace("\n", "").trim()
        if (sanitized.isEmpty()) {
            return CommandResult.Failed("Empty command")
        }
        val mapped: OutgoingCommand? = when {
            sanitized == "STATUS?" -> OutgoingCommand.StatusQuery
            sanitized == "PTT:1" -> OutgoingCommand.PttOn
            sanitized == "PTT:0" -> OutgoingCommand.PttOff
            sanitized == "SCAN:START" -> OutgoingCommand.ScanStart
            sanitized == "BOND:SAVE" -> OutgoingCommand.BondSave
            sanitized == "BOND:CLEAR" -> OutgoingCommand.BondClear
            sanitized.startsWith("PAIR:") -> {
                val mac = sanitized.removePrefix("PAIR:")
                if (!ProtocolConstants.isValidMacAddress(mac)) {
                    return CommandResult.Failed("Invalid MAC address format")
                }
                OutgoingCommand.Pair(mac)
            }
            else -> null
        }

        if (mapped != null) {
            return sendCommand(mapped)
        }

        if (!_handshakeVerified.value || _connectionState.value !is SppConnectionState.Connected) {
            return CommandResult.Failed("Dongle handshake not verified")
        }
        return writeLineDirect("$sanitized\n", sanitized)
    }

    /**
     * Non-suspending fail-safe PTT release for ACTION_UP, ACTION_CANCEL, and ON_STOP hooks.
     * Bypasses mutating command serialization and survives UI scope cancellation.
     */
    fun sendEmergencyPttOff() {
        if (activeOutputStream == null) return
        managerScope.launch {
            writeLineDirect(OutgoingCommand.PttOff.toWireLine(), OutgoingCommand.PttOff.wireCommand)
        }
    }

    fun disconnect(reason: String? = null) {
        connectJob?.cancel()
        connectJob = null
        managerScope.launch {
            connectionMutex.withLock {
                closeSocketInternal(resetState = true, disconnectReason = reason)
            }
        }
    }

    fun shutdown() {
        unregisterSystemReceiver()
        connectJob?.cancel()
        readerJob?.cancel()
        handshakeTimeoutJob?.cancel()
        pendingCommandResponse.getAndSet(null)?.cancel()
        runCatching { activeOutputStream?.close() }
        runCatching { activeSocket?.close() }
        activeOutputStream = null
        activeSocket = null
        managerScope.cancel()
    }

    private suspend fun writeLineDirect(wireLine: String, displayCommand: String): CommandResult {
        return withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val stream = activeOutputStream
                    ?: return@withLock CommandResult.Failed("Not connected")
                try {
                    stream.write(wireLine.toByteArray(StandardCharsets.UTF_8))
                    stream.flush()
                    appendLog(SerialLogDirection.TX, displayCommand)
                    CommandResult.Sent
                } catch (ioe: IOException) {
                    logDebug("Write failed for $displayCommand: ${ioe.message}")
                    appendLog(SerialLogDirection.SYSTEM, "TX write failed — closing link")
                    disconnect(reason = "Connection lost during transmit")
                    CommandResult.Failed("Socket write failed")
                }
            }
        }
    }

    private fun startHandshakeWatchdog(deviceName: String) {
        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = managerScope.launch {
            delay(ProtocolConstants.HANDSHAKE_TIMEOUT_MS)
            if (!_handshakeVerified.value && activeSocket != null) {
                logDebug("Handshake timeout for $deviceName")
                appendLog(SerialLogDirection.SYSTEM, "Handshake timed out (no HELLO received)")
                connectionMutex.withLock {
                    closeSocketInternal(
                        finalState = SppConnectionState.Error(
                            "Handshake timeout: $deviceName did not reply with HELLO",
                        ),
                    )
                }
            }
        }
    }

    private fun startReaderLoop(
        inputStream: InputStream,
        deviceName: String,
        deviceAddress: String,
    ) {
        readerJob?.cancel()
        readerJob = managerScope.launch(Dispatchers.IO) {
            val accumulator = BoundedLineAccumulator(ProtocolConstants.MAX_LINE_BYTES)
            val readBuffer = ByteArray(1024)

            try {
                while (isActive) {
                    val bytesRead = inputStream.read(readBuffer)
                    if (bytesRead == -1) {
                        appendLog(SerialLogDirection.SYSTEM, "Remote stream closed (EOF)")
                        disconnect(reason = "Dongle closed connection")
                        break
                    }
                    if (bytesRead > 0) {
                        val overflowBefore = accumulator.droppedOverflowLines
                        val lines = accumulator.append(readBuffer, bytesRead)
                        if (accumulator.droppedOverflowLines > overflowBefore) {
                            appendLog(
                                SerialLogDirection.SYSTEM,
                                "Dropped oversized malformed frame (> ${ProtocolConstants.MAX_LINE_BYTES} bytes)",
                            )
                        }
                        for (line in lines) {
                            handleIncomingLine(line, deviceName, deviceAddress)
                        }
                    }
                }
            } catch (ioe: IOException) {
                if (isActive && activeSocket != null) {
                    logDebug("SPP reader IOException: ${ioe.message}")
                    appendLog(SerialLogDirection.SYSTEM, "Read stream interrupted")
                    disconnect(reason = "Connection lost")
                }
            }
        }
    }

    private suspend fun handleIncomingLine(
        rawLine: String,
        deviceName: String,
        deviceAddress: String,
    ) {
        if (rawLine.isBlank()) return
        appendLog(SerialLogDirection.RX, rawLine)

        val message = LineProtocolParser.parseLine(rawLine) ?: run {
            logDebug("Ignored malformed/unrecognized line: $rawLine")
            return
        }

        when (message) {
            is IncomingMessage.Hello -> {
                if (message.isExpectedDongle) {
                    handshakeTimeoutJob?.cancel()
                    _handshakeVerified.value = true
                    _connectionState.value = SppConnectionState.Connected(deviceName, deviceAddress)
                    appendLog(SerialLogDirection.SYSTEM, "Handshake verified — requesting STATUS?")
                    // Mid-Action State Hydration: immediately query dongle status.
                    writeLineDirect(
                        OutgoingCommand.StatusQuery.toWireLine(),
                        OutgoingCommand.StatusQuery.wireCommand,
                    )
                } else {
                    appendLog(SerialLogDirection.SYSTEM, "Rejected unexpected HELLO: ${message.deviceId}")
                    connectionMutex.withLock {
                        closeSocketInternal(
                            finalState = SppConnectionState.Error(
                                "Unexpected device ID: ${message.deviceId}",
                            ),
                        )
                    }
                    return
                }
            }

            is IncomingMessage.Status -> {
                _pttActive.value = message.pttActive
                _firmwareStage.value = message.firmwareStage
                _connectedHeadsetMac.value = message.headsetMac
            }

            is IncomingMessage.EventPtt -> {
                _pttActive.value = message.pttActive
            }

            is IncomingMessage.Ack, is IncomingMessage.Error -> {
                pendingCommandResponse.get()?.complete(message)
            }

            is IncomingMessage.ScanResult -> {
                // Emitted to downstream collectors (HeadsetViewModel in Milestone 5.5).
            }
        }

        _incomingMessages.tryEmit(message)
    }

    private fun closeSocketInternal(
        resetState: Boolean = false,
        disconnectReason: String? = null,
        finalState: SppConnectionState? = null,
    ) {
        pendingCommandResponse.getAndSet(null)?.cancel()
        _isCommandInFlight.value = false
        _handshakeVerified.value = false

        runCatching { activeOutputStream?.close() }
        runCatching { activeSocket?.close() }
        activeOutputStream = null
        activeSocket = null
        activeDeviceAddress = null
        activeDeviceName = null

        _pttActive.value = false
        _firmwareStage.value = null
        _connectedHeadsetMac.value = null

        when {
            finalState != null -> _connectionState.value = finalState
            resetState -> _connectionState.value = SppConnectionState.Disconnected(disconnectReason)
        }

        handshakeTimeoutJob?.cancel()
        handshakeTimeoutJob = null

        val currentReader = readerJob
        readerJob = null
        currentReader?.cancel()
    }

    private fun appendLog(direction: SerialLogDirection, message: String) {
        val entry = SerialLogEntry(
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            message = message,
        )
        _serialLogs.update { current ->
            val updated = current + entry
            if (updated.size > MAX_LOG_ENTRIES) {
                updated.takeLast(MAX_LOG_ENTRIES)
            } else {
                updated
            }
        }
    }

    private fun registerSystemReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            appContext,
            bluetoothSystemReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun unregisterSystemReceiver() {
        if (!receiverRegistered) return
        runCatching { appContext.unregisterReceiver(bluetoothSystemReceiver) }
        receiverRegistered = false
    }

    @Suppress("DEPRECATION")
    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    private fun logDebug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "SppBluetoothManager"
        private const val MAX_LOG_ENTRIES = 200
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
