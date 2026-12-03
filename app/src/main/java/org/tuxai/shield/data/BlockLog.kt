package org.tuxai.shield.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 拦截来源：内置名单 / 用户自定义 / 严格模式（HTTPDNS 端点）。 */
enum class BlockSource(val label: String) {
    BUILTIN("内置名单"),
    CUSTOM("自定义"),
    STRICT("严格模式"),
}

/** 一条拦截记录：只记被拦的域名，不记放行和未命中的查询。 */
data class BlockEvent(
    val timeMillis: Long,
    val domain: String,
    val source: BlockSource,
    val category: String,
)

/**
 * 拦截日志：**只在内存里保留最近 200 条**，进程结束就没了；不上传、不导出、不落盘。
 *
 * 它不是「浏览记录」：只记录真正被拦的域名，放行和未命中的查询一概不记。
 * 设置页可以一键关闭与清空。
 */
object BlockLog {
    const val CAPACITY = 200

    /** 由设置开关控制；服务与 UI 都改这里，记录路径只读它。 */
    @Volatile
    private var enabled: Boolean = true

    private val _events = MutableStateFlow<List<BlockEvent>>(emptyList())

    /** 最新的在最前面。 */
    val events: StateFlow<List<BlockEvent>> = _events.asStateFlow()

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) clear()
    }

    fun isEnabled(): Boolean = enabled

    fun record(event: BlockEvent) {
        if (!enabled) return
        synchronized(this) {
            val old = _events.value
            val merged = ArrayList<BlockEvent>(minOf(CAPACITY, old.size + 1))
            merged += event
            var taken = 0
            for (item in old) {
                if (taken >= CAPACITY - 1) break
                merged += item
                taken++
            }
            _events.value = merged
        }
    }

    fun clear() {
        synchronized(this) { _events.value = emptyList() }
    }
}
