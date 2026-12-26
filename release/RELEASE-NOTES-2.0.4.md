## 2.0.4

修复：
- 点「与iPhone设备互传」后闪退：2.0.3 在发送页 onResume 时就禁用 MiShare trampoline，MiShare 检测到入口不可用立即关页。
- 改为发送页打开期间保持 trampoline 启用，并拦截 MiShare 的禁用；只有页面销毁后才禁用，分享面板仍只剩「与iPhone设备互传」。

实测：
- 2.0.4 从入口进入后，连续 5.6 秒轮询均为 AirDropShareDialogActivity，页面保持打开。
- 分享面板截图只显示「与iPhone设备互传」一个 AirDrop 入口。

完整记录见 CHANGELOG.md。
