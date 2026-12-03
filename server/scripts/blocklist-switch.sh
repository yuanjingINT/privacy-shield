#!/bin/bash
# 用法: shield-blocklist {test [stage]|enable [stage1|stage2]|disable|status}
# 默认 stage2（全部）
set -euo pipefail
DST=/etc/dnsmasq.d/shield-blocklist.conf
pick() {
  case "${1:-stage2}" in
    stage1) echo /opt/privacy-shield/blocklist.stage1.conf;;
    stage2) echo /opt/privacy-shield/blocklist.stage2.conf;;
    *) echo "unknown stage: $1" >&2; exit 2;;
  esac
}
case "${1:-}" in
  test)
    SRC=$(pick "${2:-stage2}"); cp -f "$SRC" "$DST"; dnsmasq --test; rm -f "$DST"
    echo "config syntax ok (未装载, $(basename "$SRC"))";;
  enable)
    SRC=$(pick "${2:-stage2}")
    cp -f "$SRC" "$DST"; dnsmasq --test; systemctl restart dnsmasq; sleep 1
    systemctl is-active dnsmasq
    echo "已启用 $(basename "$SRC")：$(grep -c '^address=' "$DST") 条规则";;
  disable)
    rm -f "$DST"; dnsmasq --test; systemctl restart dnsmasq; sleep 1
    systemctl is-active dnsmasq; echo "已停用";;
  status)
    if [ -f "$DST" ]; then
      echo "ENABLED ($(grep -c '^address=' "$DST") rules)"
      if diff -q "$DST" /opt/privacy-shield/blocklist.stage1.conf >/dev/null 2>&1; then echo "stage1"; else echo "stage2"; fi
    else echo "DISABLED"; fi;;
  *) echo "usage: $0 {test [stage1|stage2]|enable [stage1|stage2]|disable|status}"; exit 2;;
esac
