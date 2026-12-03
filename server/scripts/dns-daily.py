#!/usr/bin/env python3
"""kr22 DNS 查询日志 → 每日聚合 CSV（域名,次数）。

为什么不用原始日志做趋势：一天约 6 MB，14 天就近百 MB；聚合后一天几十 KB。
按日志行里的日期分桶，所以不管 logrotate 是按天还是按大小轮转，结果都不会串日期。

只读 /var/log/dnsmasq-queries.log*，写入 /opt/privacy-shield/dnsstats/<YYYY-MM-DD>.csv。
"""
import glob
import gzip
import os
import re
import sys
from collections import Counter, defaultdict

LOGS = "/var/log/dnsmasq-queries.log*"
OUT = "/opt/privacy-shield/dnsstats"
MONTHS = {m: i for i, m in enumerate(
    "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(), 1)}
LINE = re.compile(r"^(\w{3})\s+(\d+)\s+(\d{2}):(\d{2}):(\d{2}).*query\[A+\]\s+(\S+)\s+from")
SKIP_SUFFIX = (".in-addr.arpa", ".ip6.arpa")


def read(path):
    op = gzip.open if path.endswith(".gz") else open
    with op(path, "rt", errors="replace") as f:
        for line in f:
            yield line


def main():
    per_day = defaultdict(Counter)
    total = 0
    for path in sorted(glob.glob(LOGS)):
        try:
            for line in read(path):
                m = LINE.match(line)
                if not m:
                    continue
                mon, day, hh, mm, ss, name = m.groups()
                name = name.rstrip(".")
                if name.endswith(SKIP_SUFFIX):
                    continue
                per_day["%02d-%02d" % (MONTHS[mon], int(day))][name] += 1
                total += 1
        except OSError as e:
            print("跳过 %s: %s" % (path, e), file=sys.stderr)
    os.makedirs(OUT, mode=0o755, exist_ok=True)
    for day, counter in sorted(per_day.items()):
        # 日期只有月-日，跨年靠文件名排序仍然可用；写盘用 MM-DD.csv
        p = os.path.join(OUT, day + ".csv")
        with open(p + ".tmp", "w", encoding="utf-8") as f:
            f.write("domain,count\n")
            for name, n in counter.most_common():
                f.write("%s,%d\n" % (name, n))
        os.replace(p + ".tmp", p)
        os.chmod(p, 0o644)
        print("%s: %d 个域名, %d 次查询" % (day, len(counter), sum(counter.values())))
    print("总行数 %d，输出目录 %s" % (total, OUT))


if __name__ == "__main__":
    main()
