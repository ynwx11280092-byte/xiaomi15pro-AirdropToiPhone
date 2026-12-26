# 更新记录（人话版）

> 以前这些记录写得像提交日志，干巴巴的。这次全部改成大白话：每版都尽量说清楚“改了啥、为啥改、本人实测看到了啥”。
>
> 想先搞懂“为什么先接收预热、再搜索就能搜到苹果”，看这篇专题：**[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)**。每版的单独说明文件都在 **[release/notes/](release/notes/README.md)**。
>
> 说明：下面按版本从新到旧排。早期没留下独立说明文件的版本，这次也根据当时的 Git 提交和发布包补上了；`1.9.3`/`1.9.4` 只有过渡包、没有独立改动记录，放在各自的说明里如实注明。

---

## v3.2.0 - 2026-12-27：进“与iPhone互传”不再卡一下

**人话总结：** 3.1.0 的接收预热本身没问题，问题出在“判断 XOS 有没有在跑”的方法上；判断错了，热复用也会白等 4.5 秒，点完分享就像卡住一样。这版把判断修好，并且把冷启动预热改成不阻塞：接收先拿到无线电，页面马上打开，不再等 XOS 或 iPhone 查询。

### 卡顿到底卡在哪

3.1.0 里判断 XOS 是否热复用，是在 app 进程里读 `/sys/class/net/xos0`。SELinux 不让 app 读这个路径，所以结果永远是 `false`。本人实测抓到的现场：

```text
00:24:30.030  prewarm: start receive warmup before send page
00:24:34.590  prewarm: done xos=false iphoneSeen=false totalMs=4560
00:24:35.594  AirDropShareDialogActivity init
```

入口白白等了 **4.56 秒**，这就是“卡一下”的来源。它跟 MiShare 页面本身、跟无线电启动都没关系，是预热判断写错了。

### 这版怎么改

- 判断 XOS 改用 `getprop sys.xos.exclusive`（`1` 表示在跑），备用 `NetworkInterface.getByName("xos0")`；
- 热复用直接跳过预热，马上进发送页；
- 冷启动预热改成非阻塞：root 拉起接收 FGS → 等 500ms，让 `AirDropReceive` 先拿到 AWDL → 立刻打开发送页；XOS 在页面打开后继续启动；
- 接收先持有、发送再加入，仍然是 `{AirDropReceive=1, AirDropSend=1}`，`/Discover` 依然首次成功；
- 3.0.0 的缓存重放、失败拉黑、refresh 恢复、mDNS 记录全部保留。

### 本人实测

热复用入口（00:25）：

```text
00:25:31.344  prewarm: xos already active, skip receive warmup
00:25:31.882  AirDropShareDialogActivity init
00:25:31.906  REPLAY 成功缓存 len=209
00:25:32.736  /Discover OK
00:25:32.738  Peer discovered        ← 页面 init 到发现 0.86 秒
```

冷启动入口（00:27）：

```text
00:27:13.851  prewarm: receive requested, launch send page after 782ms
00:27:14.173  acquire(AirDropReceive)  ← 接收先拿到 AWDL
00:27:14.342  AirDropShareDialogActivity init
00:27:18.126  XOS ready for AirDropReceive
00:27:18.128  acquire(AirDropSend)，holders={AirDropReceive=1, AirDropSend=1}
00:27:19.619  REPLAY 成功缓存
00:27:19.797  /Discover OK
00:27:19.800  Peer discovered        ← 首次尝试成功，successCount=17
```

之后本人实测两次从相册真实点分享入口（00:28）：

```text
00:28:26.097  prewarm: xos already active, skip
00:28:26.335  发送页 init
00:28:28.114  Peer discovered           ← init 后 1.18 秒

00:28:32.971  prewarm: xos already active, skip
00:28:33.200  发送页 init
00:28:33.625  /Discover OK
00:28:33.627  Peer discovered           ← init 后 0.43 秒
```

