package com.example.btremote

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** HC-05 使用经典蓝牙 SPP，只显示 Android 系统中已经配对的设备。 */
@SuppressLint("MissingPermission")
@Composable
fun DevicePicker(controller: CarController, onClose: () -> Unit) {
    val devices = remember { controller.bondedDevices().sortedBy { it.name ?: it.address } }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("选择已配对的 HC-05") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    "请先在 Android 蓝牙设置中配对模块，常见密码为 1234 或 0000。此页面不连接 BLE 设备。",
                    style = MaterialTheme.typography.bodySmall,
                )
                HorizontalDivider()
                if (devices.isEmpty()) {
                    Text("没有发现已配对设备，或未授予“附近的设备”权限。", color = Color(0xFFFCD34D))
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(devices, key = { it.address }) { device ->
                            TextButton(
                                onClick = {
                                    controller.connect(device)
                                    onClose()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("${device.name ?: "未命名设备"}\n${device.address}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("关闭") } },
        dismissButton = {
            TextButton({
                controller.disconnect()
                onClose()
            }) { Text("断开连接") }
        },
    )
}
