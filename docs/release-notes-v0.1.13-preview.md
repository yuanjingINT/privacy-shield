# v0.1.13-preview · 式遏 GruadE

这一版只做两件文字工作：**改名**与**称呼统一**，功能与 0.1.12 完全一致。

- 中文名：**式遏**（出自《诗经》「式遏寇虐」，就是「拦」）
- 英文名：**GruadE**（G-R-U-A-D，品牌写法，不是 Guard 拼错）
- 界面文案里 `kr22` 统一改称「服务器」（README、隐私协议、发布说明、docs 同步；技术文档首次出现保留一次「服务器（kr22，210.126.235.233）」注释；域名、IP、路径、代码标识不动）
- **`applicationId` 仍是 `org.tuxai.shield`**，包名、签名证书、命名空间都没动——所以已安装的 0.1.12 可以直接覆盖升级，设置、自定义屏蔽、白名单、拦截日志的开关都保留。

## 装哪个

- 首选：<https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.13.apk>（服务器直链，发布后生效）
- 种子（主通道）：`magnet:?xt=urn:btih:8855265e8fbb4060be5780a619fe14691363e8a6&dn=privacy-shield-v0.1.13.apk`（infohash `8855265e…`，exit-us 做种）
- 备用镜像：<https://74-50-65-177.sslip.io/shield/apk/privacy-shield-v0.1.13.apk>（海外只读镜像）
- 备用：本页 Release 附件

| 文件 | 大小 | sha256 |
| --- | --- | --- |
| `privacy-shield-v0.1.13.apk` | 3,028,175 B | `4a486c8b61e822c7d90bb5ff999fad669f05f21102d42f853fd6908734df6ba3` |

- versionCode 14，minSdk 30（Android 11+）。

## 实测

模拟器覆盖安装后：桌面与应用标题显示「式遏」，`dumpsys` 里 `versionName=0.1.13`、`versionCode=14`、包名仍是 `org.tuxai.shield`；原有设置与自定义屏蔽条目都在。

## 没变的东西

- 隐私协议内容（除抬头产品名）没变。
- 更新源三源、磁力兜底、拦截日志、众包上报的代码一行没改。
