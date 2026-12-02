# 四轮蓝牙差速小车 · Android 遥控 APP

基于经典蓝牙 SPP 的四轮差速小车手机遥控器，配合 **STM32F103C8T6 + HC-05 + 两片 TB6612** 的《四轮蓝牙差速小车项目方案书 V0.6》使用。

- 基础项目：BlueDeck - Custom Bluetooth Remote（MIT 许可，见 [LICENSE](LICENSE)）
- 本仓库在其 SPP 连接能力上改造为小车专用摇杆遥控 + V0.6 控制协议 + 车端遥测显示

## 功能

| 功能 | 说明 |
|---|---|
| 经典蓝牙 SPP | HC-05 / HC-06，只列出系统已配对设备，不扫描 BLE |
| 摇杆控制 | 上为 Y 正、右为 X 正，范围 -100～+100，10% 死区，松手回零 |
| 使能 / 停止 | ARM 后才能控制；STOP 后锁定，必须重新 ARM |
| 周期发送 | ARM 后每 50ms 发送一帧最新坐标 |
| 安全保护 | 锁屏、退出、断线都会撤销使能；固件端 500ms 超时作为最后保护 |
| 最近 20 帧 | 记录并显示最近 20 条入队帧，便于联调（v1.1） |
| 低速模式 | 发送前坐标 ×50%，无需固件配合（v1.1） |
| 车端遥测 | 握手、状态、固件版本、电池电压、错误码显示（v1.1，需固件实现回传） |

## 版本

| 版本 | versionCode | 说明 |
|---|---|---|
| v1.0-car | 2 | 原始基线（BlueDeck 改造版） |
| v1.1 | 3 | 新增 20 帧历史、低速模式、握手与遥测显示 |

## 下载与安装

- **APK**：[apk/bluetooth-car-v1.1.apk](apk/bluetooth-car-v1.1.apk)
- 系统要求：Android 7.0（API 24）及以上
- debug 签名，仅用于内部测试，需允许“未知来源”安装
- 安装前在系统蓝牙设置中配对 HC-05（PIN 通常 `1234` 或 `0000`）

## 使用步骤

1. 打开 APP，允许“附近的设备”权限；
2. 点“连接 HC-05”，选择已配对的模块，状态显示 `Connected (SPP)`；
3. 确认摇杆回中（X=0, Y=0），点“使能 ARM”；
4. 拖动摇杆控制，松手回零；
5. 需要停车点“停止 STOP”，再次运行必须重新 ARM；
6. 锁屏、退出或断开蓝牙时 APP 会自动撤销使能，固件应在 500ms 内超时停车。

## 通信协议

### APP → STM32：8 字节控制帧（V0.6）

```text
AA 55 CMD SEQ X Y BUTTON CHECK
```

| 字节 | 含义 |
|---|---|
| 0-1 | 固定帧头 `AA 55` |
| 2 | 命令：`01` 摇杆、`02` 停止、`03` 使能、`05` 握手（HELLO） |
| 3 | 序列号，每帧 +1，`FF` 后回 `00` |
| 4 | X，有符号字节，-100～100 |
| 5 | Y，有符号字节，-100～100 |
| 6 | BUTTON，本版固定 0 |
| 7 | 校验：字节 2～6 逐字节异或 |

示例：

- ARM（SEQ=0）：`AA 55 03 00 00 00 00 03`
- 摇杆 X=0、Y=100（SEQ=1）：`AA 55 01 01 00 64 00 64`
- 停止：`AA 55 02 ...`

负数使用补码，例如 -100 在线上是 `0x9C`；STM32 端按 `int8_t` 解析 X/Y。

### STM32 → APP：10 字节遥测帧（V0.7 草案）

```text
AA 55 81 SEQ STATE ERR VER VOLT_H VOLT_L CHECK
```

| 字节 | 含义 |
|---|---|
| 0-1 | 固定帧头 `AA 55` |
| 2 | 固定 `81`（遥测） |
| 3 | SEQ，每帧 +1，`FF` 后回 `00` |
| 4 | STATE：0 未使能 / 1 运行中 / 2 已停止锁定 / 3 超时保护 / 4 故障 |
| 5 | ERR：bit0 过流、bit1 欠压、bit2 串口错误、bit3 非法帧超限 |
| 6 | VER：高 4 位主版本、低 4 位次版本（`0x06` 表示 V0.6） |
| 7-8 | 电池电压 ×100，大端（`1200` = 12.00V），0 表示未检测 |
| 9 | 校验：字节 2～8 逐字节异或 |

握手与发送约定：

- APP 连接成功后自动发送一帧 `CMD_HELLO(0x05)`：`AA 55 05 SEQ 00 00 00 CHECK`；
- 固件收到 HELLO 后立即回一帧遥测帧，即完成握手；
- 建议固件每 100ms 主动发送一帧遥测（9600 波特下占用很低）；
- APP 超过 1 秒收不到合法遥测帧就显示“等待固件”，**不影响正常控车**。

## 构建

要求：JDK 17、Android SDK 34、Gradle 8.9（wrapper 已固定）。

```bash
# Windows
gradlew.bat testDebugUnitTest assembleDebug

# macOS / Linux
./gradlew testDebugUnitTest assembleDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`

说明：

- 国内网络已在 `settings.gradle.kts` 配置阿里云镜像，Gradle wrapper 使用腾讯镜像；
- Android Studio 打开工程后，把 **Gradle JDK** 选为 JDK 17
  （Settings → Build, Execution, Deployment → Build Tools → Gradle）；
- 首次构建需要能访问 Maven 仓库，SDK 34 需在 SDK Manager 中安装。

## 测试

```bash
gradlew.bat testDebugUnitTest
```

共 23 个单元测试：

- `ProtocolTest`：8 字节帧、补码、序号、异或校验（7 个）
- `OutboundQueueTest`：摇杆合并、STOP/ARM 顺序、并发计数（8 个）
- `TelemetryTest`：遥测解析、校验失败、噪声重同步、半包/粘包（8 个）

## 目录结构

```text
app/src/main/java/com/example/btremote/
├─ MainActivity.kt     界面、权限、生命周期
├─ JoystickView.kt     摇杆绘制与坐标计算
├─ CarController.kt    ARM/STOP、50ms 发送、遥测状态
├─ Protocol.kt         8 字节控制帧
├─ Telemetry.kt        10 字节遥测帧解析
├─ OutboundQueue.kt    摇杆合并与控制帧顺序
├─ Bt.kt               SPP 连接、后台写出
├─ Dialogs.kt          已配对设备选择
└─ Store.kt            连接配置
```

## 固件配合要求

1. USART3：PB10 TX、PB11 RX，9600 8N1，与 HC-05 透传参数一致；
2. 只接受帧头、命令、范围和校验全部正确的帧；
3. ARM 进入运行，STOP 停车并锁定，普通摇杆帧不能解除锁定；
4. 运行中约 500ms 没有合法帧必须停车；
5. 遥测按上表发送；电池电压需要硬件分压 + ADC，过流/欠压保护由固件执行。

## 安全提醒

- 首次测试必须架空四个车轮，确认 VM 电压和电机方向；
- 急停只撤销电驱动力，车辆仍可能因惯性继续运动；
- 不要在人员密集、桌边或易坠落区域高速测试。

## 许可证

MIT，见 [LICENSE](LICENSE)。基于 BlueDeck - Custom Bluetooth Remote 改造。
