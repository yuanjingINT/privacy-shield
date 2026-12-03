# F-Droid 上架准备（org.tuxai.shield）

F-Droid 收的是**构建配方**，不是 APK：向 `gitlab.com/fdroid/fdroiddata` 提 MR，加一个 `org.tuxai.shield.yml`，构建机从源码编、**用它自己的密钥签名**。下面是我们这边已经做好的三件事和一条硬冲突。

## 硬冲突：签名

| 渠道 | 签名 | 后果 |
| --- | --- | --- |
| 我们自己的包（GitHub / 服务器 / 磁力） | 发布证书 `474f32c9…` | 自动更新正常 |
| F-Droid 版 | F-Droid 的密钥 | 两个渠道的包**不能互相覆盖升级**，换渠道要先卸载 |

App 侧已处理：`UpdateRepository` 在版本检查时先比对本机签名与 `Defaults.EXPECTED_APK_CERT_SHA256`，**对不上就直接返回 `SignatureMismatch`，不弹更新**（手动点「检查更新」只给一句说明）。debug 构建跳过这条检查，免得本地联调被挡。

## 已准备好的东西

### 1. 干净 clone 能编、无预置二进制

```bash
git clone https://github.com/yuanjingINT/privacy-shield && cd privacy-shield
./gradlew assembleRelease      # 没有 keystore.properties 时产出 unsigned APK，正是 F-Droid 要的
```

- 仓库里**没有**任何 `*.apk` / `*.aar` / `*.so` / `*.jks`；`dist/*.apk` 与 `keystore.properties` 都被 `.gitignore` 排除。
- 唯一的二进制是 `gradle/wrapper/gradle-wrapper.jar`（Gradle 官方 wrapper，F-Droid 的构建配方可以不用它、换自己的 Gradle）。
- 依赖全部来自 Maven Central / Google Maven（Compose、DataStore、coroutines 等），没有私有仓库。
- `app/build.gradle.kts` 里签名配置是**条件性的**：没有 `keystore.properties` 就不配置 signingConfig，产出的就是 unsigned 包。

### 2. fastlane 元数据（zh-CN / en-US）

```
fastlane/metadata/android/
├── zh-CN/{title,short_description,full_description}.txt + changelogs/14.txt
└── en-US/{title,short_description,full_description}.txt + changelogs/14.txt
```

F-Droid 会从这里读标题、简介、完整描述与更新日志；`changelogs/<versionCode>.txt` 的命名要跟 versionCode 对齐。

### 3. 建议的 `org.tuxai.shield.yml`

```yaml
Categories:
  - Internet
  - Security
License: MIT
AuthorName: yuanjingINT
SourceCode: https://github.com/yuanjingINT/privacy-shield
IssueTracker: https://github.com/yuanjingINT/privacy-shield/issues
RepoType: git
Repo: https://github.com/yuanjingINT/privacy-shield

Builds:
  - versionName: 0.1.13
    versionCode: 14
    commit: ca8f4e3            # 打 tag v0.1.13-preview 的那个提交
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
UpdateCheckName: org.tuxai.shield
CurrentVersion: 0.1.13
CurrentVersionCode: 14
```

- `SourceCode` 用 GitHub 镜像：实测从 exit-us 看 `github.com/yuanjingINT/privacy-shield` 200/0.63s，`git.tuxai.org` 200/4.09s（走 NAS 隧道），构建机拉 GitHub 更稳。
- **不需要 `TetheredNet`**：该反特性的原文是「只有应用完全依赖一个无法替换/不易替换的服务时才标；**如果有简单的配置项能让应用指向公开可用、可自行部署的替代服务器，就不标**」。我们设置页有可编辑的 `DoH 端点` 与 `名单地址`（SettingsScreen 的 DoH 端点 / 名单地址两个输入框），`server/` 又是 MIT 可自建，满足豁免条件。MR 里把这条原文和字段位置写清楚，避免审核按默认值误判。

## 上架策略（按 F-Droid 原文核对过的）

F-Droid 的签名与原话（2026-12 抓取，`fdroid-docs/FAQ_-_App_Developers.txt`）：

> Packages not setup for reproducible builds are signed by F-Droid keys... the F-Droid APK will have a different signature.

以及：

> Are reproducible builds required? **No.**

所以三条路，按成本从低到高：

1. **只走 F-Droid（现状可实现）**：F-Droid 用自己的密钥签，我们**不做**自动更新弹窗（代码已实现签名不符即不弹），用户靠 F-Droid 商店更新。代价：换渠道要卸载重装，私有数据清空。
2. **可复现 + `AllowedAPKSigningKeys`**：只发官方签名包，值填我们证书的 SHA-256（`474f32c9…` 小写十六进制）。前提是构建可复现——我们用了 R8，未验证过。
3. **自建 fdroidserver 仓库**（运维侧）：`/shield/fdroid/repo`，继续用我们的密钥，自动更新照旧有效，用户手动加源。签名不变，成本主要在运维。

## 还需要拍的板

1. 走上面哪条路（1 最省事，3 体验最好但运维要搭仓库）。
2. 若走 2：先在干净环境跑两次 `assembleRelease` 比 sha256，验证可复现性。
3. 商店页文案：`fastlane/metadata/android/` 已就位（zh-CN/en-US），发布前按 `TetheredNet` 豁免把「端点可改、服务端可自建」写进 MR 说明。
