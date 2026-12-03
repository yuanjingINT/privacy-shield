# 服务端（kr22 侧）

这套东西是 App 的后端：DNS 黑洞名单、DoH 端点、名单签名与发布。
不含任何密钥；照着文档能从零搭一套。

## 目录

| 路径 | 作用 |
|---|---|
| `list/list.json` | 当前名单（75 条 = 59 block + 16 allow，含 ime-cloud） |
| `list/list.json.minisig` | ed25519 签名（minisign legacy，App 验这个） |
| `list/list.pub` | 公钥（App 内置原始 32 字节，见 `docs/trust-model.md`） |
| `scripts/gen-blocklist.sh` | 由名单生成 stage1/stage2 dnsmasq 配置 |
| `scripts/blocklist-switch.sh` | 一键启用/停用黑洞 |
| `scripts/dns-lockdown.sh` | 关掉 53 公网递归，只留 tailnet/docker |
| `scripts/observe.py` | 只统计不拦截的 24h 观察器（cron） |
| `scripts/sign-list.sh` | 生成并校验名单签名（私钥在服务器外） |
| `nginx/dns-tuxai.conf` | DoH 与名单的 nginx 片段 |
| `report/receiver.py` | 自愿上报接收端（127.0.0.1:8098） |
| `report/cleanup.sh` | 30 天清理 + 200 MB 配额 |
| `report/privacy-report.service` | 接收端的 systemd unit |
| `docs/update-list.md` | 新增域名与发布流程 |
| `docs/trust-model.md` | 签名格式、公钥、测试向量 |
| `docs/report.md` | 上报字段、限速、脱敏与清理 |

## 最少要装什么

- Debian/Ubuntu
- `nginx`（TLS 终结）、`dnsdist`（DoH → dnsmasq）、`dnsmasq`（解析与黑洞）
- `certbot`（Let's Encrypt；HTTP-01，webroot `/var/www/acme`）
- `minisign`（只在签名机器上需要）

## 信任模型（一句话）

App 内置公钥，名单必须验签通过才用；签名私钥不在服务器上，kr22 被拿下也伪造不了名单。
细节和测试向量见 `docs/trust-model.md`。

## 注意

- `list.json` 改名/改版本后**必须重新签名**，否则 App 会拒用（fail-closed，保留旧名单）。
- `allow` 优先于 `block`：不要把父域放进 allow，否则会连带放行它的广告子域。
- 黑洞启用前先跑观察器，至少一个 24h 窗口，确认安装/登录/推送/定位没有异常。
- **换签名密钥必须同时发新 APK**（App 内置公钥）；只换服务端会让所有已装客户端验签失败、名单冻结。流程见 `docs/trust-model.md`。
