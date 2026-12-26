# 小米 15 Pro 原生 AirDrop（Xiaomi-iPhone_Airdrop隔空投送）

在小米 15 Pro（`haotian`）上把 iPhone 隔空投送接到小米互传。需要 KernelSU/SukiSU root 和 LSPosed，刷的是带内核模块的 ZIP，不是单独装一个 App。

> 当前最新：**3.2.0**（2026-12-27）。这版主要修“进分享入口卡一下”，并把“先接收预热、再搜索”的原理和历代更新记录全部写清楚了。
>
> 直接看：
> - 更新记录（人话版）：[CHANGELOG.md](CHANGELOG.md)
> - 历代每版说明：[release/notes/](release/notes/README.md)
> - 为什么先接收再搜索更容易搜到：[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)

## 支持范围

| 项目 | 适配值 |
|---|---|
| 机型 | 小米 15 Pro，型号 2410DPN6CC，代号 haotian |
| 系统 | HyperOS OS4.0.4.0.XOBCNXM / OS4.0.5.0.XOBCNXM |
| Android | 17（SDK 37） |
| 内核 | 6.6.118-android15-8-gf72a02f47f4b-abogki551678766-4k |
| 小米互传 | 50401 / 50402 / 50500 / 50501 / 50502 |
| root | KernelSU / SukiSU；Magisk 安装兼容 |
| LSPosed | 作用域勾选小米互传、系统分享 |

同型号但系统小版本或小米互传版本不同，可以先用 1.9.1 的 profile 和自检脚本确认。换机型不能直接刷，内核模块必须按目标机重新编。

## 安装

1. 打开 Wi-Fi，确认没有正在运行的 AirDrop 会话。
2. 在 KernelSU/SukiSU 里刷入 `release/Xiaomi-iPhone_Airdrop-3.2.0-combined.zip`。
3. 打开 LSPosed，启用「与iPhone隔空投送」，作用域勾选小米互传和系统分享。
4. 重启手机。
5. 安装后先跑一次检查：

```sh
su -c 'sh /data/adb/modules/haotian_airdrop/verify.sh'
```

有 FAIL 先不要用；WARN 按提示处理。

## 使用

- 控制中心磁贴短按：开启后台接收服务，不打开页面。
- 长按磁贴：打开小米互传接收页。页面在前台时苹果发现最稳定。
- 再短按一次关闭；等待被搜索时 60 秒没有真实文件传输自动关闭；主动投送时不自动关闭，直到手动关闭磁贴。
- 分享面板选「与iPhone设备互传」（应用名是「与iPhone隔空投送」）：直接进 MiShare 发送页，不再弹投送/接收选择通知；传输过程通知由 MiShare 自己显示。
- **不用再手动先开接收页再返回**：冷启动第一次点分享入口时，会自动先拉起接收态预热，让 AirDropReceive 先拿到 AWDL，再切发送页（3.2.0 起只等 500ms，不再等 XOS/查询，所以入口不卡）；热复用/有缓存时跳过预热。
- 用完后关磁贴：会停 MiShare/AirDrop 进程、结束无线电、恢复 Wi-Fi；成功缓存和日志保留。

### iPhone 这边要满足什么

1. iPhone 解锁亮屏，自动锁定改成 5 分钟或永不；
2. 打开隔空投送面板，选「所有人（10分钟）」；选完面板常会自动收起，**重新打开并停在搜索界面**；
3. 小米发送页打开时，iPhone 面板里才会出现 Xiaomi；
4. 如果 iPhone 回包，发现通常 0.2～2.4 秒；iPhone 完全不回包、锁屏、仅联系人、所有人过期时，模块也没法强按它回；
5. 发现成功后发送文件，需要 iPhone 端接受；被拒绝不是搜索失败。

### 第一次冷启动和热复用的区别

| 场景 | 页面出来 | 发现 iPhone |
|---|---|---|
| 热复用（磁贴开着/刚搜索过） | 约 0.2～0.3 秒 | 通常 0.4～1.2 秒 |
| 成功缓存命中 | 约 0.2～0.3 秒 | 最快 0.26～0.86 秒 |
| 冷启动第一次 | 约 1 秒 | XOS 无线电启动 3.5～4.4 秒后再加 `/Discover`，通常 6～7 秒；页面会显示搜索中，不是卡死 |

## 为什么“先接收预热、再搜索”更容易搜到（人话原理）

这是本人实测摸出来、后来用日志对上的：

