# 新应用：式遏 / GruadE（org.tuxai.shield）

## 这个应用做什么

把小米 / Redmi / POCO 预装的遥测、广告与远程管理组件在 DNS 层拦掉：一个只处理 DNS 的本地 VPN 服务，把监控域名答成 `0.0.0.0`，其余流量完全走原网络。不 root、不解锁、不接管其它流量。

- 开源、MIT，源码在本仓库；应用 ID `org.tuxai.shield`。
- 三档防护：本地拦截 / 加密 DNS（DoH）/ 加密 DNS + 停用预装组件。
- 名单带 Ed25519 签名，热更新；更新源多镜像 + 磁力兜底。

## 构建

- 干净 clone 直接 `./gradlew assembleRelease` 即可；仓库里没有预置的 `*.apk`/`*.aar`/`*.so`/`*.jks`（仅 Gradle wrapper jar）。
- 依赖全部来自 Maven Central / Google Maven；没有私有仓库。
- 没有 `keystore.properties` 时会产出 unsigned APK——正是 F-Droid 需要的。

## AntiFeatures

**不填 `TetheredNet`。** 依据 Anti-Features 原文：有简单配置项能指向公开可用/可自建替代服务器时不予标注。本应用设置页有可编辑的：

- 「DoH 端点」——`SettingsScreen.kt:100`
- 「名单地址」——`SettingsScreen.kt:126`

服务端代码（MIT）在本仓库 `server/`，可自建后把上述两个地址指向自己的实例。

## 签名说明

已知：F-Droid 用自家密钥签名，与本项目发布签名（`474f32c9…`）不同，换渠道需卸载重装。应用在签名与发布签名不符时会**关闭自动更新弹窗**（`UpdateRepository.signerMatchesRelease`），F-Droid 版不会反复提示装不上的更新。

## Checklist

- [x] 源码可公开 clone，干净构建（无预置二进制）
- [x] `fastlane/metadata/android/{zh-CN,en-US}` 元数据齐
- [x] 描述、分类、License（MIT）
- [x] 签名差异行为已在应用内处理
- [ ] v0.1.15 打 tag 后把 `Builds.commit` 的占位（`REPLACE_ME_WITH_v0.1.15_COMMIT`）换成 tag 指向的提交，并删掉这一行的占位说明
- [ ] `fastlane/metadata/android/*/changelogs/16.txt` 随 0.1.15 提交一起进仓库（F-Droid 从 tag 树读文案）
