# 名单怎么新增与发布

## 1. 加域名之前先找来源

每条 `block` 必须有可核对来源：URL + 行号（报告、公开列表、抓包记录）。
查不到来源就写 `"status": "pending"` 并在 `notes` 标"待核"，**不进 block**。

```bash
# 例：在报告里定位到行
grep -n "tracking.miui.com" docs/report_public.md
```

## 2. 改名单

编辑 `server/list/list.json`：

- `version` 递增（如 `2026.12.03-3` → `2026.12.04-1`）
- `updated` 改成当前时间
- 新条目字段：`domain`、`match: "suffix"`、`action`、`category`、`label`、`component`、`source`、`sources`、`verified`
- 会影响功能的族加 `impact`（App 直接展示）
- `allow` 的优先级最高：不要把 `market.xiaomi.com` 之类父域放进 allow，否则会连带放行广告子域

```bash
python3 -m json.tool server/list/list.json > /dev/null   # 语法
```

## 3. 生成服务端黑洞配置

```bash
./scripts/gen-blocklist.sh      # 生成 stage1 / stage2 两个 dnsmasq 配置
./scripts/blocklist-switch.sh test stage1
./scripts/blocklist-switch.sh test stage2
```

`stage1` = 最初观察的 6 族；`stage2` = 全量。启用/回滚：

```bash
./scripts/blocklist-switch.sh enable stage1   # 或 stage2
./scripts/blocklist-switch.sh disable
```

## 4. 签名（私钥不在服务器上）

```bash
PRIVACY_SHIELD_KEY=~/.config/privacy-shield/list.key ./scripts/sign-list.sh server/list/list.json
```

会生成 `list.json.minisig` 和 `list.json.sig`，并自动验签。

## 5. 发布

把三个文件放到 `/opt/privacy-shield/`：`list.json`、`list.json.minisig`、`list.json.sig`。
nginx 是静态 alias，不需要 reload。

```bash
curl -sS https://dns.tuxai.org/shield/list.json | sha256sum
curl -sS https://dns.tuxai.org/shield/list.json.minisig -o /tmp/s && wc -c /tmp/s
minisign -V -l -p server/list/list.pub -m server/list/list.json
```

## 6. 回滚

保留上一版 `list.json` + 对应签名；回滚时一起换回，否则 App 会因验签失败继续用缓存（不会中毒，但也不会更新）。

## 7. 节奏

- 平时：每周一次复核 `next_review`，域名失效/新增都走同一流程。
- 紧急：发现误拦，先 `blocklist-switch disable`，再改名单、重新签名、发布。
- 每次发布在 `server/list/CHANGELOG.md` 记一行：版本、日期、变更域名、原因。
