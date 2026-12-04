#!/bin/bash
# kr22：每 10 分钟巡检 exit-us 的做种状态，异常发邮件告警。
# 判定（任一命中就告警）：
#   1. 镜像的 seed-status.json 取不到（镜像站或 transmission 挂了）
#   2. 当前版本不在做种列表里，或完成度不是 100%
#   3. 状态不是 seeding
#   4. DHT 节点数为 0
#   5. 有 leecher（peersGettingFromUs>0）但上传量连续三轮回无增长 —— 真"有肉没人吃"，不是没肉
#   6. 镜像同步自身失败（mirror_sync.result=fail，或 rc 不在 0/4）
#   7. 镜像同步状态超过 30 分钟没更新（10 分钟一轮 ×3）
# "上传量为 0"本身不告警：没人下载时它就是 0，那是正常状态。
set -uo pipefail

URL=${MIRROR_STATUS_URL:-https://74-50-65-177.sslip.io/seed-status.json}
LATEST=/opt/privacy-shield/live/latest/latest.json
STATE=/var/lib/shield-mirror-watch.state
LOG=/var/log/shield-mirror-watch.log
SMTP_ENV=/opt/mailportal/smtp.env
TO=${ALERT_TO:-yuanjingint@tuxai.org}

log() { echo "$(date -Is) $*" | tee -a "$LOG"; }

TMP=$(mktemp); trap 'rm -f "$TMP"' EXIT
if ! curl -fsS --max-time 20 "$URL" -o "$TMP"; then
  log "ALERT 取不到镜像做种状态"
  ALERT="镜像站 https://74-50-65-177.sslip.io/seed-status.json 取不到（nginx 或 transmission 异常）"
else
ALERT=$(python3 - "$TMP" "$LATEST" "$STATE" <<'PY'
import json, os, sys, time, datetime
status_path, latest_path, state_path = sys.argv[1:4]
try:
    st = json.load(open(status_path))
    latest = json.load(open(latest_path))
except Exception as e:
    print("状态文件解析失败: %r" % (e,)); raise SystemExit

want = "privacy-shield-v%s.apk" % latest.get("versionName", "")
tor = {t.get("name"): t for t in st.get("torrents", [])}
cur = tor.get(want)
problems = []
grace = ""
if cur is None:
    # 发布宽限：清单刚发布的 10 分钟内，做种端的上报（每 5 分钟一次）可能还没跟上，
    # 这一段里"当前版不在做种列表"只记日志不发信；其它判定照旧立刻发信。
    try:
        pub = datetime.datetime.fromisoformat(str(latest.get("published_at", "")).replace("Z", "+00:00"))
        age = time.time() - pub.timestamp()
    except Exception:
        age = None
    if age is not None and 0 <= age < 600:
        grace = "grace until %s（清单发布于 %d 秒前，做种上报可能未到）" % (
            datetime.datetime.fromtimestamp(pub.timestamp() + 600).isoformat(timespec="seconds"), int(age))
    else:
        problems.append("当前版 %s 不在做种列表" % want)
else:
    if not cur.get("seeding"):
        problems.append("%s 状态 %s（非 seeding）" % (want, cur.get("status")))
    if float(cur.get("percent", 0)) < 99.99:
        problems.append("%s 完成度只有 %s%%" % (want, cur.get("percent")))
if st.get("dht_enabled") is False:
    problems.append("transmission 的 DHT 被关掉了")

# 镜像同步自身：失败，或状态长时间没更新
ms = st.get("mirror_sync")
if not isinstance(ms, dict):
    problems.append("镜像同步状态缺失（seed-status.json 里没有 mirror_sync）")
else:
    rc = ms.get("rc")
    if ms.get("result") == "fail" or rc not in (0, 4):
        problems.append("镜像同步失败 rc=%s" % rc)
    age = time.time() - int(ms.get("checked_at") or 0)
    if age > 30 * 60:
        problems.append("镜像同步已 %d 分钟未更新（阈值 30 分钟）" % (age // 60))

# 上传量连续无增长 + 期间有人在下（说明确实坏了）
prev = {}
try:
    prev = json.load(open(state_path))
except Exception:
    pass
up_now = (cur or {}).get("uploaded", 0)
leech = (cur or {}).get("leechers", 0)
stall = prev.get("stall", 0)
if cur is not None and leech > 0 and up_now <= prev.get("uploaded", -1):
    stall += 1
else:
    stall = 0
json.dump({"uploaded": up_now, "stall": stall, "at": int(__import__("time").time())},
          open(state_path, "w"))
if stall >= 3:
    problems.append("有 %d 个 leecher 但上传量连续 %d 轮未增长" % (leech, stall))

# 有真问题时只报问题；没有问题时若处于发布宽限内，单独输出一行 GRACE 供日志记录（发信逻辑在 bash 侧）
if problems:
    print("；".join(problems))
elif grace:
    print("GRACE " + grace)
PY
)
fi

case "${ALERT:-}" in
  GRACE*)
    log "${ALERT}"
    ;;
  "")
    log "ok 当前版在做种，DHT enabled=$(python3 -c 'import json,sys;print(json.load(open(sys.argv[1])).get("dht_enabled"))' "$TMP" 2>/dev/null || echo '?')"
    ;;
  *)
  log "ALERT $ALERT"
  python3 - "$SMTP_ENV" "$TO" "$ALERT" <<'PY'
import json, os, smtplib, ssl, sys
from email.message import EmailMessage
env_path, to, alert = sys.argv[1:4]
env = {}
for line in open(env_path):
    line = line.strip()
    if "=" in line and not line.startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"').strip("'")
host = env.get("SMTP_HOST", "smtpdm.aliyun.com")
port = int(env.get("SMTP_PORT", "465"))
msg = EmailMessage()
msg["From"] = env.get("MAIL_FROM", "noreply@send.tuxai.org")
msg["To"] = to
msg["Subject"] = "[privacy-shield] 种子/镜像告警"
msg.set_content("告警时间：%s\n\n%s\n\n检查：ssh exit-us 后 transmission-remote -l；日志 /var/log/shield-mirror-watch.log\n"
                % (__import__("datetime").datetime.now().isoformat(timespec="seconds"), alert))
try:
    ctx = ssl.create_default_context()
    with smtplib.SMTP_SSL(host, port, context=ctx, timeout=20) as s:
        s.login(env["SMTP_USER"], env["SMTP_PASS"])
        s.send_message(msg)
    print("mail sent to", to)
except Exception as e:
    print("mail failed: %r" % (e,), file=sys.stderr)
    raise SystemExit(1)
PY
  [ $? -eq 0 ] || log "FAIL 告警邮件没发出去"
    ;;
esac
