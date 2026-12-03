# 品牌与界面规范（给宣传片/设计用）

数据来自 App 的实际代码与真机（模拟器 Pixel 6，1080×2400）截图，不是估算。

## 图标

| 文件 | 用途 |
| --- | --- |
| `docs/brand/app-icon.svg` | **仅历史参考**（盾高 68.75%，比现行 logo 大一圈），已移到 `legacy/` |
| `docs/brand/app-icon-1024.png` | **仅历史参考**，已移到 `legacy/`；现行 logo 用 `logo-1024.png` |
| `docs/brand/app-icon-512.png` | **仅历史参考**，已移到 `legacy/` |

形状：24×24 viewBox 的 Material shield 路径 `M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4z`，圆角 224/1024。

## 配色（深色主题，固定值）

App 在 Android 12+ 会跟随系统取色；宣传片请用下面这套深色绿作为唯一主色，保证和其他素材一致。

| Token | Hex | 用法 |
| --- | --- | --- |
| surface | `#101512` | 页面底色（近黑带绿） |
| surfaceVariant | `#404943` | 卡片底、关闭态按钮 |
| primary | `#8CD5B7` | 已防护大按钮、主色强调、图标 |
| onPrimary | `#003826` | 主色上的文字 |
| primaryContainer | `#005138` | 深色主色容器 |
| onPrimaryContainer | `#A8F2D2` | 容器上的浅绿文字 |
| secondary | `#B3CCBD` | 次级强调 |
| secondaryContainer | `#344D41` | 「这档会关掉什么」卡片底 |
| onSecondaryContainer | `#CEE9D9` | 该卡片文字 |
| onSurface | `#E1E3DE` | 主要文字 |
| onSurfaceVariant | `#C0C9C1` | 次要文字 |

文字用系统无衬线（Android 上即 Roboto / Noto Sans CJK），标题 SemiBold/Bold。

## 首页布局（dp，1080×2400 参考）

- 左右边距 20dp；顶部 AppBar 标题「式遏」，右上角齿轮。
- 状态胶囊：圆角 50%，高约 36dp，文字 labelLarge；关闭态 `surfaceVariant` 底、开启态 `primaryContainer` 底。
- 大按钮：外圈 260dp 的呼吸光环（252dp 圆，alpha 0.10↔0.26，1600ms 往复）；按钮本体 196dp 圆，`primary` 底（关闭时 `surfaceVariant`），内含 64dp 盾牌图标 + 10dp 间距 + 20sp「已防护 / 未防护」。
- 按钮下：bodyMedium「本次已拦截 N 次查询」。
- 「这档会关掉什么」卡片：`secondaryContainer` 底，圆角 16dp，内边距 16dp，titleSmall 标题 + 每条一行 bodySmall。
- 「防护等级」三张卡：圆角 20dp、内边距 16×14、选中时 `secondaryContainer` + 1.5dp `primary` 描边 + RadioButton；每张含标题、小徽章（本地/DoH/全开）、一行说明。
- 底部：名单条数/来源/时间 + 隐私协议文字按钮。

## 截图

| 文件 | 内容 |
| --- | --- |
| `docs/screenshots/shot_home_off.png` | 首页关闭态（未防护 + 三档卡） |
| `docs/screenshots/shot_home_on.png` | 中级档运行中 + 「这档会关掉什么」15 条 |
| `docs/screenshots/shot_settings.png` | 设置页（档位、DoH 端点、名单、连接自检） |
| `docs/screenshots/shot_diagnostics.png` | 诊断与上报页（默认关闭） |
| `docs/screenshots/shot_privacy.png` | 隐私协议 MD3 排版 |

## 动效建议

- 全部用 spring 或 cubic-bezier(0.2, 0, 0, 1)，禁止逐帧跳变；主按钮按下用 scale 0.96 → 1.0 + ripple。
- 三档点亮按 120–180ms 依次错开，颜色从 `surfaceVariant` 过渡到 `primaryContainer`。
- 数据线切断：0.3s 内线断 + 断口粒子 0.6s 衰减，云图标同时降到 30% 亮度。
- 计数滚动：每秒 30–80 次递增，数字用等宽或固定宽度防抖动。

## 文案（与 App 一致）

- 状态：`防护未开启` / `中级防护运行中`
- 按钮：`未防护` / `已防护`
- 卡片标题：`这档会关掉什么`
- 名单：`名单 75 个域名`
- 收尾：`式遏 GruadE` · `开源 · MIT` · `更多系统即将支持`

## App 图标（与宣传片同源）

| 文件 | 用途 |
| --- | --- |
| `docs/brand/logo.svg` | 主 logo，viewBox 1024，圆角 224 深底 `#101512` + 青盾 `#8CD5B7` |
| `docs/brand/logo-1024.png` | 位图母版，用于生成各密度桌面包图标 |
| `docs/brand/logo-foreground-432.png` / `logo-foreground.svg` | 自适应图标前景层（透明底，盾牌落在 66dp 安全区内） |
| `docs/brand/logo-monochrome-432.png` / `logo-monochrome.svg` | Android 13+ 主题图标单色层 |

App 侧对应资源：`res/mipmap-anydpi-v26/ic_launcher{,_round}.xml`（背景 `@color/ic_launcher_background`、前景 `@drawable/ic_launcher_foreground`、主题 `@drawable/ic_launcher_monochrome`）+ `res/mipmap-{mdpi..xxxhdpi}/ic_launcher{,_round}.png` 兜底。应用内的 24dp 盾牌 `res/drawable/ic_shield.xml` 保持不变（通知小图标必须单色轮廓）。

## 设计参考素材（不入库）

`docs/brand/ref/qingzhuo-icon-512.png` 是「清浊」（`com.farplace.qingzhuo`）在小米应用商店详情页的缩略图，仅作风格参考，**不进仓库、不适用本项目 MIT 授权**（`.gitignore` 已忽略 `docs/brand/ref/`）。

- 来源：<https://app.mi.com/details?id=com.farplace.qingzhuo>（详情页缩略图，可能不是最新版图标）
- 大小 / sha256：11,846 B / `e123695d5f66bd018e1ba424c82acf17a0aa20e7fdab1659bed1271ac31ea926`
- 借用的是构图气质（小图形、大留白、纯平涂、无渐变），配色不用它的白底 + 蓝灰，仍用本项目 `#101512` + `#8CD5B7`。
