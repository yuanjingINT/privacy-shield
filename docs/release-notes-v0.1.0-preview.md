# v0.1.0-preview

首个可安装预览版，2026-12-03。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.4 MB | `7280f3972d1bcd09bf331acdeeabf05092d5cf030133e0b3f4991bedc0785310` |

- 包名 `org.tuxai.shield`，版本 `0.1.0`，minSdk 30（Android 11+），targetSdk 35。
- 签名：预览用自签名证书，SHA-256 指纹 `474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`。**不是**应用商店发布密钥；正式版会换 key，届时需要卸载重装。
- 校验：

```bash
sha256sum app-release.apk
apksigner verify --print-certs app-release.apk
```

## 种子

`dist/privacy-shield-v0.1.0-preview.torrent`（564 B），infohash `a4ef78ded265b0c682fe1a343832fa5e6de3e412`。

```
magnet:?xt=urn:btih:a4ef78ded265b0c682fe1a343832fa5e6de3e412&dn=privacy-shield-v0.1.0-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.0-preview%2Fdist%2Fapp-release.apk
```

三条分发路径都已实测：GitLab 直链（GB 级带宽，首选）、torrent 里的 BEP19 webseed、以及做种机的 **DHT 做种**（无 tracker，冷启动约 60–90 秒发现节点，实测约 13 KiB/s，2.4 MB 约 3 分钟）。**BT 会把下载者 IP 暴露给 peer 与做种者**，与本项目的隐私立场有冲突：介意就走 HTTPS 直链。无论哪种方式，安装前必须核对 sha256。

## 安装

1. 手机允许安装未知来源应用（浏览器/文件管理器）。
2. 打开 APK 安装；或 `adb install app-release.apk`。
3. 首次开启防护时系统会弹 VPN 授权，允许后主页大按钮生效。

## 三档防护

| 档位 | 做什么 | 依赖 |
| --- | --- | --- |
| 低级 | VpnService 在本机把名单域名应答成 `0.0.0.0`，其它流量不经过 VPN | 无 |
| 中级 | 低级 + DNS 经 `https://dns.tuxai.org/dns-query`（DoH）加密转发 | 网络 |
| 最终 | 中级 + 无线 ADB 停用预装组件（Phase 3，本版只有说明与分组清单，不执行） | 开发者选项 + 无线调试 |

名单版本 `2026.12.03-3`：40 条 block + 12 条 allow，按域名族（suffix）覆盖子域；`api.installer.xiaomi.com`、OTA、账号、主题、推送、钱包、云服务显式放行。

## 这档会关掉什么

开启后主页会显示当前名单的实际代价（只列会伤及功能的族）：

- 云查杀不可用（本地扫描保留），安全中心上报停止
- 部分云控特性失效（不影响开机与系统更新）
- 安装器推荐位不加载（`api.installer.xiaomi.com` 正常）
- 信息流可能加载失败
- AI 通话反诈检测失效（通话本身不受影响）
- NFC 反诈配置与举报不可用
- 运营商 DM / 电信终端自动注册通道断掉（按卡而异）

## 隐私

- 不采集设备标识、不上报使用行为、无第三方 SDK；本机只存档位、端点、名单时间与累计拦截次数（不存域名）。
- 中级/最终档的 DNS 查询会发往 kr22 的 DoH 服务：接入层不记录域名，解析层需要域名才能执行黑洞，两表均保留 14 天，不记录 IP 与域名的直接对应（但时间戳可人工比对）。
- 完整说明：[docs/privacy-policy.md](https://git.tuxai.org/personal/privacy-shield/-/blob/main/docs/privacy-policy.md)

## 已知限制

- 只接管系统 resolver 的 DNS：应用自带 DoH/DoT、直接连 `8.8.8.8:53` 或按 IP 直连时拦不到；系统「私人 DNS」开启会让域名拦截失效。
- 已建立的连接与 DNS 缓存不受影响。
- DoH 连续 3 次失败时主页弹警告条，设置页可「测试 DoH 端点」自检。
- 最终档的 ADB 配对协议尚未实现；本版只提供按机型/版本分组的说明与通用安全子集。

## 反馈

仓库 issue：https://git.tuxai.org/personal/privacy-shield/-/issues
