#!/bin/bash
# 生成并签名 App 更新清单 latest.json（ed25519，和名单同一把 minisign legacy key）。
# 不手写清单：版本号、大小、sha256、infohash 全部从产物里读，避免和 APK 对不上。
#
# 用法:
#   PRIVACY_SHIELD_KEY=~/.config/privacy-shield/list.key \
#   ./make-latest.sh --apk dist/app-release.apk \
#                    --torrent dist/privacy-shield-v0.1.5-preview.torrent \
#                    --notes-url https://git.tuxai.org/personal/privacy-shield/-/releases \
#                    --base-url https://dns.tuxai.org/shield/apk \
#                    --changes "修复上报 429 提示" \
#                    [--min-compatible 1] [--out-dir dist] [--upload-root /opt/privacy-shield]
#
# 输出: <out-dir>/latest.json、latest.json.minisig、latest.json.sig（同一签名两份命名）
set -euo pipefail

APK="" TORRENT="" NOTES_URL="" BASE_URL="" MIN_COMPAT=1 OUT_DIR="dist" UPLOAD_ROOT="" MIRRORS=""
CHANGES=()
while [ $# -gt 0 ]; do
  case "$1" in
    --apk) APK="$2"; shift 2;;
    --torrent) TORRENT="$2"; shift 2;;
    --notes-url) NOTES_URL="$2"; shift 2;;
    --base-url) BASE_URL="$2"; shift 2;;
    --changes) CHANGES+=("$2"); shift 2;;
    --min-compatible) MIN_COMPAT="$2"; shift 2;;
    --out-dir) OUT_DIR="$2"; shift 2;;
    --upload-root) UPLOAD_ROOT="$2"; shift 2;;
    --mirrors) MIRRORS="$2"; shift 2;;
    -h|--help) sed -n '2,20p' "$0"; exit 0;;
    *) echo "未知参数: $1" >&2; exit 2;;
  esac
done

: "${PRIVACY_SHIELD_KEY:?请设置 PRIVACY_SHIELD_KEY 指向 minisign 私钥（不要放服务器上）}"
[ -f "$APK" ] || { echo "APK 不存在: $APK" >&2; exit 2; }
[ -n "$NOTES_URL" ] || { echo "必须给 --notes-url" >&2; exit 2; }
[ -n "$BASE_URL" ] || { echo "必须给 --base-url" >&2; exit 2; }
MINISIGN="${MINISIGN_BIN:-minisign}"
PUB="${PRIVACY_SHIELD_PUB:-server/list/list.pub}"
AAPT="${AAPT2:-$HOME/Android/Sdk/build-tools/35.0.0/aapt2}"

# 1) 版本号从 APK 里读，不信任手填
BADGING="$("$AAPT" dump badging "$APK")"
VNAME="$(sed -n "s/^package:.*versionName='\([^']*\)'.*/\1/p" <<<"$BADGING")"
VCODE="$(sed -n "s/^package:.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$BADGING")"
[ -n "$VNAME" ] && [ -n "$VCODE" ] || { echo "读不到 versionName/versionCode" >&2; exit 1; }

# 2) 大小与 sha256
SIZE="$(stat -c %s "$APK")"
SHA="$(sha256sum "$APK" | cut -d' ' -f1)"

# 3) infohash（v1，hex）直接从 torrent 里算；没有 torrent 就留空
INFOHASH=""
if [ -n "$TORRENT" ]; then
  [ -f "$TORRENT" ] || { echo "torrent 不存在: $TORRENT" >&2; exit 2; }
  INFOHASH="$(python3 - "$TORRENT" <<'PY'
import hashlib, sys
raw = open(sys.argv[1], "rb").read()
def scan(b, i):
    """返回 (value, next_index)；只解析到 info 字典的原始字节切片。"""
    c = b[i:i+1]
    if c == b"i":
        j = b.index(b"e", i); return int(b[i+1:j]), j+1
    if c == b"l":
        i += 1; out = []
        while b[i:i+1] != b"e":
            v, i = scan(b, i); out.append(v)
        return out, i+1
    if c == b"d":
        i += 1; out = {}
        while b[i:i+1] != b"e":
            k, i = scan(b, i); start = i
            v, i = scan(b, i)
            out[k] = (v, start, i)   # 键在 info 里时 out["info"] = (dict, start, end)
        return out, i+1
    j = b.index(b":", i); n = int(b[i:j]); return b[j+1:j+1+n], j+1+n
top, _ = scan(raw, 0)
info, start, end = top[b"info"]
print(hashlib.sha1(raw[start:end]).hexdigest())
PY
)"
fi

# 发布名统一：privacy-shield-v<版本>.apk / .torrent（不带 -preview；dist 里的原名不外露）
APK_NAME="privacy-shield-v${VNAME}.apk"
APK_URL="$BASE_URL/$APK_NAME"
TORRENT_NAME="privacy-shield-v${VNAME}.torrent"
TORRENT_URL=""
if [ -n "$TORRENT" ]; then TORRENT_URL="$BASE_URL/$TORRENT_NAME"; fi
PUBLISHED="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