### 现在的手感

- 热复用：点完约 0.2～0.3 秒页面出来，0.4～1.2 秒发现；
- 冷启动第一次：页面约 1 秒出来，XOS 无线电启动还要 3.5～4.4 秒，页面会显示搜索中；这是硬件启动时间，不是入口卡死；
- 关闭磁贴后 Wi-Fi 恢复，成功缓存保留。

---

## v3.1.0 - 2026-12-27：把“先开接收页、再回搜索页”这套操作自动化了

**人话总结：** 本人实测发现：iPhone 正在搜小米时，先打开小米“等待被苹果搜索”的接收页，等一会儿，再回到小米搜苹果的发送页，就能稳定搜到 iPhone。这版把这套顺序写进了 `ShareSendActivity`，不用再手动开接收页；同时第一次把“为什么这样能成”在日志上对上了。

### 本人实测发现的土办法

操作顺序：

1. iPhone 解锁，隔空投送面板打开，停在搜索界面；
2. 小米先打开接收页（长按磁贴/等待被搜索），让 iPhone 看见 Xiaomi；
3. 等几秒；
4. 返回，从分享入口进发送页；
5. iPhone 就出来了。

00:12 那轮日志把过程记得很清楚：

```text
00:12:30.782  acquire(AWDL, AirDropReceive)
00:12:35.300  probe ready on xos0
00:12:36.031  iPhone 发来 _airdrop._tcp.local 查询
00:12:41.642  REPLAY 成功缓存 len=209
00:12:43.931  REPLAY
00:12:43.936  native peerFound
00:12:44.190  sendDiscover result=a.r1      ← 0.26 秒，成了
```

### 为什么管用（详细原理）

这部分是重点，展开说：

**第一步，接收态先让 iPhone “看见”小米。** 开接收页后，小米互传会起 `AirDropReceive`、`AirDropServer`（在 xos0 上监听）、NSD 广告和 BLE 广告，XOS 上小米是接收方。iPhone 的隔空投送面板这才有机会把 Xiaomi 列出来，并开始发 `_airdrop._tcp.local` 查询。本人实测里，接收态一开，iPhone 的查询经常几秒内就到。

**第二步，切到发送页，接收和发送可以一起持有 AWDL。** 日志里能看到：

```text
AwdlManager: acquire(AirDropSend, sender=true),
             firstHolder=false,
             holders={AirDropReceive=1, AirDropSend=1}
```

也就是接收侧没被全部关掉，小米在 iPhone 眼里还在；同时发送侧的 `RawMdnsBrowser` 和我们的 mDNS 探测也起来了。iPhone 已经处于“看见 Xiaomi、正在搜它”的状态，更容易回包；缓存重放再把成功过的 mDNS 应答喂给原生解析器，`Peer found` 很快出现，接着 `/Discover` 连 iPhone 的 8770 端口，返回 200 就 `Peer discovered`。

**为什么只开发送页经常不行？** 发送态没有接收侧 `AirDropServer` 和 NSD 广告，iPhone 面板不一定把小米列出来，也不一定在搜索状态；就算 mDNS 看见，`/Discover` 也可能 `CONNECT_TIMEOUT`/`CONNECT_FAILED`。而接收态把“被发现”这一步先做了，发送态只负责“去问、去连”，命中率自然高很多。

**为什么不是玄学？** 因为日志能对上：接收先持有、iPhone 先查询、发送加入、`/Discover` 成功。当然，iPhone 锁屏、面板关了、仅联系人、所有人过期时，它照样不会回；这种情况模块也变不出戏法。

更完整的原理、失败对照表和实测数据表，见 **[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)**。

### 这版自动做了什么

