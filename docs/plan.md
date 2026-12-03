# 式遏 App 技术方案

> 状态：v0.1（骨架已可编译，DNS 拦截链路已实现；无线 ADB 那档为 Phase 3）
> 适用机型：红米 K60 至尊版（HyperOS 3 / Android 16），最低兼容 Android 11（API 30）
> 仓库：`personal/privacy-shield`（GitLab，MIT）

## 1. 目标与非目标

### 1.1 目标

在**未 root、未解锁 Bootloader** 的零售机上，按档位逐步切断预装组件的监控与设备管理（DM）上报：

| 档位 | 做什么 | 能挡住什么 |
| --- | --- | --- |
| 低级 | 本机 DNS 拦截（VpnService） | 靠域名解析上报的 DM / 遥测 / 反诈 SDK |
| 中级 | 低级 + DNS 走服务器（kr22，210.126.235.233）的 DoH（`https://dns.tuxai.org/dns-query`） | 同上，且解析内容对运营商 / Wi-Fi 不可见 |
| 最终 | 中级 + 无线 ADB 用户级停用预装组件 | 连域名之外的直连 IP、SDK 内嵌解析、进程本身 |

第三条是唯一真正"停掉组件"的手段，其余两条只是让组件解析不到目标、发不出数据。

### 1.2 非目标

- 不做全局代理 / 不做流量审计 / 不做广告拦截（只处理 DNS）。
- 不修改 `/etc/hosts`、不写系统分区、不申请 root、不解锁 Bootloader。
- 不绕过应用商店 / 不伪装系统应用 / 不申请 `QUERY_ALL_PACKAGES`。
- 不处理 HTTPS 内容（不做中间人证书），因此 App 用 IP 直连或自带 DoH 时，前两档管不到。

## 2. 威胁模型与拦截对象

来源：`acxun/hyperos-dm-report`（公开审计），2026-11 整理。名单以 JSON 下发，App 内置一份种子，线上可热更新。

| 包名 | 组件角色 | 上报域名 |
| --- | --- | --- |
| `com.mobiletools.systemhelper` | 联通 DM | `dm.wo.com.cn` |
| `com.miui.dmregservice` | 移动 DM | `a.fxltsbl.com` |
| `com.xiaomi.registration` | 电信注册 | `zzhc.vnet.cn`、`typdm.tydevice.com` |
| `com.miui.misightservice` | 系统遥测 | `event-log.cnbj1.mi-fds.com` |
| `com.miui.guardprovider` | AI 通话反诈 | `detection-aigc.engine.miui.com` |

**明确不拦**：`api.installer.xiaomi.com`（应用安装/校验链路，拦住会导致装不了应用）。代码里做了硬性 allowlist，即使名单被误改也不会拦截（有单元测试锁死）。

注意：审计报告给的是「包名 → 域名」的对应关系，不代表这些域名只被该包使用，也不代表域名之外没有备用上报通道。名单每条都带 `source` 字段，核不到的标 `unverified`，App 里不会把「待核」条目当成确定事实展示。

## 3. 总体架构

```
┌───────────────────────────── App 进程 ─────────────────────────────┐
│  MainActivity (Compose, MD3)                                        │
│    ├─ HomeScreen      大按钮 + 三档选择                              │
│    ├─ SettingsScreen  名单/端点/更新/隐私协议                         │
│    └─ AdbScreen       Phase 3：配对 + 停用（当前仅说明与状态机）       │
│  ShieldViewModel ── DataStore（档位、端点、名单 URL、计数）           │
│  BlocklistRepository ── assets 种子 / filesDir 缓存 / HTTPS 热更新    │
└───────────────┬─────────────────────────────────────────────────────┘
                │ startForegroundService(ACTION_START, tier)
┌───────────────▼─────────────────────────────────────────────────────┐
│  ShieldVpnService : VpnService                                      │
│    Builder: 10.111.222.1/32 + DNS 10.111.222.2/32 + route /32       │
│    ├─ 读 tun：只解析 IPv4/UDP/53                                     │
│    ├─ 命中名单 → 合成应答（A→0.0.0.0，AAAA→空 NOERROR）              │
│    └─ 未命中 → 上游：低级=UDP，中级/最终=DoH POST                     │
└─────────────────────────────────────────────────────────────────────┘
```

