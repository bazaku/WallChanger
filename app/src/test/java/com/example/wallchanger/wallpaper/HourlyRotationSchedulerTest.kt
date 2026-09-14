package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test

class HourlyRotationSchedulerTest {
    @Test
    fun arm_schedulesAlarmOneSelectedIntervalAhead() {
        val alarms = FakeAlarms()
        var now = 10_000L
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { now },
        )

        scheduler.arm(intervalMs = 10 * 60_000L)

        assertEquals(listOf(10_000L + 10 * 60_000L), alarms.setCalls)
    }

    @Test
    fun arm_again_reanchorsToCurrentTime() {
        val alarms = FakeAlarms()
        var now = 10_000L
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { now },
        )

        scheduler.arm(intervalMs = 15 * 60_000L)
        now += 5 * 60_000L
        scheduler.arm(intervalMs = 15 * 60_000L)

        assertEquals(
            listOf(
                10_000L + 15 * 60_000L,
                10_000L + 5 * 60_000L + 15 * 60_000L,
            ),
            alarms.setCalls,
        )
    }

    @Test
    fun cancel_cancelsPendingAlarm() {
        val alarms = FakeAlarms()
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { 0L },
        )

        scheduler.arm(intervalMs = HourlyRotationScheduler.INTERVAL_MS)
        scheduler.cancel()

        assertEquals(1, alarms.cancelCount)
    }

    @Test
    fun sync_whenEnabled_armsAlarm() {
        val alarms = FakeAlarms()
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { 10_000L },
        )

        scheduler.sync(intervalMs = HourlyRotationScheduler.INTERVAL_MS)

        assertEquals(listOf(10_000L + HourlyRotationScheduler.INTERVAL_MS), alarms.setCalls)
        assertEquals(0, alarms.cancelCount)
    }

    @Test
    fun sync_whenDisabled_cancelsAlarm() {
        val alarms = FakeAlarms()
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { 10_000L },
        )

        scheduler.sync(intervalMs = 0L)

        assertEquals(emptyList<Long>(), alarms.setCalls)
        assertEquals(1, alarms.cancelCount)
    }

    @Test
    fun timerRotationWhileLocked_skipsTheNextUnlockOnly() {
        val scheduler = HourlyRotationScheduler(
            setAlarm = {},
            cancelAlarm = {},
            elapsedRealtimeMs = { 0L },
        )

        scheduler.recordTimerRotation(deviceLocked = true)

        assertEquals(true, scheduler.consumeUnlockSkip())
        assertEquals(false, scheduler.consumeUnlockSkip())
    }

    @Test
    fun timerRotationWhileUnlocked_doesNotSkipUnlock() {
        val scheduler = HourlyRotationScheduler(
            setAlarm = {},
            cancelAlarm = {},
            elapsedRealtimeMs = { 0L },
        )

        scheduler.recordTimerRotation(deviceLocked = false)

        assertEquals(false, scheduler.consumeUnlockSkip())
    }

    private class FakeAlarms {
        val setCalls = mutableListOf<Long>()
        var cancelCount = 0

        fun set(triggerAtElapsedMs: Long) {
            setCalls.add(triggerAtElapsedMs)
        }

        fun cancel() {
            cancelCount++
        }
    }
}
