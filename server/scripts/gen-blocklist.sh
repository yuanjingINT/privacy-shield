#!/bin/bash
# 从 list.json 生成两阶段 dnsmasq 黑洞配置（不装载）
set -euo pipefail
python3 - <<'PY'
import json, datetime
import os
SRC='/opt/privacy-shield/live/list/list.json'
if not os.path.exists(SRC):
    SRC='/opt/privacy-shield/list.json'
d=json.load(open(SRC))
STAGE1={"dm.wo.com.cn","a.fxltsbl.com","zzhc.vnet.cn","typdm.tydevice.com",
        "event-log.cnbj1.mi-fds.com","detection-aigc.engine.miui.com"}
def gen(path, only=None, title=""):
    out=[f"# 隐私防护黑洞（{title}）：由 list.json 自动生成，勿手改",
         "# generated: "+datetime.datetime.now().strftime('%Y-%m-%dT%H:%M:%S%z'),
         "# version: "+d['version']]
    n=0
    for e in d['domains']:
        if e.get('action')!='block': continue
        if only is not None and e['domain'] not in only: continue
        out.append(f"address=/{e['domain']}/0.0.0.0")
        out.append(f"address=/{e['domain']}/::")
        n+=1
    open(path,'w').write('\n'.join(out)+'\n')
    print(f"{path}: {n} families")
gen('/opt/privacy-shield/blocklist.stage1.conf', STAGE1, "stage1 原始 6 族")
gen('/opt/privacy-shield/blocklist.stage2.conf', None, 'stage2 全量')
PY
