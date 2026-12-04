# 开发与构建

## 环境

- JDK 17、Android SDK Platform 35、Build-Tools 35.0.0
- Gradle Wrapper 8.7（仓库自带，无需另装）

```bash
git clone https://git.tuxai.org/personal/privacy-shield.git
cd privacy-shield
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 未签名；配置 keystore.properties 后自签名
```

首次构建会下载依赖。`settings.gradle.kts` 把华为云 / 阿里云 Maven 镜像放在官方源前面（`dl.google.com` 在部分网络不可达）；能直连 Google 时删掉镜像行即可。

## 签名

`keystore.properties`（已 gitignore）：

```properties
storeFile=/absolute/path/preview.jks
storePassword=...
keyAlias=shield
keyPassword=...
```

没有该文件时 release 产出 unsigned APK。预览版 APK 的证书指纹见发布说明。

## 目录

```
app/src/main/java/org/tuxai/shield/
  data/      档位、DataStore、名单解析/热更新/签名校验
  vpn/       VpnService、DNS 报文、DoH、明文上游、上游健康度
  ui/        MD3 界面（首页/设置/隐私/ADB）
  adb/       停用清单（按机型/版本分组）与设备画像
app/src/main/assets/  内置名单、停用清单、隐私协议
docs/                 方案、协议、发布说明、本文件
tools/                名单同步脚本
server/               服务端（运维维护）
dist/                 预览版 APK 与 torrent
```

## 名单格式

```json
{
  "version": "2026.12.03-3",
  "updated_at": "2026-12-03T22:10:00+08:00",
  "entries": [
    {"domain": "dm.wo.com.cn", "match": "suffix", "action": "block",
     "category": "carrier-dm", "component": "com.mobiletools.systemhelper",
     "impact": "联通远程管理通道断掉", "source": "acxun/hyperos-dm-report"}
  ]
}
```

- 只接受 `https://`，上限 1 MiB；`match` 支持 `exact` / `suffix`（含子域）；`action` 支持 `block` / `allow`，`allow` 优先。
- 解析失败、条目为空、网络错误、**签名校验失败** → 保留旧名单，不会把失败当成功。
- 内置种子用 `tools/sync-blocklist.sh` 从线上同步，发布前重跑。

## 名单签名（信任模型）

App 内置 ed25519 公钥集合（`assets/blocklist-public.keys`，每行 base64 32 字节，`#` 注释）。服务端用私钥对 `list.json` 的**原始字节**签名，发布 `list.json.sig`（base64 编码的 64 字节签名）。App 拉名单时同时取签名，校验通过才替换；失败则拒用并保留旧名单。

- 目的：服务器被拿下后，攻击者没有私钥就无法让 App 接受被篡改的名单（例如把隐私域名放行）。
- 私钥只存在于发布机，不进仓库、不进 App。
- 也兼容 minisign 的 74 字节格式（取末尾 64 字节），方便运维用现成工具。
- 第三路镜像是 GitHub raw（`https://raw.githubusercontent.com/yuanjingINT/privacy-shield/main/dist`）：只提供 `latest.json`、`list.json` 与它们的签名，**不放 APK**（仓库规矩）。所以 `dist/` 里的 `list.json`、`list.json.sig`、`list.json.minisig` 必须与 `server/list/` 同步更新，否则这一路的名单会停在旧版；APK 仍从 kr22/exit-us 取，客户端在 raw 这一路拿不到包会自动落到下一路。
- 名单更新是多源的：`BlocklistSources` 按「上次验签通过的源 → 主源 → 清单 `mirrors[]` 的 `<base>/list.json` → 内置镜像」排序并去重，**每个源都要过签名验证**（任意源都可能被冒充，签名是唯一信任根）；主源命中 304 时按「没变化」处理，其余源拿到即整份替换；全失败保留旧名单，自动刷新路径不弹错。exit-us 镜像同步 `list.json` 与其两个签名，所以服务端不用额外配置。

