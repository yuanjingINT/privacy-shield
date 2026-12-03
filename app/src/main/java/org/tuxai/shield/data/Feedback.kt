package org.tuxai.shield.data

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * 反馈入口：不经过任何后端。
 *
 * 只把技术字段填进邮件正文（版本、机型、Android 版本、档位、名单版本），不填查询域名与 IP，
 * 并且正文第一行就写明「这些信息会随邮件一起发出，你可以删改」——用户有权删任何一行。
 */
object Feedback {
    /** 收件人抽成常量：以后换地址只改这一处。 */
    const val EMAIL = "yuanjingint@tuxai.org"

    private const val DISCLOSURE = "以下信息会随邮件一起发出，你可以删改、可以删空；" +
        "里面没有你的查询域名、没有 IP、没有设备标识。"

    fun subject(appVersion: String, model: String): String =
        "隐私防护反馈 · v$appVersion · $model"

    fun body(
        appVersion: String,
        model: String,
        androidVersion: String,
        tier: String,
        listVersion: String,
    ): String = buildString {
        appendLine(DISCLOSURE)
        appendLine()
        appendLine("App 版本：$appVersion")
        appendLine("机型：$model")
        appendLine("Android 版本：$androidVersion")
        appendLine("当前档位：$tier")
        appendLine("名单版本：$listVersion")
        appendLine()
        appendLine("问题描述（请写在这里）：")
        appendLine()
        appendLine("复现步骤：")
        appendLine("1. ")
        appendLine("2. ")
    }

    /** mailto 链接（纯字符串，方便单测断言）；参数按 RFC 3986 百分号编码。 */
    fun mailto(subject: String, body: String): String =
        "mailto:$EMAIL?subject=${encode(subject)}&body=${encode(body)}"

    fun mailtoUri(subject: String, body: String): Uri = Uri.parse(mailto(subject, body))

    internal fun encode(raw: String): String = buildString(raw.length) {
        raw.toByteArray(Charsets.UTF_8).forEach { byte ->
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '-' || char == '_' || char == '.' || char == '~') {
                append(char)
            } else {
                append('%').append(HEX[value shr 4]).append(HEX[value and 0x0F])
            }
        }
    }

    private const val HEX = "0123456789ABCDEF"

    /**
     * 只认邮件客户端；没有就返回 null，由调用方走「复制到剪贴板」兜底。
     * resolveActivity 在 Android 11+ 受包可见性影响，manifest 里必须声明 SENDTO+mailto 的 <queries>，
     * 否则装了邮箱也会被判成「没有」。
     */
    fun intentOrNull(packageManager: PackageManager, subject: String, body: String): Intent? =
        Intent(Intent.ACTION_SENDTO, mailtoUri(subject, body))
            .takeIf { it.resolveActivity(packageManager) != null }
}
