package com.example.btremote

/**
 * 四轮蓝牙差速小车 V0.6 固定八字节协议：
 * AA 55 CMD SEQ X Y BUTTON CHECK
 * CHECK = CMD xor SEQ xor X xor Y xor BUTTON（即索引 2..6）。
 */
object CarProtocol {
    const val CMD_JOYSTICK = 0x01
    const val CMD_STOP = 0x02
    const val CMD_ARM = 0x03
    const val CMD_HELLO = 0x05
    const val FRAME_SIZE = 8

    private var sequence = 0

    @Synchronized
    fun frame(cmd: Int, x: Int = 0, y: Int = 0, button: Int = 0): ByteArray {
        require(cmd == CMD_JOYSTICK || cmd == CMD_STOP || cmd == CMD_ARM || cmd == CMD_HELLO) {
            "Unsupported command: $cmd"
        }
        val seq = sequence
        sequence = (sequence + 1) and 0xFF

        val f = ByteArray(FRAME_SIZE)
        f[0] = 0xAA.toByte()
        f[1] = 0x55
        f[2] = cmd.toByte()
        f[3] = seq.toByte()
        f[4] = x.coerceIn(-100, 100).toByte()
        f[5] = y.coerceIn(-100, 100).toByte()
        f[6] = button.coerceIn(0, 255).toByte()
        f[7] = checksum(f).toByte()
        return f
    }

    fun checksum(frame: ByteArray): Int {
        require(frame.size >= FRAME_SIZE) { "A complete frame is required" }
        var check = 0
        for (i in 2..6) check = check xor (frame[i].toInt() and 0xFF)
        return check
    }

    /** 仅检查长度、帧头和校验，不代表 CMD 或坐标已经通过固件端合法性检查。 */
    fun hasValidHeaderAndChecksum(frame: ByteArray): Boolean =
        frame.size == FRAME_SIZE &&
            (frame[0].toInt() and 0xFF) == 0xAA &&
            (frame[1].toInt() and 0xFF) == 0x55 &&
            checksum(frame) == (frame[7].toInt() and 0xFF)

    @Synchronized
    fun resetSequence() {
        sequence = 0
    }

    fun hex(data: ByteArray): String = data.joinToString(" ") {
        "%02X".format(it.toInt() and 0xFF)
    }
}
