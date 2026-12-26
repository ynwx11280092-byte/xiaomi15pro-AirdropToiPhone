# 小米 15 Pro 原生 AirDrop（Xiaomi-iPhone_Airdrop隔空投送）

在小米 15 Pro（`haotian`）上把 iPhone 隔空投送接到小米互传。需要 KernelSU/SukiSU root 和 LSPosed，刷的是带内核模块的 ZIP，不是单独装一个 App。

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
- 分享面板选「与 Apple 设备互传」：直接进入 MiShare 发送页，不再弹投送/接收选择通知。
- 传输过程通知由 MiShare 自己显示；本模块不再额外弹选择通知。

## 3.2.0 修复进入“与iPhone互传”卡顿

- 根因：3.1.0 的预热判断在 app 进程读 `/sys/class/net/xos0`，被 SELinux 拒绝，永远返回 false；即使 XOS 已经在热复用，也会白等 4.2 秒（+350ms），日志实测 00:24:30.030→34.590（4.56 秒）后才打开发送页，造成“卡一下”。
- 修复：用 `getprop sys.xos.exclusive`（备用 `NetworkInterface.getByName("xos0")`）判断；XOS 已运行时**跳过预热**，直接发送页。
- 冷启动预热改为**非阻塞**：root 拉起接收 FGS → 等 500ms 让 AirDropReceive 先拿到 AWDL → 立刻打开发送页；不再等待 XOS/iPhone 查询。实测接收先持有 `{AirDropReceive=1}`，页面打开后加入 `{AirDropReceive=1, AirDropSend=1}`，`/Discover` 仍首次成功。
- 实测：热复用入口 `prewarm skip` → 页面 init 00:25:31.882 → Peer discovered 00:25:32.738（**0.86 秒**）；冷启动入口不再白等 4.5 秒，页面约 1 秒内打开，XOS 启动后首次 `/Discover OK`（00:27:19.797），缓存/refresh 保持。
- mDNS 记录、成功缓存、失败恢复、onPause 停查询等 3.0/3.1 能力保持不变；iPhone→Xiaomi 接收路径无大改。

## 3.1.0 复刻“先接收预热、再发送”的可靠路径

- 用户实测发现：iPhone 正在搜小米时，先打开小米“等待被苹果搜索”的接收页，再返回/进入小米搜苹果的发送页，就能稳定搜到 iPhone。
- 原因：接收态会启动 `AirDropReceive` + AirDropServer + NSD/BLE 广告，iPhone 先发现小米并开始查询；切到发送时 AWDL 同时持有 `{AirDropReceive=1, AirDropSend=1}`，iPhone 已把小米当可见设备，mDNS/`/Discover` 就能成功。
- 3.1.0 自动实现（无需用户手动开接收页）：`ShareSendActivity` 在冷启动（xos0 未运行）时先 root 拉起接收前台服务，等 XOS/AirDropReceive 就绪并监听 iPhone 的 `_airdrop._tcp.local` 查询（收到后短暂等待再切发送页）；最多等 4.2 秒，2.5 秒内无查询也会继续发送页。热复用/有缓存时（xos0 已存在）跳过预热，保持 0.2 秒级搜索。
- 实测 00:18：XOS ready for AirDropReceive 22.793 → iPhone `_airdrop` 查询 23.350 → 发送页 23.047 → 缓存重放 24.284 → `/Discover` TCP OK 24.875、`/Discover OK` 25.333 → Peer discovered 25.336（页面打开到发现 2.29s），**第一次尝试即成功、无失败重试**；refresh 恢复后持续到 #10（10.8s），未掉设备；successCount=7。
- mDNS 记录与成功缓存继续写入 MiShare 外部 files 目录（adb 可直接拉取）；iPhone→Xiaomi 接收路径不做大改。

## 3.0.0 发现子系统重构：mDNS 记录 + 成功缓存 + 自动恢复

