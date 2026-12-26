# 为什么“先接收预热、再搜索”能把 iPhone 搜出来（通俗讲解 + 原理）

> 这篇把 3.0.0～3.2.0 的搜索成功率优化讲透。
>
> 先把结论放这儿：**iPhone 的隔空投送不是“小米一问，它就一定答”。它得先看见小米、进入搜索/被发现状态，才更愿意回应。** 先开接收态，就是让 iPhone 先看见小米；再切到发送页去问它，命中率就高很多。3.1.0 把这套操作自动化，3.2.0 又把入口的白等 4.5 秒修掉了。
>
> 本文里的“本人实测”都是这台小米 15 Pro（haotian / 2410DPN6CC，HyperOS，Android 17）上的真实日志，不是纸上推演。

---

## 1. 先把几个词说明白

不堆缩写，先用平时说话的方式把每一步在干嘛讲清楚：

| 名词 | 它在干什么 |
|---|---|
| **XOS / AWDL** | 小米和 iPhone 之间点对点的那条“无线电专线”。AirDrop 的发现和传输都跑在它上面。**最耗时的是它冷启动**：本人实测多次在 3.5～7.3 秒。 |
| **AirDropReceive** | 小米的“等待被苹果搜索”接收态。会起接收服务、AirDropServer，并做 NSD/BLE 广告。 |
| **AirDropSend** | 小米的“搜苹果/发文件”发送态。RawMdnsBrowser、mDNS 探测和 `/Discover` 都在这个状态下跑。 |
| **AirDropServer** | 接收侧 TCP 服务，监听在 `xos0` 上（实测端口 32843 这类），iPhone 发文件时来连它。 |
| **NSD / BLE 广告** | 小米告诉周围“我这儿有个 AirDrop 设备”的两条路。接收页/接收态会开这些广告；发送态只有 `AirDropBleAdvertiser`，没有接收侧那套服务和 NSD 广告。 |
| **`_airdrop._tcp.local`** | Apple 的 mDNS 服务名。iPhone 的隔空投送面板在搜小米时，会往 `ff02::fb:5353` 或对端地址发这个查询。 |
| **RawMdnsBrowser** | 小米互传里原生的 mDNS 解析器。它把收到的 Apple mDNS 应答解析成 `Peer found`，再交给上层去连 `/Discover`。 |
| **Peer found** | 原生 mDNS 解析器已经认出“有个 Apple 设备”。**注意：这只代表 mDNS 层面看见了，不代表已经连上。** |
| **`/Discover`** | 小米用 AirDropClient 去连 iPhone 的 AirDrop 端口（实测 8770），确认对方是谁、能不能发。连上并返回 200 才算真成功。 |
| **Peer discovered** | `/Discover` 成功、设备真正出现在发送页列表里。 |
| **Peer quiet / eviction** | 小米原生发现逻辑约 9.5 秒收不到新的 mDNS 刷新，就会判“安静了”，再做 TCP 探活；探活失败就把设备踢掉。这就是“搜到了又消失”的常见原因。 |
| **mDNS 成功缓存** | 3.0.0 新增：把真正 `/Discover` 成功时对应的那条 Apple mDNS 应答存下来，下次打开页面直接重放给原生解析器。 |

---

## 2. 只点“与iPhone互传”时，为什么经常搜不到？

只开普通发送页时，小米这边大概是：

1. 启动 XOS，`AirDropSend` 持有 AWDL；
2. 起 `AirDropBleAdvertiser`、`RawMdnsBrowser` 和我们的 mDNS 探测；
3. 我们主动发 `_airdrop._tcp.local` 查询，iPhone 如果愿意回，就 `Peer found` → `/Discover` → `Peer discovered`。

问题在于，这里**少了一整套“接收侧”的东西**：

