package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HourlyRotationSchedulerTest {
    @Test
    fun arm_postsCallbackAfterOneHour() {
        val executor = FakeDelayedExecutor()
        var ticks = 0
        val scheduler = HourlyRotationScheduler(
            postDelayed = executor::postDelayed,
            removeCallbacks = executor::removeCallbacks,
            onDue = { ticks++ },
        )

        scheduler.arm()

        assertEquals(1, executor.pending.size)
        assertEquals(HourlyRotationScheduler.INTERVAL_MS, executor.pending.single().delayMs)
        executor.fireDue()
        assertEquals(1, ticks)
    }

    @Test
    fun arm_again_cancelsPreviousAndRepostsFullInterval() {
        val executor = FakeDelayedExecutor()
        var ticks = 0
        val scheduler = HourlyRotationScheduler(
            postDelayed = executor::postDelayed,
            removeCallbacks = executor::removeCallbacks,
            onDue = { ticks++ },
        )

        scheduler.arm()
        scheduler.arm()

        assertEquals(1, executor.pending.size)
        assertEquals(HourlyRotationScheduler.INTERVAL_MS, executor.pending.single().delayMs)
        executor.fireDue()
        assertEquals(1, ticks)
    }

    @Test
    fun cancel_preventsPendingTick() {
        val executor = FakeDelayedExecutor()
        var ticks = 0
        val scheduler = HourlyRotationScheduler(
            postDelayed = executor::postDelayed,
            removeCallbacks = executor::removeCallbacks,
            onDue = { ticks++ },
        )

        scheduler.arm()
        scheduler.cancel()

        assertTrue(executor.pending.isEmpty())
        executor.fireDue()
        assertEquals(0, ticks)
    }

    private class FakeDelayedExecutor {
        val pending = mutableListOf<Posted>()

        fun postDelayed(runnable: Runnable, delayMs: Long) {
            pending.add(Posted(runnable, delayMs))
        }

        fun removeCallbacks(runnable: Runnable) {
            pending.removeAll { it.runnable === runnable }
        }

        fun fireDue() {
            val due = pending.toList()
            pending.clear()
            due.forEach { it.runnable.run() }
        }

        data class Posted(val runnable: Runnable, val delayMs: Long)
    }
}
