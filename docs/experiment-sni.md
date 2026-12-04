# 实验：按 SNI 断连（experiment/sni-gate 分支）

**结论先说**：SNI 这一层本身可行、也不难；真正贵的是它必须先有的那套「全量 TCP 用户态转发」。
本分支的原型证明了前者（读 ClientHello 取 SNI、命中就 RST、**从不向上游发起连接**），
但也当场暴露后者：没有重传与拥塞控制的转发器连一次 1 MB 下载都跑不完。
所以按 Chief 定的口径——吞吐不过关就到此为止——这条实验到此结束，不接主线。

## 做了什么（都在本分支，不进 release、没有 UI 开关）

| 文件 | 作用 |
| --- | --- |
| `app/src/main/java/org/tuxai/shield/vpn/Tls.kt` | 从 TCP 载荷解析 TLS ClientHello 的 SNI（只读握手第一段，不解密、不存密钥） |
| `app/src/main/java/org/tuxai/shield/vpn/SniProbeService.kt` | 实验用 VpnService：全量路由 → TCP 443 本地完成握手 → 读 SNI → 命中 RST / 未命中再连上游转发；DNS 走一条最小 UDP 中继 |
| `app/src/main/java/org/tuxai/shield/SniMeasureActivity.kt` | 启动原型并跑一次测量的入口（adb 触发） |
| `sni-client/` | 独立测量客户端 APK（VPN 属于主 App，必须由别的包发起流量才进 tun） |
| `app/src/test/java/org/tuxai/shield/TlsSniTest.kt` | SNI 解析 6 例：正常、大小写、分片不完整、非 TLS、无 SNI、前置 padding 扩展 |

## 实测（Android 模拟器，API 35，x86_64）

**能跑通的部分**（logcat tag `SniProbe`，均为真实客户端流量）：

```
PASS sni=example.com            ← 读出 SNI，转发
PASS sni=speed.cloudflare.com   ← 同上
BLOCK sni=data.bilibili.com     ← 命中名单，直接 RST，未连上游（重复 4 次，稳定）
```

`BLOCK` 那条是本实验的核心：域名命中后**没有任何到目标的 socket**，客户端在收到 RST 时墙内的
连接还没出过本机。SNI 解析单测 6/6 通过，含「ClientHello 被 TCP 分段」与「padding 扩展在 SNI 前」
这两种真实场景。

**跑不通的部分**：转发器。客户端发起 HTTPS 后，服务端收到 PASS，但连接在后续数据阶段停住——
客户端反复重试握手（多次 `PASS sni=example.com`），下载始终没有完成。原因是原型没有：

- 重传定时器（丢包就永久卡住）；
- 拥塞控制与对端窗口的严格跟随（只做了 256 KB 的在途上限）；
- 有序释放与 FIN 半关闭的完整状态机。

模拟器上还遇到两个环境问题，记录备查：`VpnService.protect()` 在该模拟器上返回 `false`，
退回到 `Network.socketFactory` 才能出网；`Theme.NoDisplay` 的 Activity 必须在 `onCreate` 里
`finish()`，否则 `onResume` 抛 `IllegalStateException`。

## 三个要量的数

| 指标 | 结果 |
| --- | --- |
| 握手延迟（TLS 首字节） | **未取到可信值**。转发器在握手后即卡住，测出来的数字没有意义；不做数 |
| 吞吐（10 MB） | **未完成**。1 MB 也跑不完；`speed.cloudflare.com` 的 10 MB 直接下载（不经隧道）17 Mbps 只是基线，不能当特性数据 |
| 空闲一小时耗电 | **未测**。模拟器的电池统计没有意义，必须在 K60 至尊版上量 |

能耗的测法（真机接上后照做）：充满电 → 飞行模式关、Wi-Fi 开 → 开原型挂 1 小时（屏幕灭）→
`adb shell dumpsys batterystats --charged org.tuxai.shield` 取 `Estimated power use` 差值，
再与「同条件不开原型」对比，两个数都要有。

## 工程量估计（按 AdGuard 那套的最低可用标准）

- 用户态 TCP：TCB、重传/RTO、拥塞控制、SACK、窗口缩放、IPv6、分片、FIN/RST 全状态机 —— **2–3 周**；
- 多流量并发与吞吐优化（零拷贝/批量写 tun、jumbo buffer）—— **3–5 天**；
- DNS 与既有 `DnsEngine` 合并成一套（现在原型里是两条路径）—— **3 天**；
- QUIC/HTTP3 不走 TCP，SNI 断连对它无效，要么放弃这部分，要么另做 UDP 侧（本实验未做）—— 另计；
- 真机吞吐/耗电回归、兼容性（系统应用、热点、双卡切换）—— **1 周**。

合计约 **4–5 周**，且会带来持续的真机回归成本（每个新系统版本都要重测转发器）。

## 建议

维持「暂缓」：域名层（DNS 名单 + 服务器侧黑洞）已经覆盖绝大部分上报路径，剩余漏网（HTTPDNS、
缓存 IP）要付的是整套 TCP 转发的长期维护成本。要做也得先解决一个前置问题——
**QUIC/HTTP3 不走 TCP，SNI 断连天然漏掉**，而主流 App 正在往 HTTP/3 迁移。

不做证书中间人这条红线在本实验里也没动过：全程只读握手里的明文 SNI，没有 CA、没有解密。
