package com.coolestmadona.app.protocol

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Stateless parser for newline-delimited ASCII protocol frames from Coolest_Madona_Dongle.
 * Malformed or unrecognized lines return null so callers safely ignore corrupted fragments.
 */
object LineProtocolParser {

    fun parseLine(rawLine: String): IncomingMessage? {
        val line = rawLine.trimEnd('\r', '\n').trim()
        if (line.isEmpty()) return null
        if (line.toByteArray(StandardCharsets.UTF_8).size > ProtocolConstants.MAX_LINE_BYTES) {
            return null
        }

        return when {
            line.startsWith("HELLO:") -> parseHello(line.removePrefix("HELLO:"))
            line.startsWith("STATUS:") -> parseStatus(line.removePrefix("STATUS:"))
            line.startsWith("ACK:") -> parseAck(line.removePrefix("ACK:"))
            line.startsWith("EVENT:") -> parseEvent(line.removePrefix("EVENT:"))
            line.startsWith("ERR:") -> parseError(line.removePrefix("ERR:"))
            line.startsWith("SCAN:") -> parseScanResult(line.removePrefix("SCAN:"))
            else -> null
        }
    }

    private fun parseHello(payload: String): IncomingMessage.Hello? {
        val id = payload.trim()
        if (id.isEmpty()) return null
        return IncomingMessage.Hello(deviceId = id)
    }

    private fun parseStatus(payload: String): IncomingMessage.Status? {
        if (payload.isBlank()) return null
        var pttActive: Boolean? = null
        var firmwareStage: String? = null
        var headsetMac: String? = null

        val pairs = payload.split(',')
        for (pair in pairs) {
            val idx = pair.indexOf('=')
            if (idx <= 0 || idx == pair.lastIndex) continue
            val key = pair.substring(0, idx).trim().uppercase()
            val value = pair.substring(idx + 1).trim()

            when (key) {
                "PTT" -> {
                    pttActive = when (value) {
                        "1" -> true
                        "0" -> false
                        else -> return null
                    }
                }
                "FW" -> {
                    if (value.isNotEmpty()) {
                        firmwareStage = ProtocolConstants.sanitizeName(value, fallback = "")
                            .ifEmpty { null }
                    }
                }
                "HEADSET", "MAC", "BT_MAC" -> {
                    if (ProtocolConstants.isValidMacAddress(value)) {
                        headsetMac = value.uppercase()
                    }
                }
            }
        }

        val resolvedPtt = pttActive ?: return null
        val resolvedFw = firmwareStage ?: return null
        return IncomingMessage.Status(
            pttActive = resolvedPtt,
            firmwareStage = resolvedFw,
            headsetMac = headsetMac,
        )
    }

    private fun parseAck(payload: String): IncomingMessage.Ack? {
        val cmd = payload.trim()
        if (cmd.isEmpty()) return null
        return IncomingMessage.Ack(command = cmd)
    }

    private fun parseEvent(payload: String): IncomingMessage.EventPtt? {
        val trimmed = payload.trim()
        return when (trimmed) {
            "PTT=1" -> IncomingMessage.EventPtt(pttActive = true)
            "PTT=0" -> IncomingMessage.EventPtt(pttActive = false)
            else -> null
        }
    }

    private fun parseError(payload: String): IncomingMessage.Error? {
        val reason = payload.trim()
        if (reason.isEmpty()) return null
        return IncomingMessage.Error(reason = reason)
    }

    /**
     * Supports scan frames in either format:
     * - SCAN:<MAC>,<NAME>
     * - SCAN:FOUND,<MAC>,<NAME>
     * - SCAN:<MAC>|<NAME>
     */
    private fun parseScanResult(payload: String): IncomingMessage.ScanResult? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null

        val normalized = if (trimmed.startsWith("FOUND,", ignoreCase = true)) {
            trimmed.substringAfter(',')
        } else {
            trimmed
        }

        val separatorIndex = normalized.indexOfAny(charArrayOf(',', '|'))
        val macPart: String
        val namePart: String

        if (separatorIndex == -1) {
            macPart = normalized.trim()
            namePart = ""
        } else {
            macPart = normalized.substring(0, separatorIndex).trim()
            namePart = normalized.substring(separatorIndex + 1)
        }

        if (!ProtocolConstants.isValidMacAddress(macPart)) return null

        return IncomingMessage.ScanResult(
            macAddress = macPart.uppercase(),
            name = ProtocolConstants.sanitizeName(namePart, fallback = "Unnamed Headset"),
        )
    }
}

/**
 * Bounded byte stream accumulator buffering incoming RFCOMM bytes until 0x0A ('\n').
 * Enforces a strict byte cap per line to prevent OOM crashes on malformed streams.
 */
class BoundedLineAccumulator(
    private val maxLineBytes: Int = ProtocolConstants.MAX_LINE_BYTES,
) {
    private val buffer = ByteArrayOutputStream(maxLineBytes)
    private var overflowing = false

    var droppedOverflowLines: Int = 0
        private set

    fun append(bytes: ByteArray, length: Int = bytes.size): List<String> {
        val completedLines = mutableListOf<String>()
        val safeLength = length.coerceIn(0, bytes.size)

        for (i in 0 until safeLength) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0x0A) { // '\n'
                if (overflowing) {
                    overflowing = false
                    buffer.reset()
                } else {
                    val raw = buffer.toString(StandardCharsets.UTF_8.name())
                    buffer.reset()
                    completedLines.add(raw.trimEnd('\r'))
                }
            } else if (!overflowing) {
                if (buffer.size() < maxLineBytes) {
                    buffer.write(b)
                } else {
                    // Exceeded strict byte cap without seeing '\n': drop line until next '\n'.
                    overflowing = true
                    droppedOverflowLines++
                    buffer.reset()
                }
            }
        }
        return completedLines
    }

    fun reset() {
        buffer.reset()
        overflowing = false
    }
}
