#!/usr/bin/env python3
"""生成单文件 torrent（BEP 3 + BEP 19 webseed），不依赖 libtorrent。

用法：
  tools/make-torrent.py <文件> <torrent 输出路径> <webseed URL> [分片大小=262144]

输出：torrent 文件，并向 stdout 打印 infohash（v1，hex）与分片数。
只做单文件种子；webseed 指向 tag 直链，所以没有 tracker 也能靠 HTTPS 源加速。
"""
import hashlib
import os
import sys


def bencode(value):
    if isinstance(value, int):
        return b"i%de" % value
    if isinstance(value, bytes):
        return b"%d:%s" % (len(value), value)
    if isinstance(value, str):
        return bencode(value.encode())
    if isinstance(value, list):
        return b"l" + b"".join(bencode(item) for item in value) + b"e"
    if isinstance(value, dict):
        out = b"d"
        for key in sorted(value, key=lambda k: k.encode() if isinstance(k, str) else k):
            out += bencode(key) + bencode(value[key])
        return out + b"e"
    raise TypeError(f"无法 bencode 的类型：{type(value)!r}")


def main():
    if len(sys.argv) < 4:
        print(__doc__.strip())
        return 2
    source, output, webseed = sys.argv[1], sys.argv[2], sys.argv[3]
    piece_length = int(sys.argv[4]) if len(sys.argv) > 4 else 262144

    data = open(source, "rb").read()
    pieces = b"".join(
        hashlib.sha1(data[offset:offset + piece_length]).digest()
        for offset in range(0, len(data), piece_length)
    )
    info = {
        "name": os.path.basename(source),
        "length": len(data),
        "piece length": piece_length,
        "pieces": pieces,
    }
    torrent = {
        "info": info,
        "url-list": [webseed],
        "created by": "privacy-shield tools/make-torrent.py",
        # comment 在 info 字典之外，写进去不改变 infohash；给拿到种子的人一条建议
        "comment": "privacy-shield | 建议 DNS（DoH）：https://dns.tuxai.org/dns-query "
                   "（加密传输，但服务器仍能看到查询与 IP 的对应关系，保留 14 天日志）",
    }
    open(output, "wb").write(bencode(torrent))
    print(f"infohash={hashlib.sha1(bencode(info)).hexdigest()}")
    print(f"pieces={len(pieces) // 20} size={len(data)} torrent_bytes={os.path.getsize(output)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
