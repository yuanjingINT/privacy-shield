# 发布流程（原子切换）

线上文件永远成组出现：**名单 + 两个签名**是同一个版本目录里的三个文件，nginx 通过符号链接
`/opt/privacy-shield/live/<kind>` 访问。切换只做一次 `rename(2)`，不存在"名单新、签名旧"的窗口。

## 目录布局

```
/opt/privacy-shield/
  versions/
    list/2026.12.04-5/{list.json,list.json.minisig,list.json.sig}
    list/2026.12.04-4/…
    latest/0.1.7/{latest.json,latest.json.minisig,latest.json.sig}
  live/list    -> versions/list/2026.12.04-5      # 当前线上
  live/latest  -> versions/latest/0.1.7
  apk/privacy-shield-v0.1.7.apk                   # 按文件名寻址，不参与原子切换
  apk/privacy-shield-v0.1.7.torrent
```

nginx 里全部指向 `live/` 下的路径，所以切换只换链接、不动配置。

## 发布（先验签，再切）

```bash
# 名单
./server/scripts/sign-list.sh server/list/list.json
./server/scripts/publish.sh --kind list --version 2026.12.04-5 \
  --files server/list/list.json server/list/list.json.minisig server/list/list.json.sig

# 清单（make-latest.sh 内部会自己调 publish.sh）
./server/scripts/make-latest.sh --apk dist/app-release.apk --torrent … --upload-root kr22:/opt/privacy-shield
```

`publish.sh` 的四步，任何一步失败都不会切线上：

1. **本地验签** `minisign -V`，并检查 `.minisig` 与 `.sig` 字节一致；
2. 上传到 `versions/<kind>/<version>/`（线上还没指向它）；
3. 逐文件远端 `sha256` 比对，传输坏了就退出；
4. `ln -sfn` 到临时名 + `mv -T` 覆盖 `live/<kind>`——原子。

## 回滚

```bash
# 切回上一版（目录都还在）
ssh kr22 'ln -sfn /opt/privacy-shield/versions/list/2026.12.04-4 /opt/privacy-shield/live/.list.new \
        && mv -T /opt/privacy-shield/live/.list.new /opt/privacy-shield/live/list'
```

APK/torrent 与清单解耦：清单里的 `apk_url` 是固定文件名，回滚清单不用动包。

## 已验证的失败路径

故意用坏签名跑一次 `publish.sh`：退出码 2、远端零写入、`live/list` 链接不变。这条比"成功路径"更重要，
因为失败时最怕留下半套文件。
