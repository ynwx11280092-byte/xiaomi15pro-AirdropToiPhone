# 更新日志

只记录修复过的问题和原因，不再按功能迭代展开。

## v3.2.0 - 2026-12-27

- 修复进入分享入口卡顿：app 读 `/sys/class/net/xos0` 被 SELinux 拒绝导致 XOS 热复用仍白等 4.2s；改用 getprop/NetworkInterface 检测。
- 预热改非阻塞：接收 FGS 请求后 500ms 即打开发送页；AirDropReceive 先持 AWDL，页面加入 AirDropSend，首次 /Discover 仍成功。
- 实测热复用页面 init→Peer discovered 0.86s；冷启动页面约 1s 内打开，不再 4.5s 卡入口。

只记录修复过的问题和原因，不再按功能迭代展开。

## v3.1.0 - 2026-12-27

- 复刻用户发现的“先接收预热、再发送”路径：ShareSendActivity 冷启动时先拉起接收 FGS，等 XOS/AirDropReceive + 广告，监听 iPhone `_airdrop._tcp.local` 查询后再切发送页；热复用/缓存跳过预热。
- 实测 00:18：接收预热 → iPhone 查询 → 发送页 → 缓存重放 → 首次 `/Discover OK` → Peer discovered 2.29s；refresh 持续到 #10，successCount=7。
- 保留 3.0.0 mDNS 记录/成功缓存/失败恢复；合入 2.2.7 的 onPause、网络重绑、冷启动 settle 等。

只记录修复过的问题和原因，不再按功能迭代展开。

## v3.0.0 - 2026-12-27

- 发现子系统重构：新增 MdnsStore（成功缓存 + 全量 mDNS 记录）与 MdnsNativeHooks（真实 /Discover 成功/失败回调）。
- 成功缓存：/Discover 真正成功才写入；页面打开重放成功应答；失败拉黑 60s、清空重放、立刻新查询 burst；成功后恢复 refresh。
- 修复：成功/应答入库时序（pending success）、非 AirDrop 应答污染、goodbye 误刷新、peer 前导 '/' 阻塞 20 秒、重放单播卡顿、onPause hook、网络重绑、诊断模式热循环。
- 实测：00:12 缓存重放 0.26s 发现；00:10 失败恢复 attempt 2 成功；refresh 持续到 #20 不掉；23:21 热复用 0.17/0.43/0.20s。
- mDNS 日志/成功缓存写入 MiShare 外部 files 目录，adb 可拉取。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.2.7 - 2026-12-26

- 23:21 用户实测热复用：页面→Peer discovered 0.17s/0.43s/0.20s；23:01 稳 91s（refresh 77、silentMs=27）。
- 23:22 冷启动 `/Discover` 失败：mDNS 已找到 iPhone，但 LINK_ERROR/CONNECT_FAILED 后休眠 30s；增加冷启动 1.5s XOS settle，期间仍直接单播回问 iPhone 查询。
- 23:26/36/38/39 iPhone 只查询不回包（extQuery=1/extResp=0）；passive 模式 q=0 证明原生 browser 不主动查询，需要 iPhone 保持亮屏 + 隔空投送面板停留。
- 修复 onPause/onStop protected 方法 hook 失败导致切后台仍发查询；实测 Home 后 q 冻结。
- 修复诊断模式 0/2 的热循环/日志刷屏。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.2.2 - 2026-12-26

- 实测 23:01:24 iPhone 应答：Peer found 5ms，Peer discovered 466ms；mDNS 重放 77 次，持续 91 秒未 eviction。
- 多次失败日志：iPhone 发来 `_airdrop._tcp.local` 查询但 0 应答；iPhone 可见小米不等于其接收侧为所有人。
- 修复 XOS 重绑后探测 socket 绑旧 network（14 次 Network is unreachable）；检测到 network 变化立即重启探测。
- 查询只在发送页打开时发送，页面关闭/接收页 q 归零；查询退避 300ms→8s，收到 iPhone 查询 2~6ms 内直接单播 QU。
- 新增 probe 模式诊断开关。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.2.0 - 2026-12-26

