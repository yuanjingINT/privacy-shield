# 自愿上报接收端

默认关闭，用户在 App 里看过"会发送什么"并手动打开才会上报。服务端只做接收、校验、脱敏、轮转。

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/report/v1` | JSON，`Content-Type: application/json` |
| GET | `/report/health` | 返回 `{"ok":true,"reports":N,"bytes":M,...}` |

## 请求字段（白名单，多一个都拒；缺的键不落盘）

只有**两个必填字段**。其余都是可选：缺省就不写进落盘文件，不塞默认值——这样第三方工具和老客户端都不会
因为少带字段被挡在门外。

| 字段 | 必填 | 类型 | 说明 |
|---|---|---|---|
| `schema` | ✅ | int | 必须为 1 |
| `install_id` | ✅ | str 8–64 | 随机 ID，可重置；限速按它算 |
| `custom_domains` | | str[] | ≤100 条，逐条校验域名语法，任何一条不合法整包 400；服务端会小写、去尾点、去重 |
| `ts` | | int | 客户端时间（Unix 秒） |
| `app_version` | | str ≤32 | |
| `android_version` | | str ≤16 | |
| `model` | | str ≤64 | |
| `protection_level` | | str ≤16 | low/medium/full |
| `blocklist_version` | | str ≤32 | |
| `doh_ok` | | bool | 最近一次 DoH 是否成功 |
| `doh_ms` | | int | 0–600000 |
| `error_type` | | str ≤64 | |
| `stack` | | str ≤8192 | 截断到 8 KB |

**不接收**：查询域名、IP、任何用户内容。出现未知字段直接 400。

## 隐私保证

- 收包后立刻按白名单重建对象，原始 body 不落盘。
- 客户端 IP 只用于内存限速：`sha256(salt + ip)`，不写文件、不进日志内容；进程重启即清空。
- 落盘文件只有上表字段 + `received_at`，目录 `700`、文件 `600`。
- nginx 访问日志会记录连接 IP（默认 14 天轮转）——这一点必须在隐私协议里如实写，不能宣称"完全匿名"。

## 限制

- **双键限速**（接收端内存实现，两个桶都过才落盘）：
  - 每个 `install_id` 每滚动小时 ≤ 5 次 —— 防单机刷。
  - 每个出口 IP 每滚动小时 ≤ 20 次 —— 防放大；给 CGNAT、家庭多设备、同办公室留余量。
- 超出 429，响应带 `Retry-After` 头与 `retry_after` 秒数。
- **只有校验通过的请求计数**：字段不合法返回 400，不占配额；被 429 拒绝的请求也不计数。
- body ≤ 64 KB（nginx 与接收端双重限制），超出 413。
- nginx 另有 `30r/m`（burst 10）的粗粒度限速挡洪水，正常客户端不会触发。

> 单键「每 IP 5 次」已经证明会误伤：同一个出口（家宽 / CGNAT）后面的人互相挤占。
> 2026-12-04 首次事故就是这么来的——运维自己的 5 次验证把同网段用户的额度打光了。

## 自检端点

`GET /report/health` 返回：`reports`、`bytes`、`oldest`、`build`（线上运行的 commit 短 hash）、
`rate_keys`（内存里限速桶数量，不含任何 IP / install_id）、`limit_per_hour`、`limit_per_ip_per_hour`。

排障时用 `SHIELD_LOG_RATE=1` 启动（systemd `Environment=`），stderr 会打一行
`[rate] 时间 ok=… retry=… keys=…`，键只显示 `ip:…` / `id:…` 前缀加 hash 末 8 位，
**永远不打明文 IP 或 install_id**。默认关闭。

## 限速键与伪造防护

- 接收端只信任来自回环（nginx，`127.0.0.1`/`::1`）的 `X-Real-IP`；客户端自己带的同名头会被忽略。
- nginx 在 `/report/v1` 里用 `proxy_set_header X-Real-IP $remote_addr` 传真实来源，覆盖客户端伪造值。
- 因此限速按真实客户端 IP 独立计算，不会出现全站共用一份配额。

## 存储与清理

- 路径：`/opt/privacy-shield/reports/YYYYMMDD/<uuid>.json`
- 保留 30 天，`cleanup.sh` 每天 04:40 清理过期文件。
- 总配额 200 MB，超出按最旧优先删除。
- 清理日志：`/var/log/shield-report-cleanup.log`

## 部署

```bash
install -d -o www-data -g www-data -m 700 /opt/privacy-shield/reports
head -c 32 /dev/urandom > /opt/privacy-shield/.report-salt
chown root:www-data /opt/privacy-shield/.report-salt && chmod 640 /opt/privacy-shield/.report-salt
install -m 755 receiver.py /opt/privacy-shield/receiver.py
install -m 644 privacy-report.service /etc/systemd/system/
systemctl daemon-reload && systemctl enable --now privacy-report
```

注意：`127.0.0.1:8099` 在服务器（kr22，210.126.235.233）上已被 `.miyu` 注册服务占用，请用 8098（或先 `ss -lnt` 确认空闲）。

## 验证

```bash
curl -s https://dns.tuxai.org/report/health
curl -s -H 'content-type: application/json' -d '{"schema":1,"app_version":"0.1.2",
  "android_version":"14","protection_level":"medium","blocklist_version":"2026.12.04-1",
  "install_id":"test-0001"}' https://dns.tuxai.org/report/v1
grep -r "<你的IP>" /opt/privacy-shield/reports && echo LEAK || echo "no ip stored"
```