- 没有 `AirDropReceive`；
- 没有 `AirDropServer`；
- 没有接收侧 NSD/BLE 广告；
- iPhone 的隔空投送面板不一定已经把小米列出来，也不一定进入了“正在搜索小米”的状态；
- 再加上 XOS 冷启动本身要 3.5～7.3 秒，冷启动后立刻 `/Discover` 还容易 `LINK_ERROR` / `CONNECT_FAILED`；
- 就算 mDNS 已经看见 iPhone，只要 iPhone 不回包，或者 `/Discover` 连不上，页面就一直空着；
- 好不容易连上，如果刷新没跟上，9.5 秒后还会被 MiShare 自己踢掉。

本人实测抓到的几种失败样子，很有代表性：

```text
ext query qname=_airdrop._tcp.local from=fe80::600b...      ← iPhone 确实来问过
extResp=0                                                    ← 但我们问了 130+ 次，它一次没回
```

```text
mDNS 已经 Peer found，但 /Discover: LINK_ERROR / CONNECT_FAILED
然后 AirDropService 休眠 30 秒                                ← 第一次搜索长时间不出现
```

```text
Peer discovered 之后 ~9.5 秒
RawMdnsBrowser: Peer quiet silentMs=9427
→ 设备从列表消失                                              ← “搜到了又没了”
```

所以，**搜索不稳定不是一个点的问题**，是“iPhone 愿不愿意答、XOS 什么时候好、`/Discover` 能不能连、连上后刷新能不能续上”这一整条链的问题。

---

## 3. 本人实测发现的“土办法”

这个办法是本人实测摸出来的，之前一直没想明白为什么：

> 当苹果正在搜小米时，先打开小米的“等待被苹果搜索”的接收页，等一会儿，再返回/进入小米搜苹果的发送页，就能搜到苹果设备。

翻译成操作就是：

1. iPhone 解锁，隔空投送面板打开，停在搜索界面；
2. 小米这边先打开接收页（长按磁贴，或“等待被搜索”页面），让 iPhone 先在面板里看见 Xiaomi；
3. 等几秒；
4. 返回，再从相册/文件分享进“与iPhone互传”发送页；
5. 发送页里就能出来 iPhone。

本人实测的时间线里，最直观的一幕是 00:12 这轮：

```text
00:12:30.782  acquire(AWDL, AirDropReceive)       ← 接收页先起来
00:12:35.300  probe ready on xos0
00:12:36.031  iPhone 发来 _airdrop._tcp.local 查询  ← iPhone 已经在搜小米
00:12:41.642  REPLAY 成功缓存 len=209              ← 切到了发送页
00:12:42.427  probe ready（热复用）
00:12:43.931  REPLAY
00:12:43.936  native peerFound
00:12:44.190  sendDiscover result=a.r1             ← /Discover 成功，0.26 秒
```

也就是说：**先让 iPhone 看见小米，再从小米这边去连它**，成功率完全不一样。

---

## 4. 为什么“先接收、再搜索”管用？（详细原理）

> 先说清楚：iPhone 内部状态我们读不到，所以下面是从小米侧日志、AWDL 持有者和实际结果反推出来的最合理解释；不吹成“苹果源码级结论”，但每一步都能在日志里对上。

### 4.1 第一步：接收态先把“被看见”这件事干了

打开接收页（或我们自动拉起接收前台服务）后，小米互传会做这些事：

```text
WirelessArbiter: acquire(AWDL, AirDropReceive)
AwdlManager: XOS started on ch149 (sender=false)
AirDropServer: Server listener bound to xos0 port=32843
NSD advertiser rebound to xos0 network
AirDropBleAdvertiser: BLE advertising started
```

这时：

- 小米在 XOS/AWDL 上是**接收方**；
- `AirDropServer` 在监听，iPhone 如果发文件能直接连；
- NSD/mDNS 和 BLE 广告都在说“我是 AirDrop 接收设备”；
- iPhone 的隔空投送面板这才有机会把 **Xiaomi** 列出来，并开始往 `_airdrop._tcp.local` 发查询。