模块即包，单 module（`app`），不拆 Gradle 子模块：体量小，拆了反而增加构建负担。目录：

```
app/src/main/java/org/tuxai/shield/
  MainActivity.kt        UI 宿主、VPN 授权、通知权限
  ShieldViewModel.kt     状态与动作
  data/                  ProtectionTier、Preferences(DataStore)、Blocklist
  vpn/                   ShieldVpnService、DnsWire、Ipv4、DohClient、UdpUpstream、VpnState
  ui/                    Theme、HomeScreen、SettingsScreen、PrivacyScreen、AdbScreen
  adb/                   Phase 3：配对状态机与不可逆操作清单（当前无协议实现）
```

## 4. 三档防护与状态机

### 4.1 状态

```
        ┌─────────┐  toggle/切档   ┌────────────┐  授权成功  ┌──────────────┐
        │  OFF    │ ─────────────▶ │ PREPARING  │ ─────────▶ │ RUNNING(tier)│
        └─────────┘                └────────────┘            └──────────────┘
             ▲                          │ 拒绝/失败               │ toggle off
             │                          ▼                         │ 或 onRevoke
             │                     ┌─────────┐                    │
             └─────────────────────│  ERROR  │◀───────────────────┘
                                   └─────────┘
```

- `PREPARING`：已调 `VpnService.prepare()`，等系统授权界面返回。
- `RUNNING(tier)`：tun 已建立，DNS 拦截生效；切档不重连 VPN，只重建引擎里的上游策略（实现上是停掉服务再起，保证 tun 参数与档位一致）。
- `ERROR`：建立失败或 DoH 不可用导致无法解析；UI 显示原因，按钮回到 OFF 外观，但保留最后一次错误。
- 进程被杀：`START_STICKY` + 已保存档位，重建服务；系统「始终开启的 VPN」不启用（避免开机自启拖慢）。
- `onRevoke()`：用户或系统在别处断开 VPN → 服务停止，状态回 OFF（不回弹开关）。

### 4.2 开关语义

- 关：停服务、拆 tun、清通知。
- 开：用当前档位启动；当前档位是「最终」时，ADB 部分不阻塞 DNS 拦截（两者独立，ADB 未连上时只显示提示）。
- 切档：仅当已开启时立即按新档位重启；关闭状态下只记偏好，不动服务。

### 4.3 代价告知（首页）

- 运行中时，主界面在拦截计数下方显示「这档会关掉什么」卡片，逐条列出会伤及功能的族，例如：云查杀不可用（本地扫描保留）、部分云控特性失效（不影响开机与更新）、信息流可能加载失败、AI 通话反诈检测失效、运营商 DM 注册可能受影响。
- 数据来源优先用名单条目的 `impact` 字段；同一域名线上已给 impact 时内置兜底让位（避免两套文案），未给时才用 `FunctionalImpacts`，且只对「当前确实在拦截列表里」的域名展示。
- 只登记功能影响，不把纯上报/广告目标列为代价。
- 输入法云上传（`category` 为 `ime-cloud`）单列成「输入法云功能」分组展示，代价写「云输入/词库同步/语音输入不可用，本地打字不受影响」——不能混进笼统的「功能受限」，否则用户会以为输入法坏了。

## 5. VpnService 如何只接管 DNS

关键点：**不设默认路由**。

```
addAddress("10.111.222.1", 32)      // tun 自身地址，必须给
addDnsServer("10.111.222.2")        // 系统 resolver 指向这里
addRoute("10.111.222.2", 32)        // 只有去这个地址的包进 tun
setMtu(1500) / setBlocking(true)
addDisallowedApplication(自己)      // 自己的 DoH 请求不进入 tun
```

因为没有任何 `0.0.0.0/0` 路由，除了发往 `10.111.222.2:53` 的 DNS 查询，其余流量（含 IPv6）完全走原网络。系统把 `10.111.222.2` 设为首选 resolver，App 通过系统 API 解析时查询就落进 tun。

