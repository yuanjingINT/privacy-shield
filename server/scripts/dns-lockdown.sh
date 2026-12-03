#!/bin/bash
# 隐私防护：关闭 53 公网递归，只留 tailnet / docker / 白名单
# 用法: shield-dns-lockdown {status|test|enable|disable}
set -euo pipefail
CHAIN=SHIELD_DNS_IN
WL=/opt/privacy-shield/dns-whitelist.txt
STATE=/var/lib/shield-dns-lockdown.enabled

rules() {
  echo "-i lo -j RETURN"
  echo "-s 100.64.0.0/10 -j RETURN"
  echo "-s 172.16.0.0/12 -j RETURN"
  local ips
  ips=$(grep -vE '^\s*#|^\s*$' "$WL" 2>/dev/null || true)
  while read -r ip; do
    [ -n "$ip" ] && echo "-s $ip -j RETURN"
  done <<< "$ips"
  echo "-j DROP"
}

status() {
  if iptables -S INPUT 2>/dev/null | grep -q -- "-j $CHAIN"; then
    echo "ENABLED"
    iptables -S "$CHAIN" 2>/dev/null
  else
    echo "DISABLED (53 对公网开放)"
    iptables -L "$CHAIN" >/dev/null 2>&1 && echo "WARN: 残留链 $CHAIN 未清理"
    true
  fi
}

test_ruleset() {
  local d; d=$(mktemp -d)
  iptables-save > "$d/cur"
  rules > "$d/rules"
  python3 - "$d/cur" "$d/rules" > "$d/new" <<'PY'
import sys
src = open(sys.argv[1]).read().splitlines()
rules = [l for l in open(sys.argv[2]).read().splitlines() if l.strip()]
fi = next(i for i, l in enumerate(src) if l == '*filter')
end = len(src)
for j in range(fi + 1, len(src)):
    if src[j].startswith('*'):
        end = j
        break
body = src[fi + 1:end]
decls = [l for l in body if l.startswith(':')]
rest = [l for l in body if not l.startswith(':')]
out = src[:fi + 1] + decls + [':SHIELD_DNS_IN - [0:0]',
    '-A INPUT -p udp --dport 53 -j SHIELD_DNS_IN',
    '-A INPUT -p tcp --dport 53 -j SHIELD_DNS_IN']
out += ['-A SHIELD_DNS_IN ' + r for r in rules] + rest + src[end:]
print('\n'.join(out))
PY
  echo "--- 生成的规则集片段 ---"
  grep -n "SHIELD_DNS_IN" "$d/new" | head -12
  echo "--- iptables-restore --test ---"
  if iptables-restore --test < "$d/new"; then
    echo "PASS: 语法校验通过（未应用）"
  else
    echo "FAIL: 校验失败"; rm -rf "$d"; return 1
  fi
  rm -rf "$d"
}

enable() {
  if iptables -S INPUT | grep -q -- "-j $CHAIN"; then echo "已启用，先 disable"; exit 1; fi
  iptables -N "$CHAIN"
  while read -r r; do iptables -A "$CHAIN" $r; done < <(rules)
  iptables -I INPUT 1 -p udp --dport 53 -j "$CHAIN"
  iptables -I INPUT 1 -p tcp --dport 53 -j "$CHAIN"
  netfilter-persistent save >/dev/null 2>&1 || iptables-save > /etc/iptables/rules.v4
  date -Is > "$STATE"
  echo "ENABLED"; status
}

disable() {
  while iptables -D INPUT -p tcp --dport 53 -j "$CHAIN" 2>/dev/null; do :; done
  while iptables -D INPUT -p udp --dport 53 -j "$CHAIN" 2>/dev/null; do :; done
  if iptables -L "$CHAIN" >/dev/null 2>&1; then iptables -F "$CHAIN"; iptables -X "$CHAIN"; fi
  rm -f "$STATE"
  netfilter-persistent save >/dev/null 2>&1 || iptables-save > /etc/iptables/rules.v4
  echo "DISABLED"; status
}

case "${1:-}" in
  status) status;;
  test) test_ruleset;;
  enable) enable;;
  disable) disable;;
  *) echo "usage: $0 {status|test|enable|disable}"; exit 2;;
esac
