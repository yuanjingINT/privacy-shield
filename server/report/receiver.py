#!/usr/bin/env python3
"""隐私防护：自愿上报接收端（仅监听 127.0.0.1:8099，由 nginx 反代）。

隐私约束：
- 只接受白名单字段；绝不落盘客户端 IP（IP 只用于内存限速，salted hash，短生命周期）。
- body ≤ 64KB，stack 截断到 8KB。
- 每 IP 每滚动小时 ≤ 5 次。
"""
import hashlib
import ipaddress
import json
import os
import re
import secrets
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

PORT = 8098
BASE = "/opt/privacy-shield/reports"
SALT_FILE = "/opt/privacy-shield/.report-salt"
MAX_BODY = 64 * 1024
STACK_MAX = 8 * 1024
WINDOW = 3600
LIMIT = 5

ALLOW = {
    "schema", "ts", "app_version", "android_version", "model",
    "protection_level", "blocklist_version", "doh_ok", "doh_ms",
    "error_type", "stack", "install_id",
}
REQUIRED = {"schema", "app_version", "android_version", "protection_level",
            "blocklist_version", "install_id"}
STR_LIMITS = {"app_version": 32, "android_version": 16, "model": 64,
              "protection_level": 16, "blocklist_version": 32,
              "error_type": 64, "install_id": 64}
RE_ID = re.compile(r"^[A-Za-z0-9_.-]{8,64}$")
RE_CTRL = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")

_lock = threading.Lock()
_rate = {}          # ip_hash -> [timestamps]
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


def ip_key(ip: str) -> str:
    return hashlib.sha256(salt() + ip.encode()).hexdigest()


def allow_ip(ip: str):
    """返回 (是否放行, 建议等待秒数)。被拒的请求不进入计数。"""
    key = ip_key(ip)
    now = time.time()
    with _lock:
        bucket = [t for t in _rate.get(key, []) if now - t < WINDOW]
        if len(bucket) >= LIMIT:
            retry = int(WINDOW - (now - bucket[0])) + 1
            _rate[key] = bucket
            return False, max(retry, 1)
        bucket.append(now)
        _rate[key] = bucket
        if len(_rate) > 20000:                      # 防内存膨胀
            for k in list(_rate)[:5000]:
                if not any(now - t < WINDOW for t in _rate[k]):
                    del _rate[k]
    return True, 0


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
    if _health_cache["data"] and now - _health_cache["t"] < 30:
        return _health_cache["data"]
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
    data = {"ok": True, "reports": count, "bytes": size,
            "oldest": int(oldest) if oldest else None, "limit_per_hour": LIMIT}
    _health_cache.update(t=now, data=data)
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
        ok, retry = allow_ip(ip)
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