- 实测冷启动时间线：`startDomestXOsComm` 22:23:20.272 → `XOS started` 22:23:27.603，无线电启动 7.3s；mDNS 就绪后 53ms 收到 iPhone 应答，0.7s 完成 /Discover。
- 页面关闭后 warm 保持：send mode 下拦截 AirDropShareBridge 的 stopDiscover/releaseDiscoverAuthorization，保留 xos0/RawMdnsBrowser/mDNS 探测，第二次/第三次搜索复用热无线电。
- 跨进程 send mode：页面只让 MiShare 主进程注册 SEND_MODE_STATE 接收器并补发一次；Settings.Global 兜底。
- mDNS 应答重放 30s → 180s，页面关闭期间继续刷新，避免 9.5s 静默 eviction。
- 关闭磁贴时重置 haotian_send_mode、force-stop MiShare 并恢复 Wi-Fi。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.1.0 - 2026-12-26

- 实测成功/失败两次日志对比：
  - 失败那次：点击入口的 root `pm enable` 杀死 MiShare 旧进程；新 UI 进程 0.5 秒后又被 SIGTERM，discovery 回调 onCallbackDied；页面开了 23 秒但 0 次 mDNS 探测。
  - 成功那次：discovery 启动后 466ms 收到 iPhone mDNS 应答，1.1 秒完成 /Discover，1.6 秒 Peer discovered；随后因 9.5 秒无 mDNS 刷新被 MiShare 判离线并踢掉。
- 改用「trampoline 常开 + IntentResolver 过滤重复项」：点击入口不再切换组件、不再杀 MiShare，避免冷启动回调丢失与闪退。
- mDNS：缓存最后一次应答并每 1.2 秒重放（最多 30 秒），阻止 9.5 秒静默导致的 Peer eviction。
- 开机/更新/关磁贴改为确保 trampoline 启用；解析器负责把 MiShare 自带入口从分享面板隐藏，只保留「与iPhone设备互传」。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.6 - 2026-12-26

- 搜索判定：发送模式没有 BLE 扫描，Apple 发现依赖 mDNS；日志 `fanout=0`、无外部 rx 包，确认优化重点在 mDNS。
- mDNS：新增最近对端列表（最多 6 个、15 分钟过期、持久化），对每个对端发 QU 单播；组播查询改为 80/200/400/800ms 阶梯，避免过高频率被 iPhone 限流；TTL 保持 255；增加外部 rx 日志。
- 概率闪退：Hook 拦截 MiShare DisableManager 在发送页期间的禁用（仅允许我们自己的收尾禁用），入口启动改为快速重试，file:// 分享改走 root 兜底避免 FileUriExposedException。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.5 - 2026-12-26

- 修复 Android 17 根因：`pm disable-user` 的 state=3 被 PackageManager 判定 invalid，root 禁用实际没生效；全部改用 `pm disable`（state=2）。
- BootReceiver 开机/APK 更新（MY_PACKAGE_REPLACED）时隐藏 MiShare 自带 trampoline；投送启动写时间戳，Hook 仅在 20 秒窗口放行，其余时间自动隐藏。
- 关闭磁贴和 TileOffActivity 的收尾也禁用 trampoline，避免投送中直接关磁贴后入口残留。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.4 - 2026-12-26

- 修复点「与iPhone设备互传」后闪退：2.0.3 在发送页 onResume 就禁用 MiShare trampoline，MiShare 检测到入口不可用会立即关页。现改为发送页打开期间保持启用，并拦截 MiShare 禁用；页面销毁后再隐藏入口，分享面板仍只保留一个入口。
- 实测发送页可稳定停留，不再秒退。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.3 - 2026-12-26

- 分享面板只保留「与iPhone设备互传」：MiShare 自带的「与Apple设备互传」trampoline 保持禁用，Hook 拦住 MiShare 重新启用；用户从我们的入口投送时临时启用，发送页打开后立即再禁用。
- 增加 IntentResolver 侧过滤作为兜底，避免系统分享解析器列出 MiShare 的重复入口。
- 检查近期日志：日志缓冲从 21:16 开始，里面没有成功的 Apple 发现记录；多次尝试均为 `fanout=0`、`clearDiscoveredPeers: cleared 0`，仅存在历史缓存地址 `fe80::34ec:6fff:feee:5750`。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.2 - 2026-12-26

