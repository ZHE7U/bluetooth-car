package com.example.btremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryTest {
    private fun frame(
        sequence: Int = 0,
        state: Int = Telemetry.STATE_RUNNING,
        errors: Int = 0,
        version: Int = 0x06,
        voltageX100: Int = 1200,
    ): ByteArray {
        val f = ByteArray(Telemetry.FRAME_SIZE)
        f[0] = 0xAA.toByte()
        f[1] = 0x55
        f[2] = Telemetry.CMD_TELEMETRY.toByte()
        f[3] = sequence.toByte()
        f[4] = state.toByte()
        f[5] = errors.toByte()
        f[6] = version.toByte()
        f[7] = ((voltageX100 shr 8) and 0xFF).toByte()
        f[8] = (voltageX100 and 0xFF).toByte()
        var check = 0
        for (i in 2..8) check = check xor (f[i].toInt() and 0xFF)
        f[9] = check.toByte()
        return f
    }

    @Test
    fun parsesValidFrame() {
        val frames = TelemetryParser().feed(
            frame(sequence = 3, state = Telemetry.STATE_RUNNING, version = 0x16),
        )

        assertEquals(1, frames.size)
        val telemetry = frames[0]
        assertEquals(3, telemetry.sequence)
        assertEquals("运行中", telemetry.stateText)
        assertEquals("1.6", telemetry.versionText)
        assertEquals("12.00 V", telemetry.batteryText)
        assertEquals("无", telemetry.errorText)
    }

    @Test
    fun rejectsBadChecksum() {
        val bad = frame()
        bad[9] = (bad[9].toInt() xor 0xFF).toByte()

        assertTrue(TelemetryParser().feed(bad).isEmpty())
    }

    @Test
    fun resynchronizesAfterNoise() {
        val data = byteArrayOf(0x00, 0x11, 0x22) + frame(sequence = 7)

        val frames = TelemetryParser().feed(data)

        assertEquals(1, frames.size)
        assertEquals(7, frames[0].sequence)
    }

    @Test
    fun handlesSplitChunks() {
        val parser = TelemetryParser()
        val f = frame(sequence = 9)

        assertTrue(parser.feed(f.copyOfRange(0, 4)).isEmpty())
        val frames = parser.feed(f.copyOfRange(4, f.size))

        assertEquals(1, frames.size)
        assertEquals(9, frames[0].sequence)
    }

    @Test
    fun parsesTwoFramesInOneChunk() {
        val frames = TelemetryParser().feed(frame(sequence = 1) + frame(sequence = 2))

        assertEquals(2, frames.size)
        assertEquals(1, frames[0].sequence)
        assertEquals(2, frames[1].sequence)
    }

    @Test
    fun zeroVoltageMeansNotDetected() {
        val frames = TelemetryParser().feed(frame(voltageX100 = 0))

        assertEquals("未检测", frames[0].batteryText)
    }

    @Test
    fun errorFlagsAreDecoded() {
        val frames = TelemetryParser().feed(
            frame(errors = Telemetry.ERR_OVERCURRENT or Telemetry.ERR_UNDERVOLTAGE),
        )

        assertEquals("过流 / 欠压", frames[0].errorText)
    }

    @Test
    fun helloFrameMatchesProtocol() {
        CarProtocol.resetSequence()

        val frame = CarProtocol.frame(CarProtocol.CMD_HELLO)

        assertEquals("AA 55 05 00 00 00 00 05", CarProtocol.hex(frame))
    }
}