- 冷启动（XOS 没在跑）时，`ShareSendActivity` 先 root 拉起接收前台服务；
- 等 XOS/AirDropReceive 就绪，并监听 iPhone 的 `_airdrop._tcp.local` 查询（Hook 收到后在主进程发广播，`ShareSendActivity` 监听）；
- 收到查询后短暂等待，再切发送页；最多等 4.2 秒，2.5 秒内没看到查询也会继续，不会卡死；
- 热复用/有缓存时跳过预热；
- 页面打开后缓存重放 + 正常 mDNS 查询 + `/Discover`。

### 本人实测

00:18 自动版：

```text
00:18:22.793  XOS ready for AirDropReceive
00:18:23.350  iPhone 查询 _airdrop._tcp.local
00:18:23.108  acquire(AirDropSend)，holders={AirDropReceive=1, AirDropSend=1}
00:18:24.283  Peer found（缓存重放）
00:18:24.875  /Discover TCP connected
00:18:25.333  /Discover OK
00:18:25.336  Peer discovered（attempt 1，无失败重试）
```

页面→发现 2.29 秒，refresh 恢复后持续到 #10（10.8 秒），successCount=7，没掉设备。

### 当时留下的副作用（3.2.0 已修）

3.1.0 用“等 XOS/iPhone 查询”的方式做预热，入口会先等；再加上 XOS 热复用判断写错，就变成了每次白等 4.5 秒。这个在 3.2.0 修掉了，见上面。

---

## v3.0.0 - 2026-12-27：发现子系统大重构，mDNS 记录 + 成功缓存 + 自动恢复

**人话总结：** 之前搜索是“问出去就看命”，这版开始把每次 mDNS 应答、每次 `/Discover` 成功/失败都记下来；成功过的包能下次直接重放；旧端点连不上会自动拉黑、清缓存、重新发一轮查询；成功后还会把刷新续上，防止 9.5 秒掉设备。

### 改了啥

- 新增 `MdnsStore`：持久化 Apple mDNS 记录，字段包括完整应答包、对端、qname、`successCount`、`failCount`、`blockedUntil`、`replayCount`；文件写两处：
  - `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log`
  - `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns-success.json`
  - logcat tag：`HaotianMdns`。
- 新增 `MdnsNativeHooks`：
  - `a.b0.h`：只记 Peer found 日志，不再误当成功；
  - `a.b0.g`：记 Discover 结果；
  - `AirDropClient.a(int, Exception, long)`：失败回调；
  - `AirDropClient.sendDiscover`：返回非空 `a.r1` 才算真成功。
- 成功缓存何时写入：只有 `/Discover` 成功才标成功；Peer found 只算 mDNS 层看见。
- 页面打开：冷启动等 XOS 1.5 秒 settle（期间 iPhone 查询排队，settle 结束补发单播），然后重放成功缓存；热页面直接复用。
- 失败恢复：`CONNECT_TIMEOUT`/`CONNECT_FAILED` → 拉黑 60 秒、清 `lastResp`、立刻新查询 burst、原生自动重试；成功后恢复 refresh。
- 过滤：只认 `_airdrop._tcp.local`、必须有 answer 且 TTL>0；剔除 `_applicationServicePairing`、goodbye、空应答、旧版本非 AirDrop 记录。
- 修复：成功回调早于应答入库（pending success）、非 AirDrop 包覆盖缓存、goodbye 被当刷新重放、peer 带前导 `/` 触发 DNS 查询卡 20 秒、重放里的单播阻塞 5～20 秒、onPause/onStop 钩子、XOS 网络重绑、诊断模式热循环/刷屏。

### 本人实测

- 00:12:43.931 重放成功记录（age=40s）→ 43.936 peerFound → 44.190 `sendDiscover result=a.r1`：**0.26 秒**，successCount=6；
- 00:10:52.083 旧端点 `CONNECT_TIMEOUT` → 拉黑 60 秒 + 新 burst → 52.947 attempt 2 `/Discover OK`，约 1.5 秒恢复；
- 00:09:39 重放后 `mdnsToDiscoveredMs` 93ms；
- 页面关闭后 refresh 继续到 #20（age=26 秒），不再出现 9.5 秒掉设备；
- 23:21 热复用 0.17s / 0.43s / 0.20s。

