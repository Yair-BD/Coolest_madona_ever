package com.coolestmadona.app.protocol

object ProtocolConstants {
    const val EXPECTED_HELLO_ID = "COOLEST_MADONA_DONGLE"
    const val MAX_LINE_BYTES = 256
    const val COMMAND_TIMEOUT_MS = 3_000L
    const val HANDSHAKE_TIMEOUT_MS = 5_000L

    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

    fun isValidMacAddress(mac: String): Boolean = MAC_REGEX.matches(mac.trim())

    fun sanitizeName(raw: String, fallback: String = "Unnamed Headset"): String {
        val cleaned = raw
            .replace("\r", "")
            .replace("\n", "")
            .filter { ch -> ch >= ' ' && ch != '\u007F' }
            .trim()
        return cleaned.ifEmpty { fallback }
    }
}

sealed interface OutgoingCommand {
    /** Raw ASCII payload without trailing newline. */
    val wireCommand: String

    /** True for mutating commands that must run sequentially with ACK/ERR or timeout. */
    val isMutating: Boolean
        get() = false

    /** True only for emergency PTT release which always bypasses the sequential queue. */
    val isEmergencyBypass: Boolean
        get() = false

    fun toWireLine(): String = "$wireCommand\n"

    data object StatusQuery : OutgoingCommand {
        override val wireCommand: String = "STATUS?"
    }

    data object PttOn : OutgoingCommand {
        override val wireCommand: String = "PTT:1"
    }

    data object PttOff : OutgoingCommand {
        override val wireCommand: String = "PTT:0"
        override val isEmergencyBypass: Boolean = true
    }

    data object ScanStart : OutgoingCommand {
        override val wireCommand: String = "SCAN:START"
        override val isMutating: Boolean = true
    }

    data class Pair(val macAddress: String) : OutgoingCommand {
        val normalizedMac: String = macAddress.trim().uppercase()

        init {
            require(ProtocolConstants.isValidMacAddress(normalizedMac)) {
                "Invalid Bluetooth MAC address: $macAddress"
            }
        }

        override val wireCommand: String = "PAIR:$normalizedMac"
        override val isMutating: Boolean = true
    }

    data object BondSave : OutgoingCommand {
        override val wireCommand: String = "BOND:SAVE"
        override val isMutating: Boolean = true
    }

    data object BondClear : OutgoingCommand {
        override val wireCommand: String = "BOND:CLEAR"
        override val isMutating: Boolean = true
    }
}

sealed interface IncomingMessage {
    data class Hello(val deviceId: String) : IncomingMessage {
        val isExpectedDongle: Boolean
            get() = deviceId == ProtocolConstants.EXPECTED_HELLO_ID
    }

    data class Status(
        val pttActive: Boolean,
        val firmwareStage: String,
        val headsetMac: String? = null,
    ) : IncomingMessage

    data class Ack(val command: String) : IncomingMessage

    data class EventPtt(val pttActive: Boolean) : IncomingMessage

    data class Error(val reason: String) : IncomingMessage

    data class ScanResult(
        val macAddress: String,
        val name: String,
    ) : IncomingMessage
}

enum class SerialLogDirection {
    TX,
    RX,
    SYSTEM,
}

data class SerialLogEntry(
    val timestampMs: Long,
    val direction: SerialLogDirection,
    val message: String,
)
