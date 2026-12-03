#!/usr/bin/env python3
"""隐私防护：自愿上报接收端（仅监听 127.0.0.1:8099，由 nginx 反代）。

隐私约束：
- 只接受白名单字段；绝不落盘客户端 IP（IP 只用于内存限速，salted hash，短生命周期）。
- body ≤ 64KB，stack 截断到 8KB。
- 限速双键：install_id 每滚动小时 ≤ 5 次（防刷），出口 IP ≤ 20 次（防放大）。
  两个桶都过才落盘；任一被拒则不计数、直接 429。
"""
import hashlib
import ipaddress
import json
import os
import re
import secrets
import sys
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

PORT = 8098
BASE = "/opt/privacy-shield/reports"
SALT_FILE = "/opt/privacy-shield/.report-salt"
BUILD_FILE = "/opt/privacy-shield/build.txt"
MAX_BODY = 64 * 1024
STACK_MAX = 8 * 1024
WINDOW = 3600
ID_LIMIT = 5          # 每个 install_id 每滚动小时
IP_LIMIT = 20         # 每个出口 IP 每滚动小时（CGNAT / 家庭多设备兜底）
RATE_LOG = os.environ.get("SHIELD_LOG_RATE", "") not in ("", "0")
MAX_KEYS = 20000

ALLOW = {
    "schema", "ts", "app_version", "android_version", "model",
    "protection_level", "blocklist_version", "doh_ok", "doh_ms",
    "error_type", "stack", "install_id", "custom_domains",
}
CUSTOM_MAX = 100
REQUIRED = {"schema", "app_version", "android_version", "protection_level",
            "blocklist_version", "install_id"}
STR_LIMITS = {"app_version": 32, "android_version": 16, "model": 64,
              "protection_level": 16, "blocklist_version": 32,
              "error_type": 64, "install_id": 64}
RE_ID = re.compile(r"^[A-Za-z0-9_.-]{8,64}$")
# 自定义屏蔽域名：只收域名本身，逐条校验；任何一条不合法整包 400
RE_LABEL = re.compile(r"^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")
RE_TLD = re.compile(r"^[a-z]{2,63}$")
RE_CTRL = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")

_lock = threading.Lock()
_rate = {}          # key_hash -> [timestamps]；key 形如 "id:<hex>" / "ip:<hex>" 再取 sha256
_salt = None
_health_cache = {"t": 0.0, "data": None}


def salt():
    global _salt
    if _salt is None:
        try:
            _salt = open(SALT_FILE, "rb").read()
        except FileNotFoundError:
            s = secrets.token_bytes(32)
            with open(SALT_FILE, "wb") as f:
                f.write(s)
            os.chmod(SALT_FILE, 0o600)
            _salt = s
    return _salt


def rate_key(scope: str, value: str) -> str:
    """限速键：scope + 加盐 hash。内存里不出现明文 IP / install_id。"""
    return scope + ":" + hashlib.sha256(salt() + scope.encode() + b"\0" + value.encode()).hexdigest()


def allow(keys):
    """keys = [(键, 上限), ...]。全部未超限才计数并放行；任一超限则整体不计数。
    返回 (是否放行, 建议等待秒数, 命中键的短 hash)。"""
    now = time.time()
    with _lock:
        buckets = {}
        hit = None
        retry = 0
        for key, limit in keys:
            bucket = [t for t in _rate.get(key, []) if now - t < WINDOW]
            buckets[key] = bucket
            if len(bucket) >= limit:
                r = int(WINDOW - (now - bucket[0])) + 1
                if hit is None or r > retry:
                    hit, retry = key, r
        if hit is not None:
            for key, _ in keys:                     # 只回写裁剪后的桶，不新增计数
                if key in _rate:
                    _rate[key] = buckets[key]
            return False, max(retry, 1), hit[-16:]
        for key, _ in keys:
            buckets[key].append(now)
            _rate[key] = buckets[key]
        if len(_rate) > MAX_KEYS:                   # 防内存膨胀
            for k in list(_rate):
                if k not in buckets and not any(now - t < WINDOW for t in _rate[k]):
                    del _rate[k]
                if len(_rate) <= MAX_KEYS:
                    break
    return True, 0, ""


def build_id() -> str:
    for src in (os.environ.get("SHIELD_BUILD", ""), ):
        if src.strip():
            return src.strip()[:16]
    try:
        with open(BUILD_FILE, "r", encoding="utf-8") as f:
            v = f.read().strip()
            return v[:16] or "unknown"
    except OSError:
        return "unknown"


def clean_str(v, limit):
    if not isinstance(v, str):
        raise ValueError("not a string")
    v = RE_CTRL.sub("", v).strip()
    if len(v) > limit:
        v = v[:limit]
    return v