### 注意

- iPhone 侧要求：解锁亮屏、自动锁定 5 分钟/永不；选完“所有人（10分钟）”后重新打开并停留隔空投送面板；小米发送页打开时 iPhone 才能看到 Xiaomi。
- iPhone 完全不回包时（`extQuery=1, extResp=0`），模块没法强迫它回；缓存重放能覆盖“端点还活着”的情况，端点死了会走失败恢复。
- iPhone→Xiaomi 接收路径没做大的改动。

---

## v2.2.7 - 2026-12-26：冷启动 `/Discover` 与后台查询收尾

**人话总结：** 这版把“第一次为什么 30 秒不出现”和“切后台还在发查询”两件事收了尾。

- 23:21 本人实测热复用：页面→Peer discovered **0.17s / 0.43s / 0.20s**；23:01 那轮稳 91 秒（refresh 77 次，silentMs=27）。
- 23:22 冷启动复现：mDNS 已经拿到 iPhone 应答，但 `/Discover` 先 `LINK_ERROR`、再 `CONNECT_FAILED`，然后 `AirDropService` 休眠 30 秒。处理：冷启动等 XOS settle 1.5 秒再主动查询；settle 期间收到 iPhone 查询仍先单播回问（排队，settle 结束补发）。
- 23:26/23:36/23:38/23:39 多次日志：iPhone 只发 1 个查询，对我们的 130+ 次查询 0 应答；passive 模式（q=0）证明原生 `RawMdnsBrowser` 不主动查询，必须我们主动问，且 iPhone 得保持亮屏+隔空投送面板停留。
- 修 `onPause/onStop` 钩子：这俩是 protected，之前用 `getMethod` 静默失败，切后台还在发查询；改成沿父类找。实测按 Home 后立刻 `page paused`，q 冻结（13→13）。
- 修诊断模式 0/2 的热循环和日志刷屏。

---

## v2.2.2 - 2026-12-26：只在前台查 + 网络重绑（实测稳）

**人话总结：** iPhone 一旦回包，发现其实很快；这版把“什么时候该查、XOS 换网后别绑旧 socket”修好。

- 23:01:24 本人实测 iPhone 应答：RawMdnsBrowser 5ms Peer found，466ms Peer discovered；mDNS 重放 77 次，91 秒没被 eviction。
- 失败日志：iPhone 发来 `_airdrop._tcp.local` 查询，但对我们的查询 0 应答；iPhone 面板能看到小米 ≠ iPhone 接收侧是所有人。
- 修 XOS 重绑后探测 socket 绑旧 network（日志里 14 次 `Network is unreachable`）；检测到 network 变化 500ms 内重启探测。
- mDNS 查询改为**只在发送页前台时发**：前 2 秒 300ms 单播 / 500ms 组播，随后 0.8/1.5/3/5/8 秒退避；页面关闭/接收页 q 归零，但无线电和监听保持。实测打开 15 秒 q=28（之前 10 秒 205 次）。
- 收到 iPhone 查询 2～6ms 内直接单播 QU。
- 新增诊断开关 `haotian_mdns_probe`（1 完整 / 2 只监听扇出 / 0 仅原生）。

---

## v2.2.0 - 2026-12-26：第二次、第三次搜索复用热无线电

**人话总结：** 慢主要慢在 XOS 冷启动，不是 mDNS 查询。这版让发送页关掉后无线电别急着释放，下次直接复用。

