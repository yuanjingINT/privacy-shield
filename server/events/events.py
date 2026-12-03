#!/usr/bin/env python3
"""隐私防护：名单变更 SSE（Server-Sent Events）推送，只读。

作用：App 在前台时开一条 `GET /shield/events`，名单文件一变就收到一条
`event: list` + 版本号，客户端再去拉 list.json（带 If-None-Match）。延迟通常 <1s。

约束：
- 只推版本号，不推名单正文，不推客户端任何信息。
- 只读 /opt/privacy-shield/list.json，绝不改动它。
- 没有 inotify 就退化成 1 秒轮询，功能不变、延迟 ≤1s。
- 心跳 20 秒一行注释，防止中间设备掐掉空闲连接。
"""
import ctypes
import ctypes.util
import hashlib
import json
import os
import queue
import select
import socket
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

# 注意：发布走符号链接（live/list -> versions/list/<版本>），所以必须盯 live 路径，
# 而且不能只靠 inotify（换链接时旧目录上的 watch 会失效）——另有 1 秒 stat 轮询兜底。
PORT = int(os.environ.get("SHIELD_EVENTS_PORT", "8097"))
LIST = os.environ.get("SHIELD_EVENTS_FILE", "/opt/privacy-shield/live/list/list.json")
HEARTBEAT = 20.0
MAX_CLIENTS = 200
RETRY_MS = 3000

_subs = set()
_subs_lock = threading.Lock()
_state = {"version": None, "sig": None}


def list_state():
    """读名单当前版本号；同时用字节 sha256 做兜底签名，防止 version 没变但内容变了。"""
    try:
        with open(LIST, "rb") as f:
            raw = f.read()
    except OSError:
        return None, None
    try:
        ver = json.loads(raw.decode("utf-8")).get("version")
    except Exception:
        ver = None
    return ver, hashlib.sha256(raw).hexdigest()


def broadcast(version):
    payload = json.dumps({"version": version}, ensure_ascii=False)
    dead = []
    with _subs_lock:
        targets = list(_subs)
    for q in targets:
        try:
            q.put_nowait(payload)
        except queue.Full:
            dead.append(q)
    if dead:
        with _subs_lock:
            for q in dead:
                _subs.discard(q)


def notify_if_changed():
    ver, sig = list_state()
    if sig is None:
        return
    if _state["sig"] == sig:
        return
    _state.update(version=ver, sig=sig)
    print("[events] changed version=%r" % (ver,), file=sys.stderr, flush=True)
    broadcast(ver)


def inotify_watch(path):
    """用 ctypes 直接调 inotify，不引入第三方依赖。监听目录，兼容 atomic rename。"""
    libc = ctypes.CDLL(ctypes.util.find_library("c") or "libc.so.6", use_errno=True)
    IN_NONBLOCK = os.O_NONBLOCK
    IN_CLOSE_WRITE, IN_MOVED_TO, IN_CREATE = 0x00000008, 0x00000080, 0x00000100
    fd = libc.inotify_init1(IN_NONBLOCK)
    if fd < 0:
        raise OSError(ctypes.get_errno(), "inotify_init1")
    d = os.path.dirname(os.path.abspath(path)) or "."
    want = os.path.basename(os.path.abspath(path))
    wd = libc.inotify_add_watch(fd, d.encode(), IN_CLOSE_WRITE | IN_MOVED_TO | IN_CREATE)
    if wd < 0:
        os.close(fd)
        raise OSError(ctypes.get_errno(), "inotify_add_watch")
    print("[events] inotify watching %s/%s" % (d, want), file=sys.stderr, flush=True)
    while True:
        r, _, _ = select.select([fd], [], [], 1.0)
        if not r:
            continue
        try:
            buf = os.read(fd, 65536)
        except BlockingIOError:
            continue
        off = 0
        hit = False
        while off + 16 <= len(buf):
            _, _, _, name_len = struct_unpack(buf, off)
            name = buf[off + 16:off + 16 + name_len].rstrip(b"\x00").decode("utf-8", "replace")
            off += 16 + name_len
            if name == want:
                hit = True
        if hit:
            time.sleep(0.2)          # 合并写入过程中的多次事件
            notify_if_changed()
            while select.select([fd], [], [], 0)[0]:      # 排空积压
                os.read(fd, 65536)


def struct_unpack(buf, off):
    import struct
    wd, mask, cookie, name_len = struct.unpack_from("iIII", buf, off)
    return wd, mask, cookie, name_len


def poll_loop():
    """1 秒 stat 轮询：换符号链接（rename）时 inotify 看不到，靠它保证 ≤1s 被发现。"""
    print("[events] poll loop: 1s (symlink-safe)", file=sys.stderr, flush=True)
    last = None
    while True:
        try:
            st = os.stat(LIST)          # 跟随符号链接，链接换了这里立刻变
            sig = (st.st_mtime_ns, st.st_size, st.st_ino)
        except OSError:
            sig = None
        if sig != last:
            last = sig
            notify_if_changed()
        time.sleep(1.0)


class Handler(BaseHTTPRequestHandler):
    server_version = "shield-events/1"
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def do_GET(self):
        if urlparse(self.path).path != "/shield/events":
            return self._json(404, {"ok": False})
        q = queue.Queue(maxsize=4)
        with _subs_lock:
            if len(_subs) >= MAX_CLIENTS:
                return self._json(503, {"ok": False, "error": "busy"})
            _subs.add(q)
        self.close_connection = True
        try:
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Accel-Buffering", "no")
            self.end_headers()
            self.wfile.write(("retry: %d\n\n" % RETRY_MS).encode())
            self.wfile.flush()
            if _state["sig"] is not None:                 # 连上先给当前版本
                self._send(q, json.dumps({"version": _state["version"]}, ensure_ascii=False))
            while True:
                try:
                    payload = q.get(timeout=HEARTBEAT)
                except queue.Empty:
                    self.wfile.write(b": ping\n\n")
                    self.wfile.flush()
                    continue
                self._send(q, payload)
        except (BrokenPipeError, ConnectionResetError, socket.timeout):
            pass
        finally:
            with _subs_lock:
                _subs.discard(q)

    def do_POST(self):
        """发布脚本切换链接后调一次，立刻广播（只接受本机回环）。"""
        if urlparse(self.path).path != "/notify":
            return self._json(404, {"ok": False})
        if self.client_address[0] not in ("127.0.0.1", "::1"):
            return self._json(403, {"ok": False})
        n = int(self.headers.get("Content-Length", "0") or 0)
        if n:
            self.rfile.read(n)
        before = _state["sig"]
        notify_if_changed()
        return self._json(200, {"ok": True, "changed": _state["sig"] != before,
                                "version": _state["version"]})

    def _send(self, q, payload):
        del q
        self.wfile.write(("event: list\ndata: %s\n\n" % payload).encode())
        self.wfile.flush()

    def _json(self, code, obj):
        b = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)


def main():
    notify_if_changed()                                   # 记录初始状态
    threading.Thread(target=poll_loop, daemon=True).start()   # 兜底：1s，且能看见换链接

    def _watch():
        try:
            inotify_watch(LIST)
        except Exception as e:                       # 没有 inotify 也不影响功能
            print("[events] inotify unavailable: %r" % (e,), file=sys.stderr, flush=True)

    threading.Thread(target=_watch, daemon=True).start()
    srv = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    srv.daemon_threads = True
    print("[events] listening 127.0.0.1:%d file=%s" % (PORT, LIST), file=sys.stderr, flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
