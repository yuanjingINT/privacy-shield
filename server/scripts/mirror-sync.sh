#!/bin/bash
# exit-us：从 kr22 拉一份只读镜像（最新版清单 + 名单 + 对应 APK/种子）。
# 原则：镜像只做"可达"，不做"权威"——签名原样搬运，本地只做字节校验，验证不过就不替换。
set -uo pipefail

SRC=${MIRROR_SRC:-https://dns.tuxai.org/shield}
DEST=${MIRROR_DEST:-/srv/shield-mirror/shield}
LOG=/var/log/shield-mirror-sync.log
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

log() { echo "$(date -Is) $*" >> "$LOG"; }

mkdir -p "$DEST/apk"

# 1) 清单与名单（含签名）先下载到临时目录
for f in latest.json latest.json.minisig latest.json.sig list.json list.json.minisig list.json.sig; do
  if ! curl -fsS --max-time 20 "$SRC/$f" -o "$TMP/$f"; then
    log "FAIL 下载 $f，保留旧镜像不动"; exit 1
  fi
done

# 2) 清单引用的 APK/种子文件名
mapfile -t ARTIFACTS < <(python3 - "$TMP/latest.json" <<'PY'
import json, os, sys
d = json.load(open(sys.argv[1]))
for k in ("apk_url", "torrent_url"):
    u = d.get(k) or ""
    if u:
        print(os.path.basename(u))
PY
)
[ ${#ARTIFACTS[@]} -gt 0 ] || { log "FAIL 清单里没有 apk_url"; exit 2; }

for a in "${ARTIFACTS[@]}"; do
  if ! curl -fsS --max-time 120 "$SRC/apk/$a" -o "$TMP/$a"; then
    log "FAIL 下载 $a，保留旧镜像"; exit 3
  fi
done

# 3) 字节校验：APK 的 sha256 必须等于清单声明的值
python3 - "$TMP/latest.json" "$TMP" <<'PY'
import hashlib, json, os, sys
d = json.load(open(sys.argv[1])); tmp = sys.argv[2]
apk = os.path.basename(d["apk_url"])
p = os.path.join(tmp, apk)
h = hashlib.sha256(open(p, "rb").read()).hexdigest()
if h != d["apk_sha256"]:
    print("APK sha256 不符: %s != %s" % (h, d["apk_sha256"]))
    raise SystemExit(4)
print("APK sha256 ok", h[:16])
PY
rc=$?
if [ $rc -ne 0 ]; then log "FAIL APK 校验不通过，保留旧镜像"; exit 4; fi

# 4) 原子替换：先放 APK/种子和名单，最后换清单（客户端读清单时素材已就位）
install_one() { install -m 644 "$2" "$DEST/$1.new" && mv -f "$DEST/$1.new" "$DEST/$1"; }
for a in "${ARTIFACTS[@]}"; do install_one "apk/$a" "$TMP/$a"; done
for f in list.json list.json.minisig list.json.sig; do install_one "$f" "$TMP/$f"; done
for f in latest.json.minisig latest.json.sig latest.json; do install_one "$f" "$TMP/$f"; done

# 5) 记录
ver=$(python3 -c 'import json,sys;d=json.load(open(sys.argv[1]));print(d.get("versionName"),d.get("versionCode"))' "$DEST/latest.json" 2>/dev/null)
log "OK 已同步 $ver 文件=${ARTIFACTS[*]}"
