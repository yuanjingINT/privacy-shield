# 名单变更实时推送 `/shield/events`

App 在前台时开一条 SSE 长连接；名单文件一变，服务端推一行版本号，客户端立刻带
`If-None-Match` 拉一次 `list.json`（没变就是 304、body 0 字节），变了才下载、验签、热替换。

## 端点

```
GET https://dns.tuxai.org/shield/events
Content-Type: text/event-stream; charset=utf-8
```

事件格式：

```
retry: 3000

event: list
data: {"version": "2026.12.04-4"}
```

- 连上先给**当前版本**一条，客户端据此决定要不要拉。
- 之后只有 `list.json` 字节真的变了才推；心跳是每 20 秒一行 `: ping`（SSE 注释，客户端忽略），防止中间设备掐空闲连接。
- 只推版本号，不推名单正文；不记录客户端任何信息（`access_log off`）。

## 服务端实现

`server/events/events.py` + `shield-events.service`，监听 `127.0.0.1:8097`，nginx 反代。

- 用 ctypes 直接调 inotify 监听 `/opt/privacy-shield/` 目录（不是文件本身），所以 `mv` 原子替换也能捕捉；没有 inotify 时退化成 1 秒轮询，功能不变、延迟 ≤1s。
- 判断"变没变"用整文件 `sha256`，不看 mtime——`touch` 一下不会误报。
- 单进程最多 200 个订阅者，nginx 再按 IP 限 10 条并发；超过返回 503。

## nginx 要点

```nginx
location = /shield/events {
    proxy_pass http://127.0.0.1:8097;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_buffering off;      # 不关缓冲就变成"攒够了才发"，SSE 直接失效
    proxy_cache off;
    proxy_read_timeout 24h;   # 默认 60s 会把长连接掐断
    proxy_send_timeout 24h;
    add_header X-Accel-Buffering "no" always;
    limit_conn sse 10;        # http 块里要 limit_conn_zone $binary_remote_addr zone=sse:10m;
    access_log off;
}
```

## 客户端约定

- 收到 `event: list` 后拉 `list.json`，必须**先验签再使用**；失败就继续用旧名单，不弹错误。
- SSE 断开或系统限制后台连接时，退化为每 60 秒一次条件请求；进入前台立即补查一次。
- 不做后台常驻长连接。

## 排障

```bash
systemctl status shield-events
journalctl -u shield-events -n 20      # [events] changed version='…'
curl -sN https://dns.tuxai.org/shield/events | head -6
```

`changed version` 只在字节变化时出现；如果更新了 `list.json` 却没有这一行，先看 `SHIELD_EVENTS_FILE` 指向的文件是不是同一个。

## 回滚

```bash
systemctl disable --now shield-events
# 再把 nginx 的 location = /shield/events 删掉、reload
```

客户端连不上 SSE 时会自动退化到 60 秒条件请求，功能不受影响，只是从"秒级"回到"最多 60 秒"。
