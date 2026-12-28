package com.junkfood.seal.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressThrottleTest {
    @Test
    fun throttlesUiAndNotificationUpdatesAndFlushesCompletion() {
        val throttle = ProgressThrottle(uiIntervalMs = 100L, notificationIntervalMs = 500L)

        // First determinate progress is always shown on UI.
        assertTrue(throttle.shouldUpdateUi(nowMs = 10L, progressPercentage = 1.5f))
        assertTrue(throttle.shouldUpdateNotification(nowMs = 10L, progressPercentage = 1.5f))

        // Rapid updates within the window are suppressed.
        assertFalse(throttle.shouldUpdateUi(nowMs = 50L, progressPercentage = 5f))
        assertFalse(throttle.shouldUpdateNotification(nowMs = 200L, progressPercentage = 20f))

        // UI updates after 100ms while notifications wait for 500ms.
        assertTrue(throttle.shouldUpdateUi(nowMs = 120L, progressPercentage = 15f))
        assertFalse(throttle.shouldUpdateNotification(nowMs = 120L, progressPercentage = 15f))
        assertTrue(throttle.shouldUpdateNotification(nowMs = 520L, progressPercentage = 60f))

        // 100% completion always flushes immediately.
        assertTrue(throttle.shouldUpdateUi(nowMs = 525L, progressPercentage = 100f))
        assertTrue(throttle.shouldUpdateNotification(nowMs = 525L, progressPercentage = 100f))
    }
}
