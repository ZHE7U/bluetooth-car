package com.example.btremote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.io.OutputStream
import java.util.UUID

/**
 * 小车专用 Classic SPP 层。
 * - 临时断开 disconnect() 与最终销毁 destroy() 分离；
 * - 摇杆只保留最新待发帧，STOP/ARM 顺序由 OutboundQueue 保证；
 * - 连接代次避免旧数据写入新连接，迟到回调携带同一代次供上层过滤。
 */
@SuppressLint("MissingPermission")
class Bt(
    context: Context,
    private val cfg: Cfg,
    private val onState: (String, Int) -> Unit,
    private val onRx: (ByteArray, Int) -> Unit,
) {
    private val adapter: BluetoothAdapter =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val lock = Any()
    private val queue = OutboundQueue(capacity = 8)
    private val sppUuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val lifecycle = Any()

    @Volatile private var generation = 0
    @Volatile private var running = true
    @Volatile private var accepting = true
    @Volatile private var wanted = false
    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private var ioThread: Thread? = null

    private val writer = Thread {
        try {
            while (running) {
                val packet = queue.poll()
                if (packet != null) {
                    try {
                        if (running) writePacket(packet)
                    } finally {
                        queue.complete(packet)
                    }
                } else {
                    // 空闲时轻量轮询；destroy() 的 interrupt 会立刻唤醒这里退出。
                    Thread.sleep(5)
                }
            }
        } catch (_: InterruptedException) {
            // destroy() 通过中断唤醒，线程在这里正常退出。
        }
    }.apply {
        isDaemon = true
        name = "car-spp-writer"
        start()
    }

    fun bonded(): List<BluetoothDevice> = try {
        adapter.bondedDevices.toList()
    } catch (_: Exception) {
        emptyList()
    }

    /** 返回本次连接代次；回调也携带同一代次，供 UI 丢弃过期事件。destroy 之后拒绝新连接。 */
    fun connect(device: BluetoothDevice): Int {
        val g = synchronized(lifecycle) {
            require(running) { "Bt is destroyed; create a new instance to reconnect." }
            synchronized(lock) {
                generation++
                wanted = true
                closeSessionLocked()
                queue.clear()
            }
            generation
        }
        cfg.set("lastAddr", device.address)
        onState("Connecting…", g)

        val thread = Thread { connectAndRead(device, g) }
        synchronized(lifecycle) {
            if (!running) {
                thread.interrupt()
                return -1
            }
            ioThread = thread
        }
        thread.name = "car-spp-connection"
        thread.start()
        return g
    }

    /** 先给已入队控制帧最多 100ms 的写出机会，再断开；writer 保留供下次连接。 */
    fun disconnect(): Int {
        flushPending(100)
        val g = synchronized(lock) {
            generation++
            wanted = false
            closeSessionLocked()
            queue.clear()
            generation
        }
        onState("Not connected", g)
        return g
    }

    /** Activity 最终销毁：有界刷新后关闭 socket，并结束 writer/IO 线程，释放 Context。 */
    fun destroy() {
        synchronized(lifecycle) {
            accepting = false
            running = false
        }
        flushPending(100)

        val io = synchronized(lifecycle) {
            synchronized(lock) {
                generation++
                wanted = false
                closeSessionLocked()
                queue.clear()
            }
            ioThread
        }
        writer.interrupt()
        io?.interrupt()
        if (writer !== Thread.currentThread()) writer.join(300)
        if (io != null && io !== Thread.currentThread()) io.join(300)
    }

    fun sendLatest(data: ByteArray) {
        synchronized(lifecycle) {
            if (!running || !accepting) return
            queue.enqueueJoystick(data, generation)
        }
    }

    fun sendControl(data: ByteArray) {
        synchronized(lifecycle) {
            if (!running || !accepting) return
            queue.enqueueControl(data, generation)
        }
    }

    private fun connectAndRead(device: BluetoothDevice, g: Int) {
        var established = false
        var current: BluetoothSocket? = null
        try {
            val created = device.createRfcommSocketToServiceRecord(sppUuid)
            current = created
            synchronized(lock) {
                if (generation != g || !wanted) {
                    closeQuietly(created)
                    return
                }
                socket = created // 提前发布，disconnect 才能关闭阻塞中的 connect()。
            }

            // 用户仅拒绝 SCAN 权限时，仍允许连接已经配对的 SPP 设备。
            try {
                adapter.cancelDiscovery()
            } catch (_: Exception) {
            }
            created.connect()
            val connectedOutput = created.outputStream
            synchronized(lock) {
                if (generation != g || !wanted) {
                    closeQuietly(created)
                    return
                }
                output = connectedOutput
                established = true
            }

            onState("Connected (SPP): ${device.name}", g)
            val input = created.inputStream
            val buffer = ByteArray(512)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                onRx(buffer.copyOf(count), g)
            }
            lost(g, "Disconnected")
        } catch (e: Exception) {
            closeQuietly(current)
            lost(g, if (established) "Disconnected" else "Failed: ${e.message}")
        }
    }

    private fun writePacket(packet: OutboundQueue.Packet) {
        val currentOut = synchronized(lock) {
            if (packet.generation != generation || !wanted) null else output
        } ?: return

        try {
            // disconnect 会关闭这个旧流；即使发生竞态，也不会改写到新 socket。
            currentOut.write(packet.data)
            currentOut.flush()
        } catch (e: Exception) {
            lost(packet.generation, "Send error: ${e.message}")
        }
    }

    private fun lost(g: Int, message: String) {
        val notify = synchronized(lock) {
            if (generation != g) {
                false
            } else {
                generation++
                wanted = false
                closeSessionLocked()
                queue.clear()
                true
            }
        }
        if (notify) onState(message, g)
    }

    private fun flushPending(timeoutMs: Long) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (!queue.isIdle && System.nanoTime() < deadline) {
            try {
                Thread.sleep(5)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun closeSessionLocked() {
        val old = socket
        socket = null
        output = null
        closeQuietly(old)
    }

    private fun closeQuietly(target: BluetoothSocket?) {
        try {
            target?.close()
        } catch (_: Exception) {
        }
    }
}
