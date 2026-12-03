# v0.1.2-preview

2026-12-04。相对 v0.1.1：**名单签名公钥改为可接受集合**，为将来轮换 key 做准备（本版集合里仍只有老 key）。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.4 MB | `d24999fc50839040f8085a3ec2888b80a78253c77843fbfe42b5470fdcd17b8b` |

- 包名 `org.tuxai.shield`，版本 `0.1.2`，minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（预览自签名）。

## 种子

`dist/privacy-shield-v0.1.2-preview.torrent`，infohash `9a97caf952976b9206d5b97f69f9307dbf71c0a0`。

```
magnet:?xt=urn:btih:9a97caf952976b9206d5b97f69f9307dbf71c0a0&dn=privacy-shield-v0.1.2-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.2-preview%2Fdist%2Fapp-release.apk
```

GitLab 直链首选；种子备用（无 tracker，DHT 冷启动 60–90 秒）。BT 会暴露 peer IP，介意走 HTTPS。

## 这一版改了什么

- 公钥从单把改为集合文件 `assets/blocklist-public.keys`，任何一把验过即接受；旧单文件仍兼容。
- 轮换流程固定为「先发支持集合的 App → 再换服务端 key → 最后收缩到新 key」，避免已装用户名单冻结。
- 行为与 v0.1.1 一致：三档、MD3 大按钮、DoH 自检、失败警告条、ADB 分组清单。
- **注意：本版仍只认旧 key（`f8d2aed9aa649858`），多公钥只是为将来轮换铺路，并没有启用新 key。**

## 会关掉什么

云查杀不可用（本地扫描保留）、部分云控特性失效（不影响开机与更新）、安装器推荐位不加载、信息流可能加载失败、AI 通话反诈检测失效、NFC 反诈配置与举报不可用、运营商 DM 与电信自动注册通道断掉。

## 隐私

不采集设备标识、无第三方 SDK；中级档 DNS 查询发往 kr22，接入层不记录域名、解析层需域名执行黑洞、两表均保留 14 天。
完整协议：https://git.tuxai.org/personal/privacy-shield/-/blob/main/docs/privacy-policy.md

## 已知限制

只接管系统 resolver 的 DNS（自带 DoH、直连 8.8.8.8、私人 DNS 会绕过）；已建立连接与缓存不受影响；ADB 配对协议尚未实现。