- 本人实测 XOS 冷启动 `startDomestXOsComm` → `XOS started` 约 7.3 秒；mDNS 应答 53ms，`/Discover` 0.7 秒。
- 发送页关闭后 warm 保持：send mode 下拦截 `AirDropShareBridge.stopDiscover/releaseDiscoverAuthorization`，保留 xos0、RawMdnsBrowser、mDNS 探测；再次分享直接复用热无线电。
- 跨进程 send mode：页面广播给 MiShare 主进程（只主进程注册 receiver），Settings.Global 兜底。
- mDNS 应答重放上限从 30 秒延长到 180 秒；页面关闭期间也继续刷新，避免已发现设备被踢。
- 关闭磁贴仍是唯一收尾：重置 send mode、force-stop MiShare、结束无线电、恢复 Wi-Fi。
- 本人实测：页面关闭后 ex=1、xos0 保留；再次打开页面 0.5 秒内到位，`startDiscover` 0.4 秒内重新获取授权，不再重新等 7 秒 XOS。

---

## v2.1.0 - 2026-12-26：不点一次就杀一次 MiShare 了

**人话总结：** 之前第一次分享老失败、第二次才好，根因是点击入口时 root `pm enable` 把 MiShare 杀了；新进程的 discovery 回调直接死掉，页面开着也 0 次探测。还有“搜到了 9.5 秒又消失”的 eviction。这版把这两件事一起处理。

真实复现日志（22:12:11–22:13:10）看到的：

1. 点击入口的 root `pm enable` 让系统杀掉 MiShare（日志 `Killing ... change com.miui.mishare.connectivity`）；UI 进程 0.5 秒内被 SIGTERM，回调 `onCallbackDied`；页面开了 23 秒但 0 次 mDNS 探测；
2. 成功那轮：收到 iPhone 应答、Peer found、Peer discovered 后，iPhone 没再应答，9.5 秒后 `Peer quiet` + TCP 探活失败被踢；
3. 慢在 discovery 启动：页面打开到 xos0/RawMdnsBrowser 就绪要 10 秒左右；一旦开始查询，466ms 就收到应答，1.1 秒完成 `/Discover`。

改动：

- trampoline 常开 + IntentResolver 过滤重复入口（日志 `hid MiShare AirDrop duplicate target`，截图只剩「与iPhone设备互传」）；点击不再切换组件、不再杀 MiShare；
- 缓存最后一次 mDNS 应答，每 1.2 秒重放（当时最多 30 秒），防止 9.5 秒静默 eviction；
- 开机/更新/关磁贴改成确保 trampoline 启用，重复项交给解析器隐藏。

---

## v2.0.6 - 2026-12-26：搜索优化与概率闪退

**人话总结：** 这版确认发送模式没有 BLE 扫描，Apple 发现主要靠 mDNS；于是把力气花在 mDNS 上，顺手压住偶发闪退。

- 发送模式只有 `AirDropBleAdvertiser`（广播，不扫描）、`RawMdnsBrowser` 和我们的探测；日志全是 `fanout=0`、`clearDiscoveredPeers: cleared 0`，没有外部 Apple mDNS 包，只有历史缓存。
- 最近对端列表（最多 6 个、15 分钟过期、持久化），对每个对端发 QU 单播；组播改为 80/200/400/800ms 阶梯，降低被 iPhone 限流的概率；TTL/HOPS 保持 255；增加外部 rx 日志。
- 概率闪退：拦截 MiShare DisableManager 在发送页期间禁用入口；入口启动改 100ms 重试；file:// 分享走 root 兜底，避免 FileUriExposedException。

---

## v2.0.5 - 2026-12-26：Android 17 上隐藏入口不生效

**人话总结：** `pm disable-user` 在 Android 17 上返回 state=3，被 PackageManager 判非法，禁用实际没生效；换成 `pm disable`（state=2）才真正管用。

- BootReceiver 加 `MY_PACKAGE_REPLACED`，APK 更新/开机都重新隐藏 MiShare 自带入口；
- 投送启动写时间戳（`haotian_share_launch`），Hook 只在 20 秒窗口放行，其余时间自动隐藏；
- 关磁贴、TileOffActivity 收尾也禁用 trampoline，避免投送中关磁贴后入口残留；
- 本人实测：`pm disable` 输出 `new state: disabled`，组件进入 disabledComponents；分享面板只剩一个入口。

