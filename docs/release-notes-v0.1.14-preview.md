# v0.1.14-preview · 式遏 GruadE

新图标 + 为 F-Droid 做准备的一版：功能与 0.1.13 一致，新增「签名不符就不弹更新」，并换上新图标。

## 装哪个

- 种子（主通道）：`magnet:?xt=urn:btih:20d32cc110c8d6d9ced2ce7c8a09061ee630b795&dn=privacy-shield-v0.1.14.apk`
- 直链（备用）：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.14.apk>
- 备用：本页 Release 附件

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.14.apk` | 3,017,627 B | `4fe4074989b0816e01d3690a7f78136c160e981877060029f449c8fe9ce0f896` |

- versionCode 15，minSdk 30（Android 11+）。
- 种子文件（643 B，12 片，sha256 `6eba458a…`）：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.14.torrent>；无 tracker，webseed 指向服务器直链；exit-us 做种中。
- 与 0.1.13 同一把签名证书（`474f32c9…`），可直接覆盖升级。

## 新东西

- **新图标**：三条竖线被一道横闸切断——「上报被截断」这个动作本身，对应名字「式遏」。图形占画布 47%，48px 实尺寸下三条竖线各 4px、横闸 24px，仍能读出结构；自适应前景层最远点 25.7dp，落在 66dp 安全区内。上一版青色盾牌归档在 `docs/brand/legacy/`。
- **签名守卫**：版本检查时先比对本机签名与发布证书（`474f32c9…`）。对不上（例如将来 F-Droid 版用 F-Droid 密钥签的包）就直接跳过，**不再弹一个点了也装不上的更新**；手动检查只提示一句原因。
- 仓库里补了 F-Droid 上架材料：`fastlane/metadata/android/{zh-CN,en-US}`（标题/简介/完整描述/changelog）、`docs/fdroid/org.tuxai.shield.yml`（草案，未提交）、`docs/fdroid/mr-body.md`（MR 正文模板）。
- 隐私政策、README、界面文案无变化；应用内的 24dp 盾牌（通知小图标）保持原样，未跟随桌面图标改动。

## 说明

F-Droid 版会用 F-Droid 的密钥签名，与本站/种子版的签名不同，**两个渠道的包不能互相覆盖，换渠道要先卸载**（应用数据只是设置和白名单勾选，重装代价很小）。这是路线决定：走 F-Droid 官方仓、不做可复现构建。