本人实测里，接收态一开，iPhone 的查询经常几秒内就到（00:12:36、00:18:23、00:27:18 都是这种）。**这一步是整个成功率的地基：先让 iPhone 看见你。**

### 4.2 第二步：切到发送页，不是“把接收全关掉”

从接收切到发送时，小米互传会：

```text
AwdlManager: acquire(AirDropSend, sender=true),
             firstHolder=false,
             holders={AirDropReceive=1, AirDropSend=1}
```

注意！**接收和发送可以同时持有 AWDL**，不是非此即彼。这时候：

- 接收侧的广告/服务还在，iPhone 仍能看见小米；
- 发送侧的 `RawMdnsBrowser` 和我们的 mDNS 探测也起来了；
- iPhone 已经处于“我看见了 Xiaomi、正在搜它”的状态，更容易对查询给出应答；
- 我们的缓存重放再把曾经成功过的 mDNS 应答喂给原生解析器，`Peer found` 很快出现；
- 接着 `/Discover` 通过 `xos0` 去连 iPhone 的 8770，成功返回后就是 `Peer discovered`。

00:18 那轮就是完整链路：

```text
00:18:22.793  XOS ready for AirDropReceive（接收先持有）
00:18:23.047  AirDropShareDialogActivity init
00:18:23.108  acquire(AirDropSend)，holders={AirDropReceive=1, AirDropSend=1}
00:18:23.350  iPhone 查询 _airdrop._tcp.local
00:18:24.283  Peer found（缓存重放）
00:18:24.875  /Discover: TCP connected
00:18:25.333  /Discover OK
00:18:25.336  Peer discovered（首次尝试就成功，页面打开到发现 2.29 秒）
```

### 4.3 反过来，为什么只开发送页经常不行？

- 发送态没有接收侧 `AirDropServer` 和 NSD 广告，小米在 iPhone 眼里不一定“在线”；
- iPhone 面板可能压根没把小米列出来，或者已经退出搜索状态；
- 就算它回 mDNS，Apple 端的 `/Discover` 也不一定愿意连（尤其接收策略、锁屏、面板关闭时）；
- 缓存重放能让原生先 `Peer found`，但如果 iPhone 端点已经不通，`/Discover` 会 `CONNECT_TIMEOUT`；这时候需要重新让 iPhone “醒过来”；
- 冷启动时 XOS 还没稳定，直接 `/Discover` 容易 `LINK_ERROR` / `CONNECT_FAILED`。

**一句话：接收态负责“让 iPhone 看见小米并进入状态”，发送态负责“去问、去连”。先接收再发送，就是先递名片再握手。**

### 4.4 为什么不是 100% 玄学？

- 只要 iPhone 正在搜小米、面板没关、亮屏、接收侧允许，这套顺序的命中率很高；本人实测 3.1.0/3.2.0 里多次是**第一次 `/Discover` 就成功**。
- 但 iPhone 如果锁屏、面板收了、切了“仅联系人”、或者 AirDrop 的“所有人（10分钟）”过期了，小米这边再怎么发查询都没用。这个不是模块能强制的。
- 所以“100%”更准确的说法是：**在 iPhone 确实处于可被发现的搜索状态下，把小米这一侧做到尽量不拖后腿、尽量把 iPhone 的状态利用起来。**

---

## 5. 3.1.0 把土办法自动化了

以前要手动：开接收页 → 等 → 返回 → 再分享。3.1.0 把这套放进 `ShareSendActivity`：

1. 点分享入口后，如果 XOS 没在跑（冷启动）：
   - root 拉起接收前台服务（`AIRDROP_FORCE_START_RECEIVE`）；
   - 等 XOS/AirDropReceive 就绪；
   - Hook 监听 iPhone 的 `_airdrop._tcp.local` 查询，通过广播告诉 `ShareSendActivity` “苹果正在搜小米”；
   - 收到后短暂等待再切发送页；最多等 4.2 秒，2.5 秒内没查询也继续打开；
