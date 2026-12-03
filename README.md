# 隐私防护（Privacy Shield）

在未 root、未解锁 Bootloader 的 Android 手机上，按档位切断预装组件的监控与设备管理（DM）上报。

**下载预览版**：[v0.1.0-preview](https://git.tuxai.org/personal/privacy-shield/-/releases/v0.1.0-preview)（`app-release.apk`，2.4 MB，自签名；直链 `https://git.tuxai.org/personal/privacy-shield/-/raw/v0.1.0-preview/dist/app-release.apk`，见 [发布说明](docs/release-notes-v0.1.0-preview.md)）。

**种子**：[dist/privacy-shield-v0.1.0-preview.torrent](https://git.tuxai.org/personal/privacy-shield/-/raw/v0.1.0-preview/dist/privacy-shield-v0.1.0-preview.torrent)，infohash `a4ef78ded265b0c682fe1a343832fa5e6de3e412`。

```
magnet:?xt=urn:btih:a4ef78ded265b0c682fe1a343832fa5e6de3e412&dn=privacy-shield-v0.1.0-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.0-preview%2Fdist%2Fapp-release.apk
```

三条分发路径都已实测：GitLab 直链（GB 级带宽，首选）、torrent 里的 BEP19 webseed、以及做种机的 **DHT 做种**（无 tracker，冷启动约 60–90 秒发现节点，实测约 13 KiB/s，2.4 MB 约 3 分钟）。**BT 会把下载者 IP 暴露给 peer 与做种者**，与本项目的隐私立场有冲突：介意就走 HTTPS 直链。无论哪种方式，安装前必须核对 sha256。


目标机型：红米 K60 至尊版（HyperOS 3 / Android 16）；最低兼容 Android 11（API 30）。
包名：`org.tuxai.shield`；协议：MIT。

## 三档防护

| 档位 | 内容 | 依赖 |
| --- | --- | --- |
| 低级 | VpnService 在本机把监控域名应答成 `0.0.0.0`（不接管其它流量） | 无 |
| 中级 | 低级 + DNS 经 kr22 的 DoH（`https://dns.tuxai.org/dns-query`）转发 | 网络 + DoH 服务 |
| 最终 | 中级 + 无线 ADB 对当前用户停用预装组件（`pm uninstall --user 0`） | 开发者选项 + 无线调试（Phase 3） |

拦截名单来自公开审计（`acxun/hyperos-dm-report`），以 JSON 下发、可热更新；`api.installer.xiaomi.com` 硬性放行，避免装不了应用。

## 构建

需要 JDK 17、Android SDK Platform 35、Build-Tools 35.0.0。

```bash
git clone https://git.tuxai.org/personal/privacy-shield.git
cd privacy-shield
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

首次构建会下载 Gradle 依赖。`settings.gradle.kts` 默认把华为云 / 阿里云 Maven 镜像放在官方源前面（`dl.google.com` 在部分网络不可达）；网络能直连 Google 时可以删掉这几行镜像。`local.properties` 里的 `sdk.dir` 指向本机 SDK。

release 构建默认产出未签名 APK；要签名时在仓库根目录放 `keystore.properties`（已 gitignore）：

```properties
storeFile=/absolute/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

安装：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 仓库结构

```
docs/plan.md              技术方案：模块、权限、状态机、风险、ADB 不可逆操作
docs/privacy-policy.md    隐私协议（App 内展示同一份）
app/src/main/java/org/tuxai/shield/
  data/                   档位、DataStore、名单解析与热更新
  vpn/                    VpnService、DNS 报文、DoH、明文上游
  ui/                     MD3 界面（大按钮 + 三档 + 设置）
  adb/                    无线 ADB（Phase 3）
app/src/main/assets/      内置名单种子、隐私协议
```

## 名单格式

```json
{
  "version": 1,
  "updated_at": "2026-12-03T00:00:00Z",
  "entries": [
    {"domain": "dm.wo.com.cn", "match": "exact", "action": "block", "category": "carrier-dm", "source": "acxun/hyperos-dm-report"},
    {"domain": "api.installer.xiaomi.com", "match": "exact", "action": "allow"}
  ]
}
```

- 只接受 `https://` 地址，上限 1 MiB，条目逐条校验；解析失败保留旧名单。
- `match` 支持 `exact` / `suffix`（`wildcard`、`*.` 前缀等价）；`action` 支持 `block` / `allow`，`allow` 优先。
- 输入兼容根节点数组与 `entries/items/domains/rules` 键，也兼容 `{"allow":[...]}` 旧格式。
- 默认地址 `https://dns.tuxai.org/shield/list.json`（kr22 接口），设置页可改。
- `dns.tuxai.org` 已解析到 kr22 并启用 Let's Encrypt 证书，App 可直接拉取；样例见 `docs/kr22-list-example.json`。
- 内置兜底名单用 `tools/sync-blocklist.sh` 从线上同步，发布前重跑一次，避免两套数据不一致。

## 已知限制

- 只接管系统 resolver 的 DNS：应用自带 DoH/DoT、直接连 `8.8.8.8:53` 或按 IP 直连时拦不到；开启系统「私人 DNS」会让域名拦截整体失效。
- 已建立的连接与 DNS 缓存不受影响。
- DoH 连续 3 次失败时主页会弹红色警告条（不会假装仍在防护），设置页可「测试 DoH 端点」自检。
- 运行中主页会列出「这档会关掉什么」（云查杀、云控、信息流、反诈、DM 注册等），数据优先取名单的 `impact` 字段，缺省由 App 内置兜底。
- 最终档（ADB）Phase 3 未实现，目前 App 内给出步骤与命令；`pm uninstall --user 0` 可恢复，系统 OTA 会恢复被停用的组件。
- ADB 停用清单按机型/版本分组（`assets/adb-targets.json`）：未知机型只显示通用安全子集（系统遥测），其余分组标「待核」且不生成命令。
- 运营方 kr22 能看到源 IP、查询域名与时间，保留策略见 `docs/privacy-policy.md`。

## 隐私

App 不采集设备标识、不上报使用行为、无第三方 SDK。本机只保存档位、端点、名单时间与累计拦截次数（不保存被拦域名）。

## 许可

MIT，见 [LICENSE](LICENSE)。
