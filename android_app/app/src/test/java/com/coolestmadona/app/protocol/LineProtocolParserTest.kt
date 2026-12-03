package com.coolestmadona.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class LineProtocolParserTest {

    @Test
    fun parseLine_hello_validatesExpectedDongleId() {
        val valid = LineProtocolParser.parseLine("HELLO:COOLEST_MADONA_DONGLE")
        assertEquals(IncomingMessage.Hello("COOLEST_MADONA_DONGLE"), valid)
        assertTrue((valid as IncomingMessage.Hello).isExpectedDongle)

        val other = LineProtocolParser.parseLine("HELLO:OTHER_DEVICE")
        assertEquals(IncomingMessage.Hello("OTHER_DEVICE"), other)
        assertFalse((other as IncomingMessage.Hello).isExpectedDongle)
    }

    @Test
    fun parseLine_status_parsesCoreAndOptionalHeadsetMac() {
        val basic = LineProtocolParser.parseLine("STATUS:PTT=0,FW=STAGE_2")
        assertEquals(
            IncomingMessage.Status(pttActive = false, firmwareStage = "STAGE_2", headsetMac = null),
            basic,
        )

        val withHeadset = LineProtocolParser.parseLine("STATUS:PTT=1,FW=v0.3.0,HEADSET=aa:bb:cc:11:22:33")
        assertEquals(
            IncomingMessage.Status(
                pttActive = true,
                firmwareStage = "v0.3.0",
                headsetMac = "AA:BB:CC:11:22:33",
            ),
            withHeadset,
        )
    }

    @Test
    fun parseLine_ackEventAndErrorFrames_parseCorrectly() {
        assertEquals(
            IncomingMessage.Ack("PTT:1"),
            LineProtocolParser.parseLine("ACK:PTT:1\r\n"),
        )
        assertEquals(
            IncomingMessage.EventPtt(true),
            LineProtocolParser.parseLine("EVENT:PTT=1"),
        )
        assertEquals(
            IncomingMessage.EventPtt(false),
            LineProtocolParser.parseLine("EVENT:PTT=0\r"),
        )
        assertEquals(
            IncomingMessage.Error("WATCHDOG_TIMEOUT"),
            LineProtocolParser.parseLine("ERR:WATCHDOG_TIMEOUT"),
        )
    }

    @Test
    fun parseLine_scanResults_validatesMacAndSanitizesName() {
        val standard = LineProtocolParser.parseLine("SCAN:12:34:56:ab:cd:ef, Peltor ComTac\tX ")
        assertEquals(
            IncomingMessage.ScanResult("12:34:56:AB:CD:EF", "Peltor ComTacX"),
            standard,
        )

        val prefixed = LineProtocolParser.parseLine("SCAN:FOUND,AA:BB:CC:DD:EE:FF,Airsoft Headset")
        assertEquals(
            IncomingMessage.ScanResult("AA:BB:CC:DD:EE:FF", "Airsoft Headset"),
            prefixed,
        )

        // Invalid MAC must be rejected
        assertNull(LineProtocolParser.parseLine("SCAN:NOT_A_MAC,Headset"))
    }

    @Test
    fun parseLine_malformedFragments_returnNullSafely() {
        assertNull(LineProtocolParser.parseLine(""))
        assertNull(LineProtocolParser.parseLine("   \r\n"))
        assertNull(LineProtocolParser.parseLine("GARBAGE_NO_COLON"))
        assertNull(LineProtocolParser.parseLine("STATUS:PTT=2,FW=STAGE2"))
        assertNull(LineProtocolParser.parseLine("STATUS:PTT=1"))
        assertNull(LineProtocolParser.parseLine("EVENT:PTT=YES"))
        assertNull(LineProtocolParser.parseLine("ACK:"))
        assertNull(LineProtocolParser.parseLine("ERR:   "))
        assertNull(LineProtocolParser.parseLine("HELLO:"))
    }

    @Test
    fun boundedLineAccumulator_handlesSplitPacketsAndCrLfVsLf() {
        val accumulator = BoundedLineAccumulator()

        val chunk1 = "HELLO:COOLEST_".toByteArray(StandardCharsets.UTF_8)
        val chunk2 = "MADONA_DONGLE\r\nSTATUS:PTT=1,".toByteArray(StandardCharsets.UTF_8)
        val chunk3 = "FW=STAGE2\nEVENT:PTT=0\r\n".toByteArray(StandardCharsets.UTF_8)

        assertTrue(accumulator.append(chunk1).isEmpty())

        val linesAfterChunk2 = accumulator.append(chunk2)
        assertEquals(listOf("HELLO:COOLEST_MADONA_DONGLE"), linesAfterChunk2)

        val linesAfterChunk3 = accumulator.append(chunk3)
        assertEquals(listOf("STATUS:PTT=1,FW=STAGE2", "EVENT:PTT=0"), linesAfterChunk3)

        val parsed = (linesAfterChunk2 + linesAfterChunk3).mapNotNull { LineProtocolParser.parseLine(it) }
        assertEquals(
            listOf(
                IncomingMessage.Hello("COOLEST_MADONA_DONGLE"),
                IncomingMessage.Status(pttActive = true, firmwareStage = "STAGE2"),
                IncomingMessage.EventPtt(pttActive = false),
            ),
            parsed,
        )
    }

    @Test
    fun boundedLineAccumulator_dropsOverflowingLineAndRecoversOnNextNewline() {
        val accumulator = BoundedLineAccumulator(maxLineBytes = 256)

        // 300 bytes with no newline followed by '\n' and a valid frame
        val oversized = ("X".repeat(300) + "\nEVENT:PTT=1\n").toByteArray(StandardCharsets.UTF_8)
        val lines = accumulator.append(oversized)

        assertEquals(1, accumulator.droppedOverflowLines)
        assertEquals(listOf("EVENT:PTT=1"), lines)
        assertEquals(IncomingMessage.EventPtt(true), LineProtocolParser.parseLine(lines.first()))
    }

    @Test
    fun outgoingCommands_enforceMacValidationAndWireFormatting() {
        assertEquals("STATUS?\n", OutgoingCommand.StatusQuery.toWireLine())
        assertEquals("PTT:1\n", OutgoingCommand.PttOn.toWireLine())
        assertEquals("PTT:0\n", OutgoingCommand.PttOff.toWireLine())
        assertTrue(OutgoingCommand.PttOff.isEmergencyBypass)
        assertFalse(OutgoingCommand.PttOff.isMutating)

        assertEquals("SCAN:START\n", OutgoingCommand.ScanStart.toWireLine())
        assertTrue(OutgoingCommand.ScanStart.isMutating)

        val validPair = OutgoingCommand.Pair("aa:bb:cc:dd:ee:ff")
        assertEquals("PAIR:AA:BB:CC:DD:EE:FF\n", validPair.toWireLine())
        assertTrue(validPair.isMutating)

        assertThrows(IllegalArgumentException::class.java) {
            OutgoingCommand.Pair("INVALID-MAC")
        }
        assertThrows(IllegalArgumentException::class.java) {
            OutgoingCommand.Pair("AA:BB:CC:DD:EE:FF\nPTT:1")
        }
    }
}