2. 热复用（`xos0` 已经在）或缓存命中时：跳过预热；
3. 打开页面后：重放成功缓存 + 发送页自己的 mDNS 查询 + `/Discover`。

00:18 自动版的实测时间线见上一节，页面→发现 2.29 秒，第一次 `/Discover` 成功，refresh 持续到 #10。

### 3.1.0 当时的一个副作用

3.1.0 用“等 XOS/iPhone 查询”的方式，入口会先等。如果判断 XOS 是否热复用的方式出错，就会每次都白等。3.2.0 修的就是这个，下面单独讲。

---

## 6. 3.2.0 把入口白等 4.5 秒修掉了

### 6.1 卡顿根因

3.1.0 里判断 XOS 是否在跑，是在 app 进程里读 `/sys/class/net/xos0`。但 SELinux 不允许 app 读这个路径，**永远返回 false**。结果：

- 明明 XOS 热复用开着，也当成冷启动；
- 每次都跑完整预热循环，等满 4.2 秒 + 350ms；
- 页面才打开。

本人实测抓到的现场：

```text
00:24:30.030  prewarm: start receive warmup before send page
00:24:34.590  prewarm: done xos=false iphoneSeen=false totalMs=4560
00:24:35.594  AirDropShareDialogActivity init      ← 入口白等 4.56 秒
```

这就是“进入与iPhone互传时卡一下”的直接原因。

### 6.2 怎么改的

1. **换检测方式**：用 `getprop sys.xos.exclusive`（`1` 表示 XOS 在跑），再兜底 `NetworkInterface.getByName("xos0")`；
2. **热复用跳过预热**，直接进发送页；
3. **冷启动的预热不再阻塞**：拉起接收 FGS 后只等 500ms，让 `AirDropReceive` 先拿到 AWDL，然后立刻打开发送页；XOS 在页面打开后继续启动；
4. 接收先持有、发送再加入，仍然是 `{AirDropReceive=1, AirDropSend=1}`。

### 6.3 本人实测

热复用入口（00:25）：

```text
00:25:31.344  prewarm: xos already active, skip receive warmup
00:25:31.882  AirDropShareDialogActivity init
00:25:31.906  REPLAY 成功缓存 len=209
00:25:32.736  /Discover OK
00:25:32.738  Peer discovered           ← 页面 init 到发现 0.86 秒
```

冷启动入口（00:27）：

```text
00:27:13.851  prewarm: receive requested, launch send page after 782ms
00:27:14.173  acquire(AirDropReceive)   ← 接收先拿到
00:27:14.342  AirDropShareDialogActivity init
00:27:18.126  XOS ready for AirDropReceive
00:27:18.128  acquire(AirDropSend)      ← 发送加入，holders={AirDropReceive=1, AirDropSend=1}
00:27:19.619  REPLAY 成功缓存
00:27:19.797  /Discover OK
00:27:19.800  Peer discovered           ← 首次尝试成功，successCount=17
```

之后本人实测两次真实点分享入口（00:28）：

```text
00:28:26.097  prewarm: xos already active, skip
00:28:26.335  发送页 init
00:28:28.114  Peer discovered             ← init 后 1.18 秒

00:28:32.971  prewarm: xos already active, skip
00:28:33.200  发送页 init
00:28:33.625  /Discover OK
00:28:33.627  Peer discovered             ← init 后 0.43 秒
```

所以现在的手感是：

- **热复用**：点完约 0.2～0.3 秒页面出来，0.4～1.2 秒发现；
- **冷启动第一次**：页面 1 秒左右出来，但 XOS 冷启动 3.5～4.4 秒是硬件/驱动层的，页面里会显示搜索中；能看到页面在动，不是卡死。

---