数据流：

1. 系统 resolver 向 `10.111.222.2:53` 发 UDP 查询 → 因 `/32` 路由进入 tun。
2. 服务从 tun 读 IPv4 包，只处理 `proto=17` 且 `dport=53`；解析 DNS 头与 question。
3. 命中名单：合成应答写回 tun。`A` 返回 `0.0.0.0`（TTL 300），`AAAA` 返回空 NOERROR，其它类型（HTTPS/SVCB 等）返回空 NOERROR，阻止客户端拿地址或走 SVCB 绕过。保留原 query 的 EDNS0 OPT，避免部分 resolver 拒收。
4. 未命中：
   - 低级：明文 UDP 转发到 `223.5.5.5`、`119.29.29.29`（`protect()` 过的 socket）。
   - 中级/最终：RFC 8484 DoH `POST application/dns-message` 到 服务器 端点；响应校验 ID 一致、长度合法才写回。DoH 失败返回 SERVFAIL，**不静默降级到明文**（降级会让中级档名不副实）。
   - 失败可见性：连续 3 次上游失败（`UpstreamHealthTracker`）→ `VpnState.upstreamProblem`，主页顶部显示红色警告条并引导到设置页「测试 DoH 端点」；恢复一次即清除。这样「显示运行中但实际断网」不会静默发生（2026-12-03 验收发现的缺陷，已修复）。
5. 写回：交换 IP/端口，重算 IPv4 头校验，UDP 校验置 0（IPv4 合法），单线程写 tun 并加锁。

### 5.1 这套方案的边界（必须写进 UI 与协议）

| 场景 | 结果 |
| --- | --- |
| App 用系统 resolver（绝大多数） | ✅ 被拦 / 被转发 |
| App 自带 DoH/DoT、直接 `8.8.8.8:53`、或用 IP 直连 | ❌ 拦不到，第二档也管不到（VPN 只接管系统 resolver 指向的地址） |
| 系统「私人 DNS」(DoT) 开启 | ❌ 系统绕过我们设置的 DNS，域名拦截整体失效。UI 检测到会提示关闭 |
| 查询走了 TCP/53 | ❌ 未实现 TCP DNS（极少见；可能表现为个别解析超时） |
| 运营商的网络侧监控（DPI/信令/计费） | ❌ 不在 DNS 层发生，名单里没有也不该有；现有 `carrier` 条目是装在系统里的管理插件 |
| 已建立的长连接 / 缓存 | ⚠️ 开启前建立的连接不受影响，需要杀进程或等重连 |
| IPv6-only 网络 | ⚠️ 我们下发的是 IPv4 DNS，必要时回退系统解析 |

正因如此，「最终」档才是唯一能真正停掉组件的那一档。

### 5.2 严格模式（可选，默认关闭，v0.1.10 起）

有一类流量本来就绕开我们：App 自带的 **HTTPDNS**——App 先请求自家端点拿到 CDN IP，再直连，完全不经过系统 resolver，本面名单和服务器的 DoH 都看不到。

严格模式的做法是反着用这件事：**把 HTTPDNS 端点本身拦掉**，逼这些 App 回落到系统 DNS，我们的名单才有机会生效。

范围（Chief 于 2026-12-04 批准，只到这六条）：

```
httpdns.bilivideo.com        B 站点播
httpdns.bcelive.com          B 站直播
httpdns.meituan.com          美团
httpdnsmultiapi.meituan.com  美团（多接口）
union-httpdns.gslb.yy.com    YY
httpdns.alicdn.com           阿里系
```

**绝不包含**微信（`dns.weixin.qq.com.cn`、`aedns.weixin.qq.com`、`paydns.weixin.qq.com`）与 Apple（`doh.dns.apple.com`）的端点——拦了会直接影响微信支付和系统服务。这几条域名在 `StrictModeTest` 里有断言，改动代码时会失败。

实现约束（不能省）：

