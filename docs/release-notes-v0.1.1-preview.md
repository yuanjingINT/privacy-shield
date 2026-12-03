# v0.1.1-preview

2026-12-04。相对 v0.1.0：**名单更新启用 ed25519 签名校验**（fail-closed），修复「服务器被拿下后可推假名单」的风险。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.4 MB | `4f05c017928c24a324de347461c0e5ca8cdd813548468cdc3dc76cf84377faed` |

- 包名 `org.tuxai.shield`，版本 `0.1.1`，minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（预览自签名，非商店密钥）。

## 种子

`dist/privacy-shield-v0.1.1-preview.torrent`，infohash `240dae4d1fde07059a8b8c3e2af0bf904e3a5cc9`。

```
magnet:?xt=urn:btih:240dae4d1fde07059a8b8c3e2af0bf904e3a5cc9&dn=privacy-shield-v0.1.1-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.1-preview%2Fdist%2Fapp-release.apk
```

GitLab 直链首选；种子作为直链够不到时的备用（无 tracker，DHT 冷启动 60–90 秒，实测约 13 KiB/s）。BT 会暴露 peer IP，介意走 HTTPS。

## 这一版改了什么

- 拉名单时同时取 `list.json.sig`（或 `.minisign`），用内置 ed25519 公钥验签；验不过就拒用并保留旧名单。
- 公钥 key id `f8d2aed9aa649858`；与线上 v3 名单端到端验签通过，篡改一个字节即失败。
- 其余功能与 v0.1.0 一致：三档、MD3 大按钮、DoH 自检、失败警告条、机型门控的 ADB 分组清单。

## 会关掉什么

云查杀不可用（本地扫描保留）、部分云控特性失效（不影响开机与更新）、安装器推荐位不加载、信息流可能加载失败、AI 通话反诈检测失效、NFC 反诈配置与举报不可用、运营商 DM 与电信自动注册通道断掉。

## 隐私

不采集设备标识、无第三方 SDK；中级档 DNS 查询发往 kr22，接入层不记录域名、解析层需域名执行黑洞、两表均保留 14 天。
完整协议：https://git.tuxai.org/personal/privacy-shield/-/blob/main/docs/privacy-policy.md

## 已知限制

只接管系统 resolver 的 DNS（自带 DoH、直连 8.8.8.8、私人 DNS 会绕过）；已建立连接与缓存不受影响；ADB 配对协议尚未实现。
