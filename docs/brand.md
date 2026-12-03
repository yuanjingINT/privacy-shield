# 品牌与界面规范（给宣传片/设计用）

数据来自 App 的实际代码与真机（模拟器 Pixel 6，1080×2400）截图，不是估算。

## 图标

| 文件 | 用途 |
| --- | --- |
| `docs/brand/app-icon.svg` | **仅历史参考**（盾高 68.75%，比现行 logo 大一圈），已移到 `legacy/` |
| `docs/brand/app-icon-1024.png` | **仅历史参考**，已移到 `legacy/`；现行 logo 用 `logo-1024.png` |
| `docs/brand/app-icon-512.png` | **仅历史参考**，已移到 `legacy/` |
| `docs/brand/legacy/logo-shield*.{svg,png}` | **上一版图标**（青色盾牌），已归档，不再用于任何渠道 |

现行图形（V2「闸门」）：**三条竖线被一道横闸切断**，即「上报被截断」这个动作本身，对应名字「式遏」。几何是 7 个圆角矩形，全部写在与 `logo-1024.png` 同坐标的 1024 画布里：三条上段（x=336.33 / 480.72 / 625.10，y=294.22，62.57×173.26，rx 21.27）、横闸（271.36,544.49，481.28×55.35，rx 24.06）、三条下段（同 x，y=652.77，62.57×77，rx 21.27）；底色圆角 224/1024 的 `#101512`，图形 `#8CD5B7`。

图形占画布 47%（bbox 481.28×435.55），四周大留白；48px 实尺寸下三条竖线各 4px、横闸 24px，结构仍可读出（`logo-compare/logo-compare-v2.png` 实尺寸预览）。上一版青盾形状为 24×24 viewBox 的 Material shield 路径，只留在 `legacy/`。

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
| `docs/brand/logo.svg` | 主 logo，viewBox 1024，圆角 224 深底 `#101512` + `#8CD5B7` 闸门图形 |
| `docs/brand/logo-1024.png` | 位图母版，用于生成各密度桌面包图标 |
| `docs/brand/logo-foreground-432.png` / `logo-foreground.svg` | 自适应图标前景层（透明底，图形最远点半径 102.6/432，落在 66dp 安全区内） |
| `docs/brand/logo-monochrome-432.png` / `logo-monochrome.svg` | Android 13+ 主题图标单色层 |

App 侧对应资源：`res/mipmap-anydpi-v26/ic_launcher{,_round}.xml`（背景 `@color/ic_launcher_background`、前景 `@drawable/ic_launcher_foreground`、主题 `@drawable/ic_launcher_monochrome`）+ `res/mipmap-{mdpi..xxxhdpi}/ic_launcher{,_round}.png` 兜底（48/72/96/144/192，图形占约 42%–47%；`_round` 用 rx=0.4 的圆角裁切）。前景层向量与 `logo-foreground.svg` 同一几何：`translate(5.325) scale(0.095075)` 把 1024 坐标映射进 108dp 视口。

应用内的 24dp 盾牌 `res/drawable/ic_shield.xml` 保持上一版形状**不变**：它是通知栏小图标与首页大按钮内的图标，必须单色轮廓，与桌面图标不同步更新。

## 设计参考素材（不入库）

`docs/brand/ref/qingzhuo-icon-512.png` 是「清浊」（`com.farplace.qingzhuo`）在小米应用商店详情页的缩略图，仅作风格参考，**不进仓库、不适用本项目 MIT 授权**（`.gitignore` 已忽略 `docs/brand/ref/`）。

- 来源：<https://app.mi.com/details?id=com.farplace.qingzhuo>（详情页缩略图，可能不是最新版图标）
- 大小 / sha256：11,846 B / `e123695d5f66bd018e1ba424c82acf17a0aa20e7fdab1659bed1271ac31ea926`
- 借用的是构图气质（小图形、大留白、纯平涂、无渐变），配色不用它的白底 + 蓝灰，仍用本项目 `#101512` + `#8CD5B7`。