- 这六个域名**写死在代码里**（`data/StrictMode.kt`），**不进 `list.json`**。名单解析器是「非 allow 即 block」，如果在名单里新增 `action: strict`，老客户端会把它当 block 执行——等于给所有老用户强开严格模式。新动作只能靠新版本客户端引入。
- 默认关闭。打开时弹一次说明（列出六个端点、讲清代价、写明微信支付不受影响），确认后才生效；随时可以关。
- 命中后和普通拦截一样：本机合成应答、计入本机拦截计数，不向服务器上报任何内容。
- 开关改变需要重建隧道（当前实现：`VpnController.start(..., strictMode)` + 服务内 `DnsEngine.strictMode`），重建会让网络闪断一下。
- 匹配规则：精确或子域（`a.httpdns.meituan.com` 也命中）。

代价（UI 原话）：「没有回落逻辑的 App 可能首屏变慢，极少数可能报错。」

实测（模拟器 `emulator-5554`，v0.1.10，低级档）：打开严格模式后 `ping httpdns.meituan.com` / `httpdns.alicdn.com` / `union-httpdns.gslb.yy.com` 都解析到本机（0.0.0.0，被系统折算成 127.0.0.1）；`dns.weixin.qq.com.cn`、`api.bilibili.com`、`example.com` 解析正常；关掉后美团端点立刻恢复真实 IP。

### 5.3 自定义屏蔽（v0.1.11）

用户自己填域名，补内置名单覆盖不到的站。规则（Chief 2026-12-04 拍板）：

- **只在本机生效，绝不上传**：存 DataStore（`custom_domains`），不进诊断上报，没有「众包黑名单」——一旦众包就变成谁都能往用户名单里塞东西。
- **内置放行优先**：`Blocklist.isBlocked` 已先查 allow；自定义条目命中时还要再查一次 `Blocklist.isAllowed`，放行域名一律不拦。
- **硬放行兜底**：`weixin.qq.com` 与 `dns.weixin.qq.com.cn` 写死在 `CustomBlocklist.ALWAYS_ALLOW`。名单里本来就没有微信（我们不拦它），但用户手滑把 `weixin.qq.com` 加进自定义会把微信弄死；这两条与名单版本无关，测试里有断言。添加时直接提示「不会生效（未添加）」。
- **上限 500 条**，超了给提示让用户先删。
- **匹配**：精确 + 子域（填 `example.com` 连 `a.example.com` 一起拦）。
- **导入导出**：纯文本，一行一个，也接受逗号；导入时按「无效 / 重复 / 官方放行 / 超出上限」分别计数并回报，不静默吞掉。
- **即时生效**：`ShieldVpnService` 用协程收集偏好里的自定义集合，DNS 循环读 volatile 快照，改名单不重建隧道、不断网。

实测（模拟器 `emulator-5554`，v0.1.11，低级档）：添加 `ads.example.com` 后立即生效（`ping ads.example.com` → `127.0.0.1`，`ads.example.com` 本不存在，说明是本机合成的应答）；加 `x.ads.example.com` 同样命中；加 `weixin.qq.com`/`pay.weixin.qq.com` 被拒并提示「这条在官方放行名单里……（未添加）」，微信解析正常。

### 5.4 拦截日志（v0.1.12）

设置页 →「拦截日志」。约束来自隐私侧，不是体验取舍：

- **只记被拦的域名**：放行、未命中、上游失败一概不记——否则就成了「浏览记录」。
- 字段固定四项：时间、域名、来源（`BlockSource`：内置名单 / 自定义 / 严格模式）、分类（内置用名单的 `category`，自定义/严格模式用固定文案）。
- **内存环形缓冲 200 条**，最新在前；不落盘，进程结束即清空。
- 设置页可一键关闭（关闭即清空）与手动清空；**不上传、不导出、不进诊断上报**。
- 计数与日志**同一条路径**：`DnsEngine.onBlocked(BlockedQuery)` 回调在服务里同时 `VpnState.onBlocked()` 和 `BlockLog.record(...)`，不会出现「计数 5 次、日志 3 条」这种对不上。

## 6. 权限清单

