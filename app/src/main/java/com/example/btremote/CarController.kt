package com.example.btremote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 小车控制状态机。界面只读写这里的状态，不直接拼协议或操作 BluetoothSocket。 */
class CarController(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cfg = Cfg(context)
    private var btGeneration = 0

    var status by mutableStateOf("未连接")
        private set
    var connected by mutableStateOf(false)
        private set
    var armed by mutableStateOf(false)
        private set
    var x by mutableIntStateOf(0)
        private set
    var lowSpeed by mutableStateOf(false)
        private set
    var y by mutableIntStateOf(0)
        private set
    var txCount by mutableIntStateOf(0)
        private set
    var lastTx by mutableStateOf("尚未发送")
        private set
    val txHistory = mutableStateListOf<String>()
    var lastRx by mutableStateOf("暂无接收数据")
        private set
    var telemetry by mutableStateOf<Telemetry?>(null)
        private set
    var telemetryFresh by mutableStateOf(false)
        private set
    var notice by mutableStateOf("请先连接已配对的 HC-05，再点击“使能”。")
        private set

    private val telemetryParser = TelemetryParser()
    private var lastTelemetryAtMs = 0L

    private val bt = Bt(
        context,
        cfg,
        { state, eventGeneration ->
            mainHandler.post {
                if (eventGeneration == btGeneration) onBluetoothState(state)
            }
        },
        { data, eventGeneration ->
            mainHandler.post {
                if (eventGeneration == btGeneration) {
                    lastRx = CarProtocol.hex(data)
                    telemetryParser.feed(data).forEach { updateTelemetry(it) }
                }
            }
        },
    )

    init {
        // ARM 后始终以 20Hz 发送最新坐标；松手或 STOP 后本地立即清零并撤销使能。
        scope.launch {
            while (isActive) {
                delay(50)
                if (connected && armed) sendJoystick()
                // 回传断流超过 1 秒标记为“无回传”，避免界面一直停留在最后一次旧数据。
                if (telemetryFresh && System.currentTimeMillis() - lastTelemetryAtMs > 1000L) {
                    telemetryFresh = false
                }
            }
        }
    }

    fun bondedDevices(): List<BluetoothDevice> = bt.bonded()

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        clearControlState()
        clearTelemetry()
        notice = "正在连接 ${device.name ?: device.address}，连接后仍需手动使能。"
        btGeneration = bt.connect(device)
    }

    fun disconnect() {
        val shouldSendStop = connected
        clearControlState()
        clearTelemetry()
        if (shouldSendStop) sendCommand(CarProtocol.CMD_STOP)
        btGeneration = bt.disconnect()
        notice = "已断开，本地未使能；若 STOP 未能到达，固件必须在 500ms 左右超时停车。"
    }

    fun arm() {
        if (!connected) {
            notice = "尚未连接 HC-05，不能使能。"
            return
        }
        if (x != 0 || y != 0) {
            notice = "请先让摇杆回中，再点击使能。"
            return
        }
        armed = true
        sendCommand(CarProtocol.CMD_ARM)
        notice = "本地已使能：摇杆每 50ms 入队一次；STOP 后必须重新使能。"
    }

    fun toggleLowSpeed() {
        lowSpeed = !lowSpeed
    }

    fun stop() {
        val shouldSend = connected
        clearControlState()
        if (shouldSend) sendCommand(CarProtocol.CMD_STOP)
        notice = "已停止并锁定；重新运行需要摇杆回中后再次使能。"
    }

    fun updateJoystick(newX: Int, newY: Int) {
        x = newX.coerceIn(-100, 100)
        y = newY.coerceIn(-100, 100)
        if (!armed) notice = "摇杆已移动，但未使能，不会驱动电机。"
    }

    fun releaseJoystick() {
        x = 0
        y = 0
        // 周期帧之外立即补发一次零坐标，缩短松手后的等待时间。
        if (connected && armed) sendJoystick()
    }

    /** 锁屏、切换应用或退出页面时调用；STM32 的 500ms 超时作为第二层保护。 */
    fun onAppBackground() {
        stop()
    }

    fun close() {
        clearControlState()
        clearTelemetry()
        bt.destroy()
        scope.cancel()
    }

    fun onPermissionsDenied() {
        notice = "蓝牙权限未授予。请允许“附近的设备”；已配对 SPP 连接不强制要求扫描权限。"
    }

    private fun clearControlState() {
        armed = false
        x = 0
        y = 0
    }

    private fun clearTelemetry() {
        telemetry = null
        telemetryFresh = false
        lastTelemetryAtMs = 0L
        telemetryParser.reset()
    }

    private fun updateTelemetry(frame: Telemetry) {
        telemetry = frame
        lastTelemetryAtMs = System.currentTimeMillis()
        telemetryFresh = true
    }

    private fun onBluetoothState(state: String) {
        status = state
        val isConnected = state.startsWith("Connected")
        if (connected != isConnected) {
            connected = isConnected
            clearControlState()
            clearTelemetry()
            notice = if (isConnected) {
                // 连上后立刻发 HELLO 做握手；未实现该命令的老固件会直接忽略，不影响控制。
                sendCommand(CarProtocol.CMD_HELLO)
                "SPP 已连接，已发送握手；等待固件回传。确认车轮架空、摇杆回中后再使能。"
            } else {
                "连接已断开，本地已撤销使能；固件应在 500ms 左右超时停车。"
            }
        }
    }

    private fun sendJoystick() {
        val percent = if (lowSpeed) 50 else 100
        sendCommand(CarProtocol.CMD_JOYSTICK, x * percent / 100, y * percent / 100)
    }

    private fun sendCommand(cmd: Int, x: Int = 0, y: Int = 0) {
        val frame = CarProtocol.frame(cmd, x, y)
        if (cmd == CarProtocol.CMD_JOYSTICK) bt.sendLatest(frame) else bt.sendControl(frame)
        txCount += 1
        lastTx = CarProtocol.hex(frame)
        txHistory.add(0, CarProtocol.hex(frame))
        if (txHistory.size > 20) {
            txHistory.removeAt(txHistory.lastIndex)
        }
    }
}