---

## v2.0.4 - 2026-12-26：点进“与iPhone设备互传”就闪退

**人话总结：** 2.0.3 在发送页 `onResume` 就把 trampoline 禁用，MiShare 发现入口不可用会立刻关页；改成发送页打开期间保持启用、拦住 MiShare 的禁用，页面真正销毁后再隐藏。

- 本人实测：从入口进入后连续 5.6 秒轮询都是 `AirDropShareDialogActivity`，页面稳定停留；分享面板仍只有一个 AirDrop 入口。

---

## v2.0.3 - 2026-12-26：分享面板只留一个入口

**人话总结：** 把 MiShare 自带的「与Apple设备互传」藏掉，只保留「与iPhone设备互传」；MiShare 想重新启用会被 Hook 拦，解析器侧再加一层过滤兜底。

- 做法：`AirDropShareTrampolineActivity` 保持禁用；Hook 拦住重新启用；从我们的入口投送时临时启用，发送页打开后再禁用；IntentResolver 侧过滤（需 LSPosed 作用域含系统分享）。
- 检查当时日志：没有成功发现 Apple 的记录，`fanout=0`、`clearDiscoveredPeers: cleared 0`；接收页 68 个 rx 包全是本机回环，没有外部 Apple mDNS 包；唯一历史缓存地址 `fe80::34ec:6fff:feee:5750`。

---

## v2.0.2 - 2026-12-26：mDNS TTL 255 与返回键

**人话总结：** 小米搜不到 Apple 的一个硬伤：自建 mDNS 查询没设组播 TTL/HOPS，默认 1，被 iPhone 的 mDNSResponder 丢了；改成 255 后至少包能送到。

- 修发送页侧边返回/返回键无效：MiShare 空闲自动 finish 仍拦，但本人实测主动返回（返回键、侧滑、predictive back）放行；日志 `allow send page finishAfterTransition for user back`，页面正常关闭。
- 当时还没在 iPhone 在线状态下确认搜索列表结果，只确认 TTL 日志和返回行为；后面版本才把“iPhone 回包”跑通。

---

## v2.0.1 - 2026-12-26：分享入口不见了，补个兜底

**人话总结：** MiShare 空闲时把 trampoline 禁用了，分享面板里就没有发送入口；这版加了我们自己的入口「与iPhone隔空投送」（`ShareSendActivity`），并让 Hook 拦住 MiShare 的禁用、在进程启动/开机时重新启用。

- 本人实测：trampoline 处于禁用状态时，从「与iPhone隔空投送」进入，能 root 重新启用并打开 `AirDropShareDialogActivity`；分享面板查询 SEND 能解析到 `org.haotian.xoscompat/.ShareSendActivity`。
- 发送模式仍受 finish 拦截保护；关磁贴仍 force-stop MiShare/AirDropService 并结束无线电。

---

## v2.0.0 - 2026-12-25：直接投送、不弹选择，关磁贴才收尾

**人话总结：** 把“投送/接收”选择通知和压暗层拿掉，点「与 Apple 设备互传」直接进发送页；发送中不自动关，直到手动关磁贴；接收等待改成 60 秒无传输才自动关。