| 权限 / 声明 | 为什么需要 | 不给会怎样 | 备注 |
| --- | --- | --- | --- |
| `INTERNET` | 拉名单、DoH | 只能用内置名单、中级档不可用 | 普通权限 |
| `VpnService`（`BIND_VPN_SERVICE` + intent-filter） | 建 tun、接管 DNS | 低级/中级档不可用 | 首次开启弹系统授权框 |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`（`specialUse`，子类型 `vpn-dns-filter`） | Android 14+ 前台服务要求 | 服务被系统杀、拦截时断时续 | targetSdk 35 必须声明 |
| `POST_NOTIFICATIONS` | 常驻通知（VPN 必须有可见通知） | 拦截仍工作，但用户看不到状态 | Android 13+ 运行时申请 |
| `ACCESS_NETWORK_STATE` | 网络切换时重建上游 socket | 切 Wi-Fi/流量后可能暂时解析失败 | 普通权限 |
| `<queries>`：`MAIN` + `LAUNCHER` intent | 「必要 App 白名单」页列出桌面应用供勾选 | 该页为空（防护本身不受影响） | 只查询带启动图标的桌面应用，不是 `QUERY_ALL_PACKAGES` |
| `<queries>`：`SENDTO` + `mailto` | 「反馈」判断有没有邮件客户端 | 有邮箱也被误判成没装，只能走复制兜底 | Android 11+ 包可见性要求；不申请 `QUERY_ALL_PACKAGES` |
| `REQUEST_INSTALL_PACKAGES` | 自动更新把校验过的 APK 交给系统安装器 | 只能手动去 release 页下载安装 | 仍由系统弹确认框，App 不能静默安装 |

**不申请**：`QUERY_ALL_PACKAGES`（ADB 档靠 `pm list packages` 拿列表，不需要）、位置、通讯录、存储、`READ_LOGS`、`READ_PHONE_STATE`、无障碍、设备管理员。App 不读剪贴板。

**已安装应用列表的读取边界**：只有用户打开「必要 App 白名单」页时才按上面的 `<queries>` 查询桌面应用，仅用于该页展示，只留在内存；落盘的只有用户勾选的包名（本机 DataStore）。ADB 档的包名由用户配对后通过 shell 查询，同样只在内存里比对名单。

## 6.1 必要 App 白名单（per-app 排除）

- **为什么不是域名表**：DNS 层无法区分查询由哪个 App 发出，只有两种选择——按域名放行（对所有 App 生效）或按 App 排除（整包不受保护）。后者才是用户说的「必要软件白名单」。
- **实现**：`Builder.addDisallowedApplication(pkg)`，在 `establish()` 之前逐个加入；每个包名单独 try/catch，已卸载的包名跳过，不让一个失效包名拖垮隧道。默认空；本应用自身始终排除。
- **生效方式**：排除列表属于隧道参数，改动必须重建隧道（重新 `establish()`，网络闪断一下）。设置页把「改动会重建隧道」写出来。
- **代价必须写在页面上**：被排除的 App 完全不走 tun，改用系统原始 resolver，**不受本防护保护**、仍可上报。这是「不误伤」的取舍，不是隐私增强。最多 64 个，防止把整机 App 全勾上。

## 7. 无线 ADB（Shizuku 式）——Phase 3

### 7.1 原理

Android 11+ 的「无线调试」分两个端口：配对端口（随机）与调试端口（默认 5555）。配对走 SPAKE2（`adb pair` 协议），用 6 位配对码换取 ADB 公钥信任；之后用普通 ADB 协议连 5555，执行 `pm uninstall --user 0 <包名>`。

参考 Shizuku 的做法：配对与连接都在本机完成（App 直接连 `127.0.0.1` 的配对端口），不需要电脑。实现上需要：TLS + SPAKE2 配对协议、ADB 帧协议、密钥对生成与保存（应用私有目录）。这部分工作量大，v0.1 只落状态机、UI 说明和不可逆操作清单，协议实现放 Phase 3，避免半成品误伤系统。

替代路径（不写代码也能用）：用户自己在「开发者选项 → 无线调试」里配对，用电脑执行同样的 `pm uninstall --user 0`；App 的「最终」档会给出可直接复制的命令清单。

### 7.2 用户需要做什么

1. 设置 → 关于手机 → 连点版本号开启开发者选项。
2. 开发者选项 → 无线调试 → 打开；点「使用配对码配对设备」，得到 IP:端口 + 6 位码。
3. App 内输入 IP:端口 与配对码 → 配对（密钥存本机）。
4. 确认要停用的组件清单（逐条显示包名 + 作用 + 影响）。
5. 执行停用；App 记录执行结果，提供「一键恢复」。

清单不再写死通用命令，而是 `assets/adb-targets.json` 按机型/版本分组：

- 前置门控：`Build.MANUFACTURER` 不是 Xiaomi / Redmi / POCO 时，整页显示「本页不适用」，不渲染任何包名或命令。
- 区域拆分：国内版（`region: cn`）与国际版（`region: global`）分组独立；国际版包名尚未核对时整组不展示，避免拿国内包名停错组件。`ro.miui.region` 读不到时只显示 `region: all` 的通用安全子集。
- 版本回落：读不到 `ro.miui.ui.version.name` / `ro.mi.os.version.name` 时判为「版本未识别」，只显示通用安全子集，待核分组不出现。
- 只有 `status=verified` 且 `safe_for_unknown=true` 的条目会生成命令，当前只有系统遥测 `com.miui.misightservice`。
- 运营商 DM、设备注册、AI 反诈等分组标 `needs-review` / `unsafe-default-off`，只展示包名与风险，**不生成停用命令**，直到按机型/版本核对完。
- 未知机型只展示「通用安全子集」，避免给用户一套可能让系统异常的操作。

### 7.3 不可逆 / 可逆

| 操作 | 可逆性 | 说明 |
| --- | --- | --- |
| `pm uninstall --user 0 <pkg>` | ✅ 可恢复 | 只对当前用户卸载，APK 仍在系统分区；`cmd package install-existing <pkg>` 可恢复。**不是**删系统分区文件 |
| 停用 DM / 注册组件 | ⚠️ 部分功能受影响 | 可能影响运营商 DM 注册、查找手机、系统更新推送、AI 通话反诈；恢复后一般可用，但注册状态可能要重新走一遍 |
| 系统 OTA 升级 | ❌ 会恢复 | 升级后用户级卸载状态被清空，需重新执行；这是预期行为，不是 bug |
| 已上报的数据 | ❌ 不可撤回 | 停用只阻止之后的上报，之前发出去的数据收不回来 |
| 账号 / 设备绑定 | ⚠️ 不会自动解除 | 小米账号、运营商侧的设备登记不受影响，需要用户自己去解除 |
| 关闭无线调试 | ✅ 立即失效 | ADB 授权随之失效；App 保存的密钥不再可用，重配即可 |
| 误停用导致功能异常 | ⚠️ 可恢复但麻烦 | 极端情况可能需要恢复出厂/线刷；因此 App 强制二次确认 + 提供恢复命令，不提供「全部停用」一键按钮 |

App 不做：不写 `/system`、不 `pm disable`（系统应用可能引起开机异常）、不改 `settings` 全局项、不 root。

## 8. 名单热更新

接口按运维给的定义：`GET https://dns.tuxai.org/shield/list.json`，字段 `domain / match / action / category / source`：

