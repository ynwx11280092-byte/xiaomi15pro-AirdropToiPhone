## 3.0.0

发现子系统重构：
- mDNS 全量记录 + 成功缓存（MiShare 外部 files 目录，adb 可拉取）
- 原生 /Discover 成功/失败钩子；缓存重放、失败拉黑、自动新查询 burst、成功后恢复 refresh
- 修复非 AirDrop 包污染、goodbye、peer 前导 '/' 阻塞、成功时序、onPause 等

实测：缓存重放 0.26s 发现；失败恢复 attempt 2；refresh #20 不掉；热复用 0.17/0.43/0.20s。

完整记录见 CHANGELOG.md。
