## 2.0.3

改动：
- 分享面板只保留「与iPhone设备互传」；MiShare 自带「与Apple设备互传」入口保持禁用，Hook 阻止它重新启用；从我们的入口投送时临时启用 trampoline，发送页打开后立即再禁用。
- 增加 IntentResolver 侧过滤兜底（需要 LSPosed 作用域包含「系统分享」才生效）。
- mDNS 增加外部 rx 包日志（只记录非本机包），便于判断 iPhone 是否在广播/应答。

实测：
- 截图确认分享面板只剩「与iPhone设备互传」，MiShare 的「与Apple设备互传」不再显示。
- 组件状态确认 AirDropShareTrampolineActivity 处于 disabledComponents。
- 从「与iPhone设备互传」进入能打开 AirDropShareDialogActivity；返回键仍能正常关闭。
- 检查近期日志：没有成功发现 Apple 记录；`clearDiscoveredPeers: cleared 0`、`fanout=0`；接收页测试时 68 个 rx 包全部是本机回环，没有外部 Apple mDNS 包。唯一历史记录是缓存地址 `fe80::34ec:6fff:feee:5750`。

完整记录见 CHANGELOG.md。