1. **只开发送页时**：小米起 `AirDropSend`、`AirDropBleAdvertiser`、`RawMdnsBrowser`，但没有接收侧 `AirDropReceive`、`AirDropServer` 和 NSD 广告。iPhone 面板不一定把小米列出来，也不一定在搜索状态；就算 mDNS 看见，`/Discover` 也可能 `CONNECT_TIMEOUT`/`CONNECT_FAILED`。
2. **先开接收态**：`AirDropReceive` 起来后，`AirDropServer` 在 `xos0` 上监听，NSD/BLE 广告开始广播，iPhone 面板先发现 Xiaomi 并开始发 `_airdrop._tcp.local` 查询。
3. **再切发送页**：AWDL 同时持有 `{AirDropReceive=1, AirDropSend=1}`；接收侧还在，小米在 iPhone 眼里仍可见；发送侧的 mDNS 探测和缓存重放开始工作。
4. **缓存重放 + `/Discover`**：把之前真正成功过的 mDNS 应答重放给 `RawMdnsBrowser`，`Peer found` 很快出现；`AirDropClient.sendDiscover` 连 iPhone 的 8770 端口，返回 `a.r1` 才算 `/Discover OK`；然后 `Peer discovered`。
5. **失败自动恢复**：旧端点 `CONNECT_TIMEOUT`/`CONNECT_FAILED` → 拉黑 60 秒、清 `lastResp`、立刻新查询 burst → 原生重试；成功后恢复 refresh，避免 9.5 秒 eviction。

本人实测的几个关键点：

- 00:18：自动接收预热 → 首次 `/Discover OK`，页面→发现 2.29 秒，successCount=7；
- 00:25：热复用入口，页面 init → Peer discovered **0.86 秒**；
- 00:27：冷启动，接收先持有 AWDL、发送加入，首次 `/Discover OK`，Peer discovered 19.800；
- 00:28：两次真实点分享入口，页面 init 后 **1.18 秒 / 0.43 秒**发现；
- 00:12：缓存重放 **0.26 秒**发现；00:10：旧端点失败恢复 attempt 2 成功，约 1.5 秒；
- 23:21：热复用连续 **0.17s / 0.43s / 0.20s**；23:01：稳 91 秒。

详细原理、失败对照表、日志判断方法：[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)。

## 更新记录（最近三版）

完整历代记录和每版独立说明：[CHANGELOG.md](CHANGELOG.md)、[release/notes/](release/notes/README.md)。

### 3.2.0（2026-12-27）进“与iPhone互传”不再卡一下

- 卡顿不是 MiShare 慢，是 3.1.0 判断 XOS 热复用写错了：app 读 `/sys/class/net/xos0` 被 SELinux 拒绝，永远 `false`，热复用也白等 4.56 秒。现场：`00:24:30.030 prewarm start → 00:24:34.590 done xos=false totalMs=4560 → 00:24:35.594 发送页 init`。
- 改用 `getprop sys.xos.exclusive` + `NetworkInterface.getByName("xos0")` 判断；热复用直接跳过预热。
- 冷启动预热改成非阻塞：root 拉起接收 FGS → 等 500ms 让 `AirDropReceive` 先拿到 AWDL → 立刻打开发送页；接收先持有、发送再加入，首次 `/Discover` 仍成功。
- 本人实测：热复用 init→发现 0.86 秒；两次真实点击 init 后 1.18 秒 / 0.43 秒；冷启动页面约 1 秒出来，不再卡 4.5 秒。

### 3.1.0（2026-12-27）把“先接收页、再发送页”自动化了

- 本人实测发现：iPhone 正在搜小米时，先开小米接收页等一会儿，再回发送页，就能搜到 iPhone。
- 原理：接收态先起 `AirDropReceive` + `AirDropServer` + NSD/BLE 广告，让 iPhone 看见 Xiaomi 并进入搜索；切发送时 AWDL 同时持有 `{AirDropReceive=1, AirDropSend=1}`，iPhone 已在搜索/可见状态，缓存重放和 `/Discover` 更容易成功。
- 自动流程：冷启动先 root 拉起接收前台服务，监听 iPhone `_airdrop._tcp.local` 查询，收到后短暂等待再切发送页；最多等 4.2 秒；热复用/缓存跳过。（3.2.0 起把“等 XOS/查询”改成只等 500ms，避免入口卡顿。）
- 本人实测 00:18：首次 `/Discover OK`，页面→发现 2.29 秒，refresh 到 #10 不掉，successCount=7。
- 这版入口会等，配合判断 bug 导致白等 4.5 秒；3.2.0 已修。

### 3.0.0（2026-12-27）mDNS 记录 + 成功缓存 + 自动恢复

