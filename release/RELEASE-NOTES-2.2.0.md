## 2.2.0

实测：XOS/AWDL 冷启动 7.3 秒；mDNS 应答 53ms，/Discover 0.7s。慢在无线电启动。

改动：
- 发送页关闭后 warm 保持：send mode 下拦截 AirDropShareBridge stopDiscover/releaseDiscoverAuthorization，保留 xos0/RawMdnsBrowser/mDNS；第二次/第三次搜索复用热无线电。
- 页面 send mode 只广播给主进程 receiver；Settings.Global 兜底。
- mDNS refresh 延长到 180s。
- 关磁贴重置 send mode、force-stop MiShare、恢复 Wi-Fi。

实测：关闭页面后 ex=1/xos0 保留；再次打开页面 0.5s 到位，0.4s 重新获取发现授权，不再重新等 7s XOS。

完整记录见 CHANGELOG.md。