- **新增 MdnsStore**：持久化 AirDrop mDNS 记录（完整应答包 Base64、peer、qname、successCount/failCount/blockedUntil/replayCount）；只有真正 `/Discover` 成功才标记成功；记录过滤：只认 `_airdrop._tcp.local`、要求有 answer 且 TTL>0；自动剔除 `_applicationServicePairing`、goodbye、非 AirDrop 记录；peer 统一规范化（去前导 `/` 和 scope）。
- **新增 MdnsNativeHooks**：`a.b0.h`（Peer found 日志）、`a.b0.g`（Discover 结果）、`AirDropClient` 失败回调、`sendDiscover` 返回非空 `a.r1`（唯一可靠的成功信号）。失败时拉黑记录 60 秒、清空重放缓存、立即发起新查询 burst；成功后恢复 mDNS refresh，避免 9.5 秒 eviction。
- **打开页面即重放成功缓存**：冷启动等 XOS 1.5 秒（settle 期间 iPhone 查询排队，结束后立刻单播回问），然后重放最近成功记录；热页面直接复用。旧端点 CONNECT_TIMEOUT/CONNECT_FAILED 会自动拉黑并走原生重试。
- **mDNS 全量记录**：事件写入 MiShare 外部目录，adb 可直接拉取：
  - `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log`
  - `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns-success.json`
  - logcat tag：`HaotianMdns`。导出/关磁贴时也会尝试复制到 Download。
- 实测（00:12）：重放成功记录 len=209（age=40s）→ 43.931 `REPLAY` → 43.936 peerFound → 44.190 `sendDiscover result=a.r1`，**缓存重放 0.26 秒完成发现**，successCount=6；页面关闭后 refresh 继续到 #20（age=26s），未再出现 9.5 秒掉设备。
- 失败恢复实测（00:10:52）：重放旧端点 CONNECT_TIMEOUT → 拉黑 60 秒 + 新查询 burst → attempt 2 `/Discover OK`，总耗时约 1.5 秒；00:09:39 同样从 timeout 恢复到发现约 3 秒。
- 之前实测保留：23:21 热复用 0.17s/0.43s/0.20s；23:01 稳 91 秒（refresh 77）；冷启动 `/Discover` LINK_ERROR/CONNECT_FAILED 通过 1.5 秒 settle + 排队直问缓解。
- iPhone 侧要求：解锁亮屏、自动锁定 5 分钟/永不；选完“所有人（10分钟）”后重新打开并停留隔空投送面板；小米发送页打开时 iPhone 才能看到 Xiaomi。iPhone 回包时通常 0.2~2.4 秒发现；iPhone 完全不回包时仍需先让它回包（本模块无法强制 iPhone 的接收策略）。iPhone→Xiaomi 接收路径未做大的改动。

## 2.2.7 冷启动 /Discover 与后台查询收尾

- 23:21 用户连续实测：iPhone 有应答时，页面打开 → Peer discovered **0.17s / 0.43s / 0.20s**，热无线电复用成立；设备持续刷新（23:01 那轮稳 91 秒、重放 77 次，silentMs=27）。
- 23:22 冷启动复现：XOS 45.411 启动、mDNS 45.662 已拿到 iPhone 应答，但 AirDrop TCP `/Discover` 47.103 `LINK_ERROR`、49.204/53.403 `CONNECT_FAILED`，随后休眠 30 秒——这是“第一次 30 秒不出现”的另一个根因。2.2.4/2.2.5 增加：冷启动等 XOS 稳定 1.5 秒再主动查询，期间仍秒回 iPhone 查询。
- 23:26/23:36/23:38/23:39 多次日志：iPhone 只发 1 个 `_airdrop._tcp.local` 查询，随后对我们的 130+ 次查询 **0 应答**；passive 模式（q=0，不主动查询）确认原生 RawMdnsBrowser 自己不发查询，必须由我们主动查询触发 iPhone 应答。iPhone 没回包时任何模式都发现不了——需保持 iPhone 亮屏、自动锁定 5 分钟/永不，选完“所有人（10分钟）”后重新打开并停留隔空投送面板（选择和锁屏都会让面板退出）。
- 23:44 修复 `onPause/onStop` hook：Android Activity 的 onPause/onStop 是 protected，之前用 getMethod 查找静默失败，页面切后台后仍在发查询；改为沿父类 findDeclaredMethod。实测按 Home 后立即 `page paused`，q 冻结（13→13），无线电保持。
- 2.2.6 修复 native-only 诊断模式热循环；2.2.7 修复 passive 模式日志刷屏。

