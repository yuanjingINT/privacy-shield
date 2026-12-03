#!/bin/bash
# 上报数据清理：30 天过期删除 + 总量配额（默认 200 MB，超出删最旧）
set -euo pipefail
BASE=/opt/privacy-shield/reports
MAX=$((200*1024*1024))
LOG=/var/log/shield-report-cleanup.log
[ -d "$BASE" ] || exit 0

find "$BASE" -type f -name '*.json' -mtime +30 -delete
find "$BASE" -mindepth 1 -type d -empty -delete

cur=$(du -sb "$BASE" | cut -f1)
if [ "$cur" -gt "$MAX" ]; then
  find "$BASE" -type f -name '*.json' -printf '%T@ %p\n' | sort -n | while read -r _ p; do
    rm -f "$p"
    cur=$(du -sb "$BASE" | cut -f1)
    [ "$cur" -le "$MAX" ] && break
  done
fi
echo "$(date -Is) reports=$(find "$BASE" -name '*.json' | wc -l) bytes=$(du -sb "$BASE" | cut -f1)" >> "$LOG"