```json
{
  "version": 7,
  "updated_at": "2026-12-03T21:57:00+08:00",
  "entries": [
    {"domain": "dm.wo.com.cn", "match": "exact", "action": "block", "category": "carrier-dm", "source": "acxun/hyperos-dm-report report_public.md"},
    {"domain": "a.fxltsbl.com", "match": "suffix", "action": "block"},
    {"domain": "api.installer.xiaomi.com", "match": "exact", "action": "allow"}
  ]
}
```

- 内置 `assets/blocklist.json` 作种子（同样字段），断网可用；缓存在 `filesDir/blocklist.cache.json`。
- 种子与线上同源：`tools/sync-blocklist.sh` 从 `https://dns.tuxai.org/shield/list.json` 拉取并规范化写入内置名单，避免两套数据漂移。
- 解析器兼容：根节点数组、`entries/items/domains/rules` 任一数组键、`action` 缺省视为 block、`match` 含 suffix/wildcard 或域名以 `.`/`*.` 开头视为后缀。
- 更新：启动时若缓存超过 12 小时则在后台拉取；设置页提供「立即更新」。仅接受 `https://`，限制 1 MiB，逐条校验域名（不含 `..`、长度 ≤253）。
- 解析失败 / 条目为空 / 网络错误 → 保留旧名单，UI 显示来源与时间；不会把失败当成功。
- 匹配：精确 `HashSet` O(1)；后缀改为「逐级去掉最左标签、用 HashSet 查父域」，复杂度 O(标签数)，不再线性扫条目。实测（JVM）：2000 条名单 × 2 万次查询 5–6ms，解析 1001 条 8–10ms。
- `allow` 优先于 block。
- 热更新地址默认 `https://dns.tuxai.org/shield/list.json`，设置页可改。
- **签名**：名单用 ed25519 签名，App 内置公钥；`list.json.sig`（base64 64 字节，或 minisign 74 字节取末 64）。校验失败拒用并保留旧名单，防止服务器被拿下后推送放行隐私域名的假名单。详见 `docs/development.md`。
- **当前状态（2026-12-03）**：`dns.tuxai.org` 仍是 NXDOMAIN、证书自签，拉取会失败并回退内置名单——这是联调前的预期状态，不是代码问题。样例见 `docs/服务器-list-example.json`。

