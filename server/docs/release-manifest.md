# App 更新清单 `latest.json`

App 启动时最多每 24 小时取一次：

- `https://dns.tuxai.org/shield/latest.json`
- `https://dns.tuxai.org/shield/latest.json.minisig`（同一签名也叫 `.sig`）

签名与名单**共用一把 minisign legacy（`Ed`）密钥**，签名覆盖整个 `latest.json` 文件字节。
客户端必须先验签、再比对 `versionCode`，最后下载 APK 并校验 `apk_sha256`；任一环节失败就当"没有更新"（fail-closed）。

## 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `schema` | int | 固定 `1` |
| `versionName` | string | 展示用，如 `0.1.5` |
| `versionCode` | int | 单调递增；**大于本地才提示更新** |
| `min_compatible_versionCode` | int | 低于它的客户端不提示本次更新（留作强制升级用） |
| `apk_url` | string | HTTPS 直链 |
| `apk_sha256` | string | 64 位小写 hex，客户端下载后必须比对 |
| `apk_size` | int | 字节数，用于卡片显示与下载前提示 |
| `torrent_url` | string | 手动兜底用的 `.torrent` 直链，可为空串 |
| `infohash` | string | v1 infohash（40 位 hex），可为空串 |
| `notes_url` | string | 发版说明页面 |
| `published_at` | string | UTC ISO8601，`YYYY-MM-DDTHH:MM:SSZ` |
| `changes` | string[] | 一句话变更摘要，给更新卡片用；可为空数组 |

## 生成（不要手写）

```bash
PRIVACY_SHIELD_KEY=~/.config/privacy-shield/list.key \
PATH=$HOME/.local/bin:$PATH \
./server/scripts/make-latest.sh \
  --apk dist/app-release.apk \
  --torrent dist/privacy-shield-v0.1.5-preview.torrent \
  --notes-url https://git.tuxai.org/personal/privacy-shield/-/releases \
  --base-url https://dns.tuxai.org/shield/apk \
  --changes "修复上报 429 提示" \
  --out-dir dist \
  --upload-root kr22:/opt/privacy-shield
```

脚本做的事，按顺序：

1. `aapt2 dump badging` 从 APK 里读 `versionName` / `versionCode`——不信任手填，避免清单和包对不上。
2. `stat` + `sha256sum` 得 `apk_size` / `apk_sha256`。
3. 解析 `.torrent` 的 info 字典原始切片算 `sha1`，得 `infohash`（不重新 bencode，避免字节顺序变）。
4. 生成 `latest.json`（固定字段顺序，末尾换行）。
5. `minisign -S -l` 签名，复制成 `.minisig` 与 `.sig`，再 `-V -l` 验签。
6. 给了 `--upload-root` 就 scp 到 kr22 的 `/opt/privacy-shield/`（APK 与 torrent 落到 `apk/`），权限 644。

## 发布后自检

```bash
curl -sS https://dns.tuxai.org/shield/latest.json -o /tmp/latest.json
curl -sS https://dns.tuxai.org/shield/latest.json.minisig -o /tmp/latest.json.minisig
minisign -V -l -p server/list/list.pub -m /tmp/latest.json
curl -sSI https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.5.apk | grep -i '^content-length'
sha256sum /tmp/latest-apk  # 与 apk_sha256 比对
```

## 回滚

清单是静态文件：把上一版 `latest.json` + `.minisig` + `.sig` 一起换回即可（三个必须同版本，否则验签失败 → 客户端当作没有更新，不会中毒）。
kr22 上保留 `<file>.bak-<epoch>` 的旧清单。

## 为什么不在 App 内做 P2P

安卓没有系统级 BT，App 内做 P2P 得内置完整 torrent 引擎（DHT + 分片 + 做种），体积和失败面都是另一个量级，为一个 2.6 MB 的包不划算。
v1 走「签名清单 + HTTPS + sha256 + 系统安装器」，种子只作手动兜底：更新卡片给一个按钮复制 magnet 或唤起已装 BT 客户端。
