## 2.1.0

实测定位：
- 失败那次：点击入口 root pm enable 杀 MiShare 进程；新 UI 进程 0.5 秒后被 SIGTERM，discovery 回调死亡；页面开 23 秒但 0 次 mDNS 探测。
- 成功那次：discovery 启动后 466ms 收到 iPhone mDNS 应答，1.1 秒完成 /Discover；9.5 秒无刷新后被 MiShare 踢掉。

优化：
- trampoline 常开 + IntentResolver 过滤重复入口：点击不再切换组件/杀 MiShare；页面 0.7 秒内打开。
- mDNS 缓存最后一次应答，每 1.2 秒重放，最多 30 秒，防止 9.5 秒静默 eviction。
- 单主进程 mDNS、QM 组播、多对端 QU、外部 rx 诊断保留。

完整记录见 CHANGELOG.md。