- 修复小米搜不到 Apple 设备：mDNS 自建查询未设置组播 TTL/HOPS，默认 1 不符合 mDNS 的 255 要求，被 iPhone 丢弃；现显式设为 255。
- 修复发送页侧边返回不可用：用户主动返回（返回键、侧滑、predictive back）放行 finish；MiShare 空闲自动 finish 仍被拦截。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.1 - 2026-12-26

- 修复分享面板找不到发送入口：MiShare 空闲时把 `AirDropShareTrampolineActivity` 禁用，导致「与Apple设备互传」消失。
- 新增分享面板入口「与iPhone隔空投送」（ShareSendActivity），MiShare 入口被禁用时仍可直接投送，并用 root 重新启用 trampoline。
- Hook 拦截 MiShare 禁用 trampoline 的操作；MiShare 进程启动、mdns 会话启动时自动重新启用；开机服务也执行一次 pm enable。

只记录修复过的问题和原因，不再按功能迭代展开。

## v2.0.0 - 2026-12-25

- 去掉「投送/接收」选择通知和压暗层：分享面板点「与 Apple 设备互传」直接进 MiShare 发送页；仅保留 MiShare 传输过程通知。
- 修复主动投送被自动关闭的问题：发送页 finish/finishAfterTransition 在投送模式中被拦截，发送发现持续到用户关闭磁贴。
- 修复关闭磁贴不能结束全部 AirDrop 进程的问题：root 停止 MiShareService/AirDropService、force-stop 小米互传、结束无线电并恢复 Wi-Fi。
- 等待被搜索的接收模式改为 60 秒无传输才自动关闭（原 30 秒）。
- 搜索提速：mDNS 30/60/100/180ms 阶梯，QU 单播每个节拍发送，扇出 50 次/秒、重复抑制 400ms，唤醒锁 30 分钟。
- 传输提速：TCP 缓冲 32MB、limit_output 4MB、BBR+fq；保持 Wi-Fi 省电关闭、txqueuelen 4000、OWLY 合并 50µs。
- 修复打包校验：runtime 脚本按 LF 计算 hash，避免 Windows CRLF 导致 installation.sha256 校验失败。
- 修复旧校准时间被反复加引号的问题：normalize 改成幂等，安装后校准恢复为单层引号。
- 修复 build.ps1 在 Windows PowerShell 5.1 下被 javac stderr 中断的问题。
- 移除不再使用的 ChoiceDimActivity、ChoiceReceiver、FocusNotifier、AirDropActionActivity、PendingShare、AirDropNotifier、HyperIslandCompat、WarmupReceiver。

只记录修复过的问题和原因，不再按功能迭代展开。

## v1.9.5 - 2026-12-20

- 修复 MiShare 未运行时短按磁贴无法开启的问题：root 改用 `start-foreground-service`，Hook 在 `MiShareService.onStartCommand` 统一登记 AirDrop 启动、唤醒锁和 30 秒空闲监控。
- 修复一次点击被控制中心下发两次导致刚开就关的问题：磁贴加 800ms 去抖。
- 修复发现阶段唤醒锁被 mDNS 等待循环提前释放的问题。
- 兼容小米互传 50502。
- 修复旧 `calibration.env` 时间戳未加引号导致 `09:10:08: not found` 的问题；读取前自动补引号。
- 修复 `verify.sh` 固件路径、binder 服务名误报；binder 实际注册名是 `IDomesticXOsComm`。
- 自动关闭后加 36 秒空闲 Alarm 兜底（`PageStateReceiver` + `AlarmManager`），MiShare 先退出时也能把磁贴熄灭。
- 实测关闭状态：无 MiShare 进程、无 xos0、`sys.xos.exclusive=0`；开启后进入会话，30 秒无传输自动关闭并清理磁贴。

只记录修复过的问题和原因，不再按功能迭代展开。

## v1.9.2 - 2026-12-20

