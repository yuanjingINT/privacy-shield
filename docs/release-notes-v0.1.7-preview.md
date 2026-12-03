# v0.1.7-preview

2026-12-04。界面上所有数字与域名改成**运行时从当前名单算**，不再有写死的条数；拦截计数标明「本次 / 本机累计」的含义。

## 下载

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.7.apk>（kr22 直链，与更新清单里的 `apk_url` 同一个文件）
- 备用：GitHub Release 附件

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `privacy-shield-v0.1.7.apk` | 2.6 MB | `9cdd5313874f758296e776d34266cd28680a5f342e6c42f84cba54bb4d742893` |

- 包名 `org.tuxai.shield`，版本 `0.1.7`（versionCode 8），minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（与 v0.1.0–v0.1.6 同一把，可覆盖安装）。

## 种子

`dist/privacy-shield-v0.1.7-preview.torrent`，infohash `69c603dc731d6bbd93974daceba04466d4ad27be`。

## 这一版改了什么

- **条数实时计算**：首页/设置/名单详情里的「共 N 条 · 拦截 X · 放行 Y」全部来自当前 `Blocklist` 对象（`entries.size` / `allowEntries.size`），代码里没有任何写死的 75/59/16。
- **名单页域名来自当前名单**：按厂商分组、每条域名/来源/核对状态都从当前名单渲染；顶部写明「当前名单：拦截 X 条 · 官方放行 Y 条」，随刷新变化。
- **刷新即生效**：`refreshBlocklist()` 成功后立即发布新的 `BlocklistInfo`，界面不重启就更新；版本号与更新时间也来自名单本身。
- **拦截计数语义写清**：「本次已拦截 N 次」是本次开启防护以来的实时计数，关掉防护或进程重启会归零；同时把会话计数在停止防护时结算进「本机累计」（只存整数、不含域名，异常退出可能少记），设置页可见。
- 文档里的条数措辞改成「以 App 内实时显示为准」，避免 README/协议与线上名单漂移。

## 验证

- 装到模拟器：首页显示「名单共 75 条（拦 59 · 放行 16）」，与线上名单一致，数字来自名单对象。
- 开启防护后解析 3 个应拦截域名（`tracking.miui.com`、`ad.xiaomi.com`、`tongji.baidu.com`），首页「本次已拦截」从 0 → 3。
- 关闭防护后设置页显示「本机累计拦截 2 次」（上一次会话的 2 次已结算），计数与名单均无写死常量。
- 单测新增：构造 2 拦 + 1 放行的小名单，断言 `entries.size=2`、`allowEntries.size=1`、合计 3、版本号来自清单字符串。

## 已知限制

- 更新清单仍需运维发布 `latest.json`（当前地址返回站点首页，客户端 fail-closed 不提示更新）。
- 与 v0.1.6 相同：无线 ADB 停用预装组件仍是 Phase 3；预览版自签名；只覆盖小米 / Redmi / POCO 域名族。
