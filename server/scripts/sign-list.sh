#!/bin/bash
# 对 list.json 生成 ed25519 签名（minisign legacy 格式，App 可验）。
# 私钥必须放在服务器之外：kr22 被拿下时不能连签名能力一起丢。
#
# 用法:
#   PRIVACY_SHIELD_KEY=/path/to/list.key ./sign-list.sh list.json
# 可选:
#   PRIVACY_SHIELD_PUB=/path/to/list.pub   MINISIGN_BIN=/path/to/minisign
set -euo pipefail

LIST="${1:-list.json}"
: "${PRIVACY_SHIELD_KEY:?请设置 PRIVACY_SHIELD_KEY 指向 minisign 私钥（不要放服务器上）}"
MINISIGN="${MINISIGN_BIN:-minisign}"
PUB="${PRIVACY_SHIELD_PUB:-list.pub}"

"$MINISIGN" -S -l \
  -s "$PRIVACY_SHIELD_KEY" \
  -m "$LIST" \
  -c "privacy-shield list $(date -u +%Y-%m-%dT%H:%M:%SZ)" \
  -t "signed $(date -u +%Y-%m-%dT%H:%M:%SZ)"

# 同一份签名同时以 .sig 和 .minisig 提供，兼容不同客户端命名
cp -f "$LIST.minisig" "$LIST.sig"

"$MINISIGN" -V -l -p "$PUB" -m "$LIST"
sha256sum "$LIST"