- 去掉选择通知/压暗层，只保留 MiShare 自己的传输过程通知；主动投送期间拦截发送页 finish/finishAfterTransition，直到关磁贴才 root 停止 MiShareService/AirDropService、force-stop 小米互传、结束无线电、恢复 Wi-Fi。
- 搜索提速：mDNS 30/60/100/180ms 阶梯，每个节拍发 QU 单播，扇出 50 次/秒、重复抑制 400ms；唤醒锁 30 分钟。
- 传输提速：TCP 收发缓冲 32MB、`tcp_limit_output_bytes` 4MB、BBR + fq；继续关 Wi-Fi 省电、txqueuelen 4000、OWLY 合并 50µs。
- 修打包：runtime 脚本按 LF 算 hash，避免 Windows CRLF 导致 `installation.sha256` 校验失败；旧校准时间不再被反复加引号（normalize 幂等）；`build.ps1` 不再被 javac stderr 中断。
- 移除不再用的 ChoiceDimActivity、ChoiceReceiver、FocusNotifier、AirDropActionActivity、PendingShare、AirDropNotifier、HyperIslandCompat、WarmupReceiver。
- 本人实测：分享面板直接进发送页，无选择通知；投送中页面 finish 被拦；关磁贴后无 MiShare 进程、无 xos0、`sys.xos.exclusive=0`；模块 2.0.0 刷入后 verify FAIL=0 WARN=0。

---

## v1.9.5 - 2026-12-20：开关、磁贴与自检收尾

**人话总结：** 把磁贴冷启动、点击去抖、唤醒锁、50502 兼容、校准时间戳、verify 误报和磁贴残留收了一遍尾。

- MiShare 没运行时短按磁贴打不开：root 改 `start-foreground-service`，Hook 在 `MiShareService.onStartCommand` 统一登记 AirDrop 启动、唤醒锁和空闲监控。
- 控制中心一次点击下发两次导致刚开就关：磁贴加 800ms 去抖。
- 发现阶段唤醒锁被 mDNS 等待循环提前释放：修掉。
- 兼容小米互传 50502；旧 `calibration.env` 时间戳没引号导致 `09:10:08: not found`：读取前自动补引号。
- 修 `verify.sh` 固件路径、binder 服务名误报（实际注册名 `IDomesticXOsComm`）。
- 加 36 秒空闲 Alarm 兜底（PageStateReceiver + AlarmManager），MiShare 先退时磁贴也能熄灭。
- 本人实测：关闭状态无 MiShare 进程、无 xos0、`sys.xos.exclusive=0`；开启后进入会话，30 秒无传输自动关闭并清理磁贴；verify FAIL=0 WARN=0。

---

## v1.9.2 - 2026-12-20：蓝牙耳机连着时搜索也能快

**人话总结：** 以前蓝牙耳机一连接，搜索就明显变慢（旧逻辑 2 秒后降到 1～5 秒一次）；这版取消降速，把发现节奏和 BLE 参数拉满，关开关就停，不产生后台任务。

- 蓝牙耳机连接后不再降速：前 2 秒 40ms、2～5 秒 80ms、5～15 秒 150ms、之后 250ms；响应扇出上限 10 次/秒提到 30 次/秒。
- 缓存到 iPhone 地址后每个节拍都发 QU 单播；页面 resume 立即重置发现节奏；搜索期间持 10 分钟唤醒锁。
- MiShare BLE 扫描强制 LOW_LATENCY + aggressive；BLE 广播强制 LOW_LATENCY、高功率、100ms 间隔；Hook 失败保持原生行为。
- radio 合并延迟 `OWLY_COALESCE_US` 从 250 降到 50。
- 蓝牙音质在 AirDrop 期间仍可能受 WLAN/蓝牙共存影响；关开关后服务停。

---

## v1.9.1 - 2026-12-07：双开 UID、崩页与自检

**人话总结：** 修 XosBridge 起不来、trampoline 崩页、50402 不识别，并加了使用前检查脚本。

- 修 XOS Bridge 起不来：HyperOS 4 双开环境 `cmd package list -U` 返回 `uid:10129,1010129`，旧正则按行尾单个数字匹配到空，supervisor 每 60 秒退出。现在按 `cmd package list -U`、`dumpsys package userId=`、应用数据目录所有者三级解析。
- 修分享面板点「与 Apple 设备互传」崩溃：旧代码在 trampoline `onCreate` 前直接 finish 并跳过原方法，MiShare 5.5.1 抛 `SuperNotCalledException`；现在先跑原生命周期，再在 after 钩子里关。
- 兼容列表补 50402（50401/50402/50500/50501）。
- 新增 `verify.sh`：检查机型、profile、内核、校准、UID、supervisor、XosBridge、LSPosed 和小米互传版本。

