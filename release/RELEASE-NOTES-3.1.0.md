## 3.1.0

复刻“先接收预热、再发送”的必中路径：
- 冷启动分享：自动拉起接收前台服务 → XOS/AirDropReceive + 广告 → 等 iPhone 查询 → 切发送页
- 热复用/缓存命中跳过预热，保持 0.2 秒级
- 实测 00:18：页面→Peer discovered 2.29s，首次 /Discover 即成功，refresh #10 不掉

完整记录见 CHANGELOG.md。