## 9. 隐私与数据流

App 端：

- 不采集设备标识、不采集使用行为、无第三方 SDK、无崩溃上报。
- 只在本机 DataStore 保存：档位、DoH 端点、名单地址、名单更新时间、累计拦截计数（**不保存被拦域名**）。
- 名单请求与 DoH 请求只带 DNS 报文本身；DoH 不带 Cookie / UA / 设备信息。

服务器 端（由运维负责，文档需与实现一致）：

- 接入层（nginx）：真实公网 IP、HTTP 方法、状态码、时间；**不记录查询域名**（已实测），daily × 14 天轮转。
- 解析层（dnsmasq）：查询域名、时间、类型、响应码；DoH 查询的源地址记为 `127.0.0.1`（nginx 本机转发），不是用户公网 IP。daily × 14 天轮转。
- 两表无「IP ↔ 域名」直接字段，但时间戳齐全，可按时间窗人工比对；文案不得声称「无法关联」。
- 历史问题：2026-12-03 之前 logrotate 信号错误（HUP）导致 14 天未真正生效，已改 SIGUSR2 并验证；协议里已如实披露。
- 看不到：HTTPS 内容、App 身份（除 IP 外）、设备型号。

详见 `docs/privacy-policy.md`。

### 9.1 自愿诊断上报（可选）

- 默认关闭；开启前展示实际载荷；只报白名单字段（版本、机型可关、档位、DoH 成败与耗时、错误类型、8 KB 堆栈、随机 install_id）。
- 本地环形缓冲 256 KB，关闭即清空；接收端 `https://dns.tuxai.org/report/v1`，每 IP 每小时 5 次、body ≤64 KB、落盘去 IP、保留 30 天。
- 协议第 6 节如实写明「服务器仍能看到连接 IP」。

## 10. 测试计划

1. JVM 单测：DNS 报文解析/合成（A/AAAA/EDNS0/异常包）、名单匹配、allowlist 生效、IPv4/UDP 校验和。
2. 真机（K60 至尊版，HyperOS 3 / Android 16）：
   - 三档开关、杀进程后恢复、切档、系统「始终开启 VPN」、通知权限拒绝。
   - 拦截回归：`dig @10.111.222.2 dm.wo.com.cn`（用 adb 或 termux）应得 `0.0.0.0`；`api.installer.xiaomi.com` 必须正常解析、能装应用。
3. 影响面回归（运维侧日志配合）：安装/更新应用、小米账号登录、推送、定位、通话，观察 24h 无异常再进下一档。
4. 隐私自查：抓包确认中级档无明文 53 出网、App 无多余请求。

## 11. 里程碑

