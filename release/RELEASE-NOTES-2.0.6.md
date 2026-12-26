## 2.0.6

判断：搜索不稳定主要卡在 mDNS。发送模式没有 BLE 扫描，只有 AirDropBleAdvertiser + RawMdnsBrowser + 我们的探测；日志全部 fanout=0、clearDiscoveredPeers 0，没有外部 Apple mDNS 包，只有缓存 34ec。

优化：
- 最近对端列表（最多 6 个、15 分钟过期、持久化），对每个对端发 QU 单播。
- 组播查询 80/200/400/800ms 阶梯，降低高频重复查询被 iPhone 限流的风险。
- TTL/HOPS=255；外部 rx 诊断日志。

概率闪退：
- 拦截 MiShare DisableManager 在发送页期间的禁用，只允许自身收尾禁用。
- 入口启动改为 100ms 重试，降低组件启用竞态。
- file:// 分享走 root 兜底，避免 FileUriExposedException。

完整记录见 CHANGELOG.md。
