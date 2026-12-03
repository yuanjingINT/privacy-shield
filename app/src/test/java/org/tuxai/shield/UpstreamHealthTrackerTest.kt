package org.tuxai.shield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.vpn.UpstreamHealthTracker

class UpstreamHealthTrackerTest {
    @Test
    fun reportsProblemOnceAfterThreshold() {
        val tracker = UpstreamHealthTracker(threshold = 3)
        assertFalse(tracker.recordFailure())
        assertFalse(tracker.recordFailure())
        assertTrue(tracker.recordFailure())
        // 继续失败不重复上报
        assertFalse(tracker.recordFailure())
        assertFalse(tracker.recordFailure())
    }

    @Test
    fun successResetsAndReportsRecoveryOnce() {
        val tracker = UpstreamHealthTracker(threshold = 3)
        repeat(3) { tracker.recordFailure() }
        assertTrue(tracker.recordSuccess())
        assertFalse(tracker.recordSuccess())
    }

    @Test
    fun singleSuccessKeepsCounterLow() {
        val tracker = UpstreamHealthTracker(threshold = 3)
        tracker.recordFailure()
        tracker.recordFailure()
        tracker.recordSuccess()
        assertFalse(tracker.recordFailure())
        assertFalse(tracker.recordFailure())
        assertTrue(tracker.recordFailure())
    }
}