## 2.2.2 只在发送页查询 + 网络重绑（实测稳定）

- 23:01:24 实测 iPhone 应答 len=209：RawMdnsBrowser 5ms 内 Peer found，466ms Peer discovered；持续 91 秒，mDNS 重放 77 次（aliveMs=91360, silentMs=27），没有 9.5 秒 eviction。证明“iPhone 一旦回包，发现 <0.5 秒、稳定性修复有效”。
- 22:49/22:56/23:03/23:06 多次日志：iPhone 发来 `_airdrop._tcp.local` 查询，但对我们的单播/组播查询 0 应答（extResp=0）。iPhone 面板能看到小米只说明小米可见，不代表 iPhone 接收侧是「所有人」；「仅联系人」仍会查询但不回包，iOS「所有人（10分钟）」会自动失效。
- 修复接收→发送切换时 XOS 注册新 network 后探测 socket 仍绑旧 network 的问题（日志曾出现 14 次 `Network is unreachable`）；检测 network 变化 500ms 内重启探测。
- mDNS 查询改为**只在发送页前台时发送**：发送页打开才查询（前 2 秒 300ms 单播/500ms 组播，随后 0.8/1.5/3/5/8 秒退避）；页面关闭/接收页查询数归零，但无线电和监听保持。实测打开 15 秒 q=28（之前 10 秒 205 次）。
- 收到 iPhone 查询后 2~6ms 内直接单播 QU，并打印解码后的 QNAME。
- 新增诊断开关 `haotian_mdns_probe`（1 完整 / 2 只监听扇出 / 0 仅原生），排查用。

## 2.2.0 二次/三次搜索复用无线电

- 实测 XOS/AWDL 无线电冷启动 `startDomestXOsComm` 到 `XOS started` 约 7.3 秒；mDNS 响应只要 53ms，`/Discover` 0.7 秒。慢在无线电，不在查询。
- 发送页关闭后不再立刻释放发现/AWDL：send mode 下拦截 `AirDropShareBridge.stopDiscover/releaseDiscoverAuthorization`，保持 xos0、RawMdnsBrowser、mDNS 探测运行；再次分享直接复用热无线电。
- 关闭磁贴仍是唯一收尾：会 force-stop MiShare、结束 AirDropService、释放无线电并恢复 Wi-Fi。
- 跨进程 send mode：页面广播给 MiShare 主进程（只主进程注册 receiver），Settings.Global 兜底；主进程也纳入 warm 判定。
- mDNS 应答重放上限从 30 秒延长到 180 秒；页面关闭期间也保持刷新，避免已发现设备被踢。
- 实测：页面关闭后 ex=1/xos0 保留；再次打开页面 0.5 秒内到位，`startDiscover` 0.4 秒内重新获取授权并复用已启动的 XOS，不再重新等 7 秒。

## 2.1.0 实测定位后的优化（关键）

真实复现日志（22:12:11–22:13:10）定位到三个问题：

1. **每次点击入口的 root `pm enable` 会让系统杀掉 MiShare 进程**（日志明确 `Killing ... change com.miui.mishare.connectivity`）。第一次点击时 UI 进程 23110 在 0.5 秒内被 SIGTERM，discovery 回调 `onCallbackDied`；页面虽然开着，但整段 23 秒没有任何 mDNS 探测，因此第一次必失败；重新分享第二次才成功。
2. **MiShare 9.5 秒没收到 mDNS 刷新就判 Peer quiet 并 TCP 探活，失败立即踢掉设备**。成功时 22:13:00.892 收到 iPhone 应答、00.898 Peer found、02.043 Peer discovered；但 iPhone 之后没再应答，10.461 被 evict（`silentMs=9532`、`ECONNREFUSED`），表现为“搜到了又消失”。
3. 成功时真正慢在 **discovery 启动**：页面 22:12:50 打开，xos0/RawMdnsBrowser 到 22:13:00.4 才就绪；一旦开始查询，466ms 就收到 iPhone mDNS 应答，1.1 秒 `/Discover` 完成。

