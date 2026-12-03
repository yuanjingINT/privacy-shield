# v0.1.12-preview

两个新东西：**拦截日志**（只记被拦的域名），以及**更新源多镜像**（主源被墙也能更新）。

## 装哪个

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.12.apk>（kr22 直链，发布后生效）
- 种子（主通道）：`magnet:?xt=urn:btih:6aac30337b349b92468db9288dfac398bf8b9992&dn=privacy-shield-v0.1.12.apk`（infohash `6aac3033…`，exit-us 做种）
- 备用镜像：<https://74-50-65-177.sslip.io/shield/apk/privacy-shield-v0.1.12.apk>（海外只读镜像）
- 备用：本页 Release 附件

- 包名 `org.tuxai.shield`，版本 `0.1.12`（versionCode 13），minSdk 30（Android 11+）。
- 与 0.1.0–0.1.11 同一把签名证书，可直接覆盖安装。

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.12.apk` | 3,028,115 B | `c45a5e4496ae751ebed8b250c1e3465647bfbc9f87ec8d80c3c6c59e0353ddc1` |

## 拦截日志

- 设置 →「拦截日志」。**只记被拦的域名**：时间、域名、来源（内置名单/自定义/严格模式）、分类。
- 内存最多 200 条，最新在前；App 重启即清空；可一键关闭（关闭即清空）与手动清空。
- 不上传、不导出、不进诊断上报。
- 计数与日志走同一条回调：首页「本次已拦截 N 次」和日志条数不会对不上。

## 更新源多镜像

- 清单候选顺序：上次验签成功的源 → `dns.tuxai.org` → 清单里的 `mirrors[]`（当前含 exit-us 的 `sslip.io` 镜像）→ 代码内置镜像 → **硬编码 IP + SNI 兜底**（`74.50.65.177`，证书按 `74-50-65-177.sslip.io` 校验）。
- 每个源 3 秒超时，取到后必须验签通过才用；成功的源记在本机，下次先试它。
- APK 下载同样多源：主源失败就换镜像同名文件，每个都验大小与 sha256。
- 全部失败才弹「更新源都连不上」，给「复制磁力链接」按钮（用上次缓存的清单生成），可交给任意 BT 客户端。
- 不内置 BT 引擎（评估见 [`p2p-evaluation.md`](p2p-evaluation.md)）。

## 实测

- 在模拟器上用 `iptables` 把 kr22 的 IP 全部丢弃：检查更新照常成功，`lastGood` 自动落到 `https://74-50-65-177.sslip.io/shield/latest.json`。
- 镜像返回的清单与 kr22 逐字节一致，`.minisig` 返回 200，APK 的 sha256 与清单一致。
- 再把 DNS（UDP/TCP 53）也全丢弃并切飞行模式清空解析缓存，sslip 域名解析不出来（`ping` 报 unknown host），检查更新仍然成功——`lastGood` 变成 `https://74.50.65.177/shield/latest.json`，证明「硬编码 IP + SNI」这条兜底真的能走通（证书按 `74-50-65-177.sslip.io` 校验）。

## 建议搭配的 DNS

种子文件的 `comment` 与 README 都写了 `https://dns.tuxai.org/dns-query`。加密传输，但**不是匿名**：查询在 kr22 落地，服务器能看到 IP、域名与时间（14 天日志），介意就别用或自建。

## 众包上报自定义域名（默认关）

- 设置 → 诊断与上报 →「允许众包上报」。只上报你自己添加的自定义屏蔽域名，每次最多 100 条、去重。
- 每次发送前弹预览，逐条可取消；发送域名列表 + App 版本等接收端校验必需的字段，**不发时间戳、次数、任何没被拦的查询**。
- 服务器按域名聚合，人工核验后才可能进官方名单，来源标「用户众包」；关掉开关即停止。
- 上报体长这样（没有时间戳、次数或查询记录；版本字段是接收端校验必需的）：

  ```json
  {"schema":1,"install_id":"随机匿名ID","app_version":"0.1.12","android_version":"14",
   "protection_level":"low","blocklist_version":"2026.12.04-12",
   "custom_domains":["ads.example.com"]}
  ```

- 模拟器实测：开启后弹预览「已选 1 / 1 条」，取消勾选后变成「已选 0 / 1 条」且发送按钮不可用；关闭开关回到「不会发送任何域名」。

## 升级注意

装过 0.1.11 的设备会收到更新提示（versionCode 12 → 13），按系统弹窗确认安装即可。