## 7. 3.0.0 的成功缓存，为什么能让下次更快？

这是“连接成功过的 mDNS 记录”的完整做法，也是搜索速度和稳定性的另一半。

### 7.1 存什么

`MdnsStore` 持久化每条 Apple mDNS 记录：

- 原始应答包（Base64 存，长度 168/209/595 等）；
- 对端 IPv6（如 `fe80::600b:aaff:fe81:6714`）；
- QNAME（`_airdrop._tcp.local`）；
- `successCount`、`failCount`、`blockedUntil`、`replayCount`；
- 首次/最后一次看到、最后一次成功。

文件位置：

- `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns-success.json`
- `/sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log`
- logcat tag：`HaotianMdns`

### 7.2 什么才算“成功”

只有当 `AirDropClient.sendDiscover` 返回非空 `a.r1`（也就是 `/Discover` 真成功）时，才把当前候选记录标成成功。

这里踩过一个坑：一开始把 `RawMdnsBrowser` 的 Peer found 当成功，结果把“只是 mDNS 看见”的包也存成了成功缓存；重放后连接超时。所以现在严格区分：

- Peer found：mDNS 层看见，只记日志，不算成功；
- `/Discover` 返回 `a.r1`：真正成功，才写 `successCount`；
- `/Discover` 失败（`AirDropClient.a(int, Exception, long)`）：记失败、拉黑 60 秒。

### 7.3 下次怎么用

打开页面、XOS 就绪后：

1. 把最近成功过的记录重放给原生 mDNS 解析器（多播，发到 `xos0` 的 `ff02::fb:5353`）；
2. 同时按正常节奏发查询（包括对已知 iPhone 地址的单播 QU）；
3. 原生解析器拿到重放包后 `Peer found`，接着走 `/Discover`；
4. 如果 `/Discover` 成功，就 `Peer discovered`，并把 `successCount` 加一、刷新恢复；
5. 如果 `/Discover` 超时/连接失败：
   - 把这条记录 `blockedUntil = now + 60s`，下次不再优先重放它；
   - 清空当前 `lastResp`（不再用旧包刷新）；
   - 立刻发起新的查询 burst；
   - 等原生自动重试（往往 attempt 2 就通）；
   - 成功后恢复 refresh，继续给原生喂刷新包，避免 9.5 秒 eviction。

实测效果：

- 00:12:43.931 重放 → 44.190 `sendDiscover` 成功：**0.26 秒**；
- 00:10:52.083 第一次 `CONNECT_TIMEOUT` → 拉黑 + 新 burst → 52.947 attempt 2 `/Discover OK`；
- 页面关了以后 refresh 还能继续跑到 #20（age 26 秒），不再掉设备；
- 23:21 热复用连续三次：0.17s / 0.43s / 0.20s。

### 7.4 过滤掉坑人的包

mDNS 里不只 AirDrop：

- `_applicationServicePairing._tcp.local` 之类的配对服务包，以前会覆盖 `lastResp`，把 AirDrop 刷新顶掉；
- goodbye（TTL=0）包不能被当成成功缓存重放，也不能拿来刷新；
- 没有 answer 的包、非 `_airdrop._tcp.local` 的包不能污染缓存；
- 对端地址里带前导 `/`（`Inet6Address.toString()` 的默认格式）会触发 DNS 查询，曾经让重放线程卡 20 秒；现在统一 normalize 成 `fe80::...`；
- 旧版本留下的非 AirDrop 记录，启动时会 prune 掉。

这些看起来是小事，但都会直接表现为“搜到了又没了”或“点了半天才出来”。

---

## 8. 搜索和刷新的细节策略