2.1.0 改动：

- **不再在点击时切换 trampoline 组件**：trampoline 常开，分享面板的重复入口由 IntentResolver 过滤（已验证生效，`hid MiShare AirDrop duplicate target`，截图只剩「与iPhone设备互传」）。ShareSendActivity 直接启动 trampoline，不再 root `pm enable` 杀 MiShare；冷启动/回调丢失/闪退风险随之消除。
- 保留单一主进程 mDNS 探测、QM 组播、多对端 QU；新增 **缓存最后一次 mDNS 应答并每 1.2 秒重放（最长 30 秒）**，防止 MiShare 在 9.5 秒静默后把已发现设备踢掉。
- 开机/更新/关磁贴改为确保 trampoline 启用（配合解析器过滤隐藏重复项）。

## 2.0.6 搜索优化与概率闪退

先判断：**搜索不稳定主要是 mDNS 路径**。发送模式下 MiShare 只开了 `AirDropBleAdvertiser`（广播，不做 BLE 扫描）、`RawMdnsBrowser` 和我们的 mDNS 探测；所有抓到的日志都是 `fanout=0`、`clearDiscoveredPeers: cleared 0`，没有外部 Apple mDNS 包，只有历史缓存 `34ec`。所以优化集中在 mDNS：

- 组播查询降频：前 1.5 秒 80ms，之后 200/400/800ms，避免高频重复查询被 iPhone 限流。
- 对最近在 xos0 出现过的对端（最多 6 个）逐个发 QU 单播；对端来自 iPhone 查询包和应答，15 分钟过期，并持久化多对端缓存。
- 继续使用 TTL/HOPS=255；增加外部 rx 诊断日志（只记录非本机包）。
- 概率闪退：拦截 MiShare 的 DisableManager 在发送页期间禁用入口（只允许我们自己的收尾禁用），发送页打开期间不再被关；入口启动改为 100ms 重试，降低冷启动竞态；file:// 分享走 root 兜底，避免 FileUriExposedException。

## 2.0.5 分享入口状态收尾

- 修复 Android 17 上 `pm disable-user`（state=3）被系统拒绝的问题：改用 `pm disable`（state=2），分享入口禁用/开机隐藏/关磁贴收尾才真正生效。
- BootReceiver 增加 `MY_PACKAGE_REPLACED`，APK 更新后尝试立即 root 禁用 MiShare 自带 trampoline；开机也执行一次。
- 投送启动瞬间写入 `haotian_share_launch` 时间戳，Hook 只在 20 秒窗口内放行 MiShare 的入口，其余时间自动隐藏，避免重启/更新后又出现两个入口。
- 关闭磁贴的 root 命令也禁用 trampoline；TileOffActivity 兜底同样执行隐藏。

## 2.0.4 修复点进去闪退

- 2.0.3 在发送页 onResume/进程加载时就把 MiShare 的 trampoline 禁用，MiShare 看到入口不可用会立刻关页，表现就是点进去闪退。
- 现在发送页打开期间保持 trampoline 启用，并拦住 MiShare 对它的禁用；页面真正销毁后再禁用，分享面板仍然只有一个「与iPhone设备互传」。
- 实测 2.0.4：从入口进入后发送页可持续停留（5.6 秒轮询期间一直是 AirDropShareDialogActivity），不再闪退。

## 2.0.3 只保留一个分享入口

- 分享面板里去掉 MiShare 自带的「与Apple设备互传」，只保留「与iPhone设备互传」。
- 做法：MiShare 的 `AirDropShareTrampolineActivity` 保持禁用；Hook 拦住 MiShare 重新启用它；发送页打开后再把它禁用。我们自己的入口只在投送瞬间用 root 临时启用它。
- 另加 IntentResolver 过滤作为兜底（仅当 LSPowered 作用域包含「系统分享」时生效）。
- 搜索结果记录：当前日志缓冲只保留到 21:16，没有找到成功的 Apple 发现记录；所有抓到的搜索都是 `fanout=0` / `clearDiscoveredPeers: cleared 0`。唯一历史记录是缓存对端 `fe80::34ec:6fff:feee:5750`。

