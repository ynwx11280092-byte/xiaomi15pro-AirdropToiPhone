## 2.0.5

修复：
- 点「与iPhone设备互传」后闪退：发送页打开期间保持 MiShare trampoline 启用，拦截 MiShare 的禁用，页面销毁后再隐藏。
- Android 17 上 `pm disable-user` 被系统拒绝（invalid state 3），导致隐藏入口/重启后隐藏没生效；改用 `pm disable`（state 2）。
- 投送启动写 `haotian_share_launch` 时间戳，Hook 只在窗口内放行；开机、APK 更新、关磁贴、TileOffActivity 都会重新隐藏 MiShare 自带入口。

实测：
- 2.0.4/2.0.5 从入口进入后，连续 5.6 秒轮询发送页保持在前台，不再秒退。
- `pm disable` 实测输出 `new state: disabled`，组件进入 disabledComponents。
- 分享面板截图只剩「与iPhone设备互传」。

完整记录见 CHANGELOG.md。
