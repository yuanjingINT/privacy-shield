#!/usr/bin/env bash
# 真机验证：对着已连上的手机跑只读检查，输出 PASS/FAIL。
#
# 用法:
#   tools/verify-device.sh pre            # 开防护前
#   tools/verify-device.sh on             # 已在 App 里点开防护后
#   tools/verify-device.sh excluded       # 把 com.android.shell 加进「必要 App 白名单」并重开防护后
#   tools/verify-device.sh off            # 在 App 里关掉防护后
#   tools/verify-device.sh pre <序列号>    # 多台设备时指定 adb 序列号
#
# 只做读取、ping 和一条发往 tun DNS 的原始查询，不改手机设置、不装不卸、不发广播。
# tun 的地址来自 ShieldVpnService：10.111.222.1/32，DNS 10.111.222.2/32。
set -uo pipefail

STAGE="${1:-}"
SERIAL="${2:-}"
ADB="${ADB:-adb}"
PKG=org.tuxai.shield
TUN_NET=10.111.222.
DNS_ADDR=10.111.222.2
BLOCKED_DOMAIN="${BLOCKED_DOMAIN:-dm.wo.com.cn}"   # vendor=carrier，进 block 名单
CONTROL_DOMAIN="${CONTROL_DOMAIN:-weixin.qq.com}"  # 硬放行，任何时候都该解析成功

[ -n "$SERIAL" ] && ADB="$ADB -s $SERIAL"

PASS=0; FAIL=0; SKIP=0
ok()   { printf '  PASS  %s\n' "$1"; PASS=$((PASS+1)); }
bad()  { printf '  FAIL  %s\n' "$1"; [ $# -gt 1 ] && printf '        实际: %s\n' "$2"; FAIL=$((FAIL+1)); }
skip() { printf '  SKIP  %s\n' "$1"; SKIP=$((SKIP+1)); }
sh()   { $ADB shell "$@" 2>/dev/null; }

need_stage() {
  case "$STAGE" in
    pre|on|excluded|off) ;;
    *) sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//'; exit 2;;
  esac
}

check_device() {
  local state
  state="$($ADB get-state 2>/dev/null)"
  [ "$state" = "device" ] && ok "设备已连接（$ADB）" \
    || bad "设备未连接（get-state=$state）" "先开 USB 调试并授权本机，或用「无线调试 → 配对码」"
}

# ping 会走 bionic 的 getaddrinfo：引擎应答的 0.0.0.0 在这一层会被改写成 127.0.0.1。
resolve() {
  sh ping -c 1 -W 2 "$1" 2>&1 | head -1 | sed -n 's/^[^(]*(\([0-9a-fA-F.:]*\)).*/\1/p'
}

# 直接向 tun 的 DNS 地址发一条原始 A 查询，取回真实 rdata。
# 这条路径绕开 getaddrinfo，能看到引擎真正应答的地址（被拦 = 0.0.0.0）。
# 需要宿主机有 python3、设备上有 toybox 的 nc；缺任一个就返回非 0，由调用方回落。
raw_a() {
  local domain="$1" b64 hex
  command -v python3 >/dev/null 2>&1 || return 1
  b64="$(python3 -c '
import base64, struct, sys
name = sys.argv[1]
b = struct.pack(">HHHHHH", 0x1234, 0x0100, 1, 0, 0, 0)
for part in name.split("."):
    b += bytes([len(part)]) + part.encode()
b += b"\x00" + struct.pack(">HH", 1, 1)
print(base64.b64encode(b).decode())
' "$domain")" || return 1
  hex="$(sh "echo $b64 | base64 -d | timeout 3 nc -u -w 2 $DNS_ADDR 53 | od -An -tx1" 2>/dev/null | tr -d ' \n')" || return 1
  [ -n "$hex" ] || return 1
  python3 -c '
import sys
h = sys.argv[1]
if len(h) % 2:
    sys.exit(1)
data = bytes.fromhex(h)
if len(data) < 12:
    sys.exit(1)
qd = int.from_bytes(data[4:6], "big")
an = int.from_bytes(data[6:8], "big")
i = 12
for _ in range(qd):
    while i < len(data) and data[i] != 0:
        i += 1 + data[i]
    i += 5
for _ in range(an):
    if i + 12 > len(data):
        break
    if data[i] & 0xC0 == 0xC0:
        i += 2
    else:
        while data[i] != 0:
            i += 1 + data[i]
        i += 1
    typ = int.from_bytes(data[i:i+2], "big")
    rdlen = int.from_bytes(data[i+8:i+10], "big")
    rd = data[i+10:i+10+rdlen]
    i += 10 + rdlen
    if typ == 1 and rdlen == 4:
        print(".".join(str(b) for b in rd))
        break
' "$hex"
}

has_tun()      { sh ip -o link show 2>/dev/null | grep -qE '[[:space:]]tun[0-9]*:' ; }
has_route()    { sh ip route show table all 2>/dev/null | grep -q "$TUN_NET" ; }
service_live() { sh dumpsys activity services "$PKG" 2>/dev/null | grep -q 'ShieldVpnService' ; }
notify_live()  { sh dumpsys notification --noredact 2>/dev/null \
  | grep -qE "NotificationRecord\(0x[0-9a-f]+: pkg=$PKG " ; }

