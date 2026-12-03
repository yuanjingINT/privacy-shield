# 真机验证清单（VpnService 行为）

这份清单只做一件事：在真手机上确认「开防护后 DNS 真的进 tun、被拦域名真的答成 0.0.0.0、被排除的 App 真的绕过、关防护后真的清干净、签名不符时真的不弹更新」。

脚本：`tools/verify-device.sh`（只读 `ip`/`dumpsys`/`ping`，外加一条发往 tun DNS 的原始查询，不改设置、不装不卸）。

## 0. 先连上手机

USB 方式（推荐）：开发者选项 → 打开「USB 调试」→ 插线 → 手机上点「允许这台电脑」。

无线方式（不方便插线时，同 Wi-Fi）：

```bash
# 手机：开发者选项 → 无线调试 → 使用配对码配对设备，会显示 IP:端口 和 6 位配对码
adb pair 192.168.x.x:37000        # 端口与配对码用手机上显示的那一组
adb connect 192.168.x.x:5555      # 无线调试页面上「IP 地址和端口」那一行
adb devices                       # 应看到 device，不是 unauthorized
```

目标机：红米 K60 至尊版（澎湃 OS 3 / Android 16）。注意澎湃 OS 的「省电策略」会把后台 VPN 掐掉，验证保活时把 App 电池策略设成「无限制」，并锁一次最近任务。

## 1. 装包

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

装完先在 App 里把「防护等级」选成 **中级**（低中也都会建 tun，中级顺带验 DoH）。

## 2. 四个阶段，一条命令

手机上的操作和命令一一对应，顺序不要跳：

| 阶段 | 手机上做什么 | 跑什么 |
| --- | --- | --- |
| `pre` | 什么都不开（防护关闭） | `tools/verify-device.sh pre` |
| `on` | 点首页大按钮 → 允许 VPN 授权 | `tools/verify-device.sh on` |
| `excluded` | 设置 → 必要 App 白名单 → 勾上 `com.android.shell` → 回首页关掉再开一次防护 | `tools/verify-device.sh excluded` |
| `off` | 点大按钮关掉防护 | `tools/verify-device.sh off` |

多台设备或无线连接时把序列号作为第二个参数：`tools/verify-device.sh on 192.168.x.x:5555`；宿主机上没有 `adb` 时用 `ADB=/path/to/adb` 指路径。

通过标准：每个阶段最后一行 `FAIL=0`，命令退出码 0。

## 3. 每一步在判什么（以及为什么这么判）

**`pre`（基线）**：没有 tun 网卡、没有 `10.111.222.` 路由、VpnService 没在跑、放行域名 `weixin.qq.com` 能解析出真实 IP。这一关不过，后面的「变了」都不可信。

**`on`（防护起来）**：

- `ip -o link show` 里有 tun 网卡，`ip route show table all` 里有 `10.111.222.2/32`——这是 `ShieldVpnService` 唯一的路由，说明系统 resolver 被指到了 tun。
- `dumpsys connectivity` 里出现 `10.111.222.2`——确认系统 DNS 真的指向它，而不是只建了隧道。
- `dumpsys notification --noredact` 里有 `NotificationRecord(... pkg=org.tuxai.shield`——前台服务通知在，服务不会被系统随手杀。
- **被拦域名原始应答是 `0.0.0.0`**：脚本把一条 A 查询的 DNS 报文直接 `nc -u` 发到 `10.111.222.2:53`，绕开 `getaddrinfo` 解析响应。这一条是核心判据，原因见下面「两个坑」。
- 放行域名仍是真实 IP（硬放行没被误伤）。

**`excluded`（per-app 排除）**：把 `com.android.shell` 加进白名单后，`adb shell ping dm.wo.com.cn` 应该解析出**真实 IP**（走系统原 DNS），而 tun 仍在、放行域名照旧。这就是「被排除的 App 不受影响」在真机上的等价验证——不用另装测试 App。

**`off`（清理干净）**：tun 网卡、`10.111.222.` 路由、VpnService、前台通知全消失，放行域名解析正常。这一关是最容易漏的：隧道 fd 泄漏时网卡会残留，用户以为关了其实还在。

## 4. 两个坑（脚本已经绕开，但看日志时要懂）

