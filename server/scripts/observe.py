#!/usr/bin/env python3
"""隐私防护：监控域名 DNS 观察器（只统计，不改解析）。
cron 每 30 分钟增量读 dnsmasq 日志，按 inode 处理日志轮转，写 JSONL + 窗口累计。
"""
import json, os, re, sys, time

def _load_watch():
    try:
        d = json.load(open("/opt/privacy-shield/list.json"))
        return {x["domain"]: x.get("action", "block") for x in d["domains"]}
    except Exception:
        return {"dm.wo.com.cn": "block", "a.fxltsbl.com": "block", "zzhc.vnet.cn": "block",
                "typdm.tydevice.com": "block", "event-log.cnbj1.mi-fds.com": "block",
                "detection-aigc.engine.miui.com": "block", "api.installer.xiaomi.com": "allow"}

WATCH = _load_watch()
LOG = "/var/log/dnsmasq-queries.log"
BASE = "/opt/privacy-shield/observation"
STATE = os.path.join(BASE, ".state.json")
WINDOW = os.path.join(BASE, "window.json")

QRE = re.compile(r"^\S+\s+\d+\s+(\d\d:\d\d:\d\d)\s+dnsmasq\[\d+\]:\s+query\[(\w+)\]\s+(\S+)\s+from\s+(\S+)")
RRE = re.compile(r"^\S+\s+\d+\s+(\d\d:\d\d:\d\d)\s+dnsmasq\[\d+\]:\s+(?:reply|config)\s+(\S+)\s+is\s+(.+)$")

def hit(name):
    name = name.rstrip(".").lower()
    for w in WATCH:
        if name == w or name.endswith("." + w):
            return w
    return None

def scan(path, off, acc):
    """从 off 读到 EOF，累加命中项；返回新 offset。"""
    if not os.path.exists(path):
        return off, False
    size = os.path.getsize(path)
    if size < off:
        off = 0
    with open(path, "rb") as f:
        f.seek(off)
        chunk = f.read()
    for line in chunk.decode("utf-8", "replace").splitlines():
        m = QRE.match(line)
        if m:
            _, qtype, name, client = m.groups()
            w = hit(name)
            if w:
                acc["queries"].setdefault(w, {})
                acc["queries"][w][qtype] = acc["queries"][w].get(qtype, 0) + 1
                acc["clients"].setdefault(w, {})
                acc["clients"][w][client] = acc["clients"][w].get(client, 0) + 1
            continue
        m = RRE.match(line)
        if m:
            _, name, ans = m.groups()
            w = hit(name)
            if w:
                ans = ans.strip()
                for p in ("0.0.0.0", "NXDOMAIN", "NODATA"):
                    if ans.startswith(p):
                        ans = p
                        break
                acc["replies"].setdefault(w, {})
                acc["replies"][w][ans] = acc["replies"][w].get(ans, 0) + 1
    return off + len(chunk), True

def main():
    os.makedirs(BASE, exist_ok=True)
    live = os.stat(LOG)
    try:
        st = json.load(open(STATE))
    except Exception:
        st = {}
    acc = {"queries": {}, "replies": {}, "clients": {}}
    rotated = False

    if "inode" not in st:                      # 首次基线：不读历史
        st = {"inode": live.st_ino, "offset": live.st_size, "started": time.strftime("%Y-%m-%dT%H:%M:%S%z")}
    else:
        off = st.get("offset", 0)
        if live.st_ino != st["inode"]:          # 轮转过：先补读 .1 剩余部分
            rotated = True
            if os.path.exists(LOG + ".1"):
                scan(LOG + ".1", off, acc)
            off = 0
            st["inode"] = live.st_ino
        st["offset"], _ = scan(LOG, off, acc)

    rec = {"ts": time.strftime("%Y-%m-%dT%H:%M:%S%z"), "window_start": st.get("started"),
           "rotated": rotated, "queries": acc["queries"], "replies": acc["replies"], "clients": acc["clients"]}
    with open(os.path.join(BASE, time.strftime("%Y-%m-%d") + ".jsonl"), "a") as f:
        f.write(json.dumps(rec, ensure_ascii=False) + "\n")

    try:
        win = json.load(open(WINDOW))
    except Exception:
        win = {"started": st.get("started"), "runs": 0, "queries": {}, "replies": {}, "clients": {}}
    win["runs"] += 1
    win["last_run"] = rec["ts"]
    for k in ("queries", "replies", "clients"):
        for d, v in rec[k].items():
            win[k].setdefault(d, {})
            for kk, vv in v.items():
                win[k][d][kk] = win[k][d].get(kk, 0) + vv
    json.dump(win, open(WINDOW, "w"), ensure_ascii=False, indent=1)

    st["last_run"] = rec["ts"]
    json.dump(st, open(STATE, "w"), ensure_ascii=False)
    if acc["queries"] or acc["replies"]:
        print(json.dumps({"ts": rec["ts"], "rotated": rotated, **acc}, ensure_ascii=False))

if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--report":
        print(json.dumps(json.load(open(WINDOW)), ensure_ascii=False, indent=1))
    else:
        main()
