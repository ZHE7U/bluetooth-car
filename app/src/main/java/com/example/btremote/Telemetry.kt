package com.example.btremote

import java.util.Locale

/**
 * STM32 → APP 回传帧（V0.7 草案）：
 * AA 55 81 SEQ STATE ERR VER VOLT_H VOLT_L CHECK
 * CHECK = 第 3～9 字节（索引 2..8）逐字节异或。
 */
data class Telemetry(
    val sequence: Int,
    val state: Int,
    val errorFlags: Int,
    val versionMajor: Int,
    val versionMinor: Int,
    /** 电池电压 ×100，例如 1200 表示 12.00V；0 表示未检测。 */
    val batteryVoltageX100: Int,
) {
    val versionText: String
        get() = "$versionMajor.$versionMinor"

    val stateText: String
        get() = when (state) {
            STATE_IDLE -> "未使能"
            STATE_RUNNING -> "运行中"
            STATE_STOPPED -> "已停止锁定"
            STATE_TIMEOUT -> "超时保护"
            STATE_FAULT -> "故障"
            else -> "未知($state)"
        }

    val errorText: String
        get() {
            if (errorFlags == 0) return "无"
            val parts = mutableListOf<String>()
            if (errorFlags and ERR_OVERCURRENT != 0) parts.add("过流")
            if (errorFlags and ERR_UNDERVOLTAGE != 0) parts.add("欠压")
            if (errorFlags and ERR_UART != 0) parts.add("串口错误")
            if (errorFlags and ERR_INVALID_FRAME != 0) parts.add("非法帧超限")
            val known = ERR_OVERCURRENT or ERR_UNDERVOLTAGE or ERR_UART or ERR_INVALID_FRAME
            val other = errorFlags and 0xFF and known.inv()
            if (other != 0) parts.add(String.format(Locale.US, "其他(0x%02X)", other))
            return parts.joinToString(" / ")
        }

    val batteryText: String
        get() = if (batteryVoltageX100 == 0) {
            "未检测"
        } else {
            String.format(Locale.US, "%.2f V", batteryVoltageX100 / 100.0)
        }

    companion object {
        const val FRAME_SIZE = 10
        const val CMD_TELEMETRY = 0x81
        const val STATE_IDLE = 0
        const val STATE_RUNNING = 1
        const val STATE_STOPPED = 2
        const val STATE_TIMEOUT = 3
        const val STATE_FAULT = 4
        const val ERR_OVERCURRENT = 0x01
        const val ERR_UNDERVOLTAGE = 0x02
        const val ERR_UART = 0x04
        const val ERR_INVALID_FRAME = 0x08
    }
}

/**
 * 字节流解析器：滑窗寻找帧头 AA 55 81，凑满 10 字节后校验异或。
 * 校验失败只丢 1 字节重新找帧头，可处理噪声、半包和粘包。
 */
class TelemetryParser {
    private val window = ArrayDeque<Byte>(Telemetry.FRAME_SIZE)

    fun feed(data: ByteArray): List<Telemetry> {
        val frames = ArrayList<Telemetry>()
        for (byte in data) {
            window.addLast(byte)
            while (window.size >= Telemetry.FRAME_SIZE) {
                if (!hasHeader()) {
                    window.removeFirst()
                    continue
                }
                val frame = ByteArray(Telemetry.FRAME_SIZE) { window[it] }
                if (checksum(frame) == (frame[Telemetry.FRAME_SIZE - 1].toInt() and 0xFF)) {
                    frames.add(parse(frame))
                    repeat(Telemetry.FRAME_SIZE) { window.removeFirst() }
                } else {
                    window.removeFirst()
                }
            }
        }
        return frames
    }

    fun reset() {
        window.clear()
    }

    private fun hasHeader(): Boolean =
        (window[0].toInt() and 0xFF) == 0xAA &&
            (window[1].toInt() and 0xFF) == 0x55 &&
            (window[2].toInt() and 0xFF) == Telemetry.CMD_TELEMETRY

    private fun checksum(frame: ByteArray): Int {
        var check = 0
        for (i in 2..8) check = check xor (frame[i].toInt() and 0xFF)
        return check
    }

    private fun parse(frame: ByteArray): Telemetry {
        val version = frame[6].toInt() and 0xFF
        val voltage = ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
        return Telemetry(
            sequence = frame[3].toInt() and 0xFF,
            state = frame[4].toInt() and 0xFF,
            errorFlags = frame[5].toInt() and 0xFF,
            versionMajor = version shr 4,
            versionMinor = version and 0x0F,
            batteryVoltageX100 = voltage,
        )
    }
}