## 2.0.2 搜索与返回修复

- 修复小米搜不到 Apple：自建 mDNS 查询没设组播 TTL/HOPS，默认 1 会被 iPhone 的 mDNSResponder 丢弃；现在设为 255。
- 修复发送页侧边返回无效：保留对 MiShare 空闲自动 `finishAfterTransition` 的拦截，但用户主动返回（返回键/侧滑/predictive back）会放行；实测返回后发送页正常关闭。
- 保留关闭磁贴才结束 AirDrop 进程的逻辑。

## 2.0.1 恢复分享入口

- MiShare 空闲时会把 `AirDropShareTrampolineActivity` 禁用，导致分享面板里看不到「与Apple设备互传」入口。
- 新增分享面板兜底入口「与iPhone隔空投送」（`ShareSendActivity`）：即使 MiShare 入口被禁用也能直接投送；点它时用 root 重新启用 MiShare trampoline。
- Hook 拦截 MiShare 对 `AirDropShareTrampolineActivity` 的禁用操作，并在 MiShare 进程启动后自动重新启用。
- 开机服务也会执行一次 `pm enable` 恢复入口。

## 2.0.0 投送/接收流程与速度

- 分享面板点「与 Apple 设备互传」现在直接进 MiShare 发送页，不再压暗、不再弹「投送/接收」选择通知；只保留 MiShare 自己的传输过程通知。
- 主动投送期间不自动关闭：MiShare 发送页自己的 finish/finishAfterTransition 会被拦截，发送发现保持运行；直到用户关闭磁贴，root 强制停止 MiShare、停止 AirDropService、结束无线电并恢复 Wi-Fi。
- 等待被苹果搜索的接收模式：60 秒没有真实传输流量才自动关闭（原来 30 秒）；关闭磁贴立即结束全部 AirDrop 进程。
- 搜索提速：mDNS 前 3 秒 30ms 一次、3–10 秒 60ms、10–30 秒 100ms、之后 180ms；缓存到 iPhone 后每个节拍发 QU 单播；响应扇出上限 50 次/秒、重复抑制 400ms；搜索唤醒锁延长到 30 分钟。
- 传输提速：TCP 收发缓冲 16MB → 32MB，`tcp_limit_output_bytes` 4MB，BBR + fq；继续关闭 Wi-Fi 省电、txqueuelen 4000、OWLY 合并延迟 50µs。
- 清理旧的 ChoiceDimActivity/ChoiceReceiver/FocusNotifier/AirDropActionActivity/WarmupReceiver；不再启动 App 预热。

## 1.9.5 开关与验证修复

- 短按磁贴冷启动：MiShare 未运行时，root 改用 `start-foreground-service` 拉起 MiShareService，不再被后台限制拦掉；Hook 在 `MiShareService.onStartCommand` 登记 AirDrop 启动、唤醒锁和空闲监控。
- 修复控制中心一次点击下发两次导致“刚开就关”：增加 800ms 点击去抖。
- 搜索阶段唤醒锁启动后不再被 mDNS 等待循环提前释放。
- 兼容小米互传 50502。
- 修复旧校准文件时间戳没加引号导致 `09:10:08: not found`。
- 修复 `verify.sh` 两个误报：固件路径按 `S26U_FW_REL` 检查；binder 服务按实际名称 `IDomesticXOsComm` 检查。
- 自动关闭/会话停止后清理磁贴状态；另加 36 秒空闲 Alarm 兜底，防止 MiShare 先退时磁贴残留开启；关闭状态实测：无 MiShare 进程、无 xos0、`sys.xos.exclusive=0`。XosBridge/supervisor 是常驻的 root binder（让小米互传能申请无线电），不持有无线电、不做发现，属于基础通道，不是 AirDrop 服务。

## 1.9.2 搜索提速

这一版只针对“开着时候搜得慢”，关闭开关后 MiShare 停止广播，不增加后台耗电。