---

## v1.9.0 - 2026-12-07：换机型别硬套

**人话总结：** 加 profile 自动检测和通用固件/频点配置，避免换机型时把 haotian 的配置和内核模块硬套上去；部分 root 管理器缺 `set_perm` 也能装。

- 找不到当前机型配置时安全停用；
- 固件文件名、AWDL 频点不再写死，改由 profile 配置；
- 修缺少 `set_perm` / `set_perm_recursive` 时安装失败。

---

## v1.8.1 - 2026-12-02：磁贴跟着页面走，30 秒空闲自动关

**人话总结：** 以前没主动用 AirDrop 磁贴也会亮、离开页面不灭；这版改成页面生命周期驱动，30 秒没真实流量就收尾。

- 磁贴跟随接收/发送页面，重启强制关闭；
- 按 xos0 字节数判断，30 秒无真实流量自动关磁贴、会话和页面；
- 蓝牙耳机播放时打开页面搜索变慢：前 2 秒保持满速，之后才降后台查询频率。

---

## v1.8 - 2026-12-01：OTA 后自动重新校准

**人话总结：** 系统 OTA 改了原厂 WLAN 驱动，模块会直接停用；同内核 OTA 改成自动重新校准，同时修了磁贴开关的几个毛病。

- 修短按关闭磁贴误报“小米互传无响应、请授权 root”：不再用 `am` 退出码判断，改读固定成功标记；
- 修长按接收页偶尔打不开：同时匹配 `topResumedActivity` 和 `ResumedActivity`，确认页面在前台再结束；
- 修磁贴莫名自动开启：页面生命周期驱动，并清理开机状态。

---

## v1.55 - 2026-11-25：图标、压暗层和选择通知

**人话总结：** 这版当时在修观感和选择通知；后来 2.0.0 把压暗层/选择通知拿掉了，只保留历史记录。

- QS 磁贴全彩图标被系统着色异常 → 透明背景单色图案；
- 分享面板跳转生硬 → 加压暗层和投送/接收选择通知；
- HyperIsland 下选择通知不显示 → 加标准通知渠道兼容；
- 兼容 OS4.0.4.0 / OS4.0.5.0 的驱动/固件差异。

---

## v1.0.5 - 2026-11-23：一个组合 ZIP 装完

**人话总结：** 以前模块和兼容 APK 要分开装，容易漏；这版合成一个组合 ZIP，并给小米互传版本不匹配时加了白名单和基础 Hook 回退。

- 首次安装只需刷一个 ZIP；
- 小米互传版本不在白名单时，Hook 不至于直接全失效，有基础回退。

---

## v1.0.0 - 2026-11-22：第一次能用的版本

**人话总结：** 在小米 15 Pro 上第一次跑通 iPhone 隔空投送的接收和发送：内核模块 + LSPosed 兼容 APK + KernelSU 模块 + 文档，有了一个能装、能用的起点。后面所有版本都是在这上面踩坑、修坑、提速。

---

## 两个过渡包和旧版安装包

- `1.9.3`、`1.9.4` 是 1.9.2 到 1.9.5 之间的过渡构建，没有单独留下改动说明；包和 SHA256 记在 [release/notes/README.md](release/notes/README.md)，具体修复并入 `1.9.5`。
- 历代组合 ZIP 体积都在 11MB 左右，仍留在本地的 `archive/legacy/`（仓库里不重复存大包）；仓库收录的是**每版的更新说明、SHA256 和完整更新记录**：
  - 每版单独说明：[release/notes/](release/notes/README.md)
  - 完整更新记录：本文件
  - 原理专题：[docs/receive-prewarm-principle.md](docs/receive-prewarm-principle.md)
