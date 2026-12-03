# v0.1.4-preview

2026-12-04。只改图标：**换成宣传片收尾那一版 logo**——圆角深底 `#101512` + 青色盾 `#8CD5B7`。功能与名单与 v0.1.3 完全一致。

## 下载

| 文件 | 大小 | SHA-256 |
| --- | --- | --- |
| `app-release.apk` | 2.6 MB | `1f315ff0d7effe9d1de009c1d5b81b923861f1ea013399616dc98f68ed04280d` |

- 包名 `org.tuxai.shield`，版本 `0.1.4`（versionCode 5），minSdk 30（Android 11+）。
- 签名证书 SHA-256：`474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c`（预览自签名，与 v0.1.0–v0.1.3 同一把，可直接覆盖安装）。

## 种子

`dist/privacy-shield-v0.1.4-preview.torrent`，infohash `2d82659e8cdb56f3820d2f1ce61534567bd9db7c`。

```
magnet:?xt=urn:btih:2d82659e8cdb56f3820d2f1ce61534567bd9db7c&dn=privacy-shield-v0.1.4-preview.apk&ws=https%3A%2F%2Fgit.tuxai.org%2Fpersonal%2Fprivacy-shield%2F-%2Fraw%2Fv0.1.4-preview%2Fdist%2Fapp-release.apk
```

## 这一版改了什么

- **桌面图标**换成品牌版：`mipmap-anydpi-v26/ic_launcher.xml` 与 `ic_launcher_round.xml` 自适应图标，背景层 `@color/ic_launcher_background`（`#101512`），前景层 `ic_launcher_foreground.xml`（`#8CD5B7` 盾牌，几何与 `docs/brand/logo-foreground.svg` 一致、落在 66dp 安全区内）。
- **Android 13+ 主题图标**：`<monochrome>` 指向 `ic_launcher_monochrome.xml`（与 `logo-monochrome.svg` 一致），系统按壁纸/主题着色。
- **老系统兜底**：`mipmap-mdpi/hdpi/xhdpi/xxhdpi/xxxhdpi` 各出 `ic_launcher.png` 与 `ic_launcher_round.png`（48/72/96/144/192），圆角与圆形分别烘焙，四角透明。
- Manifest 的 `android:icon` / `android:roundIcon` 从 `@drawable/ic_shield` 换成 `@mipmap/ic_launcher` / `@mipmap/ic_launcher_round`。应用内的 24dp 盾牌（首页大按钮、通知小图标）不变，仍是矢量 `ic_shield`，因为通知小图标必须是单色轮廓。
- 素材来自视频 Bot 导出的 `docs/brand/logo.svg`、`logo-1024.png`、`logo-foreground-432.png`、`logo-monochrome-432.png`，与本仓库 `docs/brand/` 一致。

## 验证

- `aapt2 dump badging`：`application: icon='res/BW.xml'`（自适应图标经资源压缩改名），`versionCode='5'`、`versionName='0.1.4'`。
- 装到模拟器后打开「应用信息」截图取色：图标区域有 `#101512` 深底与 `#8CD5B7` 青盾，盾牌约占图标宽度的 47%，不是原来那枚白盾。
- 各密度 PNG 四角 alpha=0（圆角/圆形遮罩生效），中心像素为 `#8CD5B7`。

## 已知限制

- 与 v0.1.3 相同：无线 ADB 停用预装组件仍是 Phase 3；预览版自签名；只覆盖小米 / Redmi / POCO 域名族。
