#!/bin/bash
# kr22：把用户众包上报的「自定义屏蔽域名」按域名聚合计数。
# 输入 /opt/privacy-shield/reports/*/*.json 里带 custom_domains 的记录；
# 输出 /opt/privacy-shield/custom-domains/aggregate.csv（域名,次数,首次,最近）。
# 只用于人工核验，不自动进名单。
set -euo pipefail

BASE=${BASE:-/opt/privacy-shield/reports}
OUTDIR=${OUTDIR:-/opt/privacy-shield/custom-domains}
mkdir -p "$OUTDIR"

python3 - "$BASE" "$OUTDIR" <<'PY'
import glob, json, os, sys, time
base, outdir = sys.argv[1], sys.argv[2]
counts = {}
for p in glob.glob(os.path.join(base, "*", "*.json")):
    try:
        d = json.load(open(p))
    except Exception:
        continue
    doms = d.get("custom_domains")
    if not isinstance(doms, list):
        continue
    ts = d.get("received_at") or int(os.stat(p).st_mtime)
    for dom in doms:
        cur = counts.setdefault(dom, [0, ts, ts])
        cur[0] += 1
        cur[1] = min(cur[1], ts)
        cur[2] = max(cur[2], ts)

rows = sorted(counts.items(), key=lambda kv: (-kv[1][0], kv[0]))
tmp = os.path.join(outdir, "aggregate.csv.tmp")
with open(tmp, "w") as f:
    f.write("domain,count,first_seen,last_seen\n")
    for dom, (n, first, last) in rows:
        f.write("%s,%d,%s,%s\n" % (
            dom, n,
            time.strftime("%Y-%m-%dT%H:%M:%S", time.localtime(first)),
            time.strftime("%Y-%m-%dT%H:%M:%S", time.localtime(last))))
os.replace(tmp, os.path.join(outdir, "aggregate.csv"))
os.chmod(os.path.join(outdir, "aggregate.csv"), 0o644)
print("域名 %d 个，出现次数合计 %d" % (len(rows), sum(v[0] for v in counts.values())))
PY