- M1（本轮）：方案 + 仓库 + 可编译骨架 + MD3 主界面 + DNS 拦截链路 + 隐私协议。
- M2：真机联调、名单接口对接、DoH 加固验收、隐私 DNS 检测提示。
- M3：无线 ADB 配对与停用/恢复（Shizuku 式），逐组件确认影响面。

## 12. 需要拍板 / 待核

1. 应用显示名（「式遏」，包名 `org.tuxai.shield` 已定）。
2. 是否上架应用商店（影响签名、隐私政策链接、权限说明文案）。
3. 名单 JSON 的最终 URL 与字段（等运维）。
4. DoH 端点最终地址、证书与日志保留策略（等运维）。
5. 「最终」档默认停用哪些包（建议先 3 个：两个 DM + misight，guardprovider 影响反诈通话，单独勾选）。

## 13. 更新通道（v0.1.6 起）

- **清单**：`https://dns.tuxai.org/shield/latest.json` + `.minisig`，与名单同一套 ed25519 公钥；签名覆盖整个清单。
- **客户端顺序**：验清单签名 → 比对 `versionCode`（大于本地才提示）→ 用户点「下载并安装」→ HTTPS 下载到缓存 → 校验大小与 sha256 → `PackageInstaller` 会话写入 → 系统确认框。
- **fail-closed**：签名缺失/不合法、字段不合法（`apk_url` 必须 https、sha256 必须 64 位 hex、size>0）、sha256 不符，任一情况都不提示更新或拒绝安装，不回退到「直接装最新包」。
- **节流**：最多 24 小时查一次（`update_last_check`）；用户点「稍后」记 `update_skipped_version`，同一版本不再弹；设置页可手动强制检查。
- **种子定位**：只做手动兜底。卡片复制 magnet（含 webseed 指向 release 直链），App 不内置 DHT/分片/做种；真要 P2P 需单独评估移植成本与体积。
- **状态诚实**：429/失败不冒充成功；安装结果由 `UpdateInstallReceiver` 落 `update_install_status`，下次打开展示「已安装/已取消/失败原因」。

### 13.1 多源更新（v0.1.12 起）

要解决的是「服务器 被墙时还能拿到更新」，方案是**清单多镜像 + 种子兜底**，不内置 BT 引擎（评估见 [`p2p-evaluation.md`](p2p-evaluation.md)：libtorrent4j 每 ABI 约 4.3 MB，而它只能解决「下包」一步）。

- **镜像契约**：镜像根 = 服务器 `/shield` 那一层的镜像，布局一致（`latest.json`、`apk/<包名>`、`list.json`），签名文件原样同步。客户端只把文件名搬到镜像根下，不需要知道主源路径前缀。镜像单向同步、只拉不改——镜像能决定「给不给」，不能决定「给什么」。
- **候选顺序**：上次验签成功的源 → 主源 `dns.tuxai.org/shield/latest.json` → 清单里的 `mirrors[]` → 代码内置镜像（`Defaults.UPDATE_MIRROR_BASES`，供「第一次就撞上被墙」兜底）。
- **每个源 3 秒超时**（清单只有 1 KB），谁先「取到 + 验签通过 + 字段合法」就用谁；成功的源记进 `update_last_good_source`，下次先试它，避免每次都在被墙的主源上等 3 秒。
- **APK 也走多源**：主源 `apk_url` 失败后依次试 `<镜像>/apk/<同名文件>`；每个源下完都验大小与 sha256，不符就删文件换下一个源。全失败才报错。
- **种子兜底**：每次验签成功都会把清单原文缓存到本机（`update_cached_manifest`）。**全源失败时弹窗**「更新源都连不上」，给「复制磁力链接」按钮（用缓存清单里的 infohash 生成 magnet，含 webseed），并提示可以下完手动安装；本机从没成功检查过时如实说明「还没有种子信息」。
- **安全不变**：多源只提高可达性。镜像内容被改过也过不了 ed25519 验签，APK 仍要比对清单里的 sha256——镜像没有能力替换包。
- **验证方式**：在模拟器里把 `dns.tuxai.org` 在 `/etc/hosts` 指到黑洞（或断主源），确认 App 能通过镜像检查更新并下载安装。
