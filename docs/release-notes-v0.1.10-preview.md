# v0.1.10-preview

严格模式（实验性，默认关闭）。

## 装哪个

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.10.apk>（kr22 直链，与更新清单同一个文件）
- 备用：本页 Release 附件 / GitHub Release
- 种子：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.10.torrent>（infohash `1f2008bb47264e017fe2ad57b6ba9542b68af60b`）
  - `magnet:?xt=urn:btih:1f2008bb47264e017fe2ad57b6ba9542b68af60b&dn=privacy-shield-v0.1.10.apk`
  - 种子内 `length=2961203`、12 个分片，webseed 指向 kr22 直链；用 BT 下载会暴露你的 IP，介意就只走 HTTPS

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.10.apk` | 2.9 MB | `c4602c88a91e8e90cc6765529a007e7ab7089f3ea5d0bf45029c17676133f7cb` |

> 这版大小与 0.1.9 完全一样（2,961,203 B），运维一开始也以为是拿错包，逐字节 `cmp` 过：内容不同，纯属 zip 对齐巧合，sha256 与 `versionCode` 都能区分。

- 包名 `org.tuxai.shield`，版本 `0.1.10`（versionCode 11），minSdk 30（Android 11+）。
- 与 0.1.0–0.1.9 同一把签名证书，可直接覆盖安装。

## 有什么新东西

- **严格模式（默认关）**：拦掉六个 App 自带的 HTTPDNS 端点，逼它们回落到系统 DNS，让名单真正生效：

  ```
  httpdns.bilivideo.com        httpdns.bcelive.com
  httpdns.meituan.com          httpdnsmultiapi.meituan.com
  union-httpdns.gslb.yy.com    httpdns.alicdn.com
  ```

  打开时会弹窗列出这六条并讲清代价：没有回落逻辑的 App 可能首屏变慢，极少数可能报错；**微信支付与系统服务不受影响**（微信和 Apple 的 DNS 端点不在拦截范围内）。随时可关。
- 这六个域名写死在 App 代码里，**不进名单文件**——名单解析器是「非 allow 即 block」，用新动作会让老客户端误当拦截执行。
- 开关改动会重建隧道，网络闪断一下；不开这个开关，行为与 0.1.9 完全一致。

## 实测（模拟器，低级档）

打开严格模式后，`httpdns.meituan.com`、`httpdns.alicdn.com`、`union-httpdns.gslb.yy.com` 都被本机拦成 `0.0.0.0`；`dns.weixin.qq.com.cn`、`api.bilibili.com`、`example.com` 照常解析。关掉后美团端点立即恢复真实 IP，本机累计拦截计数如实 +3。

## 升级注意

- 装过 0.1.9 的设备会收到更新提示（versionCode 10 → 11），按系统弹窗确认安装即可。
- 严格模式默认关闭，升级本身不改变你的网络行为。