- 公钥集合：任何一把验过即接受，用于 key 轮换过渡；旧版单文件 `blocklist-public.key` 仍兼容。
- 轮换顺序（固定）：① 发一版 App 内置「老 key + 新 key」，服务端仍用老 key；② 观察一两个版本后服务端改用新 key；③ 再发一版只留新 key 的 App。**只换服务端会让旧客户端验签失败、名单冻结**。

当前状态：集合里只有老 key（id `f8d2aed9aa649858`），线上 `list.json` 与 `.sig` 端到端验签通过；签名失败时仍 fail-closed 保留旧名单。

## 测试

```bash
./gradlew testDebugUnitTest                        # 单元测试
./gradlew testDebugUnitTest -Dshield.live=true     # 额外跑真实 DoH 端点（联网）
```

覆盖：DNS 报文解析/合成、IPv4/UDP、名单解析与 allow 优先、后缀匹配性能、上游健康度、签名校验、机型门控。性能基线：2000 条 × 2 万次查询 5–6ms；1001 条解析 8–11ms。

单元测试覆盖不到 VpnService 的真实网络行为（tun 路由、per-app 排除、关闭后的清理），那部分按 [docs/device-verification.md](device-verification.md) 在真机上跑：`tools/verify-device.sh {pre|on|excluded|off}`，每个阶段一行 `FAIL=0` 才算过。

## 发布

1. 更新 `app/build.gradle.kts` 版本号。
2. `./gradlew clean assembleRelease`，记录 sha256 与证书指纹。
3. 更新 `docs/release-notes-<version>.md`，提交并打 tag。
4. APK 放 `dist/`（GitLab uploads 匿名下载会跳登录，所以随仓库分发），打 tag 后 release 附件指向 tag 直链。
5. 可选：生成 torrent（webseed 指向 tag 直链），infohash 与 sha256 写进发布说明。
6. 发布到服务器：`server/scripts/make-latest.sh` 生成并签名清单 → `publish.sh` 原子换链（先验签、再上传、最后换链，任一步失败线上文件不动）→ 镜像 `mirror-sync.sh` 按 `apk/retain.txt` 保留「当前版 + 上一版」。

发布链路上的两条硬约定（都是踩过坑加的）：

- `retain.txt` 由 `make-latest.sh` 在换链**后**自动写（当前版 + 上一版的 `.apk`/`.torrent` 各一行）。换链前它读旧 `live/latest/latest.json` 的 `versionName` 当「上一版」，所以别在发布前手动改它，也别靠目录列表猜版本。**已知边界**：当前版 `.torrent` 那行是无条件写的，若某次发布没传 `--torrent`，它会指向不存在的文件、触发镜像的缺文件分支——真遇到再加 `[ -n "$TORRENT" ]` 守卫，不要提前改已经验证过的代码。
- `mirror-sync.sh` 发现要校验的包根本没下载下来时，输出一行「缺 <文件名>，本次保留旧镜像」并以 **4** 退出（不再是 Python 堆栈）。调度侧要把 4 当「保留旧镜像、不算失败」，只有 0/1/2/3/5 才发告警。
- 告警走一条现成链路：exit-us 的 `shield-mirror-run.sh` 把退出码映射成 `ok/keep/fail` 写进 `/srv/shield-mirror/mirror-sync-status.json`，`seed-status.sh` 把它并进公开的 `seed-status.json` 的 `mirror_sync` 字段（读不到写 `null`，不动任何原有字段），kr22 的 `mirror-watch.sh` 读它发信——`result=fail` 或 `rc` 不在 `{0,4}`、以及 `checked_at` 超过 30 分钟没更新（10 分钟一轮 ×3）都告警。「进程死了不写文件」和「写了文件但同步失败」是两种故障，两条判定都留着。

## 已知限制

见 [docs/plan.md](plan.md) 第 5 节：只接管系统 resolver 的 DNS；自带 DoH/DoT、直连 `8.8.8.8:53`、系统「私人 DNS」会绕过；已建立连接与缓存不受影响；ADB 配对协议尚未实现。