| 场景 | 做法 |
|---|---|
| XOS 冷启动 | 等 1.5 秒 settle 再主动查询，避免 `/Discover` 的 `LINK_ERROR`/`CONNECT_FAILED`；settle 期间收到 iPhone 查询会先把单播 QU 排队，settle 一结束立刻补发 |
| 查询频率 | 前 2 秒 300ms 单播 / 500ms 组播，随后退避到 0.8/1.5/3/5/8 秒；只在前台发送页查询 |
| 收到 iPhone 查询 | 2～6ms 内直接单播回问；接收预热期间把“iPhone 在搜小米”广播给 app |
| 页面切后台/Home | `onPause/onStop` 钩子关查询；之前用 `getMethod` 找不到 protected 方法，静默失败，切后台还一直发查询，已修 |
| XOS 网络重绑 | 探测到 network 变化就重启 mDNS probe，避免 socket 绑旧 network 报 `Network is unreachable` |
| 刷新 | 成功缓存每 1.2 秒重放给原生，refresh 可以一直续到关磁贴；旧版 30 秒/180 秒限制已放开 |
| 热复用 | 发送页关掉后，send mode 下拦 `stopDiscover/releaseDiscoverAuthorization`，保留 xos0/RawMdnsBrowser；下次直接复用，不用再等 7 秒 XOS |
| 关磁贴 | 重置 send mode、force-stop MiShare、停 AirDropService、结束无线电、恢复 Wi-Fi；缓存和日志保留 |
| iPhone→Xiaomi | 不做大改；接收态本来就要用到的 AirDropReceive/AirDropServer 路径保持原样，成功记录同样会进缓存 |

---

## 9. 失败场景对照表（看日志就能判断卡在哪）

| 日志样子 | 说明 | 怎么办 |
|---|---|---|
| `prewarm: xos already active, skip` | 热复用，正常 | 等 0.4～1.2 秒 |
| `XOS started` 迟迟不来（3.5～7 秒） | 无线电冷启动 | 等页面搜索；这是硬件启动 |
| `ext query ... _airdrop._tcp.local` 有，`extResp=0` | iPhone 来问过，但对我们查询不回 | iPhone 解锁、面板打开、所有人、自动锁定永不/5分钟；接收预热让 iPhone 先看见小米 |
| `extQuery=0 extResp=0` | iPhone 没在搜 / 没看见小米 | 先让接收态起来，确认 iPhone 面板里出现 Xiaomi |
| `Peer found` 后 `CONNECT_TIMEOUT` / `CONNECT_FAILED` / `LINK_ERROR` | mDNS 看见，`/Discover` 连不上 | 等 XOS settle；缓存会拉黑 60 秒并自动新 burst/重试 |
| `Peer discovered` 后 `Peer quiet ... silentMs≈9.5s` | 刷新没跟上 | 3.0.0 起有成功缓存 refresh 恢复；看 refresh 日志 |
| `Peer discovered` 后 iPhone 回“对方已拒绝接收文件” | 发现成功，但传输被 iPhone 拒 | iPhone 端点接受；检查接收策略/文件类型 |
| `mDNS replay skip non-AirDrop` | 过滤了配对包 | 正常 |
| `REPLAY ... age=...` | 命中成功缓存 | 通常 0.3～1 秒内发现；若端点死了会走失败恢复 |

---

## 10. 本人实测数据总表

| 时间 | 场景 | 结果 |
|---|---|---|
| 23:01 | iPhone 回包，mDNS 重放 77 次 | 稳定 91 秒不 eviction，Peer found 5ms、Peer discovered 466ms |
| 23:21 | 热复用连续搜索 | 0.17s / 0.43s / 0.20s（本人确认看到了） |
| 00:09 | 缓存重放 + 失败恢复 | 重放 93ms 内 `mdnsToDiscoveredMs`，之后发现 |
| 00:10 | 旧端点第一次 `CONNECT_TIMEOUT` | 拉黑 60 秒 + 新 burst → attempt 2 `/Discover OK`，约 1.5 秒恢复 |
| 00:12 | 接收页 → 发送页（本人发现的土办法） | 重放 0.26 秒内 `sendDiscover` 成功；refresh 到 #20 未掉 |
| 00:18 | 3.1.0 自动接收预热 | 首次 `/Discover OK`，页面→发现 2.29 秒；`holders={AirDropReceive=1, AirDropSend=1}` |
| 00:25 | 3.2.0 热复用入口 | 页面 init → Peer discovered 0.86 秒 |
| 00:27 | 3.2.0 冷启动入口 | 页面约 1 秒打开；接收先持有；首次 `/Discover OK`，Peer discovered 19.800 |
| 00:28 | 3.2.0 两次真实点击分享入口 | init 后 1.18 秒 / 0.43 秒发现 |
| 00:24 | 修复前 3.1.0 入口 | 白等 4.56 秒才打开页面（已修） |

