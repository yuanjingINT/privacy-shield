#!/bin/bash
# exit-us：把 transmission 的做种状态导出成 JSON，给 kr22 的巡检脚本读。
set -uo pipefail
OUT=/srv/shield-mirror/seed-status.json
RPC=http://127.0.0.1:9091/transmission/rpc
CRED=/root/transmission-rpc.txt

[ -r "$CRED" ] || { echo "no creds" >&2; exit 1; }
P=$(sed 's/^seed://' "$CRED")
SID=$(curl -s -u "seed:$P" -D - -o /dev/null "$RPC" | sed -n 's/^X-Transmission-Session-Id: //p' | tr -d '\r')
[ -n "$SID" ] || { echo "no session id" >&2; exit 1; }

TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
curl -s -u "seed:$P" -H "X-Transmission-Session-Id: $SID" \
  -d '{"method":"torrent-get","arguments":{"fields":["name","percentDone","status","uploadedEver","rateUpload","peersSendingToUs","peersGettingFromUs","peersConnected"]}}' \
  "$RPC" -o "$TMP/torrents.json"
curl -s -u "seed:$P" -H "X-Transmission-Session-Id: $SID" -d '{"method":"session-get"}' \
  "$RPC" -o "$TMP/stats.json"

# 镜像同步状态（由 shield-mirror-run.sh 每 10 分钟写）并入本文件，供 kr22 巡检读；
# 读不到就写 null，不覆盖任何已有字段
MIRROR_STATE=${MIRROR_SYNC_STATE:-/srv/shield-mirror/mirror-sync-status.json}

python3 - "$OUT" "$TMP/torrents.json" "$TMP/stats.json" "$MIRROR_STATE" <<'PY'
import json, os, sys, time
out, tpath, spath, mpath = sys.argv[1:5]
tor = json.load(open(tpath))
stats = json.load(open(spath))
args = stats.get("arguments") or {}
dht_on = bool(args.get("dht-enabled"))
doc = {
    "generated_at": int(time.time()),
    "dht_enabled": dht_on,
    "torrents": [
        {
            "name": t.get("name"),
            "percent": round(t.get("percentDone", 0) * 100, 2),
            "status": t.get("status"),          # 6 = seeding
            "uploaded": t.get("uploadedEver", 0),
            "up_rate": t.get("rateUpload", 0),
            "leechers": t.get("peersGettingFromUs", 0),
            "peers": t.get("peersConnected", 0),
            "leechers_conn": t.get("peersGettingFromUs", 0),
            "seeding": t.get("status") == 6,
        }
        for t in (tor.get("arguments") or {}).get("torrents", [])
    ],
}
try:
    doc["mirror_sync"] = json.load(open(mpath))
except Exception:
    doc["mirror_sync"] = None
with open(out + ".tmp", "w") as f:
    json.dump(doc, f, ensure_ascii=False, indent=1)
os.replace(out + ".tmp", out)
print("status written:", len(doc["torrents"]), "torrents, dht_enabled", dht_on,
      "mirror_sync", (doc["mirror_sync"] or {}).get("result"))
PY
chmod 644 "$OUT"
