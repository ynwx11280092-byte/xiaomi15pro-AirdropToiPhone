## 3.2.0

修复进入“与iPhone互传”卡顿：
- app 读 xos0 被 SELinux 拒绝，热复用也白等 4.2s；改用 getprop/NetworkInterface 判断
- 预热改非阻塞：接收 FGS → 500ms → 发送页；首次 /Discover 仍成功
- 实测热复用入口 0.86s 发现；冷启动入口不再卡 4.5s

完整记录见 CHANGELOG.md。
