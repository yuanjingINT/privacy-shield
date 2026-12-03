package org.tuxai.shield.vpn

import java.util.concurrent.atomic.AtomicInteger

/**
 * 上游健康度：连续失败达到阈值时只上报一次；恢复时只上报一次。
 * 线程安全，供 DNS 工作线程并发调用。
 */
class UpstreamHealthTracker(private val threshold: Int = 3) {
    private val consecutiveFailures = AtomicInteger(0)

    @Volatile
    private var reportedProblem = false

    /** @return true 表示刚好跨过阈值，调用方应上报异常（只报一次）。 */
    fun recordFailure(): Boolean {
        val failures = consecutiveFailures.incrementAndGet()
        if (failures >= threshold && !reportedProblem) {
            reportedProblem = true
            return true
        }
        return false
    }

    /** @return true 表示从异常状态恢复，调用方应清除异常。 */
    fun recordSuccess(): Boolean {
        consecutiveFailures.set(0)
        if (reportedProblem) {
            reportedProblem = false
            return true
        }
        return false
    }
}