- 蓝牙耳机连接时不再降速：去掉 2 秒后降到 1s/5s 的逻辑，前 2 秒每 40ms 查询一次，2–5 秒 80ms，5–15 秒 150ms，之后 250ms；响应扇出上限 10 次/秒提高到 30 次/秒。
- 缓存到 iPhone 地址后，每个节拍都向它发 QU 单播查询，不等组播轮询。
- 搜索阶段持有 10 分钟 CPU 唤醒锁；页面恢复时立刻重置发现节奏。
- MiShare 的 BLE 扫描强制 LOW_LATENCY、aggressive match、reportDelay=0；BLE 广播强制 LOW_LATENCY、高功率、100ms 间隔；原平台的回调、PHY、可连接等参数保留，Hook 失败时退回原生逻辑。
- radio 的 `OWLY_COALESCE_US` 从 250 降到 50，减少发现包和传输包的处理延迟。
- 蓝牙耳机音质在 AirDrop 工作期间仍可能受 WLAN/蓝牙共存影响；关闭开关后服务停止，不持续占用。

## 1.9.1 修复内容

- bridge-supervisor 解析小米互传 UID 失败：HyperOS 4 双开环境会返回 `uid:10129,1010129`，旧正则按行尾单数字匹配，结果为空，supervisor 每 60 秒退出，XosBridge 一直起不来。现在改为三级解析：`cmd package list -U`、`dumpsys package userId=`、应用数据目录所有者。
- 分享面板点击「与 Apple 设备互传」崩溃：旧代码在 trampoline 的 `onCreate` 前直接 `finish()` 并跳过原方法，MiShare 5.5.1 上抛 `SuperNotCalledException`。现在先让原生命周期执行完，再在 after 钩子里关闭。
- 小米互传 50402（5.4.2 系统底包）不在兼容列表，补进 50401/50402/50500/50501。
- 新增 `verify.sh`，使用前检查机型、profile、内核、校准、UID 解析、supervisor、XosBridge、LSPosed 和小米互传版本。

## 常见问题

- 模块显示自动停用：先看 Wi-Fi 是否打开、系统 OTA 是否改了原厂 WLAN 驱动、内核是否还在支持列表。日志在 `/data/local/tmp/xos/native/module.log`。
- 短按后台服务后 iPhone 搜不到：后台路径下 AWDL 可能返回 `SERVICE_UNAVAILABLE`，长按磁贴打开接收页再搜。
- 长按没打开接收页：检查 App 的 root 授权、小米互传是否被冻结。
- 蓝牙耳机音质下降：AirDrop 工作时 WLAN 和蓝牙共用射频，属于硬件共存；1.9.2 优先保证搜索速度，不再因蓝牙音频降速，关闭开关后服务停止。
- 装了 HyperChanger 等其他 hook 模块：不要让多个模块同时 hook 小米互传，尤其不要再叠加 trampoline 钩子。

## 文件

- 组合包：`release/Xiaomi-iPhone_Airdrop-3.2.0-combined.zip`
- 单独 APK：`release/Haotian-XOS-Compat.apk`
- 校验：`release/SHA256SUMS`
- 完整更新记录：`CHANGELOG.md`

## 源码和移植

仓库保留模块脚本、运行时、LSPosed 兼容模块 Java 源码、设备配置和打包工具。内核模块、三星固件、小米 ROM/驱动和小米互传 APK 不包含在内，需要按 `BUILD-MODULES.md`、`PORTING.md`、`firmware/README.md` 自行准备。

profile 框架支持多机型，但一个 ZIP 只对应一个机型。内核模块、原厂驱动、固件和符号 CRC 必须匹配；没有对应源码和内核配置时，改机型名没有用。具体字段见 `device/README.md`。

## 许可

基于 [AdenXie/pandora-airdrop](https://github.com/AdenXie/pandora-airdrop) 移植。许可见 `LICENSE` 和 `THIRD_PARTY_NOTICES.md`。替换无线电驱动和固件有风险，本项目不修改系统分区，重启后会恢复原厂状态。
