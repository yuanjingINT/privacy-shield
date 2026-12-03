# v0.1.14-preview · 式遏 GruadE

为 F-Droid 做准备的一版：签名守卫 + 上架材料。功能与 0.1.13 一致，仅新增「签名不符就不弹更新」。

## 装哪个

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.14.apk>（服务器直链，发布后生效）
- 种子：发布后填 infohash（exit-us 做种）
- 备用：本页 Release 附件

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.14.apk` | 3,028,175 B | `5cb4662b3a8219ee2277595a22b0ce4a618d817e877893a66e374763f869b05e` |

- versionCode 15，minSdk 30（Android 11+）。
- 与 0.1.13 同一把签名证书，可直接覆盖升级。

## 新东西

- **签名守卫**：版本检查时先比对本机签名与发布证书（`474f32c9…`）。对不上（例如将来 F-Droid 版用 F-Droid 密钥签的包）就直接跳过，**不再弹一个点了也装不上的更新**；手动检查只提示一句原因。
- 仓库里补了 F-Droid 上架材料：`fastlane/metadata/android/{zh-CN,en-US}`（标题/简介/完整描述/changelog）、`docs/fdroid/org.tuxai.shield.yml`（草案，未提交）、`docs/fdroid/mr-body.md`（MR 正文模板）。
- 隐私政策、README、界面文案无变化。

## 说明

F-Droid 版会用 F-Droid 的密钥签名，与本站/种子版的签名不同，**两个渠道的包不能互相覆盖，换渠道要先卸载**（应用数据只是设置和白名单勾选，重装代价很小）。这是路线决定：走 F-Droid 官方仓、不做可复现构建。
