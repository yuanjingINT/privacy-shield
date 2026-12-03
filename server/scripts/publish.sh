#!/bin/bash
# 原子发布：先验签，再上传到版本目录，最后用符号链接一次性切换。
# 关键：线上永远看到"一整组"文件（名单+签名），不会出现"名单新、签名旧"的窗口。
#
# 用法:
#   ./publish.sh --kind list   --version 2026.12.04-5 \
#       --files server/list/list.json server/list/list.json.minisig server/list/list.json.sig
#   ./publish.sh --kind latest --version 0.1.7 \
#       --files dist/latest.json dist/latest.json.minisig dist/latest.json.sig
#
# 可选: --host kr22 --dest /opt/privacy-shield --pub server/list/list.pub
set -euo pipefail

KIND="" VERSION="" HOST="kr22" DEST="/opt/privacy-shield" PUB="server/list/list.pub"
FILES=()
while [ $# -gt 0 ]; do
  case "$1" in
    --kind) KIND="$2"; shift 2;;
    --version) VERSION="$2"; shift 2;;
    --host) HOST="$2"; shift 2;;
    --dest) DEST="$2"; shift 2;;
    --pub) PUB="$2"; shift 2;;
    --files) shift; while [ $# -gt 0 ] && [ "${1#--}" = "$1" ]; do FILES+=("$1"); shift; done;;
    -h|--help) sed -n '2,16p' "$0"; exit 0;;
    *) echo "未知参数: $1" >&2; exit 2;;
  esac
done

[ -n "$KIND" ] && [ -n "$VERSION" ] || { echo "--kind 与 --version 必填" >&2; exit 2; }
[ ${#FILES[@]} -gt 0 ] || { echo "缺少 --files" >&2; exit 2; }
MINISIGN="${MINISIGN_BIN:-minisign}"
MAIN="${FILES[0]}"
for f in "${FILES[@]}"; do [ -f "$f" ] || { echo "文件不存在: $f" >&2; exit 2; }; done

# 1) 发布前自验：签名对不上就一个字节都不上线
echo "[1/4] 本地验签 $MAIN"
"$MINISIGN" -V -l -p "$PUB" -m "$MAIN"

# .minisig 与 .sig 是同一份签名的两种命名，必须字节一致，否则客户端可能拿到不同的那份
SIGS=(); for f in "${FILES[@]}"; do case "$f" in *.minisig|*.sig) SIGS+=("$f");; esac; done
if [ ${#SIGS[@]} -eq 2 ]; then
  cmp -s "${SIGS[0]}" "${SIGS[1]}" || { echo "签名副本不一致: ${SIGS[0]} vs ${SIGS[1]}" >&2; exit 1; }
  echo "  ok .minisig/.sig 字节一致"
fi

# 2) 上传到版本目录（线上还没切过去）
REMOTE_DIR="$DEST/versions/$KIND/$VERSION"
echo "[2/4] 上传到 $HOST:$REMOTE_DIR"
ssh -F "$HOME/.ssh/config" "$HOST" "mkdir -p '$REMOTE_DIR'"
for f in "${FILES[@]}"; do scp -q -F "$HOME/.ssh/config" "$f" "$HOST:$REMOTE_DIR/"; done
ssh -F "$HOME/.ssh/config" "$HOST" "chmod 644 '$REMOTE_DIR'/* && ls -l '$REMOTE_DIR'"

# 3) 远端哈希逐个比对，确认没传坏
echo "[3/4] 校验远端字节"
for f in "${FILES[@]}"; do
  local_sha="$(sha256sum "$f" | cut -d' ' -f1)"
  remote_sha="$(ssh -F "$HOME/.ssh/config" "$HOST" "sha256sum '$REMOTE_DIR/$(basename "$f")'" | cut -d' ' -f1)"
  [ "$local_sha" = "$remote_sha" ] || { echo "传输不一致: $f" >&2; exit 1; }
  echo "  ok $(basename "$f") $local_sha"
done

# 4) 原子切换符号链接：ln 到临时名，再 mv -T 覆盖（rename 是原子的）
echo "[4/4] 切换 $DEST/live/$KIND"
ssh -F "$HOME/.ssh/config" "$HOST" "
set -e
mkdir -p '$DEST/live'
ln -sfn '$REMOTE_DIR' '$DEST/live/.$KIND.new'
mv -T '$DEST/live/.$KIND.new' '$DEST/live/$KIND'
readlink '$DEST/live/$KIND'
"
# 通知 SSE 服务立刻广播（换符号链接时 inotify 看不到，别等 1 秒轮询；失败不影响发布）
if [ "$KIND" = "list" ]; then
  ssh -F "$HOME/.ssh/config" "$HOST" \
    "curl -s -m 3 -X POST http://127.0.0.1:8097/notify || true" >/dev/null 2>&1 || true
fi
echo "OK $KIND -> $VERSION"
