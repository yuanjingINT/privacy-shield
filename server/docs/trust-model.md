# 名单信任模型：为什么要签名

## 威胁

App 只靠 HTTPS 拉 `list.json` 时，信任的其实是"服务器（kr22，210.126.235.233）这台机器"。
一旦 服务器 被拿下（它同时跑着邮件、Matrix、论坛），攻击者可以换掉名单，
把 `*.qq.com`、银行、相册之类的域名标成 `allow`，用户界面照旧显示"防护中"。

## 对策

- 名单用 **Ed25519** 签名，App 内置公钥，拿到 `list.json` 和签名后先验签。
- 验签失败：拒用新名单，保留本地旧快照，并在界面提示。
- 私钥**不在 服务器 上**，只存在于维护者离线机器（600 权限）；服务器被拿下最多影响可用性，不能伪造名单。

## 签名格式（minisign legacy / "Ed"）

用 `minisign -S -l` 生成，文件 `list.json.minisig` 四行：

```
untrusted comment: <任意说明>
<base64: 2 字节算法 "Ed" + 8 字节 key id + 64 字节签名>
trusted comment: <说明>
<base64: 全局签名>
```

- 签名覆盖 `list.json` 的**原始字节**（不是 JSON 字段，不是哈希字符串）。
- 第 2 行 base64 解码后必须是 74 字节，前 2 字节为 `45 64`（`Ed`），key id 与内置公钥一致。
- `trusted comment` 可选校验：全局签名覆盖 `<签名 64 字节> || <trusted comment 文本>`。
- 注意：不要用 minisign 默认的 prehashed 模式（"ED"），App 验的是裸字节。

## 公钥

```
untrusted comment: minisign public key 589864AAD9AED2F8
RWT40q7ZqmSYWLswgEEMEBezadaXMZLb//DZuzZBCrahkdsL1mE1pos+
```

- key id：`f8d2aed9aa649858`（小端存储，按字节比较）
- 原始 32 字节公钥（base64）：`uzCAQQwQF7Np1pcxktv/8Nm7NkEKtqGR2wvWYTWmiz4=`
- 原始 32 字节公钥（hex）：`bb3080410c1017b369d6973192dbfff0d9bb36410ab6a191db0bd66135a68b3e`
- App 的 `assets/blocklist-public.key` 放这 32 字节原始公钥。

## 测试向量（2026.12.03-3）

| 项 | 值 |
|---|---|
| list.json sha256 | `68d9a48b716ec75c3fdf37c9a933734f6f3d754d3b00c207d0efd1ab46c3f034` |
| 签名文件 | `list/list.json.minisig`（291 B） |
| 第 2 行 base64 | 见文件；解码 74 B，`Ed` + key id `f8d2aed9aa649858` |

验证：`minisign -V -l -p list/list.pub -m list/list.json` → `Signature and comment signature verified`。

## 轮换

换密钥 = 换 key id，旧 App 会验签失败并保留旧名单。**只换服务端是错的**：所有已装客户端会停止更新（安全但冻结）。

正确顺序：

1. App 先支持"可接受公钥集合"（不只一把），发一个版本，把新公钥作为第二把内置。
2. 等旧版本用户升级得差不多，服务端切到新 key 签名。
3. 旧 key 至少保留一个版本周期，用于重签旧版名单。
4. 新 key 重新做离线备份，更新本文档的 key id 与备份位置。

## 私钥备份（2026-12-04）

| 项 | 值 |
|---|---|
| key id | `f8d2aed9aa649858` |
| 归档 | `privacy-shield-signing-key-20261204.tar.gz.gpg`（GPG AES-256） |
| 归档 sha256 | `4020ba3e328d2cf2d42793653d8c54481709fc6fe36453fcd4fd91fc1ce0ceee` |
| 异地副本 | GitHub 私有仓库 `yuanjingINT/privacy-shield-key-backup` |
| 本机副本 | `~/backups/privacy-shield/`（600） |

- 口令单独保管在管理员的密码管理器里，**不在任何仓库、不在 服务器、不写进本文档**。
- 恢复：`gpg -d privacy-shield-signing-key-20261204.tar.gz.gpg | tar xz`，
  把 `list.key` 放回 `~/.config/privacy-shield/`（600），再用
  `minisign -V -l -p list.pub -m server/list/list.json` 验证。
- 恢复后务必先验签一份现有名单，确认能用再发布新名单。
