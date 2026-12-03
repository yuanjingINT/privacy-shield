#!/usr/bin/env bash
# 把线上名单原样同步成 App 内置兜底名单，避免两套数据漂移。
# 用法：tools/sync-blocklist.sh [url]
set -euo pipefail

URL="${1:-https://dns.tuxai.org/shield/list.json}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/src/main/assets/blocklist.json"
TMP="$(mktemp)"
trap 'rm -f "$TMP" "$TMP.norm"' EXIT

curl -fsS --max-time 20 "$URL" -o "$TMP"

python3 - "$TMP" "$TMP.norm" <<'PY'
import json
import sys

src = json.load(open(sys.argv[1]))
items = src.get("domains") or src.get("entries") or src.get("items") or src.get("rules")
if not items:
    sys.exit("名单为空或结构无法识别")
out = {
    "version": src.get("version", 1),
    "updated_at": src.get("updated") or src.get("updated_at") or src.get("updatedAt"),
    "entries": items,
}
json.dump(out, open(sys.argv[2], "w"), ensure_ascii=False, indent=2)
print(f"entries={len(items)} version={out['version']}")
PY

mv "$TMP.norm" "$OUT"
echo "已写入 $OUT"
