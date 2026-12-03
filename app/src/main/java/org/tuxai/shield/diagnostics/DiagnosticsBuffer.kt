package org.tuxai.shield.diagnostics

import java.io.File
import java.time.Instant

/**
 * 本地环形缓冲：默认关闭；开启后最多占用 256 KB，超出时丢掉最旧的四分之一。
 * 只写 App 自己的技术事件，不记录查询域名、IP 或用户内容。
 */
class DiagnosticsBuffer(
    private val file: File,
    private val maxBytes: Int = 256 * 1024,
) {
    @Volatile
    var enabled: Boolean = false

    @Synchronized
    fun append(kind: String, message: String) {
        if (!enabled) return
        val line = "${Instant.now()} $kind: ${message.replace('\n', ' ')}\n"
        runCatching {
            if (file.length() + line.toByteArray().size > maxBytes) trimLocked()
            file.appendText(line)
        }
    }

    @Synchronized
    fun read(): String = runCatching { if (file.exists()) file.readText() else "" }.getOrDefault("")

    @Synchronized
    fun clear() {
        runCatching { file.delete() }
    }

    @Synchronized
    fun sizeBytes(): Long = runCatching { if (file.exists()) file.length() else 0L }.getOrDefault(0L)

    private fun trimLocked() {
        val text = runCatching { file.readText() }.getOrDefault("")
        val keepFrom = text.length / 4
        val newline = text.indexOf('\n', keepFrom).let { if (it < 0) text.length else it + 1 }
        runCatching { file.writeText(text.substring(newline)) }
    }
}
