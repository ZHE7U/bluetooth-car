package com.example.btremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProtocolTest {
    @Before
    fun reset() {
        CarProtocol.resetSequence()
    }

    @Test
    fun armFrameMatchesV06Example() {
        val actual = CarProtocol.frame(CarProtocol.CMD_ARM)
        val expected = byteArrayOf(
            0xAA.toByte(), 0x55, 0x03, 0x00, 0x00, 0x00, 0x00, 0x03,
        )
        assertArrayEquals(expected, actual)
        assertTrue(CarProtocol.hasValidHeaderAndChecksum(actual))
    }

    @Test
    fun joystickUsesSignedCoordinatesAndXorChecksum() {
        val actual = CarProtocol.frame(CarProtocol.CMD_JOYSTICK, x = 10, y = 20)
        val expected = byteArrayOf(
            0xAA.toByte(), 0x55, 0x01, 0x00, 0x0A, 0x14, 0x00, 0x1F,
        )
        assertArrayEquals(expected, actual)
    }

    @Test
    fun checksumIncludesNonzeroSequenceAndButton() {
        repeat(0x25) { CarProtocol.frame(CarProtocol.CMD_ARM) }
        val actual = CarProtocol.frame(CarProtocol.CMD_JOYSTICK, x = -1, y = 2, button = 0x80)
        val expected = byteArrayOf(
            0xAA.toByte(), 0x55, 0x01, 0x25, 0xFF.toByte(), 0x02,
            0x80.toByte(), 0x59,
        )
        assertArrayEquals(expected, actual)
    }

    @Test
    fun negativeCoordinatesUseTwosComplement() {
        val frame = CarProtocol.frame(CarProtocol.CMD_JOYSTICK, x = -100, y = 100)
        assertEquals(0x9C, frame[4].toInt() and 0xFF)
        assertEquals(0x64, frame[5].toInt() and 0xFF)
        assertTrue(CarProtocol.hasValidHeaderAndChecksum(frame))
    }

    @Test
    fun coordinatesAreClamped() {
        val frame = CarProtocol.frame(CarProtocol.CMD_JOYSTICK, x = 120, y = -120)
        assertEquals(100, frame[4].toInt())
        assertEquals(-100, frame[5].toInt())
    }

    @Test
    fun sequenceWrapsAfter255() {
        repeat(256) { CarProtocol.frame(CarProtocol.CMD_ARM) }
        val frame = CarProtocol.frame(CarProtocol.CMD_STOP)
        assertEquals(0, frame[3].toInt())
        assertEquals(CarProtocol.CMD_STOP, frame[7].toInt())
    }

    @Test
    fun changedChecksumIsRejected() {
        val frame = CarProtocol.frame(CarProtocol.CMD_JOYSTICK, x = 30, y = -20)
        frame[7] = (frame[7].toInt() xor 0x01).toByte()
        assertFalse(CarProtocol.hasValidHeaderAndChecksum(frame))
    }
}
