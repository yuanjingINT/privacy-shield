# 隐私防护

一个安卓 App：帮你把小米 / Redmi / POCO 手机上那些偷传数据的预装组件掐掉。**不用 root，不用解锁。**

## 怎么装（三步）

1. **下载**：首选 [GitLab 直链](https://git.tuxai.org/personal/privacy-shield/-/raw/v0.1.5-preview/dist/app-release.apk)（2.6 MB，最快最稳）。
   海外用户可用 [GitHub Release](https://github.com/yuanjingINT/privacy-shield/releases/tag/v0.1.5-preview)；GitHub 资产下载在部分网络会中途断开（约 600 KB 处），失败就换回 GitLab 直链。
   种子（可选，慢且会暴露你的 IP）：`magnet:?xt=urn:btih:becfb56a19d55da82cc328203fc1af0d74b45f39&dn=privacy-shield-v0.1.5-preview.apk`
2. **安装**：点开 APK，允许「安装未知来源应用」。
3. **打开**：点中间的大按钮 → 选 **中级防护** → 系统弹 VPN 授权时点允许。

首页显示「已防护」就好了。想确认网络通不通：进「设置」→ 点「测试 DoH 端点」，出现「端点可用 xxx ms」就正常。

## 三个档怎么选

- **低级**：只在本机拦域名，不用联网。够用、最省心。
- **中级**：**推荐**。在低级基础上，把 DNS 查询加密发到 `dns.tuxai.org`，运营商和 Wi-Fi 看不到你查了什么。
- **最终**：再加「用无线 ADB 停用预装组件」。还没做完，先别选。

设置里还有两件事：**必要 App 白名单**（默认空；把个别 App 排除出防护，代价是它不再受保护）和**反馈问题**（用系统邮件发到 `yuanjingint@tuxai.org`，正文你能看到、能删改）。

## 会关掉什么

换隐私是有代价的，App 首页会如实列出来：百度地图（含定位与导航）、**输入法云功能**（云输入、词库同步、语音输入；本地打字不受影响）、云查杀、部分云控、信息流、AI 反诈检测、运营商 DM 注册。**这些是代价，不是 App 坏了。** 开机、装应用、登录、推送、钱包、系统更新都不受影响。

## 名单从哪来、怎么更新

- 名单来自公开审计和公开追踪器列表，每条都带来源，拦不到的标「待核」，不瞎猜。
- App 每 12 小时自动更新一次，拉不到就继续用内置那份。
- **名单有 ed25519 签名**：App 内置一组公钥（可轮换，任何一把验过即接受），服务器被黑、名单被偷改时校验会失败，App 拒绝使用并保留旧名单。
- v0.1.2 起 App 支持多把公钥（轮换用），名单更新会验签；验不过就继续用旧名单。安装前请核对发布页里的 sha256。
- 系统更新、账号登录、主题商店、应用安装、钱包、推送、云服务、互传、小爱共 16 条显式放行——拦了手机会残废。App 名单详情里单列「官方放行」，每条写明为什么必须放过。

## 想自己搭一套

服务端代码在 [`server/`](server/)（名单、DoH、观察器、启停脚本）；镜像仓库：[GitHub](https://github.com/yuanjingINT/privacy-shield)。技术方案见 [`docs/plan.md`](docs/plan.md)，编译和签名见 [`docs/development.md`](docs/development.md)。

## 隐私

不采集设备信息、没有广告和统计 SDK。完整说明：[docs/privacy-policy.md](docs/privacy-policy.md)。

## 路线图

**更多系统即将支持。** 目前只覆盖小米、Redmi、POCO；后续 OPPO、vivo、荣耀、三星的遥测域名族会按同样的方式补（suffix 域名族 + 公开来源 + 签名名单），App 不用改匹配逻辑。

## 许可

MIT。预览版用自签名，正式版会换 key，到时需要卸载重装。
