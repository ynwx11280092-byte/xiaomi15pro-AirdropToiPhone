# 历代更新说明（每版一份）

> 以前这些说明散在本地 `archive/legacy/`，还被 `.gitignore` 挡着，GitHub 上看不到；现在全部收进 `release/notes/`，每版一个文件，全部改成大白话，并把“先接收预热、再搜索”的原理写清楚了。

> 历史安装包每个约 11MB，体积大，没重复塞进 Git；下表的 SHA256 用来核对包。更新说明本身都在本目录。


## 快速入口

- 完整更新记录（人话版）：[CHANGELOG.md](../../CHANGELOG.md)
- 原理专题：[docs/receive-prewarm-principle.md](../../docs/receive-prewarm-principle.md)
- 当前版本组合包：[release/Xiaomi-iPhone_Airdrop-3.2.0-combined.zip](../Xiaomi-iPhone_Airdrop-3.2.0-combined.zip)

## 版本索引

| 版本 | 日期 | 一句话 | 更新说明 | 历史安装包 SHA256 |
|---|---|---|---|---|
| v1.0.0 | 2026-11-22 | 第一次跑通接收和发送 | [v1.0.0](v1.0.0.md) | — |
| v1.0.5 | 2026-11-23 | 合成一个组合 ZIP，版本不匹配有基础回退 | [v1.0.5](v1.0.5.md) | `68a472a40933ef6f`（`archive/legacy/haotian_airdrop-v1.0.5-backup-2026-11-23.zip`） |
| v1.55 | 2026-11-25 | 单色磁贴图标、压暗层/选择通知、HyperIsland 通知、双系统版本 | [v1.55](v1.55.md) | `1e63c257e0f87ea6`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.55-combined.zip`） |
| v1.8 | 2026-12-01 | OTA 自动重新校准，磁贴/接收页小毛病 | [v1.8](v1.8.md) | `078fdeb8115dc55c`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.8-combined.zip`） |
| v1.8.1 | 2026-12-02 | 磁贴跟页面走，30 秒空闲自动关，蓝牙耳机下保持发现速度 | [v1.8.1](v1.8.1.md) | `4772d98c0e1e582b`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.8.1-combined.zip`） |
| v1.9.0 | 2026-12-07 | 机型 profile 框架，换机型不硬套 | [v1.9.0](v1.9.0.md) | `7cd9165411abc083`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.9.0-combined.zip`） |
| v1.9.1 | 2026-12-07 | 双开 UID、SuperNotCalled、50402 兼容、verify.sh | [v1.9.1](v1.9.1.md) | `20cf291c4431c584`（`archive/legacy/1.9.1-Xiaomi-iPhone_Airdrop-1.9.1-combined.zip`） |
| v1.9.2 | 2026-12-20 | 蓝牙耳机时搜索提速，BLE/radio 拉满 | [v1.9.2](v1.9.2.md) | `f798a69d8ef96acb`（`archive/legacy/1.9.2-Xiaomi-iPhone_Airdrop-1.9.2-combined.zip`） |
| v1.9.3 | 2026-12-20（过渡包） | 过渡构建，无独立说明，修复并入 1.9.5 | [v1.9.3](v1.9.3.md) | `1b4973cb0703f66a`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.9.3-combined.zip`） |
| v1.9.4 | 2026-12-20（过渡包） | 过渡构建，无独立说明，修复并入 1.9.5 | [v1.9.4](v1.9.4.md) | `55dc517590fe9745`（`archive/legacy/Xiaomi-iPhone_Airdrop-1.9.4-combined.zip`） |
| v1.9.5 | 2026-12-20 | 磁贴冷启动、点击去抖、唤醒锁、50502、verify 修正 | [v1.9.5](v1.9.5.md) | `0bebc6fd5fce35db`（`archive/legacy/1.9.5-Xiaomi-iPhone_Airdrop-1.9.5-combined.zip`） |
| v2.0.0 | 2026-12-25 | 直接投送不弹选择；关磁贴才收尾；搜索/传输提速 | [v2.0.0](v2.0.0.md) | `c5869a3d25d28c67`（`archive/legacy/2.0.0-Xiaomi-iPhone_Airdrop-2.0.0-combined.zip`） |
| v2.0.1 | 2026-12-26 | 分享入口兜底 | [v2.0.1](v2.0.1.md) | `75c1fba4aabf52d1`（`archive/legacy/2.0.1-Xiaomi-iPhone_Airdrop-2.0.1-combined.zip`） |
| v2.0.2 | 2026-12-26 | mDNS TTL 255；发送页返回键可用 | [v2.0.2](v2.0.2.md) | `5adce4dcb83c3d91`（`archive/legacy/2.0.2-Xiaomi-iPhone_Airdrop-2.0.2-combined.zip`） |
| v2.0.3 | 2026-12-26 | 分享面板只留一个入口，加外部 rx 诊断 | [v2.0.3](v2.0.3.md) | `4c11f0f6baa1f3e8`（`archive/legacy/2.0.3-Xiaomi-iPhone_Airdrop-2.0.3-combined.zip`） |
| v2.0.4 | 2026-12-26 | 发送页打开期间保持 trampoline，不再闪退 | [v2.0.4](v2.0.4.md) | `1e1fd5e5d10783c1`（`archive/legacy/2.0.4-Xiaomi-iPhone_Airdrop-2.0.4-combined.zip`） |
| v2.0.5 | 2026-12-26 | Android 17 改用 pm disable；开机/更新/关磁贴隐藏入口 | [v2.0.5](v2.0.5.md) | `ce11cb80c9413e7f`（`archive/legacy/2.0.5-Xiaomi-iPhone_Airdrop-2.0.5-combined.zip`） |
| v2.0.6 | 2026-12-26 | mDNS 多对端单播和组播降频；概率闪退 | [v2.0.6](v2.0.6.md) | `91d05659e9b7089b`（`archive/legacy/2.0.6-Xiaomi-iPhone_Airdrop-2.0.6-combined.zip`） |
| v2.1.0 | 2026-12-26 | 不再点击杀 MiShare；trampoline 常开；mDNS 重放防 9.5 秒踢人 | [v2.1.0](v2.1.0.md) | `0d9c490e00f80e64`（`archive/legacy/2.1.0-Xiaomi-iPhone_Airdrop-2.1.0-combined.zip`） |
| v2.2.0 | 2026-12-26 | 热无线电复用，第二/三次搜索不重等 XOS | [v2.2.0](v2.2.0.md) | `ddd01c28803394d1`（`archive/legacy/2.2.0-Xiaomi-iPhone_Airdrop-2.2.0-combined.zip`） |
| v2.2.2 | 2026-12-26 | 只在前台查；网络重绑；91 秒稳定 | [v2.2.2](v2.2.2.md) | `3cae819f8e0382da`（`archive/legacy/2.2.2-Xiaomi-iPhone_Airdrop-2.2.2-combined.zip`） |
| v2.2.7 | 2026-12-26 | 冷启动 1.5 秒 settle；onPause 真停查询；诊断刷屏 | [v2.2.7](v2.2.7.md) | `e6b94c90dec432d5`（`archive/legacy/2.2.7-Xiaomi-iPhone_Airdrop-2.2.7-combined.zip`） |
| v3.0.0 | 2026-12-27 | mDNS 记录 + 成功缓存 + 失败自动恢复 | [v3.0.0](v3.0.0.md) | `6761092db871ca83`（`archive/legacy/3.0.0-Xiaomi-iPhone_Airdrop-3.0.0-combined.zip`） |
| v3.1.0 | 2026-12-27 | 自动“先接收预热、再发送”，首次 /Discover 就中 | [v3.1.0](v3.1.0.md) | `13e1b3ee12bab83a`（`archive/legacy/3.1.0-Xiaomi-iPhone_Airdrop-3.1.0-combined.zip`） |
| v3.2.0 | 2026-12-27 | 修入口白等 4.5 秒；热复用/冷启动都快 | [v3.2.0](v3.2.0.md) | `06db7d42b30ec772`（当前包） |

## 说明

- 1.9.3、1.9.4 只有过渡包，没有单独留下改动说明；这里如实注明，修复并入 1.9.5。
- 1.0.0、1.0.5、1.55、1.8、1.8.1、1.9.0 原来没有独立说明文件，这次根据当时的 CHANGELOG、Git 提交和发布包补写。
- 所有“本人实测”都是这台小米 15 Pro 上的真实日志和操作，不是从别处抄的结论。
- 每版文件底部都指回 CHANGELOG 和原理专题。