mkdir -p "$OUT_DIR"
OUT="$OUT_DIR/latest.json"

python3 - "$OUT" "$VNAME" "$VCODE" "$MIN_COMPAT" "$APK_URL" "$SHA" "$SIZE" \
         "$TORRENT_URL" "$INFOHASH" "$NOTES_URL" "$PUBLISHED" "$MIRRORS" "${CHANGES[@]:-}" <<'PY'
import json, sys
out, vname, vcode, mincompat, apk_url, sha, size, turl, ih, notes, pub, mir = sys.argv[1:13]
changes = [c for c in sys.argv[13:] if c]
mirrors = [m for m in mir.split(",") if m]
doc = {
    "schema": 1,
    "versionName": vname,
    "versionCode": int(vcode),
    "min_compatible_versionCode": int(mincompat),
    "apk_url": apk_url,
    "apk_sha256": sha,
    "apk_size": int(size),
    "torrent_url": turl,
    "infohash": ih,
    "notes_url": notes,
    "published_at": pub,
    "mirrors": mirrors,
    "changes": changes,
}
with open(out, "w", encoding="utf-8") as f:
    json.dump(doc, f, ensure_ascii=False, indent=2, sort_keys=False)
    f.write("\n")
print(json.dumps(doc, ensure_ascii=False))
PY

# 4) 签名 + 验签
"$MINISIGN" -S -l -s "$PRIVACY_SHIELD_KEY" -m "$OUT" \
  -c "privacy-shield latest $PUBLISHED" -t "signed $PUBLISHED"
cp -f "$OUT.minisig" "$OUT.sig"
"$MINISIGN" -V -l -p "$PUB" -m "$OUT"

# 5) 可选：先放 APK/torrent，再用 publish.sh 原子切换清单（顺序不能反）
if [ -n "$UPLOAD_ROOT" ]; then
  HOST="$(dirname "$UPLOAD_ROOT")"   # 形如 kr22:/opt/privacy-shield 时取主机名
  DEST="$UPLOAD_ROOT"
  case "$UPLOAD_ROOT" in
    *:*) HOST="${UPLOAD_ROOT%%:*}"; DEST="${UPLOAD_ROOT#*:}";;
    *)   HOST="kr22";;
  esac
  ssh -F "$HOME/.ssh/config" "$HOST" "mkdir -p '$DEST/apk'"
  scp -q -F "$HOME/.ssh/config" "$APK" "$HOST:$DEST/apk/$APK_NAME"
  [ -n "$TORRENT" ] && scp -q -F "$HOME/.ssh/config" "$TORRENT" "$HOST:$DEST/apk/$TORRENT_NAME"
  ssh -F "$HOME/.ssh/config" "$HOST" "chmod 644 '$DEST/apk/'*"
  # 上一版：换链之后再读 live/latest 就是新版了，所以必须换链前读；读不到就只保留当前版
  PREV="$(ssh -F "$HOME/.ssh/config" "$HOST" "cat '$DEST/live/latest/latest.json' 2>/dev/null" 2>/dev/null \
          | python3 -c 'import json,sys;print(json.load(sys.stdin).get("versionName",""))' 2>/dev/null || true)"
  # 清单这一组（json + 两个签名）走原子切换：验签不过就不动线上
  "$(dirname "$0")/publish.sh" --kind latest --version "$VNAME" \
    --host "$HOST" --dest "$DEST" --pub "$PUB" \
    --files "$OUT" "$OUT.minisig" "$OUT.sig"
  # 保留清单：当前版 + 上一版（镜像同步按它决定留哪些包），换链成功后原子写入
  RETAIN_TMP="$(mktemp)"
  {
    printf '%s\n' "privacy-shield-v${VNAME}.apk" "privacy-shield-v${VNAME}.torrent"
    if [ -n "$PREV" ] && [ "$PREV" != "$VNAME" ]; then
      printf '%s\n' "privacy-shield-v${PREV}.apk" "privacy-shield-v${PREV}.torrent"
    fi
  } > "$RETAIN_TMP"
  ssh -F "$HOME/.ssh/config" "$HOST" "cat > '$DEST/apk/retain.txt.new'" < "$RETAIN_TMP"
  rm -f "$RETAIN_TMP"
  ssh -F "$HOME/.ssh/config" "$HOST" "mv -f '$DEST/apk/retain.txt.new' '$DEST/apk/retain.txt' && cat '$DEST/apk/retain.txt'"
  echo "已上传到 $HOST:$DEST"
fi

echo "OK versionName=$VNAME versionCode=$VCODE size=$SIZE sha256=$SHA infohash=${INFOHASH:-none}"