- 新增 `MdnsStore`：持久化 Apple mDNS 记录，日志和成功缓存写到 `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log`、`haotian-mdns-success.json`，adb 可直接拉；
- 只有 `sendDiscover` 返回非空 `a.r1` 才标记成功；Peer found 只算 mDNS 看见，不算成功；
- 打开页面重放成功缓存；失败自动拉黑 60 秒、清 `lastResp`、立刻新查询 burst；成功后恢复 refresh，避免 9.5 秒掉设备；
- 过滤 `_applicationServicePairing`、goodbye/0 TTL、无 answer、非 AirDrop 包；修前导 `/` 导致 DNS 卡 20 秒、重放单播卡顿、成功时序、onPause 等；
- 本人实测：00:12 缓存重放 0.26 秒；00:10 失败恢复 attempt 2 成功；refresh #20 不掉。

更早的 2.2.7、2.2.2、2.2.0、2.1.0、2.0.x、1.9.x 等全部记录都在 [CHANGELOG.md](CHANGELOG.md)，每版单文件在 [release/notes/](release/notes/README.md)。

## 日志与排障

### mDNS 日志（免 root 拉取）

```sh
adb pull /sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log
adb pull /sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns-success.json
```

### 实时看关键日志

```sh
adb logcat -s HaotianMdns HaotianXosCompat HaotianBle MiShare:V RawMdnsBrowser:V AirDropClient:V AirDropService:V AwdlManager:V
```

几个关键词：

- `prewarm:`：入口预热和 XOS 检测；
- `REPLAY`：命中成功缓存；
- `Peer found` / `native peerFound`：mDNS 层看见；
- `sendDiscover result=a.r1`：`/Discover` 真成功；
- `CONNECT_TIMEOUT` / `FAILURE`：连接失败，会拉黑 60 秒并新 burst；
- `ext query` / `extResp`：iPhone 来没来问、回没回包；
- `holders={AirDropReceive=1, AirDropSend=1}`：接收+发送同时持有 AWDL；
- `mDNS refresh #n`：刷新在续，防止 9.5 秒踢人。

### 常见问题

- **模块显示自动停用**：先看 Wi-Fi 是否打开、系统 OTA 是否改了原厂 WLAN 驱动、内核是否还在支持列表。日志在 `/data/local/tmp/xos/native/module.log`。
- **iPhone 面板能看到小米，但小米搜不到 iPhone**：多半是 iPhone 只查询不回包（`extQuery=1, extResp=0`）；确认 iPhone 亮屏、面板停着、所有人、自动锁定不锁；用接收预热让 iPhone 先看见小米。
- **搜到了又消失**：看 refresh 是否在续、`Peer quiet silentMs≈9.5s`；3.0.0 起有成功缓存 refresh 恢复。
- **搜到了但发送被拒绝**：发现成功，传输被 iPhone 拒；看 iPhone 端是否点接受、接收设置/文件类型。
- **短按后台服务后 iPhone 搜不到**：后台路径下 AWDL 可能返回 `SERVICE_UNAVAILABLE`，长按磁贴打开接收页再搜。
- **长按没打开接收页**：检查 App 的 root 授权、小米互传是否被冻结。
- **蓝牙耳机音质下降**：AirDrop 工作时 WLAN 和蓝牙共用射频，属于硬件共存；关闭磁贴后服务停止。
- **装了 HyperChanger 等其他 hook 模块**：不要让多个模块同时 hook 小米互传，尤其不要再叠加 trampoline 钩子。

## 文件

- 当前组合包：`release/Xiaomi-iPhone_Airdrop-3.2.0-combined.zip`
- 单独 APK：`release/Haotian-XOS-Compat.apk`
- 校验：`release/SHA256SUMS`
- 完整更新记录：[CHANGELOG.md](CHANGELOG.md)
- 历代每版说明：[release/notes/README.md](release/notes/README.md)
- 原理专题：[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)
- 历史安装包：本地 `archive/legacy/`（每个约 11MB，没重复放进 Git；SHA256 记在 `release/notes/README.md`）

## 源码和移植

仓库保留模块脚本、运行时、LSPosed 兼容模块 Java 源码、设备配置和打包工具。内核模块、三星固件、小米 ROM/驱动和小米互传 APK 不包含在内，需要按 `BUILD-MODULES.md`、`PORTING.md`、`firmware/README.md` 自行准备。

profile 框架支持多机型，但一个 ZIP 只对应一个机型。内核模块、原厂驱动、固件和符号 CRC 必须匹配；没有对应源码和内核配置时，改机型名没有用。具体字段见 `device/README.md`。

## 许可

基于 [AdenXie/pandora-airdrop](https://github.com/AdenXie/pandora-airdrop) 移植。许可见 `LICENSE` 和 `THIRD_PARTY_NOTICES.md`。替换无线电驱动和固件有风险，本项目不修改系统分区，重启后会恢复原厂状态。
