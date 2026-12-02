# Changelog

## 1.0-car（四轮蓝牙差速小车 V0.6 改造版）
- 主界面改为专用摇杆、ARM、STOP 和连接状态页面，不再提供自由布局编辑器。
- 固定发送 `AA 55 CMD SEQ X Y BUTTON CHECK` 八字节协议，不再使用文本命令或 `hex:` 手工输入。
- ARM 后 50ms 周期发送；松手回零；STOP、断连、后台和退出撤销本地使能。
- 新增有界摇杆合并队列、STOP/ARM 顺序屏障、连接代次过滤和最终线程释放。
- 新增协议与出站队列 JVM 单元测试，CI 构建前执行测试。

## 上游 BlueDeck 历史：1.0.0
- BLE and Classic Bluetooth serial (SPP) connections
- Free-form layout editor: move, resize, add, copy, delete controls
- Control types: Hold, Toggle, Slider, Joystick
- Custom commands with `{v}`, `{x}`, `{y}`, `{a}`, `{m}` placeholders and `hex:` raw bytes
- Per-control colour, text size and corner radius
- Joystick dead zone and invert X/Y
- Settings: line ending, prefix/suffix, UUIDs, write type, packet size, auto-reconnect, heartbeat, send rate, orientation, grid snap
- Monitor with TX/RX log and manual send
- Layout copy/paste backup
- App icon and dark theme
