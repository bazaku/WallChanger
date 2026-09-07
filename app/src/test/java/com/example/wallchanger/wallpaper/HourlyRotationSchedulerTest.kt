package com.example.wallchanger.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test

class HourlyRotationSchedulerTest {
    @Test
    fun arm_schedulesAlarmOneIntervalAhead() {
        val alarms = FakeAlarms()
        var now = 10_000L
        val scheduler = HourlyRotationScheduler(
            setAlarm = alarms::set,
            cancelAlarm = alarms::cancel,
            elapsedRealtimeMs = { now },
        )

        scheduler.arm()

        assertEquals(listOf(10_000L + HourlyRotationScheduler.INTERVAL_MS), alarms.setCalls)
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

        scheduler.arm()
        now += 5 * 60_000L
        scheduler.arm()

        assertEquals(
            listOf(
                10_000L + HourlyRotationScheduler.INTERVAL_MS,
                10_000L + 5 * 60_000L + HourlyRotationScheduler.INTERVAL_MS,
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

        scheduler.arm()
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

        scheduler.sync(enabled = true)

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

        scheduler.sync(enabled = false)

        assertEquals(emptyList<Long>(), alarms.setCalls)
        assertEquals(1, alarms.cancelCount)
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