check_no_tun() {
  if has_tun; then bad "不该有 tun 网卡" "$(sh ip -o link show | grep -E 'tun[0-9]*:' | head -1)"; else ok "没有 tun 网卡"; fi
  if has_route; then bad "不该有 $TUN_NET 路由" "$(sh ip route show table all | grep "$TUN_NET" | head -1)"; else ok "没有 $TUN_NET 路由"; fi
}

check_tun_up() {
  if has_tun; then ok "tun 网卡已建立"; else bad "没看到 tun 网卡" "防护没真正起来，或 VPN 授权被拒"; fi
  if has_route; then ok "$TUN_NET 路由在 tun 上"; else bad "没看到 $TUN_NET 路由" "系统 resolver 不会走本应用"; fi
  if sh dumpsys connectivity 2>/dev/null | grep -q "$DNS_ADDR"; then
    ok "系统 DNS 指向 $DNS_ADDR"
  else
    bad "系统 DNS 没指向 $DNS_ADDR" "VPN 的 DNS 没生效，检查是否还有别的 VPN 在跑"
  fi
}

check_blocked_is_null() {
  local ip; ip="$(raw_a "$BLOCKED_DOMAIN")"
  if [ -n "$ip" ]; then
    if [ "$ip" = "0.0.0.0" ]; then ok "原始 DNS 应答 $BLOCKED_DOMAIN → 0.0.0.0（被拦）"
    else bad "原始 DNS 应答 $BLOCKED_DOMAIN → $ip" "期望 0.0.0.0；这项不过说明拦截没生效"; fi
    return
  fi
  ip="$(resolve "$BLOCKED_DOMAIN")"
  case "$ip" in
    0.0.0.0|127.0.0.1) skip "原始查询不可用；ping 侧看到 $ip（0.0.0.0 被 getaddrinfo 改写成 127.0.0.1，不能当铁证）";;
    "") bad "$BLOCKED_DOMAIN 没解析出地址" "查拦截日志：没有记录说明查询没进 tun";;
    *) bad "$BLOCKED_DOMAIN 解析成了 $ip" "期望 0.0.0.0；这项不过说明拦截没生效";;
  esac
}

check_control_ok() {
  local ip; ip="$(resolve "$CONTROL_DOMAIN")"
  if [ -n "$ip" ] && [ "$ip" != "0.0.0.0" ] && [ "$ip" != "127.0.0.1" ]; then
    ok "$CONTROL_DOMAIN → $ip（放行域名正常解析）"
  else
    bad "$CONTROL_DOMAIN 解析失败或成了 $ip" "期望真实 IP；硬放行被误伤，或上游 DNS 挂了"
  fi
}

check_shell_exempt() {
  local ip; ip="$(resolve "$BLOCKED_DOMAIN")"
  if [ -n "$ip" ] && [ "$ip" != "0.0.0.0" ] && [ "$ip" != "127.0.0.1" ]; then
    ok "$BLOCKED_DOMAIN → $ip（shell 被排除，绕过防护）"
  else
    bad "$BLOCKED_DOMAIN 仍被拦（$ip）" "确认「必要 App 白名单」里有 com.android.shell，加完要重开一次防护"
  fi
}

need_stage
echo "== 阶段: $STAGE  (包名 $PKG, 拦 $BLOCKED_DOMAIN, 放行 $CONTROL_DOMAIN)"
check_device
if [ "$($ADB get-state 2>/dev/null)" != "device" ]; then
  echo "设备不通，后面的检查无法进行。"; exit 1
fi

VERSION_LINE="$(sh dumpsys package "$PKG" 2>/dev/null | grep -m1 'versionName=' | tr -d ' ')"

case "$STAGE" in
  pre)
    if sh pm path "$PKG" >/dev/null 2>&1; then ok "应用已安装"; else bad "应用未安装" "先 adb install -r app-release.apk"; fi
    [ -n "$VERSION_LINE" ] && ok "版本 $VERSION_LINE" || skip "读不到版本号"
    check_no_tun
    if service_live; then bad "VpnService 还在跑" "关防护后再验"; else ok "VpnService 未运行"; fi
    check_control_ok
    ;;
  on)
    check_tun_up
    if service_live; then ok "VpnService 在运行"; else bad "VpnService 没在运行"; fi
    if notify_live; then ok "前台通知存在"; else bad "没有前台通知" "Android 13+ 需 POST_NOTIFICATIONS 授权"; fi
    check_blocked_is_null
    check_control_ok
    ;;
  excluded)
    check_tun_up
    check_shell_exempt
    check_control_ok
    ;;
  off)
    check_no_tun
    if service_live; then bad "VpnService 还在跑" "关防护后应停止"; else ok "VpnService 已停止"; fi
    if notify_live; then bad "通知还在" "应随服务一起消失"; else ok "通知已消失"; fi
    check_control_ok
    leftover="$(resolve "$BLOCKED_DOMAIN")"
    skip "关防护后 $BLOCKED_DOMAIN 解析为 $leftover（不作为判据：这台机器的上游 DNS 对它本来就回环）"
    ;;
esac

echo "== 结果: PASS=$PASS FAIL=$FAIL SKIP=$SKIP"
[ "$FAIL" -eq 0 ] || exit 1
