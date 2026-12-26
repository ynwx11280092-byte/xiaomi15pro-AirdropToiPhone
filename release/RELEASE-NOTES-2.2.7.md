## 2.2.7

- 热复用实测 0.17s/0.43s/0.20s；稳定性 91s（refresh 77）。
- 冷启动 /Discover LINK_ERROR/CONNECT_FAILED 已定位，增加 1.5s XOS settle；期间仍直接回问 iPhone 查询。
- 修复 onPause/onStop protected 方法 hook 失败；切后台/按 Home 后查询立即停止（q 冻结）。
- 修复诊断模式热循环。iPhone 需保持亮屏 + 隔空投送面板停留（选完所有人后重新打开面板）。

完整记录见 CHANGELOG.md。
