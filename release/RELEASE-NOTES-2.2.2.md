## 2.2.2

- 实测 23:01:24 iPhone 应答：Peer found 5ms、Peer discovered 466ms；重放 77 次，稳 91 秒不 eviction。
- 失败日志：iPhone 查询 `_airdrop._tcp.local` 但 0 应答；iPhone 看到小米 ≠ iPhone 接收侧为所有人。
- 修复 XOS 重绑后 socket 绑旧网络（14 次 Network unreachable）。
- 查询只在发送页打开时发；退避 300ms→8s；收到 iPhone 查询 2~6ms 直接单播 QU；页面关闭/接收页查询归零。
- 新增 probe 诊断开关。

完整记录见 CHANGELOG.md。
