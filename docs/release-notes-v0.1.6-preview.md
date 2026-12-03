# v0.1.6-preview

2026-12-04。新增**自动检测更新**：签名清单 + HTTPS 下载 + sha256 校验 + 系统安装器；种子只做手动兜底。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.6 MB | `df2cdba59128b907ea45a6531173208935c6054f9cfbab8a8ed0d7268cd7b601` |

- 包名 `org.tuxai.shield`，版本 `0.1.6`（versionCode 7），minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（与 v0.1.0–v0.1.5 同一把，可覆盖安装）。

## 种子

`dist/privacy-shield-v0.1.6-preview.torrent`，infohash `46452a956ff37399dc92e18d5289681862cbc83a`。

```
magnet:?xt=urn:btih:46452a956ff37399dc92e18d5289681862cbc83a&dn=privacy-shield-v0.1.6-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.6-preview%2Fdist%2Fapp-release.apk
```

## 这一版改了什么

- **启动检查更新**：最多 24 小时一次，拉 `https://dns.tuxai.org/shield/latest.json` 与签名（`.minisig`/`.sig`），复用名单那套 ed25519 公钥集合验签。
- **验证顺序固定**：先验清单签名 → 比对 `versionCode`（只有更大才提示）→ 用户点「下载并安装」→ HTTPS 下载 → 校验 `apk_size` 与 `apk_sha256` → `PackageInstaller` 会话写入 → 系统确认框。
- **fail-closed**：签名缺失/不合法、字段不合法（`apk_url` 必须 https、sha256 必须 64 位 hex、size>0）、大小或 sha256 不符，任一情况都不提示或拒绝安装，**不退回「直接下载最新包」**。
- **安装不可能静默**：只申请 `REQUEST_INSTALL_PACKAGES`，通过 `PackageInstaller` 交给系统，确认框由系统弹；卡片上写明了这一点。
- **更新卡片**：版本号、大小、sha256 前 12 位、可选的「会关掉什么」摘要；当前版本低于 `min_compatible_versionCode` 时红色提示「建议尽快更新」。
- **种子兜底**：卡片上的「用种子下载」复制 magnet（含 webseed 指向 release 直链）并尝试唤起已装的 BT 客户端；App 内**不内置** DHT/分片/做种。
- **状态诚实**：安装结果由 `UpdateInstallReceiver` 落盘，下次打开展示「已安装 / 已取消 / 失败原因」；「稍后」记住被忽略的版本号，同一版本不再弹；设置页可手动强制检查。
- 隐私协议补「检查更新」一节：服务器能看到 IP 与请求时间，不带设备标识；安装必须用户确认；BT 会暴露 IP。

## 验证

- 单测 6 例覆盖清单解析（缺字段/非法 URL/坏 sha256/零大小一律拒绝）、版本比较、magnet 生成、sha256 工具。
- 装到模拟器：设置页出现「检查更新（当前 v0.1.6）」，点击不崩溃；当前清单地址尚未由运维发布（现在返回的是站点首页 HTML），客户端按 fail-closed 处理——不弹更新卡片、只在诊断里记一条失败。

## 已知限制

- 更新清单需要运维在 kr22 上加 nginx 路由并发布签名文件后才可用；在此之前本版不会提示任何更新。
- 与 v0.1.5 相同：无线 ADB 停用预装组件仍是 Phase 3；预览版自签名；只覆盖小米 / Redmi / POCO 域名族。
