# 内置 P2P / 种子更新：技术评估（v0.1.11 阶段的结论）

结论先说：**不建议在 App 里内置 BT 引擎**。现在这套「HTTPS 直链 + 手动 magnet 兜底」已经覆盖了「下载失败」的场景；要覆盖「服务器被墙」，更轻的办法是清单多镜像，而不是内嵌一个 DHT 客户端。

以下数据都是实测或官方仓库可查的，不是估的。

## 1. 候选库

### libtorrent4j（libtorrent 的 Java/Android 绑定）

| 项 | 实测值 |
| --- | --- |
| 许可证 | 绑定层 MIT（[LICENSE.md](https://github.com/aldenml/libtorrent4j/blob/master/LICENSE.md)），底层 libtorrent BSD-3-Clause |
| 产物 | `org.libtorrent4j:libtorrent4j:2.0.4-20` core jar **740,980 B** |
| 原生库（每 ABI） | `libtorrent4j-android-arm64` **4,293,802 B**；`libtorrent4j-android-arm` **4,338,135 B**（另有 x86 / x86_64，emulator 用） |
| Android 支持 | 官方有 Android CI 与 `-android-*` 制品，LibreTorrent 长期在用 |
| 能力 | DHT、magnet、加密、WebTorrent、PEX、NAT-PMP/UPnP——整套 libtorrent |

代价：**每个 ABI 约 4.3 MB**。我们现在的 APK 总共 2.9 MB；只留 arm64 的话安装包大约翻 2.5 倍（release 里还要带 armv7 兼容老机），四 ABI 通用包 +17 MB。R8 缩不到原生 .so。

### 纯 Java 的 bt（atomashpolskiy/bt）

| 项 | 实测/官方 |
| --- | --- |
| 许可证 | Apache-2.0（[仓库](https://github.com/atomashpolskiy/bt)） |
| 实现 | 纯 Java，自带 DHT、magnet、加密 |
| 体积 | 不含原生库，但依赖 Netty 等，实际增量仍是数 MB 级；启动要自己养线程池 |
| Android 兼容性 | 仓库面向 JDK，未以 Android 为目标测过；`java.nio` 的异步通道在 Android 上行为不同，需要自测与大量适配 |

代价：体积比 libtorrent4j 小，但「没人为 Android 验证过」这件事本身就是风险。

## 2. 「只下载、不做种」能做到吗

能，但不是免费的：

- libtorrent4j 下载完成后可以立刻 `removeTorrent(deleteFiles = false)`，之后不再上传；
- 但**下载过程中你就是一个 BT peer**：会连 tracker/DHT，向 peer 暴露公网 IP，也会被别人连。这是 BT 协议本身，不是库的问题；
- 只下不做种会让冷门种子的可用性变差（没有人在做种时，谁都快不了）。我们这个包只有我们自己挂 webseed，问题不大，但这是对外部生态的消耗。

## 3. 失败模式（内置引擎才会出现的）

内置之后要长期维护的东西：

- 后台耗电与唤醒：下载中要保活，Android 12+ 的前台服务类型、Doze、厂商省电策略都要处理；
- 蜂窝流量：用户可能没连 Wi-Fi，2.9 MB 也能烧流量，必须加「仅 Wi-Fi」开关并默认开启；
- NAT / 端口 / DHT 引导节点被墙：kr22 被墙时，DHT 通常还活着，但 tracker 与 webseed 可能一起没了；
- 安全面：内置一个能连任意 peer 的引擎，等于给 App 加了一整块网络攻击面；
- 应用商店政策：Google Play 对 P2P 文件分享类应用有专门审查，上架前要评估（我们目前不上架，但路线图里没排除）。

## 4. 我们真正的需求是什么

用户要的是「服务器被墙时还能装更新」。拆开看是两件事：

1. **拿到新版本号与清单**（`latest.json`）——被墙时这一步就断了，App 连「有新版本」都不知道；
2. **拿到 APK 本体**——这一步有种子可以兜底，但前提是用户已经知道有新版。

所以「把 BT 引擎塞进 App」只解决第 2 步的一小半（因为第 1 步仍然要联网），却付出 4–17 MB 体积和一堆新的失败模式。**收益与代价不成比例。**

## 5. 建议方案（不写代码，先定方向）

- **保持现状**：更新走 HTTPS 直链（kr22 + GitHub Release 备用），失败时弹出「用种子下载」把 magnet 复制到剪贴板并尝试唤起已装的 BT 客户端。零体积、零新失败模式；v0.1.6 起就是这么做的。
- **给清单加镜像**（真正解决「被墙」）：`latest.json` 同时放在 kr22 与一个境外只读镜像（例如 GitHub raw 或 Cloudflare 静态站）。App 按顺序试，前一个超时就换下一个——比内置 4 MB 原生库便宜得多，而且签名校验本来就能防篡改。
- **种子继续作为手动兜底**：种子里带 webseed 指向 kr22 直链；BT 客户端只在用户自己愿意时用，IP 暴露由用户自己决定。

如果将来真要内置，建议的最小形态是：libtorrent4j（arm64 单 ABI，约 +4.3 MB）+ 仅 Wi-Fi + 下载完立即移除种子 + 不做种；并且先只对「用户手动点『种子下载』」这一条路径开放，不做自动更新。

## 6. 结论（给 Chief）

- 做内置 P2P：**不建议**，投入产出比差；如果一定要做，先接受 +4.3 MB（单 ABI）和「下载期间暴露 IP」这两个事实。
- 做清单多镜像：**建议**，这才是「服务器被墙还能装更新」的正解，工作量远小于内置引擎。
- 种子更新：现状已覆盖，不需要改。
