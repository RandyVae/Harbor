package com.junkfood.seal.ui.page.downloadv2

import androidx.compose.animation.core.exponentialDecay
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TopBarNestedScrollConnectionTest {
    private var offset = 0f
    private val connection =
        TopBarNestedScrollConnection(
            maxOffset = 64f,
            flingAnimationSpec = exponentialDecay(),
            offset = { offset },
            onOffsetUpdate = { offset = it },
        )

    private fun fling(velocity: Float): Float {
        val clock =
            object : MonotonicFrameClock {
                private var timeNs = 0L

                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                    timeNs += 16_000_000L
                    return onFrame(timeNs)
                }
            }
        return runBlocking(clock) {
            connection.onPostFling(Velocity.Zero, Velocity(0f, velocity)).y
        }
    }

    @Test
    fun upwardFlingContinuesUntilHeaderCollapses() {
        offset = 64f
        fling(-800f)
        assertEquals(0f, offset, 0.01f)
    }

    @Test
    fun downwardFlingCanReopenCollapsedHeader() {
        offset = 0f
        fling(800f)
        assertEquals(64f, offset, 0.01f)
    }

    @Test
    fun expandedHeaderConsumesNoMoreDownwardVelocity() {
        offset = 64f
        assertEquals(0f, fling(800f), 0.01f)
    }
}
