package com.example.btremote

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private lateinit var controller: CarController
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.any { !it } && ::controller.isInitialized) {
            controller.onPermissionsDenied()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = CarController(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF60A5FA),
                    background = Color(0xFF0B1220),
                    surface = Color(0xFF111C2E),
                ),
            ) {
                Surface(color = Color(0xFF0B1220)) {
                    CarRemoteScreen(controller)
                }
            }
        }

        val permissions = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        permissionLauncher.launch(permissions)
    }

    override fun onPause() {
        super.onPause()
        if (::controller.isInitialized) controller.onAppBackground()
    }

    override fun onDestroy() {
        if (::controller.isInitialized) controller.close()
        super.onDestroy()
    }
}

@Composable
fun CarRemoteScreen(controller: CarController) {
    var showDevices by remember { mutableStateOf(false) }
    val stateColor = when {
        controller.armed -> Color(0xFF22C55E)
        controller.connected -> Color(0xFF60A5FA)
        controller.status.startsWith("Connecting") -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "四轮差速小车",
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            androidx.compose.foundation.layout.Box(
                Modifier.size(10.dp).clip(CircleShape).background(stateColor),
            )
            Text(
                controller.status,
                Modifier.weight(1f),
                color = Color(0xFFCBD5E1),
                maxLines = 1,
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton({ showDevices = true }) {
                Text(if (controller.connected) "设备 / 断开" else "连接 HC-05")
            }
        }

        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                Modifier.weight(1.35f).fillMaxHeight(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF111C2E)),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(
                    Modifier.fillMaxSize().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    JoystickView(
                        x = controller.x,
                        y = controller.y,
                        onChange = controller::updateJoystick,
                        onRelease = controller::releaseJoystick,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    Text(
                        "X = ${controller.x}    Y = ${controller.y}    （上正 / 右正）",
                        color = Color(0xFFBFDBFE),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                    )
                    Text(
                        "松手回零 · 10% 死区 · 坐标限幅 ±100",
                        color = Color(0xFF94A3B8),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (controller.armed) Color(0xFF123524) else Color(0xFF1E293B),
                    ),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(
                            if (controller.armed) "本地已使能 · 控制帧发送中" else "本地未使能 · 等待 ARM",
                            color = if (controller.armed) Color(0xFF86EFAC) else Color(0xFFFCD34D),
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (controller.armed) "20Hz 周期发送最新摇杆坐标" else "ARM 前请架空车轮并确认接线",
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Button(
                    onClick = controller::arm,
                    enabled = controller.connected && !controller.armed && controller.x == 0 && controller.y == 0,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF15803D),
                        disabledContainerColor = Color(0xFF334155),
                    ),
                ) { Text("使能 ARM", fontWeight = FontWeight.Bold) }
				OutlinedButton(
				    onClick = controller::toggleLowSpeed,
				    modifier = Modifier.fillMaxWidth(),
				) {
				    Text(if (controller.lowSpeed) "低速模式：开（50%）" else "低速模式：关（100%）")
				}

                Button(
                    onClick = controller::stop,
                    modifier = Modifier.fillMaxWidth().height(62.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("停止 STOP", fontSize = 20.sp, fontWeight = FontWeight.Bold) }

                Text(
                    controller.notice,
                    color = Color(0xFFE2E8F0),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111C2E))) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (controller.telemetryFresh) "车端回传 · 已握手" else "车端回传 · 等待固件",
                            color = if (controller.telemetryFresh) Color(0xFF86EFAC) else Color(0xFFFCD34D),
                            fontWeight = FontWeight.Bold,
                        )
                        val telemetry = controller.telemetry
                        val fresh = controller.telemetryFresh
                        Text(
                            "固件：${if (fresh) telemetry?.versionText ?: "—" else "—"}   状态：${if (fresh) telemetry?.stateText ?: "—" else "—"}",
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "电池：${if (fresh) telemetry?.batteryText ?: "—" else "—"}   错误：${if (fresh) telemetry?.errorText ?: "—" else "—"}",
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            if (fresh) "回传正常（约 10Hz）" else "未收到合法回传帧；固件需实现 10 字节回传协议",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111C2E))) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Text("最近入队（最多 20 条）  |  累计 ${controller.txCount} 帧", color = Color(0xFF93C5FD))
						Text(
						    controller.txHistory.joinToString("\n"),
						    color = Color(0xFFBFDBFE),
						    fontFamily = FontFamily.Monospace,
						    style = MaterialTheme.typography.bodySmall,
						)
                        Text("接收：${controller.lastRx}", color = Color(0xFF86EFAC), maxLines = 2)
                    }
                }

                Text(
                    "使用顺序：系统设置配对 HC-05 → App 连接 → 摇杆回中 → 使能 → 操控。\n" +
                        "停止、退出或锁屏都会撤销使能；STM32 端必须启用 500ms 合法帧超时停车。",
                    color = Color(0xFF94A3B8),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    if (showDevices) DevicePicker(controller) { showDevices = false }
}