def validate(payload):
    if not isinstance(payload, dict):
        raise ValueError("payload must be object")
    extra = set(payload) - ALLOW
    if extra:
        raise ValueError("unknown fields")
    missing = REQUIRED - set(payload)
    if missing:
        raise ValueError("missing fields")
    if payload.get("schema") != 1:
        raise ValueError("schema")
    out = {"schema": 1}
    ts = payload.get("ts")
    if ts is not None:
        if not isinstance(ts, int) or not (0 < ts < 4102444800):
            raise ValueError("ts")
        out["ts"] = ts
    for k, lim in STR_LIMITS.items():
        if k in payload:
            out[k] = clean_str(payload[k], lim)
    if not RE_ID.match(out.get("install_id", "")):
        raise ValueError("install_id")
    if "doh_ok" in payload:
        if not isinstance(payload["doh_ok"], bool):
            raise ValueError("doh_ok")
        out["doh_ok"] = payload["doh_ok"]
    if "doh_ms" in payload:
        if not isinstance(payload["doh_ms"], int) or not (0 <= payload["doh_ms"] <= 600000):
            raise ValueError("doh_ms")
        out["doh_ms"] = payload["doh_ms"]
    cd = payload.get("custom_domains")
    if cd is not None:
        if not isinstance(cd, list):
            raise ValueError("custom_domains")
        if len(cd) > CUSTOM_MAX:
            raise ValueError("custom_domains too many")
        seen = []
        for item in cd:
            if not isinstance(item, str):
                raise ValueError("custom_domains item")
            d = item.strip().rstrip(".").lower()
            if not d or len(d) > 253:
                raise ValueError("custom_domains item")
            labels = d.split(".")
            if len(labels) < 2:
                raise ValueError("custom_domains item")
            if not RE_TLD.match(labels[-1]):
                raise ValueError("custom_domains item")
            for lb in labels:
                if not RE_LABEL.match(lb):
                    raise ValueError("custom_domains item")
            if d not in seen:
                seen.append(d)
        out["custom_domains"] = seen
    if "stack" in payload:
        st = payload["stack"]
        if not isinstance(st, str):
            raise ValueError("stack")
        st = RE_CTRL.sub("", st)
        out["stack"] = st[:STACK_MAX]
    return out


def store(rec):
    now = time.localtime()
    d = os.path.join(BASE, time.strftime("%Y%m%d", now))
    os.makedirs(d, mode=0o700, exist_ok=True)
    rec["received_at"] = int(time.time())
    p = os.path.join(d, uuid.uuid4().hex + ".json")
    with open(p, "w", encoding="utf-8") as f:
        json.dump(rec, f, ensure_ascii=False)
    os.chmod(p, 0o600)


def health():
    now = time.time()
    # 只有文件扫描走 30 秒缓存；build / rate_keys 必须实时，否则排障时看到的是过期值
    if not (_health_cache["data"] and now - _health_cache["t"] < 30):
        count = size = 0
        oldest = None
        for root, _, files in os.walk(BASE):
            for fn in files:
                if not fn.endswith(".json"):
                    continue
                p = os.path.join(root, fn)
                try:
                    st = os.stat(p)
                except OSError:
                    continue
                count += 1
                size += st.st_size
                if oldest is None or st.st_mtime < oldest:
                    oldest = st.st_mtime
        _health_cache.update(t=now, data={"reports": count, "bytes": size,
                                          "oldest": int(oldest) if oldest else None})
    cached = _health_cache["data"]
    with _lock:
        keys = len(_rate)
        live = sum(1 for k in _rate if k.startswith("ip:"))
    data = {"ok": True, "reports": cached["reports"], "bytes": cached["bytes"],
            "oldest": cached["oldest"],
            "build": build_id(),
            "rate_keys": keys,
            "rate_keys_ip": live,
            "rate_keys_id": keys - live,
            "limit_per_hour": ID_LIMIT,
            "limit_per_ip_per_hour": IP_LIMIT,
            "rate_log": RATE_LOG}
    return data


class Handler(BaseHTTPRequestHandler):
    server_version = "shield-report/1"
    sys_version = ""

    def log_message(self, *args):
        pass

    def _json(self, code, obj):
        b = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        if urlparse(self.path).path == "/report/health":
            return self._json(200, health())
        return self._json(404, {"ok": False})

    def client_ip(self):
        """只有来自回环（nginx）的请求才信任 X-Real-IP，防止客户端伪造绕过限速。"""
        peer = self.client_address[0]
        if peer in ("127.0.0.1", "::1"):
            h = self.headers.get("X-Real-IP")
            if h:
                try:
                    return str(ipaddress.ip_address(h.strip()))
                except ValueError:
                    pass
        return peer

    def do_POST(self):
        if urlparse(self.path).path != "/report/v1":
            return self._json(404, {"ok": False})
        ip = self.client_ip()
        try:
            n = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            return self._json(400, {"ok": False})
        if n <= 0 or n > MAX_BODY:
            return self._json(413, {"ok": False, "error": "too_large"})
        raw = self.rfile.read(n)
        try:
            rec = validate(json.loads(raw.decode("utf-8")))
        except Exception:
            return self._json(400, {"ok": False, "error": "invalid"})
        keys = [(rate_key("ip", ip), IP_LIMIT),
                (rate_key("id", rec.get("install_id", "")), ID_LIMIT)]
        ok, retry, hit = allow(keys)
        if RATE_LOG:
            used = []
            with _lock:
                for k, lim in keys:
                    b = [t for t in _rate.get(k, []) if time.time() - t < WINDOW]
                    used.append("%s=%d/%d" % (k[:3] + "…" + k[-8:], len(b), lim))
            print("[rate] %s ok=%s retry=%d keys=%s" %
                  (time.strftime("%H:%M:%S"), ok, retry, " ".join(used)),
                  file=sys.stderr, flush=True)
        if not ok:
            b = json.dumps({"ok": False, "error": "rate_limited",
                            "retry_after": retry}, ensure_ascii=False).encode()
            self.send_response(429)
            self.send_header("Content-Type", "application/json")
            self.send_header("Retry-After", str(retry))
            self.send_header("Content-Length", str(len(b)))
            self.end_headers()
            self.wfile.write(b)
            return
        try:
            store(rec)
        except Exception:
            return self._json(500, {"ok": False})
        return self._json(200, {"ok": True})


if __name__ == "__main__":
    os.makedirs(BASE, mode=0o700, exist_ok=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
