# v0.1.11-preview

自定义屏蔽：自己填域名，只在本机生效。

## 装哪个

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.apk>（kr22 直链，发布后生效）
- 备用：本页 Release 附件 / GitHub Release

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.11.apk` | 2.98 MB（2,978,027 B） | `ae456e20f812d73c41f2f3de30549fdbd0ad56021577b75b0842bac0376af0e7` |

- 包名 `org.tuxai.shield`，版本 `0.1.11`（versionCode 12），minSdk 30（Android 11+）。
- 与 0.1.0–0.1.10 同一把签名证书，可直接覆盖安装。

## 有什么新东西

- **自定义屏蔽**（设置 → 自定义屏蔽）：填域名即拦，精确 + 子域；只在本机生效、不上传、不进诊断上报。
- **500 条上限**，支持导入/导出纯文本（一行一个，也接受逗号），导入会报「无效 / 重复 / 官方放行 / 超出上限」各几条，不静默吞。
- **内置放行优先**：官方放行的域名加不进来；`weixin.qq.com` 和 `dns.weixin.qq.com.cn` 写死不放（名单里本来就没有微信，但手滑加了会把微信弄死），添加时直接提示「不会生效（未添加）」。
- 改自定义名单**不断网、不重建隧道**：服务端热更新这份快照。

## 实测（模拟器，低级档）

- 添加 `ads.example.com` 后立即生效：`ping ads.example.com` → `127.0.0.1`（该域名本不存在，说明是本地合成的应答），子域 `x.ads.example.com` 同样命中。
- 添加 `weixin.qq.com`、`pay.weixin.qq.com` 被拒并提示「这条在官方放行名单里……（未添加）」，微信解析正常。

## 另外

本版附带一份 [`docs/p2p-evaluation.md`](../docs/p2p-evaluation.md)：内置 BT 引擎（libtorrent4j 每 ABI 约 4.3 MB）与「清单多镜像」的对比，结论是不建议内置，改动只在文档，代码未动。

## 升级注意

装过 0.1.10 的设备会收到更新提示（versionCode 11 → 12），按系统弹窗确认安装即可。
