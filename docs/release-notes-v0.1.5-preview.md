# v0.1.5-preview

2026-12-04。修上报被限速时的提示：**不再显示原始状态码、不自动重试、也不冒充发送成功**。功能与 v0.1.4 一致。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.6 MB | `00b19231ba5d4f5194e55f48e1b702f99a64124c2586c043c5d69319f3c9fd05` |

- 包名 `org.tuxai.shield`，版本 `0.1.5`（versionCode 6），minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（预览自签名，与 v0.1.0–v0.1.4 同一把，可覆盖安装）。

## 种子

`dist/privacy-shield-v0.1.5-preview.torrent`，infohash `becfb56a19d55da82cc328203fc1af0d74b45f39`。

```
magnet:?xt=urn:btih:becfb56a19d55da82cc328203fc1af0d74b45f39&dn=privacy-shield-v0.1.5-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.5-preview%2Fdist%2Fapp-release.apk
```

## 这一版改了什么

- **429 走单独分支**：响应里读 `Retry-After`（秒数或 HTTP 日期）或 JSON 的 `retry_after`，界面显示「未发送：提交次数过多，请 N 分钟后再试」，不再出现 `HTTP 429` 这种原始状态码；读不到等待时间就显示「请稍后再试」，不猜数字。
- **不自动重试**：429 不触发任何重试，避免继续占用配额；本地缓冲保留，等窗口过去再手动发。
- **状态诚实**：429 不算成功——不清空缓冲、不写「已发送」时间、消息用错误色而不是成功色（`error` 而非 `primary`）。
- 其它失败显示「发送失败：<原因>」，成功仍显示「已发送（不含域名与 IP）」。
- 单测覆盖：`Retry-After` 秒数与 HTTP 日期（含服务器把星期几写错的情况也要能解析）、JSON 字段回退、消息里不出现状态码。

## 验证

- 装到模拟器上真实打了一次线上端点：服务端返回 429（`retry_after` 约 3599 秒）时，界面显示「未发送：提交次数过多，请 59 分钟后再试」，没有自动重试、缓冲未清空。
- 同一分钟用 curl 打同端点：`400` 的非法请求不占配额（接收端已改成校验通过才计数），合法请求带 `retry-after: 3482` 也走同一条提示。
- 服务端限速键的异常（我这个出口被判定已超 5 次、实际只发了 3 次）另外追给运维，不在本版范围内。

## 已知限制

- 与 v0.1.4 相同：无线 ADB 停用预装组件仍是 Phase 3；预览版自签名；只覆盖小米 / Redmi / POCO 域名族。