- 修复蓝牙耳机连接后搜索明显变慢：旧逻辑 2 秒后把 mDNS 查询降到 1–5 秒一次、扇出降到 4 次/秒。现在取消降速，前 2 秒 40ms、2–5 秒 80ms、5–15 秒 150ms、之后 250ms，扇出上限 30 次/秒。
- 修复缓存过 iPhone 地址后仍等组播轮询的问题：每个节拍都向缓存地址发 QU 单播。
- 修复页面打开瞬间发现节奏没有立刻重置的问题：页面 resume 立即触发 burst。
- 修复搜索阶段 CPU 容易休眠的问题：搜索期间持有 10 分钟唤醒锁，关闭或 30 秒空闲自动释放。
- 修复 MiShare BLE 扫描/广播使用均衡间隔导致发现慢的问题：扫描强制 LOW_LATENCY + aggressive，广播强制 LOW_LATENCY、高功率、100ms 间隔；Hook 失败时保持原生行为。
- 修复 radio 合并延迟偏高的问题：`OWLY_COALESCE_US` 250 → 50。
- 开关关闭后 MiShare 停止广播，这些策略不产生后台任务。

只记录修复过的问题和原因，不再按功能迭代展开。

## v1.9.1 - 2026-12-07

- 修复 XosBridge 起不来：HyperOS 4 双开环境会返回 `uid:10129,1010129`，旧代码只匹配行尾单个数字，解析为空后 supervisor 每 60 秒退出。现在按 `cmd package list -U`、`dumpsys package userId=`、应用数据目录所有者三级解析。
- 修复分享面板点击「与 Apple 设备互传」崩溃：旧代码在 trampoline 的 `onCreate` 前直接 finish 并跳过原方法，MiShare 5.5.1 上抛 `SuperNotCalledException`。现在先执行原生命周期，再在 after 钩子里关闭。
- 修复小米互传 50402 被判定为不支持：兼容列表补到 50401/50402/50500/50501。
- 新增 `verify.sh` 使用前检查，覆盖机型、profile、内核、校准、UID、supervisor、XosBridge、LSPosed 和小米互传版本。

## v1.9.0 - 2026-12-07

- 修复换机型时可能把 haotian 的 profile 和内核模块硬套上去的问题：增加 profile 自动检测，找不到当前机型配置时安全停用。
- 修复不同机型固件文件名、AWDL 频点写死的问题，改为 profile 配置。
- 修复部分 root 管理器缺少 `set_perm` / `set_perm_recursive` 时安装失败的问题。

## v1.8.1 - 2026-12-02

- 修复没有主动使用 AirDrop 时磁贴自己亮、离开页面不灭的问题：磁贴改为跟随接收/发送页面生命周期，重启后强制关闭。
- 修复打开页面 30 秒没有传输时仍保持接收会话的问题：按 xos0 字节数判断，无真实流量自动关闭磁贴、会话和页面。
- 修复蓝牙耳机播放时打开页面搜索变慢的问题：前 2 秒保持满速发现，之后才降低后台查询频率。

## v1.8 - 2026-12-01

- 修复 OS4.0.5 OTA 后原厂 WLAN 驱动变化导致模块直接停用的问题：同内核 OTA 改为自动重新校准。
- 修复短按关闭磁贴误报“小米互传无响应、请授权 root”：不再用 `am` 退出码判断，改为读取固定成功标记。
- 修复长按接收页偶尔打不开、会话没真正启动的问题：同时匹配 `topResumedActivity` 和 `ResumedActivity`，确认页面在前台后再结束。
- 修复磁贴莫名自动开启的问题：页面生命周期驱动，并清理开机状态。

## v1.55 - 2026-11-25

- 修复 QS 磁贴全彩图标被系统着色异常的问题，改为透明背景单色图案。
- 修复分享面板「与 Apple 设备互传」跳转生硬的问题，增加压暗层和投送/接收选择通知。
- 修复 HyperIsland 下选择通知不显示的问题，增加标准通知渠道兼容。
- 兼容 OS4.0.4.0 和 OS4.0.5.0 的驱动/固件差异。

## v1.0.5 - 2026-11-23

- 修复首次安装时模块和兼容 APK 需要分别手动安装的问题，改为一个组合 ZIP。
- 修复小米互传版本不匹配时 Hook 直接失效的问题，增加版本白名单和基础 Hook 回退。

## v1.0.0 - 2026-11-22

- 完成小米 15 Pro 上 iPhone 隔空投送接收和发送的首次可用版本。