1. **`ping` 看到的不是引擎的真实应答**：被拦域名引擎答 `0.0.0.0`，但 `ping` 走 bionic 的 `getaddrinfo`，会把 `0.0.0.0` 改写成 `127.0.0.1`。所以「`ping` 出来是 `127.0.0.1`」既可能是被拦，也可能是本机上游 DNS 本来就回环（联通 DM 的域名在很多网络里就是回 `127.0.0.1`）。**判据必须是原始 DNS 应答**。
2. **关防护后不能用被拦域名判「恢复」**：同一个原因，基线本来就可能是 `127.0.0.1`。`off` 阶段脚本把这一项标成 SKIP，判据只看 tun/路由/服务/通知和放行域名。

## 5. 签名守卫（不弹装不上的更新）

真机上的 F-Droid 版是另一种签名的包，等价做法是自己造一个「签名不符的 release 包」：

```bash
# 1) 造一把临时证书（只在本机，验证完删掉）
keytool -genkeypair -keystore /tmp/test-alt.jks -alias shield -keyalg RSA -keysize 2048 \
  -validity 365 -storepass testtest -keypass testtest -dname "CN=Alt Signer"

# 2) 用临时证书打一个同包名、同 versionCode 的 release 包
cp keystore.properties /tmp/keystore.properties.bak
cat > keystore.properties <<EOF
storeFile=/tmp/test-alt.jks
storePassword=testtest
keyAlias=shield
keyPassword=testtest
EOF
./gradlew --offline assembleRelease
cp app/build/outputs/apk/release/app-release.apk /tmp/alt-signed.apk
cp /tmp/keystore.properties.bak keystore.properties   # 立刻恢复
```

```bash
# 3) 换上另签的包（签名不同必须卸载重装）
adb uninstall org.tuxai.shield
adb install -r /tmp/alt-signed.apk

# 4) 清掉数据，让「启动时自动检查」重新触发
adb shell pm clear org.tuxai.shield
adb shell am start -n org.tuxai.shield/.MainActivity
```

期望：**启动后不弹任何更新对话框**（签名不符时自动检查直接返回，不打扰）。然后进设置 → 点「检查更新」，只出现一行提示：

> 当前安装包的签名不是发布签名（可能是 F-Droid 版），已关闭自动更新

反例：如果这时还弹出「有新版本 v0.1.14」，说明签名守卫没生效（`UpdateRepository.signerMatchesRelease` 比对的证书指纹是 `474f32c9…`；debug 包按 `FLAG_DEBUGGABLE` 跳过这项检查，所以只有 release 包能验）。

验证完把正式包装回去：

```bash
adb uninstall org.tuxai.shield
adb install -r app/build/outputs/apk/release/app-release.apk
rm -f /tmp/test-alt.jks /tmp/alt-signed.apk
```

## 6. 另外三项顺手一起看（不通过不算阻塞，但要记下来）

- **澎湃 OS 保活**：开防护后锁屏 30 分钟，再解锁看通知还在不在、`tools/verify-device.sh on` 是否仍全绿。省电策略是这类 App 最常见的死法。
- **DoH 真走通**：中级档下点「测试 DoH 端点」，应显示「端点可用 xxx ms」；再拔掉 Wi-Fi 用移动网络试一次。kr22 那边可以对照 `dns.tuxai.org` 的访问日志（这一步属于运维侧）。
- **不受影响的常见 App**：微信收发消息、支付宝付款码、系统「私人 DNS」打开时不冲突（私人 DNS 会把系统 DNS 接管走，这时本应用的拦截会失效——这是已知边界，验证时确认没有崩溃即可）。

## 7. 记录表（贴到群里时按这个格式）

| 项 | 结果 |
| --- | --- |
| 机型 / 系统 | 红米 K60 至尊版 / 澎湃 OS 3（Android 16） |
| `pre` | PASS=x FAIL=0 |
| `on` | PASS=x FAIL=0 |
| `excluded` | PASS=x FAIL=0 |
| `off` | PASS=x FAIL=0 |
| 签名守卫 | 自动检查无弹窗；手动检查只一行提示 |
| 锁屏 30 分钟 | 通知在 / tun 在 / 全部 PASS |
