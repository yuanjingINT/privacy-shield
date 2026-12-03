package org.tuxai.shield.data

import com.launchdarkly.eventsource.EventHandler
import com.launchdarkly.eventsource.EventSource
import com.launchdarkly.eventsource.MessageEvent
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 名单实时更新：前台保持一条 `/shield/events` 的 SSE 长连接（服务端只推版本号），
 * 收到 `event: list` 就做一次带 If-None-Match 的条件请求，内容真变了才验签热替换。
 *
 * SSE 断开、被系统限流或服务端返回 503 时，退化为每 60 秒一次条件请求；
 * 全部失败都静默处理，继续用旧名单，不弹错。
 */
class BlocklistRealtime(
    private val repository: BlocklistRepository,
    private val prefs: ShieldPreferences,
    private val scope: CoroutineScope,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // SSE 是长连接，读超时交给服务端心跳
        .retryOnConnectionFailure(true)
        .build()

    private var source: EventSource? = null
    private var pollJob: Job? = null
    private var running = false

    @Volatile
    private var sseOpen = false

    fun start() {
        if (running) return
        running = true
        scope.launch {
            val listUrl = prefs.snapshot().blocklistUrl
            startSse(eventsUrlFor(listUrl))
        }
        pollJob = scope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                if (!sseOpen) repository.refreshConditional()
            }
        }
    }

    fun stop() {
        running = false
        sseOpen = false
        pollJob?.cancel()
        pollJob = null
        runCatching { source?.close() }
        source = null
    }

    private fun startSse(url: String) {
        if (!running || source != null) return
        val handler = object : EventHandler {
            override fun onOpen() {
                sseOpen = true
            }

            override fun onClosed() {
                sseOpen = false
            }

            override fun onMessage(event: String?, message: MessageEvent?) {
                // 服务端只推版本号；事件名是 list。收到就条件拉取，不做增量解析。
                if (event == null || event == "list" || event == "message") {
                    scope.launch { repository.refreshConditional() }
                }
            }

            override fun onComment(comment: String?) = Unit

            override fun onError(error: Throwable?) {
                // 503（订阅者上限）或断网都走这里：不弹错，交给 60 秒条件请求兜底
                sseOpen = false
            }
        }
        val httpUrl = url.toHttpUrlOrNull() ?: return
        source = EventSource.Builder(handler, httpUrl)
            .client(client)
            .build()
            .also { it.start() }
    }

    companion object {
        const val POLL_INTERVAL_MS = 60_000L

        /** `…/shield/list.json` → `…/shield/events`；地址形态不对就返回空串（不连）。 */
        fun eventsUrlFor(listUrl: String): String {
            val trimmed = listUrl.trim().trimEnd('/')
            if (!trimmed.startsWith("https://", ignoreCase = true)) return ""
            val cut = trimmed.lastIndexOf('/')
            if (cut <= "https://".length) return ""
            return trimmed.substring(0, cut) + "/events"
        }
    }
}
