#!/bin/bash
# 镜像同步：从 kr22 拉一份只读镜像（最新版清单 + 名单 + 对应 APK/种子），整棵目录树一起同步。
# 原则：镜像只做"可达"，不做"权威"——签名原样搬运，本地只做字节校验，验证不过就不替换。
#
# 目录结构（客户端按 <base>/… 自己拼路径，各镜像必须一致）：
#   <dest>/latest.json  <dest>/latest.json.minisig  <dest>/latest.json.sig
#   <dest>/list.json    <dest>/list.json.minisig    <dest>/list.json.sig
#   <dest>/apk/<apk|torrent>
#
# 用法（无参数时保持 exit-us 的旧行为，cron 不用改）：
#   mirror-sync.sh [--src <base-url>] [--dest <目录>] [--log <文件>]
# 也可用环境变量 MIRROR_SRC / MIRROR_DEST / MIRROR_LOG 覆盖。
set -uo pipefail

SRC=${MIRROR_SRC:-https://dns.tuxai.org/shield}
DEST=${MIRROR_DEST:-/srv/shield-mirror/shield}
LOG=${MIRROR_LOG:-/var/log/shield-mirror-sync.log}

while [ $# -gt 0 ]; do
  case "$1" in
    --src)  SRC="$2"; shift 2;;
    --dest) DEST="$2"; shift 2;;
    --log)  LOG="$2"; shift 2;;
    -h|--help) sed -n '2,20p' "$0"; exit 0;;
    *) echo "未知参数: $1" >&2; exit 2;;
  esac
done

mkdir -p "$(dirname "$LOG")"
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

# 2) 要保留哪些包：优先用 kr22 的 retain.txt（当前版 + 上一版，留给回滚）；
#    取不到就退回只同步清单引用的当前版。
CUR_APK=$(python3 -c 'import json,sys,os;print(os.path.basename(json.load(open(sys.argv[1]))["apk_url"]))' "$TMP/latest.json" 2>/dev/null)
mapfile -t ARTIFACTS < <(
  if curl -fsS --max-time 20 "$SRC/apk/retain.txt" -o "$TMP/retain.txt" 2>/dev/null; then
    grep -E '^privacy-shield-v[0-9]+(\.[0-9]+)+\.(apk|torrent)$' "$TMP/retain.txt"
  fi
)
[ ${#ARTIFACTS[@]} -gt 0 ] || {
  [ -n "$CUR_APK" ] || { log "FAIL 清单里没有 apk_url"; exit 2; }
  ARTIFACTS=("$CUR_APK" "${CUR_APK%.apk}.torrent")
  log "WARN 取不到 retain.txt，本次只同步当前版"
}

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
if not os.path.exists(p):
    print("缺 %s，本次保留旧镜像" % apk)
    raise SystemExit(4)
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

# 4.5) 清理不在保留清单里的旧文件（镜像只留最近两版，避免越堆越大）
if [ -f "$TMP/retain.txt" ]; then
  for f in "$DEST"/apk/*.apk "$DEST"/apk/*.torrent; do
    [ -e "$f" ] || continue
    b=$(basename "$f")
    grep -qx "$b" "$TMP/retain.txt" || { rm -f "$f"; log "清理旧文件 $b"; }
  done
fi

# 5) 记录
ver=$(python3 -c 'import json,sys;d=json.load(open(sys.argv[1]));print(d.get("versionName"),d.get("versionCode"))' "$DEST/latest.json" 2>/dev/null)
log "OK 已同步 $ver 文件=${ARTIFACTS[*]}"
