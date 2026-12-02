package com.example.btremote

/**
 * 纯 Kotlin 出站队列：所有状态由同一把 monitor 保护，pending 计数精确，
 * 可直接在 JVM 单元测试中验证 STOP/ARM 顺序语义。
 *
 * 规则：
 * - 摇杆帧只保留最新一帧（coalesce），永远不会挤掉控制帧；
 * - STOP 清除未发出的摇杆和 ARM，且 STOP 不会被后续 ARM 删除；
 * - ARM 只清除未发出的摇杆和重复 ARM，必须排在此前 STOP 之后写出；
 * - pending 同时统计“排队中”和“已取出未 complete”的包，用于有界刷新。
 */
class OutboundQueue(private val capacity: Int = 8) {
    enum class Kind { JOYSTICK, CONTROL }

    data class Packet(val data: ByteArray, val generation: Int, val kind: Kind)

    private val monitor = Any()
    private val packets = ArrayDeque<Packet>()
    private var pendingCount = 0

    val isIdle: Boolean
        get() = synchronized(monitor) { pendingCount == 0 }

    /** 供 writer 线程取出下一帧；为空返回 null，由调用方短暂休眠后重试。 */
    fun poll(): Packet? = synchronized(monitor) { packets.removeFirstOrNull() }

    fun complete(@Suppress("UNUSED_PARAMETER") packet: Packet) {
        synchronized(monitor) {
            if (pendingCount > 0) pendingCount--
        }
    }

    fun clear() {
        synchronized(monitor) {
            packets.clear()
            pendingCount = 0
        }
    }

    /** 高频摇杆：合并尚未发送的旧摇杆帧，只保留最新坐标；控制帧永不被淘汰。 */
    fun enqueueJoystick(data: ByteArray, generation: Int) {
        if (data.isEmpty()) return
        synchronized(monitor) {
            removeLocked { it.kind == Kind.JOYSTICK }
            if (packets.size < capacity) {
                packets.addLast(Packet(data.copyOf(), generation, Kind.JOYSTICK))
                pendingCount++
            }
            // 队列满时丢弃本次普通坐标：下一个 50ms 周期会带来更新的值。
        }
    }

    /** ARM/STOP 控制屏障：STOP 永远先于后续 ARM 写出，且不会被 ARM 删除。 */
    fun enqueueControl(data: ByteArray, generation: Int) {
        require(data.size >= 3) { "A control frame is required" }
        val command = data[2].toInt() and 0xFF
        val packet = Packet(data.copyOf(), generation, Kind.CONTROL)

        synchronized(monitor) {
            if (command == CarProtocol.CMD_STOP) {
                // STOP 淘汰旧摇杆和未发出的 ARM，但保留（至多一个）待发 STOP。
                removeLocked {
                    it.kind == Kind.JOYSTICK ||
                        (it.kind == Kind.CONTROL && commandOf(it) == CarProtocol.CMD_ARM)
                }
                val stopPending = packets.any {
                    it.kind == Kind.CONTROL && commandOf(it) == CarProtocol.CMD_STOP
                }
                if (!stopPending) {
                    packets.addLast(packet)
                    pendingCount++
                }
            } else {
                // ARM 只淘汰旧摇杆和重复 ARM；已有 STOP 保留在前，ARM 排在其后。
                removeLocked {
                    it.kind == Kind.JOYSTICK ||
                        (it.kind == Kind.CONTROL && commandOf(it) == CarProtocol.CMD_ARM)
                }
                packets.addLast(packet)
                pendingCount++
            }
        }
    }

    private fun commandOf(packet: Packet): Int = packet.data[2].toInt() and 0xFF

    private fun removeLocked(predicate: (Packet) -> Boolean) {
        val before = packets.size
        packets.removeAll(predicate)
        pendingCount -= before - packets.size
    }
}