---

## 11. 自己怎么看日志、怎么判断

### 拉 mDNS 日志

```sh
adb pull /sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns.log
adb pull /sdcard/Android/data/com.miui.mishare.connectivity/files/haotian-mdns-success.json
```

### 看实时日志

```sh
adb logcat -s HaotianMdns HaotianXosCompat HaotianBle MiShare:V RawMdnsBrowser:V AirDropClient:V AirDropService:V AwdlManager:V
```

### 几个最有用的关键字

- `prewarm:`：入口预热和 XOS 检测；
- `REPLAY` / `mDNS replay`：成功缓存重放；
- `native peerFound` / `Peer found`：mDNS 层看见；
- `sendDiscover result=a.r1`：真成功；
- `FAILURE` / `CONNECT_TIMEOUT`：连接失败；
- `blocks=60` / `blocked=60s`：旧端点被拉黑；
- `mDNS refresh #n`：刷新在续；
- `ext query` / `extResp`：iPhone 来没来问、回没回包；
- `holders={AirDropReceive=1, AirDropSend=1}`：接收+发送同时持有 AWDL。

---

## 12. 这套方案解决不了什么

- **iPhone 完全不回包**：锁屏、面板关了、仅联系人、“所有人（10分钟）”过期，或者 iPhone 根本没在搜。我们没法替 iPhone 点同意；
- **XOS 无线电冷启动**：实测 3.5～7.3 秒是驱动/固件层，只能等，但我们把等待藏进页面里，不再卡入口；
- **iPhone 拒绝接收文件**：00:18:42 日志里就有“对方已拒绝接收文件”，发现是成功的，发送要 iPhone 端接受；
- **iPhone→Xiaomi**：接收路径没有大改，保持原有稳定逻辑；
- **不同机型/系统版本**：内核、固件、符号 CRC 得匹配；这个仓库只对应 haotian。

---

## 13. 代码位置

| 关注点 | 文件 |
|---|---|
| 入口预热、XOS 检测、iPhone 查询广播接收 | `compat/src/org/haotian/xoscompat/ShareSendActivity.java` |
| mDNS 探测、缓存重放、查询/refresh、过滤、失败恢复 | `compat/src/org/haotian/xoscompat/Hook.java` |
| 持久化记录、成功缓存 JSON/日志 | `compat/src/org/haotian/xoscompat/MdnsStore.java` |
| 原生 `/Discover` 成功/失败、Peer found 钩子 | `compat/src/org/haotian/xoscompat/MdnsNativeHooks.java` |
| 接收 FGS、tile 收尾、root 命令 | `compat/src/org/haotian/xoscompat/AirDropOpener.java` |
| 历史更新说明 | `release/notes/` |
| 完整更新记录 | `CHANGELOG.md` |

---

*最后再说一句：本人实测出来的这套“先接收预热、再搜索”的顺序，本质上是把 iPhone 的“发现”和“连接”拆成两步，先让它看见小米，再去连它。3.1.0 自动化了顺序，3.2.0 修掉了入口等待，3.0.0 的缓存和恢复负责“连过一次，下次更快、更稳”。*
